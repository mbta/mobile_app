package com.mbta.tid.mbta_app.android.nearbyTransit

import android.Manifest
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.testing.TestLifecycleOwner
import androidx.test.rule.GrantPermissionRule
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraState
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.extension.compose.animation.viewport.MapViewportState as RawMapViewportState
import com.mbta.tid.mbta_app.android.component.sheet.rememberBottomSheetScaffoldState
import com.mbta.tid.mbta_app.android.loadKoinMocks
import com.mbta.tid.mbta_app.android.location.IViewportProvider
import com.mbta.tid.mbta_app.android.location.MockFusedLocationProviderClient
import com.mbta.tid.mbta_app.android.location.MockLocationDataManager
import com.mbta.tid.mbta_app.android.location.ViewportProvider
import com.mbta.tid.mbta_app.android.map.IMapboxConfigManager
import com.mbta.tid.mbta_app.android.map.ManageMapboxConfig
import com.mbta.tid.mbta_app.android.pages.MapAndSheetPage
import com.mbta.tid.mbta_app.android.pages.NearbyTransit
import com.mbta.tid.mbta_app.android.testUtils.assertCanBeDisplayed
import com.mbta.tid.mbta_app.android.testUtils.waitUntilDefaultTimeout
import com.mbta.tid.mbta_app.android.testUtils.waitUntilDoesNotExistDefaultTimeout
import com.mbta.tid.mbta_app.android.testUtils.waitUntilExactlyOneExistsDefaultTimeout
import com.mbta.tid.mbta_app.android.util.LocalLocationClient
import com.mbta.tid.mbta_app.map.MapDefaults
import com.mbta.tid.mbta_app.map.MapViewportState
import com.mbta.tid.mbta_app.model.Direction
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.LocationType
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.UpcomingTrip
import com.mbta.tid.mbta_app.model.response.AlertsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.response.NearbyResponse
import com.mbta.tid.mbta_app.repositories.MockNearbyRepository
import com.mbta.tid.mbta_app.repositories.MockSettingsRepository
import com.mbta.tid.mbta_app.repositories.Settings
import com.mbta.tid.mbta_app.routes.SheetRoutes
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.viewModel.ErrorBannerViewModel
import com.mbta.tid.mbta_app.viewModel.IErrorBannerViewModel
import com.mbta.tid.mbta_app.viewModel.IMapViewModel
import com.mbta.tid.mbta_app.viewModel.MapViewModel
import com.mbta.tid.mbta_app.viewModel.MockNearbyViewModel
import com.mbta.tid.mbta_app.viewModel.NearbyViewModel
import dev.mokkery.MockMode
import dev.mokkery.answering.calls
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.everySuspend
import dev.mokkery.matcher.any
import dev.mokkery.mock
import dev.mokkery.spy
import dev.mokkery.verify
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.Test
import org.koin.test.KoinTest
import org.maplibre.spatialk.geojson.Position

@OptIn(ExperimentalMaterial3Api::class, ExperimentalTestApi::class)
class MapAndSheetPageTest : KoinTest {
    val builder = ObjectCollectionBuilder()
    val now = EasternTimeInstant.now()
    val route = builder.route {
        id = "route_1"
        type = RouteType.BUS
        color = "FF0000"
        directionNames = listOf("North", "South")
        directionDestinations = listOf("Downtown", "Uptown")
        longName = "Sample Route Long Name"
        shortName = "Sample Route"
        textColor = "000000"
        routePatternIds = mutableListOf("pattern_1", "pattern_2")
    }
    val routePatternOne =
        builder.routePattern(route) {
            id = "pattern_1"
            directionId = 0
            name = "Sample Route Pattern"
            routeId = "route_1"
            representativeTripId = "trip_1"
        }
    val routePatternTwo =
        builder.routePattern(route) {
            id = "pattern_2"
            directionId = 1
            name = "Sample Route Pattern Two"
            routeId = "route_1"
            representativeTripId = "trip_1"
        }
    val sampleStop = builder.stop {
        id = "stop_1"
        name = "Sample Stop"
        locationType = LocationType.STOP
        latitude = 0.0
        longitude = 0.0
    }
    val trip = builder.trip {
        id = "trip_1"
        routeId = "route_1"
        directionId = 0
        headsign = "Sample Headsign"
        routePatternId = "pattern_1"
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
    val greenLineRoute = builder.route {
        id = "Green-B"
        type = RouteType.LIGHT_RAIL
        color = "008000"
        directionNames = listOf("Inbound", "Outbound")
        directionDestinations = listOf("Park Street", "Lechmere")
        longName = "Green Line Long Name"
        shortName = "Green Line"
        textColor = "FFFFFF"
        lineId = "line-Green"
        routePatternIds = mutableListOf("pattern_3", "pattern_4")
    }
    val greenLineRoutePatternOne =
        builder.routePattern(greenLineRoute) {
            id = "pattern_3"
            directionId = 0
            name = "Green Line Pattern"
            routeId = "Green-B"
            representativeTripId = "trip_2"
        }
    val greenLine = builder.line {
        id = "line-Green"
        shortName = "Green Line"
        longName = "Green Line Long Name"
        color = "008000"
        textColor = "FFFFFF"
    }
    val greenLineStop = builder.stop {
        id = "stop_2"
        name = "Green Line Stop"
        locationType = LocationType.STOP
        latitude = 0.0
        longitude = 0.0
    }
    val greenLineTrip = builder.trip {
        id = "trip_2"
        routeId = "Green-B"
        directionId = 0
        headsign = "Green Line Head Sign"
        routePatternId = "pattern_3"
    }
    val greenLinePrediction = builder.prediction {
        id = "prediction_2"
        revenue = true
        stopId = "stop_2"
        tripId = "trip_2"
        routeId = "Green-B"
        stopSequence = 1
        directionId = 0
        arrivalTime = now.plus(5.minutes)
        departureTime = now.plus(5.5.minutes)
    }

    val globalResponse =
        GlobalResponse(
            builder,
            mutableMapOf(
                sampleStop.id to listOf(routePatternOne.id, routePatternTwo.id),
                greenLineStop.id to listOf(greenLineRoutePatternOne.id),
            ),
        )

    fun loadMocks(hideMaps: Boolean = false) =
        loadKoinMocks(
            builder,
            repositoryOverrides = {
                nearby =
                    MockNearbyRepository(
                        response = NearbyResponse(listOf(sampleStop.id, greenLineStop.id)),
                    )
                settings = MockSettingsRepository(mapOf(Settings.HideMaps to hideMaps))
            },
        )

    val viewportProvider = ViewportProvider(RawMapViewportState())

    @get:Rule
    val runtimePermissionRule = GrantPermissionRule.grant(Manifest.permission.ACCESS_FINE_LOCATION)
    @get:Rule val composeTestRule = createComposeRule(effectContext = UnconfinedTestDispatcher())

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testMapAndSheetPageDisplaysCorrectly() {
        val mockMapVM = mock<IMapViewModel>(MockMode.autofill)
        val nearbyVM =
            MockNearbyViewModel(
                NearbyViewModel.State(
                    false,
                    listOf(
                        RouteCardData(
                            LineOrRoute.Route(route),
                            listOf(
                                RouteCardData.RouteStopData(
                                    LineOrRoute.Route(route),
                                    sampleStop,
                                    data =
                                        listOf(
                                            RouteCardData.Leaf(
                                                LineOrRoute.Route(route),
                                                sampleStop,
                                                Direction(0, route),
                                                listOf(routePatternOne),
                                                setOf(sampleStop.id),
                                                listOf(UpcomingTrip(trip, prediction = prediction)),
                                                emptyList(),
                                                true,
                                                hasSchedulesToday = true,
                                                subwayServiceStartTime = null,
                                                emptyList(),
                                                RouteCardData.Context.NearbyTransit,
                                            ),
                                            RouteCardData.Leaf(
                                                LineOrRoute.Route(route),
                                                sampleStop,
                                                Direction(null, null, 1),
                                                listOf(routePatternTwo),
                                                setOf(sampleStop.id),
                                                emptyList(),
                                                emptyList(),
                                                true,
                                                hasSchedulesToday = true,
                                                subwayServiceStartTime = null,
                                                emptyList(),
                                                RouteCardData.Context.NearbyTransit,
                                            ),
                                        ),
                                ),
                            ),
                            now,
                        ),
                        RouteCardData(
                            LineOrRoute.Line(greenLine, setOf(greenLineRoute)),
                            listOf(
                                RouteCardData.RouteStopData(
                                    LineOrRoute.Line(greenLine, setOf(greenLineRoute)),
                                    greenLineStop,
                                    data =
                                        listOf(
                                            RouteCardData.Leaf(
                                                LineOrRoute.Line(greenLine, setOf(greenLineRoute)),
                                                greenLineStop,
                                                Direction(0, greenLineRoute),
                                                listOf(greenLineRoutePatternOne),
                                                setOf(greenLineStop.id),
                                                listOf(
                                                    UpcomingTrip(
                                                        greenLineTrip,
                                                        prediction = greenLinePrediction,
                                                    ),
                                                ),
                                                emptyList(),
                                                true,
                                                hasSchedulesToday = true,
                                                subwayServiceStartTime = null,
                                                emptyList(),
                                                RouteCardData.Context.NearbyTransit,
                                            ),
                                        ),
                                ),
                            ),
                            now,
                        ),
                    ),
                    loadedLocation = Position(0.0, 0.0),
                    loadedStopIds = listOf(sampleStop.id, greenLineStop.id),
                ),
            )
        val flow = MutableStateFlow(null).asStateFlow()
        every { mockMapVM.models } returns
            MutableStateFlow(MapViewModel.State(MapViewModel.LayerState.Overview, true))
        loadMocks()
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalLocationClient provides MockFusedLocationProviderClient(),
            ) {
                ManageMapboxConfig()
                MapAndSheetPage(
                    Modifier,
                    NearbyTransit(
                        alertData = AlertsStreamDataResponse(builder.alerts),
                        globalResponse = globalResponse,
                        lastLoadedLocationState = remember { mutableStateOf(Position(0.0, 0.0)) },
                        isTargetingState = remember { mutableStateOf(false) },
                        scaffoldState = rememberBottomSheetScaffoldState(),
                        locationDataManager = MockLocationDataManager(),
                        viewportProvider = viewportProvider,
                    ),
                    flow,
                    {},
                    SheetRoutes.NearbyTransit,
                    false,
                    {},
                    {},
                    bottomBar = {},
                    mockMapVM,
                    nearbyViewModel = nearbyVM,
                )
            }
        }

        composeTestRule.waitUntilDoesNotExistDefaultTimeout(hasContentDescription("Loading…"))

        composeTestRule.waitUntilExactlyOneExistsDefaultTimeout(hasTestTag("Mapbox map"))
        composeTestRule.onNodeWithTag("Mapbox map").assertCanBeDisplayed()

        composeTestRule
            .onNodeWithContentDescription("Drag handle")
            .performSemanticsAction(SemanticsActions.Expand)

        composeTestRule.onNodeWithText("Nearby Transit").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Stops").assertCanBeDisplayed()

        composeTestRule.onNodeWithText("Green Line Long Name").assertExists()
        composeTestRule.onNodeWithText("Green Line Stop").assertExists()
        composeTestRule.onNodeWithText("Green Line Head Sign").assertExists()
        composeTestRule.onNodeWithText("5 min").assertExists()

        composeTestRule.onNodeWithText("Sample Route").assertExists()
        composeTestRule.onNodeWithText("Sample Stop").assertExists()
        composeTestRule.onNodeWithText("Sample Headsign").assertExists()
        composeTestRule.onNodeWithText("1 min").assertExists()
    }

    @Test
    fun testErrorBannerPageChangeCalled() {
        val mockMapVM = mock<IMapViewModel>(MockMode.autofill)
        every { mockMapVM.models } returns
            MutableStateFlow(MapViewModel.State(MapViewModel.LayerState.Overview, true))

        val mockErrorVM = mock<IErrorBannerViewModel>(MockMode.autofill)
        every { mockErrorVM.models } returns MutableStateFlow(ErrorBannerViewModel.State())

        val flow = MutableStateFlow(null).asStateFlow()

        loadMocks()
        composeTestRule.setContent {
            var entrypoint by remember {
                mutableStateOf<SheetRoutes.Entrypoint>(SheetRoutes.NearbyTransit)
            }

            CompositionLocalProvider(
                LocalLocationClient provides MockFusedLocationProviderClient(),
            ) {
                MapAndSheetPage(
                    Modifier,
                    NearbyTransit(
                        alertData = AlertsStreamDataResponse(builder.alerts),
                        globalResponse = globalResponse,
                        lastLoadedLocationState = remember { mutableStateOf(Position(0.0, 0.0)) },
                        isTargetingState = remember { mutableStateOf(false) },
                        scaffoldState = rememberBottomSheetScaffoldState(),
                        locationDataManager = MockLocationDataManager(),
                        viewportProvider = viewportProvider,
                    ),
                    flow,
                    {},
                    entrypoint,
                    false,
                    {},
                    {},
                    bottomBar = {},
                    mockMapVM,
                    errorBannerViewModel = mockErrorVM,
                )
            }

            LaunchedEffect(Unit) { entrypoint = SheetRoutes.Favorites }
        }

        composeTestRule.waitForIdle()

        verify { mockErrorVM.setSheetRoute(SheetRoutes.Favorites) }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testReloadsMapboxConfigOnError() {

        open class MockConfigManager : IMapboxConfigManager {
            var mutableLastErrorTimestamp = MutableStateFlow<EasternTimeInstant?>(null)
            override var lastMapboxErrorTimestamp: Flow<EasternTimeInstant?> =
                mutableLastErrorTimestamp
            override val configLoadAttempted: StateFlow<Boolean> = MutableStateFlow(value = false)
            var loadConfigCalledCount = 0

            override suspend fun loadConfig() {
                loadConfigCalledCount += 1
            }
        }
        val mockMapVM = mock<IMapViewModel>(MockMode.autofill)
        every { mockMapVM.models } returns
            MutableStateFlow(MapViewModel.State(MapViewModel.LayerState.Overview, true))
        val mockConfigManager = MockConfigManager()

        val flow = MutableStateFlow(null).asStateFlow()

        loadMocks()
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalLocationClient provides MockFusedLocationProviderClient(),
            ) {
                ManageMapboxConfig(mapboxConfigManager = mockConfigManager)
                MapAndSheetPage(
                    Modifier,
                    NearbyTransit(
                        alertData = AlertsStreamDataResponse(builder.alerts),
                        globalResponse = globalResponse,
                        lastLoadedLocationState = remember { mutableStateOf(Position(0.0, 0.0)) },
                        isTargetingState = remember { mutableStateOf(false) },
                        scaffoldState = rememberBottomSheetScaffoldState(),
                        locationDataManager = MockLocationDataManager(),
                        viewportProvider = viewportProvider,
                    ),
                    flow,
                    {},
                    SheetRoutes.NearbyTransit,
                    false,
                    {},
                    {},
                    bottomBar = {},
                    mapViewModel = mockMapVM,
                    mapboxConfigManager = mockConfigManager,
                )
            }
        }

        composeTestRule.waitUntilDoesNotExistDefaultTimeout(
            hasContentDescription("Loading…", substring = true),
        )

        composeTestRule.waitUntilDefaultTimeout { mockConfigManager.loadConfigCalledCount == 1 }
        mockConfigManager.mutableLastErrorTimestamp.tryEmit(EasternTimeInstant.now())

        composeTestRule.waitUntilDefaultTimeout { mockConfigManager.loadConfigCalledCount == 2 }
    }

    @Test
    fun testHidesMap() {
        val mockMapVM = mock<IMapViewModel>(MockMode.autofill)
        every { mockMapVM.models } returns
            MutableStateFlow(MapViewModel.State(MapViewModel.LayerState.Overview, true))
        val flow = MutableStateFlow(null).asStateFlow()

        loadMocks(hideMaps = true)
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalLocationClient provides MockFusedLocationProviderClient(),
            ) {
                MapAndSheetPage(
                    Modifier,
                    NearbyTransit(
                        alertData = AlertsStreamDataResponse(builder.alerts),
                        globalResponse = globalResponse,
                        lastLoadedLocationState = remember { mutableStateOf(Position(0.0, 0.0)) },
                        isTargetingState = remember { mutableStateOf(false) },
                        scaffoldState = rememberBottomSheetScaffoldState(),
                        locationDataManager = MockLocationDataManager(),
                        viewportProvider = viewportProvider,
                    ),
                    flow,
                    {},
                    SheetRoutes.NearbyTransit,
                    false,
                    {},
                    {},
                    bottomBar = {},
                    mockMapVM,
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Mapbox Logo").assertDoesNotExist()
    }

    @Test
    fun testLocationServicesButtonWhenMapHidden() {
        val mockMapVM = mock<IMapViewModel>(MockMode.autofill)
        every { mockMapVM.models } returns
            MutableStateFlow(MapViewModel.State(MapViewModel.LayerState.Overview, true))
        val flow = MutableStateFlow(null).asStateFlow()
        loadMocks(hideMaps = true)
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalLocationClient provides MockFusedLocationProviderClient(),
            ) {
                MapAndSheetPage(
                    Modifier,
                    NearbyTransit(
                        alertData = AlertsStreamDataResponse(builder.alerts),
                        globalResponse = globalResponse,
                        lastLoadedLocationState = remember { mutableStateOf(Position(0.0, 0.0)) },
                        isTargetingState = remember { mutableStateOf(false) },
                        scaffoldState = rememberBottomSheetScaffoldState(),
                        locationDataManager = MockLocationDataManager(),
                        viewportProvider = viewportProvider,
                    ),
                    flow,
                    {},
                    SheetRoutes.NearbyTransit,
                    false,
                    {},
                    {},
                    bottomBar = {},
                    mockMapVM,
                )
            }
        }

        composeTestRule.waitUntilExactlyOneExistsDefaultTimeout(hasText("Location Services is off"))
    }

    @Test
    fun testResetToFollowingAfter1hour() = runBlocking {
        val lifecycleOwner = TestLifecycleOwner(Lifecycle.State.RESUMED)
        val mockClock =
            object : Clock {
                var time = Clock.System.now()

                fun plus(duration: Duration) {
                    time = time.plus(duration)
                }

                override fun now() = time
            }

        val startLocation = Position(0.0, 0.0)
        val locationDataManager = MockLocationDataManager(startLocation)
        val mockMapVM = mock<IMapViewModel>(MockMode.autofill)
        every { mockMapVM.models } returns
            MutableStateFlow(MapViewModel.State(MapViewModel.LayerState.Overview, true))
        val viewportProvider =
            spy<IViewportProvider>(
                ViewportProvider(
                    RawMapViewportState(
                        CameraState(
                            // Specifically setting zoom so that we don't fall back to using the
                            // default
                            // center location. If default center is used, then since `hasPermission
                            // = true`,
                            // A MapEffect will also call follow and throw off the count of calls to
                            // follow.
                            Point.fromLngLat(sampleStop.longitude, sampleStop.latitude),
                            EdgeInsets(0.0, 0.0, 0.0, 0.0),
                            /* zoom = */ MapDefaults.zoom,
                            /* bearing = */ 0.0,
                            /* pitch = */ 0.0,
                        ),
                    ),
                ),
            )
        // placing in a different state so that the only calls to `follow()` will come from
        // backgrounding.
        // Otherwise, HomeMapView LaunchedEffect will sometimes also call `follow()` within the
        // duration of the test and throw off the count.
        viewportProvider.applyState(
            MapViewportState.StopCenter(sampleStop.position),
            followInstantly = false,
        )
        var followCallCount = 0

        val flow = MutableStateFlow(null).asStateFlow()

        everySuspend { viewportProvider.follow(any()) } calls { followCallCount += 1 }

        loadKoinMocks(builder, clock = mockClock)
        locationDataManager.hasPermission = true
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalLocationClient provides MockFusedLocationProviderClient(),
                LocalLifecycleOwner provides lifecycleOwner,
            ) {
                MapAndSheetPage(
                    Modifier,
                    NearbyTransit(
                        alertData = AlertsStreamDataResponse(builder.alerts),
                        globalResponse = globalResponse,
                        lastLoadedLocationState = remember { mutableStateOf(Position(0.0, 0.0)) },
                        isTargetingState = remember { mutableStateOf(false) },
                        scaffoldState = rememberBottomSheetScaffoldState(),
                        locationDataManager = locationDataManager,
                        viewportProvider = viewportProvider,
                    ),
                    flow,
                    {},
                    SheetRoutes.NearbyTransit,
                    false,
                    {},
                    {},
                    bottomBar = {},
                    mockMapVM,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.waitUntilDefaultTimeout { followCallCount == 0 }

        assertEquals(followCallCount, 0)

        composeTestRule.runOnIdle { lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE) }

        mockClock.plus(30.minutes)

        composeTestRule.runOnIdle { lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }
        composeTestRule.waitForIdle()

        assertEquals(followCallCount, 0)

        composeTestRule.runOnIdle { lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE) }

        mockClock.plus(2.hours)

        composeTestRule.runOnIdle { lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }
        composeTestRule.waitForIdle()
        composeTestRule.waitUntilDefaultTimeout { followCallCount == 1 }
        assertEquals(1, followCallCount)
    }
}
