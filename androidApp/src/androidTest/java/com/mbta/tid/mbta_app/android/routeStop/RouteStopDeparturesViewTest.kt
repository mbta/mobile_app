package com.mbta.tid.mbta_app.android.routeStop

import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mbta.tid.mbta_app.android.loadKoinMocks
import com.mbta.tid.mbta_app.android.testUtils.assertCanBeDisplayed
import com.mbta.tid.mbta_app.android.testUtils.hasTextMatching
import com.mbta.tid.mbta_app.android.testUtils.waitUntilDefaultTimeout
import com.mbta.tid.mbta_app.android.testUtils.waitUntilExactlyOneExistsDefaultTimeout
import com.mbta.tid.mbta_app.model.Alert
import com.mbta.tid.mbta_app.model.AlertSummaryEntity
import com.mbta.tid.mbta_app.model.Direction
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.LocationType
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.Prediction
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RoutePattern
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.TileFilter
import com.mbta.tid.mbta_app.model.TripDetailsFilter
import com.mbta.tid.mbta_app.model.UpcomingTrip
import com.mbta.tid.mbta_app.model.WheelchairBoardingStatus
import com.mbta.tid.mbta_app.model.response.AlertsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.response.NextScheduleResponse
import com.mbta.tid.mbta_app.model.response.PredictionsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.ScheduleResponse
import com.mbta.tid.mbta_app.repositories.ISettingsRepository
import com.mbta.tid.mbta_app.repositories.MockScheduleRepository
import com.mbta.tid.mbta_app.repositories.Settings
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.TestData
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.datetime.Month
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class RouteStopDeparturesViewTest {
    val builder = ObjectCollectionBuilder()
    val now = EasternTimeInstant(2026, Month.JULY, 10, 9, 0)
    val route = builder.route {
        id = "route_1"
        type = RouteType.LIGHT_RAIL
        color = "FF0000"
        directionNames = listOf("North", "South")
        directionDestinations = listOf("Downtown", "Uptown")
        longName = "Sample Route Long Name"
        shortName = "Sample Route"
        textColor = "000000"
        lineId = "line_1"
        routePatternIds = mutableListOf("pattern_1", "pattern_2")
    }
    val routePatternOne =
        builder.routePattern(route) {
            id = "pattern_1"
            directionId = 0
            name = "Sample Route Pattern"
            routeId = "route_1"
            representativeTripId = "trip_1"
            canonical = true
        }
    val routePatternTwo =
        builder.routePattern(route) {
            id = "pattern_2"
            directionId = 1
            name = "Sample Route Pattern Two"
            routeId = "route_1"
            representativeTripId = "trip_1"
            canonical = true
        }
    val downstreamStop = builder.stop {
        id = "stop_2"
        name = "Sample Stop 2"
        locationType = LocationType.STOP
        latitude = 0.0
        longitude = 0.0
    }
    val stop = builder.stop {
        id = "stop_1"
        name = "Sample Stop"
        locationType = LocationType.STOP
        latitude = 0.0
        longitude = 0.0
    }
    val inaccessibleStop = builder.stop {
        id = "stop_3"
        name = "Sample Stop 3"
        locationType = LocationType.STOP
        latitude = 0.0
        longitude = 0.0
        wheelchairBoarding = WheelchairBoardingStatus.INACCESSIBLE
    }
    val line = builder.line {
        id = "line_1"
        color = "FF0000"
        textColor = "FFFFFF"
    }
    val trip = builder.trip {
        id = "trip_1"
        routeId = "route_1"
        directionId = 0
        headsign = "Sample Headsign"
        routePatternId = "pattern_1"
        stopIds = listOf(stop.id, downstreamStop.id, inaccessibleStop.id)
    }
    val prediction = builder.prediction {
        id = "prediction_1"
        revenue = true
        stopId = "stop_1"
        tripId = "trip_1"
        routeId = "route_1"
        stopSequence = 1
        directionId = 0
        arrivalTime = now.plus(1.minutes)
        departureTime = now.plus(1.5.minutes)
    }

    private val globalResponse =
        GlobalResponse(
            builder,
            mutableMapOf(
                stop.id to listOf(routePatternOne.id, routePatternTwo.id),
                inaccessibleStop.id to listOf(routePatternOne.id, routePatternTwo.id),
            ),
        )

    private val settings = mutableMapOf<Settings, Boolean>()
    private val settingsRepository =
        object : ISettingsRepository {
            override suspend fun getSettings() = settings

            override suspend fun setSettings(settings: Map<Settings, Boolean>) {}
        }

    @get:Rule val composeTestRule = createComposeRule(effectContext = UnconfinedTestDispatcher())

    @Before
    fun setUp() {
        loadKoinMocks(builder) { settings = settingsRepository }
        settings.clear()
    }

    @Test
    fun testDisplaysCorrectly(): Unit = runBlocking {
        val filterState = RouteStopFilter(routeId = route.id, directionId = 0)

        val routeCardData =
            checkNotNull(
                RouteCardData.routeCardsForStopList(
                    listOf(stop.id),
                    globalResponse,
                    null,
                    null,
                    PredictionsStreamDataResponse(builder),
                    AlertsStreamDataResponse(emptyMap()),
                    now,
                    context = RouteCardData.Context.RouteStop,
                ),
            )
        val routeStopData = routeCardData.single().stopData.single()
        val leaf = routeStopData.data.first { it.direction.id == 0 }

        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = filterState,
                tileFilter = null,
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onNodeWithText("1 min").assertExists()
    }

    @Test
    fun testTappingTripSetsFilter() = runBlocking {
        var tripFilter: TripDetailsFilter? = null
        val filterState = RouteStopFilter(routeId = route.id, directionId = 0)

        val routeCardData =
            checkNotNull(
                RouteCardData.routeCardsForStopList(
                    listOf(stop.id),
                    globalResponse,
                    null,
                    null,
                    PredictionsStreamDataResponse(builder),
                    AlertsStreamDataResponse(emptyMap()),
                    now,
                    context = RouteCardData.Context.RouteStop,
                ),
            )
        val routeStopData = routeCardData.single().stopData.single()
        val leaf = routeStopData.data.first { it.direction.id == 0 }

        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = filterState,
                tileFilter = null,
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = null,
                now = now,
                updateTripFilter = { tripFilter = it },
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onNodeWithText("1 min").assertExists().performClick()
        composeTestRule.waitUntilDefaultTimeout { tripFilter?.tripId == trip.id }

        assertEquals(tripFilter?.tripId, trip.id)
    }

    @Test
    fun testShowsCancelledTripCardWhenNoAlert() {
        val objects = ObjectCollectionBuilder()
        val now = EasternTimeInstant.now()
        val route = objects.route {
            id = "route_1"
            type = RouteType.BUS
            color = "DA291C"
            routePatternIds = mutableListOf("pattern_1")
        }
        val routePattern =
            objects.routePattern(route) {
                id = "pattern_1"
                directionId = 0
                representativeTripId = "trip_1"
            }

        val stop = objects.stop { id = "stop_1" }
        val trip = objects.trip {
            id = "trip_1"
            routeId = "route_1"
            directionId = 0
            routePatternId = "pattern_1"
        }

        val schedule = objects.schedule {
            tripId = "trip_1"
            stopId = "stop_1"
            departureTime = now.plus(10.minutes)
        }
        val prediction = objects.prediction {
            id = "prediction_1"
            stopId = "stop_1"
            tripId = "trip_1"
            routeId = "route_1"
            directionId = 0
            departureTime = now.plus(10.minutes)
            scheduleRelationship = Prediction.ScheduleRelationship.Cancelled
        }

        val lineOrRoute = LineOrRoute.Route(route)
        val leaf =
            RouteCardData.Leaf(
                lineOrRoute,
                stop,
                Direction(null, null, trip.directionId),
                listOf(routePattern),
                setOf(stop.id),
                listOf(UpcomingTrip(trip, schedule, prediction)),
                alertsHere = emptyList(),
                allDataLoaded = true,
                hasSchedulesToday = true,
                subwayServiceStartTime = null,
                alertsDownstream = emptyList(),
                RouteCardData.Context.RouteStop,
            )
        val routeStopData = RouteCardData.RouteStopData(route, stop, listOf(leaf))

        val routeStopFilter = RouteStopFilter(routeId = route.id, directionId = trip.directionId)
        val tripFilter = TripDetailsFilter(trip.id, null, null, false)

        loadKoinMocks(objects) { settings = settingsRepository }
        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = routeStopFilter,
                tileFilter = tripFilter,
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onNodeWithText("Trip cancelled").assertCanBeDisplayed()
        composeTestRule
            .onNodeWithText("This trip has been cancelled. We’re sorry for the inconvenience.")
            .assertCanBeDisplayed()
        composeTestRule
            .onNodeWithTag("route_slash_icon", useUnmergedTree = true)
            .assertCanBeDisplayed()
    }

    @Test
    fun testShowsCancelledTripCardOnlyOnceWhenAlert(): Unit = runBlocking {
        val objects = ObjectCollectionBuilder()
        val now = EasternTimeInstant.now()
        val route = objects.route {
            id = "route_1"
            type = RouteType.BUS
            color = "DA291C"
            routePatternIds = mutableListOf("pattern_1")
        }
        val routePattern =
            objects.routePattern(route) {
                id = "pattern_1"
                directionId = 0
                representativeTripId = "trip_1"
            }

        val stop = objects.stop { id = "stop_1" }
        val trip = objects.trip {
            id = "trip_1"
            routeId = "route_1"
            directionId = 0
            routePatternId = "pattern_1"
        }

        val schedule = objects.schedule {
            tripId = "trip_1"
            stopId = "stop_1"
            departureTime = now.plus(10.minutes)
        }
        val prediction = objects.prediction {
            id = "prediction_1"
            stopId = "stop_1"
            tripId = "trip_1"
            routeId = "route_1"
            directionId = 0
            departureTime = now.plus(10.minutes)
            scheduleRelationship = Prediction.ScheduleRelationship.Cancelled
        }

        val alert = objects.alert {
            effect = Alert.Effect.Cancellation
            informedEntity(
                directionId = 0,
                route = route.id.idText,
                stop = stop.id,
                trip = trip.id,
            )
            summaries = listOf(AlertSummaryEntity("This bus is cancelled today"))
        }

        val lineOrRoute = LineOrRoute.Route(route)
        val leaf =
            RouteCardData.Leaf(
                lineOrRoute,
                stop,
                Direction(null, null, trip.directionId),
                listOf(routePattern),
                setOf(stop.id),
                listOf(UpcomingTrip(trip, schedule, prediction)),
                alertsHere = listOf(alert),
                allDataLoaded = true,
                hasSchedulesToday = true,
                subwayServiceStartTime = null,
                alertsDownstream = emptyList(),
                RouteCardData.Context.RouteStop,
            )
        val routeStopData = RouteCardData.RouteStopData(route, stop, listOf(leaf))

        val routeStopFilter = RouteStopFilter(routeId = route.id, directionId = trip.directionId)
        val tripFilter = TripDetailsFilter(trip.id, null, null, false)

        loadKoinMocks(objects) { settings = settingsRepository }
        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = routeStopFilter,
                tileFilter = tripFilter,
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = AlertsStreamDataResponse(mapOf(alert.id to alert)),
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.waitUntilExactlyOneExistsDefaultTimeout(hasText("Bus cancelled"))

        composeTestRule.onNodeWithText("Trip cancelled").assertIsNotDisplayed()
        composeTestRule
            .onNodeWithText("This trip has been cancelled. We’re sorry for the inconvenience.")
            .assertIsNotDisplayed()
    }

    @Test
    fun testShowsNoTripCard() {
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop {}
        val route = objects.route { id = "Green-B" }
        val line = objects.line { id = "Green" }

        val lineOrRoute = LineOrRoute.Line(line, setOf(route))
        val leaf =
            RouteCardData.Leaf(
                lineOrRoute,
                stop,
                Direction(0, route),
                emptyList(),
                setOf(stop.id),
                emptyList(),
                emptyList(),
                true,
                true,
                null,
                emptyList(),
                RouteCardData.Context.RouteStop,
            )

        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = RouteStopFilter(route.id, 0),
                tileFilter = null,
                leaf = leaf,
                selectedDirection = Direction(0, route),
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onNodeWithText("Service ended").assertCanBeDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testShowsSuspension(): Unit = runBlocking {
        val alert = builder.alert {
            activePeriod(now, EasternTimeInstant(2026, Month.JULY, 10, 18, 45))
            effect = Alert.Effect.Suspension
            header = "Fuchsia Line suspended from Here to There"
            informedEntity(directionId = 0, route = route.id.idText, stop = stop.id)
            summaries =
                listOf(
                    AlertSummaryEntity(
                        "**Service suspended** at **${stop.name}** through 6:45\u202FPM",
                    ),
                )
        }
        val alertResponse = AlertsStreamDataResponse(mapOf(alert.id to alert))

        val filterState = RouteStopFilter(routeId = route.id, directionId = 0)

        val routeCardData =
            checkNotNull(
                RouteCardData.routeCardsForStopList(
                    listOf(stop.id),
                    globalResponse,
                    null,
                    null,
                    PredictionsStreamDataResponse(builder),
                    alertResponse,
                    now,
                    context = RouteCardData.Context.RouteStop,
                ),
            )
        val routeStopData = routeCardData.single().stopData.single()
        val leaf = routeStopData.data.first { it.direction.id == 0 }

        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = filterState,
                tileFilter = null,
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.waitUntilExactlyOneExistsDefaultTimeout(
            hasText("Service suspended at ${stop.name}", true),
        )
        composeTestRule.onNodeWithText("View details").assertHasClickAction()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testShowsPredictionsAndAlertOnBranchingTrunk(): Unit = runBlocking {
        val objects = TestData.clone()
        val stop = objects.getStop("place-kencl")
        val line = objects.getLine("line-Green")
        val routeB = objects.getRoute("Green-B")
        val routeC = objects.getRoute("Green-C")
        val routeD = objects.getRoute("Green-D")
        val tripPattern = objects.routePatterns["Green-D-855-0"]!!

        val alert = objects.alert {
            activePeriod(now, EasternTimeInstant(2026, Month.JULY, 10, 18, 45))
            effect = Alert.Effect.Shuttle
            header = "Green line shuttle on B and C branches"
            informedEntity(directionId = 0, route = routeB.id.idText, stop = "71151")
            informedEntity(directionId = 0, route = routeC.id.idText, stop = "70151")
            summaries =
                listOf(
                    AlertSummaryEntity(
                        "**Shuttle buses** at **${stop.name}** through 6:45\u202FPM",
                    ),
                )
        }
        val alertResponse = AlertsStreamDataResponse(mapOf(alert.id to alert))

        objects.upcomingTrip(
            objects.prediction {
                departureTime = now.plus(5.minutes)
                routeId = routeD.id.idText
                stopId = stop.id
                trip = objects.trip {
                    routeId = routeD.id.idText
                    routePatternId = tripPattern.id
                }
            },
        )

        val filterState = RouteStopFilter(routeId = line.id, directionId = 0)
        val global = GlobalResponse(objects)
        val routeCardData =
            checkNotNull(
                RouteCardData.routeCardsForStopList(
                    listOf(stop.id) + stop.childStopIds,
                    global,
                    null,
                    ScheduleResponse(objects),
                    PredictionsStreamDataResponse(objects),
                    alertResponse,
                    now,
                    context = RouteCardData.Context.RouteStop,
                ),
            )
        val routeStopData = routeCardData.single().stopData.single()
        val leaf = routeStopData.data.first { it.direction.id == 0 }

        loadKoinMocks(objects) { settings = settingsRepository }
        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = filterState,
                tileFilter = null,
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("5 min").assertExists()
        composeTestRule.waitUntilExactlyOneExistsDefaultTimeout(
            hasText("Shuttle buses at ${stop.name}", true),
        )
    }

    @Test
    fun testShowsDownstreamAlert(): Unit = runBlocking {
        val alert = builder.alert {
            activePeriod(now, EasternTimeInstant(2026, Month.JULY, 10, 18, 25))
            effect = Alert.Effect.Suspension
            informedEntity(directionId = 0, route = route.id.idText, stop = downstreamStop.id)
            summaries =
                listOf(
                    AlertSummaryEntity(
                        "**Service suspended** at **Sample Stop 2** through 6:25\u202FPM",
                    ),
                )
        }
        val alertResponse = AlertsStreamDataResponse(mapOf(alert.id to alert))

        val filterState = RouteStopFilter(routeId = route.id, directionId = 0)

        val routeCardData =
            checkNotNull(
                RouteCardData.routeCardsForStopList(
                    listOf(stop.id),
                    globalResponse,
                    null,
                    null,
                    PredictionsStreamDataResponse(builder),
                    alertResponse,
                    now,
                    context = RouteCardData.Context.RouteStop,
                ),
            )
        val routeStopData = routeCardData.single().stopData.single()
        val leaf = routeStopData.data.first { it.direction.id == 0 }

        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = filterState,
                tileFilter = TripDetailsFilter(trip.id, null, null),
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = alertResponse,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onNodeWithText("Service suspended", true).assertCanBeDisplayed()
    }

    @Test
    fun testDoesntShowDownstreamAlertDifferentRouteThanSelectedTrip(): Unit = runBlocking {
        val objects = TestData.clone()
        val line = objects.getLine("line-Green")
        val copley = objects.getStop("place-coecl")
        val pru = objects.getStop("place-prmnl")

        val greenE = objects.getRoute("Green-E")
        val greenB = objects.getRoute("Green-B")

        val downstreamAlert = objects.alert {
            activePeriod(now.minus(10.minutes), null)
            effect = Alert.Effect.Suspension
            informedEntity(directionId = 0, route = greenE.id.idText, stop = copley.id)
            summaries =
                listOf(
                    AlertSummaryEntity(
                        "Green E downstream suspension",
                    ),
                )
        }

        val otherDownstreamAlert = objects.alert {
            activePeriod(now.minus(10.minutes), null)
            effect = Alert.Effect.Suspension
            informedEntity(directionId = 0, route = greenB.id.idText, stop = pru.id)
            summaries = listOf(AlertSummaryEntity("Green B downstream suspension"))
        }

        val selectedTrip = objects.trip {
            id = "trip_1"
            routeId = greenE.id.idText
            directionId = 0
            routePatternId = "Green-E-886-0"
            stopIds = objects.getTrip("canonical-Green-E-C1-0").stopIds
        }

        val prediction = objects.prediction {
            id = "prediction_1"
            stopId = copley.childStopIds.first()
            tripId = selectedTrip.id
            routeId = greenE.id.idText
            directionId = 0
            stopSequence = 14
            departureTime = now.plus(10.minutes)
        }
        val alertResponse =
            AlertsStreamDataResponse(
                mapOf(
                    downstreamAlert.id to downstreamAlert,
                    otherDownstreamAlert.id to otherDownstreamAlert,
                ),
            )

        val filterState = RouteStopFilter(routeId = line.id, directionId = 0)

        val leaf =
            RouteCardData.Leaf(
                LineOrRoute.Line(line, setOf(greenB, greenE)),
                copley,
                Direction("Outbound", "Westbound", 0),
                listOf(
                    objects.getRoutePattern("Green-E-886-0"),
                    objects.getRoutePattern("Green-B-812-0"),
                ),
                setOf(copley.id) + copley.childStopIds.toSet(),
                listOf(UpcomingTrip(selectedTrip, prediction = prediction)),
                alertsHere = emptyList(),
                true,
                hasSchedulesToday = true,
                now.minus(12.hours),
                alertsDownstream = listOf(downstreamAlert, otherDownstreamAlert),
                RouteCardData.Context.RouteStop,
            )

        loadKoinMocks(objects) { settings = settingsRepository }
        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = copley.id,
                routeStopFilter = filterState,
                tileFilter = TripDetailsFilter(selectedTrip.id, null, null, false),
                leaf = leaf,
                selectedDirection = Direction("Outbound", "Westbound", 0),
                allAlerts = alertResponse,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onNodeWithText("Green E downstream suspension", true).assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Green B downstream suspension", true).assertDoesNotExist()
    }

    @Test
    fun testShowsElevatorAlertOnlyOnce(): Unit = runBlocking {
        settings[Settings.StationAccessibility] = true
        builder.alert {
            effect = Alert.Effect.ElevatorClosure
            header = "Elevator Alert Header"
            informedEntity(listOf(Alert.InformedEntity.Activity.UsingWheelchair), stop = stop.id)
        }

        val filterState = RouteStopFilter(routeId = route.id, directionId = 0)

        val routeCardData =
            checkNotNull(
                RouteCardData.routeCardsForStopList(
                    listOf(stop.id),
                    globalResponse,
                    null,
                    null,
                    PredictionsStreamDataResponse(builder),
                    AlertsStreamDataResponse(builder),
                    now,
                    context = RouteCardData.Context.RouteStop,
                ),
            )
        val routeStopData = routeCardData.single().stopData.single()
        val leaf = routeStopData.data.first { it.direction.id == 0 }

        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = filterState,
                tileFilter = null,
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onNodeWithText("Elevator Closure").assertDoesNotExist()
        composeTestRule.onNodeWithText("Elevator Alert Header").assertCanBeDisplayed()
    }

    @Test
    fun testShowsParkingAlertOnlyOnce(): Unit = runBlocking {
        settings[Settings.ParkingAlerts] = true
        builder.alert {
            effect = Alert.Effect.ParkingClosure
            summaries = listOf(AlertSummaryEntity("Parking summary"))
            informedEntity(
                listOf(
                    Alert.InformedEntity.Activity.Board,
                    Alert.InformedEntity.Activity.ParkCar,
                ),
                stop = stop.id,
            )
        }

        val filterState = RouteStopFilter(routeId = route.id, directionId = 0)

        val routeCardData =
            checkNotNull(
                RouteCardData.routeCardsForStopList(
                    listOf(stop.id),
                    globalResponse,
                    null,
                    null,
                    PredictionsStreamDataResponse(builder),
                    AlertsStreamDataResponse(builder),
                    now,
                    context = RouteCardData.Context.RouteStop,
                ),
            )
        val routeStopData = routeCardData.single().stopData.single()
        val leaf = routeStopData.data.first { it.direction.id == 0 }

        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = filterState,
                tileFilter = null,
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onAllNodesWithText("Parking summary").assertCountEquals(1)
    }

    @Test
    fun testShowsSubwayDelayAlert(): Unit = runBlocking {
        val now = EasternTimeInstant.now()
        val alert = builder.alert {
            effect = Alert.Effect.Delay
            header = "Delays alert header"
            cause = Alert.Cause.HeavyRidership
            severity = 10
            informedEntity(
                directionId = 0,
                route = route.id.idText,
                routeType = RouteType.LIGHT_RAIL,
                stop = stop.id,
            )
        }
        val alertResponse = AlertsStreamDataResponse(mapOf(alert.id to alert))

        val filterState = RouteStopFilter(routeId = route.id, directionId = 0)

        val routeCardData =
            checkNotNull(
                RouteCardData.routeCardsForStopList(
                    listOf(stop.id),
                    globalResponse,
                    null,
                    null,
                    PredictionsStreamDataResponse(builder),
                    alertResponse,
                    now,
                    context = RouteCardData.Context.RouteStop,
                ),
            )
        val routeStopData = routeCardData.single().stopData.single()
        val leaf = routeStopData.data.first { it.direction.id == 0 }

        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = filterState,
                tileFilter = null,
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onNodeWithText("Delays due to heavy ridership").assertCanBeDisplayed()
    }

    @Test
    fun testShowsNotAccessibleAlert(): Unit = runBlocking {
        settings[Settings.StationAccessibility] = true
        val filterState = RouteStopFilter(routeId = route.id, directionId = 0)

        val routeCardData =
            checkNotNull(
                RouteCardData.routeCardsForStopList(
                    listOf(inaccessibleStop.id),
                    globalResponse,
                    null,
                    null,
                    PredictionsStreamDataResponse(builder),
                    AlertsStreamDataResponse(emptyMap()),
                    now,
                    RouteCardData.Context.RouteStop,
                ),
            )
        val routeStopData = routeCardData.single().stopData.single()
        val leaf = routeStopData.data.first { it.direction.id == 0 }

        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = inaccessibleStop.id,
                routeStopFilter = filterState,
                tileFilter = null,
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onNodeWithText("This stop is not accessible").assertCanBeDisplayed()
    }

    @Test
    fun testLoadsNextTrip(): Unit = runBlocking {
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop {}
        val route = objects.route { id = "Red" }

        val lineOrRoute = LineOrRoute.Route(route)
        val leaf =
            RouteCardData.Leaf(
                lineOrRoute,
                stop,
                Direction(0, route),
                emptyList(),
                setOf(stop.id),
                emptyList(),
                emptyList(),
                true,
                true,
                null,
                emptyList(),
                RouteCardData.Context.RouteStop,
            )

        val now = EasternTimeInstant.now()
        val nextSchedule = objects.schedule {
            departureTime = EasternTimeInstant(now.local.year + 1, Month.DECEMBER, 8, 8, 0)
        }

        loadKoinMocks {
            schedules =
                MockScheduleRepository(nextScheduleResponse = NextScheduleResponse(nextSchedule))
        }

        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = RouteStopFilter(route.id, 0),
                tileFilter = null,
                leaf = leaf,
                selectedDirection = Direction(0, route),
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule
            .onNode(hasTextMatching(Regex("^Next trip on \\w+, (Dec 8|8 Dec)$")))
            .assertCanBeDisplayed()
    }

    @Test
    fun testLoadsNextTripAgainWhenSelectedDirectionChanges(): Unit = runBlocking {
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop {}
        val route = objects.route { id = "Red" }

        val lineOrRoute = LineOrRoute.Route(route)
        val leaf =
            RouteCardData.Leaf(
                lineOrRoute,
                stop,
                Direction(0, route),
                emptyList(),
                setOf(stop.id),
                emptyList(),
                emptyList(),
                true,
                true,
                null,
                emptyList(),
                RouteCardData.Context.RouteStop,
            )

        val now = EasternTimeInstant.now()
        val nextSchedule = objects.schedule {
            departureTime = EasternTimeInstant(now.local.year + 1, Month.DECEMBER, 8, 8, 0)
        }

        var loadedNextTripForDirection: Int? = null

        loadKoinMocks {
            schedules =
                MockScheduleRepository(
                    nextScheduleResponse = NextScheduleResponse(nextSchedule),
                    nextScheduleCallback = { _, directionId ->
                        loadedNextTripForDirection = directionId
                    },
                )
        }

        var selectedDirection by mutableStateOf(Direction(0, route))

        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = RouteStopFilter(route.id, 0),
                tileFilter = null,
                leaf = leaf,
                selectedDirection = selectedDirection,
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.runOnIdle { selectedDirection = Direction(1, route) }
        composeTestRule.waitUntilDefaultTimeout { loadedNextTripForDirection == 1 }

        assert(loadedNextTripForDirection == 1)
    }

    @Test
    fun testShowsEarlyMorningCard() {
        val objects = ObjectCollectionBuilder()
        val route = objects.route {
            id = "route_1"
            type = RouteType.LIGHT_RAIL
            color = "DA291C"
            routePatternIds = mutableListOf("pattern_1")
        }
        val routePattern =
            objects.routePattern(route) {
                id = "pattern_1"
                directionId = 0
                representativeTripId = "trip_1"
            }

        val stop = objects.stop { id = "stop_1" }
        val trip = objects.trip {
            id = "trip_1"
            routeId = "route_1"
            directionId = 0
            routePatternId = "pattern_1"
        }

        val schedule = objects.schedule {
            tripId = "trip_1"
            stopId = "stop_1"
            departureTime = now.plus(10.minutes)
        }
        val now = EasternTimeInstant(2025, Month.NOVEMBER, 17, 3, 30)
        val subwayStartTime = EasternTimeInstant(2025, Month.NOVEMBER, 17, 9, 44)

        val lineOrRoute = LineOrRoute.Route(route)
        val leaf =
            RouteCardData.Leaf(
                lineOrRoute,
                stop,
                Direction(null, null, trip.directionId),
                listOf(routePattern),
                setOf(stop.id),
                listOf(UpcomingTrip(trip, schedule, null)),
                alertsHere = emptyList(),
                allDataLoaded = true,
                hasSchedulesToday = true,
                subwayServiceStartTime = subwayStartTime,
                alertsDownstream = emptyList(),
                RouteCardData.Context.RouteStop,
            )
        val routeStopData = RouteCardData.RouteStopData(route, stop, listOf(leaf))

        val routeStopFilter = RouteStopFilter(routeId = route.id, directionId = trip.directionId)
        val tripFilter = TripDetailsFilter(trip.id, null, null, false)

        loadKoinMocks(objects) { settings = settingsRepository }
        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = routeStopFilter,
                tileFilter = tripFilter,
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onNodeWithTag("sunrise").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Good morning!").assertCanBeDisplayed()
    }

    @Test
    fun testShowsFirstTripTileForEachBranchBeforeServiceStarts() {
        val objects = ObjectCollectionBuilder()
        val now = EasternTimeInstant(2025, Month.NOVEMBER, 17, 4, 0)
        val line = objects.line { id = "line-Green" }
        val b = objects.route {
            id = "Green-B"
            type = RouteType.LIGHT_RAIL
            lineId = line.id.idText
        }
        val c = objects.route {
            id = "Green-C"
            type = RouteType.LIGHT_RAIL
            lineId = line.id.idText
        }
        val bPattern =
            objects.routePattern(b) {
                typicality = RoutePattern.Typicality.Typical
                representativeTrip { headsign = "Boston College" }
            }
        val cPattern =
            objects.routePattern(c) {
                typicality = RoutePattern.Typicality.Typical
                representativeTrip { headsign = "Cleveland Circle" }
            }
        val stop = objects.stop {}
        fun scheduled(pattern: RoutePattern, minutes: Int) =
            objects.upcomingTrip(
                objects.schedule {
                    trip = objects.trip(pattern)
                    stopId = stop.id
                    departureTime = now + minutes.minutes
                },
            )

        val leaf =
            RouteCardData.Leaf(
                LineOrRoute.Line(line, setOf(b, c)),
                stop,
                Direction(0, b),
                listOf(bPattern, cPattern),
                setOf(stop.id),
                listOf(scheduled(bPattern, 70), scheduled(cPattern, 60)),
                alertsHere = emptyList(),
                allDataLoaded = true,
                hasSchedulesToday = true,
                subwayServiceStartTime = now + 60.minutes,
                alertsDownstream = emptyList(),
                RouteCardData.Context.RouteStop,
            )

        loadKoinMocks(objects) { settings = settingsRepository }
        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = RouteStopFilter(line.id, 0),
                tileFilter = null,
                leaf = leaf,
                selectedDirection = Direction("West", "Kenmore & West", 0),
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        fun firstTrainText(headsign: String, time: String) =
            hasTextMatching(
                Regex("^The first $headsign train is scheduled to arrive at $time\\sAM.*"),
            )

        composeTestRule.onNode(hasTextMatching(Regex("^First 5:00\\sAM$"))).assertCanBeDisplayed()
        composeTestRule.onNode(hasTextMatching(Regex("^First 5:10\\sAM$"))).assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Good morning!").assertCanBeDisplayed()
        // The tiles are in time order, and the first one starts selected
        composeTestRule.onNode(firstTrainText("Cleveland Circle", "5:00")).assertCanBeDisplayed()

        composeTestRule.onNodeWithText("Boston College").performClick()
        composeTestRule.onNode(firstTrainText("Boston College", "5:10")).assertCanBeDisplayed()
        composeTestRule.onNode(firstTrainText("Cleveland Circle", "5:00")).assertDoesNotExist()
    }

    @Test
    fun testShowsServiceEndedTileForEachBranchWithoutPredictions() {
        val objects = ObjectCollectionBuilder()
        val line = objects.line { id = "line-Green" }
        val b = objects.route {
            id = "Green-B"
            type = RouteType.LIGHT_RAIL
            lineId = line.id.idText
        }
        val c = objects.route {
            id = "Green-C"
            type = RouteType.LIGHT_RAIL
            lineId = line.id.idText
        }
        val bPattern =
            objects.routePattern(b) {
                typicality = RoutePattern.Typicality.Typical
                representativeTrip { headsign = "Boston College" }
            }
        val cPattern =
            objects.routePattern(c) {
                typicality = RoutePattern.Typicality.Typical
                representativeTrip { headsign = "Cleveland Circle" }
            }
        val stop = objects.stop {}
        val cScheduled =
            objects.upcomingTrip(
                objects.schedule {
                    trip = objects.trip(cPattern)
                    stopId = stop.id
                    departureTime = now + 10.minutes
                },
            )

        val leaf =
            RouteCardData.Leaf(
                LineOrRoute.Line(line, setOf(b, c)),
                stop,
                Direction(0, b),
                listOf(bPattern, cPattern),
                setOf(stop.id),
                listOf(cScheduled),
                alertsHere = emptyList(),
                allDataLoaded = true,
                hasSchedulesToday = true,
                subwayServiceStartTime = null,
                alertsDownstream = emptyList(),
                RouteCardData.Context.RouteStop,
            )

        loadKoinMocks(objects) { settings = settingsRepository }
        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = RouteStopFilter(line.id, 0),
                tileFilter = null,
                leaf = leaf,
                selectedDirection = Direction("West", "Kenmore & West", 0),
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onNodeWithText("Boston College").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Cleveland Circle").assertDoesNotExist()

        // The card for the whole stop says something else, so the tile doesn't start selected
        composeTestRule.onAllNodesWithText("Service ended").assertCountEquals(1)
        composeTestRule.onNodeWithText("Predictions unavailable").assertCanBeDisplayed()

        // Tapping the tile shows its card in place of the card for the whole stop
        composeTestRule.onNodeWithText("Boston College").performClick()
        composeTestRule.onAllNodesWithText("Service ended").assertCountEquals(2)
        composeTestRule.onNodeWithText("Predictions unavailable").assertDoesNotExist()
    }

    @Test
    fun testHidesEarlyMorningCardWhenPredictionsExist() {
        val objects = ObjectCollectionBuilder()
        val route = objects.route {
            id = "route_1"
            type = RouteType.LIGHT_RAIL
            color = "DA291C"
            routePatternIds = mutableListOf("pattern_1")
        }
        val routePattern =
            objects.routePattern(route) {
                id = "pattern_1"
                directionId = 0
                representativeTripId = "trip_1"
            }

        val stop = objects.stop { id = "stop_1" }
        val trip = objects.trip {
            id = "trip_1"
            routeId = "route_1"
            directionId = 0
            routePatternId = "pattern_1"
        }

        val schedule = objects.schedule {
            tripId = "trip_1"
            stopId = "stop_1"
            departureTime = now.plus(10.minutes)
        }
        val prediction = objects.prediction {
            id = "prediction_1"
            stopId = "stop_1"
            tripId = "trip_1"
            routeId = "route_1"
            directionId = 0
            departureTime = now.plus(10.minutes)
        }
        val now = EasternTimeInstant(2025, Month.NOVEMBER, 17, 3, 30)
        val subwayStartTime = EasternTimeInstant(2025, Month.NOVEMBER, 17, 9, 44)

        val lineOrRoute = LineOrRoute.Route(route)
        val leaf =
            RouteCardData.Leaf(
                lineOrRoute,
                stop,
                Direction(null, null, trip.directionId),
                listOf(routePattern),
                setOf(stop.id),
                listOf(UpcomingTrip(trip, schedule, prediction)),
                alertsHere = emptyList(),
                allDataLoaded = true,
                hasSchedulesToday = true,
                subwayServiceStartTime = subwayStartTime,
                alertsDownstream = emptyList(),
                RouteCardData.Context.RouteStop,
            )
        val routeStopData = RouteCardData.RouteStopData(route, stop, listOf(leaf))

        val routeStopFilter = RouteStopFilter(routeId = route.id, directionId = trip.directionId)
        val tripFilter = TripDetailsFilter(trip.id, null, null, false)

        loadKoinMocks(objects) { settings = settingsRepository }
        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = stop.id,
                routeStopFilter = routeStopFilter,
                tileFilter = tripFilter,
                leaf = leaf,
                selectedDirection = routeStopData.data.first().direction,
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }

        composeTestRule.onNodeWithTag("sunrise").assertIsNotDisplayed()
        composeTestRule.onNodeWithText("Good morning!").assertIsNotDisplayed()
    }

    private fun laterTripsLeaf(includeLaterSchedule: Boolean): RouteCardData.Leaf {
        val objects = ObjectCollectionBuilder()
        val route = objects.route {
            id = "route_1"
            type = RouteType.LIGHT_RAIL
        }
        val stop = objects.stop { id = "stop_1" }
        val predictedTrip = objects.trip {
            routeId = route.id.idText
            directionId = 0
        }
        val predicted =
            UpcomingTrip(
                predictedTrip,
                objects.prediction {
                    trip = predictedTrip
                    stopId = stop.id
                    departureTime = now.plus(5.minutes)
                },
            )
        val scheduledTrip = objects.trip {
            routeId = route.id.idText
            directionId = 0
        }
        val scheduled =
            UpcomingTrip(
                scheduledTrip,
                objects.schedule {
                    trip = scheduledTrip
                    stopId = stop.id
                    departureTime = now.plus(30.minutes)
                },
            )
        loadKoinMocks(objects) { settings = settingsRepository }
        return RouteCardData.Leaf(
            LineOrRoute.Route(route),
            stop,
            Direction(0, route),
            emptyList(),
            setOf(stop.id),
            if (includeLaterSchedule) listOf(predicted, scheduled) else listOf(predicted),
            alertsHere = emptyList(),
            allDataLoaded = true,
            hasSchedulesToday = true,
            subwayServiceStartTime = null,
            alertsDownstream = emptyList(),
            RouteCardData.Context.RouteStop,
        )
    }

    private fun setLaterTripsContent(
        leaf: RouteCardData.Leaf,
        tileFilter: TileFilter? = null,
    ) {
        composeTestRule.setContent {
            RouteStopDeparturesView(
                stopId = leaf.stop.id,
                routeStopFilter = RouteStopFilter(leaf.lineOrRoute.id, leaf.direction.id),
                tileFilter = tileFilter,
                leaf = leaf,
                selectedDirection = leaf.direction,
                allAlerts = null,
                now = now,
                updateTripFilter = {},
                tileScrollState = rememberScrollState(),
                isFavorite = false,
                openModal = {},
                openSheetRoute = {},
            )
        }
    }

    @Test
    fun testPredictionsNotYetAvailableInitiallySelected() {
        setLaterTripsContent(
            laterTripsLeaf(includeLaterSchedule = true),
            TileFilter.PredictionsNotYetAvailable,
        )

        composeTestRule
            .onNode(
                hasText("Predictions not\navailable yet", substring = true) and hasClickAction(),
            )
            .assertIsSelected()
        composeTestRule
            .onNodeWithText(
                "We don’t have predictions for later trips yet, but they’ll appear here closer to the time of service.",
                substring = true,
            )
            .assertExists()
    }

    @Test
    fun testShowsPredictionsNotYetAvailableTile() {
        setLaterTripsContent(laterTripsLeaf(includeLaterSchedule = true))

        composeTestRule.onNodeWithText("5 min").assertExists()
        composeTestRule
            .onNodeWithText(
                "We don’t have predictions for later trips yet, but they’ll appear here closer to the time of service.",
                substring = true,
            )
            .assertDoesNotExist()

        composeTestRule
            .onNodeWithText("Predictions not\navailable yet", substring = true)
            .assertHasClickAction()
            .performClick()

        composeTestRule
            .onNodeWithText(
                "We don’t have predictions for later trips yet, but they’ll appear here closer to the time of service.",
                substring = true,
            )
            .assertExists()
    }

    @Test
    fun testHidesPredictionsNotYetAvailableTileWithoutLaterSchedules() {
        setLaterTripsContent(laterTripsLeaf(includeLaterSchedule = false))

        composeTestRule.onNodeWithText("5 min").assertExists()
        composeTestRule
            .onNodeWithText("Predictions not\navailable yet", substring = true)
            .assertDoesNotExist()
    }
}
