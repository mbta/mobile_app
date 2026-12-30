package com.mbta.tid.mbta_app.model.stopOverviewPage

import com.mbta.tid.mbta_app.model.Direction
import com.mbta.tid.mbta_app.model.LeafFormat
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteStopDirection
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.RouteStopPageFilters
import com.mbta.tid.mbta_app.model.Stop
import com.mbta.tid.mbta_app.model.TripDetailsFilter
import com.mbta.tid.mbta_app.model.UpcomingFormat
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.withFormat
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlin.uuid.Uuid

/** All departures for all routes at a stop, in a single time-ordered list. */
public data class TimeOrderedDepartures(
    val departures: List<Departure>,
    /** Route + direction combinations at this stop with nothing to show in [departures]. */
    val predictionsUnavailable: List<NoDepartures>,
    val noDepartures: List<NoDepartures>,
    /** Every route serving this stop, for the filter pills, with favorites sorted first. */
    val filterOptions: List<FilterOption>,
    val selectedRouteIds: Set<LineOrRoute.Id>,
) {
    public data class Departure(
        val lineOrRoute: LineOrRoute,
        /** The specific route for this trip, which may be a branch of [lineOrRoute]. */
        val route: Route,
        val stop: Stop,
        val direction: Direction,
        val headsign: String,
        val formatted: UpcomingFormat.Some.FormattedTrip,
        val warningAlert: UpcomingFormat.WarningAlert?,
        val showLaterPredictionsUnavailable: Boolean = false,
    ) {
        val id: String = "${stop.id}-${formatted.id}"

        val routeStopPageFilters: RouteStopPageFilters
            get() =
                RouteStopPageFilters(
                    stop.id,
                    RouteStopFilter(lineOrRoute.id, direction.id),
                    TripDetailsFilter(
                        formatted.trip.trip.id,
                        formatted.trip.vehicle?.id,
                        formatted.trip.stopSequence,
                    ),
                )
    }

    public data class NoDepartures(
        val lineOrRoute: LineOrRoute,
        val headsign: String,
        val stop: Stop,
        val direction: Direction,
        /** Either a [UpcomingFormat.NoTrips] or [UpcomingFormat.Disruption] explaining why. */
        val format: LeafFormat,
    ) {
        val id: String = "${stop.id}-${lineOrRoute.id}-${direction.id}-${Uuid.random()}"
    }

    public data class FilterOption(val lineOrRoute: LineOrRoute, val isFavorite: Boolean)

    public companion object {
        private val LeafFormat.warningAlert: UpcomingFormat.WarningAlert?
            get() =
                when (this) {
                    is LeafFormat.Single -> format.warningAlert
                    is LeafFormat.Branched -> warningAlert
                }

        /**
         * @param selectedRouteIds the routes selected in the filter pills; empty means show all.
         * @param favorites routes with a favorite at this stop are sorted to the front of
         *   [filterOptions].
         */
        public fun build(
            routeCards: List<RouteCardData>,
            selectedRouteIds: Set<LineOrRoute.Id>,
            favorites: Set<RouteStopDirection>,
            globalData: GlobalResponse?,
            now: EasternTimeInstant,
        ): TimeOrderedDepartures {
            val filterOptions =
                routeCards
                    .map { card ->
                        FilterOption(
                            card.lineOrRoute,
                            isFavorite = card.routeStopDirections.any { it in favorites },
                        )
                    }
                    .sortedByDescending { it.isFavorite }

            // Ignore any selections for routes which don't serve this stop
            val activeSelection =
                selectedRouteIds.intersect(filterOptions.map { it.lineOrRoute.id }.toSet())

            val leaves =
                routeCards
                    .filter { activeSelection.isEmpty() || it.lineOrRoute.id in activeSelection }
                    .flatMap { card -> card.stopData.flatMap { it.data } }

            val departures = mutableListOf<Departure>()
            val predictionsUnavailable = mutableListOf<NoDepartures>()
            val noDepartures = mutableListOf<NoDepartures>()

            for (leaf in leaves) {
                val format = leaf.format(now, globalData)

                if (format.isAllServiceDisrupted) {
                    noDepartures.add(
                        NoDepartures(
                            leaf.lineOrRoute,
                            leaf.stop,
                            leaf.direction,
                            format,
                        ),
                    )
                    continue
                }

                val upcomingTripFormats =
                    when (format) {
                        is LeafFormat.Single -> listOf(format.format)
                        is LeafFormat.Branched -> format.branchRows.map { it.format }
                    }.distinct()

                val firstDepartureIndex = departures.size
                upcomingTripFormats.forEach { upcomingTripFormat ->
                    when (upcomingTripFormat) {
                        is UpcomingFormat.Disruption -> {
                            noDepartures.add(
                                NoDepartures(
                                    leaf.lineOrRoute,
                                    leaf.stop,
                                    leaf.direction,
                                    format,
                                ),
                            )
                        }
                        UpcomingFormat.Loading -> {}

                        is UpcomingFormat.NoTrips -> {
                            if (
                                upcomingTripFormat.noTripsFormat
                                    is UpcomingFormat.NoTripsFormat.PredictionsUnavailable
                            ) {
                                predictionsUnavailable.add(
                                    NoDepartures(
                                        leaf.lineOrRoute,
                                        leaf.stop,
                                        leaf.direction,
                                        format,
                                    ),
                                )
                            } else {
                                noDepartures.add(
                                    NoDepartures(
                                        leaf.lineOrRoute,
                                        leaf.stop,
                                        leaf.direction,
                                        format,
                                    ),
                                )
                            }
                        }
                        is UpcomingFormat.Some -> {
                            leaf.upcomingTrips
                                .withFormat(
                                    now,
                                    leaf.lineOrRoute.sortRoute,
                                    leaf.context.toTripInstantDisplayContext(),
                                )
                                .forEach { withFormat ->
                                    withFormat.format?.let {
                                        departures.add(
                                            Departure(
                                                leaf.lineOrRoute,
                                                route =
                                                    globalData?.getRoute(withFormat.trip.routeId)
                                                        ?: leaf.lineOrRoute.sortRoute,
                                                leaf.stop,
                                                leaf.direction,
                                                withFormat.trip.headsign,
                                                withFormat.format,
                                                upcomingTripFormat.warningAlert,
                                            ),
                                        )
                                    }
                                }
                        }
                    }
                }

                val lastIndex =
                    (firstDepartureIndex until departures.size).maxWithOrNull(
                        compareBy { departures[it].formatted.trip.time },
                    )
                if (lastIndex != null) {
                    val last = departures[lastIndex]
                    val hasLaterTrips =
                        leaf.hasLaterTripsWithoutPredictions(last.formatted.trip.time)
                    departures[lastIndex] =
                        last.copy(showLaterPredictionsUnavailable = hasLaterTrips)
                }
            }

            return TimeOrderedDepartures(
                deduplicateMultiRouteTrips(departures).sortedBy { it.formatted.trip },
                predictionsUnavailable,
                noDepartures,
                filterOptions,
                activeSelection,
            )
        }

        /** Convenience for testing */
        public fun empty(): TimeOrderedDepartures {
            return TimeOrderedDepartures(
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
                emptySet(),
            )
        }

        public fun toggledRouteFilter(
            departures: TimeOrderedDepartures,
            pillFilter: PillFilter,
        ): Set<LineOrRoute.Id> =
            if (pillFilter.id in departures.selectedRouteIds)
                departures.selectedRouteIds - pillFilter.id
            // Remove all route IDs if all are selected
            else
                (departures.selectedRouteIds + pillFilter.id).takeUnless { selected ->
                    selected.containsAll(departures.filterOptions.map { it.lineOrRoute.id })
                } ?: emptySet()

        /**
         * Some trips (mostly commuter rail) are scheduled under multiple routes, so they appear in
         * the leaves for each of those routes. Only show them once, preferring the trip's own
         * route.
         */
        private fun deduplicateMultiRouteTrips(departures: List<Departure>): List<Departure> =
            departures
                .groupBy { it.id }
                .values
                .map { duplicates ->
                    duplicates.firstOrNull {
                        it.lineOrRoute.containsRoute(it.formatted.trip.trip.routeId)
                    } ?: duplicates.first()
                }
    }
}
