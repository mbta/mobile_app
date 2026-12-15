package com.mbta.tid.mbta_app.model

import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder.Single.prediction
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder.Single.schedule
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder.Single.trip
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder.Single.vehicle
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.parametric.ParametricTest
import com.mbta.tid.mbta_app.parametric.parametricTest
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.Month

class UpcomingTripTest {
    class NoTripsFormatTest {
        private val objects = ObjectCollectionBuilder()

        @Test
        fun `subway early morning`() {
            val now = EasternTimeInstant(2026, Month.JUNE, 18, 4, 0)
            val serviceStart = now + 30.minutes

            assertEquals(
                UpcomingFormat.NoTripsFormat.SubwayEarlyMorning(serviceStart),
                UpcomingFormat.NoTripsFormat.fromUpcomingTrips(
                    emptyList(),
                    hasSchedulesToday = true,
                    now = now,
                    subwayServiceStartTime = serviceStart,
                ),
            )
        }

        @Test
        fun `no subway early morning before 3 30`() {
            val now = EasternTimeInstant(2026, Month.JUNE, 18, 3, 29)

            assertEquals(
                UpcomingFormat.NoTripsFormat.ServiceEndedToday,
                UpcomingFormat.NoTripsFormat.fromUpcomingTrips(
                    emptyList(),
                    hasSchedulesToday = true,
                    now = now,
                    subwayServiceStartTime = now + 30.minutes,
                ),
            )
        }

        @Test
        fun `no subway early morning after service starts`() {
            val now = EasternTimeInstant(2026, Month.JUNE, 18, 4, 0)

            assertEquals(
                UpcomingFormat.NoTripsFormat.ServiceEndedToday,
                UpcomingFormat.NoTripsFormat.fromUpcomingTrips(
                    emptyList(),
                    hasSchedulesToday = true,
                    now = now,
                    subwayServiceStartTime = now - 30.minutes,
                ),
            )
        }

        @Test
        fun `future trip means predictions unavailable even without schedules today`() {
            val now = EasternTimeInstant(2026, Month.JUNE, 18, 12, 0)
            val futureTrip =
                UpcomingTrip(
                    objects.trip {},
                    schedule { departureTime = now + 10.minutes },
                )

            assertEquals(
                UpcomingFormat.NoTripsFormat.PredictionsUnavailable,
                UpcomingFormat.NoTripsFormat.fromUpcomingTrips(
                    listOf(futureTrip),
                    hasSchedulesToday = false,
                    now = now,
                    subwayServiceStartTime = null,
                ),
            )
        }

        @Test
        fun `cancelled future trip is not a future trip`() {
            val now = EasternTimeInstant(2026, Month.JUNE, 18, 12, 0)
            val cancelledTrip =
                UpcomingTrip(
                    objects.trip {},
                    schedule { departureTime = now + 10.minutes },
                    prediction {
                        scheduleRelationship = Prediction.ScheduleRelationship.Cancelled
                    },
                )

            assertEquals(
                UpcomingFormat.NoTripsFormat.ServiceEndedToday,
                UpcomingFormat.NoTripsFormat.fromUpcomingTrips(
                    listOf(cancelledTrip),
                    hasSchedulesToday = true,
                    now = now,
                    subwayServiceStartTime = null,
                ),
            )
        }

        @Test
        fun `past trip is not a future trip`() {
            val now = EasternTimeInstant(2026, Month.JUNE, 18, 12, 0)
            val pastTrip =
                UpcomingTrip(
                    objects.trip {},
                    schedule { departureTime = now - 10.minutes },
                )

            assertEquals(
                UpcomingFormat.NoTripsFormat.ServiceEndedToday,
                UpcomingFormat.NoTripsFormat.fromUpcomingTrips(
                    listOf(pastTrip),
                    hasSchedulesToday = true,
                    now = now,
                    subwayServiceStartTime = null,
                ),
            )
        }

        @Test
        fun `no schedules today`() {
            val now = EasternTimeInstant(2026, Month.JUNE, 18, 12, 0)

            assertEquals(
                UpcomingFormat.NoTripsFormat.NoSchedulesToday,
                UpcomingFormat.NoTripsFormat.fromUpcomingTrips(
                    emptyList(),
                    hasSchedulesToday = false,
                    now = now,
                    subwayServiceStartTime = null,
                ),
            )
        }

        @Test
        fun `service ended today`() {
            val now = EasternTimeInstant(2026, Month.JUNE, 18, 23, 0)

            assertEquals(
                UpcomingFormat.NoTripsFormat.ServiceEndedToday,
                UpcomingFormat.NoTripsFormat.fromUpcomingTrips(
                    emptyList(),
                    hasSchedulesToday = true,
                    now = now,
                    subwayServiceStartTime = null,
                ),
            )
        }
    }

    class DisplayTest {
        // trip details doesn't use UpcomingTrip
        private fun ParametricTest.anyContext() =
            anyEnumValueExcept(TripInstantDisplay.Context.TripDetails)

        private fun ParametricTest.subway() =
            anyEnumValueExcept(RouteType.COMMUTER_RAIL, RouteType.FERRY, RouteType.BUS)

        @Test
        fun `status is non-null`() = parametricTest {
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Overridden("Custom Text", lastTrip),
                UpcomingTrip(trip {}, prediction { status = "Custom Text" })
                    .display(EasternTimeInstant.now(), subway(), anyContext(), lastTrip),
            )
        }

        @Test
        fun `scheduled trip skipped`() = parametricTest {
            val now = EasternTimeInstant.now()
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Skipped(now + 15.minutes),
                UpcomingTrip(
                        trip {},
                        schedule { departureTime = now + 15.minutes },
                        prediction {
                            scheduleRelationship = Prediction.ScheduleRelationship.Skipped
                        },
                    )
                    .display(now, subway(), anyContext(), lastTrip),
            )
        }

        @Test
        fun `unscheduled trip skipped`() = parametricTest {
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Hidden,
                UpcomingTrip(
                        trip {},
                        prediction {
                            scheduleRelationship = Prediction.ScheduleRelationship.Skipped
                        },
                    )
                    .display(EasternTimeInstant.now(), subway(), anyContext(), lastTrip),
            )
        }

        @Test
        fun `scheduled trip cancelled`() = parametricTest {
            val now = EasternTimeInstant.now()
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Cancelled(now + 15.minutes),
                UpcomingTrip(
                        trip {},
                        schedule { departureTime = now + 15.minutes },
                        prediction {
                            scheduleRelationship = Prediction.ScheduleRelationship.Cancelled
                        },
                    )
                    .display(
                        now,
                        anyEnumValueExcept(
                            RouteType.LIGHT_RAIL,
                            RouteType.HEAVY_RAIL,
                            RouteType.BUS,
                        ),
                        anyContext(),
                        lastTrip,
                    ),
            )
        }

        @Test
        fun `departure_time is null`() = parametricTest {
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Hidden,
                UpcomingTrip(trip {}, prediction { departureTime = null })
                    .display(EasternTimeInstant.now(), subway(), anyContext(), lastTrip),
            )
            assertEquals(
                TripInstantDisplay.Hidden,
                UpcomingTrip(trip {}, schedule { departureTime = null })
                    .display(EasternTimeInstant.now(), subway(), anyContext(), lastTrip),
            )
        }

        @Test
        fun `schedule instead of prediction`() = parametricTest {
            val now = EasternTimeInstant.now()
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.ScheduleMinutes(15, lastTrip),
                UpcomingTrip(trip {}, schedule { departureTime = now + 15.minutes })
                    .display(now, subway(), anyContext(), lastTrip),
            )
        }

        @Test
        fun `departure_time in the past`() = parametricTest {
            val now = EasternTimeInstant.now()
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Hidden,
                UpcomingTrip(
                        trip {},
                        prediction {
                            arrivalTime = null
                            departureTime = now.minus(2.seconds)
                        },
                    )
                    .display(now, subway(), anyContext(), lastTrip),
            )
        }

        @Test
        fun `bus arriving now`() = parametricTest {
            val now = EasternTimeInstant.now()
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Now(lastTrip),
                UpcomingTrip(
                        trip {},
                        prediction {
                            arrivalTime = now
                            departureTime = now.plus(10.seconds)
                        },
                    )
                    .display(now, RouteType.BUS, anyContext(), lastTrip),
            )
        }

        @Test
        fun `bus more than 30 seconds away`() = parametricTest {
            val now = EasternTimeInstant.now()
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Minutes(2, lastTrip),
                UpcomingTrip(
                        trip {},
                        prediction {
                            arrivalTime = now.plus(2.minutes)
                            departureTime = now.plus(3.minutes)
                        },
                    )
                    .display(now, RouteType.BUS, anyContext(), lastTrip),
            )
        }

        @Test
        fun `seconds less than 0`() = parametricTest {
            val now = EasternTimeInstant.now()
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Arriving(lastTrip),
                UpcomingTrip(
                        trip {},
                        prediction {
                            arrivalTime = now.minus(2.seconds)
                            departureTime = now.plus(10.seconds)
                        },
                    )
                    .display(now, subway(), anyContext(), lastTrip),
            )
        }

        @Test
        fun boarding() = parametricTest {
            val now = EasternTimeInstant.now()
            val vehicle = vehicle {
                currentStatus = Vehicle.CurrentStatus.StoppedAt
                stopId = "12345"
                tripId = "trip1"
            }
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Boarding(lastTrip),
                UpcomingTrip(
                        trip {},
                        prediction =
                            prediction {
                                departureTime = now.plus(10.seconds)
                                stopId = "12345"
                                tripId = "trip1"
                                vehicleId = vehicle.id
                            },
                        vehicle = vehicle,
                    )
                    .display(now, subway(), anyContext(), lastTrip),
            )
        }

        @Test
        fun `not boarding when stopped at stop but more than 90 seconds until departure`() =
            parametricTest {
                val now = EasternTimeInstant.now()
                val vehicle = vehicle {
                    currentStatus = Vehicle.CurrentStatus.StoppedAt
                    stopId = "12345"
                    tripId = "trip1"
                }
                val lastTrip = anyBoolean()
                assertEquals(
                    TripInstantDisplay.Minutes(2, lastTrip),
                    UpcomingTrip(
                            trip {},
                            prediction =
                                prediction {
                                    departureTime = now.plus(95.seconds)
                                    stopId = "12345"
                                    tripId = "trip1"
                                    vehicleId = vehicle.id
                                },
                            vehicle = vehicle,
                        )
                        .display(now, subway(), anyContext(), lastTrip),
                )
            }

        @Test
        fun `not boarding`() = parametricTest {
            val now = EasternTimeInstant.now()
            // wrong vehicle status
            var vehicle = vehicle {
                currentStatus = Vehicle.CurrentStatus.IncomingAt
                stopId = "12345"
                tripId = "trip1"
            }
            val lastTrip = anyBoolean()
            assertNotEquals(
                TripInstantDisplay.Boarding(lastTrip),
                UpcomingTrip(
                        trip {},
                        prediction =
                            prediction {
                                departureTime = now.plus(10.seconds)
                                stopId = "12345"
                                tripId = "trip1"
                                vehicleId = vehicle.id
                            },
                        vehicle = vehicle,
                    )
                    .display(now, subway(), anyContext(), lastTrip),
            )
            // wrong stop ID
            vehicle = vehicle {
                currentStatus = Vehicle.CurrentStatus.StoppedAt
                stopId = "67890"
                tripId = "trip1"
            }
            assertNotEquals(
                TripInstantDisplay.Boarding(lastTrip),
                UpcomingTrip(
                        trip {},
                        prediction =
                            prediction {
                                departureTime = now.plus(10.seconds)
                                stopId = "12345"
                                tripId = "trip1"
                                vehicleId = vehicle.id
                            },
                        vehicle = vehicle,
                    )
                    .display(now, subway(), anyContext(), lastTrip),
            )
            // wrong trip ID
            vehicle = vehicle {
                currentStatus = Vehicle.CurrentStatus.StoppedAt
                stopId = "12345"
                tripId = "trip2"
            }
            assertNotEquals(
                TripInstantDisplay.Boarding(lastTrip),
                UpcomingTrip(
                        trip {},
                        prediction =
                            prediction {
                                departureTime = now.plus(10.seconds)
                                stopId = "12345"
                                tripId = "trip1"
                                vehicleId = vehicle.id
                            },
                        vehicle = vehicle,
                    )
                    .display(now, subway(), anyContext(), lastTrip),
            )
        }

        @Test
        fun `scheduled trip shuttle`() = parametricTest {
            val objects = ObjectCollectionBuilder()
            val now = EasternTimeInstant.now()
            val lastTrip = anyBoolean()
            val stop = objects.stop()
            val trip = objects.trip()
            val route = objects.route()
            val shuttle = objects.alert {
                effect = Alert.Effect.Shuttle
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
                            routeType = RouteType.COMMUTER_RAIL,
                            stop = stop.id,
                            trip = trip.id,
                        ),
                    )
            }
            assertEquals(
                TripInstantDisplay.Shuttle(now + 15.minutes),
                UpcomingTrip(
                        trip {},
                        schedule { departureTime = now + 15.minutes },
                        prediction {},
                        alert = shuttle,
                    )
                    .display(
                        now,
                        anyEnumValueExcept(
                            RouteType.LIGHT_RAIL,
                            RouteType.HEAVY_RAIL,
                            RouteType.BUS,
                        ),
                        anyContext(),
                        lastTrip,
                    ),
            )
        }

        @Test
        fun `seconds less than 30`() = parametricTest {
            val now = EasternTimeInstant.now()
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Arriving(lastTrip),
                UpcomingTrip(
                        trip {},
                        prediction {
                            arrivalTime = now.plus(10.seconds)
                            departureTime = now.plus(20.seconds)
                        },
                    )
                    .display(now, subway(), anyContext(), lastTrip),
            )
            assertEquals(
                TripInstantDisplay.Arriving(lastTrip),
                UpcomingTrip(trip {}, prediction { departureTime = now.plus(15.seconds) })
                    .display(now, subway(), anyContext(), lastTrip),
            )
        }

        @Test
        fun `seconds less than 60`() = parametricTest {
            val now = EasternTimeInstant.now()
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Approaching(lastTrip),
                UpcomingTrip(
                        trip {},
                        prediction {
                            arrivalTime = now.plus(45.seconds)
                            departureTime = now.plus(50.seconds)
                        },
                    )
                    .display(now, subway(), anyContext(), lastTrip),
            )
            assertEquals(
                TripInstantDisplay.Approaching(lastTrip),
                UpcomingTrip(trip {}, (prediction { departureTime = now.plus(40.seconds) }))
                    .display(now, subway(), anyContext(), lastTrip),
            )
        }

        @Test
        fun `minutes in the distant future`() = parametricTest {
            val now = EasternTimeInstant.now()
            val futureMinutes = 61
            val moreFutureMinutes = futureMinutes + 38
            val lastTrip = anyBoolean()

            assertEquals(
                TripInstantDisplay.Minutes(futureMinutes, lastTrip),
                UpcomingTrip(
                        trip {},
                        prediction {
                            arrivalTime = now.plus(futureMinutes.minutes)
                            departureTime = now.plus(futureMinutes.minutes).plus(1.minutes)
                        },
                    )
                    .display(now, subway(), anyContext(), lastTrip),
            )
            assertEquals(
                TripInstantDisplay.Minutes(moreFutureMinutes, lastTrip),
                UpcomingTrip(
                        trip {},
                        prediction { departureTime = now.plus(moreFutureMinutes.minutes) },
                    )
                    .display(now, subway(), anyContext(), lastTrip),
            )
        }

        @Test
        fun `minutes less than 20`() = parametricTest {
            val now = EasternTimeInstant.now()
            val routeType = subway()
            val context = anyContext()
            val lastTrip = anyBoolean()
            assertEquals(
                TripInstantDisplay.Minutes(1, lastTrip),
                UpcomingTrip(trip {}, prediction { departureTime = now.plus(89.seconds) })
                    .display(now, routeType, context, lastTrip),
            )
            assertEquals(
                TripInstantDisplay.Minutes(2, lastTrip),
                UpcomingTrip(trip {}, prediction { departureTime = now.plus(90.seconds) })
                    .display(now, routeType, context, lastTrip),
            )
            assertEquals(
                TripInstantDisplay.Minutes(2, lastTrip),
                UpcomingTrip(trip {}, prediction { departureTime = now.plus(149.seconds) })
                    .display(now, routeType, context, lastTrip),
            )
            assertEquals(
                TripInstantDisplay.Minutes(3, lastTrip),
                UpcomingTrip(trip {}, prediction { departureTime = now.plus(150.seconds) })
                    .display(now, routeType, context, lastTrip),
            )
            assertEquals(
                TripInstantDisplay.Minutes(3, lastTrip),
                UpcomingTrip(trip {}, prediction { departureTime = now.plus(209.seconds) })
                    .display(now, routeType, context, lastTrip),
            )
            assertEquals(
                TripInstantDisplay.Minutes(45, lastTrip),
                UpcomingTrip(trip {}, (prediction { departureTime = now.plus(45.minutes) }))
                    .display(now, routeType, context, lastTrip),
            )
        }
    }

    @Test
    fun `tripsFromData matches things up`() {
        fun ObjectCollectionBuilder.ScheduleBuilder.sts(
            stopId: String,
            tripId: String,
            stopSequence: Int,
        ) {
            this.stopId = stopId
            this.tripId = tripId
            this.stopSequence = stopSequence
        }
        fun ObjectCollectionBuilder.PredictionBuilder.sts(
            stopId: String,
            tripId: String,
            stopSequence: Int,
        ) {
            this.stopId = stopId
            this.tripId = tripId
            this.stopSequence = stopSequence
        }

        val objects = ObjectCollectionBuilder()

        // schedule and prediction match
        val trip1 = objects.trip()
        val trip1Schedule = objects.schedule { sts("stop1", trip1.id, 1) }
        val trip1Prediction = objects.prediction { sts("stop1", trip1.id, 1) }

        // schedule, no prediction
        val trip2 = objects.trip()
        val trip2Schedule = objects.schedule { sts("stop2", trip2.id, 2) }

        // prediction, no schedule
        val trip3 = objects.trip()
        val trip3Prediction = objects.prediction { sts("stop3", trip3.id, 3) }

        val result =
            UpcomingTrip.tripsFromData(
                emptyMap(),
                objects.schedules.values.toList(),
                objects.predictions.values.toList(),
                objects.trips,
                objects.vehicles,
                EasternTimeInstant.now(),
                GlobalResponse(objects),
            )

        assertEquals(
            listOf(
                UpcomingTrip(trip1, trip1Schedule, trip1Prediction),
                UpcomingTrip(trip2, trip2Schedule),
                UpcomingTrip(trip3, trip3Prediction),
            ),
            result,
        )
    }

    @Test
    fun `tripsFromData ignores stop sequence on cancelled trips`() {
        fun ObjectCollectionBuilder.ScheduleBuilder.sts(
            stopId: String,
            tripId: String,
            stopSequence: Int,
        ) {
            this.stopId = stopId
            this.tripId = tripId
            this.stopSequence = stopSequence
        }
        fun ObjectCollectionBuilder.PredictionBuilder.sts(
            stopId: String,
            tripId: String,
            stopSequence: Int,
        ) {
            this.stopId = stopId
            this.tripId = tripId
            this.stopSequence = stopSequence
        }

        val objects = ObjectCollectionBuilder()

        // schedule and prediction match
        val trip = objects.trip()
        val schedule = objects.schedule { sts("stop1", trip.id, 1) }
        val prediction = objects.prediction {
            sts("stop1", trip.id, 2)
            scheduleRelationship = Prediction.ScheduleRelationship.Cancelled
        }

        val result =
            UpcomingTrip.tripsFromData(
                emptyMap(),
                objects.schedules.values.toList(),
                objects.predictions.values.toList(),
                objects.trips,
                objects.vehicles,
                EasternTimeInstant.now(),
                GlobalResponse(objects),
            )

        assertEquals(listOf(UpcomingTrip(trip, schedule, prediction)), result)
    }

    @Test
    fun `tripsFromData preserves multi-route trips on each route`() {
        val objects = ObjectCollectionBuilder()
        val route1 = objects.route()
        val route2 = objects.route()
        val trip = objects.trip { routeId = route1.id.idText }
        val sched1 = objects.schedule { this.trip = trip }
        val sched2 = objects.schedule {
            this.trip = trip
            routeId = route2.id.idText
        }
        val pred1 = objects.prediction(sched1)
        val pred2 = objects.prediction(sched2)

        assertEquals(
            listOf(UpcomingTrip(trip, sched1, pred1), UpcomingTrip(trip, sched2, pred2)),
            UpcomingTrip.tripsFromData(
                objects.alerts,
                listOf(sched1, sched2),
                listOf(pred1, pred2),
                objects.trips,
                emptyMap(),
                EasternTimeInstant.now(),
                GlobalResponse(objects),
            ),
        )
    }

    @Test
    fun `tripsFromData sets track change separately from other alerts`() {
        val objects = ObjectCollectionBuilder()
        val now = EasternTimeInstant.now()
        val route = objects.route()
        val stop = objects.stop { childStop() }
        val child = objects.stops.getValue(stop.childStopIds.single())
        val trip = objects.trip { routeId = route.id.idText }
        val schedule = objects.schedule {
            this.trip = trip
            stopId = child.id
            departureTime = now + 10.minutes
        }
        val trackChange = objects.alert {
            effect = Alert.Effect.TrackChange
            informedEntity(route = route.id.idText, stop = stop.id)
        }
        val otherTripTrackChange = objects.alert {
            effect = Alert.Effect.TrackChange
            informedEntity(route = route.id.idText, stop = stop.id, trip = "other trip")
        }
        val cancellation = objects.alert {
            effect = Alert.Effect.Cancellation
            informedEntity(stop = stop.id, trip = trip.id)
        }

        assertEquals(
            listOf(
                UpcomingTrip(
                    trip,
                    schedule,
                    null,
                    null,
                    null,
                    cancellation,
                    TrackChange.Alert(trackChange),
                ),
            ),
            UpcomingTrip.tripsFromData(
                mapOf(
                    trackChange.id to trackChange,
                    otherTripTrackChange.id to otherTripTrackChange,
                    cancellation.id to cancellation,
                ),
                listOf(schedule),
                emptyList(),
                objects.trips,
                emptyMap(),
                now,
                GlobalResponse(objects),
            ),
        )
    }

    @Test
    fun `tripsFromData checks track change alert at scheduled time`() {
        val objects = ObjectCollectionBuilder()
        val now = EasternTimeInstant.now()
        val route = objects.route()
        val stop = objects.stop()
        val trip = objects.trip { routeId = route.id.idText }
        val earlySchedule = objects.schedule {
            this.trip = trip
            stopId = stop.id
            stopSequence = 1
            departureTime = now + 10.minutes
        }
        val lateSchedule = objects.schedule {
            this.trip = trip
            stopId = stop.id
            stopSequence = 2
            departureTime = now + 90.minutes
        }
        val trackChangeAlert = objects.alert {
            effect = Alert.Effect.TrackChange
            activePeriod(now + 1.hours, now + 2.hours)
            informedEntity(route = route.id.idText, stop = stop.id)
        }
        val trackChange = TrackChange.Alert(trackChangeAlert)

        val result =
            UpcomingTrip.tripsFromData(
                mapOf(trackChangeAlert.id to trackChangeAlert),
                listOf(earlySchedule, lateSchedule),
                emptyList(),
                objects.trips,
                emptyMap(),
                now,
                GlobalResponse(objects),
            )

        assertEquals(listOf(null, trackChange), result.map { it.trackChange })
    }

    @Test
    fun `tripsFromData checks scheduled track change at scheduled time`() {
        val objects = ObjectCollectionBuilder()
        val now = EasternTimeInstant.now()
        val route = objects.route { type = RouteType.COMMUTER_RAIL }
        val stop = objects.stop {
            id = "stop-2"
            platformCode = "2"
        }
        val canonicalTrip = objects.trip {
            routeId = route.id.idText
            stopIds = listOf("canonical-stop", "canonical-stop-2")
        }
        val trip = objects.trip {
            routeId = route.id.idText
            stopIds = listOf("canonical-stop", stop.id)
        }
        objects.routePattern(route) {
            canonical = true
            representativeTripId = canonicalTrip.id
        }
        val schedule = objects.schedule {
            this.trip = trip
            stopId = stop.id
            stopSequence = 2
            departureTime = now + 30.minutes
        }

        val result =
            UpcomingTrip.tripsFromData(
                emptyMap(),
                listOf(schedule),
                emptyList(),
                objects.trips,
                emptyMap(),
                now,
                GlobalResponse(objects),
            )

        assertEquals(listOf(TrackChange.Scheduled("2", null)), result.map { it.trackChange })
    }

    @Test
    fun `time uses schedule time if there's no prediction`() {
        val now = EasternTimeInstant.now()
        val trip = trip()

        val scheduleNormal = schedule {
            arrivalTime = now + 2.minutes
            departureTime = now + 5.minutes
        }
        val scheduleArrivalOnly = schedule {
            arrivalTime = now + 3.minutes
            departureTime = null
        }
        val scheduleDepartureOnly = schedule {
            arrivalTime = null
            departureTime = now + 4.minutes
        }

        assertEquals(scheduleNormal.arrivalTime, UpcomingTrip(trip, scheduleNormal).time)
        assertEquals(scheduleArrivalOnly.arrivalTime, UpcomingTrip(trip, scheduleArrivalOnly).time)
        assertEquals(
            scheduleDepartureOnly.departureTime,
            UpcomingTrip(trip, scheduleDepartureOnly).time,
        )
    }

    @Test
    fun `time uses prediction time whether there's a schedule or not`() {
        val now = EasternTimeInstant.now()
        val trip = trip()

        val schedule = schedule {
            arrivalTime = now + 2.minutes
            departureTime = now + 5.minutes
        }
        val predictionNormal = prediction {
            arrivalTime = now + 2.5.minutes
            departureTime = now + 4.5.minutes
        }
        val predictionArrivalOnly = prediction {
            arrivalTime = now + 1.8.minutes
            departureTime = null
        }
        val predictionDepartureOnly = prediction {
            arrivalTime = null
            departureTime = now + 4.2.minutes
        }

        assertEquals(predictionNormal.arrivalTime, UpcomingTrip(trip, predictionNormal).time)
        assertEquals(
            predictionNormal.arrivalTime,
            UpcomingTrip(trip, schedule, predictionNormal).time,
        )

        assertEquals(
            predictionArrivalOnly.arrivalTime,
            UpcomingTrip(trip, predictionArrivalOnly).time,
        )
        assertEquals(
            predictionArrivalOnly.arrivalTime,
            UpcomingTrip(trip, schedule, predictionArrivalOnly).time,
        )

        assertEquals(
            predictionDepartureOnly.departureTime,
            UpcomingTrip(trip, predictionDepartureOnly).time,
        )
        assertEquals(
            predictionDepartureOnly.departureTime,
            UpcomingTrip(trip, schedule, predictionDepartureOnly).time,
        )
    }

    @Test
    fun `time falls back to schedule if prediction is skipped or cancelled`() {
        val now = EasternTimeInstant.now()
        val trip = trip()

        val schedule = schedule {
            arrivalTime = now + 2.minutes
            departureTime = now + 5.minutes
        }
        val predictionSkipped = prediction {
            arrivalTime = null
            departureTime = null
            scheduleRelationship = Prediction.ScheduleRelationship.Skipped
        }
        val predictionCancelled = prediction {
            arrivalTime = null
            departureTime = null
            scheduleRelationship = Prediction.ScheduleRelationship.Cancelled
        }

        assertEquals(schedule.stopTime, UpcomingTrip(trip, schedule, predictionSkipped).time)
        assertEquals(schedule.stopTime, UpcomingTrip(trip, schedule, predictionCancelled).time)
    }

    @Test
    fun `isArrivalOnly handles schedule without prediction`() {
        val trip = trip()

        val schedule1 = schedule {
            arrivalTime = EasternTimeInstant.now()
            departureTime = null
        }
        assertEquals(true, UpcomingTrip(trip, schedule1).isArrivalOnly())

        val schedule2 = schedule {
            arrivalTime = EasternTimeInstant.now()
            departureTime = EasternTimeInstant.now()
        }
        assertEquals(false, UpcomingTrip(trip, schedule2).isArrivalOnly())

        val schedule3 = schedule {
            arrivalTime = null
            departureTime = null
        }
        assertEquals(null, UpcomingTrip(trip, schedule3).isArrivalOnly())
    }

    @Test
    fun `isArrivalOnly handles prediction without schedule`() {
        val trip = trip()

        val prediction1 = prediction {
            arrivalTime = EasternTimeInstant.now()
            departureTime = null
        }
        assertEquals(true, UpcomingTrip(trip, prediction1).isArrivalOnly())

        val prediction2 = prediction {
            arrivalTime = null
            departureTime = null
        }
        assertEquals(null, UpcomingTrip(trip, prediction2).isArrivalOnly())

        val prediction3 = prediction { departureTime = EasternTimeInstant.now() }
        assertEquals(false, UpcomingTrip(trip, prediction3).isArrivalOnly())
    }

    @Test
    fun `isArrivalOnly handles schedule alongside prediction`() {
        val trip = trip()
        val scheduleArrivalOnly = schedule {
            arrivalTime = EasternTimeInstant.now()
            departureTime = null
        }
        val scheduleNormal = schedule { departureTime = EasternTimeInstant.now() }
        val scheduleNeither = schedule {
            arrivalTime = null
            departureTime = null
        }
        val predictionArrivalOnly = prediction {
            arrivalTime = EasternTimeInstant.now()
            departureTime = null
        }
        val predictionNormal = prediction { departureTime = EasternTimeInstant.now() }
        val predictionNeither = prediction {
            arrivalTime = null
            departureTime = null
        }

        assertEquals(
            true,
            UpcomingTrip(trip, scheduleArrivalOnly, predictionArrivalOnly).isArrivalOnly(),
        )
        assertEquals(
            true,
            UpcomingTrip(trip, scheduleArrivalOnly, predictionNormal).isArrivalOnly(),
        )
        assertEquals(
            true,
            UpcomingTrip(trip, scheduleArrivalOnly, predictionNeither).isArrivalOnly(),
        )
        assertEquals(
            false,
            UpcomingTrip(trip, scheduleNormal, predictionArrivalOnly).isArrivalOnly(),
        )
        assertEquals(false, UpcomingTrip(trip, scheduleNormal, predictionNormal).isArrivalOnly())
        assertEquals(false, UpcomingTrip(trip, scheduleNormal, predictionNeither).isArrivalOnly())
        assertEquals(
            null,
            UpcomingTrip(trip, scheduleNeither, predictionArrivalOnly).isArrivalOnly(),
        )
        assertEquals(null, UpcomingTrip(trip, scheduleNeither, predictionNormal).isArrivalOnly())
        assertEquals(null, UpcomingTrip(trip, scheduleNeither, predictionNeither).isArrivalOnly())
    }

    @Test
    fun `stopSequence works if prediction and schedule both exist`() {
        val trip = trip()

        val schedule1 = schedule { stopSequence = 1 }
        val schedule2 = schedule { stopSequence = 2 }
        val prediction1 = prediction { stopSequence = 1 }
        val prediction2 = prediction { stopSequence = 2 }

        assertEquals(1, UpcomingTrip(trip, schedule1, prediction1).stopSequence)
        assertEquals(1, UpcomingTrip(trip, schedule1, prediction2).stopSequence)
        assertEquals(2, UpcomingTrip(trip, schedule2, prediction1).stopSequence)
        assertEquals(2, UpcomingTrip(trip, schedule2, prediction2).stopSequence)
    }

    @Test
    fun `stopSequence works if only prediction or only schedule exists`() {
        val trip = trip()

        val schedule = schedule { stopSequence = 90 }
        val prediction = prediction { stopSequence = 120 }

        assertEquals(90, UpcomingTrip(trip, schedule).stopSequence)
        assertEquals(120, UpcomingTrip(trip, prediction).stopSequence)
    }

    @Test
    fun `tripHeadsign overrides trip stopHeadsign`() {
        val prediction = prediction { tripHeadsign = "Trip Headsign" }
        val trip = trip { headsign = "Trip Headsign" }
        val schedule = schedule { stopHeadsign = "Stop Headsign" }

        assertEquals(prediction.tripHeadsign, UpcomingTrip(trip, schedule, prediction).headsign)
    }

    @Test
    fun `stopHeadsign in schedule overrides trip headsign`() {
        val trip = trip { headsign = "Trip Headsign" }
        val schedule = schedule { stopHeadsign = "Stop Headsign" }

        assertEquals(schedule.stopHeadsign, UpcomingTrip(trip, schedule).headsign)
    }

    @Test
    fun `stopSequence returns null if neither prediction nor schedule exists`() {
        val trip = trip()

        assertNull(UpcomingTrip(trip, null, null, null).stopSequence)
    }

    @Test
    fun `routeId prioritizes prediction then schedule then trip`() {
        val objects = ObjectCollectionBuilder()
        val trip = objects.trip { routeId = "route3" }
        val schedule = objects.schedule { routeId = "route2" }
        val prediction = objects.prediction { routeId = "route1" }
        assertEquals(
            Route.Id("route3"),
            UpcomingTrip(trip, schedule = null, prediction = null).routeId,
        )
        assertEquals(Route.Id("route1"), UpcomingTrip(trip, schedule = null, prediction).routeId)
        assertEquals(Route.Id("route2"), UpcomingTrip(trip, schedule, prediction = null).routeId)
        assertEquals(Route.Id("route1"), UpcomingTrip(trip, schedule, prediction).routeId)
    }

    private class ScheduledLastTripFixture {
        val now = EasternTimeInstant.now()
        val objects = ObjectCollectionBuilder()
        val route = objects.route { type = RouteType.HEAVY_RAIL }

        fun upcoming(minutes: Int, predicted: Boolean): UpcomingTrip {
            val trip = objects.trip { routeId = route.id.idText }
            val schedule = objects.schedule {
                this.trip = trip
                departureTime = now + minutes.minutes
            }
            val prediction =
                if (predicted)
                    objects.prediction {
                        this.trip = trip
                        departureTime = now + minutes.minutes
                    }
                else null
            return objects.upcomingTrip(schedule, prediction)
        }

        fun lastTrips(trips: List<UpcomingTrip>, scheduledLastTripIds: Set<String>) =
            trips
                .withFormat(now, route, TripInstantDisplay.Context.RouteStop, scheduledLastTripIds)
                .filter { it.format?.lastTrip == true }
                .map { it.trip }
    }

    @Test
    fun `withFormat shows the given scheduled last trips on routes that hide schedules`() {
        val fixture = ScheduledLastTripFixture()
        val predicted = fixture.upcoming(5, predicted = true)
        val hidden = fixture.upcoming(20, predicted = false)
        val last = fixture.upcoming(30, predicted = false)
        val trips = listOf(predicted, hidden, last)

        val shown =
            trips
                .withFormat(
                    fixture.now,
                    fixture.route,
                    TripInstantDisplay.Context.RouteStop,
                    setOf(last.id),
                )
                .filter { it.format != null }
                .map { it.trip }
        assertEquals(listOf(predicted, last), shown)
        assertEquals(listOf(last), fixture.lastTrips(trips, setOf(last.id)))
    }

    @Test
    fun `withFormat keeps the scheduled last trip flag when a later trip is hidden`() {
        val fixture = ScheduledLastTripFixture()
        val last = fixture.upcoming(30, predicted = false)
        val trips =
            listOf(
                fixture.upcoming(5, predicted = true),
                last,
                fixture.upcoming(40, predicted = false),
            )
        assertEquals(listOf(last), fixture.lastTrips(trips, setOf(last.id)))
    }
}
