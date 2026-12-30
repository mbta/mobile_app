package com.mbta.tid.mbta_app.model

/**
 * The in-seat transfer trips which continue on from [tripId], along with the parent stop IDs those
 * transfer trips serve after the transfer point.
 */
public data class TripTransfers(
    val tripId: String,
    val transferTripIds: List<String>,
    val stopIds: List<String>,
)
