package com.mbta.tid.mbta_app.model.response

import co.touchlab.skie.configuration.annotations.DefaultArgumentInterop
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.Schedule
import com.mbta.tid.mbta_app.model.Stop
import com.mbta.tid.mbta_app.model.Trip
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
public sealed class TripSchedulesResponse {
    public data class Transfer(
        val trip: Trip,
        val transferStopId: String,
        val schedules: TripSchedulesResponse,
    )

    @Serializable
    @SerialName("schedules")
    public data class Schedules
    @DefaultArgumentInterop.Enabled
    constructor(
        val schedules: List<Schedule>,
        @SerialName("transfers") val schedulesTransfers: List<SchedulesTransfer>? = null,
    ) : TripSchedulesResponse() {
        @Serializable
        public data class SchedulesTransfer(
            val trip: Trip,
            @SerialName("transfer_stop_id") val transferStopId: String,
            val schedules: List<Schedule>,
        )

        override val transfers: List<Transfer>?
            get() = schedulesTransfers?.map {
                Transfer(it.trip, it.transferStopId, Schedules(it.schedules))
            }

        override fun stops(globalData: GlobalResponse): List<Stop> = schedules.mapNotNull {
            globalData.stops[it.stopId]
        }

        override fun routeId(): Route.Id? = schedules.map { it.routeId }.distinct().singleOrNull()

        override fun toString(): String = "[TripSchedulesResponse.Schedules]"
    }

    @Serializable
    @SerialName("stop_ids")
    public data class StopIds
    @DefaultArgumentInterop.Enabled
    constructor(
        @SerialName("stop_ids") val stopIds: List<String>,
        @SerialName("transfers") val stopIdsTransfers: List<StopIdsTransfer>? = null,
    ) : TripSchedulesResponse() {
        @Serializable
        public data class StopIdsTransfer(
            val trip: Trip,
            @SerialName("transfer_stop_id") val transferStopId: String,
        )

        override val transfers: List<Transfer>?
            get() = stopIdsTransfers?.mapNotNull { transfer ->
                transfer.trip.stopIds?.let {
                    Transfer(transfer.trip, transfer.transferStopId, StopIds(it))
                }
            }

        override fun stops(globalData: GlobalResponse): List<Stop> = stopIds.mapNotNull {
            globalData.stops[it]
        }

        override fun routeId() = null
    }

    @Serializable
    @SerialName("unknown")
    public data object Unknown : TripSchedulesResponse() {
        override val transfers: List<Transfer>?
            get() = null

        override fun stops(globalData: GlobalResponse): List<Stop>? = null

        override fun routeId() = null
    }

    public abstract val transfers: List<Transfer>?

    internal abstract fun stops(globalData: GlobalResponse): List<Stop>?

    internal abstract fun routeId(): Route.Id?
}
