package com.mbta.tid.mbta_app.android.tripDetails

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mbta.tid.mbta_app.android.ModalRoutes
import com.mbta.tid.mbta_app.android.testUtils.assertCanBeDisplayed
import com.mbta.tid.mbta_app.android.testUtils.hasTextMatching
import com.mbta.tid.mbta_app.android.util.TripRouteAccents
import com.mbta.tid.mbta_app.model.Alert
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.Stop
import com.mbta.tid.mbta_app.model.TrackChange
import com.mbta.tid.mbta_app.model.Trip
import com.mbta.tid.mbta_app.model.TripDetailsStopList
import com.mbta.tid.mbta_app.model.Vehicle
import com.mbta.tid.mbta_app.model.tripDetailsPage.ExplainerType
import com.mbta.tid.mbta_app.model.tripDetailsPage.TripHeaderSpec
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.TestData
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.datetime.Month
import org.junit.Rule
import org.junit.Test

class TripHeaderCardTest {

    @get:Rule val composeTestRule = createComposeRule(effectContext = UnconfinedTestDispatcher())

    @Test
    fun testDisplaysStopName() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val trip = objects.trip()
        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            tripId = trip.id
            label = "Vehicle 123"
        }
        val route = objects.route { type = RouteType.BUS }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.VehicleOnTrip(vehicle, stop, null, false),
                false,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule.onNodeWithText(stop.name, useUnmergedTree = true).assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Vehicle 123", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun testDisplaysFerryVehicleLabel() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop {}
        val trip = objects.trip()
        val route = objects.route { type = RouteType.FERRY }
        val vehicleState =
            mutableStateOf(
                objects.vehicle {
                    currentStatus = Vehicle.CurrentStatus.InTransitTo
                    tripId = trip.id
                    label = "Ferry 123"
                },
            )

        composeTestRule.setContent {
            val vehicle by vehicleState
            TripHeaderCard(
                trip,
                TripHeaderSpec.VehicleOnTrip(vehicle, stop, null, false),
                false,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule.onNodeWithText("Ferry 123", useUnmergedTree = true).assertCanBeDisplayed()
        composeTestRule.onNodeWithText(" • ", useUnmergedTree = true).assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Next stop", useUnmergedTree = true).assertCanBeDisplayed()
    }

    @Test
    fun testDisplayFollowButtonWhenFollowAction() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val trip = objects.trip()
        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            tripId = trip.id
        }
        val route = objects.route {}
        var followTripClicked = false

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.VehicleOnTrip(vehicle, stop, null, false),
                false,
                route,
                TripRouteAccents(route),
                now,
                onFollowTrip = { followTripClicked = true },
            )
        }

        composeTestRule.onNodeWithText("Follow").performClick()
        assertTrue(followTripClicked)
    }

    @Test
    fun testDisplaysStatusDescription() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop {}
        val trip = objects.trip()

        val vehicleState =
            mutableStateOf<Vehicle>(
                objects.vehicle {
                    currentStatus = Vehicle.CurrentStatus.InTransitTo
                    tripId = trip.id
                },
            )
        val route = objects.route {}

        composeTestRule.setContent {
            val vehicle: Vehicle by vehicleState
            TripHeaderCard(
                trip,
                TripHeaderSpec.VehicleOnTrip(vehicle, stop, null, false),
                false,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule.onNodeWithText("Next stop", useUnmergedTree = true).assertCanBeDisplayed()

        val incomingVehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.IncomingAt
            tripId = trip.id
        }

        vehicleState.value = incomingVehicle
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Approaching", useUnmergedTree = true).assertCanBeDisplayed()

        val stoppedVehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            tripId = trip.id
        }

        vehicleState.value = stoppedVehicle

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Now at", useUnmergedTree = true).assertCanBeDisplayed()
    }

    @Test
    fun testDisplaysBusCrowding() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop {}
        val trip = objects.trip()

        val vehicleState =
            mutableStateOf<Vehicle>(
                objects.vehicle {
                    currentStatus = Vehicle.CurrentStatus.InTransitTo
                    tripId = trip.id
                    occupancyStatus = Vehicle.OccupancyStatus.ManySeatsAvailable
                },
            )
        val route = objects.route { type = RouteType.BUS }

        composeTestRule.setContent {
            val vehicle: Vehicle by vehicleState
            TripHeaderCard(
                trip,
                TripHeaderSpec.VehicleOnTrip(vehicle, stop, null, false),
                false,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule.onNodeWithText("Not crowded", useUnmergedTree = true).assertCanBeDisplayed()

        vehicleState.value = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            tripId = trip.id
            occupancyStatus = Vehicle.OccupancyStatus.FewSeatsAvailable
        }
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithText("Some crowding", useUnmergedTree = true)
            .assertCanBeDisplayed()

        vehicleState.value = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            tripId = trip.id
            occupancyStatus = Vehicle.OccupancyStatus.CrushedStandingRoomOnly
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Crowded", useUnmergedTree = true).assertCanBeDisplayed()
    }

    @Test
    fun testDifferentTrip() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val route = objects.route {}
        val trip = objects.trip()

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.FinishingAnotherTrip(
                    objects.vehicle { currentStatus = Vehicle.CurrentStatus.IncomingAt },
                ),
                false,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule.onNodeWithText("Finishing another trip").assertCanBeDisplayed()
        composeTestRule.onNodeWithText(stop.name, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun testNoVehicle() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val route = objects.route {}
        val trip = objects.trip()

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.NoVehicle,
                false,
                route,
                TripRouteAccents(route),
                now,
            )
        }
        composeTestRule
            .onNodeWithText("Location not available yet", useUnmergedTree = true)
            .assertCanBeDisplayed()
        composeTestRule.onNodeWithText(stop.name, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun testAtTarget() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop {}
        val trip = objects.trip()

        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            tripId = trip.id
            stopId = stop.id
        }

        val route = objects.route {}

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.VehicleOnTrip(vehicle, stop, null, false),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule
            .onNodeWithTag("stop_pin_indicator", useUnmergedTree = true)
            .assertCanBeDisplayed()
    }

    @Test
    fun testAtTerminal() {
        val now = EasternTimeInstant(2024, Month.AUGUST, 19, 16, 44, 8)
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop {}
        val route = objects.route {}
        val trip = objects.trip()

        val predictionDeparture = now.plus(5.minutes)

        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.StoppedAt

            tripId = trip.id
            stopId = stop.id
            currentStopSequence = 0
        }
        val prediction = objects.prediction { departureTime = predictionDeparture }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.VehicleOnTrip(
                    vehicle,
                    stop,
                    TripDetailsStopList.Entry(
                        stop = stop,
                        stopSequence = 0,
                        disruption = null,
                        schedule = null,
                        prediction = prediction,
                        vehicle = vehicle,
                        routes = listOf(),
                    ),
                    true,
                ),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule
            .onNodeWithText("Waiting to depart", useUnmergedTree = true)
            .assertCanBeDisplayed()
        composeTestRule
            .onNodeWithTag("stop_pin_indicator", useUnmergedTree = true)
            .assertCanBeDisplayed()

        composeTestRule
            .onNode(
                hasTextMatching(Regex("4:49\\sPM", RegexOption.IGNORE_CASE)),
                useUnmergedTree = true,
            )
            .assertCanBeDisplayed()
    }

    @Test
    fun testTrackNumber() {
        val now = EasternTimeInstant(2024, Month.AUGUST, 19, 16, 44, 8)
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { id = "place-north" }
        val platformStop = objects.stop {
            platformCode = "5"
            vehicleType = RouteType.COMMUTER_RAIL
            parentStationId = stop.id
        }
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val trip = objects.trip()

        val predictionDeparture = now.plus(5.minutes)

        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.StoppedAt

            tripId = trip.id
            stopId = stop.id
            currentStopSequence = 0
        }
        val prediction = objects.prediction {
            departureTime = predictionDeparture
            stopId = platformStop.id
        }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.VehicleOnTrip(
                    vehicle,
                    stop,
                    TripDetailsStopList.Entry(
                        stop = stop,
                        stopSequence = 0,
                        disruption = null,
                        schedule = null,
                        prediction = prediction,
                        predictionStop = platformStop,
                        vehicle = vehicle,
                        routes = listOf(),
                    ),
                    false,
                ),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule.onNodeWithText("Track 5", useUnmergedTree = true).assertCanBeDisplayed()
    }

    @Test
    fun testScheduled() {
        val now = EasternTimeInstant(2025, Month.JULY, 29, 9, 43)
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val trip = objects.trip()

        val scheduledTime = now.plus(5.minutes)
        val route = objects.route { type = RouteType.COMMUTER_RAIL }

        val schedule = objects.schedule {
            this.trip = trip
            departureTime = scheduledTime
        }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.Scheduled(
                    stop,
                    TripDetailsStopList.Entry(
                        stop = stop,
                        stopSequence = 0,
                        disruption = null,
                        schedule = schedule,
                        prediction = null,
                        vehicle = null,
                        routes = listOf(),
                    ),
                ),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule
            .onNodeWithText("Scheduled to depart", useUnmergedTree = true)
            .assertCanBeDisplayed()
        composeTestRule.onNodeWithText(stop.name, useUnmergedTree = true).assertCanBeDisplayed()
        composeTestRule
            .onNode(
                hasTextMatching(Regex("9:48\\sAM", RegexOption.IGNORE_CASE)),
                useUnmergedTree = true,
            )
            .assertCanBeDisplayed()
    }

    /*
    @Test
    fun testScheduledTap()  {
        val now = Clock.System.now()
                val objects = ObjectCollectionBuilder()
        val stop = objects.stop { _ in }

        val schedule = objects.schedule { schedule in
                schedule.departureTime = now.addingTimeInterval(5 * 60).toKotlinInstant()
        }

        val tapExpectation = expectation(description: "card tapped")

        val sut = TripHeaderCard(
                spec: .scheduled(stop, .init(
        stop: stop,
        stopSequence: 0,
        alert: null,
        schedule: schedule,
        prediction: null,
        vehicle: null,
        routes: []
        )),
        tripId: false,
        targeted = true,
        routeAccents: .init(),
        onTap: { tapExpectation.fulfill() },
        now: now
        )

        try sut.inspect().find(ViewType.ZStack.self).callOnTapGesture()
            wait(for: [tapExpectation], timeout: 1)
            try XCTAssertNotnull(sut.inspect().find(ViewType.Image.self, where: { image in
                    try image.actualImage().name() == "fa-circle-info"
                    }))
            }
            */

    @Test
    fun testAccessibilityVehicleDescriptionSelectedStop() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "stop" }
        val trip = objects.trip()
        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.IncomingAt
            tripId = trip.id
        }
        val route = objects.route { type = RouteType.BUS }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.VehicleOnTrip(vehicle, stop, null, false),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule
            .onNodeWithContentDescription(
                "Selected bus Approaching stop, selected stop",
                useUnmergedTree = true,
            )
            .assertCanBeDisplayed()
    }

    @Test
    fun testAccessibilityVehicleDescriptionTrackNumber() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop {
            id = "place-rugg"
            name = "Ruggles"
        }
        val platformStop = objects.stop {
            platformCode = "3"
            vehicleType = RouteType.COMMUTER_RAIL
            parentStationId = stop.id
        }
        val trip = objects.trip()
        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            tripId = trip.id
        }
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val prediction = objects.prediction {
            departureTime = now.plus(5.minutes)
            stopId = platformStop.id
        }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.VehicleOnTrip(
                    vehicle,
                    stop,
                    TripDetailsStopList.Entry(
                        stop = stop,
                        stopSequence = 0,
                        disruption = null,
                        schedule = null,
                        prediction = prediction,
                        predictionStop = platformStop,
                        vehicle = vehicle,
                        routes = listOf(),
                    ),
                    false,
                ),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule
            .onNodeWithContentDescription(
                "Selected train Now at Ruggles, selected stop",
                useUnmergedTree = true,
            )
            .assertCanBeDisplayed()
        composeTestRule
            .onNodeWithContentDescription("Boarding on track 3", useUnmergedTree = true)
            .assertCanBeDisplayed()
    }

    @Test
    fun testAccessibilityVehicleDescriptionOtherStop() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "stop" }
        val trip = objects.trip()
        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.IncomingAt
            tripId = trip.id
        }
        val route = objects.route { type = RouteType.BUS }

        val otherStop = objects.stop { name = "other stop" }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.VehicleOnTrip(vehicle, otherStop, null, false),
                targeted = false,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule
            .onNodeWithContentDescription(
                "Selected bus Approaching other stop",
                useUnmergedTree = true,
            )
            .assertCanBeDisplayed()
    }

    @Test
    fun testAccessibilityVehicleDescriptionScheduledToDepartSelected() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "stop" }
        val trip = objects.trip()
        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.IncomingAt
            tripId = trip.id
        }
        val route = objects.route { type = RouteType.BUS }
        val schedule = objects.schedule { departureTime = now.plus(5.minutes) }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.Scheduled(
                    stop,
                    TripDetailsStopList.Entry(
                        stop = stop,
                        stopSequence = 0,
                        disruption = null,
                        schedule = schedule,
                        prediction = null,
                        vehicle = vehicle,
                        routes = listOf(),
                    ),
                ),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule
            .onNodeWithContentDescription(
                "Selected bus scheduled to depart stop, selected stop",
                useUnmergedTree = true,
            )
            .assertCanBeDisplayed()
    }

    @Test
    fun testAccessibilityVehicleDescriptionScheduledToDepartOther() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "stop" }
        val other = objects.stop { name = "other stop" }

        val trip = objects.trip()
        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.IncomingAt
            tripId = trip.id
        }
        val route = objects.route { type = RouteType.BUS }
        val schedule = objects.schedule { departureTime = now.plus(5.minutes) }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                TripHeaderSpec.Scheduled(
                    other,
                    TripDetailsStopList.Entry(
                        stop = other,
                        stopSequence = 0,
                        disruption = null,
                        schedule = schedule,
                        prediction = null,
                        vehicle = vehicle,
                        routes = listOf(),
                    ),
                ),
                targeted = false,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule
            .onNodeWithContentDescription(
                "Selected bus scheduled to depart other stop",
                useUnmergedTree = true,
            )
            .assertCanBeDisplayed()
    }

    @Test
    fun testCarLevelCrowding() {
        val objects = TestData.clone()
        val rl = objects.getRoute("Red")
        val rlTrip = objects.trip { routeId = rl.id.idText }
        val kendallMIT = objects.getStop("place-knncl")
        val rlVehicle = objects.vehicle {
            carriage { occupancyStatus = Vehicle.OccupancyStatus.ManySeatsAvailable }
            carriage { occupancyStatus = Vehicle.OccupancyStatus.FewSeatsAvailable }
            carriage { occupancyStatus = Vehicle.OccupancyStatus.StandingRoomOnly }
            carriage { occupancyStatus = Vehicle.OccupancyStatus.NoDataAvailable }
            carriage { occupancyStatus = Vehicle.OccupancyStatus.ManySeatsAvailable }
            carriage { occupancyStatus = Vehicle.OccupancyStatus.NotAcceptingPassengers }
            currentStatus = Vehicle.CurrentStatus.IncomingAt
            stopId = kendallMIT.id
            tripId = rlTrip.id
        }

        val rlEntry =
            TripDetailsStopList.Entry(
                kendallMIT,
                0,
                null,
                null,
                objects.prediction { departureTime = EasternTimeInstant.now().plus(3.minutes) },
                vehicle = rlVehicle,
                routes = listOf(rl),
            )

        composeTestRule.setContent {
            TripHeaderCard(
                trip = rlTrip,
                spec = TripHeaderSpec.VehicleOnTrip(rlVehicle, kendallMIT, rlEntry, false),
                targeted = false,
                route = rl,
                routeAccents = TripRouteAccents(rl),
                now = EasternTimeInstant.now(),
                onFollowTrip = {},
            )
        }

        composeTestRule
            .onNodeWithContentDescription("Train crowding diagram")
            .assertCanBeDisplayed()
        composeTestRule
            .onNodeWithContentDescription("Car 1 of 6, Not crowded")
            .assertCanBeDisplayed()
        composeTestRule
            .onNodeWithContentDescription("Car 2 of 6, Some crowding")
            .assertCanBeDisplayed()
        composeTestRule.onNodeWithContentDescription("Car 3 of 6, Crowded").assertCanBeDisplayed()
        composeTestRule
            .onNodeWithContentDescription("Car 4 of 6, Crowding unknown")
            .assertCanBeDisplayed()
        composeTestRule
            .onNodeWithContentDescription("Car 5 of 6, Not crowded")
            .assertCanBeDisplayed()
        composeTestRule
            .onNodeWithContentDescription("Car 6 of 6, Not accepting passengers")
            .assertCanBeDisplayed()
    }

    private fun scheduledSpec(
        objects: ObjectCollectionBuilder,
        now: EasternTimeInstant,
        stop: Stop,
        trip: Trip,
        trackChange: TrackChange?,
    ): TripHeaderSpec.Scheduled {
        val schedule = objects.schedule {
            this.trip = trip
            departureTime = now.plus(5.minutes)
        }
        return TripHeaderSpec.Scheduled(
            stop,
            TripDetailsStopList.Entry(
                stop = stop,
                stopSequence = 0,
                disruption = null,
                schedule = schedule,
                prediction = null,
                vehicle = null,
                routes = listOf(),
                trackChange = trackChange,
            ),
        )
    }

    private fun vehicleSpec(
        objects: ObjectCollectionBuilder,
        now: EasternTimeInstant,
        stop: Stop,
        trip: Trip,
        trackChange: TrackChange?,
    ): TripHeaderSpec.VehicleOnTrip {
        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            tripId = trip.id
            stopId = stop.id
            currentStopSequence = 0
        }
        val prediction = objects.prediction { departureTime = now.plus(5.minutes) }
        return TripHeaderSpec.VehicleOnTrip(
            vehicle,
            stop,
            TripDetailsStopList.Entry(
                stop = stop,
                stopSequence = 0,
                disruption = null,
                schedule = null,
                prediction = prediction,
                vehicle = vehicle,
                routes = listOf(),
                trackChange = trackChange,
            ),
            false,
        )
    }

    @Test
    fun testTrackChangePillScheduledTargeted() {
        val now = EasternTimeInstant(2025, Month.JULY, 29, 9, 43)
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val trip = objects.trip()
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val alert = objects.alert { effect = Alert.Effect.TrackChange }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                scheduledSpec(objects, now, stop, trip, TrackChange.Alert(alert)),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule
            .onNodeWithTag("track_change_pill", useUnmergedTree = true)
            .assertCanBeDisplayed()
        composeTestRule
            .onNodeWithText("Track change", useUnmergedTree = true)
            .assertCanBeDisplayed()
    }

    @Test
    fun testTrackChangePillVehicleOnTripTargeted() {
        val now = EasternTimeInstant(2025, Month.JULY, 29, 9, 43)
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val trip = objects.trip()
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val alert = objects.alert { effect = Alert.Effect.TrackChange }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                vehicleSpec(objects, now, stop, trip, TrackChange.Alert(alert)),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule
            .onNodeWithTag("track_change_pill", useUnmergedTree = true)
            .assertCanBeDisplayed()
        composeTestRule
            .onNodeWithText("Track change", useUnmergedTree = true)
            .assertCanBeDisplayed()
    }

    @Test
    fun testTrackChangePillHiddenWhenNotTargeted() {
        val now = EasternTimeInstant(2025, Month.JULY, 29, 9, 43)
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val trip = objects.trip()
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val alert = objects.alert { effect = Alert.Effect.TrackChange }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                scheduledSpec(objects, now, stop, trip, TrackChange.Alert(alert)),
                targeted = false,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule.onNodeWithText(stop.name, useUnmergedTree = true).assertCanBeDisplayed()
        composeTestRule
            .onNodeWithTag("track_change_pill", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun testNoTrackChangePillWithoutAlert() {
        val now = EasternTimeInstant(2025, Month.JULY, 29, 9, 43)
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val trip = objects.trip()
        val route = objects.route { type = RouteType.COMMUTER_RAIL }

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                scheduledSpec(objects, now, stop, trip, null),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
            )
        }

        composeTestRule.onNodeWithText(stop.name, useUnmergedTree = true).assertCanBeDisplayed()
        composeTestRule
            .onNodeWithTag("track_change_pill", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun testTrackChangeAlertPillTapScheduledTrip() {
        val now = EasternTimeInstant(2025, Month.JULY, 29, 9, 43)
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val trip = objects.trip()
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val alert = objects.alert { effect = Alert.Effect.TrackChange }
        var openedModal: ModalRoutes? = null
        var cardTapped = false

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                scheduledSpec(objects, now, stop, trip, TrackChange.Alert(alert)),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
                onTap = { cardTapped = true },
                openModal = { openedModal = it },
            )
        }

        composeTestRule.onNodeWithText("Track change", useUnmergedTree = true).performClick()

        assertEquals(
            ModalRoutes.AlertDetails(
                alertId = alert.id,
                lineId = null,
                routeIds = listOf(route.id),
                stopId = null,
            ),
            openedModal,
        )
        assertFalse(cardTapped)
    }

    @Test
    fun testTrackChangeScheduledPillTapOpensExplainer() {
        val now = EasternTimeInstant(2025, Month.JULY, 29, 9, 43)
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val trip = objects.trip()
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val scheduled = TrackChange.Scheduled("2", "Track 2")
        var openedModal: ModalRoutes? = null
        var cardTapped = false

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                scheduledSpec(objects, now, stop, trip, scheduled),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
                onTap = { cardTapped = true },
                openModal = { openedModal = it },
            )
        }

        composeTestRule.onNodeWithText("Track 2", useUnmergedTree = true).performClick()

        val explainer = openedModal as? ModalRoutes.Explainer
        assertEquals(
            TrackChange.Scheduled("2", "Track 2"),
            (explainer?.type as? ExplainerType.ScheduledTrackChange)?.data,
        )
        assertFalse(cardTapped)
    }

    @Test
    fun testTrackChangeAlertPillTapVehicleOnTrip() {
        val now = EasternTimeInstant(2025, Month.JULY, 29, 9, 43)
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val trip = objects.trip()
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val alert = objects.alert { effect = Alert.Effect.TrackChange }
        var openedModal: ModalRoutes? = null
        var cardTapped = false

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                vehicleSpec(objects, now, stop, trip, TrackChange.Alert(alert)),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
                onTap = { cardTapped = true },
                openModal = { openedModal = it },
            )
        }

        composeTestRule.onNodeWithText("Track change", useUnmergedTree = true).performClick()

        assertEquals(
            ModalRoutes.AlertDetails(
                alertId = alert.id,
                lineId = null,
                routeIds = listOf(route.id),
                stopId = null,
            ),
            openedModal,
        )
        assertFalse(cardTapped)
    }

    @Test
    fun testCardTapWithoutTrackChangeDoesNotOpenModal() {
        val now = EasternTimeInstant(2025, Month.JULY, 29, 9, 43)
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Stop Name" }
        val trip = objects.trip()
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        var openedModal: ModalRoutes? = null
        var cardTapped = false

        composeTestRule.setContent {
            TripHeaderCard(
                trip,
                scheduledSpec(objects, now, stop, trip, null),
                targeted = true,
                route,
                TripRouteAccents(route),
                now,
                onTap = { cardTapped = true },
                openModal = { openedModal = it },
            )
        }

        composeTestRule.onNodeWithText(stop.name, useUnmergedTree = true).performClick()

        assertTrue(cardTapped)
        assertNull(openedModal)
    }
}
