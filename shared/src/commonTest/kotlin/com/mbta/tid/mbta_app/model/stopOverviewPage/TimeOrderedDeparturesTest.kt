package com.mbta.tid.mbta_app.model.stopOverviewPage

import com.mbta.tid.mbta_app.model.Alert
import com.mbta.tid.mbta_app.model.Alert.InformedEntity.Activity
import com.mbta.tid.mbta_app.model.Direction
import com.mbta.tid.mbta_app.model.Line
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteStopDirection
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.RouteStopPageFilters
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.TripDetailsFilter
import com.mbta.tid.mbta_app.model.UpcomingFormat
import com.mbta.tid.mbta_app.model.UpcomingTrip
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.TestData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class TimeOrderedDeparturesTest {
    private val now = EasternTimeInstant.now()
    private val objects = ObjectCollectionBuilder()
    private val stop = objects.stop()
    private val red = objects.route {
        id = "Red"
        type = RouteType.HEAVY_RAIL
    }

    private val orange = objects.route {
        id = "Orange"
        type = RouteType.HEAVY_RAIL
    }
    private val bus = objects.route {
        id = "1"
        type = RouteType.BUS
    }

    private fun predicted(route: Route, minutes: Int, headsign: String = "Dest"): UpcomingTrip {
        val trip = objects.trip {
            routeId = route.id.idText
            this.headsign = headsign
        }
        val schedule = objects.schedule {
            this.trip = trip
            stopId = stop.id
            departureTime = now + minutes.minutes
        }
        val prediction = objects.prediction {
            this.trip = trip
            stopId = stop.id
            departureTime = now + minutes.minutes
        }
        return objects.upcomingTrip(schedule, prediction)
    }

    private fun scheduled(route: Route, minutes: Int): UpcomingTrip {
        val trip = objects.trip { routeId = route.id.idText }
        val schedule = objects.schedule {
            this.trip = trip
            stopId = stop.id
            departureTime = now + minutes.minutes
        }
        return objects.upcomingTrip(schedule)
    }

    private fun leaf(
        route: Route,
        directionId: Int,
        upcomingTrips: List<UpcomingTrip>,
        alertsHere: List<Alert> = emptyList(),
    ) =
        RouteCardData.Leaf(
            lineOrRoute = LineOrRoute.Route(route),
            stop = stop,
            direction = Direction(directionId, route),
            routePatterns = emptyList(),
            stopIds = setOf(stop.id),
            upcomingTrips = upcomingTrips.sorted(),
            alertsHere = alertsHere,
            allDataLoaded = true,
            hasSchedulesToday = true,
            subwayServiceStartTime = null,
            alertsDownstream = emptyList(),
            context = RouteCardData.Context.StopOverview,
        )

    private fun card(route: Route, vararg leaves: RouteCardData.Leaf) =
        RouteCardData(
            LineOrRoute.Route(route),
            listOf(RouteCardData.RouteStopData(route, stop, leaves.toList())),
            now,
        )

    private fun build(
        cards: List<RouteCardData>,
        selected: Set<LineOrRoute.Id> = emptySet(),
        favorites: Set<RouteStopDirection> = emptySet(),
    ) = TimeOrderedDepartures.build(cards, selected, favorites, GlobalResponse(objects), now)

    @Test
    fun `shows trips scheduled on multiple routes once under their own route`() {
        val franklin = objects.route {
            id = "CR-Franklin"
            type = RouteType.COMMUTER_RAIL
        }
        val fairmount = objects.route {
            id = "CR-Fairmount"
            type = RouteType.COMMUTER_RAIL
        }
        val trip = objects.trip { routeId = franklin.id.idText }
        val franklinSchedule = objects.schedule {
            this.trip = trip
            stopId = stop.id
            stopSequence = 0
            departureTime = now + 10.minutes
        }
        val fairmountSchedule = objects.schedule {
            this.trip = trip
            routeId = fairmount.id.idText
            stopId = stop.id
            stopSequence = 0
            departureTime = now + 10.minutes
        }
        val franklinTrip = objects.upcomingTrip(franklinSchedule)
        val fairmountTrip = objects.upcomingTrip(fairmountSchedule)
        val cards =
            listOf(
                card(fairmount, leaf(fairmount, 0, listOf(fairmountTrip))),
                card(franklin, leaf(franklin, 0, listOf(franklinTrip))),
            )

        val result = build(cards)
        assertEquals(listOf(franklin.id), result.departures.map { it.route.id })

        val fairmountOnly = build(cards, selected = setOf(fairmount.id))
        assertEquals(listOf(fairmount.id), fairmountOnly.departures.map { it.route.id })
    }

    @Test
    fun `interleaves departures from all routes and directions by time`() {
        val red0 = predicted(red, 3, "Ashmont")
        val red1 = predicted(red, 8, "Alewife")
        val bus0a = predicted(bus, 1, "Harvard")
        val bus0b = predicted(bus, 12, "Harvard")

        val result =
            build(
                listOf(
                    card(red, leaf(red, 0, listOf(red0)), leaf(red, 1, listOf(red1))),
                    card(bus, leaf(bus, 0, listOf(bus0a, bus0b))),
                ),
            )

        assertEquals(
            listOf(bus0a, red0, red1, bus0b).map { it.trip.id },
            result.departures.map { it.formatted.trip.trip.id },
        )
        assertEquals(
            listOf("Harvard", "Ashmont", "Alewife", "Harvard"),
            result.departures.map { it.headsign },
        )
        assertEquals(listOf(0, 0, 1, 0), result.departures.map { it.direction.id })
        assertEquals(emptyList(), result.noDepartures)
    }

    @Test
    fun `hides subway schedules but shows bus schedules`() {
        val redScheduled = scheduled(red, 5)
        val busScheduled = scheduled(bus, 6)

        val result =
            build(
                listOf(
                    card(red, leaf(red, 0, listOf(predicted(red, 2), redScheduled))),
                    card(bus, leaf(bus, 0, listOf(busScheduled))),
                ),
            )

        val tripIds = result.departures.map { it.formatted.trip.trip.id }
        assertFalse(redScheduled.trip.id in tripIds)
        assertTrue(busScheduled.trip.id in tripIds)
    }

    @Test
    fun `routes with nothing to show are listed separately`() {
        val result =
            build(
                listOf(
                    card(red, leaf(red, 0, listOf(predicted(red, 2)))),
                    card(orange, leaf(orange, 0, listOf(scheduled(orange, 2)))),
                    card(bus, leaf(bus, 0, emptyList())),
                ),
            )

        assertEquals(1, result.departures.size)

        val predictionsUnavailable = result.predictionsUnavailable.single()
        assertEquals(LineOrRoute.Route(orange), predictionsUnavailable.lineOrRoute)
        assertEquals(
            UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.PredictionsUnavailable),
            predictionsUnavailable.format,
        )

        val noDepartures = result.noDepartures.single()
        assertEquals(LineOrRoute.Route(bus), noDepartures.lineOrRoute)
        assertEquals(
            UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.ServiceEndedToday),
            noDepartures.format,
        )
    }

    @Test
    fun `branched route split between departures and unavailable and no service`() {
        val objects = TestData.clone()
        val lineOrRoute =
            LineOrRoute.Line(
                objects.getLine("line-Green"),
                routes =
                    setOf(
                        objects.getRoute("Green-B"),
                        objects.getRoute("Green-C"),
                        objects.getRoute("Green-D"),
                    ),
            )
        val patterns =
            objects.routePatterns.values.filter { it.routeId.idText.startsWith("Green-") }
        val stop = objects.getStop("place-pktrm")
        val result =
            TimeOrderedDepartures.build(
                listOf(
                    RouteCardData(
                        lineOrRoute,
                        listOf(
                            RouteCardData.RouteStopData(
                                lineOrRoute,
                                stop,
                                listOf(
                                    RouteCardData.Leaf(
                                        lineOrRoute = lineOrRoute,
                                        stop = stop,
                                        direction = Direction(0, lineOrRoute.sortRoute),
                                        routePatterns = patterns.filter { it.directionId == 0 },
                                        stopIds = setOf(stop.id),
                                        upcomingTrips =
                                            listOf(
                                                UpcomingTrip(
                                                    trip =
                                                        objects.getTrip("canonical-Green-B-C1-0"),
                                                    prediction =
                                                        objects.prediction {
                                                            trip =
                                                                objects.getTrip(
                                                                    "canonical-Green-B-C1-0",
                                                                )
                                                            stopId = "place-pktrm"
                                                            directionId = 0
                                                            departureTime = now.plus(2.minutes)
                                                        },
                                                ),
                                                UpcomingTrip(
                                                    trip =
                                                        objects.getTrip("canonical-Green-C-C1-0"),
                                                    schedule =
                                                        objects.schedule {
                                                            trip =
                                                                objects.getTrip(
                                                                    "canonical-Green-C-C1-0",
                                                                )
                                                            stopId = "place-pktrm"
                                                            departureTime = now.plus(5.minutes)
                                                        },
                                                ),
                                            ),
                                        alertsHere =
                                            listOf(
                                                objects.alert {
                                                    effect = Alert.Effect.Suspension
                                                    informedEntity(
                                                        activities =
                                                            listOf(
                                                                Activity.Board,
                                                                Activity.Exit,
                                                                Activity.Ride,
                                                            ),
                                                        0,
                                                        route = "Green-D",
                                                    )
                                                },
                                            ),
                                        allDataLoaded = true,
                                        hasSchedulesToday = true,
                                        subwayServiceStartTime = null,
                                        alertsDownstream = emptyList(),
                                        context = RouteCardData.Context.StopOverview,
                                    ),
                                ),
                            ),
                        ),
                        now,
                    ),
                ),
                emptySet(),
                emptySet(),
                GlobalResponse(objects),
                now,
            )

        assertEquals(objects.getRoute("Green-B"), result.departures.single().route)
        assertEquals(
            objects.getRoute("Green-C"),
            result.predictionsUnavailable.single().displayRoute,
        )
        assertEquals(objects.getRoute("Green-D"), result.noDepartures.single().displayRoute)
    }

    @Test
    fun `excludes trips from routes with a major disruption`() {
        val alert = objects.alert { effect = Alert.Effect.Suspension }
        val result =
            build(
                listOf(
                    card(red, leaf(red, 0, listOf(predicted(red, 2)), alertsHere = listOf(alert))),
                    card(bus, leaf(bus, 0, listOf(predicted(bus, 3)))),
                ),
            )

        assertEquals(listOf(bus.id), result.departures.map { it.route.id })
        val format = result.noDepartures.single().format
        assertTrue(format is UpcomingFormat.Disruption)
    }

    @Test
    fun `filters to selected routes and ignores selections not at this stop`() {
        val cards =
            listOf(
                card(red, leaf(red, 0, listOf(predicted(red, 2)))),
                card(bus, leaf(bus, 0, listOf(predicted(bus, 3)))),
            )
        val otherRoute = Route.Id("other")

        val result = build(cards, selected = setOf(bus.id, otherRoute))

        assertEquals(listOf(bus.id), result.departures.map { it.route.id })
        assertEquals(setOf<LineOrRoute.Id>(bus.id), result.selectedRouteIds)
        assertEquals(2, result.filterOptions.size)

        val unselected = build(cards, selected = setOf(otherRoute))
        assertEquals(2, unselected.departures.size)
        assertEquals(emptySet(), unselected.selectedRouteIds)
    }

    @Test
    fun `toggling a route filter clears it once every route is selected`() {
        val cards =
            listOf(
                card(red, leaf(red, 0, listOf(predicted(red, 2)))),
                card(bus, leaf(bus, 0, listOf(predicted(bus, 3)))),
            )
        val redFilter = PillFilter.ByRoute(red, null)
        val busFilter = PillFilter.ByRoute(bus, null)

        assertEquals(
            setOf<LineOrRoute.Id>(red.id),
            TimeOrderedDepartures.toggledRouteFilter(build(cards), redFilter),
        )
        assertEquals(
            emptySet(),
            TimeOrderedDepartures.toggledRouteFilter(build(cards, setOf(red.id)), busFilter),
        )
        assertEquals(
            setOf<LineOrRoute.Id>(bus.id),
            TimeOrderedDepartures.toggledRouteFilter(
                build(cards, setOf(red.id, bus.id)),
                redFilter,
            ),
        )
    }

    @Test
    fun `sorts favorite routes first in filter options`() {
        val cards =
            listOf(
                card(red, leaf(red, 0, listOf(predicted(red, 2)))),
                card(bus, leaf(bus, 0, listOf(predicted(bus, 3)))),
            )

        assertEquals(
            listOf(
                TimeOrderedDepartures.FilterOption(LineOrRoute.Route(bus), true),
                TimeOrderedDepartures.FilterOption(LineOrRoute.Route(red), false),
            ),
            build(cards, favorites = setOf(RouteStopDirection(bus.id, stop.id, 0))).filterOptions,
        )
    }

    @Test
    fun `favorite pills match this stop and direction and sort first`() {
        val line = objects.line()
        val lineOrRoute = LineOrRoute.Line(line, setOf(bus))
        val lineLeaf = leaf(bus, 1, emptyList()).copy(lineOrRoute = lineOrRoute)
        val cards =
            listOf(
                card(red, leaf(red, 0, emptyList())),
                RouteCardData(
                    lineOrRoute,
                    listOf(RouteCardData.RouteStopData(lineOrRoute, stop, listOf(lineLeaf))),
                    now,
                ),
            )
        val favorites =
            setOf(
                RouteStopDirection(red.id, "another-stop", 0),
                RouteStopDirection(red.id, stop.id, 1),
                lineLeaf.routeStopDirection,
            )
        val favoriteIds =
            build(cards, favorites = favorites)
                .filterOptions
                .filter { it.isFavorite }
                .map { it.lineOrRoute.id }
                .toSet()
        val redPill = PillFilter.ByRoute(red, null)
        val linePill = PillFilter.ByLine(line)

        assertEquals(setOf<LineOrRoute.Id>(line.id), favoriteIds)
        assertEquals(
            listOf(linePill, redPill),
            PillFilter.favoritesFirst(listOf(redPill, linePill), favoriteIds),
        )
    }

    @Test
    fun `flags later subway trips without predictions`() {
        val withLater =
            build(listOf(card(red, leaf(red, 0, listOf(predicted(red, 2), scheduled(red, 20))))))
        assertTrue(withLater.departures.single().showLaterPredictionsUnavailable)

        val withoutLater = build(listOf(card(red, leaf(red, 0, listOf(predicted(red, 2))))))
        assertFalse(withoutLater.departures.single().showLaterPredictionsUnavailable)
    }

    @Test
    fun `later predictions marker follows the last predicted trip in each direction`() {
        val early = predicted(red, 2)
        val late = predicted(red, 8)
        val otherDirection = predicted(red, 5)
        val result =
            build(
                listOf(
                    card(
                        red,
                        leaf(red, 0, listOf(early, late, scheduled(red, 20))),
                        leaf(red, 1, listOf(otherDirection, scheduled(red, 25))),
                    ),
                ),
            )

        assertEquals(
            setOf(late.id, otherDirection.id),
            result.departures
                .filter { it.showLaterPredictionsUnavailable }
                .map { it.formatted.id }
                .toSet(),
        )
    }

    @Test
    fun `later prediction markers are scoped to each leaf`() {
        val laterDeparture = predicted(red, 8)
        val earlierDeparture = predicted(red, 2)
        val result =
            build(
                listOf(
                    card(
                        red,
                        leaf(red, 0, listOf(laterDeparture, scheduled(red, 20))),
                        leaf(red, 1, listOf(earlierDeparture)),
                        leaf(red, 0, listOf(scheduled(red, 30))),
                    ),
                ),
            )

        assertEquals(
            listOf(laterDeparture.id),
            result.departures.filter { it.showLaterPredictionsUnavailable }.map { it.formatted.id },
        )
    }

    @Test
    fun `departure provides route stop filters for navigation`() {
        val upcoming = predicted(red, 2)
        val departure = build(listOf(card(red, leaf(red, 1, listOf(upcoming))))).departures.single()

        assertEquals(
            RouteStopPageFilters(
                stop.id,
                RouteStopFilter(red.id, 1),
                TripDetailsFilter(upcoming.trip.id, null, upcoming.stopSequence),
            ),
            departure.routeStopPageFilters,
        )
    }
}
