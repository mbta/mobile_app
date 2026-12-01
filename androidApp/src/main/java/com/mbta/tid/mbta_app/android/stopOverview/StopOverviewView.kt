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
import com.mbta.tid.mbta_app.model.LoadingPlaceholders
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteStopDirection
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.RouteStopPageFilters
import com.mbta.tid.mbta_app.model.Stop
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.repositories.ErrorKey
import com.mbta.tid.mbta_app.repositories.Settings
import com.mbta.tid.mbta_app.routes.SheetRoutes
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.NavigationCallbacks
import com.mbta.tid.mbta_app.viewModel.IErrorBannerViewModel
import com.mbta.tid.mbta_app.viewModel.IStopCentricViewModel
import com.mbta.tid.mbta_app.viewModel.StopCentricViewModel
import org.koin.compose.koinInject

@Composable
fun StopOverviewView(
    modifier: Modifier = Modifier,
    stopId: String,
    now: EasternTimeInstant,
    isFavorite: (RouteStopDirection) -> Boolean?,
    navCallbacks: NavigationCallbacks,
    updateRouteStopFilter: (RouteStopFilter?) -> Unit,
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
        (state.routeData as? StopCentricViewModel.RouteData.StopOverview)?.takeIf {
            it.filteredWith.stopId == stopId
        }
    val routeCardData = stopOverviewData?.routeCards

    val timeOrderedEnabled = SettingsCache.get(Settings.TimeOrderedDepartures)
    val timeOrdered =
        if (timeOrderedEnabled)
            TimeOrderedProps(
                mode = state.departureGroupingMode,
                departures = stopOverviewData?.timeOrderedDepartures,
                setMode = stopCentricViewModel::setDepartureGroupingMode,
                setRouteFilter = stopCentricViewModel::setTimeOrderedRouteFilter,
                openRouteStop = updatePageFilters,
            )
        else null

    val onTapRoutePill = { pillFilter: PillFilter ->
        analytics.tappedRouteFilter(pillFilter.id, stopId)
        val filterId = pillFilter.id
        val routeData = routeCardData?.find { it.lineOrRoute.id == filterId }
        if (routeData != null) {
            val defaultDirectionId =
                routeData.stopData
                    .flatMap { it.data }
                    .flatMap { it.routePatterns }
                    .minOfOrNull { it.directionId } ?: 0
            updateRouteStopFilter(RouteStopFilter(filterId, defaultDirectionId))
        }
    }

    fun getFilterPillRoutes(
        routeCardData: List<RouteCardData>,
        global: GlobalResponse,
    ): List<PillFilter> = routeCardData.map { PillFilter.from(it.lineOrRoute, global) }

    if (routeCardData != null) {
        stop?.let {
            val servedRoutes =
                remember(routeCardData, globalResponse) {
                    getFilterPillRoutes(routeCardData, globalResponse)
                }
            StopOverviewRoutesView(
                stop,
                routeCardData,
                servedRoutes,
                errorBannerViewModel,
                now,
                globalResponse,
                isFavorite,
                navCallbacks,
                onTapRoutePill,
                updateRouteStopFilter,
                timeOrdered,
                openModal,
            )
        }
    } else {
        CompositionLocalProvider(IsLoadingSheetContents provides true) {
            Column(modifier = Modifier.loading()) {
                val placeholderData = LoadingPlaceholders.stopOverviewRouteCards()
                val filterRoutes =
                    if (globalResponse != null) {
                        getFilterPillRoutes(placeholderData, globalResponse)
                    } else {
                        emptyList()
                    }

                StopOverviewRoutesView(
                    placeholderData.first().stopData.first().stop,
                    placeholderData,
                    filterRoutes,
                    errorBannerViewModel,
                    now,
                    globalResponse,
                    isFavorite = { false },
                    navCallbacks,
                    onTapRoutePill = {},
                    updateRouteStopFilter = {},
                    openModal = {},
                    timeOrdered = timeOrdered?.copy(departures = null),
                )
            }
        }
    }
}
