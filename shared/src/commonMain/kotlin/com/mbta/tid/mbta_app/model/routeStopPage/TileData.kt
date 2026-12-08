package com.mbta.tid.mbta_app.model.routeStopPage

import com.mbta.tid.mbta_app.model.LeafFormat
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.TripDetailsFilter
import com.mbta.tid.mbta_app.model.TripInstantDisplay
import com.mbta.tid.mbta_app.model.UpcomingFormat
import com.mbta.tid.mbta_app.model.UpcomingTrip
import com.mbta.tid.mbta_app.utils.EasternTimeInstant

public data class TileData(
    val route: Route?,
    val headsign: String?,
    val formatted: UpcomingFormat,
    val upcoming: UpcomingTrip,
) {
    val id: String = upcoming.id

    public fun isSelected(tripFilter: TripDetailsFilter?): Boolean =
        upcoming.trip.id == tripFilter?.tripId &&
            tripFilter.stopSequence?.let { filterSequence ->
                upcoming.stopSequence?.let { it == filterSequence }
            } ?: true

    internal companion object {
        fun fromUpcoming(upcoming: UpcomingTrip, route: Route, now: EasternTimeInstant): TileData? {
            val formattedUpcomingTrip =
                upcoming.format(
                    now,
                    route,
                    context = TripInstantDisplay.Context.RouteStop,
                    lastTrip = false,
                )
            val formatted =
                if (formattedUpcomingTrip != null) {
                    UpcomingFormat.Some(trips = listOf(formattedUpcomingTrip), warningAlert = null)
                } else {
                    return null
                }

            return TileData(route, upcoming.trip.headsign, formatted, upcoming)
        }
    }
}

/**
 * The departure tiles on the route stop page, in the order they're shown: [predicted] tiles come
 * before the predictions not yet available tile (shown if [showPredictionsNotYetAvailable]), then
 * [trailing] tiles (the scheduled-only last trip of a subway branch), then a tile for each
 * [serviceGaps] branch, whose service has ended for the day or hasn't started yet. The
 * [initialServiceGap] is selected until another tile is tapped.
 */
public data class TileGroups(
    val predicted: List<TileData>,
    val showPredictionsNotYetAvailable: Boolean,
    val trailing: List<TileData>,
    val serviceGaps: List<LeafFormat.Branched.BranchRow>,
    val initialServiceGap: LeafFormat.Branched.BranchRow?,
)
