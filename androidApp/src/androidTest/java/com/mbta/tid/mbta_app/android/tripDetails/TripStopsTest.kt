package com.mbta.tid.mbta_app.android.tripDetails

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.mbta.tid.mbta_app.android.testUtils.assertCanBeDisplayed
import com.mbta.tid.mbta_app.android.util.TripRouteAccents
import com.mbta.tid.mbta_app.model.Alert
import com.mbta.tid.mbta_app.model.AlertSummaryEntity
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.Prediction
import com.mbta.tid.mbta_app.model.Schedule
import com.mbta.tid.mbta_app.model.Stop
import com.mbta.tid.mbta_app.model.TripDetailsStopList
import com.mbta.tid.mbta_app.model.UpcomingFormat
import com.mbta.tid.mbta_app.model.Vehicle
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.tripDetailsPage.TripHeaderSpec
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.Test

class TripStopsTest {
    @get:Rule val composeTestRule = createComposeRule(effectContext = UnconfinedTestDispatcher())

    @Test
    fun testDisplaysSplitStops() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val pattern = objects.routePattern(route)
        val trip = objects.trip(pattern)

        val stop1 = objects.stop { name = "Stop A" }
        val stop2 = objects.stop { name = "Stop B" }
        val stop3Target = objects.stop { name = "Stop C" }
        val stop4 = objects.stop { name = "Stop D" }
        val stop5 = objects.stop { name = "Stop E" }

        val vehicle = objects.vehicle {
            tripId = trip.id
            routeId = route.id.idText
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            stopId = stop1.id
        }

        fun makeSchedule(stop: Stop) = objects.schedule {
            routeId = route.id.idText
            stopId = stop.id
            this.trip = trip
        }

        var predictionTime = now
        fun makePrediction(schedule: Schedule): Prediction {
            predictionTime += 5.seconds
            return objects.prediction(schedule) {
                departureTime = predictionTime
                vehicleId = vehicle.id
            }
        }

        val schedule1 = makeSchedule(stop1)
        val prediction1 = makePrediction(schedule1)
        val schedule2 = makeSchedule(stop2)
        val prediction2 = makePrediction(schedule2)
        val schedule3 = makeSchedule(stop3Target)
        val prediction3 = makePrediction(schedule3)
        val schedule4 = makeSchedule(stop4)
        val prediction4 = makePrediction(schedule4)
        val schedule5 = makeSchedule(stop5)
        val prediction5 = makePrediction(schedule5)

        val stops =
            TripDetailsStopList(
                trip,
                listOf(
                    TripDetailsStopList.Entry(
                        stop1,
                        stopSequence = 1,
                        disruption = null,
                        schedule1,
                        prediction1,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop2,
                        stopSequence = 2,
                        disruption = null,
                        schedule2,
                        prediction2,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop3Target,
                        stopSequence = 3,
                        disruption = null,
                        schedule3,
                        prediction3,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop4,
                        stopSequence = 4,
                        disruption = null,
                        schedule4,
                        prediction4,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop5,
                        stopSequence = 5,
                        disruption = null,
                        schedule5,
                        prediction5,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                ),
            )

        composeTestRule.setContent {
            TripStops(
                targetId = stop3Target.id,
                stops,
                stopSequence = 1,
                TripHeaderSpec.VehicleOnTrip(vehicle, stop1, null, false),
                now,
                onTapLink = {},
                onOpenAlertDetails = {},
                route = route,
                routeAccents = TripRouteAccents(route),
                global = GlobalResponse(objects),
            )
        }

        composeTestRule
            .onNodeWithText("2 stops away", useUnmergedTree = true)
            .assertCanBeDisplayed()
        composeTestRule.onNodeWithText(stop3Target.name).assertCanBeDisplayed()
        composeTestRule.onNodeWithText(stop5.name).assertCanBeDisplayed()
    }

    private fun transferStopList(
        objects: ObjectCollectionBuilder,
    ): Pair<TripDetailsStopList, Map<String, Stop>> {
        val route = objects.route()
        val trip = objects.trip { routeId = route.id.idText }
        val transferTrip1 = objects.trip { routeId = route.id.idText }
        val transferTrip2 = objects.trip { routeId = route.id.idText }
        val transferTrip3 = objects.trip { routeId = route.id.idText }
        val stops =
            listOf("A", "B", "C", "D", "E").associateWith { objects.stop { name = "Stop $it" } }

        fun entry(stop: Stop, stopSequence: Int) =
            TripDetailsStopList.Entry(
                stop,
                stopSequence,
                disruption = null,
                schedule = null,
                prediction = null,
                vehicle = null,
                routes = emptyList(),
            )

        val stopList =
            TripDetailsStopList(
                trip,
                listOf(entry(stops.getValue("A"), 1), entry(stops.getValue("B"), 2)),
                transfers =
                    listOf(
                        TripDetailsStopList(transferTrip1, listOf(entry(stops.getValue("C"), 1))),
                        TripDetailsStopList(
                            transferTrip2,
                            listOf(
                                entry(stops.getValue("D"), 1),
                                entry(stops.getValue("A"), 2),
                                entry(stops.getValue("E"), 3),
                            ),
                        ),
                        TripDetailsStopList(transferTrip3, listOf(entry(stops.getValue("E"), 1))),
                    ),
            )
        return stopList to stops
    }

    @Test
    fun testDisplaysTransfersUntilLoopBackToTarget() {
        val objects = ObjectCollectionBuilder()
        val (stopList, stops) = transferStopList(objects)
        val route = objects.routes.values.single()

        composeTestRule.setContent {
            TripStops(
                targetId = stops.getValue("A").id,
                stopList,
                stopSequence = 1,
                TripHeaderSpec.NoVehicle,
                EasternTimeInstant.now(),
                onTapLink = {},
                onOpenAlertDetails = {},
                route = route,
                routeAccents = TripRouteAccents(route),
                global = GlobalResponse(objects),
                showTransfers = true,
            )
        }

        composeTestRule.onNodeWithText("Stop B").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Stop C").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Stop D").assertCanBeDisplayed()
        composeTestRule.onAllNodesWithText("Stop A").assertCountEquals(2)
        composeTestRule.onNodeWithText("Stop E").assertDoesNotExist()
    }

    @Test
    fun testHidesTransfersWhenDisabled() {
        val objects = ObjectCollectionBuilder()
        val (stopList, stops) = transferStopList(objects)
        val route = objects.routes.values.single()

        composeTestRule.setContent {
            TripStops(
                targetId = stops.getValue("A").id,
                stopList,
                stopSequence = 1,
                TripHeaderSpec.NoVehicle,
                EasternTimeInstant.now(),
                onTapLink = {},
                onOpenAlertDetails = {},
                route = route,
                routeAccents = TripRouteAccents(route),
                global = GlobalResponse(objects),
            )
        }

        composeTestRule.onNodeWithText("Stop B").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Stop C").assertDoesNotExist()
        composeTestRule.onNodeWithText("Stop D").assertDoesNotExist()
        composeTestRule.onNodeWithText("Stop E").assertDoesNotExist()
    }

    @Test
    fun testDisplaysUnsplitStops() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val pattern = objects.routePattern(route)
        val trip = objects.trip(pattern)

        val stopTarget = objects.stop()
        val stop1 = objects.stop { name = "Stop A" }
        val stop2 = objects.stop { name = "Stop B" }
        val stop3 = objects.stop { name = "Stop C" }

        val vehicle = objects.vehicle {
            tripId = trip.id
            routeId = route.id.idText
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            stopId = stop1.id
        }

        fun makeSchedule(stop: Stop) = objects.schedule {
            routeId = route.id.idText
            stopId = stop.id
            this.trip = trip
        }

        var predictionTime = now
        fun makePrediction(schedule: Schedule): Prediction {
            predictionTime += 5.seconds
            return objects.prediction(schedule) {
                departureTime = predictionTime
                vehicleId = vehicle.id
            }
        }

        val schedule1 = makeSchedule(stop1)
        val prediction1 = makePrediction(schedule1)
        val schedule2 = makeSchedule(stop2)
        val prediction2 = makePrediction(schedule2)
        val schedule3 = makeSchedule(stop3)
        val prediction3 = makePrediction(schedule3)

        val stops =
            TripDetailsStopList(
                trip,
                listOf(
                    TripDetailsStopList.Entry(
                        stop1,
                        stopSequence = 1,
                        disruption = null,
                        schedule1,
                        prediction1,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop2,
                        stopSequence = 2,
                        disruption = null,
                        schedule2,
                        prediction2,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop3,
                        stopSequence = 3,
                        disruption = null,
                        schedule3,
                        prediction3,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                ),
            )

        composeTestRule.setContent {
            TripStops(
                targetId = stopTarget.id,
                stops,
                stopSequence = 0,
                TripHeaderSpec.VehicleOnTrip(vehicle, stop1, null, false),
                now,
                onTapLink = {},
                onOpenAlertDetails = {},
                route = route,
                routeAccents = TripRouteAccents(route),
                global = GlobalResponse(objects),
            )
        }

        composeTestRule.onNodeWithText(stop1.name).assertCanBeDisplayed()
        composeTestRule.onNodeWithText(stop2.name).assertCanBeDisplayed()
        composeTestRule.onNodeWithText(stop3.name).assertCanBeDisplayed()
    }

    @Test
    fun testTargetHidden() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val pattern = objects.routePattern(route)
        val trip = objects.trip(pattern)

        val stop1 = objects.stop { name = "Stop A" }
        val stop2 = objects.stop { name = "Stop B" }

        val vehicle = objects.vehicle {
            tripId = trip.id
            routeId = route.id.idText
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            stopId = stop1.id
        }

        fun makeSchedule(stop: Stop) = objects.schedule {
            routeId = route.id.idText
            stopId = stop.id
            this.trip = trip
        }

        var predictionTime = now
        fun makePrediction(schedule: Schedule): Prediction {
            predictionTime += 5.seconds
            return objects.prediction(schedule) {
                departureTime = predictionTime
                vehicleId = vehicle.id
            }
        }

        val schedule1 = makeSchedule(stop1)
        val prediction1 = makePrediction(schedule1)
        val schedule2 = makeSchedule(stop2)
        val prediction2 = makePrediction(schedule2)

        val firstStop: TripDetailsStopList.Entry =
            TripDetailsStopList.Entry(
                stop1,
                stopSequence = 1,
                disruption = null,
                schedule1,
                prediction1,
                vehicle = vehicle,
                routes = listOf(route),
            )
        val stops =
            TripDetailsStopList(
                trip,
                listOf(
                    firstStop,
                    TripDetailsStopList.Entry(
                        stop2,
                        stopSequence = 2,
                        disruption = null,
                        schedule2,
                        prediction2,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                ),
                startTerminalEntry = firstStop,
            )

        composeTestRule.setContent {
            TripStops(
                targetId = stop1.id,
                stops,
                stopSequence = 1,
                TripHeaderSpec.Scheduled(stop1, firstStop),
                now,
                onTapLink = {},
                onOpenAlertDetails = {},
                route = route,
                routeAccents = TripRouteAccents(route),
                global = GlobalResponse(objects),
            )
        }

        composeTestRule.onNodeWithText(stop1.name).assertDoesNotExist()
    }

    @Test
    fun testFirstStopSeparated() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val pattern = objects.routePattern(route)
        val trip = objects.trip(pattern)

        val stop1 = objects.stop { name = "Stop A" }
        val stop2 = objects.stop { name = "Stop B" }
        val stop3 = objects.stop { name = "Stop C" }

        val vehicle = objects.vehicle {
            tripId = "different"
            routeId = route.id.idText
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            stopId = stop1.id
        }

        fun makeSchedule(stop: Stop) = objects.schedule {
            routeId = route.id.idText
            stopId = stop.id
            this.trip = trip
        }

        var predictionTime = now
        fun makePrediction(schedule: Schedule): Prediction {
            predictionTime += 5.seconds
            return objects.prediction(schedule) {
                departureTime = predictionTime
                vehicleId = vehicle.id
            }
        }

        val schedule1 = makeSchedule(stop1)
        val prediction1 = makePrediction(schedule1)
        val schedule2 = makeSchedule(stop2)
        val prediction2 = makePrediction(schedule2)
        val schedule3 = makeSchedule(stop3)
        val prediction3 = makePrediction(schedule3)

        val firstStop: TripDetailsStopList.Entry =
            TripDetailsStopList.Entry(
                stop1,
                stopSequence = 1,
                disruption = null,
                schedule1,
                prediction1,
                vehicle = vehicle,
                routes = listOf(route),
            )
        val stops =
            TripDetailsStopList(
                trip,
                listOf(
                    firstStop,
                    TripDetailsStopList.Entry(
                        stop2,
                        stopSequence = 2,
                        disruption = null,
                        schedule2,
                        prediction2,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop3,
                        stopSequence = 3,
                        disruption = null,
                        schedule3,
                        prediction3,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                ),
                startTerminalEntry = firstStop,
            )

        composeTestRule.setContent {
            TripStops(
                targetId = stop3.id,
                stops,
                stopSequence = 3,
                TripHeaderSpec.FinishingAnotherTrip(vehicle),
                now,
                onTapLink = {},
                onOpenAlertDetails = {},
                route = route,
                routeAccents = TripRouteAccents(route),
                global = GlobalResponse(objects),
            )
        }

        composeTestRule.onNodeWithText(stop1.name).assertCanBeDisplayed()
        composeTestRule.onNodeWithText("1 stop away", useUnmergedTree = true).assertCanBeDisplayed()
    }

    @Test
    fun testDownstreamShuttleAlert() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val pattern = objects.routePattern(route)
        val trip = objects.trip(pattern)

        val stop1 = objects.stop { name = "Stop A" }
        val stop2Target = objects.stop { name = "Stop B" }
        val stop3 = objects.stop { name = "Stop C" }

        val alert = objects.alert {
            effect = Alert.Effect.Shuttle
            summaries =
                listOf(AlertSummaryEntity("**Shuttle buses** at **Stop C** through end of service"))
        }

        val vehicle = objects.vehicle {
            tripId = trip.id
            routeId = route.id.idText
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            stopId = stop1.id
        }

        fun makeSchedule(stop: Stop) = objects.schedule {
            routeId = route.id.idText
            stopId = stop.id
            this.trip = trip
        }

        var predictionTime = now
        fun makePrediction(schedule: Schedule): Prediction {
            predictionTime += 5.seconds
            return objects.prediction(schedule) {
                departureTime = predictionTime
                vehicleId = vehicle.id
            }
        }

        val schedule1 = makeSchedule(stop1)
        val prediction1 = makePrediction(schedule1)
        val schedule2 = makeSchedule(stop2Target)
        val prediction2 = makePrediction(schedule2)
        val schedule3 = makeSchedule(stop3)
        val prediction3 = makePrediction(schedule3)

        val stops =
            TripDetailsStopList(
                trip,
                listOf(
                    TripDetailsStopList.Entry(
                        stop1,
                        stopSequence = 1,
                        disruption = null,
                        schedule1,
                        prediction1,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop2Target,
                        stopSequence = 2,
                        disruption = null,
                        schedule2,
                        prediction2,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop3,
                        stopSequence = 3,
                        disruption = UpcomingFormat.Disruption(alert, null),
                        schedule3,
                        prediction3,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                ),
            )

        composeTestRule.setContent {
            TripStops(
                targetId = stop2Target.id,
                stops,
                stopSequence = 1,
                TripHeaderSpec.VehicleOnTrip(vehicle, stop1, null, false),
                now,
                onTapLink = {},
                onOpenAlertDetails = {},
                route = route,
                routeAccents = TripRouteAccents(route),
                global = GlobalResponse(objects),
            )
        }

        composeTestRule
            .onNodeWithText("Shuttle buses at Stop C through end of service")
            .assertCanBeDisplayed()
    }

    @Test
    fun testDownstreamClosureAlert() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val pattern = objects.routePattern(route)
        val trip = objects.trip(pattern)

        val stop1 = objects.stop { name = "Stop A" }
        val stop2Target = objects.stop { name = "Stop B" }
        val stop3 = objects.stop { name = "Stop C" }

        val alert = objects.alert { effect = Alert.Effect.StopClosure }

        val vehicle = objects.vehicle {
            tripId = trip.id
            routeId = route.id.idText
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            stopId = stop1.id
        }

        fun makeSchedule(stop: Stop) = objects.schedule {
            routeId = route.id.idText
            stopId = stop.id
            this.trip = trip
        }

        var predictionTime = now
        fun makePrediction(schedule: Schedule): Prediction {
            predictionTime += 5.seconds
            return objects.prediction(schedule) {
                departureTime = predictionTime
                vehicleId = vehicle.id
            }
        }

        val schedule1 = makeSchedule(stop1)
        val prediction1 = makePrediction(schedule1)
        val schedule2 = makeSchedule(stop2Target)
        val prediction2 = makePrediction(schedule2)
        val schedule3 = makeSchedule(stop3)
        val prediction3 = makePrediction(schedule3)

        val stops =
            TripDetailsStopList(
                trip,
                listOf(
                    TripDetailsStopList.Entry(
                        stop1,
                        stopSequence = 1,
                        disruption = null,
                        schedule1,
                        prediction1,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop2Target,
                        stopSequence = 2,
                        disruption = null,
                        schedule2,
                        prediction2,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop3,
                        stopSequence = 3,
                        disruption = UpcomingFormat.Disruption(alert, null),
                        schedule3,
                        prediction3,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                ),
            )

        composeTestRule.setContent {
            TripStops(
                targetId = stop2Target.id,
                stops,
                stopSequence = 1,
                TripHeaderSpec.VehicleOnTrip(vehicle, stop1, null, false),
                now,
                onTapLink = {},
                onOpenAlertDetails = {},
                route = route,
                routeAccents = TripRouteAccents(route),
                global = GlobalResponse(objects),
            )
        }

        composeTestRule
            .onNodeWithText("Stop closed at Stop C through end of service")
            .assertIsNotDisplayed()
    }

    @Test
    fun testUpstreamAlert() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val pattern = objects.routePattern(route)
        val trip = objects.trip(pattern)

        val stop1 = objects.stop { name = "Stop A" }
        val stop2Target = objects.stop { name = "Stop B" }
        val stop3 = objects.stop { name = "Stop C" }

        val alert = objects.alert { effect = Alert.Effect.StopClosure }

        val vehicle = objects.vehicle {
            tripId = trip.id
            routeId = route.id.idText
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            stopId = stop1.id
        }

        fun makeSchedule(stop: Stop) = objects.schedule {
            routeId = route.id.idText
            stopId = stop.id
            this.trip = trip
        }

        var predictionTime = now
        fun makePrediction(schedule: Schedule): Prediction {
            predictionTime += 5.seconds
            return objects.prediction(schedule) {
                departureTime = predictionTime
                vehicleId = vehicle.id
            }
        }

        val schedule1 = makeSchedule(stop1)
        val prediction1 = makePrediction(schedule1)
        val schedule2 = makeSchedule(stop2Target)
        val prediction2 = makePrediction(schedule2)
        val schedule3 = makeSchedule(stop3)
        val prediction3 = makePrediction(schedule3)

        val stops =
            TripDetailsStopList(
                trip,
                listOf(
                    TripDetailsStopList.Entry(
                        stop1,
                        stopSequence = 1,
                        disruption = UpcomingFormat.Disruption(alert, null),
                        schedule1,
                        prediction1,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop2Target,
                        stopSequence = 2,
                        disruption = null,
                        schedule2,
                        prediction2,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                    TripDetailsStopList.Entry(
                        stop3,
                        stopSequence = 3,
                        disruption = null,
                        schedule3,
                        prediction3,
                        vehicle = vehicle,
                        routes = listOf(route),
                    ),
                ),
            )

        composeTestRule.setContent {
            TripStops(
                targetId = stop2Target.id,
                stops,
                stopSequence = 1,
                TripHeaderSpec.VehicleOnTrip(vehicle, stop1, null, false),
                now,
                onTapLink = {},
                onOpenAlertDetails = {},
                route = route,
                routeAccents = TripRouteAccents(route),
                global = GlobalResponse(objects),
            )
        }

        composeTestRule.onNodeWithText("Stop closed", substring = true).assertDoesNotExist()
    }
}
