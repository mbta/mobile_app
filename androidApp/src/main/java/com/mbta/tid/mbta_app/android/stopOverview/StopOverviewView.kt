package com.mbta.tid.mbta_app.android.stopOverview

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.mbta.tid.mbta_app.analytics.Analytics
import com.mbta.tid.mbta_app.android.ModalRoutes
import com.mbta.tid.mbta_app.android.state.getGlobalData
import com.mbta.tid.mbta_app.android.util.IsLoadingSheetContents
import com.mbta.tid.mbta_app.android.util.SettingsCache
import com.mbta.tid.mbta_app.android.util.modifiers.loading
import com.mbta.tid.mbta_app.model.DepartureGroupingMode
import com.mbta.tid.mbta_app.model.LoadingPlaceholders
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteStopDirection
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.RouteStopPageFilters
import com.mbta.tid.mbta_app.model.Stop
import com.mbta.tid.mbta_app.model.StopOverviewPageFilters
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.stopOverviewPage.PillCallbacks
import com.mbta.tid.mbta_app.model.stopOverviewPage.PillFilter
import com.mbta.tid.mbta_app.model.stopOverviewPage.TimeOrderedDepartures
import com.mbta.tid.mbta_app.model.stopOverviewPage.TimeOrderedDepartures.Companion.toggledRouteFilter
import com.mbta.tid.mbta_app.repositories.ErrorKey
import com.mbta.tid.mbta_app.repositories.Settings
import com.mbta.tid.mbta_app.routes.SheetRoutes
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.NavigationCallbacks
import com.mbta.tid.mbta_app.viewModel.IErrorBannerViewModel
import com.mbta.tid.mbta_app.viewModel.IStopCentricViewModel
import com.mbta.tid.mbta_app.viewModel.StopCentricViewModel.RouteData
import org.koin.compose.koinInject

@Composable
fun StopOverviewView(
    modifier: Modifier = Modifier,
    stopId: String,
    now: EasternTimeInstant,
    isFavorite: (RouteStopDirection) -> Boolean?,
    navCallbacks: NavigationCallbacks,
    updatePageFilters: (RouteStopPageFilters) -> Unit,
    openModal: (ModalRoutes) -> Unit,
    errorBannerViewModel: IErrorBannerViewModel,
    stopCentricViewModel: IStopCentricViewModel = koinInject(),
) {
    val globalResponse =
        getGlobalData(ErrorKey(setOf(SheetRoutes.StopOverview::class), "StopOverviewView"))
    val stop: Stop? = globalResponse?.getStop(stopId)

    val analytics: Analytics = koinInject()

    val state by stopCentricViewModel.models.collectAsState()
    val stopOverviewData =
        (state.routeData as? RouteData.StopOverview)?.takeIf {
            it.filteredWith.stopId == stopId
        }

    val timeOrderedEnabled = SettingsCache.get(Settings.TimeOrderedDepartures)

    fun updateRouteStopFilter(routeStopFilter: RouteStopFilter) {
        updatePageFilters(RouteStopPageFilters(stopId, routeStopFilter, tripFilter = null))
    }

    fun getFilterPillRoutes(
        routeCardData: List<RouteCardData>,
        global: GlobalResponse,
    ): List<PillFilter> = routeCardData.map { PillFilter.from(it.lineOrRoute, global) }

    if (stopOverviewData != null) {

        val onTapRoutePill = { pillFilter: PillFilter ->
            when (state.departureGroupingMode) {
                DepartureGroupingMode.ByRoute -> {
                    val filterId = pillFilter.id
                    val routeData =
                        stopOverviewData.routeCards.find { it.lineOrRoute.id == filterId }
                    if (routeData != null) {
                        val defaultDirectionId =
                            routeData.stopData
                                .flatMap { it.data }
                                .flatMap { it.routePatterns }
                                .minOfOrNull { it.directionId } ?: 0
                        updateRouteStopFilter(
                            RouteStopFilter(routeData.lineOrRoute.id, defaultDirectionId),
                        )
                    }
                }
                DepartureGroupingMode.ByTime -> {
                    val timeOrdered = stopOverviewData.timeOrdered

                    stopCentricViewModel.setTimeOrderedRouteFilter(
                        toggledRouteFilter(timeOrdered, pillFilter),
                    )
                }
            }

            analytics.tappedRouteFilter(pillFilter.id, stopId, state.departureGroupingMode)
        }

        val pillCallbacks =
            PillCallbacks(
                onTapRoutePill = onTapRoutePill,
                onClearFilter = {
                    when (state.departureGroupingMode) {
                        DepartureGroupingMode.ByRoute -> null
                        DepartureGroupingMode.ByTime -> {
                            stopCentricViewModel.setTimeOrderedRouteFilter(emptySet())
                        }
                    }
                },
                multiSelection =
                    when (state.departureGroupingMode) {
                        DepartureGroupingMode.ByRoute -> null
                        DepartureGroupingMode.ByTime ->
                            stopOverviewData.timeOrdered.selectedRouteIds
                    },
            )

        stop?.let {
            val servedRoutes =
                remember(stopOverviewData, globalResponse) {
                    PillFilter.fromRouteCards(stopOverviewData.routeCards, globalResponse)
                }

            StopOverviewRoutesView(
                stop,
                timeOrderedEnabled,
                state.departureGroupingMode,
                stopOverviewData,
                { stopCentricViewModel.setDepartureGroupingMode(it) },
                servedRoutes,
                errorBannerViewModel,
                now,
                globalResponse,
                isFavorite,
                navCallbacks,
                pillCallbacks,
                updatePageFilters,
                openModal,
            )
        }
    } else {
        CompositionLocalProvider(IsLoadingSheetContents provides true) {
            Column(modifier = Modifier.loading()) {
                val placeholderData = LoadingPlaceholders.stopOverviewRouteCards()
                val filterRoutes =
                    if (globalResponse != null) {
                        PillFilter.fromRouteCards(placeholderData, globalResponse)
                    } else {
                        emptyList()
                    }

                StopOverviewRoutesView(
                    placeholderData.first().stopData.first().stop,
                    false,
                    DepartureGroupingMode.ByRoute,
                    RouteData.StopOverview(
                        StopOverviewPageFilters("fake"),
                        placeholderData,
                        TimeOrderedDepartures.build(
                            placeholderData,
                            emptySet(),
                            emptySet(),
                            null,
                            now,
                        ),
                    ),
                    {},
                    filterRoutes,
                    errorBannerViewModel,
                    now,
                    globalResponse,
                    isFavorite = { false },
                    navCallbacks = navCallbacks,
                    pillCallbacks =
                        PillCallbacks(
                            onTapRoutePill = {},
                            onClearFilter = null,
                            multiSelection = null,
                        ),
                    onTapRow = {},
                    openModal = {},
                )
            }
        }
    }
}
