package com.mbta.tid.mbta_app.model

import com.mbta.tid.mbta_app.model.Alert.Effect
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.runBlocking

class DisplayAlertsTest {

    val objects = ObjectCollectionBuilder()
    val route = LineOrRoute.Route(objects.route())
    val stop = objects.stop()
    val now = EasternTimeInstant.now()

    val hereMajorNow = objects.alert {
        id = "hereMajorNow"
        effect = Effect.Shuttle
    }
    val hereMinorNow = objects.alert {
        id = "hereMinorNow"
        effect = Effect.Cancellation
    }

    val hereElevatorNow = objects.alert {
        id = "hereElevatorNow"
        effect = Effect.ElevatorClosure
    }

    val hereParkingNow = objects.alert {
        id = "hereParkingNow"
        effect = Effect.ParkingClosure
    }

    val hereTrackChangeNow = objects.alert {
        id = "hereTrackChangeNow"
        effect = Effect.TrackChange
    }

    val hereMajorLater = objects.alert {
        id = "hereMajorLater"
        effect = Effect.Shuttle
        activePeriod(now.plus(10.minutes), null)
    }
    val hereMinorLater = objects.alert {
        id = "hereMinorLater"
        effect = Effect.Cancellation
        activePeriod(now.plus(10.minutes), null)
    }

    val hereElevatorLater = objects.alert {
        id = "hereElevatorLater"
        effect = Effect.ElevatorClosure
        activePeriod(now.plus(10.minutes), null)
    }

    val downstreamMajorNow = objects.alert {
        id = "downstreamMajorNow"
        effect = Effect.Shuttle
    }
    val downstreamMinorNow = objects.alert {
        id = "downstreamMinorNow"
        effect = Effect.Cancellation
    }

    val downstreamTrackChangeNow = objects.alert {
        id = "downstreamTrackChangeNow"
        effect = Effect.TrackChange
    }

    val downstreamMajorLater = objects.alert {
        id = "downstreamMajorLater"
        effect = Effect.Shuttle
        activePeriod(now.plus(10.minutes), null)
    }
    val downstreamMinorLater = objects.alert {
        id = "downstreamMinorLater"
        effect = Effect.Cancellation
        activePeriod(now.plus(10.minutes), null)
    }

    val downstreamMinorEvenLater = objects.alert {
        id = "downstreamMinorEvenLater"
        effect = Effect.Cancellation
        activePeriod(now.plus(20.minutes), null)
    }

    @Test
    fun `forAlertsAtStop sorts and splits alerts in expected order no elevator`() = runBlocking {
        val displayAlerts =
            DisplayAlerts.forAlertsAtStop(
                listOf(
                    hereMinorLater,
                    hereMajorLater,
                    hereElevatorLater,
                    hereElevatorNow,
                    hereParkingNow,
                    hereMinorNow,
                    hereMajorNow,
                ),
                listOf(
                    downstreamMinorEvenLater,
                    downstreamMinorLater,
                    downstreamMajorLater,
                    downstreamMinorNow,
                    downstreamMajorNow,
                ),
                includeElevatorAlerts = false,
                includeParkingAlerts = false,
                now,
            )

        assertEquals(
            listOf(hereMajorNow, hereMinorNow),
            displayAlerts.highPriority.map { it.alert },
        )
        assertEquals(
            listOf(
                downstreamMajorNow,
                downstreamMinorNow,
                hereMajorLater,
                hereMinorLater,
                downstreamMajorLater,
                downstreamMinorLater,
                downstreamMinorEvenLater,
            ),
            displayAlerts.lowPriority.map { it.alert },
        )
    }

    @Test
    fun `forAlertsAtStop sorts and splits alerts in expected order with elevator`() = runBlocking {
        val displayAlerts =
            DisplayAlerts.forAlertsAtStop(
                listOf(
                    hereElevatorNow,
                    hereParkingNow,
                    hereMinorNow,
                    hereMajorNow,
                    hereTrackChangeNow,
                ),
                listOf(
                    downstreamMinorNow,
                    downstreamMajorNow,
                    downstreamTrackChangeNow,
                ),
                includeElevatorAlerts = true,
                includeParkingAlerts = false,
                now,
            )

        assertEquals(
            listOf(hereMajorNow, hereElevatorNow, hereMinorNow),
            displayAlerts.highPriority.map { it.alert },
        )
        assertEquals(
            listOf(
                Pair(downstreamMajorNow, true),
                Pair(downstreamMinorNow, true),
            ),
            displayAlerts.lowPriority.map { Pair(it.alert, it.isDownstream) },
        )
    }

    @Test
    fun `forAlertsAtStop sorts and splits alerts in expected order with parking`() = runBlocking {
        val displayAlerts =
            DisplayAlerts.forAlertsAtStop(
                listOf(
                    hereElevatorNow,
                    hereParkingNow,
                    hereMinorNow,
                    hereMajorNow,
                    hereTrackChangeNow,
                ),
                listOf(
                    downstreamMinorNow,
                    downstreamMajorNow,
                    downstreamTrackChangeNow,
                ),
                includeElevatorAlerts = false,
                includeParkingAlerts = true,
                now,
            )

        assertEquals(
            listOf(hereMajorNow, hereParkingNow, hereMinorNow),
            displayAlerts.highPriority.map { it.alert },
        )
        assertEquals(
            listOf(
                Pair(downstreamMajorNow, true),
                Pair(downstreamMinorNow, true),
            ),
            displayAlerts.lowPriority.map { Pair(it.alert, it.isDownstream) },
        )
    }

    @Test
    fun `forAlertsAtStop filters out track change alerts`() = runBlocking {
        val displayAlerts =
            DisplayAlerts.forAlertsAtStop(
                listOf(
                    hereMinorLater,
                    hereMajorLater,
                    hereElevatorLater,
                    hereElevatorNow,
                    hereMinorNow,
                    hereMajorNow,
                ),
                listOf(
                    downstreamMinorEvenLater,
                    downstreamMinorLater,
                    downstreamMajorLater,
                    downstreamMinorNow,
                    downstreamMajorNow,
                ),
                includeElevatorAlerts = true,
                includeParkingAlerts = false,
                now,
            )

        assertEquals(
            listOf(hereMajorNow, hereElevatorNow, hereMinorNow),
            displayAlerts.highPriority.map { it.alert },
        )
        assertEquals(
            listOf(
                Pair(downstreamMajorNow, true),
                Pair(downstreamMinorNow, true),
                Pair(hereMajorLater, false),
                Pair(hereElevatorLater, false),
                Pair(hereMinorLater, false),
                Pair(downstreamMajorLater, true),
                Pair(downstreamMinorLater, true),
                Pair(downstreamMinorEvenLater, true),
            ),
            displayAlerts.lowPriority.map { Pair(it.alert, it.isDownstream) },
        )
    }

    @Test
    fun `forAlertsAtStop sorts later alerts with bounded periods by start`() = runBlocking {
        val laterBoundedSooner = objects.alert {
            id = "laterBoundedSooner"
            effect = Effect.Shuttle
            activePeriod(now.plus(10.minutes), now.plus(60.minutes))
        }
        val laterBoundedLater = objects.alert {
            id = "laterBoundedLater"
            effect = Effect.Shuttle
            activePeriod(now.plus(30.minutes), now.plus(60.minutes))
        }

        val displayAlerts =
            DisplayAlerts.forAlertsAtStop(
                listOf(laterBoundedLater, laterBoundedSooner),
                listOf(),
                includeElevatorAlerts = false,
                includeParkingAlerts = false,
                now,
            )

        assertEquals(
            listOf(laterBoundedSooner, laterBoundedLater),
            displayAlerts.lowPriority.map { it.alert },
        )
    }

    @Test
    fun `hasTakeover true when any takeover`() = runBlocking {
        val displayAlerts =
            DisplayAlerts.forAlertsAtStop(
                listOf(hereMajorNow),
                listOf(downstreamMinorEvenLater),
                includeElevatorAlerts = true,
                includeParkingAlerts = false,
                now,
            )

        assertEquals(true, displayAlerts.hasTakeover(now, true, null))
    }

    @Test
    fun `hasTakeover false when no takeover`() = runBlocking {
        val displayAlerts =
            DisplayAlerts.forAlertsAtStop(
                listOf(hereMinorNow),
                listOf(downstreamMinorEvenLater),
                includeElevatorAlerts = true,
                includeParkingAlerts = false,
                now,
            )

        assertEquals(false, displayAlerts.hasTakeover(now, true, null))
    }
}
