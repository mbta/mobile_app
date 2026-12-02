package com.mbta.tid.mbta_app.model

import co.touchlab.skie.configuration.annotations.DefaultArgumentInterop
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.resolveParentId
import kotlin.collections.orEmpty

/**
 * Conceptually, an [UpcomingTrip] represents a trip's future arrival and departure at a stop.
 *
 * The time may not be in the future, depending on when stale predictions are removed and how long
 * ago the schedule was fetched. The trip may not arrive at a stop if that stop is the first and may
 * not depart from a stop if that stop is the last.
 *
 * The trip might also neither arrive nor depart if the stop is skipped or the trip is dropped. For
 * this reason, a prediction that exists but has null times should overwrite scheduled times.
 */
public data class UpcomingTrip
@DefaultArgumentInterop.Enabled
constructor(
    val trip: Trip,
    val schedule: Schedule? = null,
    val prediction: Prediction? = null,
    // The prediction stop is the stop associated with the stopId contained in the prediction,
    // it can be a child stop with specific boarding information, like the track number
    val predictionStop: Stop? = null,
    val vehicle: Vehicle? = null,
    val alert: Alert? = null,
    // A track change  which is active at this trip's scheduled departure time, kept separate
    // from `alert` so that it doesn't replace a more significant alert for the trip
    val trackChange: TrackChange? = null,
) : Comparable<UpcomingTrip> {

    public constructor(
        trip: Trip,
        prediction: Prediction?,
        predictionStop: Stop? = null,
    ) : this(trip, null, prediction, predictionStop, null, null)

    val id: String = "${trip.id}-${prediction?.stopSequence ?: schedule?.stopSequence}"

    /**
     * The effective route ID of this [UpcomingTrip].
     *
     * Multi-route trips are an MBTA GTFS extension; as implemented right now, we make extra copies
     * of predictions and schedules that are rewritten to have the added route IDs.
     */
    public val routeId: Route.Id = prediction?.routeId ?: schedule?.routeId ?: trip.routeId

    internal val time =
        if (
            prediction != null &&
                prediction.stoppingHere &&
                !(prediction.stopTime == null && prediction.status != null)
        )
            prediction.stopTime
        else schedule?.stopTime

    internal val stopId: String? = run {
        // don't check that they match since prediction may be physical stop ID and schedule logical
        prediction?.stopId ?: schedule?.stopId
    }

    val stopSequence: Int? = run {
        // don’t check that they match since cancelled trip predictions may include extra stops
        schedule?.stopSequence ?: prediction?.stopSequence
    }

    val headsign: String
        get() = prediction?.tripHeadsign ?: schedule?.stopHeadsign ?: trip.headsign

    val isCancelled: Boolean
        get() =
            schedule?.stopTime != null &&
                prediction?.scheduleRelationship == Prediction.ScheduleRelationship.Cancelled

    /** Checks if a trip has a time */
    internal fun isUpcoming() = time != null

    /** Checks that trip time is in the future */
    internal fun isInTheFuture(currentTime: EasternTimeInstant) =
        time != null && time >= currentTime

    /** Check if the vehicle is past the prediction stop, falling back to true if data is missing */
    internal fun hasPassedPredictionStop(now: EasternTimeInstant, routeType: RouteType): Boolean =
        prediction?.let { resolvedPrediction ->
            vehicle?.let { resolvedVehicle ->
                resolvedVehicle.hasPassedPredictionStop(resolvedPrediction, routeType, now)
            }
        } ?: true

    /** Checks prediction status */
    internal fun doesPredictionHaveStatus() = prediction?.status?.isNotBlank() ?: false

    /** Checks if a trip exists in the near future */
    internal fun isUpcomingWithin(cutoffTime: EasternTimeInstant): Boolean =
        time != null && time < cutoffTime

    override fun compareTo(other: UpcomingTrip): Int =
        nullsLast<EasternTimeInstant>().compare(time, other.time)

    /**
     * Checks whether this upcoming trip will depart its station or only arrive there.
     *
     * If a trip will neither arrive nor depart (e.g. trips with no schedule that have been
     * cancelled), this function will return `null`. Returning `true` would hide headsigns with no
     * schedule and predictions exclusively for dropped trips, which may happen during suspensions
     * and would be incorrect. Returning `false` would show headsigns with added trips even if those
     * trips have been cancelled, which would be incorrect.
     */
    internal fun isArrivalOnly(): Boolean? {
        val hasArrival =
            if (schedule != null) {
                schedule.dropOffType != Schedule.StopEdgeType.Unavailable
            } else {
                prediction?.arrivalTime != null
            }
        val hasDeparture =
            if (schedule != null) {
                schedule.pickUpType != Schedule.StopEdgeType.Unavailable
            } else {
                prediction?.departureTime != null
            }
        return if (!hasArrival && !hasDeparture) {
            null
        } else !hasDeparture
    }

    internal fun display(
        now: EasternTimeInstant,
        routeType: RouteType?,
        context: TripInstantDisplay.Context,
        lastTrip: Boolean,
    ) =
        TripInstantDisplay.from(
            prediction,
            schedule,
            vehicle,
            routeType,
            now,
            context,
            lastTrip,
            alert,
        )

    internal fun format(
        now: EasternTimeInstant,
        route: Route,
        context: TripInstantDisplay.Context,
        lastTrip: Boolean,
    ) =
        format(
            now,
            route.type,
            context,
            route.hidesScheduledTimes,
            lastTrip,
        )

    internal fun format(
        now: EasternTimeInstant,
        routeType: RouteType,
        context: TripInstantDisplay.Context,
        hideSchedule: Boolean,
        lastTrip: Boolean,
    ): UpcomingFormat.Some.FormattedTrip? {
        return UpcomingFormat.Some.FormattedTrip(this, routeType, now, context, lastTrip)
            .takeUnless {
                it.format is TripInstantDisplay.Hidden ||
                    // API best practices call for hiding scheduled times on subway
                    (context != TripInstantDisplay.Context.TripDetails &&
                        hideSchedule &&
                        (it.format is TripInstantDisplay.ScheduleTime ||
                            it.format is TripInstantDisplay.ScheduleMinutes))
            }
    }

    internal data class WithFormat(
        val trip: UpcomingTrip,
        val format: UpcomingFormat.Some.FormattedTrip?,
    )

    internal data class UpcomingTripKey(
        val routeId: Route.Id,
        val tripId: String,
        val rootStopId: String?,
        val stopSequence: Int?,
    ) {
        constructor(
            schedule: Schedule,
            rootStopId: String?,
        ) : this(
            schedule.routeId,
            schedule.tripId,
            rootStopId,
            schedule.stopSequence,
        )

        constructor(
            prediction: Prediction,
            rootStopId: String?,
        ) : this(
            prediction.routeId,
            prediction.tripId,
            rootStopId,
            prediction.stopSequence,
        )

        fun dropStopSequenceIfCancelled(cancelledTrips: Set<String>): UpcomingTripKey =
            if (tripId in cancelledTrips) this.copy(stopSequence = null) else this
    }

    internal companion object {
        /**
         * Gets the list of [UpcomingTrip]s from the given [schedules], [predictions] and
         * [vehicles]. Matches by trip ID, parent stop ID, and stop sequence.
         */
        fun tripsFromData(
            alerts: Map<String, Alert>,
            schedules: List<Schedule>,
            predictions: List<Prediction>,
            trips: Map<String, Trip>,
            vehicles: Map<String, Vehicle>,
            filterAtTime: EasternTimeInstant,
            globalData: GlobalResponse,
        ): List<UpcomingTrip> {

            // apparently, one of the differences between Skipped and Cancelled is that Cancelled
            // only ever applies to the entire trip. predictions for cancelled bus trips sometimes
            // have bad stop sequence values for reasons, so we want to ignore the stop sequence for
            // trips with cancelled predictions
            val cancelledTrips =
                predictions
                    .mapNotNull { prediction ->
                        prediction.tripId.takeIf {
                            prediction.scheduleRelationship ==
                                Prediction.ScheduleRelationship.Cancelled
                        }
                    }
                    .toSet()

            val schedulesMap = schedules.associateBy {
                UpcomingTripKey(it, globalData.stops.resolveParentId(it.stopId))
                    .dropStopSequenceIfCancelled(cancelledTrips)
            }
            val predictionsMap = predictions.associateBy {
                UpcomingTripKey(it, globalData.stops.resolveParentId(it.stopId))
                    .dropStopSequenceIfCancelled(cancelledTrips)
            }

            val keys = schedulesMap.keys + predictionsMap.keys

            return keys
                .mapNotNull { key ->
                    val prediction = predictionsMap[key]
                    val schedule = schedulesMap[key]
                    val trip = trips[key.tripId] ?: return@mapNotNull null
                    val alert =
                        alerts.values.firstOrNull { alert ->
                            // track changes are tracked separately in `trackChange`
                            alert.effect != Alert.Effect.TrackChange &&
                                alert.anyInformedEntity {
                                    val stopId =
                                        it.stop?.let { stopId ->
                                            globalData.stops.resolveParentId(stopId)
                                        }
                                    it.trip == trip.id && stopId == key.rootStopId
                                }
                        }

                    val stopIds =
                        setOfNotNull(key.rootStopId) +
                            key.rootStopId?.let { globalData.stops[it]?.childStopIds }.orEmpty()

                    UpcomingTrip(
                        trip,
                        schedule,
                        prediction,
                        globalData.stops[prediction?.stopId],
                        predictionsMap[key]?.let { vehicles[it.vehicleId] },
                        alert,
                        TrackChange.calculate(
                            alerts,
                            schedule,
                            prediction,
                            trip,
                            stopIds,
                            globalData,
                        ),
                    )
                }
                .sorted()
                .filter { upcomingTrip ->
                    if (upcomingTrip.prediction != null && upcomingTrip.prediction.stoppingHere)
                        return@filter true
                    val scheduleTime = upcomingTrip.schedule?.stopTime ?: return@filter true
                    scheduleTime >= filterAtTime
                }
        }

        fun formatUpcomingTrip(
            now: EasternTimeInstant,
            upcomingTrip: UpcomingTrip,
            routeType: RouteType,
            context: TripInstantDisplay.Context,
            lastTrip: Boolean,
            alert: Alert?,
        ) =
            formatUpcomingTrip(
                now,
                upcomingTrip,
                routeType,
                context,
                routeType.isSubway(),
                lastTrip,
                alert,
            )

        fun formatUpcomingTrip(
            now: EasternTimeInstant,
            upcomingTrip: UpcomingTrip,
            routeType: RouteType,
            context: TripInstantDisplay.Context,
            isSubway: Boolean,
            lastTrip: Boolean,
            alert: Alert?,
        ): UpcomingFormat.Some.FormattedTrip? {
            return UpcomingFormat.Some.FormattedTrip(
                    upcomingTrip,
                    routeType,
                    now,
                    context,
                    lastTrip,
                )
                .takeUnless {
                    it.format is TripInstantDisplay.Hidden ||
                        // API best practices call for hiding scheduled times on subway
                        (isSubway &&
                            (it.format is TripInstantDisplay.ScheduleTime ||
                                it.format is TripInstantDisplay.ScheduleMinutes))
                }
        }
    }
}

internal fun List<UpcomingTrip>.isArrivalOnly(): Boolean {
    /**
     * Checks if this upcoming trips end at this stop, i.e. all trips are arrival-only.
     *
     * Criteria:
     * - At least one trip is scheduled as arrival-only
     * - No trips are scheduled or predicted with a departure
     */
    // Intermediate variable set because kotlin can't smart cast properties with open getters
    return this.mapTo(mutableSetOf()) { it.isArrivalOnly() }
        .let { upcomingTripsArrivalOnly ->
            upcomingTripsArrivalOnly.contains(true) && !upcomingTripsArrivalOnly.contains(false)
        }
}

/**
 * Associate each upcoming trip with its format.
 *
 * Any upcoming trip that shouldn't be shown will have a format of null. The trips with an
 * [UpcomingTrip.id] in [scheduledLastTripIds] are shown even if they only have a scheduled time on
 * a route that hides scheduled times, and are flagged as the last trip.
 */
internal fun List<UpcomingTrip>.withFormat(
    now: EasternTimeInstant,
    route: Route,
    context: TripInstantDisplay.Context,
    scheduledLastTripIds: Set<String> = emptySet(),
): List<UpcomingTrip.WithFormat> {
    // Like [UpcomingTrip.format], but also shows the schedule of the scheduled last trips
    fun UpcomingTrip.formatInList(lastTrip: Boolean) =
        format(
            now,
            route.type,
            context,
            route.hidesScheduledTimes && this.id !in scheduledLastTripIds,
            lastTrip,
        )

    val formattedTrips =
        this.map {
            val last =
                (route.type.isSubway() && it.prediction?.lastTrip == true) ||
                    (!route.type.isSubway() && this.last() == it) ||
                    it.id in scheduledLastTripIds
            val formatted = it.formatInList(last)
            UpcomingTrip.WithFormat(it, formatted)
        }

    val lastNonCancelledTrip = formattedTrips.lastOrNull {
        it.format?.format !is TripInstantDisplay.Cancelled
    }
    // If no trips are tagged as the last trip, this is subway and we shouldn't change anything
    if (
        formattedTrips.none { it.format?.lastTrip == true } ||
            lastNonCancelledTrip?.format?.lastTrip ?: false
    ) {
        return formattedTrips
    }

    // If the last non-cancelled trip is not flagged as the last trip, we need to set the last
    // trip flag on the cancelled trip to false, and set it to true on the actual last trip
    return formattedTrips.map {
        if (it == lastNonCancelledTrip) {
            it.copy(format = it.trip.formatInList(true))
        } else if (it.format?.lastTrip == true && it.trip.id !in scheduledLastTripIds) {
            it.copy(format = it.trip.formatInList(false))
        } else {
            it
        }
    }
}
