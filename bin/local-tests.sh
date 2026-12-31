#!/usr/bin/env bash
# Formats uncommitted files, then runs every test suite they could affect.
# Usage: bin/local-tests.sh [--dry-run]
# Press Ctrl+C to stop. Anything this script started is stopped with it.
# Starts an Android emulator if no device is connected (choose one with AVD=<name>).
# Override the iOS simulator with SIMULATOR_ID=<udid>.
# The emulator draws with the Mac's GPU; override with EMULATOR_GPU=auto.
set -uo pipefail
cd "$(git rev-parse --show-toplevel)" || exit 1

dry_run=false
for arg in "$@"; do
  case "$arg" in
    --dry-run) dry_run=true ;;
    *)
      echo "Unknown argument: $arg" >&2
      echo "Usage: bin/local-tests.sh [--dry-run]" >&2
      exit 2 ;;
  esac
done

sdk="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
adb="$sdk/platform-tools/adb"
emulator_port=5584
heartbeat_seconds="${HEARTBEAT_SECONDS:-30}"

# Speed up Gradle for these runs only, without changing any gradle.properties.
# No --configuration-cache: some tasks in shared/ don't support it.
gradle=(./gradlew --parallel --build-cache)

# --- Cleanup -----------------------------------------------------------------

step_pid=""
emulator_pid=""
booted_simulator=""

# Starts a command in its own process group, so it and its children can be stopped.
start_in_group() {
  set -m
  "$@" </dev/null &
  group_pid=$!
  set +m
}

stop_group() {
  kill -TERM -- "-$1" 2>/dev/null || return 0
  for _ in 1 2 3 4 5 6 7 8 9 10; do
    kill -0 -- "-$1" 2>/dev/null || return 0
    sleep 1
  done
  kill -KILL -- "-$1" 2>/dev/null
}

cleanup() {
  trap '' INT TERM HUP
  [[ -n "$step_pid" ]] && stop_group "$step_pid"
  if [[ -n "$emulator_pid" ]]; then
    echo "Shutting down the emulator..."
    "$adb" -s "emulator-$emulator_port" emu kill >/dev/null 2>&1
    stop_group "$emulator_pid"
  fi
  if [[ -n "$booted_simulator" ]]; then
    echo "Shutting down the simulator..."
    xcrun simctl shutdown "$booted_simulator" >/dev/null 2>&1
  fi
}
trap cleanup EXIT
trap 'echo; echo "Stopping..."; exit 130' INT TERM HUP

# --- Choose suites -----------------------------------------------------------

# --no-renames lists both the old and new path of a moved file, so moving a file
# out of shared/ still runs the shared tests.
shared=false android=false ios=false
while IFS= read -r -d '' file; do
  case "$file" in
    androidApp/*) android=true ;;
    iosApp/*) ios=true ;;
    shared/* | buildSrc/* | gradle/* | *.gradle.kts | gradle.properties)
      shared=true android=true ios=true ;;
  esac
done < <(
  git diff -z --no-renames --name-only HEAD
  git ls-files -z --others --exclude-standard
)

if ! $shared && ! $android && ! $ios; then
  echo "No uncommitted changes that need tests."
  exit 0
fi

# --- Running and reporting ---------------------------------------------------

logs="$(mktemp -d "${TMPDIR:-/tmp}/local-tests.XXXXXX")"
passed=()
failed=()

# Prints counts and failed test names from JUnit XML files newer than the marker.
junit_summary() {
  python3 -I - "$1" "$2" <<'PY'
import os, sys, glob
import xml.etree.ElementTree as ET

marker, root = os.path.getmtime(sys.argv[1]), sys.argv[2]
total, skipped, bad = 0, 0, []
for path in glob.glob(os.path.join(root, "**", "TEST-*.xml"), recursive=True):
    if os.path.getmtime(path) < marker:
        continue
    for case in ET.parse(path).getroot().iter("testcase"):
        total += 1
        if case.find("skipped") is not None:
            skipped += 1
        elif case.find("failure") is not None or case.find("error") is not None:
            bad.append(f"{case.get('classname')}.{case.get('name')}")
if total:
    print(f"    {total - skipped - len(bad)} passed, {len(bad)} failed, {skipped} skipped")
    for name in bad:
        print(f"    x {name}")
PY
}

xcode_summary() {
  local ok bad
  ok=$(grep -ciE "^test case '.*' passed" "$1")
  bad=$(grep -iE "^test case '.*' failed" "$1" | sed -E "s/^[^']*'([^']*)'.*/    x \1/" | sort -u)
  if ((ok > 0)) || [[ -n "$bad" ]]; then
    echo "    $ok passed, $(grep -c . <<<"$bad") failed"
    [[ -n "$bad" ]] && echo "$bad"
  fi
}

elapsed() {
  echo "$(((SECONDS - $1) / 60))m $(((SECONDS - $1) % 60))s"
}

# run_step <name> <results: junit directory, "xcode" or "none"> <command...>
run_step() {
  local name="$1" results="$2"
  shift 2
  if $dry_run; then
    echo "Would run $name: $*"
    return 0
  fi

  local slug="${name// /-}"
  local log="$logs/$slug.log" marker="$logs/$slug.marker" started=$SECONDS status summary=""
  touch "$marker"
  echo "Running $name..."
  start_in_group "$@" >"$log" 2>&1
  step_pid=$group_pid
  local next=$((SECONDS + heartbeat_seconds))
  while kill -0 "$step_pid" 2>/dev/null; do
    sleep 1 &
    wait $!
    if ((SECONDS >= next)) && kill -0 "$step_pid" 2>/dev/null; then
      echo "  still running $name ($(elapsed "$started"))"
      next=$((SECONDS + heartbeat_seconds))
    fi
  done
  wait "$step_pid"
  status=$?
  step_pid=""

  case "$results" in
    none) ;;
    xcode) summary=$(xcode_summary "$log") ;;
    *) summary=$(junit_summary "$marker" "$results") ;;
  esac

  local took
  took=$(elapsed "$started")
  if ((status == 0)); then
    echo "  PASSED $name ($took)"
    passed+=("$name")
    if [[ -n "$summary" ]]; then
      echo "$summary"
    elif [[ "$results" != none ]]; then
      echo "    Warning: no test results found, so tests may not have run. Log: $log"
    fi
  else
    echo "  FAILED $name ($took)"
    failed+=("$name")
    if [[ -n "$summary" ]]; then
      echo "$summary"
    else
      echo "    No test results. First errors:"
      grep -E '^e: |error:|What went wrong|No connected devices' -A2 "$log" | head -8 | sed 's/^/    /'
    fi
    echo "    Log: $log"
  fi
  return "$status"
}

# Hooks that rewrite files fail on the first pass, so try twice.
format() {
  format_once || format_once
}

format_once() {
  { git diff -z --name-only --diff-filter=d HEAD; git ls-files -z --others --exclude-standard; } |
    xargs -0 pre-commit run --files
}

# --- Devices -----------------------------------------------------------------

start_android_device() {
  $dry_run && return 0
  "$adb" devices | grep -qE $'\tdevice$' && return 0

  local avd="${AVD:-$("$sdk/emulator/emulator" -list-avds | grep -v '^INFO' | head -1)}"
  if [[ -z "$avd" ]]; then
    echo "  No Android device or emulator available."
    return 1
  fi
  echo "Starting emulator $avd..."
  start_in_group "$sdk/emulator/emulator" -avd "$avd" -port "$emulator_port" \
    -gpu "${EMULATOR_GPU:-host}" \
    -no-window -no-audio -no-snapshot-save >"$logs/emulator.log" 2>&1
  emulator_pid=$group_pid
  export ANDROID_SERIAL="emulator-$emulator_port"

  local deadline=$((SECONDS + 300))
  until [[ "$("$adb" -s "$ANDROID_SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; do
    if ((SECONDS > deadline)) || ! kill -0 "$emulator_pid" 2>/dev/null; then
      echo "  Emulator did not boot. Log: $logs/emulator.log"
      return 1
    fi
    sleep 3
  done
}

# Sets simulator_id, booting the simulator if needed.
start_ios_simulator() {
  simulator_id="${SIMULATOR_ID:-}"
  local devices
  devices=$(xcrun simctl list devices available)
  if [[ -z "$simulator_id" ]]; then
    # Prefer a booted iPhone 17, otherwise the one on the newest runtime.
    local matches
    matches=$(grep -E '^ +iPhone 17 \(' <<<"$devices")
    simulator_id=$( (grep Booted <<<"$matches" || tail -1 <<<"$matches") |
      head -1 | grep -oE '[0-9A-F-]{36}')
  fi
  if [[ -z "$simulator_id" ]]; then
    echo "  No iPhone 17 simulator found. Set SIMULATOR_ID."
    return 1
  fi
  $dry_run && return 0
  if ! grep "$simulator_id" <<<"$devices" | grep -q Booted; then
    echo "Starting simulator..."
    booted_simulator="$simulator_id"
    xcrun simctl boot "$simulator_id" >"$logs/simulator.log" 2>&1
  fi
}

# --- Tests -------------------------------------------------------------------

if ! run_step "formatting" none format; then
  echo "Formatting failed; not running tests."
  exit 1
fi

# --rerun makes Gradle run the tests even if nothing changed since last time.
if $shared; then
  run_step "shared JVM tests" shared/build/test-results/jvmTest \
    "${gradle[@]}" :shared:jvmTest --rerun
  run_step "shared Android host tests" shared/build/test-results/testAndroidHostTest \
    "${gradle[@]}" :shared:testAndroidHostTest --rerun
  run_step "shared iOS tests" shared/build/test-results/iosSimulatorArm64Test \
    "${gradle[@]}" :shared:iosSimulatorArm64Test --rerun
fi

if $android; then
  run_step "Android unit tests" androidApp/build/test-results/testStagingDebugUnitTest \
    "${gradle[@]}" :androidApp:testStagingDebugUnitTest --rerun
  if start_android_device; then
    run_step "Android instrumented tests" androidApp/build/outputs/androidTest-results/connected \
      "${gradle[@]}" :androidApp:connectedStagingDebugAndroidTest
  else
    failed+=("Android instrumented tests (no device)")
  fi
fi

if $ios; then
  if start_ios_simulator; then
    # iosApp/ has no asdf Node.js version, so pass on the one active at the repo root.
    export ASDF_NODEJS_VERSION="${ASDF_NODEJS_VERSION:-$(node -p process.versions.node)}"
    run_step "iOS tests" xcode \
      xcodebuild test -project iosApp/iosApp.xcodeproj -scheme Staging \
      -destination "id=$simulator_id" -parallel-testing-enabled NO
  else
    failed+=("iOS tests (no simulator)")
  fi
fi

# --- Summary -----------------------------------------------------------------

$dry_run && exit 0
echo
echo "Summary"
((${#passed[@]})) && printf '  PASSED  %s\n' "${passed[@]}"
((${#failed[@]})) && printf '  FAILED  %s\n' "${failed[@]}"
echo "Logs: $logs"
((${#failed[@]} == 0))
