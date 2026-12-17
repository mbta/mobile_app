package com.mbta.tid.mbta_app.android.stopOverview

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.mbta.tid.mbta_app.android.testUtils.assertCanBeDisplayed
import com.mbta.tid.mbta_app.model.Direction
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteStopDirection
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.stopOverviewPage.PillFilter
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.Test

class StopOverviewFilterPillsTest {
    @get:Rule val composeTestRule = createComposeRule(effectContext = UnconfinedTestDispatcher())

    @Test
    fun testFiltering() {
        val objects = ObjectCollectionBuilder()
        val route1 = objects.route {
            color = "000000"
            textColor = "ffffff"
            type = RouteType.HEAVY_RAIL
            longName = "Red Line"
        }
        val route2 = objects.route {
            id = "Mattapan"
            color = "000000"
            textColor = "ffffff"
            type = RouteType.LIGHT_RAIL
            longName = "Mattapan Line"
        }
        val route3 = objects.route {
            color = "000000"
            textColor = "ffffff"
            type = RouteType.BUS
            shortName = "55"
        }

        val filter: MutableState<RouteStopFilter?> =
            mutableStateOf(RouteStopFilter(routeId = route1.id, directionId = 0))
        val pillRoutes =
            listOf(
                PillFilter.ByRoute(route1, null),
                PillFilter.ByRoute(route2, null),
                PillFilter.ByRoute(route3, null),
            )
        composeTestRule.setContent {
            StopOverviewFilterPills(
                servedRoutes = pillRoutes,
                filter = filter.value,
                onTapRoutePill = { pillFilter ->
                    filter.value = RouteStopFilter(routeId = pillFilter.id, directionId = 0)
                },
                onClearFilter = { filter.value = null },
            )
        }

        composeTestRule
            .onNodeWithText("RL", ignoreCase = true)
            .assertCanBeDisplayed()
            .assertContentDescriptionEquals("Red Line train")
            .assertIsSelected()
            .assert(onClickLabelContains("Remove"))

        composeTestRule
            .onNodeWithText("M", ignoreCase = true)
            .assertCanBeDisplayed()
            .assertIsNotSelected()
        composeTestRule
            .onNodeWithText(route3.shortName)
            .assert(onClickLabelContains("Apply"))
            .assertIsNotSelected()
            .onParent()
            .performScrollToNode(hasText(route3.shortName))

        composeTestRule
            .onNodeWithText(route3.shortName)
            .assertCanBeDisplayed()
            .assertContentDescriptionEquals("55 bus")
            .assertIsNotSelected()
            .assert(onClickLabelContains("Apply"))

        composeTestRule.onNodeWithText("M", ignoreCase = true).performClick()
        assertTrue(filter.value?.routeId == route2.id)

        composeTestRule.onNodeWithText("All").performClick()
        assertTrue(filter.value == null)
        composeTestRule.onNodeWithText("All").assertDoesNotExist()

        composeTestRule
            .onNodeWithText(route3.shortName)
            .assert(onClickLabelContains("Apply"))
            .performClick()
        assertTrue(filter.value?.routeId == route3.id)
    }

    @Test
    fun testFavoritePillsShownFirst() {
        val objects = ObjectCollectionBuilder()
        val stop = objects.stop()
        val routeA = objects.route {
            type = RouteType.BUS
            shortName = "A"
        }
        val routeB = objects.route {
            type = RouteType.BUS
            shortName = "B"
        }
        val routeCards =
            listOf(routeA, routeB).map { route ->
                val lineOrRoute = LineOrRoute.Route(route)
                val leaf =
                    RouteCardData.Leaf(
                        lineOrRoute,
                        stop,
                        Direction(0, route),
                        emptyList(),
                        setOf(stop.id),
                        emptyList(),
                        alertsHere = emptyList(),
                        allDataLoaded = true,
                        hasSchedulesToday = true,
                        subwayServiceStartTime = null,
                        alertsDownstream = emptyList(),
                        context = RouteCardData.Context.StopOverview,
                    )
                RouteCardData(
                    lineOrRoute,
                    listOf(RouteCardData.RouteStopData(route, stop, listOf(leaf))),
                    EasternTimeInstant.now(),
                )
            }

        composeTestRule.setContent {
            StopOverviewFilterPills(
                servedRoutes =
                    listOf(PillFilter.ByRoute(routeA, null), PillFilter.ByRoute(routeB, null)),
                filter = null,
                onTapRoutePill = {},
                onClearFilter = null,
                routeCards = routeCards,
                isFavorite = { it == RouteStopDirection(routeB.id, stop.id, 0) },
            )
        }

        val pillA =
            composeTestRule.onNodeWithText("A").assert(!hasStateDescription("favorite stop"))
        val pillB = composeTestRule.onNodeWithText("B").assert(hasStateDescription("favorite stop"))
        assertTrue(
            pillB.fetchSemanticsNode().boundsInRoot.left <
                pillA.fetchSemanticsNode().boundsInRoot.left,
        )
    }

    fun onClickLabelContains(text: String) =
        SemanticsMatcher("hint matches") { node ->
            node.config.getOrNull(SemanticsActions.OnClick)?.label?.contains(text) ?: false
        }
}
