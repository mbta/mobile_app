package com.mbta.tid.mbta_app.viewModel

import app.cash.turbine.test
import com.mbta.tid.mbta_app.dependencyInjection.MockRepositories
import com.mbta.tid.mbta_app.dependencyInjection.repositoriesModule
import com.mbta.tid.mbta_app.map.MapViewportState
import com.mbta.tid.mbta_app.map.StopLayerGenerator
import com.mbta.tid.mbta_app.mocks.MockClock
import com.mbta.tid.mbta_app.model.Alert
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.SegmentAlertState
import com.mbta.tid.mbta_app.model.TripDetailsFilter
import com.mbta.tid.mbta_app.model.TripDetailsPageFilter
import com.mbta.tid.mbta_app.model.TripTransfers
import com.mbta.tid.mbta_app.model.Vehicle
import com.mbta.tid.mbta_app.model.response.AlertsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.ApiResult
import com.mbta.tid.mbta_app.model.response.MapFriendlyRouteResponse
import com.mbta.tid.mbta_app.model.response.StopMapResponse
import com.mbta.tid.mbta_app.model.routeDetailsPage.RouteDetailsContext
import com.mbta.tid.mbta_app.repositories.IStopRepository
import com.mbta.tid.mbta_app.repositories.MockSettingsRepository
import com.mbta.tid.mbta_app.repositories.MockTripRepository
import com.mbta.tid.mbta_app.repositories.Settings
import com.mbta.tid.mbta_app.routes.SheetRoutes
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.IMapLayerManager
import com.mbta.tid.mbta_app.utils.TestData
import com.mbta.tid.mbta_app.utils.ViewportManager
import dev.mokkery.MockMode
import dev.mokkery.answering.calls
import dev.mokkery.everySuspend
import dev.mokkery.matcher.any
import dev.mokkery.matcher.matches
import dev.mokkery.mock
import dev.mokkery.resetCalls
import dev.mokkery.verify.VerifyMode
import dev.mokkery.verifySuspend
import kotlin.test.AfterTest
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.fail
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.core.component.get
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.test.KoinTest

@OptIn(ExperimentalCoroutinesApi::class)
internal class MapViewModelTests : KoinTest {

    class MockViewportManager(
        private val saveNearbyTransitViewportCalled: () -> Unit = {},
        private val restoreNearbyTransitViewportCalled: () -> Unit = {},
        private val applyStateCalled: (MapViewportState, Boolean) -> Unit = { _, _ -> },
        private val isDefaultCalled: () -> Boolean = { true },
    ) : ViewportManager {
        override suspend fun saveNearbyTransitViewport() = saveNearbyTransitViewportCalled()

        override suspend fun restoreNearbyTransitViewport() = restoreNearbyTransitViewportCalled()

        override suspend fun applyState(state: MapViewportState, instantly: Boolean) =
            applyStateCalled(state, instantly)

        override fun isDefault(): Boolean = isDefaultCalled()
    }

    fun setUpKoin(
        coroutineDispatcher: CoroutineDispatcher,
        clock: Clock = Clock.System,
        configureRepositories: MockRepositories.() -> Unit = {},
    ) {
        startKoin {
            modules(
                repositoriesModule(
                    MockRepositories().apply {
                        useObjects(TestData.clone())
                        configureRepositories()
                    },
                ),
                viewModelModule(),
                module {
                    single<CoroutineDispatcher>(named("coroutineDispatcherDefault")) {
                        coroutineDispatcher
                    }
                    single<CoroutineDispatcher>(named("coroutineDispatcherIO")) {
                        coroutineDispatcher
                    }
                    single<Clock> { clock }
                    single { MockRouteCardDataViewModel() }.bind(IRouteCardDataViewModel::class)
                },
            )
        }
    }

    @AfterTest
    fun teardownKoin() {
        stopKoin()
    }

    @Test
    fun handleNavChange() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(dispatcher)
        var timesSaveViewportCalled = 0
        var timesRestoreViewportCalled = 0
        val viewportProvider =
            MockViewportManager(
                saveNearbyTransitViewportCalled = { timesSaveViewportCalled += 1 },
                restoreNearbyTransitViewportCalled = { timesRestoreViewportCalled += 1 },
            )
        val viewModel: MapViewModel = get()
        testViewModelFlow(viewModel).test {
            viewModel.setViewportManager(viewportProvider)
            viewModel.navChanged(SheetRoutes.NearbyTransit)
            assertEquals(MapViewModel.State(MapViewModel.LayerState.Overview, false), awaitItem())
            val stop = TestData.stops["70113"]!!
            val stopOverview = SheetRoutes.StopOverview(stop.id)
            viewModel.navChanged(stopOverview)
            assertEquals(
                MapViewModel.State(MapViewModel.LayerState.StopSelected(stop, null), false),
                awaitItem(),
            )
            viewModel.navChanged(SheetRoutes.NearbyTransit)
            assertEquals(MapViewModel.State(MapViewModel.LayerState.Overview, false), awaitItem())
            delay(10)
            assertEquals(1, timesRestoreViewportCalled)
            assertEquals(1, timesSaveViewportCalled)
            val routeStopFilter = RouteStopFilter(Route.Id(""), 0)
            val tripFilter = TripDetailsFilter("", "", 0)
            viewModel.navChanged(
                SheetRoutes.TripDetails(TripDetailsPageFilter("", routeStopFilter, tripFilter)),
            )
            assertEquals(
                MapViewModel.State(
                    MapViewModel.LayerState.TripSelected(
                        null,
                        routeStopFilter,
                        tripFilter,
                        null,
                        null,
                        true,
                    ),
                    false,
                ),
                awaitItem(),
            )
        }
    }

    @Test
    fun recenter() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(dispatcher)
        val statesApplied = mutableListOf<MapViewportState>()
        val viewportProvider =
            MockViewportManager(
                applyStateCalled = { state, _ -> statesApplied.add(state) },
            )
        val viewModel: MapViewModel = get()

        val vehicle = TestData.vehicle { currentStatus = Vehicle.CurrentStatus.StoppedAt }
        val tripDetailsFilter = TripDetailsFilter("trip", vehicle.id, null, false)
        testViewModelFlow(viewModel).test {
            viewModel.setViewportManager(viewportProvider)
            viewModel.densityChanged(1f)
            assertEquals(MapViewModel.State(MapViewModel.LayerState.Overview, false), awaitItem())
            viewModel.recenter()
            // This delay approach seems potentially flakey
            delay(10)
            assertEquals(listOf<MapViewportState>(MapViewportState.FollowingPuck), statesApplied)
            val stop = TestData.stops["70113"]!!
            viewModel.selectedStop(stop, null)
            assertEquals(
                MapViewModel.State(MapViewModel.LayerState.StopSelected(stop, null), false),
                awaitItem(),
            )
            viewModel.recenter()
            delay(10)
            assertEquals(
                listOf(
                    MapViewportState.FollowingPuck,
                    MapViewportState.StopCenter(stop.position),
                    MapViewportState.FollowingPuck,
                ),
                statesApplied,
            )
            viewModel.selectedTrip(null, null, tripDetailsFilter, vehicle, false)
            assertEquals(
                MapViewModel.State(
                    MapViewModel.LayerState.TripSelected(
                        null,
                        null,
                        tripDetailsFilter,
                        vehicle,
                        null,
                        false,
                    ),
                    false,
                ),
                awaitItem(),
            )
            delay(10)
            assertEquals(
                listOf(
                    MapViewportState.FollowingPuck,
                    MapViewportState.StopCenter(stop.position),
                    MapViewportState.FollowingPuck,
                    MapViewportState.VehicleOverview(vehicle.position, null, 1f),
                ),
                statesApplied,
            )
            viewModel.recenter(MapViewModel.Event.RecenterType.Trip)
            delay(10)
            assertEquals(
                listOf(
                    MapViewportState.FollowingPuck,
                    MapViewportState.StopCenter(stop.position),
                    MapViewportState.FollowingPuck,
                    MapViewportState.VehicleOverview(vehicle.position, null, 1f),
                    MapViewportState.VehicleOverview(vehicle.position, null, 1f),
                ),
                statesApplied,
            )
            viewModel.recenter(MapViewModel.Event.RecenterType.CurrentLocation)
            delay(10)
            assertEquals(
                listOf(
                    MapViewportState.FollowingPuck,
                    MapViewportState.StopCenter(stop.position),
                    MapViewportState.FollowingPuck,
                    MapViewportState.VehicleOverview(vehicle.position, null, 1f),
                    MapViewportState.VehicleOverview(vehicle.position, null, 1f),
                    MapViewportState.FollowingPuck,
                ),
                statesApplied,
            )
        }
    }

    @Test
    fun clearsSelectedVehicle() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(dispatcher)
        val viewportProvider = MockViewportManager()
        val viewModel: MapViewModel = get()
        val vehicle = TestData.vehicle { currentStatus = Vehicle.CurrentStatus.StoppedAt }
        val tripDetailsFilter = TripDetailsFilter("trip", vehicle.id, null, false)
        testViewModelFlow(viewModel).test {
            viewModel.setViewportManager(viewportProvider)
            viewModel.densityChanged(1f)
            assertEquals(MapViewModel.State(MapViewModel.LayerState.Overview, false), awaitItem())
            val stop = TestData.stops["70113"]!!
            viewModel.selectedTrip(null, stop, tripDetailsFilter, vehicle, false)
            assertEquals(
                MapViewModel.State(
                    MapViewModel.LayerState.TripSelected(
                        stop,
                        null,
                        tripDetailsFilter,
                        vehicle,
                        null,
                        false,
                    ),
                    false,
                ),
                awaitItem(),
            )
            viewModel.navChanged(
                SheetRoutes.RouteDetails(Route.Id(""), RouteDetailsContext.Details),
            )
            assertEquals(
                MapViewModel.State(MapViewModel.LayerState.StopSelected(stop, null), false),
                awaitItem(),
            )
        }
    }

    @Test
    fun selectedVehicleUpdates() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(dispatcher)
        val viewportProvider = MockViewportManager()
        val viewModel: MapViewModel = get()
        val vehicle = TestData.vehicle { currentStatus = Vehicle.CurrentStatus.StoppedAt }
        val tripDetailsFilter = TripDetailsFilter("trip", vehicle.id, null, false)
        testViewModelFlow(viewModel).test {
            viewModel.setViewportManager(viewportProvider)
            viewModel.densityChanged(1f)
            assertEquals(MapViewModel.State(MapViewModel.LayerState.Overview, false), awaitItem())
            val stop = TestData.stops["70113"]!!
            viewModel.selectedTrip(null, stop, tripDetailsFilter, vehicle, false)
            assertEquals(
                MapViewModel.State(
                    MapViewModel.LayerState.TripSelected(
                        stop,
                        null,
                        tripDetailsFilter,
                        vehicle,
                        null,
                        false,
                    ),
                    false,
                ),
                awaitItem(),
            )
            val updatedVehicle = vehicle.copy(latitude = 0.1, longitude = 0.2)
            viewModel.selectedVehicleUpdated(updatedVehicle, false)
            assertEquals(
                MapViewModel.State(
                    MapViewModel.LayerState.TripSelected(
                        stop,
                        null,
                        tripDetailsFilter,
                        updatedVehicle,
                        null,
                        false,
                    ),
                    false,
                ),
                awaitItem(),
            )
        }
    }

    @Test
    fun followingVehicleLoadsShape() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var loadedTripShapeIds: List<String>? = null
        val tripRepository = MockTripRepository(onGetTripShape = { loadedTripShapeIds = it })
        setUpKoin(dispatcher) { trip = tripRepository }
        val viewportProvider = MockViewportManager()
        val viewModel: MapViewModel = get()
        val vehicle = TestData.vehicle { currentStatus = Vehicle.CurrentStatus.StoppedAt }
        val tripDetailsFilter = TripDetailsFilter("trip", vehicle.id, null, false)
        testViewModelFlow(viewModel).test {
            assertNull(loadedTripShapeIds)
            viewModel.setViewportManager(viewportProvider)
            viewModel.densityChanged(1f)
            assertEquals(MapViewModel.State(MapViewModel.LayerState.Overview, false), awaitItem())
            val stop = TestData.stops["70113"]!!
            viewModel.selectedTrip(null, stop, tripDetailsFilter, vehicle, true)
            assertEquals(
                MapViewModel.State(
                    MapViewModel.LayerState.TripSelected(
                        stop,
                        null,
                        tripDetailsFilter,
                        vehicle,
                        null,
                        true,
                    ),
                    false,
                ),
                awaitItem(),
            )
            advanceTimeBy(100.milliseconds)
            assertEquals(listOf(tripDetailsFilter.tripId), loadedTripShapeIds)
        }
    }

    @Test
    fun `waits for transfers before loading shapes when in-seat transfers enabled`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val loadedTripShapeIds = mutableListOf<List<String>>()
        val tripRepository = MockTripRepository(onGetTripShape = { loadedTripShapeIds.add(it) })
        setUpKoin(dispatcher) {
            trip = tripRepository
            settings = MockSettingsRepository(mapOf(Settings.InSeatTransfers to true))
        }
        val viewModel: MapViewModel = get()
        viewModel.setViewportManager(MockViewportManager())
        viewModel.densityChanged(1f)
        val tripDetailsFilter = TripDetailsFilter("trip", null, null, false)
        testViewModelFlow(viewModel).test {
            viewModel.selectedTrip(null, null, tripDetailsFilter, null, false)
            advanceTimeBy(100.milliseconds)
            assertEquals(emptyList(), loadedTripShapeIds)

            viewModel.tripStopsUpdated(
                listOf("a"),
                TripTransfers("other-trip", listOf("other-transfer"), listOf("b")),
            )
            advanceTimeBy(100.milliseconds)
            assertEquals(emptyList(), loadedTripShapeIds)

            viewModel.tripStopsUpdated(
                listOf("a"),
                TripTransfers("trip", listOf("transfer"), listOf("b")),
            )
            advanceTimeBy(100.milliseconds)
            assertEquals(listOf(listOf("trip", "transfer")), loadedTripShapeIds)

            viewModel.tripStopsUpdated(
                listOf("a", "c"),
                TripTransfers("trip", listOf("transfer"), listOf("b", "d")),
            )
            advanceTimeBy(100.milliseconds)
            assertEquals(listOf(listOf("trip", "transfer")), loadedTripShapeIds)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `ignores transfers when in-seat transfers disabled`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val loadedTripShapeIds = mutableListOf<List<String>>()
        val tripRepository = MockTripRepository(onGetTripShape = { loadedTripShapeIds.add(it) })
        setUpKoin(dispatcher) {
            trip = tripRepository
            settings = MockSettingsRepository(mapOf(Settings.InSeatTransfers to false))
        }
        val viewModel: MapViewModel = get()
        viewModel.setViewportManager(MockViewportManager())
        viewModel.densityChanged(1f)
        val tripDetailsFilter = TripDetailsFilter("trip", null, null, false)
        testViewModelFlow(viewModel).test {
            viewModel.selectedTrip(null, null, tripDetailsFilter, null, false)
            advanceTimeBy(100.milliseconds)
            assertEquals(listOf(listOf("trip")), loadedTripShapeIds)

            viewModel.tripStopsUpdated(
                listOf("a"),
                TripTransfers("trip", listOf("transfer"), listOf("b")),
            )
            advanceTimeBy(100.milliseconds)
            assertEquals(listOf(listOf("trip")), loadedTripShapeIds)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun tripDetailsKeepsTargetPinAndFramesStopUntilPassed() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(dispatcher) { trip = MockTripRepository() }
        val stop = TestData.getStop("70113")
        val expectedTarget = stop
        val vehicle = TestData.vehicle {
            tripId = "trip"
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            currentStopSequence = 4
        }
        val tripFilter = TripDetailsFilter("trip", vehicle.id, 5)
        val stopFilter = RouteStopFilter(Route.Id("Green-B"), 0)
        val statesApplied = mutableListOf<MapViewportState>()
        val viewportProvider =
            MockViewportManager(
                applyStateCalled = { state, _ -> statesApplied.add(state) },
            )
        val layerManager = mock<IMapLayerManager>(MockMode.autofill)
        val tripLayersAdded = CompletableDeferred<Unit>()
        everySuspend {
            layerManager.addLayers(
                any<List<MapFriendlyRouteResponse.RouteWithSegmentedShapes>>(),
                matches {
                    it is StopLayerGenerator.State.TripDetails &&
                        it.selectedStopId == expectedTarget.id
                },
                any(),
                any(),
            )
        } calls { tripLayersAdded.complete(Unit) }
        val viewModel: MapViewModel = get()
        viewModel.setViewportManager(viewportProvider)
        viewModel.layerManagerInitialized(layerManager)
        viewModel.densityChanged(1f)

        testViewModelFlow(viewModel).test {
            awaitItem()
            advanceTimeBy(100.milliseconds)
            viewModel.navChanged(
                SheetRoutes.TripDetails(TripDetailsPageFilter(stop.id, stopFilter, tripFilter)),
            )
            advanceTimeBy(100.milliseconds)
            assertEquals(
                expectedTarget,
                (expectMostRecentItem().layerState as MapViewModel.LayerState.TripSelected).stop,
            )
            assertEquals(emptyList(), statesApplied)
            tripLayersAdded.await()

            val updates =
                listOf(
                    vehicle to expectedTarget,
                    vehicle.copy(
                        currentStopSequence = 5,
                        currentStatus = Vehicle.CurrentStatus.IncomingAt,
                    ) to expectedTarget,
                    vehicle.copy(
                        currentStopSequence = 5,
                        currentStatus = Vehicle.CurrentStatus.StoppedAt,
                    ) to expectedTarget,
                    vehicle.copy(currentStopSequence = 6) to null,
                    vehicle.copy(currentStopSequence = null) to expectedTarget,
                    vehicle.copy(tripId = "other-trip", currentStopSequence = 6) to expectedTarget,
                )
            for ((updatedVehicle, expectedStop) in updates) {
                viewModel.selectedVehicleUpdated(updatedVehicle, true)
                advanceTimeBy(100.milliseconds)
                assertEquals(
                    MapViewportState.VehicleOverview(
                        updatedVehicle.position,
                        expectedStop?.position,
                        1f,
                    ),
                    statesApplied.last(),
                )
                assertEquals(
                    expectedTarget,
                    (expectMostRecentItem().layerState as MapViewModel.LayerState.TripSelected)
                        .stop,
                )
            }

            // Panning pauses automatic updates; recentering still uses trip-details framing.
            val passedVehicle = vehicle.copy(currentStopSequence = 6)
            val statesAppliedCount = statesApplied.size
            viewModel.selectedVehicleUpdated(passedVehicle, false)
            advanceTimeBy(100.milliseconds)
            expectMostRecentItem()
            assertEquals(statesAppliedCount, statesApplied.size)
            viewModel.recenter(MapViewModel.Event.RecenterType.Trip)
            advanceTimeBy(100.milliseconds)
            assertEquals(
                MapViewportState.VehicleOverview(passedVehicle.position, null, 1f),
                statesApplied.last(),
            )
            assertEquals(statesAppliedCount + 1, statesApplied.size)

            // Route stop continues to frame the target even after the vehicle passes it.
            viewModel.vehiclesChanged(listOf(passedVehicle))
            viewModel.navChanged(SheetRoutes.RouteStop(stop.id, stopFilter, tripFilter))
            advanceTimeBy(100.milliseconds)
            assertEquals(
                MapViewportState.VehicleOverview(passedVehicle.position, stop.position, 1f),
                statesApplied.last(),
            )

            viewModel.navChanged(
                SheetRoutes.TripDetails(
                    TripDetailsPageFilter(
                        stop.id,
                        stopFilter,
                        tripFilter.copy(stopSequence = null),
                    ),
                ),
            )
            advanceTimeBy(100.milliseconds)
            assertEquals(
                MapViewportState.VehicleOverview(
                    passedVehicle.position,
                    expectedTarget.position,
                    1f,
                ),
                statesApplied.last(),
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun tripDetailsWithoutVehicleCentersTargetStop() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(dispatcher)
        val statesApplied = mutableListOf<MapViewportState>()
        val viewportProvider =
            MockViewportManager(applyStateCalled = { state, _ -> statesApplied.add(state) })
        val viewModel: MapViewModel = get()
        viewModel.setViewportManager(viewportProvider)
        val stop = TestData.getStop("70113")

        testViewModelFlow(viewModel).test {
            awaitItem()
            advanceTimeBy(100.milliseconds)
            viewModel.navChanged(
                SheetRoutes.TripDetails(
                    TripDetailsPageFilter(
                        stop.id,
                        RouteStopFilter(Route.Id("Green-B"), 0),
                        TripDetailsFilter("trip", null, 5),
                    ),
                ),
            )
            advanceTimeBy(100.milliseconds)
            expectMostRecentItem()
            assertEquals(
                listOf<MapViewportState>(MapViewportState.StopCenter(stop.position)),
                statesApplied,
            )
        }
    }

    @Test
    @Ignore // TODO: Address flakiness
    fun whenInStopOverviewNotResetToAllRailOnAlertChange() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(dispatcher)

        val viewportProvider = MockViewportManager()
        val viewModel: MapViewModel = get()
        val layerManger = mock<IMapLayerManager>(MockMode.autofill)

        val objects = TestData.clone()
        val chestnutHill = objects.getStop("place-chill")
        val southStreet = objects.getStop("place-sougr")
        val informedEntities =
            listOf(chestnutHill, southStreet).flatMap {
                listOf(
                    Alert.InformedEntity(
                        listOf(
                            Alert.InformedEntity.Activity.Board,
                            Alert.InformedEntity.Activity.Ride,
                        ),
                        stop = it.id,
                        route = Route.Id("Green-B"),
                    ),
                )
            }
        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity = informedEntities.toMutableList()
        }

        viewModel.setViewportManager(viewportProvider)
        viewModel.layerManagerInitialized(layerManger)
        viewModel.densityChanged(1f)
        viewModel.navChanged(SheetRoutes.StopOverview(chestnutHill.id))
        advanceUntilIdle()

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying { it == MapViewModel.LayerState.StopSelected(chestnutHill, null) }
            advanceUntilIdle()
            verifySuspend { layerManger.updateRouteSourceData(matches { it.size == 1 }) }
            resetCalls(layerManger)
            viewModel.alertsChanged(AlertsStreamDataResponse(objects))
        }
        advanceUntilIdle()

        verifySuspend(VerifyMode.exactly(0)) {
            layerManger.updateRouteSourceData(matches { it.size == 6 })
        }
    }

    @Test
    @Ignore // TODO: Address flakiness
    fun allRailResetOnAlertChangeWhenInOverview() = runTest {
        val dispatcher = StandardTestDispatcher(this.testScheduler)
        setUpKoin(dispatcher)

        val viewportProvider = MockViewportManager()
        val viewModel: MapViewModel = get()
        val layerManger = mock<IMapLayerManager>(MockMode.autofill)

        val objects = TestData.clone()
        val chestnutHill = objects.getStop("place-chill")
        val southStreet = objects.getStop("place-sougr")
        val informedEntities =
            listOf(chestnutHill, southStreet).flatMap {
                listOf(
                    Alert.InformedEntity(
                        listOf(
                            Alert.InformedEntity.Activity.Board,
                            Alert.InformedEntity.Activity.Ride,
                        ),
                        stop = it.id,
                        route = Route.Id("Green-B"),
                    ),
                )
            }
        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity = informedEntities.toMutableList()
        }

        viewModel.layerManagerInitialized(layerManger)
        viewModel.setViewportManager(viewportProvider)
        viewModel.densityChanged(1f)
        advanceUntilIdle()
        testViewModelFlow(viewModel).test {
            awaitItemSatisfying { it == MapViewModel.LayerState.Overview }
            advanceUntilIdle()
            verifySuspend() { layerManger.updateRouteSourceData(matches { it.size == 6 }) }
            resetCalls(layerManger)
            viewModel.alertsChanged(AlertsStreamDataResponse(objects))
        }

        advanceUntilIdle()
        verifySuspend() { layerManger.updateRouteSourceData(matches { it.size == 6 }) }
    }

    @Test
    @Ignore // TODO: Address flakiness
    fun allRailLayersResetWhenNavigatingToNearby() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(dispatcher)

        val viewportProvider = MockViewportManager()
        val viewModel: MapViewModel = get()
        val layerManger = mock<IMapLayerManager>(MockMode.autofill)

        val objects = TestData.clone()
        val chestnutHill = objects.getStop("place-chill")

        viewModel.setViewportManager(viewportProvider)
        viewModel.layerManagerInitialized(layerManger)
        viewModel.densityChanged(1f)
        viewModel.navChanged(SheetRoutes.StopOverview(chestnutHill.id))
        advanceUntilIdle()

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying { it == MapViewModel.LayerState.StopSelected(chestnutHill, null) }
            advanceUntilIdle()
            verifySuspend { layerManger.updateRouteSourceData(matches { it.size == 1 }) }
            resetCalls(layerManger)
            viewModel.navChanged(SheetRoutes.NearbyTransit)
            assertEquals(MapViewModel.State(MapViewModel.LayerState.Overview, false), awaitItem())
        }
        advanceUntilIdle()

        verifySuspend() { layerManger.updateRouteSourceData(matches { it.size == 6 }) }
    }

    @Test
    fun `layer manager can change`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(dispatcher)

        val layerManager1 = mock<IMapLayerManager>(MockMode.autofill)
        val layerManager2 = mock<IMapLayerManager>(MockMode.autofill)

        val viewModel: MapViewModel = get()

        testViewModelFlow(viewModel).test {
            viewModel.layerManagerInitialized(layerManager1)
            awaitItem()
            advanceTimeBy(100.milliseconds)
            verifySuspend {
                layerManager1.addLayers(
                    any<List<MapFriendlyRouteResponse.RouteWithSegmentedShapes>>(),
                    any(),
                    any(),
                    any(),
                )
            }
            viewModel.layerManagerInitialized(layerManager2)
            advanceTimeBy(100.milliseconds)
            verifySuspend {
                layerManager2.addLayers(
                    any<List<MapFriendlyRouteResponse.RouteWithSegmentedShapes>>(),
                    any(),
                    any(),
                    any(),
                )
            }
        }
    }

    @Test
    fun `uses current time when alerts change`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)

        val clock = MockClock()

        setUpKoin(dispatcher, clock)

        val viewportProvider = MockViewportManager()
        val viewModel: MapViewModel = get()
        val layerManger = mock<IMapLayerManager>(MockMode.autofill)

        val objects = TestData.clone()
        val chestnutHill = objects.getStop("place-chill")
        val southStreet = objects.getStop("place-sougr")
        val informedEntities =
            listOf(chestnutHill, southStreet).flatMap {
                listOf(
                    Alert.InformedEntity(
                        listOf(
                            Alert.InformedEntity.Activity.Board,
                            Alert.InformedEntity.Activity.Ride,
                        ),
                        stop = it.id,
                        route = Route.Id("Green-B"),
                    ),
                )
            }
        val alertCreationTime = clock.startTime + 1.seconds
        objects.alert {
            effect = Alert.Effect.Suspension
            activePeriod(alertCreationTime, null)
            informedEntity = informedEntities.toMutableList()
        }

        viewModel.layerManagerInitialized(layerManger)
        viewModel.setViewportManager(viewportProvider)
        viewModel.densityChanged(1f)
        advanceUntilIdle()
        testViewModelFlow(viewModel).test {
            awaitItemSatisfying {
                it == MapViewModel.State(MapViewModel.LayerState.Overview, false)
            }
            advanceTimeBy(100.milliseconds)
            verifySuspend {
                layerManger.updateRouteSourceData(
                    matches(
                        toString = { "all segments normal" },
                        predicate = {
                            it.all { it.lines.all { it.alertState == SegmentAlertState.Normal } }
                        },
                    ),
                )
            }
            resetCalls(layerManger)
            advanceTimeBy(2.seconds)
            viewModel.alertsChanged(AlertsStreamDataResponse(objects))
            advanceTimeBy(100.milliseconds)
            verifySuspend {
                layerManger.updateRouteSourceData(
                    matches(
                        toString = { "some segment suspended" },
                        predicate = {
                            it.any {
                                it.lines.any { it.alertState == SegmentAlertState.Suspension }
                            }
                        },
                    ),
                )
            }
        }
    }

    @Test
    fun `does not fetch stop data again when route card data changes`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(dispatcher)
        val routeCardDataVM = MockRouteCardDataViewModel(RouteCardDataViewModel.State(emptyList()))
        val stopRepo =
            object : IStopRepository {
                var callCount = 0

                override suspend fun getStopMapData(stopId: String): ApiResult<StopMapResponse> {
                    callCount++
                    if (callCount > 1) {
                        fail("Fetched stop map data more than once")
                    }
                    return ApiResult.Ok(StopMapResponse(emptyList(), emptyMap()))
                }
            }
        val viewModel =
            MapViewModel(
                routeCardDataVM,
                errorBannerRepository = get(),
                globalRepository = get(),
                railRouteShapeRepository = get(),
                sentryRepository = get(),
                stopRepository = stopRepo,
                tripRepository = get(),
                settingsRepository = get(),
                clock = get(),
                defaultCoroutineDispatcher = dispatcher,
                iOCoroutineDispatcher = dispatcher,
            )

        viewModel.setViewportManager(MockViewportManager())

        testViewModelFlow(viewModel).test {
            awaitItem()
            viewModel.selectedStop(TestData.getStop("place-sstat"), null)
            awaitItem()
            routeCardDataVM.models.value =
                RouteCardDataViewModel.State(
                    listOf(
                        RouteCardData(
                            LineOrRoute.Route(TestData.getRoute("Red")),
                            stopData = emptyList(),
                            at = EasternTimeInstant.now(),
                        ),
                    ),
                )
            // there won’t be a new model, but we do want to give the LaunchedEffect time to run
            delay(100.milliseconds)
        }

        assertEquals(1, stopRepo.callCount)
    }
}
