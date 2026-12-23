package com.mbta.tid.mbta_app.android.tripDetails

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mbta.tid.mbta_app.analytics.Analytics
import com.mbta.tid.mbta_app.android.ModalRoutes
import com.mbta.tid.mbta_app.android.state.getGlobalData
import com.mbta.tid.mbta_app.android.util.IsLoadingSheetContents
import com.mbta.tid.mbta_app.android.util.SettingsCache
import com.mbta.tid.mbta_app.android.util.TripRouteAccents
import com.mbta.tid.mbta_app.android.util.modifiers.loading
import com.mbta.tid.mbta_app.model.Alert
import com.mbta.tid.mbta_app.model.LoadingPlaceholders
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.Stop
import com.mbta.tid.mbta_app.model.Trip
import com.mbta.tid.mbta_app.model.TripDetailsPageFilter
import com.mbta.tid.mbta_app.model.TripDetailsStopList
import com.mbta.tid.mbta_app.model.response.AlertsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.tripDetailsPage.ExplainerType
import com.mbta.tid.mbta_app.model.tripDetailsPage.TripData
import com.mbta.tid.mbta_app.model.tripDetailsPage.TripHeaderDebugData
import com.mbta.tid.mbta_app.model.tripDetailsPage.TripHeaderSpec
import com.mbta.tid.mbta_app.repositories.ErrorKey
import com.mbta.tid.mbta_app.repositories.Settings
import com.mbta.tid.mbta_app.routes.SheetRoutes
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.viewModel.ITripDetailsViewModel
import com.mbta.tid.mbta_app.viewModel.TripDetailsViewModel
import io.sentry.kotlin.multiplatform.Sentry
import org.koin.compose.koinInject

@Composable
fun TripDetailsView(
    tripFilter: TripDetailsPageFilter?,
    allAlerts: AlertsStreamDataResponse?,
    onOpenAlertDetails: (Alert) -> Unit,
    openSheetRoute: (SheetRoutes) -> Unit,
    openModal: (ModalRoutes) -> Unit,
    now: EasternTimeInstant,
    routeAccents: TripRouteAccents,
    isTripDetailsPage: Boolean,
    modifier: Modifier = Modifier,
    tripDetailsVM: ITripDetailsViewModel = koinInject(),
    analytics: Analytics = koinInject(),
) {
    val globalResponse: GlobalResponse? =
        getGlobalData(ErrorKey(setOf(SheetRoutes.TripDetails::class), "TripDetailsView"))
    val state by tripDetailsVM.models.collectAsState()
    val tripData: TripData? = state.tripData
    val stopList = state.stopList
    val vehicle = tripData?.vehicle

    val tripDetailsContext: TripDetailsViewModel.Context =
        if (isTripDetailsPage) TripDetailsViewModel.Context.TripDetails
        else TripDetailsViewModel.Context.RouteStop

    LaunchedEffect(tripFilter) { tripDetailsVM.setFilters(tripFilter) }
    LaunchedEffect(allAlerts) { tripDetailsVM.setAlerts(allAlerts) }

    LaunchedEffect(Unit) {
        tripDetailsVM.setContext(tripDetailsContext)
        tripDetailsVM.setActive(active = true, wasSentToBackground = false)
    }

    LifecycleResumeEffect(Unit) {
        tripDetailsVM.setActive(active = true, wasSentToBackground = false)
        onPauseOrDispose { tripDetailsVM.setActive(active = false, wasSentToBackground = true) }
    }

    fun getParentFor(stopId: String?, globalResponse: GlobalResponse): Stop? {
        return stopId.let { globalResponse.getStop(stopId)?.resolveParent(globalResponse) }
    }

    fun onTapStop(stop: TripDetailsStopList.Entry) {
        val parentStationId =
            globalResponse?.getStop(stop.stop.id)?.resolveParent(globalResponse)?.id ?: stop.stop.id
        openSheetRoute(SheetRoutes.StopOverview(parentStationId))
        analytics.tappedDownstreamStop(
            routeId = tripData?.trip?.routeId,
            stopId = parentStationId,
            tripId = tripFilter?.tripId ?: "",
            connectingRouteId = null,
        )
    }

    val trip = tripData?.trip
    if (
        tripFilter != null &&
            tripData != null &&
            trip != null &&
            globalResponse != null &&
            stopList != null &&
            tripData.tripFilter == tripFilter &&
            stopList.trip.id == trip.id
    ) {
        val route =
            globalResponse.getRoute(trip.routeId)
                ?: run {
                    Sentry.captureMessage("Trip ${trip.id} on unknown route ${trip.routeId}")
                    return
                }
        val terminalStop = getParentFor(trip.stopIds?.firstOrNull(), globalResponse)
        val vehicleStop = vehicle?.let { getParentFor(it.stopId, globalResponse) }
        val tripId = tripFilter.tripId
        val headerSpec: TripHeaderSpec? =
            TripHeaderSpec.getSpec(tripId, stopList, terminalStop, vehicle, vehicleStop)

        val explainerType: ExplainerType? =
            when (headerSpec) {
                is TripHeaderSpec.Scheduled ->
                    if (route.type != RouteType.FERRY) {
                        ExplainerType.NoPrediction
                    } else {
                        null
                    }
                is TripHeaderSpec.FinishingAnotherTrip -> ExplainerType.FinishingAnotherTrip
                is TripHeaderSpec.NoVehicle -> ExplainerType.NoVehicle
                else -> null
            }
        val onHeaderTap: (() -> Unit)? =
            if (explainerType != null) {
                { openModal(ModalRoutes.Explainer(explainerType, TripRouteAccents(route))) }
            } else {
                null
            }

        val onFollowTrip: (() -> Unit) = {
            openSheetRoute(
                SheetRoutes.TripDetails(
                    TripDetailsPageFilter(
                        tripId,
                        tripData.tripFilter.vehicleId,
                        trip.routeId,
                        trip.directionId,
                        tripFilter.stopId,
                        tripData.tripFilter.stopSequence,
                    ),
                ),
            )
        }

        TripDetails(
            trip,
            headerSpec,
            tripData.vehicleOnOtherTrip,
            onHeaderTap,
            ::onTapStop,
            onFollowTrip,
            onOpenAlertDetails,
            route,
            tripFilter,
            stopList,
            now,
            globalResponse,
            isTripDetailsPage,
            openModal,
            modifier,
            debugData = TripHeaderDebugData.from(trip, tripFilter.vehicleId, vehicle, now),
        )
    } else if (tripData != null && trip == null && tripData.vehicle != null) {
        MissingTripCard(
            MissingTripCardType.NotAvailable,
            routeAccents,
            Modifier.padding(horizontal = 16.dp),
        )
    } else {
        val placeholderTripInfo = LoadingPlaceholders.tripDetailsInfo()
        val placeholderTripStops = placeholderTripInfo.stops
        val placeholderTripId = placeholderTripInfo.trip.id

        val placeholderHeaderSpec =
            TripHeaderSpec.getSpec(
                placeholderTripId,
                placeholderTripInfo.stops,
                null,
                placeholderTripInfo.vehicle,
                placeholderTripInfo.vehicleStop,
            )

        CompositionLocalProvider(IsLoadingSheetContents provides true) {
            Column(modifier = modifier.loading()) {
                TripDetails(
                    placeholderTripInfo.trip,
                    placeholderHeaderSpec,
                    false,
                    null,
                    onTapStop = {},
                    onFollowTrip = {},
                    onOpenAlertDetails = {},
                    placeholderTripInfo.route,
                    TripDetailsPageFilter("", "", Route.Id(""), 0, "", null),
                    placeholderTripStops,
                    now,
                    globalResponse
                        ?: GlobalResponse(ObjectCollectionBuilder("TripDetailsView.loading")),
                    isTripDetailsPage,
                    openModal = openModal,
                )
            }
        }
    }
}

@Composable
fun TripDetails(
    trip: Trip,
    headerSpec: TripHeaderSpec?,
    vehicleOnOtherTrip: Boolean,
    onHeaderTap: (() -> Unit)?,
    onTapStop: (TripDetailsStopList.Entry) -> Unit,
    onFollowTrip: (() -> Unit),
    onOpenAlertDetails: (Alert) -> Unit,
    route: Route,
    tripFilter: TripDetailsPageFilter,
    stopList: TripDetailsStopList,
    now: EasternTimeInstant,
    globalResponse: GlobalResponse,
    isTripDetailsPage: Boolean,
    openModal: (ModalRoutes) -> Unit,
    modifier: Modifier = Modifier,
    debugData: TripHeaderDebugData? = null,
) {
    val routeAccents = TripRouteAccents(route)

    Column(modifier) {
        // If the loaded trip's ID does not match the trip ID of the vehicle,
        // it means that the selected trip is complete
        if (isTripDetailsPage && vehicleOnOtherTrip) {
            MissingTripCard(MissingTripCardType.Complete, routeAccents)
        } else {
            val isTargeted =
                when (headerSpec) {
                    is TripHeaderSpec.Scheduled -> headerSpec.entry.stop
                    is TripHeaderSpec.VehicleOnTrip -> headerSpec.entry?.stop
                    else -> null
                }?.let { stop ->
                    stop.resolveParent(globalResponse).id == tripFilter.stopId
                } ?: false

            Column(Modifier.zIndex(1F)) {
                TripHeaderCard(
                    trip,
                    headerSpec,
                    isTargeted,
                    route,
                    routeAccents,
                    now,
                    onTap = onHeaderTap,
                    onFollowTrip = if (!isTripDetailsPage) onFollowTrip else null,
                    openModal = openModal,
                    debugData = debugData,
                )
            }
            Column(Modifier.offset(y = (-16).dp)) {
                TripStops(
                    tripFilter.stopId,
                    stopList,
                    tripFilter.stopSequence,
                    headerSpec,
                    now,
                    globalResponse,
                    onTapStop,
                    onOpenAlertDetails,
                    route,
                    routeAccents,
                    openModal,
                    showTransfers = SettingsCache.get(Settings.InSeatTransfers),
                )
            }
        }
    }
}
