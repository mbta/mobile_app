package com.mbta.tid.mbta_app.viewModel.composeStateHelpers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import com.mbta.tid.mbta_app.model.TripDetailsPageFilter
import com.mbta.tid.mbta_app.model.response.PredictionsStreamDataResponse
import com.mbta.tid.mbta_app.repositories.ErrorKey
import com.mbta.tid.mbta_app.repositories.IErrorBannerStateRepository
import com.mbta.tid.mbta_app.repositories.ITripPredictionsRepository
import org.koin.compose.koinInject

/**
 * Subscribes to predictions for each in-seat transfer trip. Each trip gets its own
 * [ITripPredictionsRepository] instance, since a repository can only hold one channel at a time.
 */
@Composable
internal fun subscribeToTransferPredictions(
    tripFilter: TripDetailsPageFilter?,
    transferTripIds: List<String>,
    errorKey: ErrorKey,
    active: Boolean,
    errorBannerRepository: IErrorBannerStateRepository = koinInject(),
): Map<String, PredictionsStreamDataResponse> {
    val result = mutableMapOf<String, PredictionsStreamDataResponse>()
    if (tripFilter == null) return result
    for (tripId in transferTripIds.distinct()) {
        key(tripId) {
            val tripPredictionsRepository: ITripPredictionsRepository = koinInject()
            DisposableEffect(tripPredictionsRepository) {
                onDispose { tripPredictionsRepository.disconnect() }
            }
            subscribeToTripPredictions(
                    tripFilter.copy(tripId = tripId),
                    errorKey.withSuffix("transfer.$tripId"),
                    active,
                    // Skip stale checks, they're handled by the main trip subscription
                    context = null,
                    errorBannerRepository = errorBannerRepository,
                    tripPredictionsRepository = tripPredictionsRepository,
                )
                ?.let { result[tripId] = it }
        }
    }
    return result
}
