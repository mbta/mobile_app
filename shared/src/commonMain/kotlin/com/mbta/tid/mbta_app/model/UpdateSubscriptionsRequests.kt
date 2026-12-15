package com.mbta.tid.mbta_app.model

import kotlinx.datetime.LocalTime
import kotlinx.datetime.isoDayNumber
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
public data class WriteSubscriptionsRequest
internal constructor(
    @SerialName("fcm_installation_id") val fcmInstallationId: String,
    val subscriptions: List<SubscriptionRequest>,
    val locale: String?,
)

@Serializable
public data class UpdateAccessibilityRequest
internal constructor(
    @SerialName("fcm_installation_id") val fcmInstallationId: String,
    @SerialName("include_accessibility") val includeAccessibility: Boolean,
    val locale: String?,
)

@Serializable
public data class UpdateParkingRequest
internal constructor(
    @SerialName("fcm_installation_id") val fcmInstallationId: String,
    @SerialName("include_parking") val includeParking: Boolean,
    val locale: String?,
)

@Serializable
public data class WindowRequest
internal constructor(
    @SerialName("start_time") val startTime: LocalTime,
    @SerialName("end_time") val endTime: LocalTime,
    @SerialName("days_of_week") val daysOfWeek: List<Int>,
)

@Serializable
public data class SubscriptionRequest
internal constructor(
    @SerialName("route_id") val routeId: String,
    @SerialName("stop_id") val stopId: String,
    @SerialName("direction_id") val directionId: Int,
    @SerialName("include_accessibility") val includeAccessibility: Boolean,
    @SerialName("include_parking") val includeParking: Boolean,
    val windows: List<WindowRequest>,
) {
    public companion object {
        public fun fromFavorites(
            favorites: Map<RouteStopDirection, FavoriteSettings>,
            includeAccessibility: Boolean,
            includeParking: Boolean,
        ): List<SubscriptionRequest> {
            val enabled = favorites.filter { it.value.notifications.enabled }
            return enabled.map { (rsd, settings) ->
                val windows =
                    settings.notifications.windows.map {
                        WindowRequest(
                            startTime = it.startTime,
                            endTime = it.endTime,
                            daysOfWeek = it.daysOfWeek.map { day -> day.isoDayNumber },
                        )
                    }
                SubscriptionRequest(
                    routeId = rsd.route.idText,
                    stopId = rsd.stop,
                    directionId = rsd.direction,
                    includeAccessibility = includeAccessibility,
                    includeParking = includeParking,
                    windows = windows,
                )
            }
        }
    }
}
