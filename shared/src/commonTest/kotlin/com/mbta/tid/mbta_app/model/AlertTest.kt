package com.mbta.tid.mbta_app.model

import com.mbta.tid.mbta_app.model.RoutePattern.Typicality
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.plus

class AlertTest {
    @Test
    fun `alert status is set properly`() {
        val objects = ObjectCollectionBuilder()
        val closureAlert = objects.alert { effect = Alert.Effect.StationClosure }
        val shuttleAlert = objects.alert { effect = Alert.Effect.Shuttle }
        val detourAlert = objects.alert { effect = Alert.Effect.Detour }
        val issueAlert = objects.alert { effect = Alert.Effect.ParkingIssue }

        assertEquals(StopAlertState.Suspension, closureAlert.alertState)
        assertEquals(StopAlertState.Shuttle, shuttleAlert.alertState)
        assertEquals(StopAlertState.Issue, detourAlert.alertState)
        assertEquals(StopAlertState.Issue, issueAlert.alertState)
    }

    @Test
    fun `alert significance is set properly`() {
        for (effect in Alert.Effect.entries) {
            val inherentlyStopSpecific =
                when (effect) {
                    Alert.Effect.DockClosure,
                    Alert.Effect.DockIssue -> true
                    Alert.Effect.StationClosure,
                    Alert.Effect.StationIssue -> true
                    Alert.Effect.StopClosure -> true
                    else -> false
                }
            for (specifiedStops in
                listOfNotNull(false.takeUnless { inherentlyStopSpecific }, true)) {
                val alert =
                    ObjectCollectionBuilder.Single.alert {
                        this.effect = effect
                        informedEntity(emptyList(), stop = "stop".takeIf { specifiedStops })
                    }
                val expectedSignificance =
                    when (effect) {
                        Alert.Effect.Detour,
                        Alert.Effect.SnowRoute ->
                            if (specifiedStops) AlertSignificance.Major
                            else AlertSignificance.Secondary
                        Alert.Effect.DockClosure -> AlertSignificance.Major
                        Alert.Effect.ElevatorClosure -> AlertSignificance.Accessibility
                        Alert.Effect.ParkingClosure -> AlertSignificance.Parking
                        Alert.Effect.ParkingIssue -> AlertSignificance.Parking
                        Alert.Effect.ServiceChange -> AlertSignificance.Secondary
                        Alert.Effect.Shuttle -> AlertSignificance.Major
                        Alert.Effect.StationClosure -> AlertSignificance.Major
                        Alert.Effect.StopClosure -> AlertSignificance.Major
                        Alert.Effect.Suspension -> AlertSignificance.Major
                        Alert.Effect.Cancellation -> AlertSignificance.Minor
                        Alert.Effect.TrackChange -> AlertSignificance.Minor
                        else -> AlertSignificance.None
                    }
                assertEquals(
                    expectedSignificance,
                    alert.intrinsicSignificance,
                    "significance for effect $effect with${if (specifiedStops) "" else "out"} specified stops",
                )
            }
        }
    }

    @Test
    fun `alert significance for delay alerts`() {
        val subwayDelaySevere =
            ObjectCollectionBuilder.Single.alert {
                effect = Alert.Effect.Delay
                severity = 10
                informedEntity(emptyList(), stop = "stop", routeType = RouteType.LIGHT_RAIL)
            }

        val crDelaySevere =
            ObjectCollectionBuilder.Single.alert {
                effect = Alert.Effect.Delay
                severity = 10
                informedEntity(emptyList(), stop = "stop", routeType = RouteType.COMMUTER_RAIL)
            }

        val ferryDelaySevere =
            ObjectCollectionBuilder.Single.alert {
                effect = Alert.Effect.Delay
                severity = 10
                informedEntity(emptyList(), stop = "stop", routeType = RouteType.FERRY)
            }

        val subwayDelayNotSevere =
            ObjectCollectionBuilder.Single.alert {
                this.effect = Alert.Effect.Delay
                severity = 0
                informedEntity(emptyList(), stop = "stop", routeType = RouteType.LIGHT_RAIL)
            }

        val busDelaySevere =
            ObjectCollectionBuilder.Single.alert {
                this.effect = Alert.Effect.Delay
                severity = 10
                informedEntity(emptyList(), stop = "stop", routeType = RouteType.BUS)
            }

        val singleTrackingDelayInfo =
            ObjectCollectionBuilder.Single.alert {
                effect = Alert.Effect.Delay
                severity = 1
                cause = Alert.Cause.SingleTracking
            }

        assertEquals(subwayDelaySevere.intrinsicSignificance, AlertSignificance.Minor)
        assertEquals(crDelaySevere.intrinsicSignificance, AlertSignificance.Minor)
        assertEquals(ferryDelaySevere.intrinsicSignificance, AlertSignificance.Minor)
        assertEquals(singleTrackingDelayInfo.intrinsicSignificance, AlertSignificance.Minor)
        assertEquals(subwayDelayNotSevere.intrinsicSignificance, AlertSignificance.None)
        assertEquals(busDelaySevere.intrinsicSignificance, AlertSignificance.None)
    }

    @Test
    fun `recurrenceRange daily on all days`() {
        val today = EasternTimeInstant(LocalDate(2026, 4, 13), LocalTime(3, 0, 0)).serviceDate
        val ninePM = LocalTime(21, 0)
        val endOfService = LocalTime(3, 0)
        val alert =
            ObjectCollectionBuilder.Single.alert {
                for (daysForward in 0..5) {
                    activePeriod(
                        EasternTimeInstant(today.plus(DatePeriod(days = daysForward)), ninePM),
                        EasternTimeInstant(
                            today.plus(DatePeriod(days = daysForward + 1)),
                            endOfService,
                        ),
                    )
                }
            }

        val recurrence =
            Alert.RecurrenceInfo(
                EasternTimeInstant(today, ninePM),
                EasternTimeInstant(today.plus(DatePeriod(days = 6)), endOfService),
                setOf(
                    DayOfWeek.MONDAY,
                    DayOfWeek.TUESDAY,
                    DayOfWeek.WEDNESDAY,
                    DayOfWeek.THURSDAY,
                    DayOfWeek.FRIDAY,
                    DayOfWeek.SATURDAY,
                ),
                endDayKnown = true,
            )

        assertEquals(recurrence, alert.recurrenceRange())
        assertTrue(recurrence.daily)
    }

    @Test
    fun `recurrenceRange end unknown`() {
        val today = EasternTimeInstant(LocalDate(2026, 4, 13), LocalTime(3, 0, 0)).serviceDate
        val ninePM = LocalTime(21, 0)
        val endOfService = LocalTime(3, 0)
        val alert =
            ObjectCollectionBuilder.Single.alert {
                durationCertainty = Alert.DurationCertainty.Unknown
                for (daysForward in 0..5) {
                    activePeriod(
                        EasternTimeInstant(today.plus(DatePeriod(days = daysForward)), ninePM),
                        EasternTimeInstant(
                            today.plus(DatePeriod(days = daysForward + 1)),
                            endOfService,
                        ),
                    )
                }
            }

        val recurrence =
            Alert.RecurrenceInfo(
                EasternTimeInstant(today, ninePM),
                EasternTimeInstant(today.plus(DatePeriod(days = 6)), endOfService),
                setOf(
                    DayOfWeek.MONDAY,
                    DayOfWeek.TUESDAY,
                    DayOfWeek.WEDNESDAY,
                    DayOfWeek.THURSDAY,
                    DayOfWeek.FRIDAY,
                    DayOfWeek.SATURDAY,
                ),
                endDayKnown = false,
            )
        assertEquals(recurrence, alert.recurrenceRange())
        assertTrue(recurrence.daily)
    }

    @Test
    fun `recurrenceRange selects specific days`() {
        val selectedDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY)
        val today = EasternTimeInstant.now().serviceDate
        val ninePM = LocalTime(21, 0)
        val endOfService = LocalTime(3, 0)
        val alert =
            ObjectCollectionBuilder.Single.alert {
                for (daysForward in 0..14) {
                    val serviceDate = today.plus(DatePeriod(days = daysForward))
                    if (serviceDate.dayOfWeek !in selectedDays) continue
                    activePeriod(
                        EasternTimeInstant(today.plus(DatePeriod(days = daysForward)), ninePM),
                        EasternTimeInstant(
                            today.plus(DatePeriod(days = daysForward + 1)),
                            endOfService,
                        ),
                    )
                }
            }

        val recurrence =
            Alert.RecurrenceInfo(
                alert.activePeriod.first().start,
                alert.activePeriod.last().end!!,
                selectedDays,
                endDayKnown = true,
            )
        assertEquals(recurrence, alert.recurrenceRange())
        assertFalse(recurrence.daily)
        assertFalse(recurrence.isWeekdays)
        assertFalse(recurrence.isWeekends)
    }

    @Test
    fun `recurrenceRange two sets of continuous week days `() {
        val selectedDays =
            setOf(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY,
            )
        val alert =
            ObjectCollectionBuilder.Single.alert {
                activePeriod(
                    EasternTimeInstant(LocalDate(2026, 4, 22), LocalTime(3, 0, 0)),
                    EasternTimeInstant(LocalDate(2026, 4, 25), LocalTime(3, 0, 0)),
                )
                activePeriod(
                    EasternTimeInstant(LocalDate(2026, 4, 27), LocalTime(3, 0, 0)),
                    EasternTimeInstant(LocalDate(2026, 5, 1), LocalTime(3, 0, 0)),
                )
            }
        val expectedInfo =
            Alert.RecurrenceInfo(
                alert.activePeriod.first().start,
                alert.activePeriod.last().end!!,
                selectedDays,
                endDayKnown = true,
            )
        assertEquals(expectedInfo, alert.recurrenceRange())
        assertFalse(expectedInfo.daily)
        assertTrue(expectedInfo.isWeekdays)
    }

    @Test
    fun `recurrenceRange identifies weekends`() {
        val selectedDays = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        val alert =
            ObjectCollectionBuilder.Single.alert {
                activePeriod(
                    EasternTimeInstant(LocalDate(2026, Month.MAY, 2), LocalTime(3, 0, 0)),
                    EasternTimeInstant(LocalDate(2026, Month.MAY, 4), LocalTime(3, 0, 0)),
                )
                activePeriod(
                    EasternTimeInstant(LocalDate(2026, Month.MAY, 9), LocalTime(3, 0, 0)),
                    EasternTimeInstant(LocalDate(2026, Month.MAY, 11), LocalTime(3, 0, 0)),
                )
            }
        val expectedInfo =
            Alert.RecurrenceInfo(
                alert.activePeriod.first().start,
                alert.activePeriod.last().end!!,
                selectedDays,
                endDayKnown = true,
            )
        assertEquals(expectedInfo, alert.recurrenceRange())
        assertFalse(expectedInfo.daily)
        assertTrue(expectedInfo.isWeekends)
    }

    @Test
    fun `recurrenceRange subset of continuous weekdays is still daily `() {

        val alert =
            ObjectCollectionBuilder.Single.alert {
                activePeriod(
                    EasternTimeInstant(LocalDate(2026, 4, 22), LocalTime(5, 0, 0)),
                    EasternTimeInstant(LocalDate(2026, 4, 22), LocalTime(9, 0, 0)),
                )
                activePeriod(
                    EasternTimeInstant(LocalDate(2026, 4, 23), LocalTime(5, 0, 0)),
                    EasternTimeInstant(LocalDate(2026, 4, 23), LocalTime(9, 0, 0)),
                )
                activePeriod(
                    EasternTimeInstant(LocalDate(2026, 4, 24), LocalTime(5, 0, 0)),
                    EasternTimeInstant(LocalDate(2026, 4, 24), LocalTime(9, 0, 0)),
                )
            }

        assertTrue(alert.recurrenceRange()!!.daily)
    }

    @Test
    fun `alert significance limited for upcoming and past alerts`() {
        val objects = ObjectCollectionBuilder()
        val alertStart = EasternTimeInstant.now()
        val alertEnd = alertStart + 2.hours
        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            activePeriod(alertStart, alertEnd)
        }

        assertEquals(AlertSignificance.Major, alert.intrinsicSignificance)
        assertEquals(AlertSignificance.None, alert.significance(atTime = alertStart - 25.hours))
        assertEquals(
            AlertSignificance.Secondary,
            alert.significance(atTime = alertStart - 12.hours),
        )
        assertEquals(AlertSignificance.Major, alert.significance(atTime = alertStart))
        assertEquals(AlertSignificance.Major, alert.significance(atTime = alertEnd + 1.minutes))
    }

    @Test
    fun `filter filters alerts to matching stops routes and directions`() {
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val stop = objects.stop()

        val alertMatch = objects.alert {
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                route = route.id.idText,
                stop = stop.id,
                directionId = 0,
            )
        }
        val alertMatchNoDirection = objects.alert {
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                route = route.id.idText,
                stop = stop.id,
                directionId = null,
            )
        }
        val alertDifferentRoute = objects.alert {
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                route = "other_route",
                stop = stop.id,
                directionId = 0,
            )
        }
        val alertDifferentStop = objects.alert {
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                route = route.id.idText,
                stop = "other_stop",
                directionId = 0,
            )
        }
        val alertDifferentDirection = objects.alert {
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                route = route.id.idText,
                stop = stop.id,
                directionId = 1,
            )
        }
        val filteredList =
            Alert.applicableAlerts(
                listOf(
                    alertMatch,
                    alertMatchNoDirection,
                    alertDifferentRoute,
                    alertDifferentStop,
                    alertDifferentDirection,
                ),
                0,
                listOf(route.id),
                route.type,
                setOf(stop.id),
                tripId = null,
            )

        assertEquals(listOf(alertMatch, alertMatchNoDirection), filteredList)
    }

    @Test
    fun `filters applicable alerts`() {
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop()
        val route = objects.route { sortOrder = 1 }

        val validAlert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity(route = route.id.idText, routeType = route.type, stop = stop.id)
        }
        val invalidAlert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Exit, Alert.InformedEntity.Activity.Ride),
                route = "wrong",
                routeType = route.type,
                stop = "wrong",
            )
        }
        assertEquals(
            Alert.applicableAlerts(
                listOf(validAlert, invalidAlert),
                0,
                listOf(route.id),
                route.type,
                setOf(stop.id),
                tripId = null,
            ),
            listOf(validAlert),
        )
    }

    @Test
    fun `filters out alerts without Board activity`() {
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop()
        val route = objects.route { sortOrder = 1 }

        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Exit, Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                routeType = route.type,
                stop = stop.id,
            )
        }
        assertEquals(
            Alert.applicableAlerts(
                listOf(alert),
                0,
                listOf(route.id),
                route.type,
                setOf(stop.id),
                tripId = null,
            ),
            emptyList(),
        )
    }

    @Test
    fun `filters out alerts with non-matching route ID`() {
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop()
        val route = objects.route { sortOrder = 1 }

        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity(route = "not matching", routeType = route.type, stop = stop.id)
        }
        assertEquals(
            Alert.applicableAlerts(
                listOf(alert),
                0,
                listOf(route.id),
                route.type,
                setOf(stop.id),
                tripId = null,
            ),
            emptyList(),
        )
    }

    @Test
    fun `filters out alerts with non-matching stop ID`() {
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop()
        val route = objects.route { sortOrder = 1 }

        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity(
                route = route.id.idText,
                routeType = route.type,
                stop = "not matching",
            )
        }
        assertEquals(
            Alert.applicableAlerts(
                listOf(alert),
                0,
                listOf(route.id),
                route.type,
                setOf(stop.id),
                tripId = null,
            ),
            emptyList(),
        )
    }

    @Test
    fun `filters out alerts with non-matching route type`() {
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop()
        val route = objects.route {
            sortOrder = 1
            type = RouteType.COMMUTER_RAIL
        }

        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity(route = null, routeType = route.type, stop = stop.id)
        }
        val otherModeAlert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity(route = null, routeType = RouteType.BUS, stop = stop.id)
        }
        assertEquals(
            Alert.applicableAlerts(
                listOf(alert, otherModeAlert),
                0,
                listOf(route.id),
                route.type,
                setOf(stop.id),
                tripId = null,
            ),
            listOf(alert),
        )
    }

    @Test
    fun `filters to route only when not given set of stops`() {
        val objects = ObjectCollectionBuilder()
        val route = objects.route { sortOrder = 1 }
        val otherRoute = objects.route { sortOrder = 1 }

        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                route = route.id.idText,
                routeType = route.type,
                stop = "not matching",
            )
        }

        val otherAlert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                route = otherRoute.id.idText,
                routeType = otherRoute.type,
                stop = "not matching",
            )
        }
        assertEquals(
            listOf(alert),
            Alert.applicableAlerts(
                listOf(alert, otherAlert),
                directionId = 0,
                listOf(route.id),
                routeType = route.type,
                stopIds = null,
                tripId = null,
            ),
        )
    }

    @Test
    fun `downstreamAlerts returns alerts for all downstream alerting stops`() {
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val targetStop = objects.stop()
        val stopWithBoardAlert = objects.stop()
        val firstStopWithRideAlert = objects.stop()
        val secondStopWithRideAlert = objects.stop()

        val alertRideTargetStop = objects.alert {
            effect = Alert.Effect.ServiceChange
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = targetStop.id,
                directionId = 0,
            )
        }

        val alertBoard = objects.alert {
            effect = Alert.Effect.ServiceChange
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                route = route.id.idText,
                stop = stopWithBoardAlert.id,
                directionId = 0,
            )
        }
        val firstRideAlert = objects.alert {
            effect = Alert.Effect.ServiceChange
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = firstStopWithRideAlert.id,
                directionId = null,
            )
        }

        val secondRideAlert = objects.alert {
            effect = Alert.Effect.ServiceChange
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = secondStopWithRideAlert.id,
                directionId = null,
            )
        }

        val trip = objects.trip {
            routeId = route.id.idText
            directionId = 0
            stopIds =
                listOf(
                    targetStop.id,
                    stopWithBoardAlert.id,
                    firstStopWithRideAlert.id,
                    secondStopWithRideAlert.id,
                )
        }

        val downstreamAlerts =
            Alert.downstreamAlerts(
                listOf(alertRideTargetStop, alertBoard, firstRideAlert, secondRideAlert),
                trip,
                route.type,
                setOf(targetStop.id),
            )

        assertEquals(listOf(firstRideAlert, secondRideAlert), downstreamAlerts)
    }

    @Test
    fun `downstreamAlerts returns alerts for all downstream alerting stops before suspension`() {
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val targetStop = objects.stop()
        val stopWithBoardAlert = objects.stop()
        val firstStopWithRideAlert = objects.stop()
        val secondStopWithRideAlert = objects.stop()
        val thirdStopWithRideAlert = objects.stop()

        val alertRideTargetStop = objects.alert {
            effect = Alert.Effect.ServiceChange
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = targetStop.id,
                directionId = 0,
            )
        }

        val alertBoard = objects.alert {
            effect = Alert.Effect.ServiceChange
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                route = route.id.idText,
                stop = stopWithBoardAlert.id,
                directionId = 0,
            )
        }
        val firstRideAlert = objects.alert {
            effect = Alert.Effect.ServiceChange
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = firstStopWithRideAlert.id,
                directionId = null,
            )
        }

        val secondRideAlert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = secondStopWithRideAlert.id,
                directionId = null,
            )
        }

        val thirdRideAlert = objects.alert {
            effect = Alert.Effect.ServiceChange
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = thirdStopWithRideAlert.id,
                directionId = null,
            )
        }

        val trip = objects.trip {
            routeId = route.id.idText
            directionId = 0
            stopIds =
                listOf(
                    targetStop.id,
                    stopWithBoardAlert.id,
                    firstStopWithRideAlert.id,
                    secondStopWithRideAlert.id,
                    thirdRideAlert.id,
                )
        }

        val downstreamAlerts =
            Alert.downstreamAlerts(
                listOf(
                    alertRideTargetStop,
                    alertBoard,
                    firstRideAlert,
                    secondRideAlert,
                    thirdRideAlert,
                ),
                trip,
                route.type,
                setOf(targetStop.id),
            )

        assertEquals(listOf(firstRideAlert, secondRideAlert), downstreamAlerts)
    }

    @Test
    fun `downstreamAlerts returns mode-specific alert for first downstream alerting stop`() {
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val targetStop = objects.stop()
        val stopWithBoardAlert = objects.stop()
        val firstStopWithRideAlert = objects.stop()
        val secondStopWithRideAlert = objects.stop()

        val alert = objects.alert {
            effect = Alert.Effect.ServiceChange
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Ride),
                routeType = route.type,
                stop = firstStopWithRideAlert.id,
                directionId = null,
            )
        }

        val trip = objects.trip {
            routeId = route.id.idText
            directionId = 0
            stopIds =
                listOf(
                    targetStop.id,
                    stopWithBoardAlert.id,
                    firstStopWithRideAlert.id,
                    secondStopWithRideAlert.id,
                )
        }

        val downstreamAlerts =
            Alert.downstreamAlerts(listOf(alert), trip, route.type, setOf(targetStop.id))

        assertEquals(listOf(alert), downstreamAlerts)
    }

    @Test
    fun `downstreamAlerts excludes alerts affecting the target stop`() {
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val targetStop = objects.stop()
        val downstreamStop1 = objects.stop()
        val downstreamStop2 = objects.stop()

        val alertAllStops = objects.alert {
            effect = Alert.Effect.ServiceChange
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board, Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = targetStop.id,
                directionId = 0,
            )
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board, Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = downstreamStop1.id,
                directionId = 0,
            )
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board, Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = downstreamStop2.id,
                directionId = 0,
            )
        }

        val alertDownstream2Only = objects.alert {
            effect = Alert.Effect.ServiceChange
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = downstreamStop2.id,
                directionId = 0,
            )
        }

        val trip = objects.trip {
            routeId = route.id.idText
            directionId = 0
            stopIds = listOf(targetStop.id, downstreamStop1.id, downstreamStop2.id)
        }

        val downstreamAlerts =
            Alert.downstreamAlerts(
                listOf(alertAllStops, alertDownstream2Only),
                trip,
                route.type,
                setOf(targetStop.id),
            )

        assertEquals(listOf(alertDownstream2Only), downstreamAlerts)
    }

    @Test
    fun `downstreamAlerts ignores alert without stops specified`() {
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val targetStop = objects.stop()
        val nextStop = objects.stop()

        val alert = objects.alert {
            effect = Alert.Effect.ServiceChange
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                route = route.id.idText,
                directionId = null,
            )
        }

        val trip = objects.trip {
            routeId = route.id.idText
            directionId = 0
            stopIds = listOf(targetStop.id, nextStop.id)
        }

        val downstreamAlerts =
            Alert.downstreamAlerts(listOf(alert), trip, route.type, setOf(targetStop.id))

        assertEquals(listOf(), downstreamAlerts)
    }

    @Test
    fun `elevatorAlerts matches relevant accessibility alerts`() {
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop()

        val elevatorAlert = objects.alert {
            effect = Alert.Effect.ElevatorClosure
            informedEntity(
                listOf(Alert.InformedEntity.Activity.UsingWheelchair),
                stop = stop.id,
            )
        }
        val serviceAlert = objects.alert {
            effect = Alert.Effect.NoService
            informedEntity(listOf(Alert.InformedEntity.Activity.Board), stop = stop.id)
        }

        val alerts = Alert.elevatorAlerts(listOf(serviceAlert, elevatorAlert), setOf(stop.id))

        assertEquals(listOf(elevatorAlert), alerts)
    }

    @Test
    fun `parkingAlerts matches relevant parking alerts`() {
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop()

        val parkingAlert = objects.alert {
            effect = Alert.Effect.ParkingClosure
            informedEntity(
                listOf(Alert.InformedEntity.Activity.ParkCar),
                stop = stop.id,
            )
        }
        val serviceAlert = objects.alert {
            effect = Alert.Effect.NoService
            informedEntity(listOf(Alert.InformedEntity.Activity.Board), stop = stop.id)
        }

        val alerts = Alert.parkingAlerts(listOf(serviceAlert, parkingAlert), setOf(stop.id))

        assertEquals(listOf(parkingAlert), alerts)
    }

    @Test
    fun `alertsDownstreamForPatterns returns alert for downstream stop `() {
        val objects = ObjectCollectionBuilder()

        val route = objects.route()
        val park = objects.stop { id = "park" }
        val alewife = objects.stop { id = "alewife" }
        val shawmut = objects.stop { id = "shawmut" }
        val ashmont = objects.stop { id = "ashmont" }
        val quincyAdams = objects.stop { id = "quincy_adams" }
        val braintree = objects.stop { id = "braintree" }
        val routePatternAshmont =
            objects.routePattern(route) {
                directionId = 0
                representativeTrip {
                    directionId = 0
                    headsign = "Ashmont"
                    stopIds = listOf(alewife.id, park.id, shawmut.id, ashmont.id)
                }
            }
        val routePatternBraintree =
            objects.routePattern(route) {
                directionId = 0
                representativeTrip {
                    directionId = 0
                    headsign = "Braintree"
                    stopIds = listOf(alewife.id, park.id, quincyAdams.id, braintree.id)
                }
            }

        val routePatternAlewife =
            objects.routePattern(route) {
                directionId = 1
                representativeTrip {
                    directionId = 1
                    headsign = "Alewife"
                    stopIds = listOf(braintree.id, quincyAdams.id, park.id, alewife.id)
                }
            }

        val time = EasternTimeInstant.now()

        val tripBraintree = objects.trip(routePatternBraintree)
        val scheduleBraintree = objects.schedule {
            trip = tripBraintree
            departureTime = time + 2.minutes
        }
        val upcomingTripBraintree = objects.upcomingTrip(scheduleBraintree)

        val tripAshmont = objects.trip(routePatternAshmont)
        val scheduleAshmont = objects.schedule {
            trip = tripAshmont
            departureTime = time + 10.minutes
        }
        val upcomingTripAshmont = objects.upcomingTrip(scheduleAshmont)

        val tripAlewife = objects.trip(routePatternAlewife)
        val scheduleAlewife = objects.schedule {
            trip = tripAlewife
            departureTime = time + 10.minutes
        }
        val upcomingTripAlewife = objects.upcomingTrip(scheduleAlewife)

        val shawmutClosureAlert = objects.alert {
            effect = Alert.Effect.StationClosure
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board, Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = shawmut.id,
            )
        }

        val ashmontShuttleAlert = objects.alert {
            effect = Alert.Effect.Shuttle
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board, Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = ashmont.id,
            )
        }
        val alewifeShuttleAlert = objects.alert {
            id = "alewife_alert_id"
            effect = Alert.Effect.Shuttle
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board, Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = alewife.id,
            )
        }

        val parkShuttleAlert = objects.alert {
            id = "park_alert_id"
            effect = Alert.Effect.Shuttle
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board, Alert.InformedEntity.Activity.Ride),
                route = route.id.idText,
                stop = park.id,
            )
        }

        val global =
            GlobalResponse(
                objects,
                mapOf(Pair(park.id, listOf(routePatternAshmont.id, routePatternBraintree.id))),
            )
        val southboundDownstreamAlerts =
            Alert.alertsDownstreamForPatterns(
                alerts =
                    listOf(
                        ashmontShuttleAlert,
                        shawmutClosureAlert,
                        parkShuttleAlert,
                        alewifeShuttleAlert,
                    ),
                patterns = listOf(routePatternAshmont, routePatternBraintree),
                route.type,
                targetStopWithChildren = setOf(park.id),
                tripsById = global.trips,
            )
        // ashmont alert not included b/c only first downstream alert on pattern returned
        assertEquals(listOf(shawmutClosureAlert, ashmontShuttleAlert), southboundDownstreamAlerts)

        val northboundDownstreamAlerts =
            Alert.alertsDownstreamForPatterns(
                alerts =
                    listOf(
                        ashmontShuttleAlert,
                        shawmutClosureAlert,
                        parkShuttleAlert,
                        alewifeShuttleAlert,
                    ),
                patterns = listOf(routePatternAlewife),
                route.type,
                targetStopWithChildren = setOf(park.id),
                tripsById = global.trips,
            )
        assertEquals(listOf(alewifeShuttleAlert), northboundDownstreamAlerts)
    }

    @Test
    fun `alertsDownstreamForPatterns excludes alert for stop on canonical-only pattern`() {
        val objects = ObjectCollectionBuilder()

        val route = objects.route()
        val target = objects.stop { id = "target" }
        val canonicalOnlyDownstream = objects.stop { id = "longterm closure" }
        val stillDownstream = objects.stop { id = "still downstream" }

        val routePatternCanonicalOnly =
            objects.routePattern(route) {
                directionId = 0
                representativeTrip {
                    directionId = 0
                    headsign = "Still Downstream"
                    stopIds = listOf(target.id, canonicalOnlyDownstream.id, stillDownstream.id)
                }
                typicality = Typicality.CanonicalOnly
            }
        val routePatternTypical =
            objects.routePattern(route) {
                directionId = 0
                representativeTrip {
                    directionId = 0
                    headsign = "Still Downstream"
                    stopIds = listOf(target.id, stillDownstream.id)
                }
            }

        val canonicalOnlyStopAlert = objects.alert {
            id = "alert_id"
            effect = Alert.Effect.StopClosure
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board, Alert.InformedEntity.Activity.Exit),
                route = route.id.idText,
                stop = canonicalOnlyDownstream.id,
            )
        }

        val global =
            GlobalResponse(
                objects,
                mapOf(
                    Pair(target.id, listOf(routePatternTypical.id, routePatternCanonicalOnly.id)),
                    Pair(canonicalOnlyDownstream.id, listOf(routePatternCanonicalOnly.id)),
                    Pair(
                        stillDownstream.id,
                        listOf(routePatternTypical.id, routePatternCanonicalOnly.id),
                    ),
                ),
            )
        val downstreamAlerts =
            Alert.alertsDownstreamForPatterns(
                alerts = listOf(canonicalOnlyStopAlert),
                patterns = listOf(routePatternTypical, routePatternCanonicalOnly),
                RouteType.HEAVY_RAIL,
                targetStopWithChildren = setOf(target.id),
                tripsById = global.trips,
            )

        assertEquals(listOf(), downstreamAlerts)
    }

    @Test
    fun `allClear correct for active period`() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val active = objects.alert {
            activePeriod(now - 5.minutes, now + 5.minutes)
        }
        val allClear = objects.alert {
            activePeriod(now - 10.minutes, now - 5.minutes)
        }
        assertFalse { active.allClear(now) }
        assertTrue { allClear.allClear(now) }
    }

    @Test
    fun `currentOrNextPeriod finds current or next period`() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val upcoming = objects.alert {
            activePeriod(now - 2.hours, now - 1.hours)
            activePeriod(now + 1.hours, now + 2.hours)
        }
        val active = objects.alert {
            activePeriod(now - 1.hours, now + 1.hours)
        }

        assertEquals(upcoming.activePeriod[1], upcoming.currentOrNextPeriod(now))
        assertEquals(active.activePeriod[0], active.currentOrNextPeriod(now))
    }

    @Test
    fun `anyInformedEntityMatches route`() {
        val objects = ObjectCollectionBuilder()

        val alert = objects.alert {
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                routeType = RouteType.BUS,
            )
        }

        assertTrue(
            alert.anyInformedEntityMatches(
                routeId = Matcher.Data(Route.Id("1")),
                routeType = Matcher.Data(RouteType.BUS),
            ),
        )
        assertFalse(
            alert.anyInformedEntityMatches(
                routeId = Matcher.Data(Route.Id("CR")),
                routeType = Matcher.Data(RouteType.COMMUTER_RAIL),
            ),
        )
    }

    @Test
    fun `trackChangeAlert matches stop-wide alerts for any trip`() {
        val objects = ObjectCollectionBuilder()
        val now = EasternTimeInstant.now()
        val alert = objects.alert {
            effect = Alert.Effect.TrackChange
            informedEntity(
                routeType = RouteType.COMMUTER_RAIL,
                directionId = 0,
                route = "CR-Providence",
                stop = "place-bbsta",
            )
        }
        fun find(
            tripId: String = "trip",
            directionId: Int = 0,
            routeId: String = "CR-Providence",
            stopIds: Set<String> = setOf("place-bbsta", "child"),
        ) =
            Alert.trackChangeAlert(
                listOf(alert),
                now,
                directionId,
                Route.Id(routeId),
                stopIds,
                tripId,
            )

        assertEquals(alert, find())
        assertEquals(alert, find(tripId = "other trip"))
        assertNull(find(directionId = 1))
        assertNull(find(routeId = "CR-Franklin"))
        assertNull(find(stopIds = setOf("place-sstat")))
    }

    @Test
    fun `trackChangeAlert only matches specified trips`() {
        val objects = ObjectCollectionBuilder()
        val now = EasternTimeInstant.now()
        val alert = objects.alert {
            effect = Alert.Effect.TrackChange
            informedEntity(route = "CR-Providence", stop = "place-bbsta", trip = "trip1")
            informedEntity(route = "CR-Providence", stop = "place-bbsta", trip = "trip2")
        }
        fun find(tripId: String) =
            Alert.trackChangeAlert(
                listOf(alert),
                now,
                0,
                Route.Id("CR-Providence"),
                setOf("place-bbsta"),
                tripId,
            )

        assertEquals(alert, find("trip1"))
        assertEquals(alert, find("trip2"))
        assertNull(find("trip3"))
    }

    @Test
    fun `trackChangeAlert is checked at the scheduled time`() {
        val objects = ObjectCollectionBuilder()
        val now = EasternTimeInstant.now()
        val alert = objects.alert {
            effect = Alert.Effect.TrackChange
            activePeriod(now + 1.hours, now + 2.hours)
            informedEntity(route = "CR-Providence", stop = "place-bbsta")
        }
        fun find(time: EasternTimeInstant?) =
            Alert.trackChangeAlert(
                listOf(alert),
                time,
                0,
                Route.Id("CR-Providence"),
                setOf("place-bbsta"),
                "trip",
            )

        assertNull(find(now))
        assertEquals(alert, find(now + 90.minutes))
        assertNull(find(now + 3.hours))
        assertNull(find(null))
    }

    @Test
    fun `trackChangeAlert ignores other effects`() {
        val objects = ObjectCollectionBuilder()
        val alert = objects.alert {
            effect = Alert.Effect.Delay
            informedEntity(route = "CR-Providence", stop = "place-bbsta")
        }

        assertNull(
            Alert.trackChangeAlert(
                listOf(alert),
                EasternTimeInstant.now(),
                0,
                Route.Id("CR-Providence"),
                setOf("place-bbsta"),
                "trip",
            ),
        )
    }
}
