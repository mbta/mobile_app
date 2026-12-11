package com.mbta.tid.mbta_app.history

import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.serialization.Serializable

@Serializable
public class VisitHistory {
    internal companion object {
        const val RETRIEVE_COUNT = 10
        val SAVE_DURATION = DateTimeUnit.DAY * 30
        const val SUGGEST_FAVORITE_COUNT = 3
    }

    public enum class AfterAddAction {
        SuggestFavoriteIfNotAlready,
    }

    private var visits: MutableList<Visit> = mutableListOf()
    private var dismissedRouteStops: Set<Pair<LineOrRoute.Id, String>> = setOf()

    private fun pruneOutdated(stopId: String, date: LocalDate) {
        visits.removeAll {
            val itDate = it.date
            (itDate == null && it.stopId == stopId) ||
                (itDate != null && itDate < date.minus(1, SAVE_DURATION))
        }
    }

    public fun addStopOverview(
        stopId: String,
        date: LocalDate = EasternTimeInstant.now().local.date,
    ) {
        val visit = Visit.StopOverviewVisit(stopId, date)
        visits.remove(visit)
        visits.add(0, visit)
        pruneOutdated(stopId, date)
    }

    public fun addRouteStop(
        routeId: LineOrRoute.Id,
        stopId: String,
        date: LocalDate = EasternTimeInstant.now().local.date,
    ): AfterAddAction? {
        val visit = Visit.RouteStopVisit(routeId, stopId, date)
        val alreadyContained = visits.remove(visit)
        visits.add(0, visit)
        pruneOutdated(stopId, date)
        if (
            !alreadyContained &&
                Pair(visit.routeId, visit.stopId) !in dismissedRouteStops &&
                visits.count {
                    it is Visit.RouteStopVisit &&
                        it.routeId == visit.routeId &&
                        it.stopId == visit.stopId
                } >= SUGGEST_FAVORITE_COUNT
        ) {
            return AfterAddAction.SuggestFavoriteIfNotAlready
        } else {
            return null
        }
    }

    internal fun latestStopIds(n: Int = RETRIEVE_COUNT): List<String> {
        return visits.map { it.stopId }.distinct().take(n)
    }

    internal fun dismissFavoriteSuggestion(routeId: LineOrRoute.Id, stopId: String) {
        dismissedRouteStops += Pair(routeId, stopId)
    }
}
