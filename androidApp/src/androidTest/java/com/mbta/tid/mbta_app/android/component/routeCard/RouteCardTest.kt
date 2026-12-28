package com.mbta.tid.mbta_app.android.component.routeCard

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.mbta.tid.mbta_app.android.testUtils.assertCanBeDisplayed
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.Test

class RouteCardTest {
    @get:Rule val composeTestRule = createComposeRule(effectContext = UnconfinedTestDispatcher())

    @Test
    fun testNearbyCard() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Test Stop" }
        val route = objects.route {
            longName = "Route"
            type = RouteType.LIGHT_RAIL
        }

        composeTestRule.setContent {
            RouteCard(
                RouteCardData(
                    LineOrRoute.Route(route),
                    listOf(
                        RouteCardData.RouteStopData(LineOrRoute.Route(route), stop, emptyList()),
                    ),
                    now,
                ),
                GlobalResponse(objects),
                now,
                isFavorite = { false },
                showStopHeader = true,
            ) { _, _ ->
            }
        }

        composeTestRule.onNodeWithText(route.label).assertCanBeDisplayed()
        composeTestRule.onNodeWithText(stop.name).assertCanBeDisplayed()
    }

    @Test
    fun testNoPinRouteButtonWhenEnhancedFavorites() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "Test Stop" }
        val route = objects.route {
            longName = "Route"
            type = RouteType.LIGHT_RAIL
        }

        composeTestRule.setContent {
            RouteCard(
                RouteCardData(
                    LineOrRoute.Route(route),
                    listOf(
                        RouteCardData.RouteStopData(LineOrRoute.Route(route), stop, emptyList()),
                    ),
                    now,
                ),
                GlobalResponse(objects),
                now,
                isFavorite = { false },
                showStopHeader = true,
            ) { _, _ ->
            }
        }

        composeTestRule.onNodeWithText(route.label).assertCanBeDisplayed()
        composeTestRule.onNodeWithText(stop.name).assertCanBeDisplayed()

        composeTestRule.onNodeWithContentDescription("Star route").assertDoesNotExist()
    }

    @Test
    fun testHideStopHeader() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop {}
        val route = objects.route {
            longName = "Route"
            type = RouteType.LIGHT_RAIL
        }

        composeTestRule.setContent {
            RouteCard(
                RouteCardData(
                    LineOrRoute.Route(route),
                    listOf(
                        RouteCardData.RouteStopData(LineOrRoute.Route(route), stop, emptyList()),
                    ),
                    now,
                ),
                GlobalResponse(objects),
                now,
                isFavorite = { false },
                showStopHeader = false,
            ) { _, _ ->
            }
        }

        composeTestRule.onNodeWithText(route.label).assertCanBeDisplayed()
        composeTestRule.onNodeWithText(stop.name).assertDoesNotExist()
    }

    @Test
    fun testSilverLineCardUsesGroupedLineName() {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop { name = "South Station" }
        val line = objects.line {
            id = "line-SLWaterfront"
            longName = "Silver Line Waterfront"
            color = "7C878E"
            textColor = "FFFFFF"
        }
        val sl1 = objects.route {
            id = "741"
            lineId = line.id.idText
            shortName = "SL1"
            longName = "Logan Airport - South Station"
            type = RouteType.BUS
        }
        val lineOrRoute = LineOrRoute.Line(line, setOf(sl1))

        composeTestRule.setContent {
            RouteCard(
                RouteCardData(
                    lineOrRoute,
                    listOf(RouteCardData.RouteStopData(lineOrRoute, stop, emptyList())),
                    now,
                ),
                GlobalResponse(objects),
                now,
                isFavorite = { false },
                showStopHeader = true,
            ) { _, _ ->
            }
        }

        composeTestRule.onNodeWithText("Silver Line Waterfront").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("South Station").assertCanBeDisplayed()
    }
}
