package com.mbta.tid.mbta_app.android.alertDetails

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mbta.tid.mbta_app.android.testUtils.assertCanBeDisplayed
import com.mbta.tid.mbta_app.android.testUtils.hasTextMatching
import com.mbta.tid.mbta_app.model.Alert
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.Stop
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.plus
import org.junit.Rule
import org.junit.Test

class AlertDetailsTest {
    @get:Rule val composeTestRule = createComposeRule(effectContext = UnconfinedTestDispatcher())

    @Test
    fun testLineLabelForMultipleRoutes() {
        val objects = ObjectCollectionBuilder()
        val now = EasternTimeInstant.now()
        val line = objects.line { longName = "Green Line" }
        val routeB = objects.route { shortName = "Green B" }
        val routeE = objects.route { shortName = "Green E" }
        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            effectName = "Suspension"
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line,
                listOf(routeB, routeE),
                stop = null,
                affectedStops = emptyList(),
                now = now,
            )
        }

        composeTestRule.onNodeWithText("Green Line Suspension").assertCanBeDisplayed()
    }

    @Test
    fun testBasicAlertDetails() {
        val objects = ObjectCollectionBuilder()

        val stop1 = objects.stop { name = "Stop 1" }
        val stop2 = objects.stop { name = "Stop 2" }
        val stop3 = objects.stop { name = "Stop 3" }

        val route = objects.route {
            type = RouteType.HEAVY_RAIL
            longName = "Red Line"
        }

        val now = EasternTimeInstant(2025, Month.JANUARY, 22, 10, 40)

        val alert = objects.alert {
            activePeriod(now - 5.minutes, now + 5.minutes)
            description = "Long description"
            cause = Alert.Cause.UnrulyPassenger
            effect = Alert.Effect.Suspension
            effectName = "Suspension"
            header = "Alert header"
            updatedAt = EasternTimeInstant(2025, Month.JANUARY, 22, 10, 36, 13)
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                null,
                listOf(route),
                stop = null,
                affectedStops = listOf(stop1, stop2, stop3),
                now = now,
            )
        }

        composeTestRule.onNodeWithText("Red Line Suspension").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Unruly Passenger").assertCanBeDisplayed()
        composeTestRule
            .onNode(
                hasTextMatching(
                    Regex("Wednesday, (Jan 22|22 Jan), 10:35\\sAM", RegexOption.IGNORE_CASE),
                ),
            )
            .assertCanBeDisplayed()
        composeTestRule.onNodeWithText("3 affected stops").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("3 affected stops").performClick()
        composeTestRule.onNodeWithText(stop1.name).assertCanBeDisplayed()
        composeTestRule.onNodeWithText(stop2.name).assertCanBeDisplayed()
        composeTestRule.onNodeWithText(stop3.name).assertCanBeDisplayed()
        composeTestRule.onNodeWithText("3 affected stops").performClick()
        composeTestRule.onNodeWithText("Full Description").assertCanBeDisplayed()
        composeTestRule.onNodeWithText(alert.description!!).assertCanBeDisplayed()
        composeTestRule.onNodeWithText(alert.header!!).assertCanBeDisplayed()
        // as of probably API 34, this has a U+202F Narrow No-Break Space instead of U+0020 Space,
        // so to make the test work either way we need a regex
        composeTestRule
            .onNode(
                hasTextMatching(
                    Regex("Updated: (0?1/22|22/0?1)/25, 10:36\\sAM", RegexOption.IGNORE_CASE),
                ),
            )
            .assertCanBeDisplayed()
    }

    @Test
    fun testCurrentActivePeriod() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant(2025, Month.JULY, 29, 9, 30)

        val alert = objects.alert {
            activePeriod(now - 20.minutes, now - 10.minutes)
            activePeriod(now - 5.minutes, now + 5.minutes)
            activePeriod(now + 10.minutes, now + 20.minutes)
            updatedAt = now - 100.minutes
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = null,
                stop = null,
                affectedStops = emptyList(),
                now = now,
            )
        }

        composeTestRule
            .onNode(
                hasTextMatching(
                    Regex("Tuesday, (Jul 29|29 Jul), 9:25\\sAM", RegexOption.IGNORE_CASE),
                ),
            )
            .assertCanBeDisplayed()
    }

    @Test
    fun testServiceStartAndEndActivePeriod() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant(2025, Month.JULY, 29, 9, 10)

        val start = EasternTimeInstant(2025, Month.JULY, 29, 3, 0)
        val end = EasternTimeInstant(2025, Month.JULY, 30, 2, 59)
        val alert = objects.alert {
            activePeriod(start, end)
            updatedAt = now - 100.minutes
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = null,
                stop = null,
                affectedStops = emptyList(),
                now = now,
            )
        }

        composeTestRule
            .onNode(hasTextMatching(Regex("Tuesday, (Jul 29|29 Jul), start of service")))
            .assertCanBeDisplayed()
        composeTestRule.onNodeWithText("3:00", substring = true).assertDoesNotExist()
        composeTestRule
            .onNode(hasTextMatching(Regex("Tuesday, (Jul 29|29 Jul), end of service")))
            .assertCanBeDisplayed()
        composeTestRule.onNodeWithText("2:59", substring = true).assertDoesNotExist()
    }

    @Test
    fun testLaterTodayActivePeriod() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant(2025, Month.JULY, 29, 9, 30)
        val start = now - 20.minutes
        val end = now + 2.hours

        val alert = objects.alert {
            durationCertainty = Alert.DurationCertainty.Estimated
            activePeriod(start, end)
            updatedAt = now - 100.minutes
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = null,
                stop = null,
                affectedStops = emptyList(),
                now = now,
            )
        }

        composeTestRule.onNodeWithText("9:10", substring = true).assertCanBeDisplayed()
        composeTestRule.onNodeWithText("11:30", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("later today", substring = true).assertCanBeDisplayed()
    }

    @Test
    fun testNoCurrentActivePeriod() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant.now()

        val alert = objects.alert {
            activePeriod(now - 10.minutes, now - 5.minutes)
            cause = Alert.Cause.UnrulyPassenger
            effect = Alert.Effect.StopClosure
            effectName = "Closure"
            updatedAt = now - 100.minutes
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = null,
                stop = null,
                affectedStops = emptyList(),
                now = now,
            )
        }

        composeTestRule.onNodeWithText("Alert is no longer in effect").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Start").assertDoesNotExist()
    }

    @Test
    fun testNoDescription() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant.now()

        val alert = objects.alert {
            cause = Alert.Cause.UnrulyPassenger
            effect = Alert.Effect.StopClosure
            effectName = "Closure"
            updatedAt = now - 100.minutes
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = null,
                stop = null,
                affectedStops = emptyList(),
                now = now,
            )
        }

        composeTestRule.onNodeWithText("Full Description").assertDoesNotExist()
    }

    @Test
    fun testStopsInDescription() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant.now()

        val stop1 = objects.stop { name = "Stop 1" }
        val stop2 = objects.stop { name = "Stop 2" }
        val stop3 = objects.stop { name = "Stop 3" }

        val alert = objects.alert {
            cause = Alert.Cause.UnrulyPassenger
            effect = Alert.Effect.StopClosure
            effectName = "Closure"
            updatedAt = now - 100.minutes
            header = "Alert header"
            description =
                "Alert description\n\nAffected stops:\nStop 1\nStop 2\nStop 3\n\nMore details"
        }

        val affectedStops = mutableStateOf(emptyList<Stop>())

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = null,
                stop = null,
                affectedStops = affectedStops.value,
                now = now,
            )
        }

        composeTestRule.onNodeWithText("3 affected stops").assertDoesNotExist()
        composeTestRule.onNodeWithText("Alert description").assertCanBeDisplayed()
        composeTestRule
            .onNodeWithText("Affected stops:\nStop 1\nStop 2\nStop 3")
            .assertCanBeDisplayed()
        composeTestRule.onNodeWithText("More details").assertCanBeDisplayed()

        affectedStops.value = listOf(stop1, stop2, stop3)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("3 affected stops").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Alert description").assertCanBeDisplayed()
        composeTestRule
            .onNodeWithText("Affected stops:\nStop 1\nStop 2\nStop 3")
            .assertDoesNotExist()
        composeTestRule.onNodeWithText("More details").assertCanBeDisplayed()
    }

    @Test
    fun testStopHeader() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant.now()

        val stop = objects.stop { name = "Stop" }

        val alert = objects.alert {
            cause = Alert.Cause.UnrulyPassenger
            effect = Alert.Effect.Suspension
            effectName = "Suspension"
            updatedAt = now - 100.minutes
            header = "Alert header"
            description = "Alert description"
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = null,
                stop = stop,
                affectedStops = listOf(stop),
                now = now,
            )
        }

        composeTestRule.onNodeWithText("${stop.name} Suspension").assertExists()
    }

    @Test
    fun testElevatorAlert() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant.now()

        val stop = objects.stop { name = "Stop" }

        val alert = objects.alert {
            cause = Alert.Cause.Maintenance
            effect = Alert.Effect.ElevatorClosure
            effectName = "Elevator Closure"
            updatedAt = now - 100.minutes
            header = "Alert header"
            description = "Alert description"
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = null,
                stop = stop,
                affectedStops = listOf(stop),
                now = now,
            )
        }

        composeTestRule.onNodeWithText("${stop.name} Elevator Closure").assertCanBeDisplayed()
        composeTestRule.onNodeWithText(alert.header!!).assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Alternative path").assertCanBeDisplayed()
        composeTestRule.onNodeWithText(alert.description!!).assertCanBeDisplayed()
        composeTestRule.onNodeWithText("1 affected stop").assertDoesNotExist()
    }

    @Test
    fun testRecurringDaily() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant(2026, Month.JANUARY, 23, 10, 41)

        val route = objects.route()
        val stop = objects.stop { name = "Park Street" }
        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            activePeriod(now - 1.hours, now + 1.hours)
            activePeriod(now + 23.hours, now + 25.hours)
            activePeriod(now + 47.hours, now + 49.hours)
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = listOf(route),
                stop = stop,
                affectedStops = listOf(stop),
                now = now,
            )
        }

        composeTestRule.onNodeWithText("Daily").assertCanBeDisplayed()
        composeTestRule
            .onNode(hasTextMatching(Regex("Fri, (Jan 23|23 Jan) – Sun, (Jan 25|25 Jan)")))
            .assertCanBeDisplayed()
        composeTestRule.onNodeWithText("From").assertCanBeDisplayed()
        composeTestRule
            .onNode(hasTextMatching(Regex("9:41\\sAM – 11:41\\sAM", RegexOption.IGNORE_CASE)))
            .assertCanBeDisplayed()
    }

    @Test
    fun testRecurringUntilFurtherNotice() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant(2026, Month.JANUARY, 23, 10, 41)

        val route = objects.route()
        val stop = objects.stop { name = "Park Street" }
        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            durationCertainty = Alert.DurationCertainty.Unknown
            activePeriod(now - 1.hours, now + 1.hours)
            activePeriod(now + 23.hours, now + 25.hours)
            activePeriod(now + 47.hours, now + 49.hours)
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = listOf(route),
                stop = stop,
                affectedStops = listOf(stop),
                now = now,
            )
        }

        composeTestRule.onNodeWithText("Daily").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Until further notice").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("From").assertCanBeDisplayed()
        composeTestRule
            .onNode(hasTextMatching(Regex("9:41\\sAM – 11:41\\sAM", RegexOption.IGNORE_CASE)))
            .assertCanBeDisplayed()
    }

    @Test
    fun testRecurringSomeDays() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant(2026, Month.JANUARY, 23, 10, 41)

        val route = objects.route()
        val stop = objects.stop { name = "Park Street" }
        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            activePeriod(now - 1.hours, now + 1.hours)
            activePeriod(now + 47.hours, now + 49.hours)
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = listOf(route),
                stop = stop,
                affectedStops = listOf(stop),
                now = now,
            )
        }

        composeTestRule
            .onNode(hasTextMatching(Regex("(January 23|23 January) – (January 25|25 January)")))
            .assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Sunday, Friday").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("From").assertCanBeDisplayed()
        composeTestRule
            .onNode(hasTextMatching(Regex("9:41\\sAM – 11:41\\sAM", RegexOption.IGNORE_CASE)))
            .assertCanBeDisplayed()
    }

    @Test
    fun testRecurringWeekdays() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant(2026, Month.MAY, 4, 14, 38)

        val route = objects.route()
        val stop = objects.stop { name = "Park Street" }
        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            activePeriod(now - 1.hours, now + 1.hours)
            activePeriod(now + 1.days - 1.hours, now + 1.days + 1.hours)
            activePeriod(now + 2.days - 1.hours, now + 2.days + 1.hours)
            activePeriod(now + 3.days - 1.hours, now + 3.days + 1.hours)
            activePeriod(now + 4.days - 1.hours, now + 4.days + 1.hours)
            activePeriod(now + 7.days - 1.hours, now + 7.days + 1.hours)
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = listOf(route),
                stop = stop,
                affectedStops = listOf(stop),
                now = now,
            )
        }

        composeTestRule
            .onNode(hasTextMatching(Regex("(May 4|4 May) – (May 11|11 May)")))
            .assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Weekdays").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("From").assertCanBeDisplayed()
        composeTestRule
            .onNode(hasTextMatching(Regex("1:38\\sPM – 3:38\\sPM", RegexOption.IGNORE_CASE)))
            .assertCanBeDisplayed()
    }

    @Test
    fun testRecurringWeekends() {
        val objects = ObjectCollectionBuilder()

        val now = EasternTimeInstant(2026, Month.MAY, 3, 14, 38)

        val route = objects.route()
        val stop = objects.stop { name = "Park Street" }
        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            activePeriod(now - 1.hours, now + 1.hours)
            activePeriod(now + 6.days - 1.hours, now + 6.days + 1.hours)
            activePeriod(now + 7.days - 1.hours, now + 7.days + 1.hours)
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = listOf(route),
                stop = stop,
                affectedStops = listOf(stop),
                now = now,
            )
        }

        composeTestRule
            .onNode(hasTextMatching(Regex("(May 3|3 May) – (May 10|10 May)")))
            .assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Weekends").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("From").assertCanBeDisplayed()
        composeTestRule
            .onNode(hasTextMatching(Regex("1:38\\sPM – 3:38\\sPM", RegexOption.IGNORE_CASE)))
            .assertCanBeDisplayed()
    }

    @Test
    fun testRecurringStartTomorrowEndUnknown() {
        val objects = ObjectCollectionBuilder()
        val now = EasternTimeInstant.now()
        val tomorrow = now.serviceDate.plus(DatePeriod(days = 1))
        val overmorrow = tomorrow.plus(DatePeriod(days = 1))
        val alert = objects.alert {
            effect = Alert.Effect.StationClosure
            activePeriod(
                EasternTimeInstant(tomorrow, LocalTime(3, 0)),
                EasternTimeInstant(tomorrow, LocalTime(9, 0)),
            )
            activePeriod(
                EasternTimeInstant(overmorrow, LocalTime(3, 0)),
                EasternTimeInstant(overmorrow, LocalTime(9, 0)),
            )
            durationCertainty = Alert.DurationCertainty.Unknown
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = null,
                stop = null,
                affectedStops = emptyList(),
                now = now,
            )
        }

        composeTestRule
            .onNodeWithText("Starting tomorrow until further notice")
            .assertCanBeDisplayed()
    }

    @Test
    fun testRecurringStartLaterTodayEndUnknown() {
        val objects = ObjectCollectionBuilder()
        val today = EasternTimeInstant.now().serviceDate
        val now = EasternTimeInstant(today, LocalTime(18, 0))
        val tomorrow = today.plus(DatePeriod(days = 1))
        val overmorrow = tomorrow.plus(DatePeriod(days = 1))
        val alert = objects.alert {
            effect = Alert.Effect.StationClosure
            activePeriod(
                EasternTimeInstant(today, LocalTime(20, 0)),
                EasternTimeInstant(tomorrow, LocalTime(3, 0)),
            )
            activePeriod(
                EasternTimeInstant(tomorrow, LocalTime(20, 0)),
                EasternTimeInstant(overmorrow, LocalTime(3, 0)),
            )
            durationCertainty = Alert.DurationCertainty.Unknown
        }

        composeTestRule.setContent {
            AlertDetails(
                alert,
                line = null,
                routes = null,
                stop = null,
                affectedStops = emptyList(),
                now = now,
            )
        }

        composeTestRule
            .onNodeWithText("Starting tomorrow until further notice")
            .assertDoesNotExist()
        composeTestRule.onNodeWithText("Until further notice").assertCanBeDisplayed()
    }
}
