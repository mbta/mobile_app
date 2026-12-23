package com.mbta.tid.mbta_app.android.routePicker

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.mbta.tid.mbta_app.android.loadKoinMocks
import com.mbta.tid.mbta_app.android.testUtils.assertCanBeDisplayed
import com.mbta.tid.mbta_app.android.testUtils.waitUntilDefaultTimeout
import com.mbta.tid.mbta_app.android.testUtils.waitUntilExactlyOneExistsDefaultTimeout
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.RouteResult
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.routeDetailsPage.RouteDetailsContext
import com.mbta.tid.mbta_app.model.routeDetailsPage.RoutePickerPath
import com.mbta.tid.mbta_app.repositories.IdleGlobalRepository
import com.mbta.tid.mbta_app.repositories.MockGlobalRepository
import com.mbta.tid.mbta_app.repositories.MockSearchResultRepository
import com.mbta.tid.mbta_app.utils.NavigationCallbacks
import com.mbta.tid.mbta_app.viewModel.MockSearchRoutesViewModel
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.Test
import org.koin.compose.koinInject

class RoutePickerViewTest {
    @get:Rule val composeTestRule = createComposeRule(effectContext = UnconfinedTestDispatcher())

    @Test
    fun testDisplaysLoadingIndicator() {
        loadKoinMocks(ObjectCollectionBuilder()) { global = IdleGlobalRepository() }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Root,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNode(hasContentDescription("Loading")).assertCanBeDisplayed()
    }

    @Test
    fun testDisplaysFavoritesHeader() {
        val objects = ObjectCollectionBuilder()
        objects.route {
            longName = "Red Line"
            type = RouteType.HEAVY_RAIL
        }

        loadKoinMocks(objects) { global = MockGlobalRepository(GlobalResponse(objects)) }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Root,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks =
                    NavigationCallbacks(
                        onBack = {},
                        onClose = {},
                        backButtonPresentation =
                            NavigationCallbacks.BackButtonPresentation.Floating,
                    ),
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Add favorite stops").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Done").assertCanBeDisplayed()
    }

    @Test
    fun testDisplaysModePaths() {
        val objects = ObjectCollectionBuilder()

        loadKoinMocks(objects) { global = MockGlobalRepository(GlobalResponse(objects)) }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Root,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithText("Bus").assertCountEquals(2)
        composeTestRule.onNodeWithText("Silver Line").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Commuter Rail").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Ferry").assertCanBeDisplayed()
    }

    @Test
    fun testDisplaysSubwayHeader() {
        val objects = ObjectCollectionBuilder()
        objects.route {
            longName = "Orange Line"
            type = RouteType.HEAVY_RAIL
        }

        loadKoinMocks(objects) { global = MockGlobalRepository(GlobalResponse(objects)) }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Root,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Subway").assertCanBeDisplayed()
    }

    @Test
    fun testDisplaysSubwayRoutes() {
        val objects = ObjectCollectionBuilder()
        objects.route {
            longName = "Red Line"
            type = RouteType.HEAVY_RAIL
        }
        objects.route {
            longName = "Mattapan Line"
            type = RouteType.LIGHT_RAIL
        }

        loadKoinMocks(objects) { global = MockGlobalRepository(GlobalResponse(objects)) }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Root,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Red Line").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Mattapan Line").assertCanBeDisplayed()
    }

    @Test
    fun testDisplaysBus() {
        val objects = ObjectCollectionBuilder()
        objects.route {
            shortName = "1"
            longName = "Harvard Square - Nubian Station"
            type = RouteType.BUS
        }
        objects.route {
            shortName = "71"
            longName = "Watertown Square - Harvard Station"
            type = RouteType.BUS
            lineId = "line-SLWaterfront"
        }

        objects.line {
            id = "line-SLWaterfront"
            longName = "Silver Line Waterfront"
        }

        objects.line {
            id = "line-SLWaterfront"
            longName = "Silver Line Waterfront"
        }
        objects.route {
            id = "741"
            shortName = "SL1"
            longName = "Logan Airport Terminals - South Station"
            type = RouteType.BUS
            lineId = "line-SLWaterfront"
        }
        objects.route {
            longName = "Mattapan Line"
            type = RouteType.LIGHT_RAIL
        }

        loadKoinMocks(objects) { global = MockGlobalRepository(GlobalResponse(objects)) }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Bus,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Harvard Square - Nubian Station").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Watertown Square - Harvard Station").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Silver Line Waterfront").assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Mattapan Line").assertIsNotDisplayed()
    }

    @Test
    fun testDisplaysSilverLineRoutes() {
        val objects = ObjectCollectionBuilder()
        objects.route {
            shortName = "66"
            longName = "Harvard Square - Nubian Station"
            type = RouteType.BUS
        }
        objects.route {
            id = "741"
            shortName = "SL1"
            longName = "Logan Airport Terminals - South Station"
            type = RouteType.BUS
            lineId = "line-SLWaterfront"
        }

        objects.line {
            id = "line-SLWaterfront"
            longName = "Silver Line Waterfront"
        }

        loadKoinMocks(objects) { global = MockGlobalRepository(GlobalResponse(objects)) }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Silver,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Harvard Square - Nubian Station").assertIsNotDisplayed()
        composeTestRule.onNodeWithText("Silver Line Waterfront").assertCanBeDisplayed()
    }

    @Test
    fun testDisplaysCommuterRailRoutes() {
        val objects = ObjectCollectionBuilder()
        objects.route {
            longName = "Providence/Stoughton Line"
            type = RouteType.COMMUTER_RAIL
        }

        loadKoinMocks(objects) { global = MockGlobalRepository(GlobalResponse(objects)) }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.CommuterRail,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Providence / Stoughton Line").assertCanBeDisplayed()
    }

    @Test
    fun testDisplaysFerryRoutes() {
        val objects = ObjectCollectionBuilder()
        objects.route {
            longName = "Lynn Ferry"
            type = RouteType.FERRY
        }

        loadKoinMocks(objects) { global = MockGlobalRepository(GlobalResponse(objects)) }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Ferry,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Lynn Ferry").assertCanBeDisplayed()
    }

    @Test
    fun testRouteSelection() {
        val objects = ObjectCollectionBuilder()
        val route = objects.route {
            longName = "Orange Line"
            type = RouteType.HEAVY_RAIL
        }

        var selectedRouteId: LineOrRoute.Id? = null
        var selectedContext: RouteDetailsContext? = null

        loadKoinMocks(objects) { global = MockGlobalRepository(GlobalResponse(objects)) }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Root,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { routeId, context ->
                    selectedRouteId = routeId
                    selectedContext = context
                },
                onRouteSearchExpandedChange = {},
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Orange Line").performClick()
        composeTestRule.waitForIdle()

        assertEquals(route.id, selectedRouteId)
        assertEquals(RouteDetailsContext.Favorites, selectedContext)
    }

    @Test
    fun testBackButton() {
        val objects = ObjectCollectionBuilder()
        objects.route {
            longName = "Bus"
            type = RouteType.BUS
        }

        var backCalled = false

        loadKoinMocks(objects) { global = MockGlobalRepository(GlobalResponse(objects)) }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Bus,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks =
                    NavigationCallbacks(
                        onBack = { backCalled = true },
                        onClose = null,
                        backButtonPresentation = NavigationCallbacks.BackButtonPresentation.Header,
                    ),
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Back").performClick()
        composeTestRule.waitForIdle()

        assertTrue(backCalled)
    }

    @Test
    fun testDoneButton() {
        val objects = ObjectCollectionBuilder()
        objects.route {
            longName = "Green Line"
            type = RouteType.LIGHT_RAIL
        }

        var closeCalled = false

        loadKoinMocks(objects) { global = MockGlobalRepository(GlobalResponse(objects)) }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Root,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks =
                    NavigationCallbacks(
                        onBack = null,
                        onClose = { closeCalled = true },
                        backButtonPresentation =
                            NavigationCallbacks.BackButtonPresentation.Floating,
                    ),
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Done").performClick()
        composeTestRule.waitForIdle()

        assertTrue(closeCalled)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testFilterInputRequests() {
        val objects = ObjectCollectionBuilder()
        val route1 = objects.route {
            shortName = "1"
            longName = "Harvard Square - Nubian Station"
            type = RouteType.BUS
        }
        val route71 = objects.route {
            shortName = "71"
            longName = "Watertown Square - Harvard Station"
            type = RouteType.BUS
        }

        loadKoinMocks(objects) {
            global = MockGlobalRepository(GlobalResponse(objects))
            searchResults =
                MockSearchResultRepository(routeResults = listOf(RouteResult(route = route1)))
        }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Bus,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(route71.longName).assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Filter routes").performClick().performTextInput("query")
        composeTestRule.waitForIdle()
        composeTestRule.waitUntilExactlyOneExistsDefaultTimeout(
            hasText("To find stops, select a route first"),
        )
        composeTestRule.onNodeWithText(route1.longName).assertCanBeDisplayed()
        composeTestRule.onNodeWithText(route71.longName).assertIsNotDisplayed()
    }

    @Test
    fun testSetPathInVM() {
        val objects = ObjectCollectionBuilder()

        var setPath: RoutePickerPath? = null
        val searchVM = MockSearchRoutesViewModel()
        searchVM.onSetPath = { setPath = it }

        loadKoinMocks(objects) { global = MockGlobalRepository(GlobalResponse(objects)) }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Bus,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
                searchRoutesViewModel = searchVM,
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.waitUntilDefaultTimeout { setPath == RoutePickerPath.Bus }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testNoFilterResults() {
        val objects = ObjectCollectionBuilder()
        val route1 = objects.route {
            shortName = "1"
            longName = "Harvard Square - Nubian Station"
            type = RouteType.BUS
        }
        val route71 = objects.route {
            shortName = "71"
            longName = "Watertown Square - Harvard Station"
            type = RouteType.BUS
        }

        loadKoinMocks(objects) {
            global = MockGlobalRepository(GlobalResponse(objects))
            searchResults = MockSearchResultRepository(routeResults = emptyList())
        }

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Bus,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = {},
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(route1.longName).assertCanBeDisplayed()
        composeTestRule.onNodeWithText(route71.longName).assertCanBeDisplayed()
        composeTestRule.onNodeWithText("Filter routes").performClick().performTextInput("query")
        composeTestRule.waitForIdle()

        composeTestRule.waitUntilExactlyOneExistsDefaultTimeout(
            hasText("To find stops, select a route first"),
        )
        composeTestRule.onNodeWithText("No matching bus routes").assertCanBeDisplayed()
        composeTestRule.onNodeWithText(route1.longName).assertIsNotDisplayed()
        composeTestRule.onNodeWithText(route71.longName).assertIsNotDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testFilterFocusCallback() {
        val objects = ObjectCollectionBuilder()

        loadKoinMocks(objects) {
            global = MockGlobalRepository(GlobalResponse(objects))
            searchResults = MockSearchResultRepository(routeResults = emptyList())
        }

        var filterExpanded = false

        composeTestRule.setContent {
            RoutePickerView(
                path = RoutePickerPath.Bus,
                context = RouteDetailsContext.Favorites,
                onOpenPickerPath = { _, _ -> },
                onOpenRouteDetails = { _, _ -> },
                onRouteSearchExpandedChange = { filterExpanded = it },
                navCallbacks = NavigationCallbacks.empty,
                errorBannerViewModel = koinInject(),
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Filter routes").performClick()
        composeTestRule.waitForIdle()

        assert(filterExpanded)
    }
}
