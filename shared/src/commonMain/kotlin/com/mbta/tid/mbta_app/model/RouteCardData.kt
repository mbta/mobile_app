package com.mbta.tid.mbta_app.model

import co.touchlab.skie.configuration.annotations.DefaultArgumentInterop
import com.mbta.tid.mbta_app.model.UpcomingFormat.NoTripsFormat
import com.mbta.tid.mbta_app.model.response.AlertsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.response.PredictionsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.ScheduleResponse
import com.mbta.tid.mbta_app.model.routeStopPage.TileData
import com.mbta.tid.mbta_app.model.routeStopPage.TileGroups
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlin.jvm.JvmName
import kotlin.math.max
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.spatialk.geojson.Position
import org.maplibre.spatialk.units.Length

// type aliases can't be nested :(

private typealias ByDirectionBuilder = Map<Int, RouteCardData.LeafBuilder>

private typealias ByStopIdBuilder = Map<String, RouteCardData.RouteStopDataBuilder>

private typealias ByLineOrRouteBuilder = Map<LineOrRoute.Id, RouteCardData.Builder>

/**
 * Contain all data for presentation in a route card. A route card is a snapshot of service for a
 * route at a set of stops. It has the general structure: Route (or Line) => Stop(s) => Direction =>
 * Upcoming Trips / reason for absence of upcoming trips
 */
public data class RouteCardData(
    val lineOrRoute: LineOrRoute,
    val stopData: List<RouteStopData>,
    val at: EasternTimeInstant,
) {
    public val id: LineOrRoute.Id = lineOrRoute.id

    public val routeStopDirections: Set<RouteStopDirection> =
        stopData.flatMap { it.routeStopDirections }.toSet()

    public enum class Context {
        NearbyTransit,
        RouteStop,
        StopOverview,
        Favorites;

        internal fun isStopCentric(): Boolean {
            return this == RouteStop || this == StopOverview
        }

        internal fun toTripInstantDisplayContext(): TripInstantDisplay.Context {
            return when (this) {
                NearbyTransit,
                Favorites -> TripInstantDisplay.Context.NearbyTransit
                RouteStop -> TripInstantDisplay.Context.RouteStop
                StopOverview -> TripInstantDisplay.Context.StopOverview
            }
        }
    }

    public data class RouteStopData(
        val lineOrRoute: LineOrRoute,
        val stop: Stop,
        val data: List<Leaf>,
    ) {
        public constructor(
            route: Route,
            stop: Stop,
            data: List<Leaf>,
        ) : this(LineOrRoute.Route(route), stop, data)

        internal constructor(
            line: Line,
            routes: Set<Route>,
            stop: Stop,
            data: List<Leaf>,
        ) : this(LineOrRoute.Line(line, routes), stop, data)

        internal val id = stop.id

        public val routeStopDirections: Set<RouteStopDirection> =
            data.map { it.routeStopDirection }.toSet()

        /** The directions for the lineOrRoute that are actually served by this stop */
        val availableDirections: Set<Int> = data.map { it.direction.id }.toSet()

        val elevatorAlerts: List<Alert>
            get() =
                data
                    .flatMap { it.alertsHere() }
                    .filter { alert -> alert.effect == Alert.Effect.ElevatorClosure }
                    .distinct()

        val parkingAlerts: List<Alert>
            get() =
                data
                    .flatMap { it.alertsHere() }
                    .filter { alert -> alert.intrinsicSignificance == AlertSignificance.Parking }
                    .distinct()

        val hasElevatorAlerts: Boolean
            get() = elevatorAlerts.isNotEmpty()
    }

    public data class Leaf
    internal constructor(
        val lineOrRoute: LineOrRoute,
        val stop: Stop,
        val direction: Direction,
        val routePatterns: List<RoutePattern>,
        internal val stopIds: Set<String>,
        val upcomingTrips: List<UpcomingTrip>,
        private val alertsHere: List<Alert>,
        internal val allDataLoaded: Boolean,
        internal val hasSchedulesTodayByPattern: Map<String, Boolean>,
        private val subwayServiceStartTime: EasternTimeInstant?,
        private val alertsDownstream: List<Alert>,
        internal val context: Context,
    ) : Comparable<Leaf> {

        /** Convenience constructor for testing to avoid having to set hasSchedulesTodayByPattern */
        public constructor(
            lineOrRoute: LineOrRoute,
            stop: Stop,
            direction: Direction,
            routePatterns: List<RoutePattern>,
            stopIds: Set<String>,
            upcomingTrips: List<UpcomingTrip>,
            alertsHere: List<Alert>,
            allDataLoaded: Boolean,
            hasSchedulesToday: Boolean,
            subwayServiceStartTime: EasternTimeInstant?,
            alertsDownstream: List<Alert>,
            context: Context,
        ) : this(
            lineOrRoute,
            stop,
            direction,
            routePatterns,
            stopIds,
            upcomingTrips,
            alertsHere,
            allDataLoaded,
            // adding this fakeId will make hasSchedulesToday JustWork for non-branched routes
            // when routePatterns are not specified in the test
            if (routePatterns.isEmpty()) mapOf("fakeId" to hasSchedulesToday)
            else routePatterns.associate { it.id to hasSchedulesToday },
            subwayServiceStartTime,
            alertsDownstream,
            context,
        )

        override fun compareTo(other: Leaf): Int {
            val thisPattern = this.routePatterns.firstOrNull()
            val otherPattern = other.routePatterns.firstOrNull()
            return nullsLast<RoutePattern>().compare(thisPattern, otherPattern)
        }

        public val routeStopDirection: RouteStopDirection =
            RouteStopDirection(lineOrRoute.id, stop.id, direction.id)

        internal val hasSchedulesToday: Boolean = hasSchedulesTodayByPattern.any { it.value }

        internal fun hasMajorAlertsAffectingAllTrips(atTime: EasternTimeInstant): Boolean =
            majorAlertAffectingAllTrips(atTime) != null

        private fun majorAlertAffectingAllTrips(atTime: EasternTimeInstant) =
            alertsHere.firstOrNull {
                it.significance(atTime) >= AlertSignificance.Major &&
                    (it.informedEntity.isEmpty() || it.anyInformedEntity { it.trip == null })
            }

        /**
         * A warning alert should be displayed without obstructing schedules + predictions. It is
         * one of
         * - a secondary alert for this stop/route/direction
         * - a major alert that affects only some trip for this stop/route/direction
         * - an alert downstream of this stop/route/direction
         */
        private fun warningAlertToDisplay(atTime: EasternTimeInstant) =
            alertsHere.firstOrNull {
                (it.significance(atTime) < AlertSignificance.Major &&
                    it.significance(atTime) >= AlertSignificance.Secondary) ||
                    (it.significance(atTime) == AlertSignificance.Major &&
                        !it.anyInformedEntity { it.trip == null })
            } ?: alertsDownstream.firstOrNull()

        public fun alertsHere(tripId: String? = null): List<Alert> = alertsHere.filter { alert ->
            alert.anyInformedEntityMatches(
                tripId = tripId?.let { Matcher.Data(it) } ?: Matcher.Wildcard(),
            )
        }

        public fun alertsDownstream(tripId: String? = null): List<Alert> =
            alertsDownstream.filter { alert ->
                alert.anyInformedEntityMatches(
                    tripId = tripId?.let { Matcher.Data(it) } ?: Matcher.Wildcard(),
                )
            }

        private data class PotentialService(
            val routeId: Route.Id,
            val headsign: String,
            val routePatternIds: Set<String>,
        )

        /**
         * Get all routes and headsigns that might be shown for this leaf. For bus, the only
         * headsigns that could be shown would be of the next two upcoming trips. For all other
         * modes, headsigns for all of the upcoming trips **and** any other typical headsigns that
         * are not reflected in the upcoming trips (may have already ended for the day, be
         * disrupted, etc. but should still be considered) could be shown
         */
        private fun potentialService(
            tripsUpcoming: List<UpcomingTrip.WithFormat>,
            representativeRoute: Route,
            globalData: GlobalResponse?,
            context: Context,
        ): Set<PotentialService> {
            val potentialService: MutableMap<Pair<Route.Id, String>, MutableSet<String>> =
                mutableMapOf()
            val isBus =
                representativeRoute.type == RouteType.BUS &&
                    !representativeRoute.shortName.startsWith("SL")
            // if any trip will be shown, discard trips that will be hidden,
            // but if all trips will be hidden, keep them
            val tripsShown = tripsUpcoming.filter { it.format != null }.ifEmpty { tripsUpcoming }
            val tripsToConsider =
                if (isBus && context != Context.RouteStop) tripsShown.take(TYPICAL_LEAF_ROWS)
                else tripsShown

            for ((trip, _) in tripsToConsider) {
                if (context.isStopCentric() || trip.isUpcoming()) {
                    val existingPatterns =
                        potentialService.getOrPut(Pair(trip.routeId, trip.headsign)) {
                            mutableSetOf()
                        }
                    if (trip.trip.routePatternId != null) {
                        existingPatterns.add(trip.trip.routePatternId)
                    }
                }
            }
            if (!isBus) {
                for (routePattern in routePatterns) {
                    if (
                        routePattern.isTypical() &&
                            // If this pattern is already represented under a different headsign,
                            // then we don't need to represent it separately.
                            !potentialService.values
                                .flatMapTo(mutableSetOf(), { it })
                                .contains(routePattern.id)
                    ) {
                        val headsign =
                            globalData?.trips?.get(routePattern.representativeTripId)?.headsign
                                ?: continue
                        potentialService
                            .getOrPut(Pair(routePattern.routeId, headsign)) { mutableSetOf() }
                            .add(routePattern.id)
                    }
                }
            }
            return potentialService
                .map { (key, patternIds) -> PotentialService(key.first, key.second, patternIds) }
                .toSet()
        }

        /**
         * Convenience struct to group together all the data under a single headsign that is
         * necessary to determine what should be displayed for that headsign on a branched route
         *
         * @param stopIds the child stop ids of this Leaf that are served by the [routePatterns]
         * @param routePatterns all patterns that have the matching headsign
         * @param hasSchedulesToday whether there are schedules today for the headsign. Used to
         *   determine the appropriate [UpcomingFormat.NoTripsFormat] when needed
         * @param allUpcomingTrips all the upcoming trips under the headsign. Used to determine the
         *   appropriate [UpcomingFormat.NoTripsFormat] when needed
         * @param majorAlert the major alert affecting this headsign, if it exists
         */
        private data class ByHeadsignData(
            val stopIds: Set<String>,
            val routePatterns: List<RoutePattern>,
            val hasSchedulesToday: Boolean,
            val allUpcomingTrips: List<UpcomingTrip>,
            val majorAlert: Alert?,
        )

        /**
         * Group the data from this leaf by headsign using the given list of potential headsigns and
         * the pre-determined list of tripsWithFormat that should be shown for this leaf.
         */
        private fun dataByHeadsign(
            potentialService: Set<PotentialService>,
            globalData: GlobalResponse?,
            atTime: EasternTimeInstant,
        ): Map<String, ByHeadsignData> {
            return potentialService.associate { (_, headsign, patternIds) ->
                val routePatterns = routePatterns.filter { pattern ->
                    patternIds.contains(pattern.id)
                }

                val routePatternIds = routePatterns.map { it.id }.toSet()

                val stopIds =
                    globalData
                        ?.let { filterStopsByPatterns(routePatterns, it, this.stopIds) }
                        .orEmpty()
                val majorAlert =
                    Alert.applicableAlerts(
                        alertsHere.filter { it.significance(atTime) >= AlertSignificance.Major },
                        direction.id,
                        routePatterns.map { it.routeId },
                        lineOrRoute.type,
                        stopIds,
                        null,
                    )

                headsign to
                    ByHeadsignData(
                        stopIds,
                        routePatterns,
                        hasSchedulesTodayByPattern
                            .filterKeys { it in routePatternIds }
                            .any { it.value },
                        upcomingTrips.filter { it.headsign == headsign },
                        majorAlert.firstOrNull(),
                    )
            }
        }

        /**
         * For a Leaf that is already determined to represent branched service, produce the
         * appropriate [LeafFormat]. If there is a major alert affecting all branches, this will
         * return a [LeafFormat.Single]. Otherwise, this will return a [LeafFormat.Branched].
         *
         * The [LeafFormat.Branched] can include up to 4 branches. If there is a disruption on 3 of
         * the branches, there will be 3 disruption branches and one branch to display an upcoming
         * trip or [NoTripsFormat.PredictionsUnavailable].
         *
         * In all other cases, there will be up to 3 branches, prioritizing showing disruption
         * branches, then upcoming trips, then [NoTripsFormat.PredictionsUnavailable]
         *
         * The [serviceGapRows] are added last, except for headsigns that already have a row.
         */
        private fun formatForBranchedService(
            potentialService: Set<PotentialService>,
            serviceGapRows: List<LeafFormat.Branched.BranchRow>,
            formattedTrips: List<UpcomingFormat.Some.FormattedTrip>,
            mapStopRoute: MapStopRoute?,
            warningAlert: UpcomingFormat.WarningAlert?,
            globalData: GlobalResponse?,
            now: EasternTimeInstant,
        ): LeafFormat {

            // If we are dealing with a line, then we should show the route alongside the
            // UpcomingTripFormat
            val shouldIncludeRoute = this.lineOrRoute is LineOrRoute.Line

            val dataByHeadsign = dataByHeadsign(potentialService, globalData, now)
            val (nonDisruptedHeadsigns, disruptedHeadsigns) =
                dataByHeadsign.entries.partition { entry ->
                    val majorAlert = entry.value.majorAlert
                    majorAlert == null ||
                        majorAlert.informedEntity.any { it.trip != null } ||
                        majorAlert.stopSkipped
                }

            if (disruptedHeadsigns.isEmpty()) {
                return LeafFormat.Branched(
                    formattedTrips.map { format ->
                        val trip = format.trip
                        val route =
                            if (shouldIncludeRoute) globalData?.getRoute(trip.routeId) else null
                        LeafFormat.Branched.BranchRow(
                            route,
                            trip.headsign,
                            UpcomingFormat.Some(format, null),
                        )
                    } + serviceGapRows,
                    warningAlert,
                )
            }

            if (
                nonDisruptedHeadsigns.isEmpty() &&
                    disruptedHeadsigns
                        .map { it.value.majorAlert }
                        .all { alert ->
                            alert == disruptedHeadsigns.first().value.majorAlert &&
                                alert?.informedEntity?.any { it.trip != null } == false &&
                                !alert.stopSkipped
                        }
            ) {
                return LeafFormat.Single(
                    route = null,
                    null,
                    UpcomingFormat.Disruption(
                        disruptedHeadsigns.first().value.majorAlert!!,
                        mapStopRoute,
                    ),
                )
            }

            val maxRowsToShow =
                if (context == Context.RouteStop) {
                    // We want to show every upcoming trip, plus a row for any headsign with a
                    // disruption or unavailable predictions. This comfortably overestimates the #
                    // of
                    // rows to show.
                    upcomingTrips.size + dataByHeadsign.size
                } else {
                    BRANCHING_LEAF_ROWS
                }
            val disruptedHeadsignBranches =
                disruptedHeadsigns
                    .sortedBy {
                        it.value.routePatterns.minOfOrNull { pattern -> pattern.sortOrder }
                    }
                    .take(maxRowsToShow)
                    .map { (headsign, groupedData) ->
                        val route =
                            if (shouldIncludeRoute)
                                globalData?.getRoute(
                                    groupedData.routePatterns.firstOrNull()?.routeId,
                                )
                            else null
                        LeafFormat.Branched.BranchRow(
                            route,
                            headsign,
                            UpcomingFormat.Disruption(groupedData.majorAlert!!, mapStopRoute),
                        )
                    }
            var remainingRowsToShow = max(1, maxRowsToShow - disruptedHeadsignBranches.size)

            val upcomingTripBranches =
                formattedTrips.take(remainingRowsToShow).map { formatted ->
                    val upcomingTrip = formatted.trip
                    val route =
                        if (shouldIncludeRoute) globalData?.getRoute(upcomingTrip.routeId) else null
                    LeafFormat.Branched.BranchRow(
                        route,
                        upcomingTrip.headsign,
                        UpcomingFormat.Some(formatted, null),
                    )
                }

            remainingRowsToShow = max(0, remainingRowsToShow - upcomingTripBranches.size)

            val predictionsUnavailableBranches =
                if (remainingRowsToShow > 0) {
                    nonDisruptedHeadsigns
                        // count as predictions unavailable only if there are no predictions
                        .filter { upcomingTripBranches.none { row -> row.headsign == it.key } }
                        .sortedBy {
                            it.value.routePatterns.minOfOrNull { pattern -> pattern.sortOrder }
                        }
                        .mapNotNull { (headsign, groupedData) ->
                            val route =
                                if (shouldIncludeRoute)
                                    globalData?.getRoute(
                                        groupedData.routePatterns.firstOrNull()?.routeId,
                                    )
                                else null
                            val noTripsFormat =
                                NoTripsFormat.fromUpcomingTrips(
                                    groupedData.allUpcomingTrips,
                                    groupedData.hasSchedulesToday,
                                    now,
                                    subwayServiceStartTime,
                                )

                            if (noTripsFormat == NoTripsFormat.PredictionsUnavailable) {
                                LeafFormat.Branched.BranchRow(
                                    route,
                                    headsign,
                                    UpcomingFormat.NoTrips(noTripsFormat, null),
                                )
                            } else {
                                null
                            }
                        }
                        .take(remainingRowsToShow)
                } else {
                    emptyList()
                }

            // A disrupted or predictions unavailable headsign already has its row
            val noTripsHeadsigns =
                (predictionsUnavailableBranches + disruptedHeadsignBranches).map { it.headsign }
            return LeafFormat.Branched(
                upcomingTripBranches +
                    predictionsUnavailableBranches +
                    disruptedHeadsignBranches +
                    serviceGapRows.filter { it.headsign !in noTripsHeadsigns },
                warningAlert,
            )
        }

        /**
         * A branch of service at this stop: a route and headsign served by a typical route pattern.
         * Its [trips] are every upcoming trip with that route and headsign, whatever its pattern
         * (e.g. late night deviations that start or end elsewhere), and every trip on its
         * [patternIds], since a trip's stop headsign can differ from its pattern's.
         */
        private data class Branch(
            val routeId: Route.Id,
            val headsign: String,
            val patternIds: Set<String>,
            val trips: List<UpcomingTrip>,
        ) {
            /**
             * The last trip of the day if it should be shown with only a scheduled time, or null if
             * a predicted trip already covers the end of service: the last trip is predicted
             * itself, a prediction is flagged as the last trip, or a prediction has the same trip
             * ID as the last scheduled trip.
             */
            fun scheduledOnlyLastTrip(): UpcomingTrip? {
                val predicted = trips.filter { it.prediction != null }
                val lastTrip = trips.lastOrNull { !it.isCancelled } ?: return null
                if (lastTrip.prediction != null) return null
                val coveredByPrediction = predicted.any {
                    it.prediction?.lastTrip == true || it.trip.id == lastTrip.trip.id
                }
                return lastTrip.takeUnless { coveredByPrediction }
            }

            /**
             * When the first trip of this branch's service day is scheduled at this stop, or null
             * once service at the stop has started ([stopServiceStartTime] has passed): trips that
             * already left aren't loaded, so after that the earliest trip may not be the first.
             * Cancelled and arrival-only trips are skipped.
             */
            fun firstScheduledTime(
                now: EasternTimeInstant,
                stopServiceStartTime: EasternTimeInstant?,
            ): EasternTimeInstant? {
                if (stopServiceStartTime == null || now > stopServiceStartTime) return null
                return trips
                    .filter { !it.isCancelled && it.isArrivalOnly() != true }
                    .mapNotNull { it.schedule?.stopTime }
                    .minOrNull()
            }
        }

        /** The [Branch]es at this stop, in route pattern sort order. */
        private fun branches(globalData: GlobalResponse?): List<Branch> {
            val typicalPatterns = routePatterns.filter { it.isTypical() }.associateBy { it.id }
            val patternIdsByBranch = mutableMapOf<Pair<Route.Id, String>, MutableSet<String>>()
            fun addPattern(routeId: Route.Id, headsign: String, patternId: String) {
                patternIdsByBranch.getOrPut(routeId to headsign, ::mutableSetOf).add(patternId)
            }
            for (pattern in typicalPatterns.values) {
                val headsign = globalData?.trips?.get(pattern.representativeTripId)?.headsign
                if (headsign != null) addPattern(pattern.routeId, headsign, pattern.id)
            }
            // A trip's stop headsign can differ from its pattern's representative headsign
            for (upcoming in upcomingTrips) {
                val patternId = upcoming.trip.routePatternId
                if (patternId != null && patternId in typicalPatterns) {
                    addPattern(upcoming.routeId, upcoming.headsign, patternId)
                }
            }
            return patternIdsByBranch
                .map { (key, patternIds) ->
                    val (routeId, headsign) = key
                    val trips = upcomingTrips.filter {
                        (it.routeId == routeId && it.headsign == headsign) ||
                            it.trip.routePatternId in patternIds
                    }
                    Branch(routeId, headsign, patternIds, trips)
                }
                .sortedBy { branch ->
                    branch.patternIds.mapNotNull { typicalPatterns[it]?.sortOrder }.minOrNull()
                }
        }

        /**
         * A row for each of the [branches] with none of its trips shown as a tile, when its service
         * has ended for the day ([NoTripsFormat.ServiceEndedToday]: no trip is still upcoming, and
         * it had service today) or hasn't started yet ([NoTripsFormat.SubwayEarlyMorning] with the
         * branch's own first trip). Without more than one branch, there are no rows, since the card
         * for the whole stop already says the same.
         *
         * A branch had service today if one of its typical patterns did, or another branch on its
         * route did: schedules leave out trips that left more than about an hour ago, so late at
         * night a branch that ended earlier (like Red Line Ashmont) can have none left.
         */
        private fun serviceGapRows(
            branches: List<Branch>,
            tripsWithFormat: List<UpcomingTrip.WithFormat>,
            globalData: GlobalResponse?,
            now: EasternTimeInstant,
        ): List<LeafFormat.Branched.BranchRow> {
            if (branches.size < 2) return emptyList()
            val shownTripIds =
                tripsWithFormat.filter { it.format != null }.mapTo(mutableSetOf()) { it.trip.id }
            val routesScheduledToday =
                routePatterns
                    .filter { hasSchedulesTodayByPattern[it.id] == true }
                    .mapTo(mutableSetOf()) { it.routeId }
            return branches
                .filter { branch -> branch.trips.none { it.id in shownTripIds } }
                .map { branch ->
                    branch to
                        NoTripsFormat.fromUpcomingTrips(
                            branch.trips,
                            branch.patternIds.any { hasSchedulesTodayByPattern[it] == true } ||
                                branch.routeId in routesScheduledToday,
                            now,
                            branch.firstScheduledTime(now, subwayServiceStartTime),
                        )
                }
                .filter { (_, noTripsFormat) -> noTripsFormat.isServiceGap }
                // First trips in time order; service ended rows have no time and keep branch order
                .sortedBy { (_, noTripsFormat) ->
                    (noTripsFormat as? NoTripsFormat.SubwayEarlyMorning)?.scheduledTime
                }
                .map { (branch, noTripsFormat) ->
                    LeafFormat.Branched.BranchRow(
                        globalData?.getRoute(branch.routeId)?.takeIf {
                            lineOrRoute is LineOrRoute.Line
                        },
                        branch.headsign,
                        UpcomingFormat.NoTrips(noTripsFormat, null),
                    )
                }
        }

        /**
         * For a Leaf that is already determined should be formatted as a single headsign, produce
         * the appropriate [LeafFormat.Single].
         */
        private fun formatForSingleHeadsignService(
            route: Route?,
            headsign: String?,
            formattedTrips: List<UpcomingFormat.Some.FormattedTrip>,
            mapStopRoute: MapStopRoute?,
            warningAlert: UpcomingFormat.WarningAlert?,
            now: EasternTimeInstant,
        ): LeafFormat.Single {
            val majorAlert = majorAlertAffectingAllTrips(now)
            val format =
                // Format as disrupted. Assume any upcoming trips that exist should not be shown
                // and are in fact affected by the alert
                if (majorAlert != null) {
                    UpcomingFormat.Disruption(majorAlert, mapStopRoute)
                } else {
                    UpcomingFormat.Some(formattedTrips, warningAlert)
                }
            return LeafFormat.Single(route, headsign, format)
        }

        public fun format(now: EasternTimeInstant, globalData: GlobalResponse?): LeafFormat {
            val representativeRoute = this.lineOrRoute.sortRoute

            // If we are dealing with a line, then we should show the route alongside the
            // UpcomingTripFormat
            val shouldIncludeRoute = this.lineOrRoute is LineOrRoute.Line

            val routeType = representativeRoute.type
            val translatedContext = context.toTripInstantDisplayContext()

            // Branches are only used on the subway route stop page, to show the last trip of each
            // branch after the predictions not yet available tile, and when its service has ended
            // or hasn't started yet
            val branches =
                if (context == Context.RouteStop && routeType.isSubway()) branches(globalData)
                else emptyList()
            // If nothing here is predicted, the no predictions card is shown instead
            val scheduledLastTripIds =
                if (upcomingTrips.none { it.prediction != null }) emptySet()
                else branches.mapNotNullTo(mutableSetOf()) { it.scheduledOnlyLastTrip()?.id }
            val allTripsWithFormat =
                upcomingTrips.withFormat(
                    now,
                    representativeRoute,
                    translatedContext,
                    scheduledLastTripIds,
                )

            val potentialService =
                potentialService(allTripsWithFormat, representativeRoute, globalData, context)

            val isBranching = potentialService.size > 1

            val countTripsToDisplay =
                when {
                    context == Context.RouteStop -> null
                    isBranching &&
                        (lineOrRoute is LineOrRoute.Line || (routeType != RouteType.BUS)) ->
                        BRANCHING_LEAF_ROWS
                    else -> TYPICAL_LEAF_ROWS
                }
            val tripsToShow =
                allTripsWithFormat
                    .mapNotNull { it.format }
                    .run { if (countTripsToDisplay != null) take(countTripsToDisplay) else this }

            val mapStopRoute = MapStopRoute.matching(representativeRoute)

            val warningAlert =
                warningAlertToDisplay(now)?.let {
                    UpcomingFormat.WarningAlert(StopAlertState.Issue, mapStopRoute)
                }

            if (majorAlertAffectingAllTrips(now) == null && tripsToShow.isEmpty()) {
                // base case is the same for branched & non-branched routes:
                // if there is no alert & no trips to show, use the single format
                val service = if (isBranching) null else potentialService.firstOrNull()
                val route = globalData?.getRoute(service?.routeId)?.takeIf { shouldIncludeRoute }
                return when {
                    !allDataLoaded ->
                        LeafFormat.Single(route, service?.headsign, UpcomingFormat.Loading)
                    else ->
                        LeafFormat.Single(
                            route,
                            service?.headsign,
                            UpcomingFormat.NoTrips(
                                NoTripsFormat.fromUpcomingTrips(
                                    upcomingTrips,
                                    hasSchedulesToday,
                                    now,
                                    subwayServiceStartTime,
                                ),
                                warningAlert,
                            ),
                            serviceGapRows(branches, allTripsWithFormat, globalData, now),
                        )
                }
            }

            return if (isBranching) {
                formatForBranchedService(
                    potentialService,
                    serviceGapRows(branches, allTripsWithFormat, globalData, now),
                    tripsToShow,
                    mapStopRoute,
                    warningAlert,
                    globalData,
                    now,
                )
            } else {
                formatForSingleHeadsignService(
                    globalData?.getRoute(potentialService.singleOrNull()?.routeId)?.takeIf {
                        shouldIncludeRoute
                    },
                    potentialService.singleOrNull()?.headsign,
                    tripsToShow,
                    mapStopRoute,
                    warningAlert,
                    now,
                )
            }
        }

        /**
         * Whether there are trips scheduled to depart this stop later than the last of the
         * [predictedTiles] that don't have predictions yet.
         *
         * Only applies to routes where we hide scheduled times (subway and Silver Line), since
         * scheduled trips on other modes are already displayed as tiles. Any predicted trip
         * departing later than a scheduled trip (including added trips with a different ID) is
         * considered to cover that scheduled trip. [TileGroups.trailing] tiles aren't passed in,
         * since they're shown after the predictions not yet available tile.
         */
        public fun hasLaterTripsWithoutPredictions(tiles: List<TileData>): Boolean =
            hasLaterTripsWithoutPredictions(tiles.mapNotNull { it.upcoming.time }.maxOrNull())

        internal fun hasLaterTripsWithoutPredictions(lastShownTime: EasternTimeInstant?): Boolean {
            if (!lineOrRoute.sortRoute.hidesScheduledTimes) return false
            val lastTileTime = lastShownTime ?: return false
            return upcomingTrips.any { upcoming ->
                val scheduledTime = upcoming.schedule?.stopTime
                upcoming.prediction == null &&
                    scheduledTime != null &&
                    scheduledTime > lastTileTime &&
                    upcoming.isArrivalOnly() == false
            }
        }

        /**
         * The departure tiles of the [leafFormat], grouped as they're shown (see [TileGroups]).
         *
         * On subway, the [TileGroups.trailing] tiles are the ones with only a scheduled time. This
         * relies on [withFormat] hiding every other subway trip without a prediction, so any
         * remaining tile without a prediction must be a branch's last trip. On other modes, every
         * tile is in [TileGroups.predicted].
         */
        public fun groupTiles(
            leafFormat: LeafFormat,
            directionDestination: String?,
        ): TileGroups {
            val tiles = leafFormat.tileData(directionDestination)
            val (predicted, trailing) =
                if (lineOrRoute.sortRoute.type.isSubway())
                    tiles.partition { it.upcoming.prediction != null }
                else tiles to emptyList()
            val serviceGaps = leafFormat.serviceGapBranches()
            // Without trip tiles, the first gap tile starts selected in place of the card for the
            // whole stop, unless that card says something else, like predictions being unavailable
            val initialServiceGap =
                serviceGaps.firstOrNull()?.takeIf {
                    tiles.isEmpty() && leafFormat.noPredictionsStatus()?.isServiceGap == true
                }
            return TileGroups(
                predicted,
                hasLaterTripsWithoutPredictions(predicted),
                trailing,
                serviceGaps,
                initialServiceGap,
            )
        }
    }

    /** The distance from the given position to the first stop in this route card. */
    internal fun distanceFrom(position: Position): Length =
        this.stopData.first().stop.distanceFrom(position)

    override fun toString(): String = "[RouteCardData]"

    public companion object {
        // For regular non-branching service, we always show up to 2 departure rows for each leaf
        internal const val TYPICAL_LEAF_ROWS = 2
        // For branching non-bus service we show up to 3 departure or disruption rows for each leaf
        internal const val BRANCHING_LEAF_ROWS = 3

        /**
         * Build a sorted list of route cards containing realtime data for the given stops.
         *
         * Routes are sorted in the following order
         * 1. subway routes
         * 2. routes by distance
         * 3. route pattern sort order
         *
         * Any non-typical route patterns which are not happening either at all or between
         * [filterAtTime] and [filterAtTime] + [hideNonTypicalPatternsBeyondNext] are omitted.
         * Cancelled trips are also omitted when [context] = NearbyTransit.
         */
        @DefaultArgumentInterop.Enabled
        public suspend fun routeCardsForStopList(
            stopIds: List<String>,
            globalData: GlobalResponse?,
            sortByDistanceFrom: Position?,
            schedules: ScheduleResponse?,
            predictions: PredictionsStreamDataResponse?,
            alerts: AlertsStreamDataResponse?,
            now: EasternTimeInstant,
            context: Context,
            favorites: Set<RouteStopDirection>? = null,
            coroutineDispatcher: CoroutineDispatcher = Dispatchers.Default,
        ): List<RouteCardData>? =
            withContext(coroutineDispatcher) {
                // if predictions or alerts are still loading, this is the loading state
                if (predictions == null || alerts == null) return@withContext null

                // if global data was still loading, there'd be no nearby data, and null handling is
                // annoying
                if (globalData == null) return@withContext null

                val allDataLoaded = schedules != null

                ListBuilder(allDataLoaded, context, now)
                    .addStaticStopsData(stopIds, globalData, context, alerts, favorites)
                    .addUpcomingTrips(schedules, predictions, now, globalData, alerts)
                    .filterIrrelevantData(now, null, context, globalData)
                    .addAlerts(
                        alerts,
                        includeMinorAlerts = context.isStopCentric(),
                        now,
                        globalData,
                    )
                    .build(sortByDistanceFrom)
                    .sort(sortByDistanceFrom, context)
            }

        /**
         * Build a static sorted list of route cards for the given stops.
         *
         * Routes are sorted in the following order
         * 1. subway routes
         * 2. routes by distance
         * 3. route pattern sort order
         */
        @DefaultArgumentInterop.Enabled
        internal suspend fun routeCardsForStaticStopList(
            stopIds: List<String>,
            globalData: GlobalResponse?,
            context: Context,
            now: EasternTimeInstant = EasternTimeInstant.now(),
            sortByDistanceFrom: Position? = null,
            favorites: Set<RouteStopDirection>? = null,
            coroutineDispatcher: CoroutineDispatcher = Dispatchers.Default,
        ): List<RouteCardData>? =
            withContext(coroutineDispatcher) {
                // if global data was still loading, there'd be no nearby data, and null handling is
                // annoying
                if (globalData == null) return@withContext null

                ListBuilder(true, context, now)
                    .addStaticStopsData(stopIds, globalData, context, alerts = null, favorites)
                    // We don't need alerts here, this is just to satisfy the null check
                    .addAlerts(
                        alerts = AlertsStreamDataResponse(emptyMap()),
                        includeMinorAlerts = false,
                        filterAtTime = now,
                        globalData = globalData,
                    )
                    .build(sortByDistanceFrom)
                    .sort(sortByDistanceFrom, context)
            }

        internal fun filterStopsByPatterns(
            routePatterns: List<RoutePattern>,
            global: GlobalResponse,
            localStops: Set<String>,
        ): Set<String> {
            val patternsStops =
                routePatterns.flatMapTo(mutableSetOf()) {
                    global.trips[it.representativeTripId]?.stopIds.orEmpty()
                }
            val relevantStops = patternsStops.intersect(localStops)
            return relevantStops.ifEmpty { localStops }
        }
    }

    internal data class HierarchyPath(
        val routeOrLineId: LineOrRoute.Id,
        val stopId: String,
        val directionId: Int,
    )

    internal class ListBuilder(
        val allDataLoaded: Boolean,
        val context: Context,
        val now: EasternTimeInstant,
    ) {
        var data: ByLineOrRouteBuilder = mutableMapOf()
            private set

        /**
         * Construct a map of the route/line-ids served by the given stops. Uses the order of the
         * stops in the given list to determine the stop ids that will be included for each route.
         *
         * A stop is only included at a route if it serves any route pattern that is not served by
         * an earlier stop in the list.
         */
        fun addStaticStopsData(
            stopIds: List<String>,
            globalData: GlobalResponse,
            context: Context,
            alerts: AlertsStreamDataResponse?,
            favorites: Set<RouteStopDirection>?,
        ): ListBuilder {

            val parentToAllStops = Stop.resolvedParentToAllStops(stopIds, globalData)

            val patternsGrouped =
                RoutePattern.patternsGroupedByLineOrRouteAndStop(
                    parentToAllStops,
                    globalData,
                    context,
                    alerts,
                    atTime = now,
                    favorites,
                )

            val builderData =
                patternsGrouped
                    .map { (lineOrRoute, patternsByStop) ->
                        val key = lineOrRoute.id
                        key to
                            Builder(
                                lineOrRoute,
                                patternsByStop
                                    .map { (stop, patternsForStop) ->
                                        val directions =
                                            lineOrRoute.directions(
                                                globalData,
                                                stop,
                                                patternsForStop.allPatterns.filter {
                                                    it.isTypical()
                                                },
                                            )
                                        stop.id to
                                            RouteStopDataBuilder(
                                                lineOrRoute,
                                                stop,
                                                data =
                                                    patternsForStop.allPatterns
                                                        .groupBy { pattern -> pattern.directionId }
                                                        .mapValues { (directionId, patterns) ->
                                                            LeafBuilder(
                                                                lineOrRoute = lineOrRoute,
                                                                stop = stop,
                                                                direction =
                                                                    directions.first {
                                                                        it.id == directionId
                                                                    },
                                                                routePatterns = patterns,
                                                                patternsNotSeenAtEarlierStops =
                                                                    patterns
                                                                        .map { it.id }
                                                                        .toSet()
                                                                        .intersect(
                                                                            patternsForStop
                                                                                .patternsNotSeenAtEarlierStops,
                                                                        ),
                                                                stopIds =
                                                                    filterStopsByPatterns(
                                                                        patterns,
                                                                        globalData,
                                                                        parentToAllStops.getOrElse(
                                                                            stop,
                                                                        ) {
                                                                            setOf(stop.id)
                                                                        },
                                                                    ),
                                                                allDataLoaded = allDataLoaded,
                                                                context = context,
                                                            )
                                                        },
                                            )
                                    }
                                    .toMap(),
                                now,
                            )
                    }
                    .toMap()
            data = builderData
            return this
        }

        fun addUpcomingTrips(
            schedules: ScheduleResponse?,
            predictions: PredictionsStreamDataResponse,
            filterAtTime: EasternTimeInstant,
            globalData: GlobalResponse,
            alerts: AlertsStreamDataResponse,
        ): ListBuilder {

            val upcomingTrips =
                UpcomingTrip.tripsFromData(
                    alerts.alerts,
                    schedules?.schedules.orEmpty(),
                    predictions.predictions.values.toList(),
                    schedules?.trips.orEmpty() + predictions.trips,
                    predictions.vehicles,
                    filterAtTime,
                    globalData,
                )

            val upcomingTripsBySlot = mutableMapOf<HierarchyPath, MutableList<UpcomingTrip>>()

            for (upcomingTrip in upcomingTrips) {
                val parentStopId =
                    upcomingTrip.stopId?.let { parentStop(globalData, it)?.id } ?: continue
                val lineOrRouteId = lineOrRouteId(globalData, upcomingTrip.routeId) ?: continue
                upcomingTripsBySlot
                    .getOrPut(
                        HierarchyPath(lineOrRouteId, parentStopId, upcomingTrip.trip.directionId),
                        ::mutableListOf,
                    )
                    .add(upcomingTrip)
            }

            val hasSchedulesTodayByPattern = schedules?.getSchedulesTodayByPattern()

            forEachLeaf { path, leafBuilder ->
                val upcomingTripsHere = upcomingTripsBySlot[path]
                val patternIds = (leafBuilder.routePatterns ?: emptyList()).map { it.id }.toSet()
                leafBuilder.upcomingTrips = upcomingTripsHere
                leafBuilder.allDataLoaded = schedules != null
                leafBuilder.hasSchedulesTodayByPattern = hasSchedulesTodayByPattern?.let {
                    patternIds.associateWith { patternId -> it.getOrElse(patternId) { false } }
                }
                leafBuilder.subwayServiceStartTime =
                    if (leafBuilder.lineOrRoute.isSubway)
                        schedules
                            ?.schedules
                            ?.filter {
                                leafBuilder.lineOrRoute.containsRoute(it.routeId) &&
                                    leafBuilder.stopIds.orEmpty().contains(it.stopId) &&
                                    schedules.trips[it.tripId]?.directionId ==
                                        leafBuilder.direction.id
                            }
                            ?.mapNotNull { it.stopTime }
                            ?.minOrNull()
                    else null
            }
            return this
        }

        private fun parentStop(global: GlobalResponse, stopId: String): Stop? {
            val stop = global.stops[stopId] ?: return null
            return stop.resolveParent(global.stops)
        }

        private fun lineOrRouteId(global: GlobalResponse, routeId: Route.Id): LineOrRoute.Id? {
            val route = global.routes[routeId] ?: return null
            val line = route.lineId.let { global.lines[it] }
            return if (line != null && line.isGrouped && !route.isShuttle) {
                line.id
            } else {
                routeId
            }
        }

        private fun forEachLeaf(process: (path: HierarchyPath, leafBuilder: LeafBuilder) -> Unit) {
            for ((routeOrLineId, byStopId) in data) {
                for ((stopId, byDirectionId) in byStopId.stopData) {
                    for ((directionId, leaf) in byDirectionId.data) {
                        process(HierarchyPath(routeOrLineId, stopId, directionId), leaf)
                    }
                }
            }
        }

        fun addAlerts(
            alerts: AlertsStreamDataResponse?,
            includeMinorAlerts: Boolean,
            filterAtTime: EasternTimeInstant,
            globalData: GlobalResponse,
        ): ListBuilder {
            val activeRelevantAlerts =
                filterRelevantAlerts(alerts, includeMinorAlerts, filterAtTime)
            forEachLeaf(
                process = { path, leafBuilder ->
                    val routes =
                        when (path.routeOrLineId) {
                            is Line.Id ->
                                leafBuilder.routePatterns
                                    // If pattern is on the GL, ignore atypical routes
                                    ?.filter { !greenRoutes.contains(it.routeId) || it.isTypical() }
                                    ?.map { it.routeId }
                                    ?.distinct()
                                    ?.takeUnless { it.isEmpty() }
                                    ?: globalData.routesByLineId[path.routeOrLineId].orEmpty().map {
                                        it.id
                                    }
                            is Route.Id -> listOf(path.routeOrLineId)
                        }
                    val routeType: RouteType =
                        routes.firstOrNull()?.let { globalData.getRoute(it)?.type }
                            ?: return@forEachLeaf
                    val applicableAlerts =
                        Alert.applicableAlerts(
                            activeRelevantAlerts,
                            path.directionId,
                            routes,
                            routeType,
                            leafBuilder.stopIds,
                            null,
                        )
                    val elevatorAlerts =
                        Alert.elevatorAlerts(activeRelevantAlerts, leafBuilder.stopIds.orEmpty())
                    val parkingAlerts =
                        Alert.parkingAlerts(activeRelevantAlerts, leafBuilder.stopIds.orEmpty())
                    val alertsHere = (applicableAlerts + elevatorAlerts + parkingAlerts).distinct()

                    // If the routes here are on the GL,
                    // include alerts on other branches as downstream alerts
                    val isGL = leafBuilder.routePatterns?.any { it.routeId in greenRoutes } ?: false
                    val downstreamAlerts =
                        Alert.alertsDownstreamForPatterns(
                            activeRelevantAlerts,
                            leafBuilder.routePatterns.orEmpty(),
                            routeType,
                            leafBuilder.stopIds.orEmpty(),
                            globalData.trips,
                        ) +
                            if (isGL)
                                Alert.applicableAlerts(
                                        activeRelevantAlerts,
                                        path.directionId,
                                        greenRoutes.minus(routes.toSet()).toList(),
                                        routeType,
                                        leafBuilder.stopIds,
                                        null,
                                    )
                                    .filterNot { otherBranchAlert ->
                                        alertsHere.any { it.id == otherBranchAlert.id }
                                    }
                            else emptyList()

                    leafBuilder.alertsHere = alertsHere
                    leafBuilder.alertsDownstream = downstreamAlerts
                },
            )
            return this
        }

        private fun filterRelevantAlerts(
            alerts: AlertsStreamDataResponse?,
            includeMinorAlerts: Boolean,
            filterAtTime: EasternTimeInstant,
        ): List<Alert> =
            alerts?.alerts?.values?.filter {
                (it.isActive(filterAtTime) || it.willBeActiveSoon(filterAtTime)) &&
                    it.significance(filterAtTime) >=
                        if (includeMinorAlerts) AlertSignificance.Minor
                        else AlertSignificance.Accessibility
            } ?: emptyList()

        fun filterIrrelevantData(
            filterAtTime: EasternTimeInstant,
            cutoffTime: EasternTimeInstant?,
            context: Context,
            globalData: GlobalResponse,
        ): ListBuilder {

            val showAllPatternsWhileLoading = context.isStopCentric()
            for (entry in this.data) {
                val (_, byStopId) = entry
                for (stopEntry in byStopId.stopData) {
                    val (_, byDirectionId) = stopEntry
                    val lineOrRoute = byStopId.lineOrRoute

                    byDirectionId.data =
                        byDirectionId.data
                            .filter {
                                val (_, leafBuilder) = it
                                leafBuilder.shouldShow(
                                    byDirectionId.stop,
                                    filterAtTime,
                                    cutoffTime,
                                    showAllPatternsWhileLoading,
                                    lineOrRoute,
                                    globalData,
                                )
                            }
                            .mapValues {
                                val (_, leafBuilder) = it
                                leafBuilder.filterArrivalOnly()
                            }
                }
                byStopId.stopData = byStopId.stopData.filterNot { it.value.data.isEmpty() }
            }
            this.data = this.data.filterNot { it.value.stopData.isEmpty() }
            return this
        }

        fun build(sortByDistanceFrom: Position?): List<RouteCardData> {
            return data.map { routeCardBuilder ->
                RouteCardData(
                    routeCardBuilder.value.lineOrRoute,
                    routeCardBuilder.value.stopData.values
                        .map { it.build() }
                        .sort(sortByDistanceFrom),
                    now,
                )
            }
        }
    }

    internal data class Builder(
        val lineOrRoute: LineOrRoute,
        var stopData: ByStopIdBuilder,
        val now: EasternTimeInstant,
    ) {

        fun build(sortByDistanceFrom: Position?): RouteCardData {
            return RouteCardData(
                this.lineOrRoute,
                stopData.values.map { it.build() }.sort(sortByDistanceFrom),
                now,
            )
        }
    }

    internal data class RouteStopDataBuilder(
        val lineOrRoute: LineOrRoute,
        val stop: Stop,
        var data: ByDirectionBuilder,
    ) {
        constructor(
            route: Route,
            stop: Stop,
            data: ByDirectionBuilder,
        ) : this(LineOrRoute.Route(route), stop, data)

        constructor(
            line: Line,
            routes: Set<Route>,
            stop: Stop,
            data: ByDirectionBuilder,
        ) : this(LineOrRoute.Line(line, routes), stop, data)

        fun build(): RouteStopData {
            return RouteStopData(lineOrRoute, stop, data.values.map { it.build() }.sort())
        }
    }

    internal data class LeafBuilder(
        val lineOrRoute: LineOrRoute,
        val stop: Stop,
        val direction: Direction,
        var routePatterns: List<RoutePattern>? = null,
        var patternsNotSeenAtEarlierStops: Set<String>? = routePatterns?.map { it.id }?.toSet(),
        var stopIds: Set<String>? = null,
        var upcomingTrips: List<UpcomingTrip>? = null,
        var alertsHere: List<Alert>? = null,
        var allDataLoaded: Boolean? = null,
        var hasSchedulesTodayByPattern: Map<String, Boolean>? = null,
        var subwayServiceStartTime: EasternTimeInstant? = null,
        var alertsDownstream: List<Alert>? = null,
        val context: Context,
    ) {

        fun build(): Leaf {
            return Leaf(
                lineOrRoute,
                stop,
                direction,
                checkNotNull(routePatterns),
                checkNotNull(stopIds),
                this.upcomingTrips ?: emptyList(),
                checkNotNull(alertsHere),
                allDataLoaded ?: false,
                hasSchedulesTodayByPattern
                    ?: checkNotNull(routePatterns).associate { it.id to false },
                subwayServiceStartTime,
                checkNotNull(alertsDownstream),
                context,
            )
        }

        /**
         * Filter the list of upcoming trips to remove cancelled trips based on the context and
         * whether or not the route is a subway route.
         */
        fun filterCancellations(isSubway: Boolean, context: Context): LeafBuilder {

            val filteredTrips =
                this.upcomingTrips?.filter { trip ->
                    if (
                        context == Context.NearbyTransit ||
                            context == Context.StopOverview ||
                            isSubway
                    ) {
                        !trip.isCancelled
                    } else {
                        true
                    }
                }
            this.upcomingTrips = filteredTrips
            return this
        }

        /** Filter the list of upcoming trips to remove any that are arrival-only. */
        fun filterArrivalOnly(): LeafBuilder {

            val filteredTrips =
                this.upcomingTrips?.filterNot { trip -> trip.isArrivalOnly() ?: false }
            this.upcomingTrips = filteredTrips
            return this
        }

        /**
         * Whether this leaf should be a shown. A leaf should be shown if any of the following are
         * true:
         * - Any pattern that it serves that isn't served by an earlier stop is typical
         * - Any pattern that it serves that isn't served by an earlier stop has an upcoming trip
         *   within the cutoff parameters (if all of the upcoming trips are for patterns served by
         *   an earlier stop, then this leaf should not be shown)
         * - it has upcoming service that is not arrival-only
         */
        fun shouldShow(
            stop: Stop,
            filterAtTime: EasternTimeInstant,
            cutoffTime: EasternTimeInstant?,
            showAllPatternsWhileLoading: Boolean,
            lineOrRoute: LineOrRoute,
            globalData: GlobalResponse,
        ): Boolean {
            if (this.allDataLoaded == false && showAllPatternsWhileLoading) return true
            val isBus = lineOrRoute.type == RouteType.BUS && !(lineOrRoute is LineOrRoute.Line)

            // Filter out trips in the past unless vehicle is at the stop or prediction has status
            // and only take the next 2 (if bus) or 3 upcoming trips into account, since more than
            // that can never be shown in nearby transit.
            val upcomingTripsInCutoff =
                when (cutoffTime) {
                        null -> this.upcomingTrips?.filter { it.isUpcoming() }
                        else -> this.upcomingTrips?.filter { it.isUpcomingWithin(cutoffTime) }
                    }
                    ?.filter {
                        it.isInTheFuture(filterAtTime) ||
                            !it.hasPassedPredictionStop(filterAtTime, lineOrRoute.type) ||
                            it.doesPredictionHaveStatus()
                    }
                    ?.take(if (isBus) TYPICAL_LEAF_ROWS else BRANCHING_LEAF_ROWS)

            // If we don’t have any upcoming trips to tell us whether or not service is
            // arrival-only, trust the typical-last-stop-on-route-pattern state.
            val isArrivalOnly =
                this.isLastStopOnRoutePattern(stop, globalData) &&
                    (this.upcomingTrips?.isArrivalOnly() ?: true)

            // Typical shuttle with no service today
            val shuttleWithNoServiceToday =
                upcomingTripsInCutoff.orEmpty().isEmpty() && lineOrRoute.isShuttle

            // Filter out arrival-only stops when context is different from Nearby
            // transit to show service ended, closed stops and other leafs on any
            // of the other contexts.
            if (context != Context.NearbyTransit) {
                return !isArrivalOnly && !shuttleWithNoServiceToday
            }

            val hasUnseenUpcomingTrip =
                upcomingTripsInCutoff?.any { upcomingTrip ->
                    upcomingTrip.trip.routePatternId?.let {
                        // If there isn't a route pattern for the trip (rare GL cases), assume it
                        // hasn't been seen elsewhere and that we should show this leaf.
                        this.patternsNotSeenAtEarlierStops?.contains(it)
                    } ?: true
                } ?: false

            val hasUnseenTypicalPattern =
                routePatterns?.any {
                    (patternsNotSeenAtEarlierStops?.contains(it.id) ?: false) && it.isTypical() ||
                        it.isCanonicalOnly()
                } ?: false

            return (hasUnseenTypicalPattern || hasUnseenUpcomingTrip) &&
                !(isArrivalOnly) &&
                !(shuttleWithNoServiceToday)
        }

        private fun isLastStopOnRoutePattern(stop: Stop, globalData: GlobalResponse): Boolean {
            return this.routePatterns
                ?.filter { it.typicality == RoutePattern.Typicality.Typical }
                ?.ifEmpty { this.routePatterns }
                ?.takeIf { it.isNotEmpty() }
                ?.map { it.representativeTripId }
                ?.all { representativeTripId ->
                    val representativeTrip = globalData.trips[representativeTripId]
                    val lastStopIdInPattern =
                        representativeTrip?.stopIds?.last() ?: return@all false
                    lastStopIdInPattern == stop.id ||
                        stop.childStopIds.contains(lastStopIdInPattern)
                } ?: false
        }
    }
}

@JvmName("optionalHasContext")
public fun List<RouteCardData>?.hasContext(context: RouteCardData.Context): Boolean =
    this?.hasContext(context) == true

internal fun List<RouteCardData>.hasContext(context: RouteCardData.Context): Boolean =
    this.any {
        it.stopData.any { stopData -> stopData.data.any { leaf -> leaf.context == context } }
    }

internal fun List<RouteCardData>.sort(
    distanceFrom: Position?,
    context: RouteCardData.Context,
): List<RouteCardData> = this.sortedWith(PatternSorting.compareRouteCards(distanceFrom, context))

internal fun List<RouteCardData.RouteStopData>.sort(
    distanceFrom: Position?,
): List<RouteCardData.RouteStopData> =
    this.sortedWith(PatternSorting.compareStopsOnRoute(distanceFrom))

internal fun List<RouteCardData.Leaf>.sort(): List<RouteCardData.Leaf> =
    this.sortedWith(PatternSorting.compareLeavesAtStop())
