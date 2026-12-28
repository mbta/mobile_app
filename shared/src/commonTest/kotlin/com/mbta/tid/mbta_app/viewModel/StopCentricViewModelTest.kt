package com.mbta.tid.mbta_app.viewModel

import app.cash.turbine.Event
import app.cash.turbine.test
import app.cash.turbine.turbineScope
import com.mbta.tid.mbta_app.analytics.Analytics
import com.mbta.tid.mbta_app.analytics.MockAnalytics
import com.mbta.tid.mbta_app.dependencyInjection.MockRepositories
import com.mbta.tid.mbta_app.dependencyInjection.repositoriesModule
import com.mbta.tid.mbta_app.model.DepartureGroupingMode
import com.mbta.tid.mbta_app.model.FavoriteSettings
import com.mbta.tid.mbta_app.model.Favorites
import com.mbta.tid.mbta_app.model.Line
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.RouteStopDirection
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.RouteStopPageFilters
import com.mbta.tid.mbta_app.model.StopOverviewPageFilters
import com.mbta.tid.mbta_app.model.TileFilter
import com.mbta.tid.mbta_app.model.TripDetailsFilter
import com.mbta.tid.mbta_app.model.response.AlertsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.PredictionsByStopJoinResponse
import com.mbta.tid.mbta_app.model.response.PredictionsByStopMessageResponse
import com.mbta.tid.mbta_app.model.response.ScheduleResponse
import com.mbta.tid.mbta_app.repositories.IdleScheduleRepository
import com.mbta.tid.mbta_app.repositories.MockDepartureGroupingPreferencesRepository
import com.mbta.tid.mbta_app.repositories.MockErrorBannerStateRepository
import com.mbta.tid.mbta_app.repositories.MockFavoritesRepository
import com.mbta.tid.mbta_app.repositories.MockPinnedRoutesRepository
import com.mbta.tid.mbta_app.repositories.MockPredictionsRepository
import com.mbta.tid.mbta_app.repositories.MockScheduleRepository
import com.mbta.tid.mbta_app.usecases.FavoritesUsecases
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.TestData
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.koin.core.component.get
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.test.KoinTest

@OptIn(ExperimentalCoroutinesApi::class)
class StopCentricViewModelTest : KoinTest {
    val objects = TestData.clone()

    private fun setUpKoin(
        objects: ObjectCollectionBuilder = this.objects,
        coroutineDispatcher: CoroutineDispatcher,
        testModule: Module = module {},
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
                    single<Analytics> { MockAnalytics() }
                },
                testModule,
            )
        }
    }

    @AfterTest
    fun cleanup() {
        stopKoin()
    }

    @Test
    fun testLoadsSchedules() = runTest {
        var schedulesLoaded = false
        val scheduleRepo =
            MockScheduleRepository(
                ScheduleResponse(objects),
                callback = { _ -> schedulesLoaded = true },
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) { schedules = scheduleRepo }

        val viewModel: StopCentricViewModel = get()
        val filters = StopOverviewPageFilters("place-gover")
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setNow(EasternTimeInstant.now())

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying { it.routeData is StopCentricViewModel.RouteData.StopOverview }
            assertTrue(schedulesLoaded)
        }
    }

    @Test
    fun testLoadsPredictions() = runTest {
        var predictionsLoaded = false

        val predictionRepo =
            MockPredictionsRepository(
                onConnectV2 = { _ -> predictionsLoaded = true },
                connectV2Response = PredictionsByStopJoinResponse(objects),
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) { predictions = predictionRepo }

        val viewModel: StopCentricViewModel = get()
        val filters = StopOverviewPageFilters("place-gover")
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setNow(EasternTimeInstant.now())

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying { it.routeData is StopCentricViewModel.RouteData.StopOverview }
            assertTrue(predictionsLoaded)
        }
    }

    @Test
    fun testRejoinPredictionsWhenStopChanges() = runTest {
        var predictionLoadCount = 0

        val predictionRepo =
            MockPredictionsRepository(
                onConnectV2 = { _ -> predictionLoadCount++ },
                connectV2Response = PredictionsByStopJoinResponse(objects),
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) { predictions = predictionRepo }

        val viewModel: StopCentricViewModel = get()
        val initialFilters = StopOverviewPageFilters("place-gover")
        val updatedFilters = StopOverviewPageFilters("place-rugg")
        viewModel.setFilters(initialFilters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setNow(EasternTimeInstant.now())

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying {
                it.routeData is StopCentricViewModel.RouteData.StopOverview &&
                    it.routeData.filteredWith == initialFilters
            }
            assertEquals(1, predictionLoadCount)
            viewModel.setFilters(updatedFilters)
            awaitItemSatisfying {
                it.routeData is StopCentricViewModel.RouteData.StopOverview &&
                    it.routeData.filteredWith == updatedFilters
            }
            assertEquals(2, predictionLoadCount)
        }
    }

    @Test
    fun testLeavesPredictionsWhenInactive() = runTest {
        var predictionLoadCount = 0
        var predictionDisconnectCount = 0

        val predictionRepo =
            MockPredictionsRepository(
                onConnectV2 = { _ -> predictionLoadCount++ },
                onDisconnect = { predictionDisconnectCount++ },
                connectV2Response = PredictionsByStopJoinResponse(objects),
            )

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) { predictions = predictionRepo }

        val viewModel: StopCentricViewModel = get()
        viewModel.setActive(active = true, wasSentToBackground = false)
        viewModel.setFilters(StopOverviewPageFilters("place-gover"))
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setNow(EasternTimeInstant.now())

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying { it.routeData is StopCentricViewModel.RouteData.StopOverview }
            assertEquals(1, predictionLoadCount)
            assertEquals(0, predictionDisconnectCount)
            viewModel.setActive(active = false, wasSentToBackground = false)
            advanceTimeBy(100.milliseconds)
            assertEquals(1, predictionLoadCount)
            assertEquals(1, predictionDisconnectCount)
        }
    }

    @Test
    fun testRouteCardDataPublishing() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher)

        val routeCardVM: RouteCardDataViewModel = get()
        val viewModel: StopCentricViewModel = get()
        val filters =
            RouteStopPageFilters(
                "place-gover",
                RouteStopFilter(Line.Id("line-Green"), 0, false),
                null,
            )

        turbineScope {
            val routeCardTurbine = testViewModelFlow(routeCardVM).testIn(backgroundScope)
            val modelTurbine = testViewModelFlow(viewModel).testIn(backgroundScope)
            viewModel.setFilters(filters)
            viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
            viewModel.setNow(EasternTimeInstant.now())
            modelTurbine.awaitItemSatisfying {
                it.routeData is StopCentricViewModel.RouteData.RouteStop
            }
            routeCardTurbine.awaitItemSatisfying { it.data != null }
        }
    }

    @Test
    fun testRouteDataIsNullBeforePredictionsLoad() = runTest {
        val predictionRepo = MockPredictionsRepository()

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) { predictions = predictionRepo }

        val viewModel: StopCentricViewModel = get()
        val filters = StopOverviewPageFilters("place-gover")
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setNow(EasternTimeInstant.now())

        testViewModelFlow(viewModel).test { assertNull(awaitItem().routeData) }
    }

    @Test
    fun testRouteDataIsNullBeforeSchedulesLoad() = runTest {
        val scheduleRepo = IdleScheduleRepository()

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) { schedules = scheduleRepo }

        val viewModel: StopCentricViewModel = get()
        val filters = StopOverviewPageFilters("place-gover")
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setNow(EasternTimeInstant.now())

        testViewModelFlow(viewModel).test { assertNull(awaitItem().routeData) }
    }

    @Test
    fun testChecksPredictionsStale() = runTest {
        var staleCheckCount = 0
        val errorBannerStateRepository =
            MockErrorBannerStateRepository(onCheckPredictionsStale = { staleCheckCount++ })

        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            predictions =
                MockPredictionsRepository(
                    connectV2Response = PredictionsByStopJoinResponse(objects),
                )
            errorBanner = errorBannerStateRepository
        }

        val viewModel: StopCentricViewModel = get()
        val filters = StopOverviewPageFilters("place-gover")
        viewModel.setFilters(filters)
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setNow(EasternTimeInstant.now())

        testViewModelFlow(viewModel).test {
            awaitItem()
            advanceTimeBy(6.seconds)
            assertTrue(staleCheckCount > 0)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun testAutoStopFilter() = runTest {
        val objects = TestData.clone()
        val pattern = objects.getRoutePattern("87-2-1")
        val trip = objects.getTrip(pattern.representativeTripId)
        objects.prediction { this.trip = trip }
        objects.schedule { this.trip = trip }

        val scheduleRepo = MockScheduleRepository(ScheduleResponse(objects))
        val predictionRepo =
            MockPredictionsRepository(connectV2Response = PredictionsByStopJoinResponse(objects))
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            schedules = scheduleRepo
            predictions = predictionRepo
        }

        val viewModel: StopCentricViewModel = get()
        val filters = StopOverviewPageFilters("2595")

        turbineScope {
            val filterUpdatesTurbine = viewModel.filterUpdates.testIn(backgroundScope)
            val modelTurbine = testViewModelFlow(viewModel).testIn(backgroundScope)
            viewModel.setFilters(filters)
            viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
            viewModel.setNow(EasternTimeInstant.now())
            viewModel.setActive(active = true, wasSentToBackground = false)

            modelTurbine.awaitItemSatisfying { it.routeData != null }
            filterUpdatesTurbine.awaitItemSatisfying {
                it?.routeStopFilter == RouteStopFilter(Route.Id("87"), 1, true)
            }
        }
    }

    @Test
    fun testAutoTripFilter() = runTest {
        val now = EasternTimeInstant.now()
        val objects = TestData.clone()

        val stop = objects.getStop("2595")
        val pattern = objects.getRoutePattern("87-2-1")
        val trip = objects.getTrip(pattern.representativeTripId)
        objects.prediction {
            departureTime = now.plus(5.minutes)
            stopId = stop.id
            this.trip = trip
        }
        objects.schedule {
            departureTime = now.plus(4.minutes)
            stopId = stop.id
            this.trip = trip
        }

        val scheduleRepo = MockScheduleRepository(ScheduleResponse(objects))
        val predictionRepo =
            MockPredictionsRepository(connectV2Response = PredictionsByStopJoinResponse(objects))
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            schedules = scheduleRepo
            predictions = predictionRepo
        }

        val viewModel: StopCentricViewModel = get()
        val filters = StopOverviewPageFilters(stop.id)

        turbineScope {
            val filterUpdatesTurbine = viewModel.filterUpdates.testIn(backgroundScope)
            val modelTurbine = testViewModelFlow(viewModel).testIn(backgroundScope)
            viewModel.setActive(active = true, wasSentToBackground = false)
            viewModel.setFilters(filters)
            viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
            viewModel.setNow(now)
            modelTurbine.awaitItemSatisfying { it.routeData != null }
            filterUpdatesTurbine.awaitItemSatisfying {
                it?.tripFilter == TripDetailsFilter(trip.id, null, 0, false)
            }
        }
    }

    @Test
    fun testFavoritesChangesUpdateFilterOptions() = runTest {
        val now = EasternTimeInstant.now()
        val pattern = objects.getRoutePattern("87-2-1")
        val trip = objects.getTrip(pattern.representativeTripId)
        objects.prediction {
            this.trip = trip
            stopId = "2595"
            departureTime = now.plus(5.minutes)
        }
        objects.schedule {
            this.trip = trip
            stopId = "2595"
            departureTime = now.plus(5.minutes)
        }
        val repo = MockFavoritesRepository()
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) { favorites = repo }
        val viewModel: StopCentricViewModel = get()
        viewModel.setFilters(StopOverviewPageFilters("2595"))
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setNow(now)

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying {
                (it.routeData as? StopCentricViewModel.RouteData.StopOverview)
                    ?.timeOrdered
                    ?.filterOptions
                    ?.any { option -> option.lineOrRoute.id == Route.Id("87") } == true
            }
            repo.setFavorites(
                Favorites(
                    mapOf(RouteStopDirection(Route.Id("87"), "2595", 1) to FavoriteSettings()),
                ),
            )
            get<FavoritesUsecases>().getRouteStopDirectionFavorites()
            awaitItemSatisfying {
                (it.routeData as? StopCentricViewModel.RouteData.StopOverview)
                    ?.timeOrdered
                    ?.filterOptions
                    ?.any { option ->
                        option.lineOrRoute.id == Route.Id("87") && option.isFavorite
                    } == true
            }
        }
    }

    @Test
    fun testInfoTileSelectionPreventsAutomaticTripSelectionUntilTileDisappears() = runTest {
        val now = EasternTimeInstant.now()
        val objects = objects.clone()
        val platformId = "70006"
        val pattern = objects.getRoutePattern("Orange-3-0")
        val predictedTrip = objects.getTrip(pattern.representativeTripId)
        objects.prediction {
            trip = predictedTrip
            stopId = platformId
            departureTime = now.plus(5.minutes)
        }
        val laterSchedule = objects.schedule {
            trip = objects.trip(pattern)
            stopId = platformId
            departureTime = now.plus(15.minutes)
        }
        val predictionRepo =
            MockPredictionsRepository(connectV2Response = PredictionsByStopJoinResponse(objects))
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) { predictions = predictionRepo }
        val viewModel: StopCentricViewModel = get()
        val filters =
            RouteStopPageFilters(
                "place-jaksn",
                RouteStopFilter(Route.Id("Orange"), 0),
                TileFilter.PredictionsNotYetAvailable,
            )

        turbineScope {
            val updates = viewModel.filterUpdates.testIn(backgroundScope)
            val models = testViewModelFlow(viewModel).testIn(backgroundScope)
            assertNull(updates.awaitItem())
            viewModel.setFilters(filters)
            viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
            viewModel.setNow(now)
            models.awaitItemSatisfying { it.routeData?.filteredWith == filters }
            advanceTimeBy(100.milliseconds)
            updates.expectNoEvents()

            // Once the later trip has a prediction, there's no tile left to keep selected
            objects.prediction(laterSchedule) { departureTime = now.plus(15.minutes) }
            predictionRepo.sendMessage(PredictionsByStopMessageResponse(objects, platformId))
            updates.awaitItemSatisfying {
                it == filters.copy(tileFilter = TripDetailsFilter(predictedTrip.id, null, 0))
            }
            models.cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun testAutoTripFilterOnDirectionChange() = runTest {
        val now = EasternTimeInstant.now()
        val objects = TestData.clone()

        val stop0 = objects.getStop("70010")
        val trip0 = objects.getTrip("canonical-Orange-C1-0")

        val stop1 = objects.getStop("70011")
        val trip1 = objects.getTrip("canonical-Orange-C1-1")
        objects.prediction {
            departureTime = now.plus(5.minutes)
            stopId = stop0.id
            this.trip = trip0
        }
        objects.schedule {
            departureTime = now.plus(4.minutes)
            stopId = trip0.id
            this.trip = trip0
        }
        objects.prediction {
            departureTime = now.plus(5.minutes)
            stopId = stop1.id
            this.trip = trip1
        }
        objects.schedule {
            departureTime = now.plus(4.minutes)
            stopId = trip1.id
            this.trip = trip1
        }

        val scheduleRepo = MockScheduleRepository(ScheduleResponse(objects))
        val predictionRepo =
            MockPredictionsRepository(connectV2Response = PredictionsByStopJoinResponse(objects))
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            schedules = scheduleRepo
            predictions = predictionRepo
        }

        val viewModel: StopCentricViewModel = get()
        val initialFilters =
            RouteStopPageFilters(
                "place-rugg",
                RouteStopFilter(Route.Id("Orange"), 0, false),
                null,
            )

        turbineScope {
            val filterUpdatesTurbine = viewModel.filterUpdates.testIn(backgroundScope)
            val modelTurbine = testViewModelFlow(viewModel).testIn(backgroundScope)
            viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
            viewModel.setNow(now)
            viewModel.setActive(active = true, wasSentToBackground = false)
            viewModel.setFilters(initialFilters)

            modelTurbine.awaitItemSatisfying {
                val filter = it.routeData?.filteredWith as? RouteStopPageFilters
                filter?.routeStopFilter?.directionId == 0
            }
            filterUpdatesTurbine.awaitItemSatisfying {
                it?.tripFilter?.tripId == trip0.id
            }
            viewModel.setFilters(
                RouteStopPageFilters(
                    "place-rugg",
                    RouteStopFilter(Route.Id("Orange"), 1, false),
                    null,
                ),
            )
            modelTurbine.awaitItemSatisfying {
                val filter = it.routeData?.filteredWith as? RouteStopPageFilters
                filter?.routeStopFilter?.directionId == 1
            }

            filterUpdatesTurbine.awaitItemSatisfying {
                it?.tripFilter?.tripId == trip1.id
            }
        }
    }

    @Test
    fun testTripFilterNotOverriddenWhenNavigatingFromStopOverview() = runTest {
        val now = EasternTimeInstant.now()
        val objects = TestData.clone()

        val stop = objects.getStop("70010")
        val pattern =
            objects.getRoutePattern(objects.getTrip("canonical-Orange-C1-0").routePatternId!!)
        val trips =
            (1..4).map { index ->
                val departureTrip = objects.trip(pattern)
                objects.prediction {
                    departureTime = now.plus((index * 5).minutes)
                    stopId = stop.id
                    trip = departureTrip
                }
                departureTrip
            }
        val selectedTrip = trips.last()

        val scheduleRepo = MockScheduleRepository(ScheduleResponse(objects))
        val predictionRepo =
            MockPredictionsRepository(connectV2Response = PredictionsByStopJoinResponse(objects))
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            schedules = scheduleRepo
            predictions = predictionRepo
        }

        val viewModel: StopCentricViewModel = get()

        turbineScope {
            val filterUpdatesTurbine = viewModel.filterUpdates.testIn(backgroundScope)
            val modelTurbine = testViewModelFlow(viewModel).testIn(backgroundScope)
            viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
            viewModel.setNow(now)
            viewModel.setActive(active = true, wasSentToBackground = false)
            viewModel.setFilters(StopOverviewPageFilters("place-rugg"))
            modelTurbine.awaitItemSatisfying {
                it.routeData is StopCentricViewModel.RouteData.StopOverview
            }

            val routeStopFilters =
                RouteStopPageFilters(
                    "place-rugg",
                    RouteStopFilter(Route.Id("Orange"), 0),
                    TripDetailsFilter(selectedTrip.id, null, null),
                )
            viewModel.setFilters(routeStopFilters)
            modelTurbine.awaitItemSatisfying {
                it.routeData is StopCentricViewModel.RouteData.RouteStop
            }
            advanceTimeBy(1.seconds)

            val updates = filterUpdatesTurbine.cancelAndConsumeRemainingEvents()
            val overridden =
                updates
                    .filterIsInstance<Event.Item<RouteStopPageFilters?>>()
                    .mapNotNull { it.value?.tripFilter }
                    .filter { it.tripId != selectedTrip.id }
            assertEquals(emptyList(), overridden)
        }
    }

    @Test
    fun testLoadsSavedDepartureGroupingMode() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher) {
            departureGroupingPreferences =
                MockDepartureGroupingPreferencesRepository(DepartureGroupingMode.ByTime)
        }

        val viewModel: StopCentricViewModel = get()
        viewModel.setFilters(StopOverviewPageFilters("place-gover"))
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setNow(EasternTimeInstant.now())

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying {
                it.departureGroupingMode == DepartureGroupingMode.ByTime &&
                    (it.routeData as? StopCentricViewModel.RouteData.StopOverview)?.timeOrdered !=
                        null
            }
        }
    }

    @Test
    fun testSavesSelectedDepartureGroupingMode() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val preferences = MockDepartureGroupingPreferencesRepository()
        setUpKoin(objects, dispatcher) { departureGroupingPreferences = preferences }

        val viewModel: StopCentricViewModel = get()

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying { it.departureGroupingMode == DepartureGroupingMode.ByRoute }
            viewModel.setDepartureGroupingMode(DepartureGroupingMode.ByTime)
            awaitItemSatisfying { it.departureGroupingMode == DepartureGroupingMode.ByTime }
            assertEquals(DepartureGroupingMode.ByTime, preferences.mode)

            viewModel.setDepartureGroupingMode(DepartureGroupingMode.ByRoute)
            awaitItemSatisfying { it.departureGroupingMode == DepartureGroupingMode.ByRoute }
            assertEquals(DepartureGroupingMode.ByRoute, preferences.mode)
        }
    }

    @Test
    fun testTimeOrderedRouteFilterResetsOnStopChange() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        setUpKoin(objects, dispatcher)
        val greenLine = Line.Id("line-Green")

        val viewModel: StopCentricViewModel = get()
        viewModel.setDepartureGroupingMode(DepartureGroupingMode.ByTime)
        viewModel.setFilters(StopOverviewPageFilters("place-gover"))
        viewModel.setAlerts(AlertsStreamDataResponse(emptyMap()))
        viewModel.setNow(EasternTimeInstant.now())
        viewModel.setTimeOrderedRouteFilter(setOf(greenLine))

        fun StopCentricViewModel.State.timeOrdered() =
            (routeData as? StopCentricViewModel.RouteData.StopOverview)?.timeOrdered

        testViewModelFlow(viewModel).test {
            awaitItemSatisfying { it.timeOrdered()?.selectedRouteIds == setOf(greenLine) }

            // Navigating to a route stop at the same stop and back keeps the selection
            viewModel.setFilters(
                RouteStopPageFilters("place-gover", RouteStopFilter(greenLine, 0), null),
            )
            awaitItemSatisfying { it.routeData is StopCentricViewModel.RouteData.RouteStop }
            viewModel.setFilters(StopOverviewPageFilters("place-gover"))
            awaitItemSatisfying { it.timeOrdered()?.selectedRouteIds == setOf(greenLine) }

            viewModel.setFilters(StopOverviewPageFilters("place-rugg"))
            awaitItemSatisfying {
                it.routeData?.filteredWith?.stopId == "place-rugg" &&
                    it.timeOrdered()?.selectedRouteIds == emptySet<LineOrRoute.Id>()
            }
        }
    }
}
