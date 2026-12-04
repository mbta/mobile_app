package com.mbta.tid.mbta_app.model

import com.mbta.tid.mbta_app.model.Alert.Effect
import com.mbta.tid.mbta_app.utils.EasternTimeInstant

/** highPriority: Alerts here & now lowPriority: Alerts later & downstream */
public data class DisplayAlerts(
    val highPriority: List<DisplayAlert>,
    val lowPriority: List<DisplayAlert>,
) {
    public val allAlerts: List<Alert> = (highPriority + lowPriority).map { it.alert }

    public fun hasTakeover(
        now: EasternTimeInstant,
        isAllServiceDisrupted: Boolean,
        tripId: String?,
    ): Boolean {
        return (highPriority + lowPriority).any {
            it.cardSpec(now, isAllServiceDisrupted, tripId) == AlertCardSpec.Takeover
        }
    }

    public companion object {
        /**
         * Alerts sorted into display order based on the following features.
         * - Time (now before later)
         * - Place (here before downstream)
         * - Elevator impact (optional, when includeElevatorAlerts = true)
         * - Significance (major before minor)
         * - Time (as a tiebreaker for later alerts - show earliest later first)
         *
         * The sorted result is split into two lists
         * - Here & Now
         * - Later & Downstream
         *
         * Track change alerts are filtered out because they have a different display treatment
         */
        public fun forAlertsAtStop(
            alertsHere: List<Alert>,
            alertsDownstream: List<Alert>,
            includeElevatorAlerts: Boolean,
            includeParkingAlerts: Boolean,
            now: EasternTimeInstant,
        ): DisplayAlerts {
            val idsHere = alertsHere.map { it.id }.toSet()
            val allAlerts = alertsHere + alertsDownstream
            val (tier1, tier2) =
                allAlerts
                    .filter {
                        (includeElevatorAlerts || it.effect != Effect.ElevatorClosure) &&
                            (includeParkingAlerts ||
                                it.intrinsicSignificance != AlertSignificance.Parking) &&
                            it.effect != Effect.TrackChange
                    }
                    .sortedWith(
                        compareByDescending<Alert> { it.isActive(now) }
                            .thenByDescending { idsHere.contains(it.id) }
                            .thenByDescending { it.intrinsicSignificance }
                            .thenBy { it.currentOrNextPeriod(now)?.start?.instant },
                    )
                    .map { DisplayAlert(it, !idsHere.contains(it.id)) }
                    .partition { it.alert.isActive(now) && !it.isDownstream }

            return DisplayAlerts(tier1, tier2)
        }
    }
}
