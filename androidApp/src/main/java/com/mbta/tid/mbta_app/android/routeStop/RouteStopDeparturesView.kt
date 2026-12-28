package com.mbta.tid.mbta_app.android.routeStop

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mbta.tid.mbta_app.analytics.Analytics
import com.mbta.tid.mbta_app.android.ModalRoutes
import com.mbta.tid.mbta_app.android.R
import com.mbta.tid.mbta_app.android.component.AlertListContainer
import com.mbta.tid.mbta_app.android.component.NotAccessibleCard
import com.mbta.tid.mbta_app.android.component.routeSlashIcon
import com.mbta.tid.mbta_app.android.state.getGlobalData
import com.mbta.tid.mbta_app.android.tripDetails.TripDetailsView
import com.mbta.tid.mbta_app.android.util.SettingsCache
import com.mbta.tid.mbta_app.android.util.TripRouteAccents
import com.mbta.tid.mbta_app.model.Alert
import com.mbta.tid.mbta_app.model.AlertCardSpec
import com.mbta.tid.mbta_app.model.Direction
import com.mbta.tid.mbta_app.model.DisplayAlert
import com.mbta.tid.mbta_app.model.DisplayAlerts
import com.mbta.tid.mbta_app.model.LeafFormat
import com.mbta.tid.mbta_app.model.Line
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.Matcher
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.Stop
import com.mbta.tid.mbta_app.model.TileFilter
import com.mbta.tid.mbta_app.model.TripDetailsFilter
import com.mbta.tid.mbta_app.model.TripDetailsPageFilter
import com.mbta.tid.mbta_app.model.UpcomingFormat
import com.mbta.tid.mbta_app.model.response.AlertsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.ApiResult
import com.mbta.tid.mbta_app.model.response.NextScheduleResponse
import com.mbta.tid.mbta_app.model.response.isStopBlocklisted
import com.mbta.tid.mbta_app.model.routeStopPage.TileData
import com.mbta.tid.mbta_app.model.routeStopPage.TileGroups
import com.mbta.tid.mbta_app.repositories.ErrorKey
import com.mbta.tid.mbta_app.repositories.ISchedulesRepository
import com.mbta.tid.mbta_app.repositories.Settings
import com.mbta.tid.mbta_app.routes.SheetRoutes
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private const val PREDICTIONS_NOT_YET_AVAILABLE_TILE_ID = "_predictionsNotYetAvailable"

/**
 * A selected tile that shows an informational card instead of trip details. At most one tile is
 * selected at a time, so selecting one of these clears the trip selection and vice versa.
 */
private sealed interface InfoTileSelection {
    data object PredictionsNotYetAvailable : InfoTileSelection

    data class ServiceGap(val branch: LeafFormat.Branched.BranchRow) : InfoTileSelection
}

@Composable
fun RouteStopDeparturesView(
    stopId: String,
    routeStopFilter: RouteStopFilter,
    tileFilter: TileFilter?,
    leaf: RouteCardData.Leaf,
    selectedDirection: Direction,
    allAlerts: AlertsStreamDataResponse?,
    now: EasternTimeInstant,
    updateTripFilter: (TripDetailsFilter?) -> Unit,
    tileScrollState: ScrollState,
    isFavorite: Boolean,
    openModal: (ModalRoutes) -> Unit,
    openSheetRoute: (SheetRoutes) -> Unit,
    analytics: Analytics = koinInject(),
) {
    val tripFilter = tileFilter as? TripDetailsFilter
    val predictionsNotYetAvailable = tileFilter == TileFilter.PredictionsNotYetAvailable
    val global =
        getGlobalData(
            ErrorKey(setOf(SheetRoutes.RouteStop::class), "RouteStopDeparturesView"),
        )
    val leafFormat = remember(leaf, now, global) { leaf.format(now, global) }
    val tileData = leafFormat.tileData(selectedDirection.destination)
    val noPredictionsStatus = leafFormat.noPredictionsStatus()
    val isAllServiceDisrupted = leafFormat.isAllServiceDisrupted
    val tileGroups =
        remember(leaf, leafFormat, selectedDirection) {
            leaf.groupTiles(leafFormat, selectedDirection.destination)
        }
    var tappedInfoTile: InfoTileSelection? by
        remember(routeStopFilter, predictionsNotYetAvailable) {
            mutableStateOf(
                if (predictionsNotYetAvailable) InfoTileSelection.PredictionsNotYetAvailable
                else null,
            )
        }
    val selectedInfoTile =
        when (val selection = tappedInfoTile) {
            InfoTileSelection.PredictionsNotYetAvailable ->
                selection.takeIf { tileGroups.showPredictionsNotYetAvailable }
            is InfoTileSelection.ServiceGap ->
                selection.takeIf { it.branch in tileGroups.serviceGaps }
            null -> tileGroups.initialServiceGap?.let { InfoTileSelection.ServiceGap(it) }
        }

    val lineOrRoute = leaf.lineOrRoute
    val stop = leaf.stop

    val showStationAccessibility =
        SettingsCache.get(Settings.StationAccessibility) && !global.isStopBlocklisted(stopId)
    val showParking = SettingsCache.get(Settings.ParkingAlerts) && !global.isStopBlocklisted(stopId)

    val selectedTrip = tripFilter?.let { filter ->
        leaf.upcomingTrips.firstOrNull { it.trip.id == filter.tripId }
    }

    val downstreamAlerts =
        if (tripFilter == null && leaf.upcomingTrips.isNotEmpty()) {
            // the auto-applied trip filter hasn't been set yet. Don't show any downstream alerts
            // until we know which trip is selected
            emptyList()
        } else {
            leaf.alertsDownstream(
                selectedTrip?.routeId ?: (lineOrRoute as? LineOrRoute.Route)?.id,
                tripFilter?.tripId,
            )
        }

    val displayAlerts =
        DisplayAlerts.forAlertsAtStop(
            leaf.alertsHere(tripFilter?.tripId),
            downstreamAlerts,
            showStationAccessibility,
            showParking,
            now,
        )

    val selectedTripIsCancelled = selectedTrip?.isCancelled == true

    val routeAccents = TripRouteAccents(lineOrRoute.sortRoute)

    // keys are tile IDs
    val bringIntoViewRequesters = remember { mutableStateMapOf<String, BringIntoViewRequester>() }

    fun openAlertDetails(alert: Alert, spec: AlertCardSpec) {
        val lineId: Line.Id?
        val routeIds: List<Route.Id>

        when (lineOrRoute) {
            is LineOrRoute.Line -> {
                lineId = lineOrRoute.id
                routeIds =
                    lineOrRoute.routes
                        .map { it.id }
                        .toSet()
                        .intersect(alert.informedEntity.mapNotNull { it.route }.toSet())
                        .toList()
            }
            is LineOrRoute.Route -> {
                lineId = null
                routeIds = listOf(lineOrRoute.id)
            }
        }

        openModal(
            ModalRoutes.AlertDetails(
                alertId = alert.id,
                lineId =
                    if (spec in setOf(AlertCardSpec.Elevator, AlertCardSpec.Parking)) null
                    else lineId,
                routeIds =
                    if (spec in setOf(AlertCardSpec.Elevator, AlertCardSpec.Parking)) null
                    else routeIds,
                stopId = stop.id,
            ),
        )
    }

    LaunchedEffect(tripFilter, selectedInfoTile) {
        val selectedTileId =
            when (selectedInfoTile) {
                InfoTileSelection.PredictionsNotYetAvailable ->
                    PREDICTIONS_NOT_YET_AVAILABLE_TILE_ID
                is InfoTileSelection.ServiceGap -> null
                null -> tileData.firstOrNull { it.isSelected(tripFilter) }?.id
            }
        if (selectedTileId != null) {
            bringIntoViewRequesters[selectedTileId]?.bringIntoView()
        }
    }

    @Composable
    fun AlertCard(displayAlert: DisplayAlert, modifier: Modifier) {
        val spec = displayAlert.cardSpec(now, isAllServiceDisrupted, tripFilter?.tripId)
        val summaryEntity =
            displayAlert.alert.summary(
                Matcher.AnyOf(lineOrRoute.allRoutes.map { it.id }),
                Matcher.Data(stopId),
                Matcher.Data(selectedDirection.id),
                if (tripFilter?.tripId != null) Matcher.Data(tripFilter.tripId)
                else Matcher.Wildcard(),
            )

        com.mbta.tid.mbta_app.android.component.AlertCard(
            displayAlert.alert,
            summaryEntity,
            spec,
            routeAccents,
            onViewDetails = { openAlertDetails(displayAlert.alert, spec) },
            modifier,
        )
    }

    @Composable
    fun InfoCard(
        detailString: String,
        headerString: String,
        iconPainter: Painter,
        iconModifier: Modifier,
    ) {
        Box(modifier = Modifier.padding(horizontal = 10.dp)) {
            RouteStopIconCard(
                routeAccents.color,
                details = { Text(detailString) },
                header = { modifier -> Text(headerString, modifier = modifier) },
                icon = { modifier ->
                    Icon(
                        painter = iconPainter,
                        contentDescription = null,
                        modifier = modifier.then(iconModifier),
                    )
                },
            )
        }
    }

    @Composable
    fun NoTripCard(
        status: UpcomingFormat.NoTripsFormat,
        directionLabel: String,
        scheduleLineOrRoute: LineOrRoute,
    ) {
        Box(modifier = Modifier.padding(horizontal = 10.dp).padding(bottom = 12.dp)) {
            val schedulesRepository: ISchedulesRepository = koinInject()
            var nextScheduleResponse: NextScheduleResponse? by remember { mutableStateOf(null) }
            LaunchedEffect(status, selectedDirection, scheduleLineOrRoute) {
                nextScheduleResponse =
                    if (
                        status == UpcomingFormat.NoTripsFormat.NoSchedulesToday ||
                            status == UpcomingFormat.NoTripsFormat.ServiceEndedToday
                    ) {
                        val response =
                            schedulesRepository.getNextSchedule(
                                scheduleLineOrRoute,
                                stopId,
                                selectedDirection.id,
                                now,
                            )
                        (response as? ApiResult.Ok)?.data
                    } else null
            }

            RouteStopNoTripCard(
                status = status,
                accentColor = routeAccents.color,
                directionLabel = directionLabel,
                routeType = routeAccents.type,
                now = now,
                nextScheduleResponse = nextScheduleResponse,
            )
        }
    }

    Column(Modifier.navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (
            !isAllServiceDisrupted && (tileData.isNotEmpty() || tileGroups.serviceGaps.isNotEmpty())
        ) {
            DepartureTiles(
                tripFilter = tripFilter,
                lineOrRoute = lineOrRoute,
                stop = stop,
                tileGroups = tileGroups,
                alerts = downstreamAlerts,
                updateTripFilter = {
                    tappedInfoTile = null
                    updateTripFilter(it)
                },
                isFavorite = isFavorite,
                analytics = analytics,
                bringIntoViewRequesters = bringIntoViewRequesters,
                scrollState = tileScrollState,
                selectedInfoTile = selectedInfoTile,
                selectInfoTile = { tappedInfoTile = it },
            )
        }

        if (
            displayAlerts.allAlerts.isNotEmpty() ||
                (showStationAccessibility && !stop.isWheelchairAccessible)
        ) {
            Column(
                Modifier.padding(horizontal = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // for alerts here and downstream, if the alertSummaries are still loading, skip the
                // alert completely, so the header doesn’t flicker before the summary loads

                AlertListContainer(
                    highPriority =
                        displayAlerts.highPriority.map {
                            { modifier -> AlertCard(it, modifier = modifier) }
                        },
                    if (showStationAccessibility && !stop.isWheelchairAccessible) {
                        { modifier: Modifier -> NotAccessibleCard(modifier) }
                    } else {
                        null
                    },
                    displayAlerts.lowPriority.map {
                        { modifier -> AlertCard(it, modifier = modifier) }
                    },
                )
            }
        }

        if (
            isAllServiceDisrupted ||
                displayAlerts.hasTakeover(now, isAllServiceDisrupted, tripFilter?.tripId)
        ) {
            Box {}
        } else if (selectedInfoTile is InfoTileSelection.ServiceGap) {
            val branch = selectedInfoTile.branch
            NoTripCard(
                (branch.format as? UpcomingFormat.NoTrips)?.noTripsFormat
                    ?: UpcomingFormat.NoTripsFormat.ServiceEndedToday,
                directionLabel = branch.headsign,
                branch.route?.let { LineOrRoute.Route(it) } ?: lineOrRoute,
            )
        } else if (noPredictionsStatus != null) {
            NoTripCard(
                noPredictionsStatus,
                directionLabel = selectedDirection.destination ?: selectedDirection.name ?: "",
                lineOrRoute,
            )
        } else if (selectedInfoTile == InfoTileSelection.PredictionsNotYetAvailable) {
            InfoCard(
                stringResource(R.string.predictions_not_available_yet_details),
                stringResource(R.string.predictions_not_available_yet),
                painterResource(R.drawable.live_data_slash),
                Modifier.size(48.dp).padding(3.dp),
            )
        } else if (selectedTripIsCancelled) {
            InfoCard(
                stringResource(R.string.trip_cancelled_details),
                stringResource(R.string.trip_cancelled),
                routeSlashIcon(routeType = routeAccents.type),
                Modifier.testTag("route_slash_icon"),
            )
        } else {
            val tripDetailsPageFilter =
                remember(stopId, routeStopFilter, tripFilter) {
                    tripFilter?.let { TripDetailsPageFilter(stopId, routeStopFilter, it) }
                }
            TripDetailsView(
                tripFilter = tripDetailsPageFilter,
                allAlerts = allAlerts,
                onOpenAlertDetails = { openAlertDetails(it, AlertCardSpec.Downstream) },
                openSheetRoute = openSheetRoute,
                openModal = openModal,
                now = now,
                routeAccents = routeAccents,
                isTripDetailsPage = false,
                modifier = Modifier.padding(horizontal = 10.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DepartureTiles(
    tripFilter: TripDetailsFilter?,
    lineOrRoute: LineOrRoute,
    stop: Stop,
    tileGroups: TileGroups,
    alerts: List<Alert>,
    updateTripFilter: (TripDetailsFilter?) -> Unit,
    isFavorite: Boolean,
    analytics: Analytics,
    bringIntoViewRequesters: MutableMap<String, BringIntoViewRequester>,
    scrollState: ScrollState,
    selectedInfoTile: InfoTileSelection?,
    selectInfoTile: (InfoTileSelection) -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    Row(
        Modifier.horizontalScroll(scrollState)
            .padding(horizontal = 10.dp)
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        @Composable
        fun Tile(tileData: TileData, isLastTrip: Boolean = false) {
            val bringIntoViewRequester =
                bringIntoViewRequesters.getOrPut(tileData.id, ::BringIntoViewRequester)
            DepartureTile(
                data = tileData,
                onTap = {
                    val upcoming = tileData.upcoming
                    updateTripFilter(
                        TripDetailsFilter(
                            tripId = upcoming.trip.id,
                            vehicleId = upcoming.prediction?.vehicleId,
                            stopSequence = upcoming.stopSequence,
                            selectionLock = false,
                            isLastTrip = isLastTrip,
                        ),
                    )
                    analytics.tappedDeparture(
                        routeId = lineOrRoute.id,
                        stopId = stop.id,
                        pinned = isFavorite,
                        alert = alerts.isNotEmpty(),
                        routeType = lineOrRoute.sortRoute.type,
                        noTrips = null,
                    )
                    coroutineScope.launch { bringIntoViewRequester.bringIntoView() }
                },
                modifier = Modifier.bringIntoViewRequester(bringIntoViewRequester),
                showRoutePill = lineOrRoute is LineOrRoute.Line,
                showHeadsign = true,
                isSelected = selectedInfoTile == null && tileData.isSelected(tripFilter),
            )
        }
        for (tileData in tileGroups.predicted) Tile(tileData)
        if (tileGroups.showPredictionsNotYetAvailable) {
            PredictionsNotYetAvailableTile(
                onTap = { selectInfoTile(InfoTileSelection.PredictionsNotYetAvailable) },
                isSelected = selectedInfoTile == InfoTileSelection.PredictionsNotYetAvailable,
                modifier =
                    Modifier.bringIntoViewRequester(
                        bringIntoViewRequesters.getOrPut(
                            PREDICTIONS_NOT_YET_AVAILABLE_TILE_ID,
                            ::BringIntoViewRequester,
                        ),
                    ),
            )
        }
        for (tileData in tileGroups.trailing) Tile(tileData, isLastTrip = true)
        for (branch in tileGroups.serviceGaps) {
            val selection = InfoTileSelection.ServiceGap(branch)
            ServiceGapTile(
                branch,
                onTap = { selectInfoTile(selection) },
                isSelected = selectedInfoTile == selection,
            )
        }
    }
}
