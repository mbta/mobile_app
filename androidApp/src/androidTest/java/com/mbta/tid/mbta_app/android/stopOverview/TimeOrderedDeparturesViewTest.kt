package com.mbta.tid.mbta_app.android.stopOverview

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mbta.tid.mbta_app.android.loadKoinMocks
import com.mbta.tid.mbta_app.android.testUtils.waitUntilExactlyOneExistsDefaultTimeout
import com.mbta.tid.mbta_app.model.Alert
import com.mbta.tid.mbta_app.model.DepartureGroupingMode
import com.mbta.tid.mbta_app.model.Direction
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteStopDirection
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.RouteStopPageFilters
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.StopOverviewPageFilters
import com.mbta.tid.mbta_app.model.TileFilter
import com.mbta.tid.mbta_app.model.TripDetailsFilter
import com.mbta.tid.mbta_app.model.UpcomingTrip
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.stopOverviewPage.TimeOrderedDepartures
import com.mbta.tid.mbta_app.repositories.MockSettingsRepository
import com.mbta.tid.mbta_app.repositories.Settings
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.NavigationCallbacks
import com.mbta.tid.mbta_app.viewModel.MockStopCentricViewModel
import com.mbta.tid.mbta_app.viewModel.StopCentricViewModel
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.koin.compose.koinInject

@OptIn(ExperimentalTestApi::class)
class TimeOrderedDeparturesViewTest {
    val builder = ObjectCollectionBuilder()
    val now = EasternTimeInstant.now()
    val route = builder.route {
        type = RouteType.BUS
        shortName = "57"
        directionNames = listOf("Outbound", "Inbound")
        directionDestinations = listOf("Watertown", "Kenmore")
    }
    val lineOrRoute = LineOrRoute.Route(route)
    val stop = builder.stop { name = "Sample Stop" }
    val departureTrip = builder.trip {
        routeId = route.id.idText
        headsign = "Watertown Yard"
    }
    val prediction = builder.prediction {
        trip = departureTrip
        stopId = stop.id
        stopSequence = 4
        departureTime = now.plus(3.minutes)
    }

    val leafWithDepartures =
        RouteCardData.Leaf(
            lineOrRoute,
            stop,
            Direction(0, route),
            emptyList(),
            setOf(stop.id),
            listOf(UpcomingTrip(departureTrip, prediction)),
            alertsHere = emptyList(),
            allDataLoaded = true,
            hasSchedulesToday = true,
            subwayServiceStartTime = null,
            alertsDownstream = emptyList(),
            context = RouteCardData.Context.StopOverview,
        )
    val routeCards =
        listOf(
            RouteCardData(
                lineOrRoute,
                listOf(
                    RouteCardData.RouteStopData(
                        route,
                        stop,
                        listOf(leafWithDepartures),
                    ),
                ),
                now,
            ),
        )
    val global = GlobalResponse(builder)

    @get:Rule val composeTestRule = createComposeRule(effectContext = UnconfinedTestDispatcher())

    @Before
    fun setUp() {
        loadKoinMocks(builder) {
            settings = MockSettingsRepository(mapOf(Settings.TimeOrderedDepartures to true))
        }
    }

    private fun setContent(
        vm: MockStopCentricViewModel,
        updatePageFilters: (RouteStopPageFilters) -> Unit = {},
        isFavorite: (RouteStopDirection) -> Boolean? = { false },
    ) {
        composeTestRule.setContent {
            StopOverviewView(
                stopId = stop.id,
                now = now,
                isFavorite = isFavorite,
                navCallbacks = NavigationCallbacks.empty,
                updatePageFilters = updatePageFilters,
                openModal = {},
                errorBannerViewModel = koinInject(),
                stopCentricViewModel = vm,
            )
        }
    }

    @Test
    fun testTogglesMode() {
        val vm =
            MockStopCentricViewModel(
                StopCentricViewModel.State(
                    StopCentricViewModel.RouteData.StopOverview(
                        StopOverviewPageFilters(stop.id),
                        routeCards,
                        TimeOrderedDepartures.empty(),
                    ),
                ),
            )
        var mode: DepartureGroupingMode? = null
        vm.onSetDepartureGroupingMode = { mode = it }
        setContent(vm)

        composeTestRule.waitUntilExactlyOneExistsDefaultTimeout(hasText("By time"))
        composeTestRule.onNodeWithText("By route").assertExists()
        composeTestRule.onNodeWithText("By time").performClick()
        composeTestRule.waitForIdle()
        assertEquals(DepartureGroupingMode.ByTime, mode)
    }

    @Test
    fun testDisplaysTimeOrderedDepartures() {
        val vm =
            MockStopCentricViewModel(
                StopCentricViewModel.State(
                    StopCentricViewModel.RouteData.StopOverview(
                        StopOverviewPageFilters(stop.id),
                        routeCards,
                        TimeOrderedDepartures.build(
                            routeCards,
                            emptySet(),
                            emptySet(),
                            global,
                            now,
                        ),
                    ),
                    departureGroupingMode = DepartureGroupingMode.ByTime,
                ),
            )
        var openedFilters: RouteStopPageFilters? = null
        setContent(vm, updatePageFilters = { openedFilters = it })

        composeTestRule.waitUntilExactlyOneExistsDefaultTimeout(hasText("Watertown Yard"))
        composeTestRule.onNodeWithText("3 min").assertExists()
        composeTestRule.onNodeWithText("No upcoming departures").assertDoesNotExist()

        composeTestRule
            .onNodeWithText("Watertown Yard")
            .assert(
                SemanticsMatcher("has trip information click label") { node ->
                    node.config.getOrNull(SemanticsActions.OnClick)?.label ==
                        "display more information about this trip"
                },
            )
        composeTestRule.onNodeWithText("Watertown Yard").performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            RouteStopPageFilters(
                stop.id,
                RouteStopFilter(route.id, 0),
                TripDetailsFilter(departureTrip.id, null, 4),
            ),
            openedFilters,
        )
    }

    @Test
    fun testNoUpcomingDeparturesWithOtherDepartures() {
        val routeCards =
            listOf(
                RouteCardData(
                    lineOrRoute,
                    listOf(
                        RouteCardData.RouteStopData(
                            route,
                            stop,
                            listOf(
                                leafWithDepartures,
                                RouteCardData.Leaf(
                                    lineOrRoute,
                                    stop,
                                    Direction(1, route),
                                    emptyList(),
                                    setOf(stop.id),
                                    emptyList(),
                                    alertsHere = emptyList(),
                                    allDataLoaded = true,
                                    hasSchedulesToday = true,
                                    subwayServiceStartTime = null,
                                    alertsDownstream = emptyList(),
                                    context = RouteCardData.Context.StopOverview,
                                ),
                            ),
                        ),
                    ),
                    now,
                ),
            )

        val vm =
            MockStopCentricViewModel(
                StopCentricViewModel.State(
                    StopCentricViewModel.RouteData.StopOverview(
                        StopOverviewPageFilters(stop.id),
                        routeCards,
                        TimeOrderedDepartures.build(
                            routeCards,
                            emptySet(),
                            emptySet(),
                            global,
                            now,
                        ),
                    ),
                    departureGroupingMode = DepartureGroupingMode.ByTime,
                ),
            )
        setContent(vm)
        composeTestRule.waitUntilExactlyOneExistsDefaultTimeout(hasText("Watertown Yard"))
        composeTestRule.onNodeWithText("3 min").assertExists()
        composeTestRule.onNodeWithText("No upcoming departures").assertExists()
        composeTestRule.onNodeWithText("Predictions not available").assertDoesNotExist()
        composeTestRule.onNodeWithText("Service ended").assertExists()
    }

    @Test
    fun testPredictionsUnavailableWithOtherDepartures() {
        val objects = ObjectCollectionBuilder()
        val route = objects.route {
            id = "red"
            longName = "Red"
            type = RouteType.HEAVY_RAIL
        }

        val trip0 = objects.trip {
            routeId = route.id.idText
            headsign = "Alewife"
        }
        val prediction0 = objects.prediction {
            this.trip = trip0
            stopId = stop.id
            departureTime = now.plus(3.minutes)
        }

        val trip1 = objects.trip {
            routeId = route.id.idText
        }
        val schedule1 = objects.schedule {
            this.trip = trip1
            stopId = stop.id
            departureTime = now.plus(5.minutes)
        }

        val routeCards =
            listOf(
                RouteCardData(
                    LineOrRoute.Route(route),
                    listOf(
                        RouteCardData.RouteStopData(
                            route,
                            stop,
                            listOf(
                                RouteCardData.Leaf(
                                    LineOrRoute.Route(route),
                                    stop,
                                    Direction(0, route),
                                    emptyList(),
                                    setOf(stop.id),
                                    listOf(UpcomingTrip(trip0, prediction = prediction0)),
                                    alertsHere = emptyList(),
                                    allDataLoaded = true,
                                    hasSchedulesToday = true,
                                    subwayServiceStartTime = null,
                                    alertsDownstream = emptyList(),
                                    context = RouteCardData.Context.StopOverview,
                                ),
                                RouteCardData.Leaf(
                                    LineOrRoute.Route(route),
                                    stop,
                                    Direction(1, route),
                                    emptyList(),
                                    setOf(stop.id),
                                    listOf(UpcomingTrip(trip1, schedule = schedule1)),
                                    alertsHere = emptyList(),
                                    allDataLoaded = true,
                                    hasSchedulesToday = true,
                                    subwayServiceStartTime = null,
                                    alertsDownstream = emptyList(),
                                    context = RouteCardData.Context.StopOverview,
                                ),
                            ),
                        ),
                    ),
                    now,
                ),
            )

        val vm =
            MockStopCentricViewModel(
                StopCentricViewModel.State(
                    StopCentricViewModel.RouteData.StopOverview(
                        StopOverviewPageFilters(stop.id),
                        routeCards,
                        TimeOrderedDepartures.build(
                            routeCards,
                            emptySet(),
                            emptySet(),
                            global,
                            now,
                        ),
                    ),
                    departureGroupingMode = DepartureGroupingMode.ByTime,
                ),
            )
        setContent(vm)
        composeTestRule.waitUntilExactlyOneExistsDefaultTimeout(hasText("Alewife"))
        composeTestRule.onNodeWithText("3 min").assertExists()
        composeTestRule.onNodeWithText("No upcoming departures").assertDoesNotExist()
        composeTestRule.onNodeWithText("Predictions not available").assertExists()
        composeTestRule.onNodeWithText("Predictions unavailable").assertExists()
    }

    @Test
    fun testLaterPredictionsRowOpensInfoTile() {
        val subway = builder.route {
            id = "Red"
            type = RouteType.HEAVY_RAIL
            longName = "Red Line"
        }
        val trip = builder.trip { routeId = subway.id.idText }
        val predicted = builder.prediction {
            this.trip = trip
            stopId = stop.id
            departureTime = now.plus(2.minutes)
        }
        val laterTrip = builder.trip { routeId = subway.id.idText }
        val schedule = builder.schedule {
            this.trip = laterTrip
            stopId = stop.id
            departureTime = now.plus(20.minutes)
        }
        val subwayLine = LineOrRoute.Route(subway)
        val leaf =
            RouteCardData.Leaf(
                subwayLine,
                stop,
                Direction(0, subway),
                emptyList(),
                setOf(stop.id),
                listOf(UpcomingTrip(trip, predicted), UpcomingTrip(laterTrip, schedule)),
                alertsHere = emptyList(),
                allDataLoaded = true,
                hasSchedulesToday = true,
                subwayServiceStartTime = null,
                alertsDownstream = emptyList(),
                context = RouteCardData.Context.StopOverview,
            )
        val cards =
            listOf(
                RouteCardData(
                    subwayLine,
                    listOf(RouteCardData.RouteStopData(subway, stop, listOf(leaf))),
                    now,
                ),
            )
        val vm =
            MockStopCentricViewModel(
                StopCentricViewModel.State(
                    StopCentricViewModel.RouteData.StopOverview(
                        StopOverviewPageFilters(stop.id),
                        cards,
                        TimeOrderedDepartures.build(
                            cards,
                            emptySet(),
                            emptySet(),
                            GlobalResponse(builder),
                            now,
                        ),
                    ),
                    departureGroupingMode = DepartureGroupingMode.ByTime,
                ),
            )
        var opened: RouteStopPageFilters? = null
        setContent(vm, updatePageFilters = { opened = it })

        composeTestRule.onNodeWithText("Later predictions not available yet").performClick()
        assertEquals(
            RouteStopPageFilters(
                stop.id,
                RouteStopFilter(subway.id, 0),
                TileFilter.PredictionsNotYetAvailable,
            ),
            opened,
        )
    }

    @Test
    fun testFavoriteAndWarningScopedToDirection() {
        val reverseTrip = builder.trip {
            routeId = route.id.idText
            directionId = 1
            headsign = "Kenmore"
        }
        val reversePrediction = builder.prediction {
            trip = reverseTrip
            stopId = stop.id
            departureTime = now.plus(5.minutes)
        }
        fun leaf(directionId: Int, trip: UpcomingTrip, alertsDownstream: List<Alert>) =
            RouteCardData.Leaf(
                lineOrRoute,
                stop,
                Direction(directionId, route),
                emptyList(),
                setOf(stop.id),
                listOf(trip),
                alertsHere = emptyList(),
                allDataLoaded = true,
                hasSchedulesToday = true,
                subwayServiceStartTime = null,
                alertsDownstream = alertsDownstream,
                context = RouteCardData.Context.StopOverview,
            )
        val warning = builder.alert { effect = Alert.Effect.Detour }
        val outboundLeaf = leaf(0, UpcomingTrip(departureTrip, prediction), listOf(warning))
        val reverseLeaf = leaf(1, UpcomingTrip(reverseTrip, reversePrediction), emptyList())
        val cards =
            listOf(
                RouteCardData(
                    lineOrRoute,
                    listOf(
                        RouteCardData.RouteStopData(route, stop, listOf(outboundLeaf, reverseLeaf)),
                    ),
                    now,
                ),
            )
        val vm =
            MockStopCentricViewModel(
                StopCentricViewModel.State(
                    StopCentricViewModel.RouteData.StopOverview(
                        StopOverviewPageFilters(stop.id),
                        cards,
                        TimeOrderedDepartures.build(cards, emptySet(), emptySet(), global, now),
                    ),
                    departureGroupingMode = DepartureGroupingMode.ByTime,
                ),
            )
        setContent(vm, isFavorite = { it == outboundLeaf.routeStopDirection })

        composeTestRule.onNodeWithText("Kenmore").assertExists()
        composeTestRule
            .onAllNodes(hasContentDescription("favorite stop 57 bus"))
            .assertCountEquals(1)
        composeTestRule.onAllNodes(hasContentDescription("Alert")).assertCountEquals(1)
    }
}
