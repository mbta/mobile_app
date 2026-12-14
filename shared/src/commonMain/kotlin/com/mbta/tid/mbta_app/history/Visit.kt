package com.mbta.tid.mbta_app.history

import com.mbta.tid.mbta_app.model.LineOrRoute
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
internal sealed class Visit {
    abstract val stopId: String
    abstract val date: LocalDate?

    /** Visit from before we were tracking more than just stop IDs */
    @Serializable
    data class StopVisit
    @Deprecated("No longer sufficient", replaceWith = ReplaceWith("Visit.RouteStopVisit"))
    constructor(override val stopId: String) : Visit() {
        override val date: Nothing? = null
    }

    @Serializable
    data class StopOverviewVisit(override val stopId: String, override val date: LocalDate) :
        Visit()

    @Serializable
    data class RouteStopVisit(
        val routeId: LineOrRoute.Id,
        override val stopId: String,
        override val date: LocalDate,
    ) : Visit()
}
