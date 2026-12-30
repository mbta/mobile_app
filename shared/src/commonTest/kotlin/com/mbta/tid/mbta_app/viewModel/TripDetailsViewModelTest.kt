package com.mbta.tid.mbta_app.viewModel

import app.cash.turbine.test
import com.mbta.tid.mbta_app.dependencyInjection.MockRepositories
import com.mbta.tid.mbta_app.dependencyInjection.repositoriesModule
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.Trip
import com.mbta.tid.mbta_app.model.TripDetailsPageFilter
import com.mbta.tid.mbta_app.model.TripTransfers
import com.mbta.tid.mbta_app.model.Vehicle
import com.mbta.tid.mbta_app.model.response.AlertsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.ApiResult
import com.mbta.tid.mbta_app.model.response.PredictionsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.TripResponse
import com.mbta.tid.mbta_app.model.response.TripSchedulesResponse
import com.mbta.tid.mbta_app.model.response.VehicleStreamDataResponse
import com.mbta.tid.mbta_app.model.tripDetailsPage.TripData
import com.mbta.tid.mbta_app.repositories.ErrorKey
import com.mbta.tid.mbta_app.repositories.ErroringTripRepository
import com.mbta.tid.mbta_app.repositories.ITripPredictionsRepository
import com.mbta.tid.mbta_app.repositories.MockPinnedRoutesRepository
import com.mbta.tid.mbta_app.repositories.MockTripPredictionsRepository
import com.mbta.tid.mbta_app.repositories.MockTripRepository
import com.mbta.tid.mbta_app.repositories.MockVehicleRepository
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.TestData
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.koin.core.component.get
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.test.KoinTest

@OptIn(ExperimentalCoroutinesApi::class)
class TripDetailsViewModelTest : KoinTest {
    private fun setUpKoin(
        objects: ObjectCollectionBuilder,
        coroutineDispatcher: CoroutineDispatcher,
        repositoriesBlock: MockRepositories.() -> Unit = {},
    ) {
        startKoin {
            modules(
                repositoriesModule(
                    MockRepositories().apply {
                        useObjects(objects)
                        pinnedRoutes = MockPinnedRoutesRepository()
                        repositoriesBlock()
                    },
                ),
                viewModelModule(),
                module {
                    single<CoroutineDispatcher>(named("coroutineDispatcherIO")) {
                        coroutineDispatcher
                    }
                    single<Clock> { Clock.System }
                },
            )
        }
    }

    @AfterTest
    fun cleanup() {
        stopKoin()
    }

    @Test
    fun testLoadsStaticData() = runTest {
        val objects = TestData.clone()
        val trip = objects.trip {}

        var tripLoaded = false
        var schedulesLoaded = false

        val tripRepo =
            MockTripRepository(
                tripSchedulesResponse =
                    TripSchedulesResponse.Schedules(listOf(objects.schedule { this.trip = trip })),
                tripResponse = TripResponse(trip),
                onGetTrip = { tripLoaded = true },
                onGetTripSchedules = { schedulesLoaded = true },
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) { this.trip = tripRepo }

        val viewModel: TripDetailsViewModel = get()
        val filters = TripDetailsPageFilter(trip.id, null, Route.Id(""), 0, "", 0)
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying { it.tripData?.tripFilter == filters && it.tripData.trip == trip }
            assertTrue(tripLoaded)
            assertTrue(schedulesLoaded)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun testLoadsVehicle() = runTest {
        val objects = TestData.clone()
        val trip = objects.trip {}
        val vehicle = objects.vehicle {
            this.tripId = trip.id
            currentStatus = Vehicle.CurrentStatus.StoppedAt
        }

        var vehicleLoaded = false

        val tripRepo =
            MockTripRepository(
                tripSchedulesResponse =
                    TripSchedulesResponse.Schedules(listOf(objects.schedule { this.trip = trip })),
                tripResponse = TripResponse(trip),
            )
        val vehicleRepo =
            MockVehicleRepository(
                { vehicleLoaded = true },
                outcome = ApiResult.Ok(VehicleStreamDataResponse(vehicle)),
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            this.trip = tripRepo
            this.vehicle = vehicleRepo
        }

        val viewModel: TripDetailsViewModel = get()
        val filters = TripDetailsPageFilter(trip.id, vehicle.id, Route.Id(""), 0, "", 0)
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying {
                it.tripData?.tripFilter == filters && it.tripData.vehicle == vehicle
            }
            assertTrue(vehicleLoaded)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun testLoadsStaleVehicle() = runTest {
        val now = EasternTimeInstant.now()
        val objects = TestData.clone()
        val trip = objects.trip {}
        val vehicle = objects.vehicle {
            this.tripId = trip.id
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            updatedAt = now.minus(2.hours)
        }

        var vehicleLoaded = false

        val tripRepo =
            MockTripRepository(
                tripSchedulesResponse =
                    TripSchedulesResponse.Schedules(listOf(objects.schedule { this.trip = trip })),
                tripResponse = TripResponse(trip),
            )
        val vehicleRepo =
            MockVehicleRepository(
                { vehicleLoaded = true },
                outcome = ApiResult.Ok(VehicleStreamDataResponse(vehicle)),
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            this.trip = tripRepo
            this.vehicle = vehicleRepo
        }

        val viewModel: TripDetailsViewModel = get()
        val filters = TripDetailsPageFilter(trip.id, vehicle.id, Route.Id(""), 0, "", 0)
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying {
                it.tripData?.tripFilter == filters &&
                    it.tripData.vehicle == null &&
                    it.tripData.trip == trip
            }
            assertTrue(vehicleLoaded)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun testLoadsPredictions() = runTest {
        val objects = TestData.clone()
        val trip = objects.trip {}

        var predictionsLoaded = false

        val tripRepo =
            MockTripRepository(
                tripSchedulesResponse =
                    TripSchedulesResponse.Schedules(listOf(objects.schedule { this.trip = trip })),
                tripResponse = TripResponse(trip),
            )
        val tripPredictionRepo =
            MockTripPredictionsRepository(
                onConnect = { predictionsLoaded = true },
                response = PredictionsStreamDataResponse(objects),
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            this.trip = tripRepo
            tripPredictions = tripPredictionRepo
        }

        val viewModel: TripDetailsViewModel = get()
        val filters = TripDetailsPageFilter(trip.id, null, Route.Id(""), 0, "", 0)
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying {
                it.tripData?.tripFilter == filters && it.tripData.tripPredictions != null
            }
            assertTrue(predictionsLoaded)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun testLoadsTransferPredictions() = runTest {
        val objects = TestData.clone()
        val trip = objects.trip {}
        val transferTrip = objects.trip {}

        var connectCount = 0

        val tripRepo =
            MockTripRepository(
                tripSchedulesResponse =
                    TripSchedulesResponse.Schedules(
                        listOf(objects.schedule { this.trip = trip }),
                        listOf(
                            TripSchedulesResponse.Schedules.SchedulesTransfer(
                                transferTrip,
                                "place-a",
                                listOf(objects.schedule { this.trip = transferTrip }),
                            ),
                        ),
                    ),
                tripResponse = TripResponse(trip),
            )
        val predictionsResponse = PredictionsStreamDataResponse(objects)
        val tripPredictionRepo =
            MockTripPredictionsRepository(
                onConnect = { connectCount += 1 },
                response = predictionsResponse,
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            this.trip = tripRepo
            tripPredictions = tripPredictionRepo
        }

        val viewModel: TripDetailsViewModel = get()
        val filters = TripDetailsPageFilter(trip.id, null, Route.Id(""), 0, "", 0)
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying {
                it.tripData?.tripFilter == filters &&
                    it.tripData.transferPredictions == mapOf(transferTrip.id to predictionsResponse)
            }
            assertEquals(2, connectCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun testUpdatesTransferPredictions() = runTest {
        val objects = TestData.clone()
        val trip = objects.trip {}
        val transferTrip = objects.trip {}

        val callbacks = mutableMapOf<String, (ApiResult<PredictionsStreamDataResponse>) -> Unit>()
        val tripPredictionRepo =
            object : ITripPredictionsRepository {
                override fun connect(
                    tripId: String,
                    errorKey: ErrorKey,
                    onReceive: (ApiResult<PredictionsStreamDataResponse>) -> Unit,
                ) {
                    callbacks[tripId] = onReceive
                    onReceive(
                        ApiResult.Ok(
                            PredictionsStreamDataResponse(emptyMap(), emptyMap(), emptyMap()),
                        ),
                    )
                }

                override var lastUpdated: EasternTimeInstant? = null

                override fun shouldForgetPredictions(predictionCount: Int) = false

                override fun disconnect() {}
            }

        val tripRepo =
            MockTripRepository(
                tripSchedulesResponse =
                    TripSchedulesResponse.Schedules(
                        listOf(objects.schedule { this.trip = trip }),
                        listOf(
                            TripSchedulesResponse.Schedules.SchedulesTransfer(
                                transferTrip,
                                "place-a",
                                listOf(objects.schedule { this.trip = transferTrip }),
                            ),
                        ),
                    ),
                tripResponse = TripResponse(trip),
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            this.trip = tripRepo
            tripPredictions = tripPredictionRepo
        }

        val viewModel: TripDetailsViewModel = get()
        val filters = TripDetailsPageFilter(trip.id, null, Route.Id(""), 0, "", 0)
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))

        val updated = PredictionsStreamDataResponse(objects)
        testViewModelFlow(viewModel).test {
            awaitItemSatisfying {
                it.tripData?.transferPredictions?.containsKey(transferTrip.id) == true
            }
            checkNotNull(callbacks[transferTrip.id])(ApiResult.Ok(updated))
            awaitItemSatisfying {
                it.tripData?.transferPredictions?.get(transferTrip.id) == updated
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun testLeavesStopPredictionsWhenInactive() = runTest {
        val objects = TestData.clone()
        val trip = objects.trip {}

        var predictionLoadCount = 0
        var predictionDisconnectCount = 0

        val tripRepo =
            MockTripRepository(
                tripSchedulesResponse =
                    TripSchedulesResponse.Schedules(listOf(objects.schedule { this.trip = trip })),
                tripResponse = TripResponse(trip),
            )
        val tripPredictionRepo =
            MockTripPredictionsRepository(
                { predictionLoadCount++ },
                { predictionDisconnectCount++ },
                PredictionsStreamDataResponse(objects),
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            this.trip = tripRepo
            tripPredictions = tripPredictionRepo
        }

        val viewModel: TripDetailsViewModel = get()
        val filters = TripDetailsPageFilter(trip.id, null, Route.Id(""), 0, "", 0)
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying { it.tripData?.trip?.id == trip.id }
            assertEquals(1, predictionLoadCount)
            assertEquals(0, predictionDisconnectCount)
            viewModel.setActive(active = false, wasSentToBackground = false)
            advanceTimeBy(100.milliseconds)
            assertEquals(1, predictionLoadCount)
            assertEquals(1, predictionDisconnectCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun testEmitsSelectedVehicleAndTripStops() = runTest {
        val objects = TestData.clone()
        val stopIds = (1..5).map { objects.stop().id }
        val route = objects.route {}
        val trip = objects.trip { routeId = route.id.idText }
        val vehicle = objects.vehicle {
            this.tripId = trip.id
            currentStatus = Vehicle.CurrentStatus.StoppedAt
        }

        val tripRepo =
            MockTripRepository(
                tripSchedulesResponse =
                    TripSchedulesResponse.Schedules(
                        stopIds.mapIndexed { index, stopId ->
                            objects.schedule {
                                this.trip = trip
                                this.stopId = stopId
                                this.stopSequence = index
                                this.routeId = route.id.idText
                            }
                        },
                    ),
                tripResponse = TripResponse(trip),
            )
        val vehicleRepo =
            MockVehicleRepository(outcome = ApiResult.Ok(VehicleStreamDataResponse(vehicle)))

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            this.trip = tripRepo
            this.vehicle = vehicleRepo
        }

        val viewModel: TripDetailsViewModel = get()
        val filters = TripDetailsPageFilter(trip.id, vehicle.id, Route.Id(""), 0, "", 0)
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setActive(active = true, wasSentToBackground = false)

        launch {
            testViewModelFlow(viewModel).test {
                awaitItemSatisfying {
                    it.tripData?.tripFilter == filters &&
                        it.tripData.vehicle == vehicle &&
                        it.stopList != null
                }
            }
        }

        launch {
            viewModel.mapUpdates
                .filterIsInstance<TripDetailsViewModel.MapUpdate.SelectedVehicle>()
                .test { awaitItemSatisfying { it.vehicle == vehicle } }
        }

        launch {
            viewModel.mapUpdates.filterIsInstance<TripDetailsViewModel.MapUpdate.TripStops>().test {
                awaitItemSatisfying { it.tripStops == stopIds }
            }
        }

        testScheduler.advanceUntilIdle()
    }

    @Test
    fun testEmitsTransfers() = runTest {
        val objects = TestData.clone()
        val stopIds = (1..5).map { objects.stop().id }
        val route = objects.route {}
        val trip = objects.trip { routeId = route.id.idText }
        val transferTrip = objects.trip { routeId = route.id.idText }

        fun schedules(trip: Trip, stopIds: List<String>) = stopIds.mapIndexed { index, stopId ->
            objects.schedule {
                this.trip = trip
                this.stopId = stopId
                this.stopSequence = index
                this.routeId = route.id.idText
            }
        }

        val tripRepo =
            MockTripRepository(
                tripSchedulesResponse =
                    TripSchedulesResponse.Schedules(
                        schedules(trip, stopIds.take(3)),
                        listOf(
                            TripSchedulesResponse.Schedules.SchedulesTransfer(
                                transferTrip,
                                stopIds[2],
                                schedules(transferTrip, stopIds.drop(2)),
                            ),
                        ),
                    ),
                tripResponse = TripResponse(trip),
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) { this.trip = tripRepo }

        val viewModel: TripDetailsViewModel = get()
        val filters = TripDetailsPageFilter(trip.id, null, Route.Id(""), 0, "", 0)
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setActive(active = true, wasSentToBackground = false)

        launch {
            testViewModelFlow(viewModel).test {
                awaitItemSatisfying { it.tripData?.tripFilter == filters && it.stopList != null }
            }
        }

        launch {
            viewModel.mapUpdates.filterIsInstance<TripDetailsViewModel.MapUpdate.TripStops>().test {
                awaitItemSatisfying {
                    it.tripStops == stopIds.take(3) &&
                        it.transfers ==
                            TripTransfers(trip.id, listOf(transferTrip.id), stopIds.drop(3))
                }
            }
        }

        testScheduler.advanceUntilIdle()
    }

    @Test
    fun testTripDataIsNullWithUnloadedVehicle() = runTest {
        val objects = TestData.clone()
        val trip = objects.trip {}

        val tripRepo =
            MockTripRepository(
                tripSchedulesResponse =
                    TripSchedulesResponse.Schedules(listOf(objects.schedule { this.trip = trip })),
                tripResponse = TripResponse(trip),
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) { this.trip = tripRepo }

        val viewModel: TripDetailsViewModel = get()
        val filters = TripDetailsPageFilter(trip.id, "vehicle id", Route.Id(""), 0, "", 0)
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setActive(active = true, wasSentToBackground = false)

        testViewModelFlow(viewModel).test { assertNull(awaitItem().tripData) }
    }

    @Test
    fun testTripDataIsLoadedWithVehicleWithNoTrip() = runTest {
        val objects = TestData.clone()
        val vehicle = objects.vehicle { currentStatus = Vehicle.CurrentStatus.IncomingAt }

        val vehicleRepo =
            MockVehicleRepository(outcome = ApiResult.Ok(VehicleStreamDataResponse(vehicle)))
        val tripRepo = ErroringTripRepository()

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            this.trip = tripRepo
            this.vehicle = vehicleRepo
        }

        val viewModel: TripDetailsViewModel = get()
        val filters =
            TripDetailsPageFilter(vehicle.tripId ?: "", vehicle.id, Route.Id(""), 0, "", 0)
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setActive(active = true, wasSentToBackground = false)

        testViewModelFlow(viewModel).test {
            assertEquals(
                TripData(filters, null, null, null, vehicle),
                awaitItemSatisfying { it.tripData != null }.tripData,
            )
        }
    }
}
