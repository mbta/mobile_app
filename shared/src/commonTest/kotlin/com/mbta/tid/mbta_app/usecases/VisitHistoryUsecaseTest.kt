package com.mbta.tid.mbta_app.usecases

import com.mbta.tid.mbta_app.history.VisitHistory
import com.mbta.tid.mbta_app.model.ObjectCollectionBuilder
import com.mbta.tid.mbta_app.repositories.MockVisitHistoryRepository
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.plus

class VisitHistoryUsecaseTest {

    @Test
    fun testGetLatestStopIds() = runBlocking {
        val repository = MockVisitHistoryRepository()
        val usecase = VisitHistoryUsecase(repository)

        val objects = ObjectCollectionBuilder()
        val stopA = objects.stop()
        val stopB = objects.stop()
        val stopC = objects.stop()
        assertTrue { usecase.getLatestStopIds().isEmpty() }
        usecase.visitStopOverview(stopA.id)
        assertEquals(usecase.getLatestStopIds(), listOf(stopA.id))
        usecase.visitStopOverview(stopB.id)
        assertEquals(usecase.getLatestStopIds(), listOf(stopB.id, stopA.id))
        usecase.visitStopOverview(stopC.id)
        assertEquals(usecase.getLatestStopIds(), listOf(stopC.id, stopB.id, stopA.id))
        usecase.visitStopOverview(stopB.id)
        assertEquals(usecase.getLatestStopIds(), listOf(stopB.id, stopC.id, stopA.id))
    }

    @Test
    fun testLimitReturned() = runBlocking {
        val repository = MockVisitHistoryRepository()
        val usecase = VisitHistoryUsecase(repository)

        val objects = ObjectCollectionBuilder()

        val today = EasternTimeInstant.now().local.date
        var date = today.minus(2, VisitHistory.SAVE_DURATION)
        while (date <= today) {
            val stop = objects.stop()
            usecase.visitStopOverview(stopId = stop.id, date = date)
            date = date.plus(1, DateTimeUnit.DAY)
        }

        assertEquals(VisitHistory.RETRIEVE_COUNT, usecase.getLatestStopIds().size)
        val latest = repository.getVisitHistory().latestStopIds(100)
        assertEquals(
            VisitHistory.SAVE_DURATION.days + 1,
            latest.size,
        )
    }

    @Test
    fun testSuggestingFavorite() = runBlocking {
        val repository = MockVisitHistoryRepository()
        val usecase = VisitHistoryUsecase(repository)

        val objects = ObjectCollectionBuilder()
        val route = objects.route()
        val stop = objects.stop()

        val today = EasternTimeInstant.now().local.date
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val tomorrow = today.plus(1, DateTimeUnit.DAY)

        assertNull(usecase.visitRouteStop(route.id, stop.id, yesterday))
        assertNull(usecase.visitRouteStop(route.id, stop.id, today))
        assertEquals(
            VisitHistory.AfterAddAction.SuggestFavoriteIfNotAlready,
            usecase.visitRouteStop(route.id, stop.id, tomorrow),
        )
    }
}
