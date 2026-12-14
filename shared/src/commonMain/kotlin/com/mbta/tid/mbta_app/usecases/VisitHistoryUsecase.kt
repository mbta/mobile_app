package com.mbta.tid.mbta_app.usecases

import co.touchlab.skie.configuration.annotations.DefaultArgumentInterop
import com.mbta.tid.mbta_app.history.VisitHistory
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.repositories.IVisitHistoryRepository
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import org.koin.core.component.KoinComponent

public class VisitHistoryUsecase(private val repository: IVisitHistoryRepository) : KoinComponent {
    private val mutex = Mutex()

    private suspend fun <T> withHistory(block: VisitHistory.() -> T): T {
        mutex.withLock {
            val history = repository.getVisitHistory()
            val result = history.block()
            repository.setVisitHistory(history)
            return result
        }
    }

    @DefaultArgumentInterop.Enabled
    public suspend fun visitStopOverview(
        stopId: String,
        date: LocalDate = EasternTimeInstant.now().local.date,
    ): Unit = withHistory { addStopOverview(stopId, date) }

    @DefaultArgumentInterop.Enabled
    public suspend fun visitRouteStop(
        routeId: LineOrRoute.Id,
        stopId: String,
        date: LocalDate = EasternTimeInstant.now().local.date,
    ): VisitHistory.AfterAddAction? = withHistory { addRouteStop(routeId, stopId, date) }

    internal suspend fun getLatestStopIds(): List<String> {
        mutex.withLock {
            return repository.getVisitHistory().latestStopIds()
        }
    }

    public suspend fun dismissFavoriteSuggestion(routeId: LineOrRoute.Id, stopId: String) {
        mutex.withLock {
            val history = repository.getVisitHistory()
            history.dismissFavoriteSuggestion(routeId, stopId)
            repository.setVisitHistory(history)
        }
    }
}
