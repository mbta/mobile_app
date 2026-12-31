package com.mbta.tid.mbta_app.model

import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.routeStopPage.TileGroups
import com.mbta.tid.mbta_app.parametric.ParametricTest
import com.mbta.tid.mbta_app.parametric.parametricTest
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.TestData
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.atTime

class RouteCardDataLeafTest {
    private fun ParametricTest.anyNonScheduleBasedRouteType() =
        anyEnumValueExcept(RouteType.COMMUTER_RAIL, RouteType.FERRY)

    @Test
    fun `formats as alert with no trips and major alert`() = parametricTest {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val route = objects.route {
            id = "Red"
            type = anyNonScheduleBasedRouteType()
        }

        val alert = objects.alert {
            effect = Alert.Effect.Suspension
        }

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = null,
                UpcomingFormat.Disruption(alert, "alert-large-red-suspension"),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    emptyList(),
                    listOf(alert),
                    true,
                    true,
                    null,
                    emptyList(),
                    anyEnumValue(),
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `formats as ended with no trips but schedules and secondary alert`() = parametricTest {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()

        val cases =
            mapOf(
                objects.route { id = "Red" } to "alert-large-red-issue",
                objects.route { id = "Mattapan" } to "alert-large-mattapan-issue",
                objects.route { id = "Orange" } to "alert-large-orange-issue",
                objects.route { id = "Green-B" } to "alert-large-green-issue",
                objects.route { id = "Blue" } to "alert-large-blue-issue",
                objects.route { id = "741" } to "alert-large-silver-issue",
                objects.route { type = RouteType.COMMUTER_RAIL } to "alert-large-commuter-issue",
                objects.route { type = RouteType.FERRY } to "alert-large-ferry-issue",
                objects.route { type = RouteType.BUS } to "alert-large-bus-issue",
                objects.route { type = RouteType.HEAVY_RAIL } to "alert-borderless-issue",
            )

        val alert = objects.alert {
            effect = Alert.Effect.ServiceChange
        }

        val context: RouteCardData.Context = anyEnumValue()
        for ((route, icon) in cases) {
            assertEquals(
                LeafFormat.Single(
                    displayRoute = null,
                    headsign = null,
                    UpcomingFormat.NoTrips(
                        UpcomingFormat.NoTripsFormat.ServiceEndedToday,
                        UpcomingFormat.WarningAlert(icon),
                    ),
                ),
                RouteCardData.Leaf(
                        LineOrRoute.Route(route),
                        objects.stop(),
                        Direction(0, route),
                        emptyList(),
                        emptySet(),
                        emptyList(),
                        listOf(alert),
                        true,
                        true,
                        null,
                        emptyList(),
                        context,
                    )
                    .format(now, GlobalResponse(objects)),
            )
        }
    }

    @Test
    fun `formats as alert with trip and major alert`() = parametricTest {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val route = objects.route {
            id = "741"
            type = anyNonScheduleBasedRouteType()
        }

        val trip = objects.trip()
        val prediction = objects.prediction {
            this.trip = trip
            departureTime = now + 1.minutes
        }
        val upcomingTrip = objects.upcomingTrip(prediction)

        val alert = objects.alert {
            effect = Alert.Effect.Suspension
        }

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "",
                UpcomingFormat.Disruption(alert, "alert-large-silver-suspension"),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    listOf(upcomingTrip),
                    listOf(alert),
                    true,
                    true,
                    null,
                    emptyList(),
                    anyEnumValue(),
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `formats as Some with major alert affecting only one trip`() {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val route = objects.route {
            id = "CR-Worcester"
            type = RouteType.COMMUTER_RAIL
        }

        val trip = objects.trip()
        val prediction = objects.prediction {
            this.trip = trip
            departureTime = now + 5.minutes
        }
        val upcomingTrip = objects.upcomingTrip(prediction)

        val alert = objects.alert {
            effect = Alert.Effect.Suspension
            informedEntity =
                mutableListOf(
                    Alert.InformedEntity(
                        activities = listOf(Alert.InformedEntity.Activity.Board),
                        directionId = trip.directionId,
                        route = route.id,
                        trip = trip.id,
                    ),
                )
        }

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "",
                UpcomingFormat.Some(
                    trips =
                        listOf(
                            UpcomingFormat.Some.FormattedTrip(
                                upcomingTrip,
                                route.type,
                                TripInstantDisplay.Time(
                                    predictionTime = prediction.departureTime!!,
                                    last = true,
                                    headline = true,
                                ),
                                lastTrip = true,
                            ),
                        ),
                    warningAlert =
                        UpcomingFormat.WarningAlert(StopAlertState.Issue, MapStopRoute.COMMUTER),
                ),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    listOf(upcomingTrip),
                    listOf(alert),
                    true,
                    true,
                    null,
                    emptyList(),
                    RouteCardData.Context.NearbyTransit,
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `formats CR as prediction in past with status`() {
        val now = EasternTimeInstant.now()
        val predictionTime = now - 2.minutes
        val status = "foo"

        val objects = ObjectCollectionBuilder()
        val route = objects.route { type = RouteType.COMMUTER_RAIL }

        val prediction = objects.prediction {
            trip = objects.trip()
            departureTime = predictionTime
            this.status = status
        }
        val upcomingTrip = objects.upcomingTrip(prediction)

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip,
                            route.type,
                            TripInstantDisplay.TimeWithStatus(
                                predictionTime,
                                status,
                                true,
                                headline = true,
                            ),
                            lastTrip = true,
                        ),
                    ),
                    warningAlert = null,
                ),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    listOf(upcomingTrip),
                    emptyList(),
                    true,
                    true,
                    null,
                    emptyList(),
                    RouteCardData.Context.RouteStop,
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `formats CR as schedule in past with status if prediction has null time`() {
        val now = EasternTimeInstant.now()
        val scheduleTime = now - 2.minutes
        val status = "foo"

        val objects = ObjectCollectionBuilder()
        val route = objects.route { type = RouteType.COMMUTER_RAIL }

        val schedule = objects.schedule {
            trip = objects.trip()
            departureTime = scheduleTime
        }
        val prediction =
            objects.prediction(schedule) {
                departureTime = null
                this.status = status
            }
        val upcomingTrip = objects.upcomingTrip(schedule, prediction)

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip,
                            route.type,
                            TripInstantDisplay.ScheduleTimeWithStatusColumn(
                                scheduleTime,
                                status,
                                true,
                                headline = true,
                            ),
                            lastTrip = true,
                        ),
                    ),
                    warningAlert = null,
                ),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    listOf(upcomingTrip),
                    emptyList(),
                    true,
                    true,
                    null,
                    emptyList(),
                    RouteCardData.Context.RouteStop,
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `preserves trip alongside secondary alert`() = parametricTest {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val route = objects.route { type = RouteType.BUS }

        val trip = objects.trip()
        val prediction = objects.prediction {
            this.trip = trip
            departureTime = now + 1.minutes
        }
        val upcomingTrip = objects.upcomingTrip(prediction)

        val alert = objects.alert {
            effect = Alert.Effect.ServiceChange
        }

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip,
                            route.type,
                            TripInstantDisplay.Minutes(1, true),
                            lastTrip = true,
                        ),
                    ),
                    UpcomingFormat.WarningAlert("alert-large-bus-issue"),
                ),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    listOf(upcomingTrip),
                    listOf(alert),
                    true,
                    true,
                    null,
                    emptyList(),
                    anyEnumValue(),
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `includes downstream alert as secondary alert`() = parametricTest {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val route = objects.route { type = RouteType.BUS }

        val trip = objects.trip()
        val prediction = objects.prediction {
            this.trip = trip
            departureTime = now + 1.minutes
        }
        val upcomingTrip = objects.upcomingTrip(prediction)

        val alert = objects.alert { effect = Alert.Effect.Shuttle }

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip,
                            route.type,
                            TripInstantDisplay.Minutes(1, true),
                            lastTrip = true,
                        ),
                    ),
                    UpcomingFormat.WarningAlert("alert-large-bus-issue"),
                ),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    listOf(upcomingTrip),
                    emptyList(),
                    true,
                    true,
                    null,
                    listOf(alert),
                    anyEnumValue(),
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `formats as ended with no trips but schedules and no alert`() = parametricTest {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val route = objects.route { type = anyNonScheduleBasedRouteType() }

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = null,
                UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.ServiceEndedToday),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    emptyList(),
                    emptyList(),
                    true,
                    true,
                    null,
                    emptyList(),
                    anyEnumValue(),
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `formats as subway early morning when after 3 30 and subway service hasn't started`() =
        parametricTest {
            val now = EasternTimeInstant(2026, Month.JUNE, 18, 3, 31)
            val serviceStart = now + 10.minutes

            val objects = ObjectCollectionBuilder()
            val route = objects.route { type = anyOf(RouteType.HEAVY_RAIL, RouteType.LIGHT_RAIL) }

            assertEquals(
                LeafFormat.Single(
                    displayRoute = null,
                    headsign = null,
                    UpcomingFormat.NoTrips(
                        UpcomingFormat.NoTripsFormat.SubwayEarlyMorning(serviceStart),
                    ),
                ),
                RouteCardData.Leaf(
                        LineOrRoute.Route(route),
                        objects.stop(),
                        Direction(0, route),
                        emptyList(),
                        emptySet(),
                        emptyList(),
                        emptyList(),
                        true,
                        true,
                        serviceStart,
                        emptyList(),
                        anyEnumValue(),
                    )
                    .format(now, GlobalResponse(objects)),
            )
        }

    @Test
    fun `formats as none with subway schedules but no predictions and no alert`() = parametricTest {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val route = objects.route { type = anyOf(RouteType.LIGHT_RAIL, RouteType.HEAVY_RAIL) }
        val pattern =
            objects.routePattern(route) {
                representativeTrip { headsign = "headsign" }
                typicality = RoutePattern.Typicality.Typical
            }
        val schedule = objects.schedule {
            trip = objects.trip(pattern)
            departureTime = now + 2.minutes
        }
        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "headsign",
                UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.PredictionsUnavailable),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    listOf(objects.upcomingTrip(schedule)),
                    emptyList(),
                    true,
                    true,
                    null,
                    emptyList(),
                    anyEnumValue(),
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `formats branched with alert on one branch and no predictions on the other`() =
        parametricTest {
            val now = EasternTimeInstant.now()

            val objects = ObjectCollectionBuilder()
            val route = objects.route { type = anyOf(RouteType.LIGHT_RAIL, RouteType.HEAVY_RAIL) }
            val stop = objects.stop { childStopIds = listOf("childPlatform1", "childPlatform2") }
            val patternTypicalA =
                objects.routePattern(route) {
                    typicality = RoutePattern.Typicality.Typical
                    directionId = 0
                    representativeTrip {
                        headsign = "A"
                        stopIds = listOf("childPlatform1")
                    }
                }
            val patternTypicalB =
                objects.routePattern(route) {
                    typicality = RoutePattern.Typicality.Typical
                    directionId = 0
                    representativeTrip {
                        headsign = "B"
                        stopIds = listOf("childPlatform2")
                    }
                }
            val patternAtypicalA =
                objects.routePattern(route) {
                    typicality = RoutePattern.Typicality.Atypical
                    directionId = 0
                    representativeTrip {
                        headsign = "A"
                        stopIds = listOf("childPlatform1")
                    }
                }
            val schedule = objects.schedule {
                trip = objects.trip(patternAtypicalA)
                departureTime = now + 2.minutes
            }
            val alert = objects.alert {
                effect = Alert.Effect.Shuttle
                cause = Alert.Cause.Maintenance
                informedEntity(
                    directionId = 0,
                    route = route.id.toString(),
                    stop = "childPlatform2",
                )
            }
            assertEquals(
                LeafFormat.branched {
                    branchRow(
                        null,
                        "A",
                        UpcomingFormat.NoTrips(
                            noTripsFormat = UpcomingFormat.NoTripsFormat.PredictionsUnavailable,
                        ),
                    )
                    branchRow(
                        null,
                        "B",
                        UpcomingFormat.Disruption(alert, "alert-borderless-shuttle"),
                    )
                },
                RouteCardData.Leaf(
                        LineOrRoute.Route(route),
                        stop,
                        Direction(0, route),
                        listOf(patternTypicalA, patternTypicalB, patternAtypicalA),
                        setOf(stop.id) + stop.childStopIds,
                        listOf(objects.upcomingTrip(schedule)),
                        listOf(alert),
                        true,
                        mapOf(
                            patternTypicalA.id to false,
                            patternAtypicalA.id to true,
                            patternTypicalB.id to false,
                        ),
                        null,
                        emptyList(),
                        anyEnumValue(),
                    )
                    .format(now, GlobalResponse(objects)),
            )
        }

    @Test
    fun `formats as none with Silver Line schedules but no predictions and no alert`() =
        parametricTest {
            val now = EasternTimeInstant.now()

            val objects = ObjectCollectionBuilder()
            val route = objects.route {
                type = RouteType.BUS
                id = anyOfList(silverRoutes.toList()).idText
            }
            val pattern =
                objects.routePattern(route) {
                    representativeTrip { headsign = "headsign" }
                    typicality = RoutePattern.Typicality.Typical
                }
            val schedule = objects.schedule {
                trip = objects.trip(pattern)
                departureTime = now + 2.minutes
            }
            assertEquals(
                LeafFormat.Single(
                    displayRoute = null,
                    headsign = "headsign",
                    UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.PredictionsUnavailable),
                ),
                RouteCardData.Leaf(
                        LineOrRoute.Route(route),
                        objects.stop(),
                        Direction(0, route),
                        emptyList(),
                        emptySet(),
                        listOf(objects.upcomingTrip(schedule)),
                        emptyList(),
                        true,
                        true,
                        null,
                        emptyList(),
                        anyEnumValue(),
                    )
                    .format(now, GlobalResponse(objects)),
            )
        }

    @Test
    fun `formats as loading if empty trips but still loading`() = parametricTest {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val route = objects.route { type = anyEnumValue() }
        val pattern = objects.routePattern(route)
        assertEquals(
            LeafFormat.Single(displayRoute = null, headsign = null, UpcomingFormat.Loading),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    listOf(pattern),
                    emptySet(),
                    emptyList(),
                    emptyList(),
                    false,
                    true,
                    null,
                    emptyList(),
                    anyEnumValue(),
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `skips trips that should be hidden`() = parametricTest {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val route = objects.route { type = anyNonScheduleBasedRouteType() }

        val trip1 = objects.trip()
        val trip2 = objects.trip()

        val prediction1 = objects.prediction {
            trip = trip1
            departureTime = null
        }
        val prediction2 = objects.prediction {
            trip = trip2
            departureTime = now + 5.minutes
        }

        val upcomingTrip1 = objects.upcomingTrip(prediction1)
        val upcomingTrip2 = objects.upcomingTrip(prediction2)
        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip2,
                            route.type,
                            TripInstantDisplay.Minutes(5, !route.type.isSubway()),
                            lastTrip = !route.type.isSubway(),
                        ),
                    ),
                    null,
                ),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    listOf(upcomingTrip1, upcomingTrip2),
                    listOf(),
                    true,
                    true,
                    null,
                    emptyList(),
                    anyEnumValue(),
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `format skips schedules on subway but keeps on non-subway`() = parametricTest {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val subwayRoute = objects.route { type = RouteType.LIGHT_RAIL }
        val busRoute = objects.route { type = RouteType.BUS }

        val trip1 = objects.trip()
        val trip2 = objects.trip()

        val schedule1 = objects.schedule {
            trip = trip1
            departureTime = now + 5.minutes
        }
        val prediction2 = objects.prediction {
            trip = trip2
            departureTime = now + 5.minutes
        }

        val upcomingTrip1 = objects.upcomingTrip(schedule1)
        val upcomingTrip2 = objects.upcomingTrip(prediction2)

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip2,
                            subwayRoute.type,
                            TripInstantDisplay.Minutes(5, false),
                            lastTrip = false,
                        ),
                    ),
                    null,
                ),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(subwayRoute),
                    objects.stop(),
                    Direction(0, subwayRoute),
                    emptyList(),
                    emptySet(),
                    listOf(upcomingTrip1, upcomingTrip2),
                    listOf(),
                    true,
                    true,
                    null,
                    emptyList(),
                    anyEnumValue(),
                )
                .format(now, GlobalResponse(objects)),
        )
        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip1,
                            busRoute.type,
                            TripInstantDisplay.ScheduleMinutes(5, false),
                            lastTrip = false,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip2,
                            busRoute.type,
                            TripInstantDisplay.Minutes(5, true),
                            lastTrip = true,
                        ),
                    ),
                    null,
                ),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(busRoute),
                    objects.stop(),
                    Direction(0, busRoute),
                    emptyList(),
                    emptySet(),
                    listOf(upcomingTrip1, upcomingTrip2),
                    listOf(),
                    true,
                    true,
                    null,
                    emptyList(),
                    anyEnumValue(),
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `format handles no schedules all day`() = parametricTest {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val route = objects.route { type = anyEnumValue() }

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = null,
                UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.NoSchedulesToday),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    emptyList(),
                    listOf(),
                    true,
                    false,
                    null,
                    emptyList(),
                    anyEnumValue(),
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    private object RedLine {
        private val objects = TestData.clone()

        fun objects() = objects.clone()

        val route = objects.getRoute("Red")
        val lineOrRoute = LineOrRoute.Route(route)

        object jfkUmass {
            val itself = objects.getStop("place-jfk")
            val south1 = objects.getStop("70085")
            val south2 = objects.getStop("70095")
            val north1 = objects.getStop("70086")
            val north2 = objects.getStop("70096")
        }

        val stopsBraintreeBranchSouth = listOf("70095", "70097", "70099", "70101", "70103", "70103")

        val ashmontSouth = objects.getRoutePattern("Red-1-0")
        val braintreeSouth = objects.getRoutePattern("Red-3-0")
        val ashmontNorth = objects.getRoutePattern("Red-1-1")
        val braintreeNorth = objects.getRoutePattern("Red-3-1")

        val global = GlobalResponse(objects)
    }

    @Test
    fun `formats Red Line southbound as branching showing next 3 trips`() = parametricTest {
        val objects = RedLine.objects()
        val now = EasternTimeInstant.now()
        val prediction1 = objects.prediction {
            arrivalTime = now + 1.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.ashmontSouth)
            stopId = RedLine.jfkUmass.south1.id
        }
        val prediction2 = objects.prediction {
            arrivalTime = now + 2.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.braintreeSouth)
            stopId = RedLine.jfkUmass.south2.id
        }
        val prediction3 = objects.prediction {
            arrivalTime = now + 9.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.ashmontSouth)
            stopId = RedLine.jfkUmass.south1.id
        }
        val prediction4 = objects.prediction {
            arrivalTime = now + 15.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.braintreeSouth)
            stopId = RedLine.jfkUmass.south2.id
        }

        assertEquals(
            LeafFormat.branched {
                branchRow(
                    "Ashmont",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction1),
                            RouteType.HEAVY_RAIL,
                            TripInstantDisplay.Approaching(false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
                branchRow(
                    "Braintree",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction2),
                            RouteType.HEAVY_RAIL,
                            TripInstantDisplay.Minutes(2, false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
                branchRow(
                    "Ashmont",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction3),
                            RouteType.HEAVY_RAIL,
                            TripInstantDisplay.Minutes(9, false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
            },
            RouteCardData.Leaf(
                    RedLine.lineOrRoute,
                    RedLine.jfkUmass.itself,
                    Direction(0, RedLine.route),
                    listOf(RedLine.ashmontSouth, RedLine.braintreeSouth),
                    setOf(RedLine.jfkUmass.south1.id, RedLine.jfkUmass.south2.id),
                    listOf(
                        objects.upcomingTrip(prediction1),
                        objects.upcomingTrip(prediction2),
                        objects.upcomingTrip(prediction3),
                        objects.upcomingTrip(prediction4),
                    ),
                    emptyList(),
                    allDataLoaded = true,
                    hasSchedulesToday = true,
                    subwayServiceStartTime = null,
                    emptyList(),
                    anyEnumValueExcept(RouteCardData.Context.RouteStop),
                )
                .format(now, RedLine.global),
        )
    }

    @Test
    fun `formats Red Line southbound as branching showing next 3 trips with one secondary alert`() =
        parametricTest {
            val objects = RedLine.objects()
            val now = EasternTimeInstant.now()

            val downstreamAlert = objects.alert { effect = Alert.Effect.Shuttle }
            val prediction1 = objects.prediction {
                arrivalTime = now + 1.minutes
                departureTime = arrivalTime
                trip = objects.trip(RedLine.ashmontSouth)
                stopId = RedLine.jfkUmass.south1.id
            }
            val prediction2 = objects.prediction {
                arrivalTime = now + 2.minutes
                departureTime = arrivalTime
                trip = objects.trip(RedLine.braintreeSouth)
                stopId = RedLine.jfkUmass.south2.id
            }
            val prediction3 = objects.prediction {
                arrivalTime = now + 9.minutes
                departureTime = arrivalTime
                trip = objects.trip(RedLine.ashmontSouth)
                stopId = RedLine.jfkUmass.south1.id
            }
            val prediction4 = objects.prediction {
                arrivalTime = now + 15.minutes
                departureTime = arrivalTime
                trip = objects.trip(RedLine.braintreeSouth)
                stopId = RedLine.jfkUmass.south2.id
            }

            assertEquals(
                LeafFormat.branched {
                    warningAlert =
                        UpcomingFormat.WarningAlert(StopAlertState.Issue, MapStopRoute.RED)
                    branchRow(
                        "Ashmont",
                        UpcomingFormat.Some(
                            UpcomingFormat.Some.FormattedTrip(
                                objects.upcomingTrip(prediction1),
                                RouteType.HEAVY_RAIL,
                                TripInstantDisplay.Approaching(false),
                                lastTrip = false,
                            ),
                            null,
                        ),
                    )
                    branchRow(
                        "Braintree",
                        UpcomingFormat.Some(
                            UpcomingFormat.Some.FormattedTrip(
                                objects.upcomingTrip(prediction2),
                                RouteType.HEAVY_RAIL,
                                TripInstantDisplay.Minutes(2, false),
                                lastTrip = false,
                            ),
                            null,
                        ),
                    )
                    branchRow(
                        "Ashmont",
                        UpcomingFormat.Some(
                            UpcomingFormat.Some.FormattedTrip(
                                objects.upcomingTrip(prediction3),
                                RouteType.HEAVY_RAIL,
                                TripInstantDisplay.Minutes(9, false),
                                lastTrip = false,
                            ),
                            null,
                        ),
                    )
                },
                RouteCardData.Leaf(
                        RedLine.lineOrRoute,
                        RedLine.jfkUmass.itself,
                        Direction(0, RedLine.route),
                        listOf(RedLine.ashmontSouth, RedLine.braintreeSouth),
                        setOf(RedLine.jfkUmass.south1.id, RedLine.jfkUmass.south2.id),
                        listOf(
                            objects.upcomingTrip(prediction1),
                            objects.upcomingTrip(prediction2),
                            objects.upcomingTrip(prediction3),
                            objects.upcomingTrip(prediction4),
                        ),
                        emptyList(),
                        allDataLoaded = true,
                        hasSchedulesToday = true,
                        subwayServiceStartTime = null,
                        listOf(downstreamAlert),
                        anyEnumValueExcept(RouteCardData.Context.RouteStop),
                    )
                    .format(now, RedLine.global),
            )
        }

    @Test
    fun `formats Red Line northbound as non-branching showing next 2 trips`() = parametricTest {
        val objects = RedLine.objects()
        val now = EasternTimeInstant.now()
        val prediction1 = objects.prediction {
            arrivalTime = now + 3.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.ashmontNorth)
            stopId = RedLine.jfkUmass.north1.id
        }
        val prediction2 = objects.prediction {
            arrivalTime = now + 12.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.braintreeNorth)
            stopId = RedLine.jfkUmass.north2.id
        }
        val prediction3 = objects.prediction {
            arrivalTime = now + 18.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.ashmontNorth)
            stopId = RedLine.jfkUmass.north1.id
        }

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "Alewife",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction1),
                            RouteType.HEAVY_RAIL,
                            TripInstantDisplay.Minutes(3, false),
                            lastTrip = false,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction2),
                            RouteType.HEAVY_RAIL,
                            TripInstantDisplay.Minutes(12, false),
                            lastTrip = false,
                        ),
                    ),
                    null,
                ),
            ),
            RouteCardData.Leaf(
                    RedLine.lineOrRoute,
                    RedLine.jfkUmass.itself,
                    Direction(1, RedLine.route),
                    listOf(RedLine.ashmontNorth, RedLine.braintreeNorth),
                    setOf(RedLine.jfkUmass.north1.id, RedLine.jfkUmass.north2.id),
                    listOf(
                        objects.upcomingTrip(prediction1),
                        objects.upcomingTrip(prediction2),
                        objects.upcomingTrip(prediction3),
                    ),
                    emptyList(),
                    allDataLoaded = true,
                    hasSchedulesToday = true,
                    subwayServiceStartTime = null,
                    emptyList(),
                    anyEnumValueExcept(RouteCardData.Context.RouteStop),
                )
                .format(now, RedLine.global),
        )
    }

    @Test
    fun `formats Red Line southbound as branching even if next trips all match`() = parametricTest {
        val objects = RedLine.objects()
        val now = EasternTimeInstant.now()
        val context: RouteCardData.Context = anyEnumValue()
        val prediction1 = objects.prediction {
            arrivalTime = now + 2.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.ashmontSouth)
            stopId = RedLine.jfkUmass.south1.id
        }
        val prediction2 = objects.prediction {
            arrivalTime = now + 5.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.ashmontSouth)
            stopId = RedLine.jfkUmass.south1.id
        }
        val prediction3 = objects.prediction {
            arrivalTime = now + 9.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.ashmontSouth)
            stopId = RedLine.jfkUmass.south1.id
        }

        assertEquals(
            LeafFormat.branched {
                branchRow(
                    "Ashmont",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction1),
                            RouteType.HEAVY_RAIL,
                            TripInstantDisplay.Minutes(2, false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
                branchRow(
                    "Ashmont",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction2),
                            RouteType.HEAVY_RAIL,
                            TripInstantDisplay.Minutes(5, false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
                branchRow(
                    "Ashmont",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction3),
                            RouteType.HEAVY_RAIL,
                            TripInstantDisplay.Minutes(9, false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
                if (context == RouteCardData.Context.RouteStop) {
                    branchRow(
                        "Braintree",
                        UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.ServiceEndedToday),
                    )
                }
            },
            RouteCardData.Leaf(
                    RedLine.lineOrRoute,
                    RedLine.jfkUmass.itself,
                    Direction(0, RedLine.route),
                    listOf(RedLine.ashmontSouth, RedLine.braintreeSouth),
                    setOf(RedLine.jfkUmass.south1.id, RedLine.jfkUmass.south2.id),
                    listOf(
                        objects.upcomingTrip(prediction1),
                        objects.upcomingTrip(prediction2),
                        objects.upcomingTrip(prediction3),
                    ),
                    emptyList(),
                    allDataLoaded = true,
                    hasSchedulesToday = true,
                    subwayServiceStartTime = null,
                    emptyList(),
                    context,
                )
                .format(now, RedLine.global),
        )
    }

    @Test
    fun `formats Red Line southbound as branching with Braintree suspended from JFK`() =
        parametricTest {
            // ⚠ Southbound to Ashmont 3 min 12 min
            val objects = RedLine.objects()
            val now = EasternTimeInstant.now()

            val prediction1 = objects.prediction {
                arrivalTime = now + 3.minutes
                departureTime = arrivalTime
                trip = objects.trip(RedLine.ashmontSouth)
                stopId = RedLine.jfkUmass.south1.id
            }

            val prediction2 = objects.prediction {
                arrivalTime = now + 12.minutes
                departureTime = arrivalTime
                trip = objects.trip(RedLine.ashmontSouth)
                stopId = RedLine.jfkUmass.south1.id
            }

            val alert = objects.alert {
                effect = Alert.Effect.Suspension
                informedEntity =
                    RedLine.stopsBraintreeBranchSouth
                        .map {
                            Alert.InformedEntity(
                                activities = listOf(Alert.InformedEntity.Activity.Board),
                                directionId = 0,
                                route = RedLine.route.id,
                                routeType = RouteType.HEAVY_RAIL,
                                stop = it,
                                trip = null,
                            )
                        }
                        .toMutableList()
            }

            val mapStopRoute = MapStopRoute.matching(RedLine.route)

            assertEquals(
                LeafFormat.Branched(
                    listOf(
                        LeafFormat.Branched.BranchRow(
                            null,
                            "Ashmont",
                            UpcomingFormat.Some(
                                UpcomingFormat.Some.FormattedTrip(
                                    objects.upcomingTrip(prediction1),
                                    RouteType.HEAVY_RAIL,
                                    TripInstantDisplay.Minutes(3, false),
                                    lastTrip = false,
                                ),
                                null,
                            ),
                        ),
                        LeafFormat.Branched.BranchRow(
                            null,
                            "Ashmont",
                            UpcomingFormat.Some(
                                UpcomingFormat.Some.FormattedTrip(
                                    objects.upcomingTrip(prediction2),
                                    RouteType.HEAVY_RAIL,
                                    TripInstantDisplay.Minutes(12, false),
                                    lastTrip = false,
                                ),
                                null,
                            ),
                        ),
                        LeafFormat.Branched.BranchRow(
                            null,
                            "Braintree",
                            UpcomingFormat.Disruption(alert, mapStopRoute),
                        ),
                    ),
                ),
                RouteCardData.Leaf(
                        RedLine.lineOrRoute,
                        RedLine.jfkUmass.itself,
                        Direction(0, RedLine.route),
                        listOf(RedLine.ashmontSouth, RedLine.braintreeSouth),
                        setOf(RedLine.jfkUmass.south1.id, RedLine.jfkUmass.south2.id),
                        listOf(
                            objects.upcomingTrip(prediction1),
                            objects.upcomingTrip(prediction2),
                        ),
                        listOf(alert),
                        allDataLoaded = true,
                        hasSchedulesToday = true,
                        subwayServiceStartTime = null,
                        emptyList(),
                        anyEnumValueExcept(RouteCardData.Context.RouteStop),
                    )
                    .format(now, RedLine.global),
            )
        }

    @Test
    fun `formats Red Line southbound as branching all upcoming trips with Braintree suspension route stop`() =
        runBlocking {

            // ⚠ Southbound to Ashmont 3 min, 12 min, 15 min
            val objects = RedLine.objects()
            val now = EasternTimeInstant.now()

            val prediction1 = objects.prediction {
                arrivalTime = now + 3.minutes
                departureTime = arrivalTime
                trip = objects.trip(RedLine.ashmontSouth)
                stopId = RedLine.jfkUmass.south1.id
            }

            val prediction2 = objects.prediction {
                arrivalTime = now + 12.minutes
                departureTime = arrivalTime
                trip = objects.trip(RedLine.ashmontSouth)
                stopId = RedLine.jfkUmass.south1.id
            }

            val prediction3 = objects.prediction {
                arrivalTime = now + 15.minutes
                departureTime = arrivalTime
                trip = objects.trip(RedLine.ashmontSouth)
                stopId = RedLine.jfkUmass.south1.id
            }

            val alert = objects.alert {
                effect = Alert.Effect.Suspension
                informedEntity =
                    RedLine.stopsBraintreeBranchSouth
                        .map {
                            Alert.InformedEntity(
                                activities = listOf(Alert.InformedEntity.Activity.Board),
                                directionId = 0,
                                route = RedLine.route.id,
                                routeType = RouteType.HEAVY_RAIL,
                                stop = it,
                                trip = null,
                            )
                        }
                        .toMutableList()
            }

            val mapStopRoute = MapStopRoute.matching(RedLine.route)

            assertEquals(
                LeafFormat.Branched(
                    listOf(
                        LeafFormat.Branched.BranchRow(
                            null,
                            "Ashmont",
                            UpcomingFormat.Some(
                                UpcomingFormat.Some.FormattedTrip(
                                    objects.upcomingTrip(prediction1),
                                    RouteType.HEAVY_RAIL,
                                    TripInstantDisplay.Minutes(3, false),
                                    lastTrip = false,
                                ),
                                null,
                            ),
                        ),
                        LeafFormat.Branched.BranchRow(
                            null,
                            "Ashmont",
                            UpcomingFormat.Some(
                                UpcomingFormat.Some.FormattedTrip(
                                    objects.upcomingTrip(prediction2),
                                    RouteType.HEAVY_RAIL,
                                    TripInstantDisplay.Minutes(12, false),
                                    lastTrip = false,
                                ),
                                null,
                            ),
                        ),
                        LeafFormat.Branched.BranchRow(
                            null,
                            "Ashmont",
                            UpcomingFormat.Some(
                                UpcomingFormat.Some.FormattedTrip(
                                    objects.upcomingTrip(prediction3),
                                    RouteType.HEAVY_RAIL,
                                    TripInstantDisplay.Minutes(15, false),
                                    lastTrip = false,
                                ),
                                null,
                            ),
                        ),
                        LeafFormat.Branched.BranchRow(
                            null,
                            "Braintree",
                            UpcomingFormat.Disruption(alert, mapStopRoute),
                        ),
                    ),
                ),
                RouteCardData.Leaf(
                        RedLine.lineOrRoute,
                        RedLine.jfkUmass.itself,
                        Direction(0, RedLine.route),
                        listOf(RedLine.ashmontSouth, RedLine.braintreeSouth),
                        setOf(RedLine.jfkUmass.south1.id, RedLine.jfkUmass.south2.id),
                        listOf(
                            objects.upcomingTrip(prediction1),
                            objects.upcomingTrip(prediction2),
                            objects.upcomingTrip(prediction3),
                        ),
                        listOf(alert),
                        allDataLoaded = true,
                        hasSchedulesToday = true,
                        subwayServiceStartTime = null,
                        emptyList(),
                        RouteCardData.Context.RouteStop,
                    )
                    .format(now, RedLine.global),
            )
        }

    @Test
    fun `formats subway last trip based on prediction last trip field`() {
        val objects = RedLine.objects()
        val now = EasternTimeInstant.now()
        val prediction1 = objects.prediction {
            arrivalTime = now + 3.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.ashmontNorth)
            stopId = RedLine.jfkUmass.north1.id
        }
        val prediction2 = objects.prediction {
            arrivalTime = now + 12.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.braintreeNorth)
            stopId = RedLine.jfkUmass.north2.id
        }
        val prediction3 = objects.prediction {
            arrivalTime = now + 18.minutes
            departureTime = arrivalTime
            trip = objects.trip(RedLine.ashmontNorth)
            stopId = RedLine.jfkUmass.north1.id
            lastTrip = true
        }

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "Alewife",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction1),
                            RouteType.HEAVY_RAIL,
                            TripInstantDisplay.Minutes(3, false),
                            lastTrip = false,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction2),
                            RouteType.HEAVY_RAIL,
                            TripInstantDisplay.Minutes(12, false),
                            lastTrip = false,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction3),
                            RouteType.HEAVY_RAIL,
                            TripInstantDisplay.Minutes(18, true),
                            lastTrip = true,
                        ),
                    ),
                    null,
                ),
            ),
            RouteCardData.Leaf(
                    RedLine.lineOrRoute,
                    RedLine.jfkUmass.itself,
                    Direction(1, RedLine.route),
                    listOf(RedLine.ashmontNorth, RedLine.braintreeNorth),
                    setOf(RedLine.jfkUmass.north1.id, RedLine.jfkUmass.north2.id),
                    listOf(
                        objects.upcomingTrip(prediction1),
                        objects.upcomingTrip(prediction2),
                        objects.upcomingTrip(prediction3),
                    ),
                    emptyList(),
                    allDataLoaded = true,
                    hasSchedulesToday = true,
                    subwayServiceStartTime = null,
                    emptyList(),
                    RouteCardData.Context.RouteStop,
                )
                .format(now, RedLine.global),
        )
    }

    @Test
    fun `format schedule based last trip based on position in list of trips`() {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val route = objects.route { type = RouteType.BUS }

        val trip1 = objects.trip()
        val trip2 = objects.trip()
        val trip3 = objects.trip()

        val schedule1 = objects.schedule {
            trip = trip1
            departureTime = now + 5.minutes
        }
        val prediction2 = objects.prediction {
            trip = trip2
            departureTime = now + 5.minutes
        }
        val schedule3 = objects.schedule {
            trip = trip3
            departureTime = now + 30.minutes
        }

        val upcomingTrip1 = objects.upcomingTrip(schedule1)
        val upcomingTrip2 = objects.upcomingTrip(prediction2)
        val upcomingTrip3 = objects.upcomingTrip(schedule3)

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip1,
                            route.type,
                            TripInstantDisplay.ScheduleMinutes(5, false),
                            lastTrip = false,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip2,
                            route.type,
                            TripInstantDisplay.Minutes(5, false),
                            lastTrip = false,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip3,
                            route.type,
                            TripInstantDisplay.ScheduleMinutes(30, true),
                            lastTrip = true,
                        ),
                    ),
                    null,
                ),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    listOf(upcomingTrip1, upcomingTrip2, upcomingTrip3),
                    listOf(),
                    true,
                    true,
                    null,
                    emptyList(),
                    RouteCardData.Context.RouteStop,
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    fun `format schedule based last trip with later cancelled trips`() {
        val now = EasternTimeInstant.now()

        val objects = ObjectCollectionBuilder()
        val route = objects.route { type = RouteType.BUS }

        val trip1 = objects.trip()
        val trip2 = objects.trip()
        val trip3 = objects.trip()
        val trip4 = objects.trip()
        val trip5 = objects.trip()

        val schedule1 = objects.schedule {
            trip = trip1
            departureTime = now + 5.minutes
        }
        val prediction2 = objects.prediction {
            trip = trip2
            departureTime = now + 5.minutes
        }
        val schedule3 = objects.schedule {
            trip = trip3
            departureTime = now + 30.minutes
        }
        val schedule4 = objects.schedule {
            trip = trip4
            departureTime = now + 35.minutes
        }
        val prediction4 = objects.prediction {
            trip = trip4
            departureTime = null
            scheduleRelationship = Prediction.ScheduleRelationship.Cancelled
        }
        val schedule5 = objects.schedule {
            trip = trip5
            departureTime = now + 40.minutes
        }
        val prediction5 = objects.prediction {
            trip = trip5
            departureTime = null
            scheduleRelationship = Prediction.ScheduleRelationship.Cancelled
        }

        val upcomingTrip1 = objects.upcomingTrip(schedule1)
        val upcomingTrip2 = objects.upcomingTrip(prediction2)
        val upcomingTrip3 = objects.upcomingTrip(schedule3)
        val upcomingTrip4 = objects.upcomingTrip(schedule4, prediction4)
        val upcomingTrip5 = objects.upcomingTrip(schedule5, prediction5)

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip1,
                            route.type,
                            TripInstantDisplay.ScheduleMinutes(5, false),
                            lastTrip = false,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip2,
                            route.type,
                            TripInstantDisplay.Minutes(5, false),
                            lastTrip = false,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip3,
                            route.type,
                            TripInstantDisplay.ScheduleMinutes(30, true),
                            lastTrip = true,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip4,
                            route.type,
                            TripInstantDisplay.Cancelled(schedule4.departureTime!!),
                            lastTrip = false,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            upcomingTrip5,
                            route.type,
                            TripInstantDisplay.Cancelled(schedule5.departureTime!!),
                            lastTrip = false,
                        ),
                    ),
                    null,
                ),
            ),
            RouteCardData.Leaf(
                    LineOrRoute.Route(route),
                    objects.stop(),
                    Direction(0, route),
                    emptyList(),
                    emptySet(),
                    listOf(
                        upcomingTrip1,
                        upcomingTrip2,
                        upcomingTrip3,
                        upcomingTrip4,
                        upcomingTrip5,
                    ),
                    listOf(),
                    true,
                    true,
                    null,
                    emptyList(),
                    RouteCardData.Context.RouteStop,
                )
                .format(now, GlobalResponse(objects)),
        )
    }

    @Test
    @Ignore // TODO once alerts are added
    fun `formats Red Line southbound as branching if one branch is disrupted downstream`() =
        parametricTest {
            TODO("Southbound to Ashmont 1 min ⚠ Wollaston 2 min Ashmont 9 min")
        }

    private object GreenLine {
        private val objects = TestData.clone()

        fun objects() = objects.clone()

        val line = objects.getLine("line-Green")

        val b = objects.getRoute("Green-B")
        val c = objects.getRoute("Green-C")
        val d = objects.getRoute("Green-D")
        val e = objects.getRoute("Green-E")

        val lineOrRoute = LineOrRoute.Line(line, setOf(b, c, d, e))

        val boylston = objects.getStop("place-boyls")
        val kenmore = objects.getStop("place-kencl")
        val reservoir = objects.getStop("place-rsmnl")

        val bWestbound = objects.getRoutePattern("Green-B-812-0")
        val cWestbound = objects.getRoutePattern("Green-C-832-0")
        val dWestbound = objects.getRoutePattern("Green-D-855-0")
        val eWestbound = objects.getRoutePattern("Green-E-886-0")

        val global = GlobalResponse(objects)
    }

    @Test
    fun `formats Green Line westbound at Boylston as branching`() = parametricTest {
        val objects = GreenLine.objects()
        val now = EasternTimeInstant.now()

        val prediction1 = objects.prediction {
            departureTime = now + 3.minutes
            trip = objects.trip(GreenLine.cWestbound)
        }
        val prediction2 = objects.prediction {
            departureTime = now + 5.minutes
            trip = objects.trip(GreenLine.bWestbound)
        }
        val prediction3 = objects.prediction {
            departureTime = now + 10.minutes
            trip = objects.trip(GreenLine.dWestbound)
        }
        val prediction4 = objects.prediction {
            departureTime = now + 15.minutes
            trip = objects.trip(GreenLine.eWestbound)
        }

        assertEquals(
            LeafFormat.branched {
                branchRow(
                    GreenLine.c,
                    "Cleveland Circle",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction1),
                            RouteType.LIGHT_RAIL,
                            TripInstantDisplay.Minutes(3, false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
                branchRow(
                    GreenLine.b,
                    "Boston College",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction2),
                            RouteType.LIGHT_RAIL,
                            TripInstantDisplay.Minutes(5, false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
                branchRow(
                    GreenLine.d,
                    "Riverside",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction3),
                            RouteType.LIGHT_RAIL,
                            TripInstantDisplay.Minutes(10, false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
            },
            RouteCardData.Leaf(
                    GreenLine.lineOrRoute,
                    GreenLine.boylston,
                    Direction(null, null, 0),
                    listOf(
                        GreenLine.bWestbound,
                        GreenLine.cWestbound,
                        GreenLine.dWestbound,
                        GreenLine.eWestbound,
                    ),
                    emptySet(),
                    listOf(
                        objects.upcomingTrip(prediction1),
                        objects.upcomingTrip(prediction2),
                        objects.upcomingTrip(prediction3),
                        objects.upcomingTrip(prediction4),
                    ),
                    emptyList(),
                    allDataLoaded = true,
                    hasSchedulesToday = true,
                    subwayServiceStartTime = null,
                    emptyList(),
                    anyEnumValueExcept(RouteCardData.Context.RouteStop),
                )
                .format(now, GreenLine.global),
        )
    }

    @Test
    fun `formats Green Line westbound at Reservoir as single`() = parametricTest {
        val objects = GreenLine.objects()
        val now = EasternTimeInstant.now()

        val prediction1 = objects.prediction {
            departureTime = now + 3.minutes
            trip = objects.trip(GreenLine.dWestbound)
        }
        val prediction2 = objects.prediction {
            departureTime = now + 5.minutes
            trip = objects.trip(GreenLine.dWestbound)
        }
        val prediction3 = objects.prediction {
            departureTime = now + 10.minutes
            trip = objects.trip(GreenLine.dWestbound)
        }
        val prediction4 = objects.prediction {
            departureTime = now + 15.minutes
            trip = objects.trip(GreenLine.dWestbound)
        }

        assertEquals(
            LeafFormat.Single(
                GreenLine.d,
                "Riverside",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction1),
                            RouteType.LIGHT_RAIL,
                            TripInstantDisplay.Minutes(3, false),
                            lastTrip = false,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction2),
                            RouteType.LIGHT_RAIL,
                            TripInstantDisplay.Minutes(5, false),
                            lastTrip = false,
                        ),
                    ),
                    null,
                ),
            ),
            RouteCardData.Leaf(
                    GreenLine.lineOrRoute,
                    GreenLine.reservoir,
                    Direction(null, null, 0),
                    listOf(GreenLine.dWestbound),
                    emptySet(),
                    listOf(
                        objects.upcomingTrip(prediction1),
                        objects.upcomingTrip(prediction2),
                        objects.upcomingTrip(prediction3),
                        objects.upcomingTrip(prediction4),
                    ),
                    emptyList(),
                    allDataLoaded = true,
                    hasSchedulesToday = true,
                    subwayServiceStartTime = null,
                    emptyList(),
                    anyEnumValueExcept(RouteCardData.Context.RouteStop),
                )
                .format(now, GreenLine.global),
        )
    }

    @Test
    @Ignore // TODO once downstream alerts are added
    fun `formats Green Line westbound at Boylston as downstream disrupted`() = parametricTest {
        TODO("Westbound to C Cleveland Circle 3 min B⚠ Boston College 5 min D Riverside 10 min")
    }

    private object ProvidenceStoughtonLine {
        private val objects = TestData.clone()

        fun objects() = objects.clone()

        val route = objects.getRoute("CR-Providence")

        val lineOrRoute = LineOrRoute.Route(route)

        val toWickford = objects.getRoutePattern("CR-Providence-9cf54fb3-0")
        val toStoughton = objects.getRoutePattern("CR-Providence-9515a09b-0")
        val toProvidence =
            objects.routePattern(route) {
                directionId = 0
                typicality = RoutePattern.Typicality.Deviation
                representativeTrip { headsign = "Providence" }
            }
        val fromWickford = objects.getRoutePattern("CR-Providence-e9395acc-1")
        val fromStoughton = objects.getRoutePattern("CR-Providence-6cae46be-1")
        val fromProvidence =
            objects.routePattern(route) {
                directionId = 1
                typicality = RoutePattern.Typicality.Deviation
                representativeTrip { headsign = "South Station" }
            }

        val ruggles = objects.getStop("place-rugg")

        val global = GlobalResponse(objects)
    }

    @Test
    fun `formats Providence Stoughton Line outbound at Ruggles as branching`() = parametricTest {
        val objects = ProvidenceStoughtonLine.objects()
        val today = EasternTimeInstant.now().serviceDate
        val thisTime = LocalTime(hour = 10, minute = 0)
        val now = EasternTimeInstant(today.atTime(thisTime))

        val prediction1 = objects.prediction {
            departureTime = EasternTimeInstant(today.atTime(hour = 12, minute = 5))
            trip = objects.trip(ProvidenceStoughtonLine.toStoughton)
        }
        val schedule2 = objects.schedule {
            departureTime = EasternTimeInstant(today.atTime(hour = 12 + 3, minute = 28))
            trip = objects.trip(ProvidenceStoughtonLine.toProvidence)
        }
        val schedule3 = objects.schedule {
            departureTime = EasternTimeInstant(today.atTime(hour = 12 + 4, minute = 1))
            trip = objects.trip(ProvidenceStoughtonLine.toWickford)
        }

        assertEquals(
            LeafFormat.branched {
                branchRow(
                    "Stoughton",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction1),
                            RouteType.COMMUTER_RAIL,
                            TripInstantDisplay.Time(
                                prediction1.departureTime!!,
                                last = false,
                                headline = true,
                            ),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
                branchRow(
                    "Providence",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(schedule2),
                            RouteType.COMMUTER_RAIL,
                            TripInstantDisplay.ScheduleTime(
                                schedule2.departureTime!!,
                                last = false,
                                headline = true,
                            ),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
                branchRow(
                    "Wickford Junction",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(schedule3),
                            RouteType.COMMUTER_RAIL,
                            TripInstantDisplay.ScheduleTime(
                                schedule3.departureTime!!,
                                last = true,
                                headline = true,
                            ),
                            lastTrip = true,
                        ),
                        null,
                    ),
                )
            },
            RouteCardData.Leaf(
                    ProvidenceStoughtonLine.lineOrRoute,
                    ProvidenceStoughtonLine.ruggles,
                    Direction(0, ProvidenceStoughtonLine.route),
                    listOf(
                        ProvidenceStoughtonLine.toProvidence,
                        ProvidenceStoughtonLine.toStoughton,
                        ProvidenceStoughtonLine.toWickford,
                    ),
                    emptySet(),
                    listOf(
                        objects.upcomingTrip(prediction1),
                        objects.upcomingTrip(schedule2),
                        objects.upcomingTrip(schedule3),
                    ),
                    emptyList(),
                    true,
                    true,
                    null,
                    emptyList(),
                    anyEnumValue(),
                )
                .format(now, ProvidenceStoughtonLine.global),
        )
    }

    @Test
    fun `formats Providence Stoughton Line inbound at Ruggles as non-branching`() = parametricTest {
        val objects = ProvidenceStoughtonLine.objects()
        val today = EasternTimeInstant.now().serviceDate
        val thisTime = LocalTime(hour = 10, minute = 0)
        val now = EasternTimeInstant(today.atTime(thisTime))

        val prediction1 = objects.prediction {
            departureTime = EasternTimeInstant(today.atTime(hour = 12 + 3, minute = 31))
            trip = objects.trip(ProvidenceStoughtonLine.fromStoughton)
        }
        val prediction2 = objects.prediction {
            departureTime = EasternTimeInstant(today.atTime(hour = 12 + 3, minute = 53))
            trip = objects.trip(ProvidenceStoughtonLine.fromProvidence)
        }
        val schedule3 = objects.schedule {
            departureTime = EasternTimeInstant(today.atTime(hour = 12 + 4, minute = 14))
            trip = objects.trip(ProvidenceStoughtonLine.fromWickford)
        }

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "South Station",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction1),
                            RouteType.COMMUTER_RAIL,
                            TripInstantDisplay.Time(
                                prediction1.departureTime!!,
                                last = false,
                                headline = true,
                            ),
                            lastTrip = false,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction2),
                            RouteType.COMMUTER_RAIL,
                            TripInstantDisplay.Time(
                                prediction2.departureTime!!,
                                last = false,
                                headline = true,
                            ),
                            lastTrip = false,
                        ),
                    ),
                    null,
                ),
            ),
            RouteCardData.Leaf(
                    ProvidenceStoughtonLine.lineOrRoute,
                    ProvidenceStoughtonLine.ruggles,
                    Direction(1, ProvidenceStoughtonLine.route),
                    listOf(
                        ProvidenceStoughtonLine.fromProvidence,
                        ProvidenceStoughtonLine.fromStoughton,
                        ProvidenceStoughtonLine.fromWickford,
                    ),
                    emptySet(),
                    listOf(
                        objects.upcomingTrip(prediction1),
                        objects.upcomingTrip(prediction2),
                        objects.upcomingTrip(schedule3),
                    ),
                    emptyList(),
                    true,
                    true,
                    null,
                    emptyList(),
                    anyEnumValueExcept(RouteCardData.Context.RouteStop),
                )
                .format(now, ProvidenceStoughtonLine.global),
        )
    }

    private object `87` {
        private val objects = TestData.clone()

        fun objects() = objects.clone()

        val route = objects.getRoute("87")
        val lineOrRoute = LineOrRoute.Route(route)
        val outboundTypical = objects.getRoutePattern("87-2-0")
        val outboundDeviation =
            objects.routePattern(route) {
                directionId = 0
                typicality = RoutePattern.Typicality.Deviation
                representativeTrip { headsign = "Clarendon Hill" }
            }

        val global = GlobalResponse(objects)
    }

    @Test
    fun `formats bus as non-branching if next two trips match`() = parametricTest {
        val objects = `87`.objects()
        val now = EasternTimeInstant.now()

        val prediction1 = objects.prediction {
            departureTime = now + 3.minutes
            trip = objects.trip(`87`.outboundTypical)
        }
        val prediction2 = objects.prediction {
            departureTime = now + 12.minutes
            trip = objects.trip(`87`.outboundTypical)
        }
        val prediction3 = objects.prediction {
            departureTime = now + 35.minutes
            trip = objects.trip(`87`.outboundDeviation)
        }

        assertEquals(
            LeafFormat.Single(
                displayRoute = null,
                headsign = "Arlington Center",
                UpcomingFormat.Some(
                    listOf(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction1),
                            RouteType.BUS,
                            TripInstantDisplay.Minutes(3, false),
                            lastTrip = false,
                        ),
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction2),
                            RouteType.BUS,
                            TripInstantDisplay.Minutes(12, false),
                            lastTrip = false,
                        ),
                    ),
                    null,
                ),
            ),
            RouteCardData.Leaf(
                    `87`.lineOrRoute,
                    objects.stop(),
                    Direction(0, `87`.route),
                    listOf(`87`.outboundTypical, `87`.outboundDeviation),
                    emptySet(),
                    listOf(
                        objects.upcomingTrip(prediction1),
                        objects.upcomingTrip(prediction2),
                        objects.upcomingTrip(prediction3),
                    ),
                    emptyList(),
                    allDataLoaded = true,
                    hasSchedulesToday = true,
                    subwayServiceStartTime = null,
                    emptyList(),
                    anyEnumValueExcept(RouteCardData.Context.RouteStop),
                )
                .format(now, `87`.global),
        )
    }

    @Test
    fun `formats bus as non-branching in RouteStop even if next two trips match`() {
        val objects = `87`.objects()
        val now = EasternTimeInstant.now()

        val prediction1 = objects.prediction {
            departureTime = now + 3.minutes
            trip = objects.trip(`87`.outboundTypical)
        }
        val prediction2 = objects.prediction {
            departureTime = now + 12.minutes
            trip = objects.trip(`87`.outboundTypical)
        }
        val prediction3 = objects.prediction {
            departureTime = now + 35.minutes
            trip = objects.trip(`87`.outboundDeviation)
        }

        assertEquals(
            LeafFormat.Branched(
                branchRows =
                    listOf(
                        LeafFormat.Branched.BranchRow(
                            null,
                            "Arlington Center",
                            UpcomingFormat.Some(
                                UpcomingFormat.Some.FormattedTrip(
                                    objects.upcomingTrip(prediction1),
                                    RouteType.BUS,
                                    TripInstantDisplay.Minutes(3, false),
                                    lastTrip = false,
                                ),
                                null,
                            ),
                        ),
                        LeafFormat.Branched.BranchRow(
                            null,
                            "Arlington Center",
                            UpcomingFormat.Some(
                                UpcomingFormat.Some.FormattedTrip(
                                    objects.upcomingTrip(prediction2),
                                    RouteType.BUS,
                                    TripInstantDisplay.Minutes(12, false),
                                    lastTrip = false,
                                ),
                                null,
                            ),
                        ),
                        LeafFormat.Branched.BranchRow(
                            null,
                            "Clarendon Hill",
                            UpcomingFormat.Some(
                                UpcomingFormat.Some.FormattedTrip(
                                    objects.upcomingTrip(prediction3),
                                    RouteType.BUS,
                                    TripInstantDisplay.Minutes(35, true),
                                    lastTrip = true,
                                ),
                                null,
                            ),
                        ),
                    ),
                null,
            ),
            RouteCardData.Leaf(
                    `87`.lineOrRoute,
                    objects.stop(),
                    Direction(0, `87`.route),
                    listOf(`87`.outboundTypical, `87`.outboundDeviation),
                    emptySet(),
                    listOf(
                        objects.upcomingTrip(prediction1),
                        objects.upcomingTrip(prediction2),
                        objects.upcomingTrip(prediction3),
                    ),
                    emptyList(),
                    allDataLoaded = true,
                    hasSchedulesToday = true,
                    subwayServiceStartTime = null,
                    emptyList(),
                    RouteCardData.Context.RouteStop,
                )
                .format(now, `87`.global),
        )
    }

    @Test
    fun `formats bus as branching if next trips differ and only shows 2 trips`() = parametricTest {
        val objects = `87`.objects()
        val now = EasternTimeInstant.now()

        val prediction1 = objects.prediction {
            departureTime = now + 1.minutes
            trip = objects.trip(`87`.outboundTypical)
        }
        val prediction2 = objects.prediction {
            departureTime = now + 32.minutes
            trip = objects.trip(`87`.outboundDeviation)
        }

        val prediction3 = objects.prediction {
            departureTime = now + 60.minutes
            trip = objects.trip(`87`.outboundTypical)
        }

        assertEquals(
            LeafFormat.branched {
                branchRow(
                    "Arlington Center",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction1),
                            RouteType.BUS,
                            TripInstantDisplay.Minutes(1, false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
                branchRow(
                    "Clarendon Hill",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction2),
                            RouteType.BUS,
                            TripInstantDisplay.Minutes(32, false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
            },
            RouteCardData.Leaf(
                    `87`.lineOrRoute,
                    objects.stop(),
                    Direction(0, `87`.route),
                    listOf(`87`.outboundTypical, `87`.outboundDeviation),
                    emptySet(),
                    listOf(
                        objects.upcomingTrip(prediction1),
                        objects.upcomingTrip(prediction2),
                        objects.upcomingTrip(prediction3),
                    ),
                    emptyList(),
                    allDataLoaded = true,
                    hasSchedulesToday = true,
                    subwayServiceStartTime = null,
                    emptyList(),
                    anyEnumValueExcept(RouteCardData.Context.RouteStop),
                )
                .format(now, `87`.global),
        )
    }

    @Test
    fun `formats bus as branching if hidden trip before branching`() = parametricTest {
        val objects = `87`.objects()
        val now = EasternTimeInstant.now()

        val prediction1 = objects.prediction {
            departureTime = now - 15.minutes
            trip = objects.trip(`87`.outboundTypical)
        }
        val prediction2 = objects.prediction {
            departureTime = now + 15.minutes
            trip = objects.trip(`87`.outboundTypical)
        }
        val prediction3 = objects.prediction {
            departureTime = now + 30.minutes
            trip = objects.trip(`87`.outboundDeviation)
        }

        assertEquals(
            LeafFormat.branched {
                branchRow(
                    "Arlington Center",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction2),
                            RouteType.BUS,
                            TripInstantDisplay.Minutes(15, false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
                branchRow(
                    "Clarendon Hill",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction3),
                            RouteType.BUS,
                            TripInstantDisplay.Minutes(30, true),
                            lastTrip = true,
                        ),
                        null,
                    ),
                )
            },
            RouteCardData.Leaf(
                    `87`.lineOrRoute,
                    objects.stop(),
                    Direction(0, `87`.route),
                    listOf(`87`.outboundTypical, `87`.outboundDeviation),
                    emptySet(),
                    listOf(
                        objects.upcomingTrip(prediction1),
                        objects.upcomingTrip(prediction2),
                        objects.upcomingTrip(prediction3),
                    ),
                    emptyList(),
                    allDataLoaded = true,
                    hasSchedulesToday = true,
                    subwayServiceStartTime = null,
                    emptyList(),
                    anyEnumValueExcept(RouteCardData.Context.RouteStop),
                )
                .format(now, `87`.global),
        )
    }

    @Test
    fun `formats bus as branching if long gap before branching`() = parametricTest {
        val objects = `87`.objects()
        val now = EasternTimeInstant.now()

        val prediction1 = objects.prediction {
            departureTime = now + 15.minutes
            trip = objects.trip(`87`.outboundTypical)
        }
        val prediction2 = objects.prediction {
            departureTime = now + 15.hours
            trip = objects.trip(`87`.outboundDeviation)
        }

        assertEquals(
            LeafFormat.branched {
                branchRow(
                    "Arlington Center",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction1),
                            RouteType.BUS,
                            TripInstantDisplay.Minutes(15, false),
                            lastTrip = false,
                        ),
                        null,
                    ),
                )
                branchRow(
                    "Clarendon Hill",
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(prediction2),
                            RouteType.BUS,
                            TripInstantDisplay.Minutes(15 * 60, true),
                            lastTrip = true,
                        ),
                        null,
                    ),
                )
            },
            RouteCardData.Leaf(
                    `87`.lineOrRoute,
                    objects.stop(),
                    Direction(0, `87`.route),
                    listOf(`87`.outboundTypical, `87`.outboundDeviation),
                    emptySet(),
                    listOf(objects.upcomingTrip(prediction1), objects.upcomingTrip(prediction2)),
                    emptyList(),
                    allDataLoaded = true,
                    hasSchedulesToday = true,
                    subwayServiceStartTime = null,
                    emptyList(),
                    anyEnumValueExcept(RouteCardData.Context.RouteStop),
                )
                .format(now, `87`.global),
        )
    }

    @Test
    fun `formats Red Line southbound as branching if service ended on one branch`() =
        parametricTest {
            val objects = RedLine.objects()
            val now = EasternTimeInstant.now()
            val context: RouteCardData.Context = anyEnumValue()

            val prediction1 = objects.prediction {
                departureTime = now + 1.minutes
                trip = objects.trip(RedLine.ashmontSouth)
            }
            val prediction2 = objects.prediction {
                departureTime = now + 2.minutes
                trip = objects.trip(RedLine.ashmontSouth)
            }

            assertEquals(
                LeafFormat.branched {
                    branchRow(
                        "Ashmont",
                        UpcomingFormat.Some(
                            UpcomingFormat.Some.FormattedTrip(
                                objects.upcomingTrip(prediction1),
                                RouteType.HEAVY_RAIL,
                                TripInstantDisplay.Approaching(false),
                                lastTrip = false,
                            ),
                            null,
                        ),
                    )
                    branchRow(
                        "Ashmont",
                        UpcomingFormat.Some(
                            UpcomingFormat.Some.FormattedTrip(
                                objects.upcomingTrip(prediction2),
                                RouteType.HEAVY_RAIL,
                                TripInstantDisplay.Minutes(2, false),
                                lastTrip = false,
                            ),
                            null,
                        ),
                    )
                    if (context == RouteCardData.Context.RouteStop) {
                        branchRow(
                            "Braintree",
                            UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.ServiceEndedToday),
                        )
                    }
                },
                RouteCardData.Leaf(
                        RedLine.lineOrRoute,
                        objects.stop(),
                        Direction(0, RedLine.route),
                        listOf(RedLine.ashmontSouth, RedLine.braintreeSouth),
                        emptySet(),
                        listOf(
                            objects.upcomingTrip(prediction1),
                            objects.upcomingTrip(prediction2),
                        ),
                        emptyList(),
                        allDataLoaded = true,
                        hasSchedulesToday = true,
                        subwayServiceStartTime = null,
                        emptyList(),
                        context,
                    )
                    .format(now, RedLine.global),
            )
        }

    @Test
    fun `formats Red Line southbound as non-branching if service ended on all branches`() =
        parametricTest {
            val objects = RedLine.objects()
            val now = EasternTimeInstant.now()
            val context = anyEnumValue<RouteCardData.Context>()
            val serviceEnded =
                UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.ServiceEndedToday)

            assertEquals(
                LeafFormat.Single(
                    displayRoute = null,
                    headsign = null,
                    serviceEnded,
                    // The route stop page also shows a service ended tile for each branch
                    if (context == RouteCardData.Context.RouteStop)
                        listOf(
                            LeafFormat.Branched.BranchRow(null, "Braintree", serviceEnded),
                            LeafFormat.Branched.BranchRow(null, "Ashmont", serviceEnded),
                        )
                    else emptyList(),
                ),
                RouteCardData.Leaf(
                        RedLine.lineOrRoute,
                        objects.stop(),
                        Direction(0, RedLine.route),
                        listOf(RedLine.ashmontSouth, RedLine.braintreeSouth),
                        emptySet(),
                        emptyList(),
                        emptyList(),
                        true,
                        true,
                        null,
                        emptyList(),
                        context,
                    )
                    .format(now, RedLine.global),
            )
        }

    @Test
    fun `formats Green Line westbound at Boylston as branching hiding no trips if predictions unavailable on one branch`() =
        parametricTest {
            val objects = GreenLine.objects()
            val now = EasternTimeInstant.now()
            val context: RouteCardData.Context = anyEnumValue()

            val prediction1 = objects.prediction {
                departureTime = now + 3.minutes
                trip = objects.trip(GreenLine.cWestbound)
            }
            val prediction2 = objects.prediction {
                departureTime = now + 5.minutes
                trip = objects.trip(GreenLine.bWestbound)
            }
            val prediction3 = objects.prediction {
                departureTime = now + 10.minutes
                trip = objects.trip(GreenLine.bWestbound)
            }

            assertEquals(
                LeafFormat.branched {
                    branchRow(
                        GreenLine.c,
                        "Cleveland Circle",
                        UpcomingFormat.Some(
                            UpcomingFormat.Some.FormattedTrip(
                                objects.upcomingTrip(prediction1),
                                RouteType.LIGHT_RAIL,
                                TripInstantDisplay.Minutes(3, false),
                                lastTrip = false,
                            ),
                            null,
                        ),
                    )
                    branchRow(
                        GreenLine.b,
                        "Boston College",
                        UpcomingFormat.Some(
                            UpcomingFormat.Some.FormattedTrip(
                                objects.upcomingTrip(prediction2),
                                RouteType.LIGHT_RAIL,
                                TripInstantDisplay.Minutes(5, false),
                                lastTrip = false,
                            ),
                            null,
                        ),
                    )
                    branchRow(
                        GreenLine.b,
                        "Boston College",
                        UpcomingFormat.Some(
                            UpcomingFormat.Some.FormattedTrip(
                                objects.upcomingTrip(prediction3),
                                RouteType.LIGHT_RAIL,
                                TripInstantDisplay.Minutes(10, false),
                                lastTrip = false,
                            ),
                            null,
                        ),
                    )
                    if (context == RouteCardData.Context.RouteStop) {
                        branchRow(
                            GreenLine.d,
                            "Riverside",
                            UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.ServiceEndedToday),
                        )
                        branchRow(
                            GreenLine.e,
                            "Heath Street",
                            UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.ServiceEndedToday),
                        )
                    }
                },
                RouteCardData.Leaf(
                        GreenLine.lineOrRoute,
                        GreenLine.boylston,
                        Direction(null, null, 0),
                        listOf(
                            GreenLine.bWestbound,
                            GreenLine.cWestbound,
                            GreenLine.dWestbound,
                            GreenLine.eWestbound,
                        ),
                        emptySet(),
                        listOf(
                            objects.upcomingTrip(prediction1),
                            objects.upcomingTrip(prediction2),
                            objects.upcomingTrip(prediction3),
                        ),
                        emptyList(),
                        true,
                        true,
                        null,
                        emptyList(),
                        context,
                    )
                    .format(now, GreenLine.global),
            )
        }

    @Test
    fun `formats Green Line westbound at Boylston as non-branching showing no trips if predictions unavailable on all branches`() =
        parametricTest {
            val objects = ObjectCollectionBuilder()
            val now = EasternTimeInstant.now()

            val schedule1 = objects.schedule {
                departureTime = now + 15.minutes
                trip = objects.trip(GreenLine.bWestbound)
            }
            val schedule2 = objects.schedule {
                departureTime = now + 15.minutes
                trip = objects.trip(GreenLine.cWestbound)
            }
            val context = anyEnumValue<RouteCardData.Context>()
            val serviceEnded =
                UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.ServiceEndedToday)

            assertEquals(
                LeafFormat.Single(
                    displayRoute = null,
                    headsign = null,
                    UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.PredictionsUnavailable),
                    // The route stop page also shows a service ended tile for the D and E branches,
                    // which have no trips left
                    if (context == RouteCardData.Context.RouteStop)
                        listOf(
                            LeafFormat.Branched.BranchRow(GreenLine.d, "Riverside", serviceEnded),
                            LeafFormat.Branched.BranchRow(
                                GreenLine.e,
                                "Heath Street",
                                serviceEnded,
                            ),
                        )
                    else emptyList(),
                ),
                RouteCardData.Leaf(
                        GreenLine.lineOrRoute,
                        GreenLine.boylston,
                        Direction(null, null, 0),
                        listOf(
                            GreenLine.bWestbound,
                            GreenLine.cWestbound,
                            GreenLine.dWestbound,
                            GreenLine.eWestbound,
                        ),
                        emptySet(),
                        listOf(objects.upcomingTrip(schedule1), objects.upcomingTrip(schedule2)),
                        emptyList(),
                        true,
                        true,
                        null,
                        emptyList(),
                        context,
                    )
                    .format(now, GreenLine.global),
            )
        }

    @Test
    fun `formats Green Line westbound at Kenmore as branching showing alert if disruption on one branch`() =
        parametricTest {
            val objects = GreenLine.objects()
            val now = EasternTimeInstant.now()

            val prediction1 = objects.prediction {
                departureTime = now + 3.minutes
                trip = objects.trip(GreenLine.cWestbound)
                stopId = GreenLine.kenmore.id
            }
            val prediction2 = objects.prediction {
                departureTime = now + 5.minutes
                trip = objects.trip(GreenLine.bWestbound)
                stopId = GreenLine.kenmore.id
            }
            val prediction3 = // Won't be shown - only 2 predictions shown + shuttle
                objects.prediction {
                    departureTime = now + 10.minutes
                    trip = objects.trip(GreenLine.bWestbound)
                    stopId = GreenLine.kenmore.id
                }
            val alert = objects.alert {
                effect = Alert.Effect.Shuttle
                informedEntity =
                    mutableListOf(
                        Alert.InformedEntity(
                            activities = listOf(Alert.InformedEntity.Activity.Board),
                            directionId = 0,
                            route = GreenLine.d.id,
                            routeType = RouteType.LIGHT_RAIL,
                            stop = GreenLine.kenmore.id,
                            trip = null,
                        ),
                    )
            }

            assertEquals(
                LeafFormat.branched {
                    branchRow(
                        GreenLine.c,
                        "Cleveland Circle",
                        UpcomingFormat.Some(
                            UpcomingFormat.Some.FormattedTrip(
                                objects.upcomingTrip(prediction1),
                                RouteType.LIGHT_RAIL,
                                TripInstantDisplay.Minutes(3, false),
                                lastTrip = false,
                            ),
                            null,
                        ),
                    )
                    branchRow(
                        GreenLine.b,
                        "Boston College",
                        UpcomingFormat.Some(
                            UpcomingFormat.Some.FormattedTrip(
                                objects.upcomingTrip(prediction2),
                                RouteType.LIGHT_RAIL,
                                TripInstantDisplay.Minutes(5, false),
                                lastTrip = false,
                            ),
                            null,
                        ),
                    )
                    branchRow(
                        GreenLine.d,
                        "Riverside",
                        UpcomingFormat.Disruption(alert, MapStopRoute.matching(GreenLine.d)),
                    )
                },
                RouteCardData.Leaf(
                        GreenLine.lineOrRoute,
                        GreenLine.kenmore,
                        Direction(null, null, 0),
                        listOf(
                            GreenLine.bWestbound,
                            GreenLine.cWestbound,
                            GreenLine.dWestbound,
                            GreenLine.eWestbound,
                        ),
                        setOf(GreenLine.kenmore.id),
                        listOf(
                            objects.upcomingTrip(prediction1),
                            objects.upcomingTrip(prediction2),
                            objects.upcomingTrip(prediction3),
                        ),
                        listOf(alert),
                        true,
                        true,
                        null,
                        emptyList(),
                        anyEnumValueExcept(RouteCardData.Context.RouteStop),
                    )
                    .format(now, GreenLine.global),
            )
        }

    @Test
    fun `formats Green Line westbound at Kenmore as branching showing alerts if disruption on 2 branches`() =
        parametricTest {
            val objects = GreenLine.objects()
            val now = EasternTimeInstant.now()

            val prediction1 = objects.prediction {
                departureTime = now + 3.minutes
                trip = objects.trip(GreenLine.cWestbound)
                stopId = GreenLine.kenmore.id
            }

            val prediction2 = objects.prediction {
                departureTime = now + 5.minutes
                trip = objects.trip(GreenLine.cWestbound)
                stopId = GreenLine.kenmore.id
            }
            val alert = objects.alert {
                effect = Alert.Effect.Shuttle
                informedEntity =
                    mutableListOf(
                        Alert.InformedEntity(
                            activities = listOf(Alert.InformedEntity.Activity.Board),
                            directionId = 0,
                            route = GreenLine.b.id,
                            routeType = RouteType.LIGHT_RAIL,
                            stop = GreenLine.kenmore.id,
                            trip = null,
                        ),
                        Alert.InformedEntity(
                            activities = listOf(Alert.InformedEntity.Activity.Board),
                            directionId = 0,
                            route = GreenLine.d.id,
                            routeType = RouteType.LIGHT_RAIL,
                            stop = GreenLine.kenmore.id,
                            trip = null,
                        ),
                    )
            }

            assertEquals(
                LeafFormat.branched {
                    branchRow(
                        GreenLine.c,
                        "Cleveland Circle",
                        UpcomingFormat.Some(
                            UpcomingFormat.Some.FormattedTrip(
                                objects.upcomingTrip(prediction1),
                                RouteType.LIGHT_RAIL,
                                TripInstantDisplay.Minutes(3, false),
                                lastTrip = false,
                            ),
                            null,
                        ),
                    )
                    branchRow(
                        GreenLine.b,
                        "Boston College",
                        UpcomingFormat.Disruption(alert, MapStopRoute.matching(GreenLine.b)),
                    )
                    branchRow(
                        GreenLine.d,
                        "Riverside",
                        UpcomingFormat.Disruption(alert, MapStopRoute.matching(GreenLine.d)),
                    )
                },
                RouteCardData.Leaf(
                        GreenLine.lineOrRoute,
                        GreenLine.kenmore,
                        Direction(null, null, 0),
                        listOf(
                            GreenLine.bWestbound,
                            GreenLine.cWestbound,
                            GreenLine.dWestbound,
                            GreenLine.eWestbound,
                        ),
                        setOf(GreenLine.kenmore.id),
                        listOf(
                            objects.upcomingTrip(prediction1),
                            objects.upcomingTrip(prediction2),
                        ),
                        listOf(alert),
                        true,
                        true,
                        null,
                        emptyList(),
                        anyEnumValueExcept(RouteCardData.Context.RouteStop),
                    )
                    .format(now, GreenLine.global),
            )
        }

    @Test
    fun `formats Green Line westbound at Boylston as branching showing no trips if disruption and predictions unavailable`() =
        parametricTest {
            val objects = GreenLine.objects()
            val now = EasternTimeInstant.now()

            val alert = objects.alert {
                effect = Alert.Effect.Shuttle
                informedEntity =
                    mutableListOf(
                        Alert.InformedEntity(
                            activities = listOf(Alert.InformedEntity.Activity.Board),
                            directionId = 0,
                            route = GreenLine.d.id,
                            routeType = RouteType.LIGHT_RAIL,
                            stop = GreenLine.boylston.id,
                            trip = null,
                        ),
                    )
            }

            val schedB = objects.schedule {
                departureTime = now + 3.minutes
                trip = objects.trip(GreenLine.bWestbound)
                stopId = GreenLine.boylston.id
            }

            val schedC = objects.schedule {
                departureTime = now + 5.minutes
                trip = objects.trip(GreenLine.cWestbound)
                stopId = GreenLine.boylston.id
            }

            val schedD = objects.schedule {
                departureTime = now + 7.minutes
                trip = objects.trip(GreenLine.dWestbound)
                stopId = GreenLine.boylston.id
            }

            val schedE = objects.schedule {
                departureTime = now + 9.minutes
                trip = objects.trip(GreenLine.dWestbound)
                stopId = GreenLine.boylston.id
            }

            assertEquals(
                LeafFormat.branched {
                    branchRow(
                        GreenLine.b,
                        "Boston College",
                        UpcomingFormat.NoTrips(
                            UpcomingFormat.NoTripsFormat.PredictionsUnavailable,
                            null,
                        ),
                    )
                    branchRow(
                        GreenLine.c,
                        "Cleveland Circle",
                        UpcomingFormat.NoTrips(
                            UpcomingFormat.NoTripsFormat.PredictionsUnavailable,
                            null,
                        ),
                    )
                    branchRow(
                        GreenLine.d,
                        "Riverside",
                        UpcomingFormat.Disruption(alert, MapStopRoute.matching(GreenLine.d)),
                    )
                },
                RouteCardData.Leaf(
                        GreenLine.lineOrRoute,
                        GreenLine.boylston,
                        Direction(null, null, 0),
                        listOf(
                            GreenLine.bWestbound,
                            GreenLine.cWestbound,
                            GreenLine.dWestbound,
                            GreenLine.eWestbound,
                        ),
                        setOf(GreenLine.boylston.id),
                        listOf(
                            objects.upcomingTrip(schedB),
                            objects.upcomingTrip(schedC),
                            objects.upcomingTrip(schedD),
                            objects.upcomingTrip(schedE),
                        ),
                        listOf(alert),
                        true,
                        mapOf(
                            GreenLine.bWestbound.id to true,
                            GreenLine.cWestbound.id to true,
                            GreenLine.dWestbound.id to true,
                            GreenLine.eWestbound.id to true,
                        ),
                        null,
                        emptyList(),
                        anyEnumValueExcept(RouteCardData.Context.RouteStop),
                    )
                    .format(now, GreenLine.global),
            )
        }

    @Test
    fun `formats Green Line westbound at Boylston as non-branching if disruption on all branches`() =
        parametricTest {
            val objects = GreenLine.objects()
            val now = EasternTimeInstant.now()
            val alert = objects.alert {
                effect = Alert.Effect.Shuttle
                informedEntity =
                    mutableListOf(
                        Alert.InformedEntity(
                            activities = listOf(Alert.InformedEntity.Activity.Board),
                            directionId = 0,
                            route = GreenLine.b.id,
                            routeType = RouteType.LIGHT_RAIL,
                            stop = GreenLine.boylston.id,
                            trip = null,
                        ),
                        Alert.InformedEntity(
                            activities = listOf(Alert.InformedEntity.Activity.Board),
                            directionId = 0,
                            route = GreenLine.c.id,
                            routeType = RouteType.LIGHT_RAIL,
                            stop = GreenLine.boylston.id,
                            trip = null,
                        ),
                        Alert.InformedEntity(
                            activities = listOf(Alert.InformedEntity.Activity.Board),
                            directionId = 0,
                            route = GreenLine.d.id,
                            routeType = RouteType.LIGHT_RAIL,
                            stop = GreenLine.boylston.id,
                            trip = null,
                        ),
                        Alert.InformedEntity(
                            activities = listOf(Alert.InformedEntity.Activity.Board),
                            directionId = 0,
                            route = GreenLine.e.id,
                            routeType = RouteType.LIGHT_RAIL,
                            stop = GreenLine.boylston.id,
                            trip = null,
                        ),
                    )
            }

            assertEquals(
                LeafFormat.Single(
                    displayRoute = null,
                    headsign = null,
                    UpcomingFormat.Disruption(alert, MapStopRoute.matching(GreenLine.b)),
                ),
                RouteCardData.Leaf(
                        GreenLine.lineOrRoute,
                        GreenLine.boylston,
                        Direction(null, null, 0),
                        listOf(
                            GreenLine.bWestbound,
                            GreenLine.cWestbound,
                            GreenLine.dWestbound,
                            GreenLine.eWestbound,
                        ),
                        setOf(GreenLine.boylston.id),
                        listOf(),
                        listOf(alert),
                        true,
                        true,
                        null,
                        emptyList(),
                        anyEnumValueExcept(RouteCardData.Context.RouteStop),
                    )
                    .format(now, GreenLine.global),
            )
        }

    @Test
    fun `formats suspension alert as single when there is a stop_headsign for stop`() =
        parametricTest {
            val objects = ObjectCollectionBuilder()
            val route = objects.route { type = RouteType.FERRY }

            val stop1 = objects.stop {}
            val stop2 = objects.stop {}
            val stop3 = objects.stop {}

            val representativeTrip = objects.trip {
                routeId = route.id.idText
                routePatternId = "rp1"
                directionId = 0
                stopIds = listOf(stop1.id, stop2.id)
                headsign = "Quincy Loop"
            }

            val rp1 =
                objects.routePattern(route) {
                    id = "rp1"
                    typicality = RoutePattern.Typicality.Typical
                    representativeTripId = representativeTrip.id
                }

            // Pattern 2 isn't scheduled, but because typical will treat this as branched
            val representativeTrip2 = objects.trip {
                routeId = route.id.idText
                routePatternId = "rp2"
                directionId = 0
                stopIds = listOf(stop1.id, stop3.id)
                headsign = "Quincy Loop"
            }

            val rp2 =
                objects.routePattern(route) {
                    id = "rp2"
                    typicality = RoutePattern.Typicality.Typical
                    representativeTripId = representativeTrip.id
                }
            val now = EasternTimeInstant.now()
            val alert = objects.alert {
                effect = Alert.Effect.Suspension
                informedEntity =
                    mutableListOf(
                        Alert.InformedEntity(
                            activities =
                                listOf(
                                    Alert.InformedEntity.Activity.Board,
                                    Alert.InformedEntity.Activity.Exit,
                                    Alert.InformedEntity.Activity.Ride,
                                ),
                            directionId = 0,
                            route = route.id,
                            routeType = RouteType.FERRY,
                            stop = stop1.id,
                            trip = null,
                        ),
                    )
            }

            val schedule = objects.schedule {
                tripId = representativeTrip.id
                stopId = stop1.id
                departureTime = now + 5.minutes
                stopHeadsign = "Central Wharf"
            }

            assertEquals(
                LeafFormat.Single(
                    displayRoute = null,
                    headsign = null,
                    UpcomingFormat.Disruption(alert, MapStopRoute.matching(route)),
                ),
                RouteCardData.Leaf(
                        LineOrRoute.Route(route),
                        stop1,
                        Direction(0, route),
                        listOf(rp1, rp2),
                        setOf(stop1.id),
                        listOf(UpcomingTrip(representativeTrip, schedule)),
                        listOf(alert),
                        true,
                        true,
                        null,
                        emptyList(),
                        anyEnumValueExcept(RouteCardData.Context.RouteStop),
                    )
                    .format(now, GlobalResponse(objects)),
            )
        }

    @Test
    fun `filters alerts by trip`() {
        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val stop = objects.stop()
        val trip1 = objects.trip()
        val trip2 = objects.trip()
        val trip3 = objects.trip()
        val generalAlert = objects.alert {
            informedEntity(listOf(Alert.InformedEntity.Activity.Board))
        }
        val trip1Alert = objects.alert {
            informedEntity(listOf(Alert.InformedEntity.Activity.Board), trip = trip1.id)
        }
        val trip2Alert = objects.alert {
            informedEntity(listOf(Alert.InformedEntity.Activity.Board), trip = trip2.id)
        }
        val leaf =
            RouteCardData.Leaf(
                LineOrRoute.Route(route),
                stop,
                direction = Direction(0, route),
                routePatterns = emptyList(),
                stopIds = emptySet(),
                upcomingTrips = listOf(),
                alertsHere = listOf(generalAlert, trip1Alert, trip2Alert),
                hasSchedulesToday = true,
                allDataLoaded = true,
                subwayServiceStartTime = null,
                alertsDownstream = listOf(generalAlert, trip1Alert, trip2Alert),
                context = RouteCardData.Context.RouteStop,
            )

        assertEquals(listOf(generalAlert, trip1Alert, trip2Alert), leaf.alertsHere(tripId = null))
        assertEquals(listOf(generalAlert, trip1Alert), leaf.alertsHere(tripId = trip1.id))
        assertEquals(listOf(generalAlert, trip2Alert), leaf.alertsHere(tripId = trip2.id))
        assertEquals(listOf(generalAlert), leaf.alertsHere(tripId = trip3.id))
        assertEquals(
            listOf(generalAlert, trip1Alert, trip2Alert),
            leaf.alertsDownstream(routeId = null, tripId = null),
        )
        assertEquals(
            listOf(generalAlert, trip1Alert),
            leaf.alertsDownstream(routeId = null, tripId = trip1.id),
        )
        assertEquals(
            listOf(generalAlert, trip2Alert),
            leaf.alertsDownstream(routeId = null, tripId = trip2.id),
        )
        assertEquals(listOf(generalAlert), leaf.alertsDownstream(routeId = null, tripId = trip3.id))
    }

    @Test
    fun `alertsDownstream route match`() {
        val objects = ObjectCollectionBuilder()
        val route1 = objects.route()
        val route2 = objects.route()
        val route3 = objects.route()
        val stop = objects.stop()
        val generalAlert = objects.alert {
            informedEntity(listOf(Alert.InformedEntity.Activity.Board))
        }
        val route1Alert = objects.alert {
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                route = route1.id.idText,
            )
        }
        val route2Alert = objects.alert {
            informedEntity(
                listOf(Alert.InformedEntity.Activity.Board),
                route = route2.id.idText,
            )
        }
        val leaf =
            RouteCardData.Leaf(
                LineOrRoute.Route(route1),
                stop,
                direction = Direction(0, route1),
                routePatterns = emptyList(),
                stopIds = emptySet(),
                upcomingTrips = listOf(),
                alertsHere = listOf(),
                hasSchedulesToday = true,
                allDataLoaded = true,
                subwayServiceStartTime = null,
                alertsDownstream = listOf(generalAlert, route1Alert, route2Alert),
                context = RouteCardData.Context.RouteStop,
            )

        assertEquals(
            listOf(generalAlert, route1Alert, route2Alert),
            leaf.alertsDownstream(routeId = null),
        )
        assertEquals(
            listOf(generalAlert, route1Alert),
            leaf.alertsDownstream(routeId = route1.id),
        )
        assertEquals(
            listOf(generalAlert, route2Alert),
            leaf.alertsDownstream(routeId = route2.id),
        )
    }

    /**
     * Like Park Street eastbound, where the B and C branches share the Government Center headsign.
     */
    private class GreenLineBranchesFixture(val now: EasternTimeInstant = EasternTimeInstant.now()) {
        val objects = ObjectCollectionBuilder()
        val line = objects.line { id = "line-Green" }
        val b = objects.route {
            id = "Green-B"
            type = RouteType.LIGHT_RAIL
            lineId = line.id.idText
        }
        val c = objects.route {
            id = "Green-C"
            type = RouteType.LIGHT_RAIL
            lineId = line.id.idText
        }

        fun pattern(
            route: Route,
            sortOrder: Int,
            typicality: RoutePattern.Typicality,
            headsign: String = "Government Center",
        ) =
            objects.routePattern(route) {
                this.sortOrder = sortOrder
                this.typicality = typicality
                representativeTrip { this.headsign = headsign }
            }

        val bTypical = pattern(b, 1, RoutePattern.Typicality.Typical)
        val cTypical = pattern(c, 2, RoutePattern.Typicality.Typical)
        // Like the last trips of the service day, which often start or end somewhere else
        val bDeviation = pattern(b, 3, RoutePattern.Typicality.Deviation)
        // Like a diversion with the same headsign
        val bAtypical = pattern(b, 4, RoutePattern.Typicality.Atypical)
        // A short turn, which isn't a branch of its own
        val bKenmore = pattern(b, 5, RoutePattern.Typicality.Atypical, headsign = "Kenmore")
        val stop = objects.stop()

        fun predicted(pattern: RoutePattern, minutes: Int) =
            objects.upcomingTrip(
                objects.prediction {
                    departureTime = now + minutes.minutes
                    trip = objects.trip(pattern)
                    stopId = stop.id
                },
            )

        fun scheduled(pattern: RoutePattern, minutes: Int, stopHeadsign: String? = null) =
            objects.upcomingTrip(
                objects.schedule {
                    departureTime = now + minutes.minutes
                    trip = objects.trip(pattern)
                    stopId = stop.id
                    this.stopHeadsign = stopHeadsign
                },
            )

        fun leaf(
            vararg upcomingTrips: UpcomingTrip,
            context: RouteCardData.Context = RouteCardData.Context.RouteStop,
            subwayServiceStartTime: EasternTimeInstant? = null,
        ) =
            RouteCardData.Leaf(
                LineOrRoute.Line(line, setOf(b, c)),
                stop,
                Direction(1, b),
                listOf(bTypical, cTypical, bDeviation, bAtypical, bKenmore),
                setOf(stop.id),
                upcomingTrips.toList().sorted(),
                emptyList(),
                allDataLoaded = true,
                hasSchedulesToday = true,
                subwayServiceStartTime = subwayServiceStartTime,
                emptyList(),
                context,
            )

        fun format(
            vararg upcomingTrips: UpcomingTrip,
            subwayServiceStartTime: EasternTimeInstant? = null,
        ): LeafFormat =
            leaf(*upcomingTrips, subwayServiceStartTime = subwayServiceStartTime)
                .format(now, GlobalResponse(objects))

        fun tileGroups(
            vararg upcomingTrips: UpcomingTrip,
            context: RouteCardData.Context = RouteCardData.Context.RouteStop,
            subwayServiceStartTime: EasternTimeInstant? = null,
        ): TileGroups {
            val leaf =
                leaf(
                    *upcomingTrips,
                    context = context,
                    subwayServiceStartTime = subwayServiceStartTime,
                )
            return leaf.groupTiles(leaf.format(now, GlobalResponse(objects)), null)
        }

        fun serviceEndedRow(route: Route) =
            LeafFormat.Branched.BranchRow(
                route,
                "Government Center",
                UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.ServiceEndedToday),
            )

        fun earlyMorningRow(route: Route, firstTrip: EasternTimeInstant) =
            LeafFormat.Branched.BranchRow(
                route,
                "Government Center",
                UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.SubwayEarlyMorning(firstTrip)),
            )
    }

    @Test
    fun `route stop shows service ended for a branch after its last trip`() {
        val fixture = GreenLineBranchesFixture()
        val cPredicted = fixture.predicted(fixture.cTypical, 5)
        assertEquals(
            listOf(
                LeafFormat.Branched.BranchRow(
                    fixture.b,
                    "Government Center",
                    UpcomingFormat.NoTrips(UpcomingFormat.NoTripsFormat.ServiceEndedToday),
                ),
            ),
            fixture.tileGroups(cPredicted).serviceGaps,
        )
        assertEquals(
            emptyList(),
            fixture
                .tileGroups(cPredicted, context = RouteCardData.Context.NearbyTransit)
                .serviceGaps,
        )
    }

    @Test
    fun `route stop doesn't show service ended for a branch that still has a tile`() {
        val fixture = GreenLineBranchesFixture()
        val tileGroups =
            fixture.tileGroups(
                fixture.predicted(fixture.bAtypical, 3),
                fixture.predicted(fixture.cTypical, 5),
            )
        assertEquals(listOf(fixture.b, fixture.c), tileGroups.predicted.map { it.route })
        assertEquals(emptyList(), tileGroups.serviceGaps)
    }

    @Test
    fun `route stop branch isn't service ended while it has later scheduled trips on other patterns`() {
        val fixture = GreenLineBranchesFixture()
        val tileGroups =
            fixture.tileGroups(
                fixture.predicted(fixture.cTypical, 5),
                fixture.scheduled(fixture.bDeviation, 40),
            )
        assertEquals(emptyList(), tileGroups.serviceGaps)
    }

    @Test
    fun `route stop branch isn't service ended when its later trips have a different stop headsign`() {
        val fixture = GreenLineBranchesFixture()
        val tileGroups =
            fixture.tileGroups(
                fixture.predicted(fixture.cTypical, 5),
                fixture.scheduled(fixture.bTypical, 40, stopHeadsign = "Park Street"),
            )
        assertEquals(emptyList(), tileGroups.serviceGaps)
    }

    @Test
    fun `route stop shows the last trip of each branch as a trailing tile`() {
        val fixture = GreenLineBranchesFixture()
        val bLast = fixture.scheduled(fixture.bTypical, 30)
        val cLast = fixture.scheduled(fixture.cTypical, 35)
        val tileGroups =
            fixture.tileGroups(
                fixture.predicted(fixture.bTypical, 3),
                fixture.predicted(fixture.cTypical, 5),
                fixture.scheduled(fixture.bTypical, 20),
                bLast,
                cLast,
            )
        assertEquals(listOf(bLast, cLast), tileGroups.trailing.map { it.upcoming })
        assertTrue(tileGroups.showPredictionsNotYetAvailable)
    }

    @Test
    fun `route stop shows a branch's last trip on another pattern as a trailing tile`() {
        val fixture = GreenLineBranchesFixture()
        val lastTrip = fixture.scheduled(fixture.bDeviation, 40)
        val tileGroups =
            fixture.tileGroups(
                fixture.predicted(fixture.bTypical, 3),
                fixture.predicted(fixture.cTypical, 5),
                lastTrip,
            )
        assertEquals(listOf(lastTrip), tileGroups.trailing.map { it.upcoming })
        assertEquals(emptyList(), tileGroups.serviceGaps)
    }

    @Test
    fun `route stop shows a trailing tile for a branch without predictions`() {
        val fixture = GreenLineBranchesFixture()
        val bLast = fixture.scheduled(fixture.bTypical, 30)
        val tileGroups =
            fixture.tileGroups(
                fixture.predicted(fixture.cTypical, 5),
                fixture.scheduled(fixture.bTypical, 20),
                bLast,
            )
        assertEquals(listOf(bLast), tileGroups.trailing.map { it.upcoming })
        assertTrue(tileGroups.showPredictionsNotYetAvailable)
        assertEquals(emptyList(), tileGroups.serviceGaps)
    }

    @Test
    fun `route stop doesn't show trailing tiles when nothing at the stop is predicted`() {
        val fixture = GreenLineBranchesFixture()
        val tileGroups =
            fixture.tileGroups(
                fixture.scheduled(fixture.bTypical, 30),
                fixture.scheduled(fixture.cTypical, 35),
            )
        assertEquals(emptyList(), tileGroups.predicted + tileGroups.trailing)
    }

    @Test
    fun `route stop doesn't show a trailing tile for a headsign that isn't a branch`() {
        val fixture = GreenLineBranchesFixture()
        val tileGroups =
            fixture.tileGroups(
                fixture.predicted(fixture.bTypical, 3),
                fixture.predicted(fixture.cTypical, 5),
                fixture.scheduled(fixture.bKenmore, 30),
            )
        assertEquals(emptyList(), tileGroups.trailing)
    }

    @Test
    fun `nearby transit doesn't show trailing tiles`() {
        val fixture = GreenLineBranchesFixture()
        val tileGroups =
            fixture.tileGroups(
                fixture.predicted(fixture.bTypical, 3),
                fixture.predicted(fixture.cTypical, 5),
                fixture.scheduled(fixture.bTypical, 30),
                context = RouteCardData.Context.NearbyTransit,
            )
        assertEquals(emptyList(), tileGroups.trailing)
    }

    @Test
    fun `route stop shows service ended tiles when every branch has ended`() {
        val fixture = GreenLineBranchesFixture()
        assertEquals(
            UpcomingFormat.NoTripsFormat.ServiceEndedToday,
            fixture.format().noPredictionsStatus(),
        )
        assertEquals(
            listOf(fixture.serviceEndedRow(fixture.b), fixture.serviceEndedRow(fixture.c)),
            fixture.tileGroups().serviceGaps,
        )
    }

    @Test
    fun `route stop shows a service ended tile when the other branch has no predictions`() {
        val fixture = GreenLineBranchesFixture()
        val cScheduled = fixture.scheduled(fixture.cTypical, 10)
        assertEquals(
            UpcomingFormat.NoTripsFormat.PredictionsUnavailable,
            fixture.format(cScheduled).noPredictionsStatus(),
        )
        assertEquals(
            listOf(fixture.serviceEndedRow(fixture.b)),
            fixture.tileGroups(cScheduled).serviceGaps,
        )
    }

    @Test
    fun `route stop shows the first trip of each branch before service starts`() {
        val fixture = GreenLineBranchesFixture(EasternTimeInstant(2026, Month.JUNE, 18, 4, 0))
        val serviceStart = fixture.now + 60.minutes
        val trips =
            arrayOf(
                // Like a first trip that starts at the carhouse
                fixture.scheduled(fixture.bDeviation, 60),
                fixture.scheduled(fixture.bTypical, 80),
                fixture.scheduled(fixture.cTypical, 70),
            )
        assertEquals(
            UpcomingFormat.NoTripsFormat.SubwayEarlyMorning(serviceStart),
            fixture.format(*trips, subwayServiceStartTime = serviceStart).noPredictionsStatus(),
        )
        assertEquals(
            listOf(
                fixture.earlyMorningRow(fixture.b, serviceStart),
                fixture.earlyMorningRow(fixture.c, fixture.now + 70.minutes),
            ),
            fixture.tileGroups(*trips, subwayServiceStartTime = serviceStart).serviceGaps,
        )
    }

    @Test
    fun `route stop orders first trip tiles by time`() {
        val fixture = GreenLineBranchesFixture(EasternTimeInstant(2026, Month.JUNE, 18, 4, 0))
        val serviceStart = fixture.now + 50.minutes
        val trips =
            arrayOf(
                fixture.scheduled(fixture.bTypical, 60),
                fixture.scheduled(fixture.cTypical, 50),
            )
        assertEquals(
            listOf(
                fixture.earlyMorningRow(fixture.c, serviceStart),
                fixture.earlyMorningRow(fixture.b, fixture.now + 60.minutes),
            ),
            fixture.tileGroups(*trips, subwayServiceStartTime = serviceStart).serviceGaps,
        )
    }

    @Test
    fun `route stop doesn't show first trip tiles before 3 30`() {
        val fixture = GreenLineBranchesFixture(EasternTimeInstant(2026, Month.JUNE, 18, 3, 15))
        val serviceStart = fixture.now + 60.minutes
        val trips =
            arrayOf(
                fixture.scheduled(fixture.bTypical, 60),
                fixture.scheduled(fixture.cTypical, 70),
            )
        assertEquals(
            UpcomingFormat.NoTripsFormat.PredictionsUnavailable,
            fixture.format(*trips, subwayServiceStartTime = serviceStart).noPredictionsStatus(),
        )
        assertEquals(
            emptyList(),
            fixture.tileGroups(*trips, subwayServiceStartTime = serviceStart).serviceGaps,
        )
    }

    @Test
    fun `route stop doesn't show first trip tiles after service at the stop starts`() {
        // Trips that already left aren't loaded, so a branch's next trip may not be its first
        val fixture = GreenLineBranchesFixture(EasternTimeInstant(2026, Month.JUNE, 18, 12, 0))
        val trips =
            arrayOf(
                fixture.scheduled(fixture.bTypical, 10),
                fixture.scheduled(fixture.cTypical, 15),
            )
        val tileGroups = fixture.tileGroups(*trips, subwayServiceStartTime = fixture.now - 7.hours)
        assertEquals(emptyList(), tileGroups.serviceGaps)
    }

    /** Red Line northbound, where the Ashmont and Braintree patterns are one branch to Alewife */
    private fun redLineNorthboundLeaf(
        upcomingTrips: List<UpcomingTrip>,
        subwayServiceStartTime: EasternTimeInstant?,
    ) =
        RouteCardData.Leaf(
            RedLine.lineOrRoute,
            RedLine.jfkUmass.itself,
            Direction(1, RedLine.route),
            listOf(RedLine.ashmontNorth, RedLine.braintreeNorth),
            setOf(RedLine.jfkUmass.itself.id),
            upcomingTrips,
            emptyList(),
            allDataLoaded = true,
            hasSchedulesToday = true,
            subwayServiceStartTime = subwayServiceStartTime,
            emptyList(),
            RouteCardData.Context.RouteStop,
        )

    @Test
    fun `route stop doesn't show service ended tiles without branches`() {
        val leaf = redLineNorthboundLeaf(emptyList(), null)
        val format = leaf.format(EasternTimeInstant.now(), RedLine.global)
        assertEquals(UpcomingFormat.NoTripsFormat.ServiceEndedToday, format.noPredictionsStatus())
        assertEquals(emptyList(), leaf.groupTiles(format, null).serviceGaps)
    }

    @Test
    fun `route stop doesn't show first trip tiles without branches`() {
        val objects = RedLine.objects()
        val now = EasternTimeInstant(2026, Month.JUNE, 18, 4, 0)
        val firstTrip =
            objects.upcomingTrip(
                objects.schedule {
                    trip = objects.trip(RedLine.ashmontNorth)
                    stopId = RedLine.jfkUmass.north1.id
                    departureTime = now + 60.minutes
                },
            )
        val leaf = redLineNorthboundLeaf(listOf(firstTrip), now + 60.minutes)
        val format = leaf.format(now, RedLine.global)
        assertEquals(
            UpcomingFormat.NoTripsFormat.SubwayEarlyMorning(now + 60.minutes),
            format.noPredictionsStatus(),
        )
        assertEquals(emptyList(), leaf.groupTiles(format, null).serviceGaps)
    }

    private class LaterTripsFixture(
        routeId: String = "Red",
        routeType: RouteType = RouteType.HEAVY_RAIL,
    ) {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val route = objects.route {
            id = routeId
            type = routeType
        }
        val stop = objects.stop()
        val pattern = objects.routePattern(route) { typicality = RoutePattern.Typicality.Typical }

        fun predicted(
            minutes: Int,
            withSchedule: Boolean = true,
            lastTrip: Boolean = false,
            trip: Trip = objects.trip(pattern),
        ): UpcomingTrip {
            val schedule =
                if (withSchedule)
                    objects.schedule {
                        this.trip = trip
                        stopId = stop.id
                        arrivalTime = now + minutes.minutes
                        departureTime = now + minutes.minutes
                    }
                else null
            val prediction = objects.prediction {
                this.trip = trip
                stopId = stop.id
                arrivalTime = now + minutes.minutes
                departureTime = now + minutes.minutes
                this.lastTrip = lastTrip
            }
            return objects.upcomingTrip(schedule, prediction)
        }

        fun scheduled(
            minutes: Int,
            departs: Boolean = true,
            trip: Trip = objects.trip(pattern),
        ): UpcomingTrip {
            val schedule = objects.schedule {
                this.trip = trip
                stopId = stop.id
                arrivalTime = now + minutes.minutes
                departureTime = if (departs) now + minutes.minutes else null
            }
            return objects.upcomingTrip(schedule)
        }

        fun hasLaterTripsWithoutPredictions(vararg upcomingTrips: UpcomingTrip): Boolean =
            tileGroups(*upcomingTrips).showPredictionsNotYetAvailable

        fun trailingTiles(vararg upcomingTrips: UpcomingTrip): List<UpcomingTrip> =
            tileGroups(*upcomingTrips).trailing.map { it.upcoming }

        fun tileGroups(vararg upcomingTrips: UpcomingTrip): TileGroups {
            val leaf =
                RouteCardData.Leaf(
                    lineOrRoute = LineOrRoute.Route(route),
                    stop = stop,
                    direction = Direction(0, route),
                    routePatterns = listOf(pattern),
                    stopIds = setOf(stop.id),
                    upcomingTrips = upcomingTrips.toList().sorted(),
                    alertsHere = emptyList(),
                    allDataLoaded = true,
                    hasSchedulesToday = true,
                    subwayServiceStartTime = null,
                    alertsDownstream = emptyList(),
                    context = RouteCardData.Context.RouteStop,
                )
            return leaf.groupTiles(leaf.format(now, GlobalResponse(objects)), null)
        }
    }

    @Test
    fun `hasLaterTripsWithoutPredictions when subway has schedules after last prediction`() {
        val fixture = LaterTripsFixture()
        assertTrue(
            fixture.hasLaterTripsWithoutPredictions(
                fixture.predicted(5),
                fixture.predicted(10),
                fixture.scheduled(20),
            ),
        )
    }

    @Test
    fun `hasLaterTripsWithoutPredictions for Silver Line`() {
        val fixture = LaterTripsFixture("742", RouteType.BUS)
        assertTrue(
            fixture.hasLaterTripsWithoutPredictions(fixture.predicted(5), fixture.scheduled(20)),
        )
    }

    @Test
    fun `hasLaterTripsWithoutPredictions is false when all schedules are predicted`() {
        val fixture = LaterTripsFixture()
        assertFalse(
            fixture.hasLaterTripsWithoutPredictions(fixture.predicted(5), fixture.predicted(10)),
        )
    }

    @Test
    fun `hasLaterTripsWithoutPredictions is false when a later added trip is predicted`() {
        val fixture = LaterTripsFixture()
        assertFalse(
            fixture.hasLaterTripsWithoutPredictions(
                fixture.predicted(5),
                fixture.scheduled(20),
                fixture.predicted(25, withSchedule = false),
            ),
        )
    }

    @Test
    fun `hasLaterTripsWithoutPredictions ignores arrival only schedules`() {
        val fixture = LaterTripsFixture()
        assertFalse(
            fixture.hasLaterTripsWithoutPredictions(
                fixture.predicted(5),
                fixture.scheduled(20, departs = false),
            ),
        )
    }

    @Test
    fun `hasLaterTripsWithoutPredictions ignores later schedules with non-stopping predictions`() {
        val fixture = LaterTripsFixture()
        val cancelledTrip = fixture.objects.trip { routeId = fixture.route.id.idText }
        val cancelled =
            fixture.objects.upcomingTrip(
                fixture.objects.schedule {
                    trip = cancelledTrip
                    stopId = fixture.stop.id
                    departureTime = fixture.now + 20.minutes
                },
                fixture.objects.prediction {
                    trip = cancelledTrip
                    stopId = fixture.stop.id
                    scheduleRelationship = Prediction.ScheduleRelationship.Cancelled
                },
            )
        assertFalse(fixture.hasLaterTripsWithoutPredictions(fixture.predicted(5), cancelled))
    }

    @Test
    fun `hasLaterTripsWithoutPredictions is false when there are no tiles`() {
        val fixture = LaterTripsFixture()
        assertFalse(fixture.hasLaterTripsWithoutPredictions(fixture.scheduled(20)))
    }

    @Test
    fun `hasLaterTripsWithoutPredictions is false for modes that show schedules`() {
        val fixture = LaterTripsFixture("CR-Worcester", RouteType.COMMUTER_RAIL)
        assertFalse(
            fixture.hasLaterTripsWithoutPredictions(fixture.predicted(5), fixture.scheduled(20)),
        )
    }

    @Test
    fun `trailing tiles include the last scheduled subway trip`() {
        val fixture = LaterTripsFixture()
        val lastTrip = fixture.scheduled(30)
        assertEquals(
            listOf(lastTrip),
            fixture.trailingTiles(
                fixture.predicted(5),
                fixture.scheduled(20),
                lastTrip,
            ),
        )
        assertTrue(
            fixture.hasLaterTripsWithoutPredictions(
                fixture.predicted(5),
                fixture.scheduled(20),
                fixture.scheduled(30),
            ),
        )
    }

    @Test
    fun `trailing tiles are empty for non-subway routes`() {
        val fixture = LaterTripsFixture("742", RouteType.BUS)
        assertEquals(
            emptyList(),
            fixture.trailingTiles(fixture.predicted(5), fixture.scheduled(20)),
        )
    }

    @Test
    fun `no trailing tile when a predicted trip on the branch is flagged as the last trip`() {
        val fixture = LaterTripsFixture()
        assertEquals(
            emptyList(),
            fixture.trailingTiles(
                fixture.predicted(5, lastTrip = true),
                fixture.scheduled(20),
                fixture.scheduled(30),
            ),
        )
    }

    @Test
    fun `no trailing tile when a predicted tile has the same trip ID as the last trip`() {
        val fixture = LaterTripsFixture()
        val trip = fixture.objects.trip(fixture.pattern)
        assertEquals(
            emptyList(),
            fixture.trailingTiles(
                fixture.predicted(5, trip = trip),
                fixture.scheduled(30, trip = trip),
            ),
        )
    }
}
