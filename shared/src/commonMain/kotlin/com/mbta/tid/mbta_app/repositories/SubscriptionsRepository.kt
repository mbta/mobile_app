package com.mbta.tid.mbta_app.repositories

import com.mbta.tid.mbta_app.model.SubscriptionRequest
import com.mbta.tid.mbta_app.model.UpdateAccessibilityRequest
import com.mbta.tid.mbta_app.model.UpdateParkingRequest
import com.mbta.tid.mbta_app.model.WriteSubscriptionsRequest
import com.mbta.tid.mbta_app.model.response.ApiResult
import com.mbta.tid.mbta_app.network.MobileBackendClient
import io.ktor.client.call.body
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.path
import kotlin.getValue
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

public interface ISubscriptionsRepository {
    public suspend fun updateSubscriptions(
        fcmInstallationId: String,
        subscriptions: List<SubscriptionRequest>,
        locale: String?,
    )

    public suspend fun updateAccessibility(
        fcmInstallationId: String,
        includeAccessibility: Boolean,
        locale: String?,
    )

    public suspend fun updateParking(
        fcmInstallationId: String,
        includeParking: Boolean,
        locale: String?,
    )
}

internal class SubscriptionsRepository : ISubscriptionsRepository, KoinComponent {

    private val mobileBackendClient: MobileBackendClient by inject()

    override suspend fun updateSubscriptions(
        fcmInstallationId: String,
        subscriptions: List<SubscriptionRequest>,
        locale: String?,
    ) {
        val requestBody = WriteSubscriptionsRequest(fcmInstallationId, subscriptions, locale)
        ApiResult.runCatching {
            mobileBackendClient
                .post {
                    url { path("api/notifications/subscriptions/write") }
                    contentType(ContentType.Application.Json)
                    setBody(requestBody)
                }
                .body()
        }
    }

    override suspend fun updateAccessibility(
        fcmInstallationId: String,
        includeAccessibility: Boolean,
        locale: String?,
    ) {
        val requestBody =
            UpdateAccessibilityRequest(fcmInstallationId, includeAccessibility, locale)
        ApiResult.runCatching {
            mobileBackendClient
                .post {
                    url { path("api/notifications/subscriptions/accessibility") }
                    contentType(ContentType.Application.Json)
                    setBody(requestBody)
                }
                .body()
        }
    }

    override suspend fun updateParking(
        fcmInstallationId: String,
        includeParking: Boolean,
        locale: String?,
    ) {
        val requestBody = UpdateParkingRequest(fcmInstallationId, includeParking, locale)
        ApiResult.runCatching {
            mobileBackendClient
                .post {
                    url { path("api/notifications/subscriptions/parking") }
                    contentType(ContentType.Application.Json)
                    setBody(requestBody)
                }
                .body()
        }
    }
}

public class MockSubscriptionsRepository(
    public val onUpdateSubscriptions: (String, List<SubscriptionRequest>, String?) -> Unit =
        { _, _, _ ->
        },
    public val onUpdateAccessibility: (String, Boolean, String?) -> Unit = { _, _, _ -> },
    public val onUpdateParking: (String, Boolean, String?) -> Unit = { _, _, _ -> },
) : ISubscriptionsRepository {
    override suspend fun updateSubscriptions(
        fcmInstallationId: String,
        subscriptions: List<SubscriptionRequest>,
        locale: String?,
    ) {
        onUpdateSubscriptions(fcmInstallationId, subscriptions, locale)
    }

    override suspend fun updateAccessibility(
        fcmInstallationId: String,
        includeAccessibility: Boolean,
        locale: String?,
    ) {
        onUpdateAccessibility(fcmInstallationId, includeAccessibility, locale)
    }

    override suspend fun updateParking(
        fcmInstallationId: String,
        includeParking: Boolean,
        locale: String?,
    ) {
        onUpdateParking(fcmInstallationId, includeParking, locale)
    }
}

public class RecordedMockSubscriptionsRepository() : ISubscriptionsRepository {

    public val updateSubscriptionsHistory:
        MutableList<Triple<String, List<SubscriptionRequest>, String?>> =
        mutableListOf()
    public val updateAccessibilityHistory: MutableList<Triple<String, Boolean, String?>> =
        mutableListOf()
    public val updateParkingHistory: MutableList<Triple<String, Boolean, String?>> = mutableListOf()

    override suspend fun updateSubscriptions(
        fcmInstallationId: String,
        subscriptions: List<SubscriptionRequest>,
        locale: String?,
    ) {
        updateSubscriptionsHistory += Triple(fcmInstallationId, subscriptions, locale)
    }

    override suspend fun updateAccessibility(
        fcmInstallationId: String,
        includeAccessibility: Boolean,
        locale: String?,
    ) {
        updateAccessibilityHistory += Triple(fcmInstallationId, includeAccessibility, locale)
    }

    override suspend fun updateParking(
        fcmInstallationId: String,
        includeParking: Boolean,
        locale: String?,
    ) {
        updateParkingHistory += Triple(fcmInstallationId, includeParking, locale)
    }
}
