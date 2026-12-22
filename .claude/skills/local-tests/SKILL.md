---
name: local-tests
description: Run the tests for uncommitted files, plus other tests they could affect, across shared, Android and iOS. Use only when explicitly asked.
disable-model-invocation: true
---

# Test uncommitted files

If the request includes `--plan`, stop after step 3.

## Repo layout

| Code | Tests |
| --- | --- |
| `shared/src/commonMain` (Kotlin Multiplatform, used by both apps) | `shared/src/commonTest` |
| `shared/src/androidMain`, `shared/src/iosMain` | `shared/src/androidHostTest`, `shared/src/iosTest` |
| `androidApp/src/main` (Jetpack Compose) | `androidApp/src/test` (unit), `androidApp/src/androidTest` (instrumented and Compose UI) |
| `iosApp/iosApp` (SwiftUI, consumes `shared` through SKIE) | `iosApp/iosAppTests` (ViewInspector) |

"Unit tests" in this repo includes the Android instrumented tests.

## 1. Find uncommitted files

- `git diff HEAD` for staged and unstaged changes.
- `git ls-files --others --exclude-standard` for new files, which `git diff` leaves
  out. Read each relevant one in full.

If both are empty, say so and stop.

## 2. Select tests

Read the diff, not only the file names. List the types, functions, string keys
and test tags it touches, then collect:

1. **Direct**: uncommitted test files, and `FooTest` / `FooTests` for each uncommitted `Foo`.
2. **References**: tests that mention an affected symbol.
3. **Indirect**: find production code that uses an affected symbol, then the tests
   for that code. Follow at least one level, further if behavior passes through.
4. **Cross-platform**: for files in `shared/`, search both Android and iOS tests,
   since UI tests on either side may depend on the old behavior.
5. **UI text**: for edited strings or test tags, search UI tests for the old
   and new values, not just the key. Strings are in
   `androidApp/src/main/res/values/strings.xml` and `iosApp/iosApp/Localizable.xcstrings`.

Kotlin names differ when searching Swift code:
- Nested types are flattened: `FavoriteSettings.Notifications.Window` is
  `FavoriteSettings.NotificationsWindow`.
- Types nested in a sealed subclass keep the subclass name:
  `LeafFormat.Branched.BranchRow` is `LeafFormat.Branched.BranchedBranchRow`.
- Companion members go through `.companion`.

If an edit is too broad to trace (Gradle files, dependency versions, DI setup,
widely used models), run the full suite for that module and say why.

## 3. Show the plan

Print a table: test class, platform, why it was selected. Also list uncommitted
code that has no tests.

## 4. Format, then test

### Format

Run this from the repo root, exactly as written:

```sh
{ git diff -z --name-only --diff-filter=d HEAD; git ls-files -z --others --exclude-standard; } | xargs -0 pre-commit run --files
```

If it fails, run it once more: hooks that rewrite files fail on the first pass.
If it fails again, report the output and stop.

### Test

Run from the repo root, in the order below. Skip any type with no selected tests.
Replace `<...>` with real values. Builds are slow, especially Android and iOS:
use a long timeout or run them in the background, and wait for them to finish.

**Shared**; repeat `--tests` for each class:
```sh
./gradlew :shared:jvmTest --tests '<fully.qualified.ClassTest>'
```

**Shared, platform-specific** (only for tests in these folders):
```sh
# shared/src/androidHostTest
./gradlew :shared:testAndroidHostTest --tests '<fully.qualified.ClassTest>'
# shared/src/iosTest
./gradlew :shared:iosSimulatorArm64Test --tests '<fully.qualified.ClassTest>'
```

**Android unit**; repeat `--tests` for each class:
```sh
./gradlew :androidApp:testStagingDebugUnitTest --tests '<fully.qualified.ClassTest>'
```

**Android instrumented** (needs an emulator or device; check `adb devices` first):
```sh
~/Library/Android/sdk/emulator/emulator -list-avds
# Run in the background:
~/Library/Android/sdk/emulator/emulator -avd <avd> -no-window -no-audio -no-snapshot-save
adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; do sleep 3; done

# Separate multiple classes with commas, no spaces:
./gradlew :androidApp:connectedStagingDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<fully.qualified.ClassTest>

# Afterward, only if you started the emulator:
adb emu kill
```

**iOS**; repeat `-only-testing` for each class:
```sh
asdf list nodejs   # use an installed version below
(cd iosApp && ASDF_NODEJS_VERSION=<version> xcodebuild test \
  -project iosApp.xcodeproj -scheme Staging \
  -destination 'platform=iOS Simulator,name=iPhone 17' \
  -only-testing:iosAppTests/<ClassTests>)
```

### If a run fails to start

- iOS: the build runs Gradle, which runs `npx`. Without `ASDF_NODEJS_VERSION` it
  can fail with a misleading error such as
  `The file "MapboxMaps_MapboxMaps.bundle" couldn't be opened`.
- iOS: if `xcodebuild` exits 70, the simulator name is ambiguous or missing. Pick an
  ID from `xcrun simctl list devices available` and use `-destination 'id=<udid>'`.
- Use the project, not the workspace: the workspace has no schemes.
- Gradle: task names are per flavor, so use the ones above.
- Ruby: on `Bundler::GemNotFound`, run `bundle install`.

## 5. Report

Confirm that each selected class actually ran. A passing build or a test count
alone does not show this.

| Tests | Where to look |
| --- | --- |
| Shared | `shared/build/test-results/<task name>/TEST-*.xml` |
| Android unit | `androidApp/build/test-results/testStagingDebugUnitTest/TEST-*.xml` |
| Android instrumented | `androidApp/build/outputs/androidTest-results/connected/**/TEST-*.xml` |
| iOS | `xcodebuild` output; search case-insensitively for `test case\|TEST (SUCCEEDED\|FAILED)` |

If a new Swift test file did not run, check that it is listed in
`iosApp/iosApp.xcodeproj/project.pbxproj`. That project is generated and not in git:
if the file is missing, run `bin/generate-xcodeproj.sh` and run the test again.

- List anything skipped and why.
- Don't edit code or tests to make failures pass unless asked.
