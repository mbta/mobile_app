package com.mbta.tid.mbta_app.model

import com.mbta.tid.mbta_app.json
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder.Single.prediction
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder.Single.vehicle
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put

class VehicleTest {
    @Test
    fun `discards unknown decoration`() {
        val rawData = buildJsonObject {
            put("id", "G-12345")
            put("bearing", JsonNull)
            put("current_status", "in_transit_to")
            put("carriages", JsonNull)
            put("current_stop_sequence", JsonNull)
            put("direction_id", 0)
            put("label", "G-12345")
            put("latitude", 1.0)
            put("longitude", 2.0)
            put("updated_at", "2025-12-05T15:52:00-04:00")
            put("occupancy_status", "no_data_available")
            put("route_id", JsonNull)
            put("stop_id", JsonNull)
            put("trip_id", JsonNull)
            put("decoration", "Night Train to Rigel Film Adaptation Promotional Wrap")
        }
        val vehicle: Vehicle = json.decodeFromJsonElement(rawData)
        assertNull(vehicle.decoration)
    }

    @Test
    fun `shouldHidePastPrediction returns true when current stop sequence is missing`() {
        val now = EasternTimeInstant.now()
        val vehicle = vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            currentStopSequence = null
            tripId = "trip1"
            updatedAt = now
        }
        val prediction = prediction {
            stopSequence = 10
            tripId = "trip1"
        }

        assertTrue(vehicle.shouldHidePastPrediction(prediction, RouteType.BUS, now))
    }

    @Test
    fun `shouldHidePastPrediction returns true when bus or ferry vehicle is stale`() {
        val now = EasternTimeInstant.now()
        val vehicle = vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            currentStopSequence = 5
            tripId = "trip1"
            updatedAt = now.minus(3.minutes)
        }
        val prediction = prediction {
            stopSequence = 10
            tripId = "trip1"
        }

        assertTrue(vehicle.shouldHidePastPrediction(prediction, RouteType.BUS, now))
        assertTrue(vehicle.shouldHidePastPrediction(prediction, RouteType.FERRY, now))
    }

    @Test
    fun `shouldHidePastPrediction stale vehicle is not hidden for rail routes`() {
        val now = EasternTimeInstant.now()
        val vehicle = vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            currentStopSequence = 5
            tripId = "trip1"
            updatedAt = now.minus(10.minutes)
        }
        val prediction = prediction {
            stopSequence = 10
            tripId = "trip1"
        }

        assertFalse(vehicle.shouldHidePastPrediction(prediction, RouteType.HEAVY_RAIL, now))
    }

    @Test
    fun `shouldHidePastPrediction true when vehicle has passed prediction stop when on the same trip`() {
        val now = EasternTimeInstant.now()
        val vehicle = vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            currentStopSequence = 11
            tripId = "trip1"
            updatedAt = now
        }
        val prediction = prediction {
            stopSequence = 10
            tripId = "trip1"
        }

        assertTrue(vehicle.shouldHidePastPrediction(prediction, RouteType.HEAVY_RAIL, now))
    }

    @Test
    fun `shouldHidePastPrediction false when vehicle has not passed prediction stop on trip`() {
        val now = EasternTimeInstant.now()
        val atStop = vehicle {
            currentStatus = Vehicle.CurrentStatus.StoppedAt
            currentStopSequence = 10
            tripId = "trip1"
            updatedAt = now
        }
        val beforeStop = vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            currentStopSequence = 9
            tripId = "trip1"
            updatedAt = now
        }
        val prediction = prediction {
            stopSequence = 10
            tripId = "trip1"
        }

        assertFalse(atStop.shouldHidePastPrediction(prediction, RouteType.HEAVY_RAIL, now))
        assertFalse(beforeStop.shouldHidePastPrediction(prediction, RouteType.HEAVY_RAIL, now))
    }

    @Test
    fun `shouldHidePastPrediction true when predicted trip doesn't match vehicle trip`() {
        val now = EasternTimeInstant.now()
        val vehicle = vehicle {
            currentStatus = Vehicle.CurrentStatus.InTransitTo
            currentStopSequence = 0
            tripId = "trip2"
            updatedAt = now
        }
        val prediction = prediction {
            stopSequence = 10
            tripId = "trip1"
        }

        assertTrue(
            vehicle.shouldHidePastPrediction(prediction, RouteType.HEAVY_RAIL, now),
        )
    }
}
