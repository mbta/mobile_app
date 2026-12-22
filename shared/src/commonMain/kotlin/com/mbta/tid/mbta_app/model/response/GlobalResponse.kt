package com.mbta.tid.mbta_app.model.response

import co.touchlab.skie.configuration.annotations.DefaultArgumentInterop
import com.mbta.tid.mbta_app.kdTree.KdTree
import com.mbta.tid.mbta_app.model.Alert
import com.mbta.tid.mbta_app.model.Facility
import com.mbta.tid.mbta_app.model.Line
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.LocationType
import com.mbta.tid.mbta_app.model.Matcher
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.RoutePattern
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.Stop
import com.mbta.tid.mbta_app.model.Trip
import com.mbta.tid.mbta_app.model.greenRoutes
import com.mbta.tid.mbta_app.model.routeDetailsPage.RoutePickerPath
import com.mbta.tid.mbta_app.model.silverRoutes
import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.native.ShouldRefineInSwift
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
public data class GlobalResponse
internal constructor(
    internal val facilities: Map<String, Facility>,
    internal val lines: Map<Line.Id, Line>,
    @SerialName("pattern_ids_by_stop") internal val patternIdsByStop: Map<String, List<String>>,
    internal val routes: Map<Route.Id, Route>,
    @SerialName("route_patterns") internal val routePatterns: Map<String, RoutePattern>,
    internal val stops: Map<String, Stop>,
    internal val trips: Map<String, Trip>,
    @SerialName("stop_blocklist") internal val stopBlocklist: List<String> = emptyList(),
) {
    public constructor(
        objects: ObjectCollectionBuilder,
    ) : this(
        objects.facilities.toMap(),
        objects.lines.toMap(),
        objects.routePatterns
            .flatMap {
                objects.trips[it.value.representativeTripId]?.stopIds?.map { stopId ->
                    stopId to it.key
                } ?: emptyList()
            }
            .groupBy({ it.first }, { it.second }),
        objects.routes.toMap(),
        objects.routePatterns.toMap(),
        objects.stops.toMap(),
        objects.trips.toMap(),
        emptyList(),
    )

    @DefaultArgumentInterop.Enabled
    public constructor(
        objects: ObjectCollectionBuilder,
        patternIdsByStop: Map<String, List<String>>,
        stopBlocklist: List<String> = emptyList(),
    ) : this(
        objects.facilities.toMap(),
        objects.lines.toMap(),
        patternIdsByStop.toMap(),
        objects.routes.toMap(),
        objects.routePatterns.toMap(),
        objects.stops.toMap(),
        objects.trips.toMap(),
        stopBlocklist,
    )

    private operator fun plus(other: GlobalResponse) =
        GlobalResponse(
            facilities = facilities + other.facilities,
            lines = lines + other.lines,
            patternIdsByStop =
                (patternIdsByStop.keys + other.patternIdsByStop.keys).associateWith {
                    patternIdsByStop[it].orEmpty() + other.patternIdsByStop[it].orEmpty()
                },
            routes = routes + other.routes,
            routePatterns = routePatterns + other.routePatterns,
            stops = stops + other.stops,
            trips = trips + other.trips,
            stopBlocklist = stopBlocklist + other.stopBlocklist,
        )

    @Transient
    internal val leafStopsKdTree =
        KdTree(
            stops.values
                .filter {
                    it.locationType in setOf(LocationType.STOP, LocationType.STATION) &&
                        it.vehicleType != null
                }
                .map { it.id to it.position },
        )

    @Transient
    /** lines with their associated non-shuttle routes */
    internal val routesByLineId: Map<Line.Id, List<Route>> =
        routes.values.filter { it.lineId != null && !it.isShuttle }.groupBy { it.lineId!! }

    internal fun getFacility(facilityId: String?) = facilities[facilityId]

    public fun getRoute(routeId: Route.Id?): Route? = routes[routeId]

    public fun getRoutesForPicker(path: RoutePickerPath): List<LineOrRoute> =
        routes.values
            .filter {
                it.isListedRoute &&
                    when (path) {
                        is RoutePickerPath.Root ->
                            it.type in setOf(RouteType.LIGHT_RAIL, RouteType.HEAVY_RAIL)

                        is RoutePickerPath.Bus -> it.type == RouteType.BUS && !it.isShuttle
                        is RoutePickerPath.Silver -> it.id in silverRoutes
                        is RoutePickerPath.CommuterRail -> it.type == RouteType.COMMUTER_RAIL
                        is RoutePickerPath.Ferry -> it.type == RouteType.FERRY
                    }
            }
            .sortedBy {
                // We want to include silver line routes on the bus picker page so that they show
                // up in search, but since it has its own top level section, sort them to the bottom
                when (path) {
                    is RoutePickerPath.Bus ->
                        if (it.id in silverRoutes) it.sortOrder + 100000 else it.sortOrder
                    else -> it.sortOrder
                }
            }
            .mapNotNull { route ->
                if (route.id in greenRoutes) {
                    this.getLine(route.lineId)?.let { line ->
                        LineOrRoute.Line(
                            line,
                            routes = routesByLineId[line.id]?.toSet() ?: emptySet(),
                        )
                    }
                } else {
                    LineOrRoute.Route(route)
                }
            }
            .distinct()

    public fun getStop(stopId: String?): Stop? = stops[stopId]

    public fun getLine(lineId: Line.Id?): Line? =
        if (lineId != null) {
            lines[lineId]
        } else {
            null
        }

    public fun getLineOrRoute(lineOrRouteId: LineOrRoute.Id): LineOrRoute? {
        val route = this.getRoute(lineOrRouteId as? Route.Id)
        val line = this.getLine(lineOrRouteId as? Line.Id) ?: this.getLine(route?.lineId)
        return when {
            line != null && line.isGrouped ->
                LineOrRoute.Line(line, this.routesByLineId[line.id].orEmpty().toSet())

            route != null -> LineOrRoute.Route(route)
            else -> null
        }
    }

    internal fun getPatternsFor(stopId: String): List<RoutePattern> {
        val stop = stops[stopId] ?: return emptyList()
        val stopIds = stop.childStopIds + listOf(stopId)
        val patternIds = stopIds.flatMap { patternIdsByStop[it] ?: emptyList() }
        return patternIds.mapNotNull { routePatterns[it] }
    }

    public fun getPatternsFor(stopId: String, lineOrRoute: LineOrRoute): List<RoutePattern> {
        val stop = stops[stopId] ?: return emptyList()
        val stopIds = stop.childStopIds + listOf(stopId)
        val patternIds = stopIds.flatMap { patternIdsByStop[it] ?: emptyList() }
        return patternIds
            .mapNotNull { routePatterns[it] }
            .filter { lineOrRoute.containsRoute(it.routeId) }
    }

    internal fun getPatternsFor(stopId: String, routeId: Route.Id): List<RoutePattern> {
        return getPatternsFor(stopId).filter { it.routeId == routeId }
    }

    public fun getPatternsFor(routeId: Route.Id, directionId: Int): List<RoutePattern> {
        return routePatterns.values.filter {
            it.routeId == routeId && directionId == it.directionId
        }
    }

    internal fun getTypicalRoutesFor(stopId: String): List<Route> {
        return getPatternsFor(stopId)
            .mapNotNull { routePattern ->
                if (routePattern.typicality != RoutePattern.Typicality.Typical) {
                    return@mapNotNull null
                }
                routes[routePattern.routeId]
            }
            .distinct()
    }

    internal fun getAllRoutesFor(stopId: String): List<Route> {
        return getPatternsFor(stopId)
            .mapNotNull { routePattern -> routes[routePattern.routeId] }
            .distinct()
    }

    public fun getAlertAffectedStops(alert: Alert?, routes: List<Route>?): List<Stop>? {
        if (alert == null || routes == null) return null
        val routeEntities = alert.matchingEntities { entity ->
            entity.matches(
                routeId = Matcher.AnyOf(routes.map { it.id }),
                routeType = Matcher.AnyOf(routes.map { it.type }),
            )
        }
        val parentStops = routeEntities.mapNotNull {
            this.stops[it.stop]?.resolveParent(this.stops)
        }
        return parentStops.distinct()
    }

    override fun toString(): String = "[GlobalResponse]"
}

@OptIn(ExperimentalObjCRefinement::class)
@ShouldRefineInSwift
public fun GlobalResponse?.isStopBlocklisted(stopId: String): Boolean =
    stopId in (this?.stopBlocklist.orEmpty()) ||
        this?.stops?.get(stopId)?.parentStationId in (this?.stopBlocklist.orEmpty())
