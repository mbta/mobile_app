package com.mbta.tid.mbta_app.model

import com.mbta.tid.mbta_app.model.TripDetailsStopList.Track
import com.mbta.tid.mbta_app.model.response.AlertsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.response.PredictionsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.TripSchedulesResponse
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Month

class TripDetailsStopListTest {
    // Every good test case deserves its own DSL, right?
    private class TestBuilder {
        val objects = ObjectCollectionBuilder()

        private val childStopId = Regex("""(?<parentStop>[A-Za-z]+)\d+""")

        // Generate stops dynamically based on ID, using a numeric suffix to indicate children.
        fun stop(
            stopId: String,
            childStopIds: List<String> = listOf(),
            connectingStopIds: List<String> = listOf(),
        ): Stop {
            objects.stops[stopId]?.let {
                return it
            }

            val parentStationId =
                when (val match = childStopId.matchEntire(stopId)) {
                    null -> null
                    else -> stop(match.groups["parentStop"]!!.value).id
                }
            return objects.stop {
                id = stopId
                this.parentStationId = parentStationId
                this.childStopIds = childStopIds
                this.connectingStopIds = connectingStopIds
            }
        }

        private var _trip: Trip? = null

        fun trip(block: ObjectCollectionBuilder.TripBuilder.() -> Unit): Trip {
            return objects.trip(block).also { _trip = it }
        }

        fun schedule(stopId: String, stopSequence: Int, routeId: Route.Id = Route.Id("")) =
            objects.schedule {
                this.stopId = stop(stopId).id
                this.stopSequence = stopSequence
                _trip?.let { this.trip = it }
                this.routeId = routeId.idText
            }

        fun prediction(
            stopId: String,
            stopSequence: Int,
            routeId: Route.Id = Route.Id(""),
            time: EasternTimeInstant? = null,
        ) = objects.prediction {
            this.stopId = stop(stopId).id
            this.stopSequence = stopSequence
            _trip?.let { this.trip = it }
            this.routeId = routeId.idText
            this.departureTime = time
        }

        fun pattern(
            patternId: String,
            route: Route,
            typicality: RoutePattern.Typicality = RoutePattern.Typicality.Typical,
        ) =
            objects.routePattern(route) {
                this.id = patternId
                this.typicality = typicality
            }

        fun alert(
            effect: Alert.Effect,
            block: ObjectCollectionBuilder.AlertBuilder.() -> Unit = {},
        ) = objects.alert {
            this.effect = effect
            block()
        }

        private fun defaultTrip() = Trip("trip", 0, "", Route.Id(""))

        fun stopListOf(
            vararg stops: TripDetailsStopList.Entry,
            terminalStop: TripDetailsStopList.Entry? = null,
            trip: Trip? = null,
        ) =
            TripDetailsStopList(
                trip ?: _trip ?: defaultTrip(),
                stops.asList(),
                terminalStop ?: stops.firstOrNull(),
            )

        fun entry(
            stopId: String,
            stopSequence: Int,
            disruption: UpcomingFormat.Disruption? = null,
            alert: Alert? = null,
            schedule: Schedule? = null,
            prediction: Prediction? = null,
            predictionStop: Stop? = null,
            vehicle: Vehicle? = null,
            routes: List<Route> = listOf(),
            trackChange: TrackChange? = null,
            isLastTrip: Boolean = false,
        ) =
            TripDetailsStopList.Entry(
                stop(stopId),
                stopSequence,
                disruption ?: alert?.let { UpcomingFormat.Disruption(it, null) },
                schedule,
                prediction,
                predictionStop ?: objects.stops[prediction?.stopId],
                vehicle,
                routes,
                trackChange = trackChange,
                isLastTrip = isLastTrip,
            )

        fun globalData(patternIdsByStop: Map<String, List<String>> = emptyMap()) =
            GlobalResponse(objects, patternIdsByStop)

        suspend fun fromPieces(
            tripSchedules: TripSchedulesResponse?,
            tripPredictions: PredictionsStreamDataResponse?,
            vehicle: Vehicle? = null,
            patternIdsByStop: Map<String, List<String>> = emptyMap(),
            trip: Trip? = null,
            isLastTrip: Boolean = false,
            transferPredictions: Map<String, PredictionsStreamDataResponse> = emptyMap(),
        ): TripDetailsStopList? {
            val actualTrip = trip ?: _trip ?: defaultTrip()
            return TripDetailsStopList.fromPieces(
                actualTrip,
                tripSchedules,
                tripPredictions,
                vehicle,
                AlertsStreamDataResponse(objects),
                globalData(patternIdsByStop),
                isLastTrip,
                transferPredictions,
            )
        }

        fun schedulesResponseOf(vararg schedules: Schedule) =
            TripSchedulesResponse.Schedules(schedules.asList())

        fun schedulesResponseOf(vararg stopIds: String) =
            TripSchedulesResponse.StopIds(stopIds.asList())

        fun predictions() = PredictionsStreamDataResponse(objects)
    }

    private fun test(block: suspend TestBuilder.() -> Unit) = runBlocking {
        val builder = TestBuilder()
        builder.block()
    }

    @Test
    fun `test harness generates parent stops automatically`() = test {
        assertEquals("A", stop("A1").parentStationId)
    }

    @Test
    fun `fromPieces returns empty list with no data`() = test {
        val route = objects.route {}
        val trip = trip { routeId = route.id.idText }
        assertEquals(TripDetailsStopList(trip, stops = emptyList()), fromPieces(null, null))
    }

    @Test
    fun `fromPieces returns schedules when there are no predictions`() = test {
        val route = objects.route {}
        trip { routeId = route.id.idText }
        val sched1 = schedule("A", 10, routeId = route.id)
        val sched2 = schedule("B", 20, routeId = route.id)
        val sched3 = schedule("C", 30, routeId = route.id)
        assertEquals(
            stopListOf(
                entry("A", 10, schedule = sched1),
                entry("B", 20, schedule = sched2),
                entry("C", 30, schedule = sched3),
            ),
            fromPieces(schedulesResponseOf(sched1, sched2, sched3), null),
        )
    }

    @Test
    fun `fromPieces returns null with scheduled IDs and no predictions`() = test {
        val route = objects.route {}
        trip { routeId = route.id.idText }
        val sched1 = schedule("A", 10, routeId = route.id)
        val sched2 = schedule("B", 20, routeId = route.id)
        val sched3 = schedule("C", 30, routeId = route.id)
        assertEquals(
            stopListOf(entry("A", 997), entry("B", 998), entry("C", 999)),
            fromPieces(schedulesResponseOf(sched1.stopId, sched2.stopId, sched3.stopId), null),
        )
    }

    @Test
    fun `fromPieces doesn't include disruption on different route when no schedules or predictions`() =
        test {
            objects.route { id = "Red" }
            val trip = trip {
                routeId = "Red"
                directionId = 1
                stopIds = listOf("A", "B", "C")
            }
            val sched1 = schedule("A", 10)
            val sched2 = schedule("B", 20)
            val sched3 = schedule("C", 30)

            val alertOtherRoute =
                alert(Alert.Effect.Suspension) {
                    informedEntity(directionId = 1, route = "Silver", stop = "A")
                }
            assertEquals(
                stopListOf(entry("A", 997, disruption = null), entry("B", 998), entry("C", 999)),
                fromPieces(
                    schedulesResponseOf(sched1.stopId, sched2.stopId, sched3.stopId),
                    null,
                    trip = trip,
                ),
            )
        }

    @Test
    fun `fromPieces returns null with unavailable schedules and no predictions`() = test {
        val route = objects.route {}
        val trip = trip { routeId = route.id.idText }
        assertEquals(
            TripDetailsStopList(trip, stops = emptyList()),
            fromPieces(TripSchedulesResponse.Unknown, null),
        )
    }

    @Test
    fun `fromPieces preserves predictions with no schedules`() = test {
        val route = objects.route {}
        trip { routeId = route.id.idText }
        val pred1 = prediction("A", 10, routeId = route.id)
        val pred2 = prediction("B", 20, routeId = route.id)
        val pred3 = prediction("C", 30, routeId = route.id)
        assertEquals(
            stopListOf(
                entry("A", 10, prediction = pred1),
                entry("B", 20, prediction = pred2),
                entry("C", 30, prediction = pred3),
            ),
            fromPieces(null, predictions()),
        )
    }

    @Test
    fun `fromPieces matches full set of predictions to full set of schedules`() = test {
        val route = objects.route {}
        trip { routeId = route.id.idText }
        val sched1 = schedule("A", 10, routeId = route.id)
        val sched2 = schedule("B", 20, routeId = route.id)
        val sched3 = schedule("C", 30, routeId = route.id)
        val pred1 = prediction("A", 10, routeId = route.id)
        val pred2 = prediction("B", 20, routeId = route.id)
        val pred3 = prediction("C", 30, routeId = route.id)
        assertEquals(
            stopListOf(
                entry("A", 10, schedule = sched1, prediction = pred1),
                entry("B", 20, schedule = sched2, prediction = pred2),
                entry("C", 30, schedule = sched3, prediction = pred3),
            ),
            fromPieces(schedulesResponseOf(sched1, sched2, sched3), predictions()),
        )
    }

    @Test
    fun `fromPieces aligns scheduled stop IDs with existing predictions`() = test {
        val route = objects.route {}
        trip { routeId = route.id.idText }
        val pred1 = prediction("A", 10, routeId = route.id)
        val pred2 = prediction("B", 20, routeId = route.id)
        val pred3 = prediction("C", 30, routeId = route.id)
        assertEquals(
            stopListOf(
                entry("A", 10, prediction = pred1),
                entry("B", 20, prediction = pred2),
                entry("C", 30, prediction = pred3),
            ),
            fromPieces(schedulesResponseOf("A", "B", "C"), predictions()),
        )
    }

    @Test
    fun `fromPieces extrapolates stop sequences before current predictions`() = test {
        val route = objects.route {}
        trip { routeId = route.id.idText }
        val pred2 = prediction("B", 20, routeId = route.id)
        val pred3 = prediction("C", 30, routeId = route.id)
        assertEquals(
            stopListOf(
                entry("A", 10),
                entry("B", 20, prediction = pred2),
                entry("C", 30, prediction = pred3),
            ),
            fromPieces(schedulesResponseOf("A", "B", "C"), predictions()),
        )
    }

    @Test
    fun `fromPieces extrapolates stop sequences after current predictions`() = test {
        // this case is rare
        val route = objects.route {}
        trip { routeId = route.id.idText }
        val pred1 = prediction("A", 10, routeId = route.id)
        val pred2 = prediction("B", 20, routeId = route.id)
        assertEquals(
            stopListOf(
                entry("A", 10, prediction = pred1),
                entry("B", 20, prediction = pred2),
                entry("C", 30),
            ),
            fromPieces(schedulesResponseOf("A", "B", "C"), predictions()),
        )
    }

    @Test
    fun `fromPieces accepts sibling stops with full schedules`() = test {
        val route = objects.route {}
        trip { routeId = route.id.idText }
        val sched1 = schedule("A1", 10, routeId = route.id)
        val sched2 = schedule("B1", 20, routeId = route.id)
        val sched3 = schedule("C1", 30, routeId = route.id)
        val pred1 = prediction("A2", 10, routeId = route.id)
        val pred2 = prediction("B2", 20, routeId = route.id)
        val pred3 = prediction("C2", 30, routeId = route.id)
        assertEquals(
            stopListOf(
                entry("A2", 10, schedule = sched1, prediction = pred1),
                entry("B2", 20, schedule = sched2, prediction = pred2),
                entry("C2", 30, schedule = sched3, prediction = pred3),
            ),
            fromPieces(schedulesResponseOf(sched1, sched2, sched3), predictions()),
        )
    }

    @Test
    fun `fromPieces accepts sibling stops with stop IDs`() = test {
        val route = objects.route {}
        trip { routeId = route.id.idText }
        stop("A1")
        stop("B1")
        stop("C1")
        val pred1 = prediction("A2", 10, routeId = route.id)
        val pred2 = prediction("B2", 20, routeId = route.id)
        val pred3 = prediction("C2", 30, routeId = route.id)
        assertEquals(
            stopListOf(
                entry("A2", 10, prediction = pred1),
                entry("B2", 20, prediction = pred2),
                entry("C2", 30, prediction = pred3),
            ),
            fromPieces(schedulesResponseOf("A1", "B1", "C1"), predictions()),
        )
    }

    @Test
    fun `fromPieces resolves duplicate predictions towards schedule`() = test {
        // this case is rare
        val route = objects.route {}
        trip { routeId = route.id.idText }
        val pred1 = prediction("A", 10, routeId = route.id)
        val pred2 = prediction("B", 20, routeId = route.id)
        val pred3a = prediction("C1", 30, routeId = route.id)
        val pred3b = prediction("C2", 30, routeId = route.id)
        assertEquals(
            stopListOf(
                entry("A", 10, prediction = pred1),
                entry("B", 20, prediction = pred2),
                entry("C1", 30, prediction = pred3a),
            ),
            fromPieces(schedulesResponseOf("A", "B", "C1"), predictions()),
        )
        assertEquals(
            stopListOf(
                entry("A", 10, prediction = pred1),
                entry("B", 20, prediction = pred2),
                entry("C2", 30, prediction = pred3b),
            ),
            fromPieces(schedulesResponseOf("A", "B", "C2"), predictions()),
        )
    }

    @Test
    fun `fromPieces can deduplicate predictions by stop sequence from real data`() = runBlocking {
        val objects = ObjectCollectionBuilder()
        val route = objects.route {}

        val p1 = objects.prediction {
            arrivalTime = EasternTimeInstant(2024, Month.MAY, 10, 15, 31, 5)
            departureTime = EasternTimeInstant(2024, Month.MAY, 10, 15, 32, 12)
            stopSequence = 600
            stopId = "70200"
            routeId = route.id.idText
        }
        val p2 = objects.prediction {
            arrivalTime = EasternTimeInstant(2024, Month.MAY, 10, 15, 31, 8)
            departureTime = null
            stopSequence = 600
            stopId = "71199"
            routeId = route.id.idText
        }
        val p3 = objects.prediction {
            arrivalTime = EasternTimeInstant(2024, Month.MAY, 10, 15, 33, 7)
            departureTime = null
            stopSequence = 610
            stopId = "70201"
            routeId = route.id.idText
        }

        val predictions = PredictionsStreamDataResponse(objects)

        val schedules = TripSchedulesResponse.StopIds(listOf("70158", "70200", "70201"))

        val boylston = objects.stop {
            id = "70158"
            parentStationId = "place-boyls"
        }
        val parkStreet = objects.stop {
            id = "70200"
            parentStationId = "place-pktrm"
        }
        val governmentCenter = objects.stop {
            id = "70201"
            name = "Government Center"
            parentStationId = "place-gover"
        }
        val notQuiteParkStreet = objects.stop {
            id = "71199"
            description = "Park Street - Green Line - Drop-off Only"
            name = "Park Street"
            parentStationId = "place-pktrm"
        }

        val trip = objects.trip { routeId = route.id.idText }

        val alertsData = AlertsStreamDataResponse(objects)
        val globalData = GlobalResponse(objects, emptyMap())

        val list =
            TripDetailsStopList.fromPieces(
                trip,
                schedules,
                predictions,
                null,
                alertsData,
                globalData,
                false,
            )

        assertEquals(
            TripDetailsStopList(
                trip,
                listOf(
                    TripDetailsStopList.Entry(
                        boylston,
                        590,
                        null,
                        null,
                        null,
                        vehicle = null,
                        routes = listOf(),
                    ),
                    TripDetailsStopList.Entry(
                        parkStreet,
                        600,
                        null,
                        null,
                        p1,
                        vehicle = null,
                        routes = listOf(),
                    ),
                    TripDetailsStopList.Entry(
                        governmentCenter,
                        610,
                        null,
                        null,
                        p3,
                        vehicle = null,
                        routes = listOf(),
                    ),
                ),
                TripDetailsStopList.Entry(
                    boylston,
                    590,
                    null,
                    null,
                    null,
                    vehicle = null,
                    routes = listOf(),
                ),
            ),
            list,
        )
    }

    @Test
    fun `fromPieces handles happy path with schedules and vehicles`() = runBlocking {
        val objects = ObjectCollectionBuilder()
        val route = objects.route {}

        val vehicle = objects.vehicle { currentStatus = Vehicle.CurrentStatus.InTransitTo }
        val outOfDateVehicle = objects.vehicle { currentStatus = Vehicle.CurrentStatus.StoppedAt }

        val stop1 = objects.stop()
        val schedule1 = objects.schedule {
            stopId = stop1.id
            stopSequence = 1
            routeId = route.id.idText
        }
        val prediction1 = objects.prediction(schedule1) { vehicleId = outOfDateVehicle.id }

        val stop2 = objects.stop()
        val schedule2 = objects.schedule {
            stopId = stop2.id
            stopSequence = 2
            routeId = route.id.idText
        }
        val prediction2 = objects.prediction(schedule2) { vehicleId = outOfDateVehicle.id }

        val stop3 = objects.stop()
        val schedule3 = objects.schedule {
            stopId = stop3.id
            stopSequence = 3
            routeId = route.id.idText
        }
        val prediction3 = objects.prediction(schedule3) { vehicleId = outOfDateVehicle.id }

        val trip = objects.trip { routeId = route.id.idText }
        val schedules = TripSchedulesResponse.Schedules(listOf(schedule1, schedule2, schedule3))
        val predictions = PredictionsStreamDataResponse(objects)
        val alertsData = AlertsStreamDataResponse(objects)
        val globalData = GlobalResponse(objects, emptyMap())

        val list =
            TripDetailsStopList.fromPieces(
                trip,
                schedules,
                predictions,
                vehicle,
                alertsData,
                globalData,
                false,
            )

        assertEquals(
            TripDetailsStopList(
                trip,
                listOf(
                    TripDetailsStopList.Entry(
                        stop1,
                        1,
                        null,
                        schedule1,
                        prediction1,
                        vehicle = vehicle,
                        routes = listOf(),
                    ),
                    TripDetailsStopList.Entry(
                        stop2,
                        2,
                        null,
                        schedule2,
                        prediction2,
                        vehicle = vehicle,
                        routes = listOf(),
                    ),
                    TripDetailsStopList.Entry(
                        stop3,
                        3,
                        null,
                        schedule3,
                        prediction3,
                        vehicle = vehicle,
                        routes = listOf(),
                    ),
                ),
                TripDetailsStopList.Entry(
                    stop1,
                    1,
                    null,
                    schedule1,
                    prediction1,
                    vehicle = vehicle,
                    routes = listOf(),
                ),
            ),
            list,
        )
    }

    @Test
    fun `fromPieces includes all transfer routes`() = test {
        stop("A", listOf("A1", "A2"), listOf("A3"))
        stop("B", listOf("B1"))
        val stopC = stop("C", listOf("C1"))
        val stopA1 = stop("A1")
        val stopA2 = stop("A2")
        val stopA3 = stop("A3", listOf("A4"))
        val stopA4 = stop("A4")
        val stopB1 = stop("B1")
        val stopC1 = stop("C1")

        val routeCurrent = objects.route { id = "V" }
        val trip = trip { routeId = routeCurrent.id.idText }
        val routeW = objects.route {
            id = "W"
            sortOrder = 1
        }
        val routeX = objects.route {
            id = "X"
            sortOrder = 2
        }
        val routeY = objects.route {
            id = "Y"
            sortOrder = 3
        }
        val routeZ = objects.route {
            id = "Z"
            sortOrder = 4
        }
        val routeExcluded = objects.route {
            sortOrder = 0
            isListedRoute = false
        }

        val patternCurrent1 = pattern("V1", routeCurrent, RoutePattern.Typicality.Atypical)
        val patternCurrent2 = pattern("V2", routeCurrent)
        val patternW1 = pattern("W1", routeW)
        val patternW2 = pattern("W2", routeW, RoutePattern.Typicality.CanonicalOnly)
        val patternX1 = pattern("X1", routeX)
        val patternY1 = pattern("Y1", routeY)
        val patternZ1 = pattern("Z1", routeZ)
        val patternExcluded = pattern("116117", routeExcluded)

        val sched1 = schedule("A2", 10, routeCurrent.id)
        val sched2 = schedule("B1", 20, routeCurrent.id)
        val sched3 = schedule("C1", 30, routeCurrent.id)

        val pred1 = prediction("A1", 10, routeCurrent.id)
        val pred2 = prediction("B1", 20, routeCurrent.id)
        val pred3 = prediction("C1", 30, routeCurrent.id)

        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            routeId = routeCurrent.id.idText
            tripId = trip.id
        }

        assertEquals(
            stopListOf(
                entry(
                    "A1",
                    10,
                    schedule = sched1,
                    prediction = pred1,
                    vehicle = vehicle,
                    routes = listOf(routeW, routeX, routeY, routeZ),
                ),
                entry(
                    "B1",
                    20,
                    schedule = sched2,
                    prediction = pred2,
                    vehicle = vehicle,
                    routes = listOf(routeZ),
                ),
                entry(
                    "C1",
                    30,
                    schedule = sched3,
                    prediction = pred3,
                    vehicle = vehicle,
                    routes = listOf(routeY),
                ),
            ),
            fromPieces(
                schedulesResponseOf(sched1, sched2, sched3),
                predictions(),
                vehicle,
                mapOf(
                    Pair(stopA1.id, listOf(patternCurrent1.id, patternW1.id)),
                    Pair(stopA2.id, listOf(patternZ1.id, patternExcluded.id)),
                    Pair(stopA3.id, listOf(patternX1.id)),
                    Pair(stopA4.id, listOf(patternY1.id)),
                    Pair(stopB1.id, listOf(patternZ1.id, patternCurrent2.id)),
                    Pair(stopC.id, listOf(patternW2.id, patternY1.id, patternExcluded.id)),
                    Pair(stopC1.id, listOf(patternY1.id, patternCurrent1.id, patternCurrent2.id)),
                ),
            ),
        )
    }

    @Test
    fun `fromPieces resolves current route from available data`() = test {
        val stopA = stop("A")
        val stopB = stop("B")

        val routeCurrent = objects.route { id = "X" }
        val routeOther = objects.route { id = "Y" }

        val patternCurrent = pattern("X1", routeCurrent)
        val patternOther = pattern("Y1", routeOther)
        trip { routeId = routeCurrent.id.idText }

        val sched = schedule(stopA.id, 10, routeCurrent.id)
        val pred = prediction(stopB.id, 20, routeCurrent.id)

        assertEquals(
            stopListOf(
                entry(stopA.id, stopSequence = 10, schedule = sched, routes = listOf(routeOther)),
            ),
            fromPieces(
                schedulesResponseOf(sched),
                null,
                null,
                mapOf(Pair(stopA.id, listOf(patternCurrent.id, patternOther.id))),
            ),
        )

        assertEquals(
            stopListOf(entry(stopB.id, 20, prediction = pred, routes = listOf(routeOther))),
            fromPieces(
                null,
                predictions(),
                null,
                mapOf(Pair(stopB.id, listOf(patternCurrent.id, patternOther.id))),
            ),
        )
    }

    @Test
    fun `fromPieces discards stops vehicle has passed`() = test {
        val route = objects.route {}
        trip { routeId = route.id.idText }
        val pred1 = prediction("A", 10, routeId = route.id)
        val pred2 = prediction("B", 20, routeId = route.id)
        val pred3 = prediction("C", 30, routeId = route.id)
        val trip = objects.trip { routeId = route.id.idText }
        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            currentStopSequence = 20
            tripId = trip.id
        }
        assertEquals(
            stopListOf(
                entry("B", 20, prediction = pred2, vehicle = vehicle),
                entry("C", 30, prediction = pred3, vehicle = vehicle),
                terminalStop = entry("A", 10, prediction = pred1, vehicle = vehicle),
                trip = trip,
            ),
            fromPieces(null, predictions(), vehicle, trip = trip),
        )
    }

    @Test
    fun `fromPieces discards stops vehicle is currently at`() = test {
        val route = objects.route {}
        val trip = trip { routeId = route.id.idText }
        val pred1 = prediction("A", 10, routeId = route.id)
        prediction("B", 20, routeId = route.id)
        val pred3 = prediction("C", 30, routeId = route.id)

        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            currentStopSequence = 20
            tripId = trip.id
        }
        assertEquals(
            stopListOf(
                entry("C", 30, prediction = pred3, vehicle = vehicle),
                terminalStop = entry("A", 10, prediction = pred1, vehicle = vehicle),
            ),
            fromPieces(null, predictions(), vehicle),
        )
    }

    @Test
    fun `fromPieces checks trip before discarding past stops`() = test {
        val route = objects.route {}
        val trip = trip { routeId = route.id.idText }
        val pred1 = prediction("A", 10, routeId = route.id)
        val pred2 = prediction("B", 20, routeId = route.id)
        val pred3 = prediction("C", 30, routeId = route.id)

        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            currentStopSequence = 20
            tripId = "differentTrip"
        }
        assertEquals(
            stopListOf(
                entry("A", 10, prediction = pred1, vehicle = vehicle),
                entry("B", 20, prediction = pred2, vehicle = vehicle),
                entry("C", 30, prediction = pred3, vehicle = vehicle),
            ),
            fromPieces(null, predictions(), vehicle, trip = trip),
        )
    }

    @Test
    fun `fromPieces keeps alerts and picks icon based on route`() = test {
        objects.route { id = "Red" }
        trip { routeId = "Red" }
        val now = EasternTimeInstant.now()
        val pred1 = prediction("A", 10, routeId = Route.Id("Red"), time = now + 1.minutes)
        val pred2 = prediction("B", 20, routeId = Route.Id("Red"), time = now + 2.minutes)
        val pred3 = prediction("C", 30, routeId = Route.Id("Red"), time = now + 3.minutes)
        val alert =
            alert(Alert.Effect.Detour) {
                informedEntity(listOf(Alert.InformedEntity.Activity.Board), stop = "B")
            }
        assertEquals(
            stopListOf(
                entry("A", 10, prediction = pred1),
                entry(
                    "B",
                    20,
                    disruption =
                        UpcomingFormat.Disruption(alert, iconName = "alert-large-red-issue"),
                    prediction = pred2,
                ),
                entry("C", 30, prediction = pred3),
            ),
            fromPieces(null, predictions()),
        )
    }

    @Test
    fun `fromPieces does not crash on multi-route trips`() = test {
        val now = EasternTimeInstant.now()
        val route1 = objects.route { id = "1" }
        val route2 = objects.route { id = "2" }

        trip { routeId = "1" }
        val pred1 = prediction("A", 10, routeId = Route.Id("1"), time = now + 1.minutes)
        val pred2 = prediction("A", 10, routeId = Route.Id("2"), time = now + 1.minutes)
        assertEquals(
            stopListOf(entry("A", 10, prediction = pred1)),
            fromPieces(null, predictions()),
        )
    }

    @Test
    fun `fromPieces includes schedule transfers starting after the transfer stop`() = test {
        val route = objects.route {}
        val mainTrip = trip { routeId = route.id.idText }
        val sched1 = schedule("A", 10, routeId = route.id)
        val sched2 = schedule("B", 20, routeId = route.id)

        val transferTrip1 = trip { routeId = route.id.idText }
        val transferSched1 = schedule("B", 1, routeId = route.id)
        val transferSched2 = schedule("C", 2, routeId = route.id)
        val transferSched3 = schedule("D", 3, routeId = route.id)

        val transferTrip2 = trip { routeId = route.id.idText }
        val transferSched4 = schedule("D", 1, routeId = route.id)
        val transferSched5 = schedule("E", 2, routeId = route.id)

        assertEquals(
            TripDetailsStopList(
                mainTrip,
                listOf(entry("A", 10, schedule = sched1), entry("B", 20, schedule = sched2)),
                entry("A", 10, schedule = sched1),
                transfers =
                    listOf(
                        TripDetailsStopList(
                            transferTrip1,
                            listOf(
                                entry("C", 2, schedule = transferSched2),
                                entry("D", 3, schedule = transferSched3),
                            ),
                        ),
                        TripDetailsStopList(
                            transferTrip2,
                            listOf(entry("E", 2, schedule = transferSched5)),
                        ),
                    ),
            ),
            fromPieces(
                TripSchedulesResponse.Schedules(
                    listOf(sched1, sched2),
                    listOf(
                        TripSchedulesResponse.Schedules.SchedulesTransfer(
                            transferTrip1,
                            "B",
                            listOf(transferSched1, transferSched2, transferSched3),
                        ),
                        TripSchedulesResponse.Schedules.SchedulesTransfer(
                            transferTrip2,
                            "D",
                            listOf(transferSched4, transferSched5),
                        ),
                    ),
                ),
                null,
                trip = mainTrip,
            ),
        )
    }

    @Test
    fun `fromPieces includes stop ID transfers starting after the transfer stop`() = test {
        val route = objects.route {}
        val mainTrip = trip { routeId = route.id.idText }
        val transferTrip = trip {
            routeId = route.id.idText
            stopIds = listOf(stop("B").id, stop("C").id, stop("D").id)
        }
        val transferTripWithoutStops = trip { routeId = route.id.idText }

        assertEquals(
            TripDetailsStopList(
                mainTrip,
                listOf(entry("A", 998), entry("B", 999)),
                entry("A", 998),
                transfers =
                    listOf(
                        TripDetailsStopList(transferTrip, listOf(entry("C", 998), entry("D", 999))),
                    ),
            ),
            fromPieces(
                TripSchedulesResponse.StopIds(
                    listOf(stop("A").id, stop("B").id),
                    listOf(
                        TripSchedulesResponse.StopIds.StopIdsTransfer(transferTrip, "B"),
                        TripSchedulesResponse.StopIds.StopIdsTransfer(
                            transferTripWithoutStops,
                            "D",
                        ),
                    ),
                ),
                null,
                trip = mainTrip,
            ),
        )
    }

    @Test
    fun `fromPieces includes predictions and vehicle for transfer trips`() = test {
        val route = objects.route {}
        val mainTrip = trip { routeId = route.id.idText }
        val sched1 = schedule("A", 10, routeId = route.id)
        val sched2 = schedule("B", 20, routeId = route.id)

        val transferTrip = trip { routeId = route.id.idText }
        val transferSched1 = schedule("B", 1, routeId = route.id)
        val transferSched2 = schedule("C", 2, routeId = route.id)
        val transferSched3 = schedule("D", 3, routeId = route.id)
        val transferPred2 = objects.prediction {
            stopId = stop("C").id
            stopSequence = 2
            routeId = route.id.idText
            trip = transferTrip
        }
        val transferPred3 = objects.prediction {
            stopId = stop("D").id
            stopSequence = 3
            routeId = route.id.idText
            trip = transferTrip
        }
        val vehicle = objects.vehicle {
            tripId = transferTrip.id
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            currentStopSequence = 2
        }

        val result =
            fromPieces(
                TripSchedulesResponse.Schedules(
                    listOf(sched1, sched2),
                    listOf(
                        TripSchedulesResponse.Schedules.SchedulesTransfer(
                            transferTrip,
                            "B",
                            listOf(transferSched1, transferSched2, transferSched3),
                        ),
                    ),
                ),
                PredictionsStreamDataResponse(emptyMap(), emptyMap(), emptyMap()),
                vehicle = vehicle,
                trip = mainTrip,
                transferPredictions =
                    mapOf(
                        transferTrip.id to
                            PredictionsStreamDataResponse(
                                mapOf(
                                    transferPred2.id to transferPred2,
                                    transferPred3.id to transferPred3,
                                ),
                                mapOf(transferTrip.id to transferTrip),
                                mapOf(vehicle.id to vehicle),
                            ),
                    ),
            )

        assertEquals(
            listOf(
                entry(
                    "C",
                    2,
                    schedule = transferSched2,
                    prediction = transferPred2,
                    vehicle = vehicle,
                ),
                entry(
                    "D",
                    3,
                    schedule = transferSched3,
                    prediction = transferPred3,
                    vehicle = vehicle,
                ),
            ),
            result?.transfers?.single()?.stops,
        )
        assertEquals(
            listOf(entry("A", 10, schedule = sched1), entry("B", 20, schedule = sched2)),
            result?.stops,
        )
    }

    @Test
    fun `fromPieces does not mark transfers as last trip`() = test {
        val route = objects.route {}
        val mainTrip = trip { routeId = route.id.idText }
        val sched1 = schedule("A", 10, routeId = route.id)
        val transferTrip = trip { routeId = route.id.idText }
        val transferSched1 = schedule("A", 1, routeId = route.id)
        val transferSched2 = schedule("B", 2, routeId = route.id)

        val result =
            fromPieces(
                TripSchedulesResponse.Schedules(
                    listOf(sched1),
                    listOf(
                        TripSchedulesResponse.Schedules.SchedulesTransfer(
                            transferTrip,
                            "A",
                            listOf(transferSched1, transferSched2),
                        ),
                    ),
                ),
                null,
                trip = mainTrip,
                isLastTrip = true,
            )

        assertEquals(listOf(true), result?.stops?.map { it.isLastTrip })
        assertEquals(
            listOf(false),
            result?.transfers?.single()?.stops?.map { it.isLastTrip },
        )
    }

    @Test
    fun `splitForTarget distinguishes duplicate stop IDs by stop sequence`() = test {
        val list = stopListOf(entry("A", 10), entry("B", 20), entry("C", 30), entry("A", 40))

        assertEquals(
            TripDetailsStopList.TargetSplit(
                collapsedStops = emptyList(),
                targetStop = entry("A", 10),
                followingStops = listOf(entry("B", 20), entry("C", 30), entry("A", 40)),
            ),
            list.splitForTarget("A", 10, globalData()),
        )
        assertEquals(
            TripDetailsStopList.TargetSplit(
                firstStop = entry("A", 10),
                collapsedStops = listOf(entry("B", 20), entry("C", 30)),
                targetStop = entry("A", 40),
                followingStops = emptyList(),
            ),
            list.splitForTarget("A", 40, globalData()),
        )
    }

    @Test
    fun `splitForTarget uses last copy if stop sequence not found`() = test {
        val list = stopListOf(entry("A", 996), entry("C", 997), entry("A", 998), entry("B", 999))

        assertEquals(
            TripDetailsStopList.TargetSplit(
                firstStop = entry("A", 996),
                collapsedStops = listOf(entry("C", 997)),
                targetStop = entry("A", 998),
                followingStops = listOf(entry("B", 999)),
            ),
            list.splitForTarget("A", 3, globalData()),
        )
    }

    @Test
    fun `splitForTarget accepts siblings`() = test {
        val list = stopListOf(entry("A1", 10), entry("B1", 20), entry("C1", 30))
        stop("B2")

        assertEquals(
            TripDetailsStopList.TargetSplit(
                firstStop = entry("A1", 10),
                collapsedStops = listOf(),
                targetStop = entry("B1", 20),
                followingStops = listOf(entry("C1", 30)),
            ),
            list.splitForTarget("B2", 20, globalData()),
        )
    }

    @Test
    fun `splitForTarget removes first stop from collapsed when no vehicle exists`() = test {
        val list = stopListOf(entry("A", 10), entry("B", 20), entry("C", 30), entry("D", 40))

        assertEquals(
            TripDetailsStopList.TargetSplit(
                firstStop = entry("A", 10),
                collapsedStops = listOf(entry("B", 20)),
                targetStop = entry("C", 30),
                followingStops = listOf(entry("D", 40)),
            ),
            list.splitForTarget("C", 30, globalData()),
        )
    }

    @Test
    fun `splitForTarget removes first stop from collapsed when vehicle trip is different`() = test {
        trip {}
        val vehicle = objects.vehicle {
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            currentStopSequence = 20
            tripId = "different"
        }
        val list =
            stopListOf(
                entry("A", 10, vehicle = vehicle),
                entry("B", 20, vehicle = vehicle),
                entry("C", 30, vehicle = vehicle),
                entry("D", 40, vehicle = vehicle),
            )

        assertEquals(
            TripDetailsStopList.TargetSplit(
                firstStop = entry("A", 10, vehicle = vehicle),
                collapsedStops = listOf(entry("B", 20, vehicle = vehicle)),
                targetStop = entry("C", 30, vehicle = vehicle),
                followingStops = listOf(entry("D", 40, vehicle = vehicle)),
            ),
            list.splitForTarget("C", 30, globalData()),
        )
    }

    @Test
    fun `splitForTarget dumps everything into followingStops if target not found`() = test {
        val list = stopListOf(entry("A", 10), entry("B", 20), entry("C", 30))
        stop("D")

        assertEquals(
            TripDetailsStopList.TargetSplit(
                firstStop = null,
                collapsedStops = null,
                targetStop = null,
                followingStops = list.stops,
            ),
            list.splitForTarget("D", 40, globalData()),
        )
    }

    @Test
    fun `splitForTarget truncates for shuttles but not stop closures`() = test {
        val stopClosureAlert = alert(Alert.Effect.StationClosure)
        val shuttleAlert = alert(Alert.Effect.Shuttle)
        val entryA = entry("A", 10)
        val entryB = entry("B", 20, alert = stopClosureAlert)
        val entryC = entry("C", 30, alert = shuttleAlert)
        val entryD = entry("D", 40, alert = shuttleAlert)
        val list = stopListOf(entryA, entryB, entryC, entryD)
        assertEquals(
            TripDetailsStopList.TargetSplit(
                firstStop = null,
                collapsedStops = emptyList(),
                targetStop = entryA,
                followingStops = listOf(entryB, entryC),
                isTruncatedByLastAlert = true,
            ),
            list.splitForTarget("A", 10, globalData()),
        )
    }

    @Test
    fun `splitForTarget truncates downstream but ignores upstream`() = test {
        val shuttleAlert = alert(Alert.Effect.Shuttle)
        val entryA = entry("A", 10)
        val entryB = entry("B", 20, alert = shuttleAlert)
        val entryC = entry("C", 30, alert = shuttleAlert)
        val entryD = entry("D", 40)
        val entryE = entry("E", 50)
        val list = stopListOf(entryA, entryB, entryC, entryD, entryE)
        assertEquals(
            TripDetailsStopList.TargetSplit(
                firstStop = null,
                collapsedStops = emptyList(),
                targetStop = entryA,
                followingStops = listOf(entryB),
                isTruncatedByLastAlert = true,
            ),
            list.splitForTarget("A", 10, globalData()),
        )
        assertEquals(
            TripDetailsStopList.TargetSplit(
                firstStop = entryA,
                collapsedStops = listOf(entryB, entryC),
                targetStop = entryD,
                followingStops = listOf(entryE),
            ),
            list.splitForTarget("D", 40, globalData()),
        )
    }

    @Test
    fun `splitForTarget includes transfers after following stops`() = test {
        val entryA = entry("A", 10)
        val entryB = entry("B", 20)
        val transfer1 =
            TripDetailsStopList(
                trip { id = "transfer1" },
                listOf(entry("C", 1), entry("D", 2)),
            )
        val transfer2 = TripDetailsStopList(trip { id = "transfer2" }, listOf(entry("E", 1)))
        val list =
            TripDetailsStopList(
                Trip("main", 0, "", Route.Id("")),
                listOf(entryA, entryB),
                entryA,
                transfers = listOf(transfer1, transfer2),
            )

        assertEquals(
            TripDetailsStopList.TargetSplit(
                firstStop = null,
                collapsedStops = emptyList(),
                targetStop = entryA,
                followingStops = listOf(entryB),
                followingTransfers = listOf(transfer1, transfer2),
            ),
            list.splitForTarget("A", 10, globalData()),
        )
    }

    @Test
    fun `splitForTarget ends transfers at a loop back to the target`() = test {
        val entryA = entry("A", 10)
        val entryB = entry("B", 20)
        val transfer1 = TripDetailsStopList(trip { id = "transfer1" }, listOf(entry("C", 1)))
        val transfer2 =
            TripDetailsStopList(
                trip { id = "transfer2" },
                listOf(entry("D", 1), entry("A2", 2), entry("B", 3)),
            )
        val transfer3 = TripDetailsStopList(trip { id = "transfer3" }, listOf(entry("E", 1)))
        val list =
            TripDetailsStopList(
                Trip("main", 0, "", Route.Id("")),
                listOf(entryA, entryB),
                entryA,
                transfers = listOf(transfer1, transfer2, transfer3),
            )

        assertEquals(
            listOf(
                transfer1,
                transfer2.copy(stops = transfer2.stops.take(2)),
            ),
            list.splitForTarget("A", 10, globalData()).followingTransfers,
        )
    }

    @Test
    fun `splitForTarget omits transfers when truncated by an alert`() = test {
        val shuttleAlert = alert(Alert.Effect.Shuttle)
        val entryA = entry("A", 10)
        val entryB = entry("B", 20, alert = shuttleAlert)
        val entryC = entry("C", 30, alert = shuttleAlert)
        val list =
            TripDetailsStopList(
                Trip("main", 0, "", Route.Id("")),
                listOf(entryA, entryB, entryC),
                entryA,
                transfers =
                    listOf(
                        TripDetailsStopList(trip { id = "transfer" }, listOf(entry("D", 1))),
                    ),
            )

        assertEquals(emptyList(), list.splitForTarget("A", 10, globalData()).followingTransfers)
    }

    @Test
    fun `contextualTrip distinguishes duplicate stop IDs by stop sequence`() = test {
        val routeId = Route.Id("route")
        val trip = trip { this.routeId = routeId.idText }
        val target10 =
            entry(
                "A",
                10,
                schedule = schedule("A", 10, routeId),
                prediction = prediction("A", 10, routeId),
            )
        val target40 =
            entry(
                "A",
                40,
                schedule = schedule("A", 40, routeId),
                prediction = prediction("A", 40, routeId),
            )
        val list = stopListOf(target10, entry("B", 20), entry("C", 30), target40)

        assertEquals(
            UpcomingTrip(
                trip,
                target10.schedule,
                target10.prediction,
                target10.predictionStop,
                target10.vehicle,
            ),
            list.contextualTrip(
                TripDetailsPageFilter(trip.id, null, routeId, list.trip.directionId, "A", 10),
                globalData(),
            ),
        )
        assertEquals(
            UpcomingTrip(
                trip,
                target40.schedule,
                target40.prediction,
                target40.predictionStop,
                target40.vehicle,
            ),
            list.contextualTrip(
                TripDetailsPageFilter(trip.id, null, routeId, list.trip.directionId, "A", 40),
                globalData(),
            ),
        )
    }

    @Test
    fun `contextualTrip uses last copy if stop sequence not found`() = test {
        val routeId = Route.Id("route")
        val trip = trip { this.routeId = routeId.idText }
        val target =
            entry(
                "A",
                998,
                schedule = schedule("A", 998, routeId),
                prediction = prediction("A", 998, routeId),
            )
        val list = stopListOf(entry("A", 996), entry("C", 997), target, entry("B", 999))

        assertEquals(
            UpcomingTrip(
                trip,
                target.schedule,
                target.prediction,
                target.predictionStop,
                target.vehicle,
            ),
            list.contextualTrip(
                TripDetailsPageFilter(trip.id, null, routeId, trip.directionId, "A", 3),
                globalData(),
            ),
        )
    }

    @Test
    fun `contextualTrip accepts siblings`() = test {
        val routeId = Route.Id("route")
        val trip = trip { this.routeId = routeId.idText }
        val target =
            entry(
                "B1",
                20,
                schedule = schedule("B1", 20, routeId),
                prediction = prediction("B1", 20, routeId),
            )
        val list = stopListOf(entry("A1", 10), target, entry("C1", 30))
        stop("B2")

        assertEquals(
            UpcomingTrip(
                trip,
                target.schedule,
                target.prediction,
                target.predictionStop,
                target.vehicle,
            ),
            list.contextualTrip(
                TripDetailsPageFilter(trip.id, null, routeId, trip.directionId, "B2", 20),
                globalData(),
            ),
        )
    }

    @Test
    fun `Entry format displays prediction`() = test {
        val route = objects.route { type = RouteType.HEAVY_RAIL }
        val trip = trip { routeId = route.id.idText }
        val now = EasternTimeInstant.now()
        val pred = prediction("A", 10, time = now)
        val entry = entry("A", 10, prediction = pred)
        assertEquals(
            UpcomingFormat.Some(
                UpcomingFormat.Some.FormattedTrip(
                    objects.upcomingTrip(pred),
                    route.type,
                    TripInstantDisplay.Time(now, false),
                    false,
                ),
                warningAlert = null,
            ),
            entry.format(trip, now, route),
        )
    }

    @Test
    fun `Entry format displays scheduled subway time for last trip`() = test {
        val route = objects.route { type = RouteType.HEAVY_RAIL }
        val trip = trip { routeId = route.id.idText }
        val now = EasternTimeInstant.now()
        val sched = objects.schedule {
            stopId = stop("A").id
            stopSequence = 10
            tripId = trip.id
            routeId = route.id.idText
            departureTime = now + 15.minutes
        }
        val entry = entry("A", 10, schedule = sched, isLastTrip = true)

        assertEquals(
            UpcomingFormat.Some(
                UpcomingFormat.Some.FormattedTrip(
                    objects.upcomingTrip(schedule = sched),
                    route.type,
                    TripInstantDisplay.ScheduleTime(now + 15.minutes, false),
                    false,
                ),
                warningAlert = null,
            ),
            entry.format(trip, now, route),
        )
    }

    @Test
    fun `Entry format hides scheduled subway time when not last trip`() = test {
        val route = objects.route { type = RouteType.HEAVY_RAIL }
        val trip = trip { routeId = route.id.idText }
        val now = EasternTimeInstant.now()
        val sched = objects.schedule {
            stopId = stop("A").id
            stopSequence = 10
            tripId = trip.id
            routeId = route.id.idText
            departureTime = now + 15.minutes
        }
        val entry = entry("A", 10, schedule = sched, isLastTrip = false)

        assertNull(entry.format(trip, now, route))
    }

    @Test
    fun `Entry format displays scheduled time for last trip on routes that show schedules`() =
        test {
            val route = objects.route { type = RouteType.BUS }
            val trip = trip { routeId = route.id.idText }
            val now = EasternTimeInstant.now()
            val sched = objects.schedule {
                stopId = stop("A").id
                stopSequence = 10
                tripId = trip.id
                routeId = route.id.idText
                departureTime = now + 15.minutes
            }

            for (isLastTrip in listOf(true, false)) {
                assertEquals(
                    UpcomingFormat.Some(
                        UpcomingFormat.Some.FormattedTrip(
                            objects.upcomingTrip(schedule = sched),
                            route.type,
                            TripInstantDisplay.ScheduleTime(now + 15.minutes, false),
                            false,
                        ),
                        warningAlert = null,
                    ),
                    entry("A", 10, schedule = sched, isLastTrip = isLastTrip)
                        .format(trip, now, route),
                )
            }
        }

    @Test
    fun `fromPieces passes isLastTrip to entries`() = test {
        val route = objects.route { type = RouteType.HEAVY_RAIL }
        trip { routeId = route.id.idText }
        val sched1 = schedule("A", 10, routeId = route.id)
        val sched2 = schedule("B", 20, routeId = route.id)
        assertEquals(
            stopListOf(
                entry("A", 10, schedule = sched1, isLastTrip = true),
                entry("B", 20, schedule = sched2, isLastTrip = true),
            ),
            fromPieces(schedulesResponseOf(sched1, sched2), null, isLastTrip = true),
        )
    }

    @Test
    fun `Entry format takes non-truncating disruption over prediction`() = test {
        val route = objects.route { type = RouteType.HEAVY_RAIL }
        val trip = trip { routeId = route.id.idText }
        val now = EasternTimeInstant.now()
        val shuttleAlert = alert(Alert.Effect.StationClosure)
        val pred = prediction("A", 10, time = now)
        val entry = entry("A", 10, alert = shuttleAlert, prediction = pred)
        assertEquals(
            UpcomingFormat.Disruption(shuttleAlert, mapStopRoute = null),
            entry.format(trip, now, route),
        )
    }

    @Test
    fun `Entry format takes prediction over truncating disruption`() = test {
        val route = objects.route { type = RouteType.HEAVY_RAIL }
        val trip = trip { routeId = route.id.idText }
        val now = EasternTimeInstant.now()
        val shuttleAlert = alert(Alert.Effect.Shuttle)
        val pred = prediction("A", 10, time = now)
        val entry = entry("A", 10, alert = shuttleAlert, prediction = pred)
        assertEquals(
            UpcomingFormat.Some(
                UpcomingFormat.Some.FormattedTrip(
                    objects.upcomingTrip(pred, alert = shuttleAlert),
                    route.type,
                    TripInstantDisplay.Time(now, false),
                    false,
                ),
                warningAlert = null,
            ),
            entry.format(trip, now, route),
        )
    }

    @Test
    fun `fromPieces sets track change alerts active at the scheduled time`() = test {
        val route = objects.route {}
        val trip = trip { routeId = route.id.idText }
        val now = EasternTimeInstant.now()
        stop("A", childStopIds = listOf("A1"))
        val sched1 = objects.schedule {
            this.trip = trip
            routeId = route.id.idText
            stopId = stop("A1").id
            stopSequence = 10
            departureTime = now + 10.minutes
        }
        val sched2 = objects.schedule {
            this.trip = trip
            routeId = route.id.idText
            stopId = stop("B").id
            stopSequence = 20
            departureTime = now + 90.minutes
        }
        val trackChangeAlert =
            alert(Alert.Effect.TrackChange) {
                activePeriod(now + 1.hours, now + 2.hours)
                informedEntity(route = route.id.idText, stop = "A")
                informedEntity(route = route.id.idText, stop = "B")
            }

        val result = fromPieces(schedulesResponseOf(sched1, sched2), null)

        assertEquals(
            listOf(null, TrackChange.Alert(trackChangeAlert)),
            result?.stops?.map { it.trackChange },
        )
        assertEquals(
            listOf(null, Track.TrackChange(TrackChange.Alert(trackChangeAlert))),
            result?.stops?.map { it.trackNumber },
        )
    }

    @Test
    fun `fromPieces sets scheduled track changes`() = test {
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val trip = trip {
            routeId = route.id.idText
            stopIds = listOf("A", "B")
        }
        val canonicalTrip = objects.trip {
            routeId = route.id.idText
            directionId = trip.directionId
            stopIds = listOf("A", "C")
        }
        objects.routePattern(route) {
            directionId = trip.directionId
            canonical = true
            representativeTripId = canonicalTrip.id
        }
        val stop = objects.stop {
            id = "B"
            platformCode = "2"
            platformName = "Track 2"
        }
        val schedule = objects.schedule {
            this.trip = trip
            routeId = route.id.idText
            stopId = stop.id
            stopSequence = 20
            departureTime = EasternTimeInstant.now() + 30.minutes
        }

        val result = fromPieces(schedulesResponseOf(schedule), null)

        assertEquals(
            listOf(TrackChange.Scheduled("2", "Track 2")),
            result?.stops?.map { it.trackChange },
        )
    }

    @Test
    fun `fromPieces only sets trip-specific track change alerts on that trip`() = test {
        val route = objects.route {}
        val trip = trip { routeId = route.id.idText }
        val now = EasternTimeInstant.now()
        val sched = objects.schedule {
            this.trip = trip
            routeId = route.id.idText
            stopId = stop("A").id
            stopSequence = 10
            departureTime = now + 10.minutes
        }
        val matchingAlert =
            alert(Alert.Effect.TrackChange) {
                informedEntity(route = route.id.idText, stop = "A", trip = trip.id)
            }
        alert(Alert.Effect.TrackChange) {
            informedEntity(route = route.id.idText, stop = "A", trip = "other trip")
        }

        assertEquals(
            listOf(TrackChange.Alert(matchingAlert)),
            fromPieces(schedulesResponseOf(sched), null)?.stops?.mapNotNull {
                it.trackChange
            },
        )
    }

    @Test
    fun `entry trackNumber is Alert if there is a track change alert`() = test {
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val stop = objects.stop {
            id = "place-bbsta"
            vehicleType = RouteType.COMMUTER_RAIL
            platformCode = "2"
        }
        val alert = objects.alert { effect = Alert.Effect.TrackChange }
        val schedule = objects.schedule {
            stopId = stop.id
            stopSequence = 10
            routeId = route.id.idText
        }
        val entry =
            TripDetailsStopList.Entry(
                stop,
                10,
                null,
                schedule,
                null,
                null,
                vehicle = null,
                routes = listOf(),
                trackChange = TrackChange.Alert(alert),
            )
        assertEquals(Track.TrackChange(TrackChange.Alert(alert)), entry.trackNumber)
    }

    @Test
    fun `entry trackNumber uses prediction track number if available`() = test {
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val stop = objects.stop {
            id = "parent"
            vehicleType = RouteType.COMMUTER_RAIL
        }
        val predictionStop = objects.stop {
            id = "child"
            platformCode = "2"
            vehicleType = RouteType.COMMUTER_RAIL
        }
        val now = EasternTimeInstant.now()
        val schedule = objects.schedule {
            stopId = stop.id
            stopSequence = 10
            routeId = route.id.idText
        }
        val prediction =
            objects.prediction(schedule) {
                stopId = predictionStop.id
                arrivalTime = now + 5.minutes
            }
        val entry =
            TripDetailsStopList.Entry(
                stop,
                10,
                null,
                schedule,
                prediction,
                predictionStop,
                vehicle = null,
                routes = listOf(),
            )
        assertEquals(
            Track.Number("2"),
            entry.trackNumber,
        )
    }

    @Test
    fun `entry trackNumber uses scheduled track number if no prediction is available`() = test {
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val stop = objects.stop {
            id = "parent"
            vehicleType = RouteType.COMMUTER_RAIL
            platformCode = "5"
        }
        val schedule = objects.schedule {
            stopId = stop.id
            stopSequence = 10
            routeId = route.id.idText
        }
        val entry =
            TripDetailsStopList.Entry(
                stop,
                10,
                null,
                schedule,
                null,
                null,
                vehicle = null,
                routes = listOf(),
            )
        assertEquals(
            Track.Number("5"),
            entry.trackNumber,
        )
    }

    @Test
    fun `entry trackNumber is TBD for undefined platform at core stops`() = test {
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val stop = objects.stop {
            id = "place-sstat"
            vehicleType = RouteType.COMMUTER_RAIL
        }
        val schedule = objects.schedule {
            stopId = stop.id
            stopSequence = 10
            routeId = route.id.idText
        }
        val entry =
            TripDetailsStopList.Entry(
                stop,
                10,
                null,
                schedule,
                null,
                null,
                vehicle = null,
                routes = listOf(),
            )
        assertEquals(
            Track.TBD,
            entry.trackNumber,
        )
    }

    @Test
    fun `entry trackNumber is null for undefined platform outside of core stops`() = test {
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val stop = objects.stop {
            id = "place-PB-0194"
            vehicleType = RouteType.COMMUTER_RAIL
        }
        val schedule = objects.schedule {
            stopId = stop.id
            stopSequence = 10
            routeId = route.id.idText
        }
        val entry =
            TripDetailsStopList.Entry(
                stop,
                10,
                null,
                schedule,
                null,
                null,
                vehicle = null,
                routes = listOf(),
            )
        assertEquals(
            null,
            entry.trackNumber,
        )
    }

    @Test
    fun `entry trackNumber is null for non-CR route types`() = test {
        val route = objects.route { type = RouteType.HEAVY_RAIL }
        val stop = objects.stop {
            id = "parent"
            platformCode = "5"
            vehicleType = RouteType.HEAVY_RAIL
        }
        val predictionStop = objects.stop {
            id = "child"
            platformCode = "2"
            vehicleType = RouteType.HEAVY_RAIL
        }
        val now = EasternTimeInstant.now()
        val schedule = objects.schedule {
            stopId = stop.id
            stopSequence = 10
            routeId = route.id.idText
        }
        val prediction =
            objects.prediction(schedule) {
                stopId = predictionStop.id
                arrivalTime = now + 5.minutes
            }
        val entry =
            TripDetailsStopList.Entry(
                stop,
                10,
                null,
                schedule,
                prediction,
                predictionStop,
                vehicle = null,
                routes = listOf(),
            )
        assertEquals(
            null,
            entry.trackNumber,
        )
    }
}
