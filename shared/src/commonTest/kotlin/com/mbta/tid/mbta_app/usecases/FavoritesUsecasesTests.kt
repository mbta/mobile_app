package com.mbta.tid.mbta_app.usecases

import com.mbta.tid.mbta_app.analytics.MockAnalytics
import com.mbta.tid.mbta_app.model.FavoriteSettings
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.RouteStopDirection
import com.mbta.tid.mbta_app.model.SubscriptionRequest
import com.mbta.tid.mbta_app.model.WindowRequest
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.repositories.IdleGlobalRepository
import com.mbta.tid.mbta_app.repositories.MockFavoritesRepository
import com.mbta.tid.mbta_app.repositories.MockGlobalRepository
import com.mbta.tid.mbta_app.repositories.MockSettingsRepository
import com.mbta.tid.mbta_app.repositories.MockSubscriptionsRepository
import com.mbta.tid.mbta_app.utils.buildFavorites
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import org.koin.test.KoinTest

class FavoritesUsecasesTests : KoinTest {

    @Test
    fun testGetRouteStopDirectionFavorites() = runBlocking {
        val objects = ObjectCollectionBuilder()
        val route = objects.route { id = "Red" }
        val stop = objects.stop { id = "place-alfcl" }
        val firstStop = objects.stop { id = "first stop" }
        val lastStop = objects.stop { id = "last stop" }
        objects.routePattern(route) {
            directionId = 0
            representativeTrip { stopIds = listOf(firstStop.id, stop.id, lastStop.id) }
        }
        val global = GlobalResponse(objects)
        val routeStopDirection = RouteStopDirection(route.id, stop.id, 0)
        val savedFavorites = buildFavorites { routeStopDirection(routeStopDirection) }
        val repository = MockFavoritesRepository(savedFavorites)
        val usecase =
            FavoritesUsecases(
                repository,
                MockGlobalRepository(global),
                MockSettingsRepository(),
                MockSubscriptionsRepository(),
                MockAnalytics(),
            )
        assertEquals(
            mapOf(routeStopDirection to FavoriteSettings()),
            usecase.getRouteStopDirectionFavorites(),
        )
    }

    @Test
    fun testGetRouteStopDirectionFavoritesDoesNotWaitForGlobalData() = runBlocking {
        val routeStopDirection = RouteStopDirection(Route.Id("Red"), "place-alfcl", 0)
        val usecase =
            FavoritesUsecases(
                MockFavoritesRepository(buildFavorites { routeStopDirection(routeStopDirection) }),
                IdleGlobalRepository(),
                MockSettingsRepository(),
                MockSubscriptionsRepository(),
                MockAnalytics(),
            )
        assertEquals(
            mapOf(routeStopDirection to FavoriteSettings()),
            withTimeout(1.seconds) { usecase.getRouteStopDirectionFavorites() },
        )
    }

    @Test
    fun testGetEmptyRouteStopDirectionFavorites() = runBlocking {
        val repository = MockFavoritesRepository()
        val usecase =
            FavoritesUsecases(
                repository,
                MockGlobalRepository(),
                MockSettingsRepository(),
                MockSubscriptionsRepository(),
                MockAnalytics(),
            )
        assertEquals(usecase.getRouteStopDirectionFavorites(), emptyMap())
    }

    @Test
    fun testUpdateFavoritesRecordsAnalytics() = runBlocking {
        val repository =
            MockFavoritesRepository(
                buildFavorites { routeStopDirection(Route.Id("route_1"), "stop_1", 0) },
            )

        var eventLogged: String? = null
        val useCase =
            FavoritesUsecases(
                repository,
                MockGlobalRepository(),
                MockSettingsRepository(),
                MockSubscriptionsRepository(),
                MockAnalytics(onLogEvent = { event, attrs -> eventLogged = event }),
            )

        useCase.updateRouteStopDirections(
            mapOf(
                RouteStopDirection(Route.Id("route_1"), "stop_1", 0) to null,
                RouteStopDirection(Route.Id("route_1"), "stop_1", 1) to FavoriteSettings(),
            ),
            EditFavoritesContext.Favorites,
            0,
            null,
            "en",
        )

        assertEquals("updated_favorites", eventLogged)
    }

    @Test
    fun testUpdateFavoritesUpdatesSubscriptions() = runBlocking {
        val repository =
            MockFavoritesRepository(
                buildFavorites { routeStopDirection(Route.Id("route_1"), "stop_1", 0) },
            )
        var installationId: String? = null
        var subs: List<SubscriptionRequest>? = null
        var locale: String? = null
        val subscriptionsRepository =
            MockSubscriptionsRepository(
                onUpdateSubscriptions = { fcmInstallationId, subscriptions, l ->
                    installationId = fcmInstallationId
                    subs = subscriptions
                    locale = l
                },
            )

        val objects = ObjectCollectionBuilder()
        val route1 = objects.route { id = "route_1" }
        val route2 = objects.route { id = "route_2" }
        val stop1 = objects.stop { id = "stop_1" }
        val stop2 = objects.stop { id = "stop_2" }
        val otherStop = objects.stop { id = "other_stop" }
        objects.routePattern(route1) {
            directionId = 0
            representativeTrip { stopIds = listOf(stop1.id, otherStop.id) }
        }
        objects.routePattern(route1) {
            directionId = 1
            representativeTrip { stopIds = listOf(stop1.id, otherStop.id) }
        }
        objects.routePattern(route2) {
            directionId = 0
            representativeTrip { stopIds = listOf(stop2.id, otherStop.id) }
        }
        val globalRepository = MockGlobalRepository(GlobalResponse(objects))

        val useCase =
            FavoritesUsecases(
                repository,
                globalRepository,
                MockSettingsRepository(),
                subscriptionsRepository,
                MockAnalytics(),
            )

        val expectedSubs =
            listOf(
                SubscriptionRequest(
                    "route_1",
                    "stop_1",
                    0,
                    includeAccessibility = false,
                    includeParking = false,
                    listOf(
                        WindowRequest(
                            startTime = LocalTime(9, 0),
                            endTime = LocalTime(17, 0),
                            listOf(2, 3),
                        ),
                    ),
                ),
                SubscriptionRequest(
                    "route_1",
                    "stop_1",
                    1,
                    includeAccessibility = false,
                    includeParking = false,
                    listOf(
                        WindowRequest(
                            startTime = LocalTime(8, 0),
                            endTime = LocalTime(9, 0),
                            listOf(1),
                        ),
                    ),
                ),
            )

        val settings1 =
            FavoriteSettings.Notifications(
                enabled = true,
                windows =
                    listOf(
                        FavoriteSettings.Notifications.Window(
                            startTime = LocalTime(9, 0),
                            endTime = LocalTime(17, 0),
                            setOf(DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY),
                        ),
                    ),
            )

        val settings2 =
            FavoriteSettings.Notifications(
                enabled = true,
                windows =
                    listOf(
                        FavoriteSettings.Notifications.Window(
                            startTime = LocalTime(8, 0),
                            endTime = LocalTime(9, 0),
                            setOf(DayOfWeek.MONDAY),
                        ),
                    ),
            )

        useCase.updateRouteStopDirections(
            mapOf(
                RouteStopDirection(Route.Id("route_1"), "stop_1", 0) to FavoriteSettings(settings1),
                RouteStopDirection(Route.Id("route_1"), "stop_1", 1) to FavoriteSettings(settings2),
                RouteStopDirection(Route.Id("route_2"), "stop_2", 0) to
                    FavoriteSettings(FavoriteSettings.Notifications.disabled),
            ),
            EditFavoritesContext.Favorites,
            0,
            "fake_installation_id",
            "en",
        )

        delay(250.milliseconds)

        assertEquals("fake_installation_id", installationId)
        assertEquals(expectedSubs, subs)
        assertEquals("en", locale)
    }
}
