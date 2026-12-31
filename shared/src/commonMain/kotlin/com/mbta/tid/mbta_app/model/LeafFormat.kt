package com.mbta.tid.mbta_app.model

import com.mbta.tid.mbta_app.model.routeStopPage.TileData
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Represents a [RouteCardData.Leaf] ready to be displayed. */
public sealed class LeafFormat {
    public abstract fun tileData(directionDestination: String?): List<TileData>

    public abstract fun noPredictionsStatus(): UpcomingFormat.NoTripsFormat?

    /**
     * The branches whose service has ended for the day or hasn't started yet, shown after the
     * departure tiles on the subway route stop page.
     */
    internal fun serviceGapBranches(): List<Branched.BranchRow> =
        when (this) {
            is Single -> serviceGapRows
            is Branched ->
                branchRows.filter {
                    (it.format as? UpcomingFormat.NoTrips)?.noTripsFormat?.isServiceGap ?: false
                }
        }

    public val isAllServiceDisrupted: Boolean
        get() {
            return when (this) {
                is Single -> this.format is UpcomingFormat.Disruption
                is Branched -> false
            }
        }

    /** A [RouteCardData.Leaf] which only has one destination within its direction. */
    public data class Single
    internal constructor(
        /**
         * The route to display next to [headsign] and [format]. Only set if the
         * [RouteCardData.Leaf] comes from a grouped line, and therefore always worth showing if
         * set.
         */
        val displayRoute: Route?,
        /** The headsign to show next to [format]. Overrides [Direction.destination] if set. */
        val headsign: String?,
        val format: UpcomingFormat,
        /**
         * On the subway route stop page when nothing at the stop has a tile, a row for each branch
         * whose service has ended for the day or hasn't started yet, shown as tiles above the
         * [UpcomingFormat.NoTrips] card for the whole stop.
         */
        internal val serviceGapRows: List<Branched.BranchRow> = emptyList(),
    ) : LeafFormat() {
        override fun tileData(directionDestination: String?): List<TileData> {
            return if (format is UpcomingFormat.Some) {
                format.trips.map { trip ->
                    TileData(
                        route = displayRoute,
                        headsign = headsign.takeUnless { it == directionDestination },
                        UpcomingFormat.Some(trip, format.warningAlert),
                        trip.trip,
                    )
                }
            } else {
                emptyList()
            }
        }

        override fun noPredictionsStatus(): UpcomingFormat.NoTripsFormat? =
            (format as? UpcomingFormat.NoTrips)?.noTripsFormat
    }

    /**
     * A [RouteCardData.Leaf] which has multiple destinations within its direction.
     *
     * @param branchRows The list of rows to display when the route is branched in this direction.
     *   These rows are not distinct by headsign, ex: "Ashmont" may be the headsign of multiple
     *   [branchRows] when it has upcoming service. When a branch has
     *   [UpcomingFormat.NoTripsFormat.PredictionsUnavailable] or [UpcomingFormat.Disruption], it
     *   should only appear once in [branchRows]. On the subway route stop page, branches with
     *   [UpcomingFormat.NoTripsFormat.ServiceEndedToday] or
     *   [UpcomingFormat.NoTripsFormat.SubwayEarlyMorning] also appear once, after all other rows.
     * @param warningAlert The [UpcomingFormat.WarningAlert] affecting this stop to to display once
     *   for the entire direction. This may be a secondary alert at this stop, or a major alert
     *   affecting a stop downstream of this one on any of the route patterns it serves.
     */
    public data class Branched
    internal constructor(
        val branchRows: List<BranchRow>,
        val warningAlert: UpcomingFormat.WarningAlert? = null,
    ) : LeafFormat() {
        public data class BranchRow
        internal constructor(
            /**
             * The route to display next to [headsign] and [format]. Only set if the
             * [RouteCardData.Leaf] comes from a grouped line, and therefore always worth showing if
             * set.
             */
            val route: Route?,
            val headsign: String,
            val format: UpcomingFormat,
        ) {
            /**
             * SwiftUI needs to be able to distinguish rows with the same headsign, but that
             * shouldn’t be included in equality checks or computed eagerly.
             */
            @OptIn(ExperimentalUuidApi::class)
            internal val id by lazy { "$headsign-${Uuid.random()}" }
        }

        override fun tileData(directionDestination: String?): List<TileData> {
            return branchRows.mapNotNull { branch ->
                if (branch.format is UpcomingFormat.Some) {
                    val trip = branch.format.trips.singleOrNull() ?: return@mapNotNull null
                    TileData(
                        branch.route,
                        branch.headsign,
                        UpcomingFormat.Some(trip, branch.format.warningAlert),
                        trip.trip,
                    )
                } else null
            }
        }

        override fun noPredictionsStatus(): UpcomingFormat.NoTripsFormat? {
            var result: UpcomingFormat.NoTripsFormat? = null
            for (branch in branchRows) {
                when (branch.format) {
                    is UpcomingFormat.Some -> return null
                    is UpcomingFormat.NoTrips -> {
                        if (result == null) {
                            result = branch.format.noTripsFormat
                        }
                    }
                    else -> {}
                }
            }
            return result
        }
    }

    internal class BranchedBuilder {
        private val branchRows = mutableListOf<Branched.BranchRow>()
        var warningAlert: UpcomingFormat.WarningAlert? = null

        fun branchRow(headsign: String, format: UpcomingFormat) = branchRow(null, headsign, format)

        fun branchRow(route: Route?, headsign: String, format: UpcomingFormat) {
            branchRows.add(Branched.BranchRow(route, headsign, format))
        }

        internal fun built() = Branched(branchRows, warningAlert)
    }

    internal companion object {
        fun branched(block: BranchedBuilder.() -> Unit) = BranchedBuilder().apply(block).built()
    }
}
