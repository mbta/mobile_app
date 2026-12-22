package com.mbta.tid.mbta_app.model.stopOverviewPage

import com.mbta.tid.mbta_app.model.Line
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteStopDirection
import com.mbta.tid.mbta_app.model.response.GlobalResponse

public sealed class PillFilter {
    public abstract val id: LineOrRoute.Id

    public data class ByRoute(val route: Route, val line: Line?) : PillFilter() {
        override val id: Route.Id
            get() = route.id
    }

    public data class ByLine(val line: Line) : PillFilter() {
        override val id: Line.Id
            get() = line.id
    }

    public companion object {
        public fun favoriteIds(
            routeCards: List<RouteCardData>,
            isFavorite: (RouteStopDirection) -> Boolean?,
        ): Set<LineOrRoute.Id> =
            routeCards
                .filter { card -> card.routeStopDirections.any { isFavorite(it) == true } }
                .map { it.lineOrRoute.id }
                .toSet()

        public fun favoritesFirst(
            pills: List<PillFilter>,
            favoriteIds: Set<LineOrRoute.Id>,
        ): List<PillFilter> = pills.sortedByDescending { it.id in favoriteIds }

        public fun from(lineOrRoute: LineOrRoute, global: GlobalResponse?): PillFilter =
            when (lineOrRoute) {
                is LineOrRoute.Line -> ByLine(lineOrRoute.line)
                is LineOrRoute.Route ->
                    ByRoute(lineOrRoute.route, global?.getLine(lineOrRoute.route.lineId))
            }

        public fun fromRouteCards(
            routeCardData: List<RouteCardData>,
            global: GlobalResponse?,
        ): List<PillFilter> = routeCardData.map { from(it.lineOrRoute, global) }
    }
}

public class PillCallbacks(
    public val onTapRoutePill: (PillFilter) -> Unit,
    public val onClearFilter: (() -> Unit)?,
    public val multiSelection: Set<LineOrRoute.Id>?,
) {
    public constructor() : this({}, {}, emptySet())
}
