package com.mbta.tid.mbta_app.model

import co.touchlab.skie.configuration.annotations.DefaultArgumentInterop
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlinx.datetime.LocalTime

public sealed class UpcomingFormat {
    public sealed class NoTripsFormat {
        public data class SubwayEarlyMorning(val scheduledTime: EasternTimeInstant) :
            NoTripsFormat()

        public data object NoSchedulesToday : NoTripsFormat()

        public data object ServiceEndedToday : NoTripsFormat()

        public data object PredictionsUnavailable : NoTripsFormat()

        /** Whether service has ended for the day or hasn't started yet. */
        internal val isServiceGap: Boolean
            get() = this is SubwayEarlyMorning || this is ServiceEndedToday

        internal companion object {
            /**
             * Determine the appropriate NoTripsFormat to show. Only for use in situations where it
             * is already determined that there are no trips to show and we only need to determine
             * why.
             */
            fun fromUpcomingTrips(
                upcomingTrips: List<UpcomingTrip>,
                hasSchedulesToday: Boolean,
                now: EasternTimeInstant,
                subwayServiceStartTime: EasternTimeInstant?,
            ): NoTripsFormat {
                val hasUpcomingTrips = upcomingTrips.any {
                    it.time != null && it.time > now && !it.isCancelled
                }

                if (
                    subwayServiceStartTime != null &&
                        now.local.time >= LocalTime(3, 30) &&
                        now <= subwayServiceStartTime
                ) {
                    return SubwayEarlyMorning(subwayServiceStartTime)
                }

                return when {
                    !hasSchedulesToday -> NoSchedulesToday
                    hasUpcomingTrips ->
                        // there are trips in the future but we're not showing them (maybe because
                        // we're on the subway and we have schedules but can't get predictions)
                        PredictionsUnavailable
                    else ->
                        // if there were schedules but there are no trips in the future, service is
                        // over
                        ServiceEndedToday
                }
            }
        }
    }

    public abstract val warningAlert: WarningAlert?

    public data class WarningAlert(val iconName: String) {
        public constructor(
            alert: Alert,
            mapStopRoute: MapStopRoute?,
        ) : this(alert.alertState, mapStopRoute)

        internal constructor(
            alertState: StopAlertState,
            mapStopRoute: MapStopRoute?,
        ) : this(iconName(alertState, mapStopRoute))
    }

    public data object Loading : UpcomingFormat() {
        override val warningAlert: WarningAlert? = null
    }

    public data class Some(
        val trips: List<FormattedTrip>,
        override val warningAlert: WarningAlert?,
    ) : UpcomingFormat() {
        public data class FormattedTrip(
            internal val trip: UpcomingTrip,
            val routeType: RouteType,
            val format: TripInstantDisplay,
            val lastTrip: Boolean,
            val alert: Alert? = null,
        ) {
            val id: String
                get() = trip.id

            val debugTime: EasternTimeInstant? = trip.time

            public constructor(
                trip: UpcomingTrip,
                routeType: RouteType,
                now: EasternTimeInstant,
                context: TripInstantDisplay.Context,
                lastTrip: Boolean,
            ) : this(trip, routeType, trip.display(now, routeType, context, lastTrip), lastTrip)

            override fun toString(): String = format.toString()
        }

        public constructor(
            trip: FormattedTrip,
            warningAlert: WarningAlert?,
        ) : this(listOf(trip), warningAlert)
    }

    public data class NoTrips
    @DefaultArgumentInterop.Enabled
    constructor(val noTripsFormat: NoTripsFormat, override val warningAlert: WarningAlert? = null) :
        UpcomingFormat()

    public data class Disruption(val alert: Alert, val iconName: String) : UpcomingFormat() {
        override val warningAlert: WarningAlert? = null

        public constructor(
            alert: Alert,
            mapStopRoute: MapStopRoute?,
        ) : this(alert, iconName(alert.alertState, mapStopRoute))
    }

    internal companion object {
        private fun iconName(alertState: StopAlertState, mapStopRoute: MapStopRoute?) =
            "alert-${mapStopRoute?.let { "large-${it.name.lowercase()}" } ?: "borderless"}-${alertState.name.lowercase()}"
    }
}
