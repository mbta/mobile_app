package com.mbta.tid.mbta_app.android.tripDetails

import android.content.res.Resources
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.mbta.tid.mbta_app.android.ModalRoutes
import com.mbta.tid.mbta_app.android.MyApplicationTheme
import com.mbta.tid.mbta_app.android.R
import com.mbta.tid.mbta_app.android.component.DebugView
import com.mbta.tid.mbta_app.android.component.InfoCircle
import com.mbta.tid.mbta_app.android.component.LiveIcon
import com.mbta.tid.mbta_app.android.component.StickDiagram
import com.mbta.tid.mbta_app.android.component.StopDot
import com.mbta.tid.mbta_app.android.component.TightWrapText
import com.mbta.tid.mbta_app.android.component.TrackNumber
import com.mbta.tid.mbta_app.android.component.UpcomingTripView
import com.mbta.tid.mbta_app.android.component.UpcomingTripViewState
import com.mbta.tid.mbta_app.android.component.routeIcon
import com.mbta.tid.mbta_app.android.map.VehiclePuck
import com.mbta.tid.mbta_app.android.util.IsLoadingSheetContents
import com.mbta.tid.mbta_app.android.util.ReverseRow
import com.mbta.tid.mbta_app.android.util.TripRouteAccents
import com.mbta.tid.mbta_app.android.util.Typography
import com.mbta.tid.mbta_app.android.util.containsWrappableText
import com.mbta.tid.mbta_app.android.util.modifiers.DestinationPredictionBalance
import com.mbta.tid.mbta_app.android.util.modifiers.haloContainer
import com.mbta.tid.mbta_app.android.util.modifiers.loading
import com.mbta.tid.mbta_app.android.util.modifiers.placeholderIfLoading
import com.mbta.tid.mbta_app.android.util.trackChangeTapCallback
import com.mbta.tid.mbta_app.android.util.typeText
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.RouteBranchSegment
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.Stop
import com.mbta.tid.mbta_app.model.Trip
import com.mbta.tid.mbta_app.model.TripDetailsStopList
import com.mbta.tid.mbta_app.model.UpcomingFormat
import com.mbta.tid.mbta_app.model.Vehicle
import com.mbta.tid.mbta_app.model.tripDetailsPage.TripHeaderDebugData
import com.mbta.tid.mbta_app.model.tripDetailsPage.TripHeaderSpec
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.TestData
import kotlin.time.Duration.Companion.minutes

@Composable
private fun Modifier.infoClick(onTap: (() -> Unit)): Modifier =
    this.minimumInteractiveComponentSize()
        .clickable(
            onClickLabel = stringResource(R.string.display_more_information),
            onClick = onTap,
        )

@Composable
fun TripHeaderCard(
    trip: Trip,
    spec: TripHeaderSpec?,
    targeted: Boolean,
    route: Route,
    routeAccents: TripRouteAccents,
    now: EasternTimeInstant,
    modifier: Modifier = Modifier,
    onFollowTrip: (() -> Unit)? = null,
    onTap: (() -> Unit)? = null,
    openModal: (ModalRoutes) -> Unit = {},
    debugData: TripHeaderDebugData? = null,
) {
    val clickable = onTap != null

    val onTrackChangeTap =
        when (spec) {
            is TripHeaderSpec.Scheduled -> spec.entry
            is TripHeaderSpec.VehicleOnTrip -> spec.entry
            else -> null
        }?.trackChangeTapCallback(route, openModal)

    // Make the whole card clickable if an onTap callback is provided and there's no competing track
    // change tap handler. If both tap handlers exist, they have separate tap areas within the card.
    val cardModifier =
        modifier
            .then(
                if (clickable && onTrackChangeTap == null) Modifier.infoClick(onTap) else Modifier,
            )
            .haloContainer(2.dp)
            .semantics { isTraversalGroup = true }

    CompositionLocalProvider(LocalContentColor provides colorResource(R.color.text)) {
        val hasStickDiagram =
            spec is TripHeaderSpec.Scheduled || spec is TripHeaderSpec.VehicleOnTrip
        Box(
            Modifier.fillMaxWidth(),
            contentAlignment = Alignment.BottomStart,
        ) {
            Row(cardModifier) {
                Box {
                    Row(
                        Modifier.padding(horizontal = 14.dp).heightIn(min = 56.dp).semantics {
                            heading()
                            liveRegion = LiveRegionMode.Polite
                        },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (spec != null) {
                            TripMarker(spec, targeted, routeAccents)
                            Column(
                                Modifier.padding(vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val hasCarLevelCrowding =
                                    spec is TripHeaderSpec.VehicleOnTrip &&
                                        spec.vehicle.hasCarLevelCrowding &&
                                        !spec.atTerminal
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Description(
                                        spec,
                                        trip.id,
                                        targeted,
                                        routeAccents,
                                        onTrackChangeTap,
                                        DestinationPredictionBalance.destinationWidth(),
                                    )
                                    TripIndicator(
                                        spec,
                                        route,
                                        routeAccents,
                                        trip,
                                        now,
                                        onTap,
                                        onFollowTrip,
                                    )
                                }
                                if (hasCarLevelCrowding) {
                                    CarLevelCrowding(spec.vehicle.carriages.orEmpty(), routeAccents)
                                }
                                debugData?.let { TripHeaderDebugView(it) }
                            }
                        }
                    }
                    if (hasStickDiagram) {
                        Box(Modifier.matchParentSize().zIndex(-1f)) {
                            StickDiagram(
                                routeAccents.color,
                                listOf(
                                    RouteBranchSegment.StickConnection(
                                        fromStop = "",
                                        toStop = "",
                                        fromLane = RouteBranchSegment.Lane.Center,
                                        toLane = RouteBranchSegment.Lane.Center,
                                        fromVPos = RouteBranchSegment.VPos.Center,
                                        toVPos = RouteBranchSegment.VPos.Bottom,
                                    ),
                                ),
                                Modifier.padding(start = 12.dp).fillMaxHeight(),
                            )
                        }
                    }
                }
            }
            if (hasStickDiagram) {
                // Small 2x4 dp portion of route line over the outer card border
                StickDiagram(
                    routeAccents.color,
                    listOf(
                        RouteBranchSegment.StickConnection(
                            fromStop = "",
                            toStop = "",
                            fromLane = RouteBranchSegment.Lane.Center,
                            toLane = RouteBranchSegment.Lane.Center,
                            fromVPos = RouteBranchSegment.VPos.Top,
                            toVPos = RouteBranchSegment.VPos.Bottom,
                        ),
                    ),
                    Modifier.zIndex(1f).padding(start = 14.dp).height(2.dp),
                )
            }
        }
    }
}

@Composable
private fun CarLevelCrowding(carriages: List<Vehicle.Carriage>, routeAccents: TripRouteAccents) {
    val onlyHasNotAcceptingPassengers = carriages.all {
        it.occupancyStatus in
            setOf(
                Vehicle.OccupancyStatus.NoDataAvailable,
                Vehicle.OccupancyStatus.NotAcceptingPassengers,
            )
    }
    val heading = stringResource(R.string.crowding_diagram)
    ReverseRow(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {
            heading()
            contentDescription = heading
            isTraversalGroup = true
        },
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Image(
            painterResource(R.drawable.crowding_vehicle_front_icon),
            contentDescription = null,
            Modifier.height(18.dp).width(9.dp),
            colorFilter = ColorFilter.tint(routeAccents.color),
        )
        for ((index, carriage) in carriages.withIndex()) {
            val weebleIcon =
                when (carriage.occupancyStatus.crowdingLevel) {
                    Vehicle.CrowdingLevel.NotCrowded ->
                        painterResource(R.drawable.crowding_car_not_crowded)
                    Vehicle.CrowdingLevel.SomeCrowding ->
                        painterResource(R.drawable.crowding_car_some_crowding)
                    Vehicle.CrowdingLevel.Crowded ->
                        painterResource(R.drawable.crowding_car_crowded)
                    Vehicle.CrowdingLevel.NotAcceptingPassengers ->
                        painterResource(R.drawable.crowding_car_not_accepting_passengers)
                    null if onlyHasNotAcceptingPassengers -> null
                    null -> painterResource(R.drawable.crowding_car_unknown)
                }
            val color =
                when (carriage.occupancyStatus.crowdingLevel) {
                    Vehicle.CrowdingLevel.NotCrowded -> lerp(routeAccents.color, Color.White, 0.5f)
                    Vehicle.CrowdingLevel.SomeCrowding,
                    null -> routeAccents.color
                    Vehicle.CrowdingLevel.Crowded ->
                        routeAccents.color.run {
                            copy(red = red * red, green = green * green, blue = blue * blue)
                        }
                    Vehicle.CrowdingLevel.NotAcceptingPassengers ->
                        colorResource(R.color.deemphasized)
                }
            val contentDescription =
                if (
                    onlyHasNotAcceptingPassengers &&
                        carriage.occupancyStatus == Vehicle.OccupancyStatus.NoDataAvailable
                )
                    null
                else
                    stringResource(
                        R.string.crowding_car_description,
                        index + 1,
                        carriages.size,
                        crowdingText(carriage.occupancyStatus.crowdingLevel),
                    )
            Box(
                Modifier.weight(1f)
                    .height(18.dp)
                    .background(color, RoundedCornerShape(2.dp))
                    .semantics {
                        if (contentDescription != null) {
                            this.contentDescription = contentDescription
                            traversalIndex = index.toFloat()
                        }
                    },
                Alignment.Center,
            ) {
                if (weebleIcon != null) {
                    Image(
                        weebleIcon,
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(routeAccents.textColor),
                    )
                }
            }
        }
    }
}

@Composable
private fun VehicleCrowding(crowding: Vehicle.CrowdingLevel, modifier: Modifier = Modifier) {
    val crowdingImage =
        painterResource(
            when (crowding) {
                Vehicle.CrowdingLevel.Crowded -> R.drawable.crowding_bus_crowded
                Vehicle.CrowdingLevel.NotCrowded -> R.drawable.crowding_bus_not_crowded
                Vehicle.CrowdingLevel.SomeCrowding -> R.drawable.crowding_bus_some_crowding
                Vehicle.CrowdingLevel.NotAcceptingPassengers -> return
            },
        )

    Row(
        modifier.sizeIn(minHeight = 18.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Image(crowdingImage, null, Modifier.size(16.dp, 12.dp))
        Text(
            crowdingText(crowding),
            color = colorResource(R.color.text).copy(0.6f),
            style = Typography.footnote,
        )
    }
}

@Composable
private fun crowdingText(crowding: Vehicle.CrowdingLevel?) =
    stringResource(
        when (crowding) {
            Vehicle.CrowdingLevel.Crowded -> R.string.crowding_crowded
            Vehicle.CrowdingLevel.NotCrowded -> R.string.crowding_not_crowded
            Vehicle.CrowdingLevel.SomeCrowding -> R.string.crowding_some_crowding
            Vehicle.CrowdingLevel.NotAcceptingPassengers ->
                R.string.crowding_not_accepting_passengers
            null -> R.string.crowding_unknown
        },
    )

@Composable
private fun Description(
    spec: TripHeaderSpec,
    tripId: String,
    targeted: Boolean,
    routeAccents: TripRouteAccents,
    onTrackChangeTap: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        when (spec) {
            is TripHeaderSpec.FinishingAnotherTrip ->
                FinishingAnotherTripDescription(spec.vehicle, routeAccents)
            TripHeaderSpec.NoVehicle -> NoVehicleDescription()
            is TripHeaderSpec.Scheduled ->
                ScheduleDescription(spec.entry, targeted, routeAccents, onTrackChangeTap)
            is TripHeaderSpec.VehicleOnTrip ->
                VehicleDescription(spec, tripId, targeted, routeAccents, onTrackChangeTap)
        }
    }
}

@Composable
private fun FinishingAnotherTripDescription(vehicle: Vehicle, routeAccents: TripRouteAccents) {
    FlowRow {
        VehicleLabel(vehicle, routeAccents)
        Text(stringResource(R.string.finishing_another_trip), style = Typography.footnote)
    }
}

@Composable
private fun NoVehicleDescription() {
    Text(stringResource(R.string.location_not_available_yet), style = Typography.footnote)
}

@Composable
private fun ScheduleDescription(
    startTerminalEntry: TripDetailsStopList.Entry?,
    targeted: Boolean,
    routeAccents: TripRouteAccents,
    onTrackChangeTap: (() -> Unit)?,
) {
    val resources = LocalResources.current
    if (startTerminalEntry != null) {
        val stop = startTerminalEntry.stop
        Column(
            Modifier.then(
                onTrackChangeTap?.let {
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable { onTrackChangeTap() }
                } ?: Modifier,
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(
                Modifier.semantics {
                    contentDescription =
                        scheduleDescriptionAccessibilityText(
                            startTerminalEntry,
                            targeted,
                            routeAccents,
                            resources,
                        )
                },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TightWrapText(
                    stringResource(R.string.scheduled_to_depart),
                    style = Typography.footnote,
                )
                Text(stop.name, style = Typography.headlineBold)
            }
            startTerminalEntry.trackNumber?.let { if (targeted) TrackNumber(it) }
        }
    }
}

private fun scheduleDescriptionAccessibilityText(
    stopEntry: TripDetailsStopList.Entry,
    targeted: Boolean,
    routeAccents: TripRouteAccents,
    resources: Resources,
): String {
    return if (targeted) {
        resources.getString(
            R.string.scheduled_to_depart_selected_stop_accessibility_desc,
            routeAccents.type.typeText(resources, isOnly = true),
            stopEntry.stop.name,
        )
    } else {
        resources.getString(
            R.string.scheduled_to_depart_accessibility_desc,
            routeAccents.type.typeText(resources, isOnly = true),
            stopEntry.stop.name,
        )
    }
}

@Composable
private fun VehicleDescription(
    spec: TripHeaderSpec.VehicleOnTrip,
    tripId: String,
    targeted: Boolean,
    routeAccents: TripRouteAccents,
    onTrackChangeTap: (() -> Unit)?,
) {
    val resources = LocalResources.current
    if (spec.vehicle.tripId == tripId) {
        val stop = spec.stop
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(
                Modifier.then(onTrackChangeTap?.let { Modifier.clickable { it() } } ?: Modifier),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Column(
                    Modifier.clearAndSetSemantics {
                        contentDescription =
                            vehicleDescriptionAccessibilityText(
                                spec,
                                targeted,
                                routeAccents,
                                resources,
                            )
                    },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FlowRow() {
                        VehicleLabel(spec.vehicle, routeAccents)
                        VehicleStatusDescription(spec.vehicle.currentStatus, spec.atTerminal)
                    }
                    Text(
                        stop.name,
                        style = Typography.headlineBold,
                        modifier = Modifier.placeholderIfLoading(),
                    )
                }
                spec.entry?.trackNumber?.let { if (targeted) TrackNumber(it) }
            }
            if (!spec.atTerminal && !spec.vehicle.hasCarLevelCrowding) {
                val vehicleCrowdingLevel = spec.vehicle.occupancyStatus.crowdingLevel
                if (vehicleCrowdingLevel != null) VehicleCrowding(vehicleCrowdingLevel)
            }
        }
    }
}

@Composable
private fun VehicleLabel(vehicle: Vehicle, routeAccents: TripRouteAccents) {
    if (routeAccents.type == RouteType.FERRY) {
        vehicle.label?.let { label ->
            Row() {
                Text(
                    label,
                    modifier = Modifier.placeholderIfLoading(),
                    style = Typography.footnoteItalic,
                )
                Text(" • ", style = Typography.footnoteItalic)
            }
        }
    }
}

private fun vehicleDescriptionAccessibilityText(
    spec: TripHeaderSpec.VehicleOnTrip,
    targeted: Boolean,
    routeAccents: TripRouteAccents,
    resources: Resources,
): String {
    val stop = spec.stop
    return resources.getString(
        if (targeted) R.string.vehicle_desc_accessibility_desc_selected_stop
        else R.string.vehicle_desc_accessibility_desc,
        routeAccents.type.typeText(resources, isOnly = true),
        vehicleStatusString(resources, spec.vehicle.currentStatus, spec.atTerminal),
        stop.name,
    )
}

@Composable
private fun VehicleStatusDescription(vehicleStatus: Vehicle.CurrentStatus, atTerminal: Boolean) {
    val resources = LocalResources.current
    Text(
        vehicleStatusString(resources, vehicleStatus, atTerminal),
        style = Typography.footnote,
        modifier = Modifier.placeholderIfLoading(),
    )
}

private fun vehicleStatusString(
    resources: Resources,
    vehicleStatus: Vehicle.CurrentStatus,
    atTerminal: Boolean,
): String {
    return when (vehicleStatus) {
        Vehicle.CurrentStatus.IncomingAt -> resources.getString(R.string.approaching)
        Vehicle.CurrentStatus.InTransitTo -> resources.getString(R.string.next_stop)
        Vehicle.CurrentStatus.StoppedAt ->
            if (atTerminal) resources.getString(R.string.waiting_to_depart)
            else resources.getString(R.string.now_at)
    }
}

@Composable
private fun TripMarker(spec: TripHeaderSpec, targeted: Boolean, routeAccents: TripRouteAccents) {
    Box(
        Modifier.width(36.dp).clearAndSetSemantics { hideFromAccessibility() },
        contentAlignment = Alignment.Center,
    ) {
        when (spec) {
            is TripHeaderSpec.FinishingAnotherTrip,
            TripHeaderSpec.NoVehicle -> VehicleCircle(routeAccents)
            is TripHeaderSpec.Scheduled -> StopDot(routeAccents, targeted = targeted)
            is TripHeaderSpec.VehicleOnTrip ->
                VehiclePuck(spec.vehicle, spec.stop, targeted, routeAccents)
        }
    }
}

@Composable
private fun VehicleCircle(routeAccents: TripRouteAccents) {
    Box(Modifier.size(32.dp).background(routeAccents.color, CircleShape)) {
        val icon = routeIcon(routeAccents.type)
        Image(
            icon,
            null,
            Modifier.size(27.5.dp).align(Alignment.Center),
            colorFilter = ColorFilter.tint(routeAccents.textColor),
        )
    }
}

@Composable
private fun VehiclePuck(
    vehicle: Vehicle,
    stop: Stop,
    targeted: Boolean,
    routeAccents: TripRouteAccents,
) {
    Box(
        Modifier.clearAndSetSemantics { hideFromAccessibility() },
        contentAlignment = Alignment.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            VehiclePuck(
                vehicle.copy(bearing = 180.0),
                routeAccents,
                selected = false,
                onClick = null,
                enlargeIfDecorated = false,
            )
        }

        if (targeted && vehicle.currentStatus == Vehicle.CurrentStatus.StoppedAt) {
            Box(
                modifier =
                    Modifier.align(Alignment.Center)
                        .padding(bottom = 36.dp)
                        .testTag("stop_pin_indicator"),
            ) {
                Image(painterResource(R.drawable.stop_pin_indicator), null)
            }
        }
    }
}

@Composable
private fun RowScope.TripIndicator(
    spec: TripHeaderSpec,
    route: Route,
    routeAccents: TripRouteAccents,
    trip: Trip,
    now: EasternTimeInstant,
    onInfoClick: (() -> Unit)?,
    onFollowTrip: (() -> Unit)?,
) {
    val upcomingTripViewState = upcomingTripViewState(spec, route, trip, now)
    Column(
        DestinationPredictionBalance.predictionWidth(
            upcomingTripViewState?.containsWrappableText() ?: false,
        ),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.End,
    ) {
        when (spec) {
            // For these two cases, if an info callback is provided, we show the icon, but don't add
            // a clickable modifier, since the entire card is already made clickable
            is TripHeaderSpec.FinishingAnotherTrip,
            TripHeaderSpec.NoVehicle -> if (onInfoClick != null) InfoCircle()
            is TripHeaderSpec.VehicleOnTrip ->
                if (onFollowTrip != null) FollowButton(routeAccents, onFollowTrip)
                else LiveIndicator()
            else -> {}
        }

        if (upcomingTripViewState != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                when (spec) {
                    is TripHeaderSpec.Scheduled ->
                        onInfoClick?.let { InfoCircle(Modifier.infoClick(it)) }
                    else -> {}
                }
                UpcomingTripView(
                    upcomingTripViewState,
                    routeType = routeAccents.type,
                    hideRealtimeIndicators = true,
                )
            }
        }
    }
}

@Composable
private fun FollowButton(routeAccents: TripRouteAccents, onClick: () -> Unit) {
    Column(
        Modifier.sizeIn(minHeight = 36.dp, minWidth = 97.dp)
            .haloContainer(2.dp, backgroundColor = routeAccents.color, borderRadius = 88.dp)
            .clickable(onClickLabel = null, role = Role.Button, onClick = onClick),
        Arrangement.Center,
        Alignment.CenterHorizontally,
    ) {
        CompositionLocalProvider(LocalContentColor provides routeAccents.textColor) {
            Row(
                Modifier.padding(start = 12.dp, top = 10.dp, end = 16.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LiveIcon(size = 12.dp)
                Text(
                    stringResource(R.string.follow),
                    softWrap = false,
                    maxLines = 1,
                    style = Typography.callout,
                )
            }
        }
    }
}

@Composable
private fun LiveIndicator() {
    val desc = stringResource(R.string.real_time_arrivals_updating_live)
    Row(
        Modifier.alpha(0.6f).clearAndSetSemantics { contentDescription = desc },
        Arrangement.spacedBy(4.dp),
        Alignment.Bottom,
    ) {
        LiveIcon()
        Text(
            stringResource(R.string.live),
            style = Typography.footnote,
            modifier = Modifier.placeholderIfLoading(),
        )
    }
}

@Composable
private fun TripHeaderDebugView(debugData: TripHeaderDebugData) {
    DebugView(
        content = {
            debugData.lines.forEach { Text(it) }
        },
    )
}

private fun upcomingTripViewState(
    spec: TripHeaderSpec,
    route: Route,
    trip: Trip,
    now: EasternTimeInstant,
): UpcomingTripViewState? {
    val entry =
        when (spec) {
            is TripHeaderSpec.VehicleOnTrip -> if (spec.atTerminal) spec.entry else null
            is TripHeaderSpec.Scheduled -> spec.entry
            else -> null
        }
    if (entry == null) return null
    return when (val formatted = entry.format(trip, now, route)) {
        is UpcomingFormat.Some ->
            UpcomingTripViewState.Some(formatted.trips.singleOrNull()?.format ?: return null)
        else -> null
    }
}

@Preview
@Composable
private fun TripHeaderCardPreview() {
    val objects = ObjectCollectionBuilder("TripHeaderCardPreview")
    val red = objects.route {
        id = "Red"
        longName = "Red Line"
        color = "DA291C"
        type = RouteType.HEAVY_RAIL
        textColor = "FFFFFF"
    }
    val bus = objects.route {
        id = "66"
        shortName = "66"
        color = "FFC72C"
        type = RouteType.BUS
        textColor = "000000"
    }
    val ferry = objects.route {
        id = "ferry"
        longName = "Charlestown Ferry"
        color = "008EAA"
        type = RouteType.FERRY
        textColor = "FFFFFF"
    }
    val commuter = objects.route {
        id = "commuter"
        longName = "Framingham/Worcester Line"
        color = "80276C"
        type = RouteType.COMMUTER_RAIL
        textColor = "FFFFFF"
    }
    val trip = objects.trip {
        id = "1234"
        headsign = "Alewife"
    }
    val vehicle = objects.vehicle {
        id = "y1234"
        currentStatus = Vehicle.CurrentStatus.StoppedAt
        currentStopSequence = 30
        directionId = 1
        routeId = "66"
        stopId = "place-davis"
        tripId = trip.id
        decoration = Vehicle.Decoration.Pride
    }
    val davis = objects.stop { name = "Davis" }
    val cityPoint = objects.stop {
        name = "City Point Bus Terminal"
        vehicleType = RouteType.BUS
    }

    val rlEntry =
        TripDetailsStopList.Entry(
            davis,
            0,
            null,
            null,
            objects.prediction { departureTime = EasternTimeInstant.now().plus(5.minutes) },
            vehicle = null,
            routes = listOf(red),
        )
    val busEntry =
        TripDetailsStopList.Entry(
            cityPoint,
            0,
            null,
            objects.schedule { departureTime = EasternTimeInstant.now().plus(5.minutes) },
            null,
            vehicle = null,
            routes = listOf(bus),
        )

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MyApplicationTheme {
            TripHeaderCard(
                trip = trip,
                spec = TripHeaderSpec.VehicleOnTrip(vehicle, davis, rlEntry, true),
                targeted = true,
                route = red,
                routeAccents = TripRouteAccents(red),
                now = EasternTimeInstant.now(),
            )

            TripHeaderCard(
                trip = trip,
                spec = TripHeaderSpec.VehicleOnTrip(vehicle, davis, rlEntry, true),
                targeted = true,
                route = red,
                routeAccents = TripRouteAccents(red),
                now = EasternTimeInstant.now(),
                onFollowTrip = {},
            )

            TripHeaderCard(
                trip = trip,
                spec = TripHeaderSpec.Scheduled(cityPoint, busEntry),
                targeted = true,
                route = red,
                routeAccents = TripRouteAccents(bus),
                onTap = {},
                now = EasternTimeInstant.now(),
            )

            TripHeaderCard(
                trip = trip,
                spec = TripHeaderSpec.FinishingAnotherTrip(vehicle),
                targeted = false,
                route = red,
                routeAccents = TripRouteAccents(commuter),
                onTap = {},
                now = EasternTimeInstant.now(),
            )

            TripHeaderCard(
                trip = trip,
                spec = TripHeaderSpec.NoVehicle,
                targeted = false,
                route = red,
                routeAccents = TripRouteAccents(ferry),
                onTap = {},
                now = EasternTimeInstant.now(),
            )

            CompositionLocalProvider(IsLoadingSheetContents provides true) {
                Column(modifier = Modifier.loading()) {
                    TripHeaderCard(
                        trip = trip,
                        spec = TripHeaderSpec.VehicleOnTrip(vehicle, davis, rlEntry, false),
                        targeted = false,
                        route = red,
                        routeAccents = TripRouteAccents.default,
                        now = EasternTimeInstant.now(),
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun CarLevelCrowdingPreview() {
    val objects = TestData.clone("CarLevelCrowdingPreview")
    val ol = objects.getRoute("Orange")
    val rl = objects.getRoute("Red")
    val bl = objects.route {
        color = "003DA5"
        textColor = "FFFFFF"
    }
    val olTrip = objects.trip { routeId = ol.id.idText }
    val rlTrip = objects.trip { routeId = rl.id.idText }
    val blTrip = objects.trip { routeId = bl.id.idText }
    val backBay = objects.getStop("place-bbsta")
    val kendallMIT = objects.getStop("place-knncl")
    val orientHeights = objects.stop { name = "Orient Heights" }
    val olVehicle = objects.vehicle {
        carriage { occupancyStatus = Vehicle.OccupancyStatus.ManySeatsAvailable }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.FewSeatsAvailable }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.StandingRoomOnly }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.FewSeatsAvailable }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.FewSeatsAvailable }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.ManySeatsAvailable }
        currentStatus = Vehicle.CurrentStatus.IncomingAt
        stopId = backBay.id
        tripId = olTrip.id
    }
    val rlVehicle = objects.vehicle {
        carriage { occupancyStatus = Vehicle.OccupancyStatus.ManySeatsAvailable }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.FewSeatsAvailable }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.StandingRoomOnly }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.NoDataAvailable }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.ManySeatsAvailable }
        currentStatus = Vehicle.CurrentStatus.IncomingAt
        stopId = kendallMIT.id
        tripId = rlTrip.id
    }
    val rlVehicleNoPassengers = objects.vehicle {
        carriage { occupancyStatus = Vehicle.OccupancyStatus.ManySeatsAvailable }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.FewSeatsAvailable }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.StandingRoomOnly }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.FewSeatsAvailable }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.NotAcceptingPassengers }
        carriage { occupancyStatus = Vehicle.OccupancyStatus.FewSeatsAvailable }
        currentStatus = Vehicle.CurrentStatus.IncomingAt
        stopId = kendallMIT.id
        tripId = rlTrip.id
    }
    val blVehicle = objects.vehicle {
        carriage {}
        carriage {}
        carriage {}
        carriage {}
        carriage { occupancyStatus = Vehicle.OccupancyStatus.NotAcceptingPassengers }
        carriage {}
        currentStatus = Vehicle.CurrentStatus.IncomingAt
        stopId = orientHeights.id
        tripId = blTrip.id
    }

    val olEntry =
        TripDetailsStopList.Entry(
            backBay,
            0,
            null,
            null,
            objects.prediction { departureTime = EasternTimeInstant.now().plus(3.minutes) },
            vehicle = olVehicle,
            routes = listOf(ol),
        )
    val rlEntry =
        TripDetailsStopList.Entry(
            kendallMIT,
            0,
            null,
            null,
            objects.prediction { departureTime = EasternTimeInstant.now().plus(3.minutes) },
            vehicle = rlVehicle,
            routes = listOf(rl),
        )
    val blEntry =
        TripDetailsStopList.Entry(
            orientHeights,
            0,
            null,
            null,
            objects.prediction { departureTime = EasternTimeInstant.now().plus(3.minutes) },
            vehicle = blVehicle,
            routes = listOf(bl),
        )

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MyApplicationTheme {
            TripHeaderCard(
                trip = olTrip,
                spec = TripHeaderSpec.VehicleOnTrip(olVehicle, backBay, olEntry, false),
                targeted = false,
                route = ol,
                routeAccents = TripRouteAccents(ol),
                now = EasternTimeInstant.now(),
                onFollowTrip = {},
            )

            TripHeaderCard(
                trip = rlTrip,
                spec = TripHeaderSpec.VehicleOnTrip(rlVehicle, kendallMIT, rlEntry, false),
                targeted = false,
                route = rl,
                routeAccents = TripRouteAccents(rl),
                now = EasternTimeInstant.now(),
                onFollowTrip = {},
            )

            TripHeaderCard(
                trip = rlTrip,
                spec =
                    TripHeaderSpec.VehicleOnTrip(rlVehicleNoPassengers, kendallMIT, rlEntry, false),
                targeted = false,
                route = rl,
                routeAccents = TripRouteAccents(rl),
                now = EasternTimeInstant.now(),
                onFollowTrip = {},
            )

            TripHeaderCard(
                trip = blTrip,
                spec = TripHeaderSpec.VehicleOnTrip(blVehicle, orientHeights, blEntry, false),
                targeted = false,
                route = bl,
                routeAccents = TripRouteAccents(bl),
                now = EasternTimeInstant.now(),
                onFollowTrip = {},
            )
        }
    }
}
