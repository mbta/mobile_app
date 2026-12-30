package com.mbta.tid.mbta_app.viewModel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import co.touchlab.skie.configuration.annotations.DefaultArgumentInterop
import com.mbta.tid.mbta_app.model.TripDetailsPageFilter
import com.mbta.tid.mbta_app.model.TripDetailsStopList
import com.mbta.tid.mbta_app.model.TripTransfers
import com.mbta.tid.mbta_app.model.Vehicle
import com.mbta.tid.mbta_app.model.response.AlertsStreamDataResponse
import com.mbta.tid.mbta_app.model.tripDetailsPage.TripData
import com.mbta.tid.mbta_app.repositories.ErrorKey
import com.mbta.tid.mbta_app.repositories.IErrorBannerStateRepository
import com.mbta.tid.mbta_app.repositories.ISentryRepository
import com.mbta.tid.mbta_app.repositories.ITripPredictionsRepository
import com.mbta.tid.mbta_app.repositories.ITripRepository
import com.mbta.tid.mbta_app.repositories.IVehicleRepository
import com.mbta.tid.mbta_app.routes.SheetRoutes
import com.mbta.tid.mbta_app.viewModel.composeStateHelpers.getGlobalData
import com.mbta.tid.mbta_app.viewModel.composeStateHelpers.getTripData
import com.mbta.tid.mbta_app.viewModel.composeStateHelpers.getTripDetailsStopList
import kotlin.jvm.JvmName
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow

public interface ITripDetailsViewModel {
    public val models: StateFlow<TripDetailsViewModel.State>
    public val mapUpdates: SharedFlow<TripDetailsViewModel.MapUpdate>

    public fun setActive(active: Boolean, wasSentToBackground: Boolean = false)

    public fun setAlerts(alerts: AlertsStreamDataResponse?)

    public fun setContext(context: TripDetailsViewModel.Context)

    public fun setFilters(filters: TripDetailsPageFilter?)
}

public class TripDetailsViewModel(
    private val errorBannerRepository: IErrorBannerStateRepository,
    private val sentryRepository: ISentryRepository,
    private val tripPredictionsRepository: ITripPredictionsRepository,
    private val tripRepository: ITripRepository,
    private val vehicleRepository: IVehicleRepository,
    private val coroutineDispatcher: CoroutineDispatcher = Dispatchers.IO,
) :
    MoleculeViewModel<TripDetailsViewModel.Event, TripDetailsViewModel.State>(),
    ITripDetailsViewModel {
    public sealed class Event {
        public data class SetActive(val active: Boolean, val wasSentToBackground: Boolean) : Event()
    }

    public data class State(
        val tripData: TripData? = null,
        val stopList: TripDetailsStopList? = null,
        val context: Context? = null,
        val awaitingPredictionsAfterBackground: Boolean = false,
    )

    public enum class Context {
        RouteStop,
        TripDetails,
    }

    public sealed class MapUpdate {
        public data class SelectedVehicle(val vehicle: Vehicle?) : MapUpdate()

        public data class TripStops(
            val tripStops: List<String>?,
            val transfers: TripTransfers? = null,
        ) : MapUpdate()
    }

    @set:JvmName("setAlertsState")
    private var alerts by mutableStateOf<AlertsStreamDataResponse?>(null)
    @set:JvmName("setContextState") private var context by mutableStateOf<Context?>(null)

    @set:JvmName("setFiltersState")
    private var filters by mutableStateOf<TripDetailsPageFilter?>(null)

    @Composable
    override fun runLogic(): State {
        var awaitingPredictionsAfterBackground: Boolean by remember { mutableStateOf(false) }
        var active: Boolean by remember { mutableStateOf(true) }
        val errorKey =
            ErrorKey(
                setOf(SheetRoutes.RouteStop::class, SheetRoutes.TripDetails::class),
                "TripDetailsViewModel",
            )
        val globalData = getGlobalData(errorKey, coroutineDispatcher = coroutineDispatcher)

        val tripData =
            getTripData(
                filters,
                active,
                context,
                { awaitingPredictionsAfterBackground = false },
                errorKey,
                coroutineDispatcher,
                errorBannerRepository,
                tripPredictionsRepository,
                tripRepository,
                vehicleRepository,
            )

        val stopList = getTripDetailsStopList(filters, tripData, alerts, globalData)

        EventSink(eventHandlingTimeout = 1.seconds, sentryRepository = sentryRepository) { event ->
            when (event) {
                is Event.SetActive -> {
                    active = event.active
                    if (event.wasSentToBackground) {
                        awaitingPredictionsAfterBackground = true
                    }
                }
            }
        }

        fun List<TripDetailsStopList.Entry>.parentStopIds() = map {
            it.stop.parentStationId ?: it.stop.id
        }

        val parentStopIds = remember(stopList) { stopList?.stops?.parentStopIds() }

        val tripId = filters?.tripId
        val transfers =
            remember(tripId, tripData, stopList) {
                val tripSchedules = tripData?.takeIf { it.trip?.id == tripId }?.tripSchedules
                if (tripId == null || tripSchedules == null) {
                    null
                } else {
                    TripTransfers(
                        tripId,
                        tripSchedules.transfers.orEmpty().map { it.trip.id },
                        stopList
                            ?.takeIf { it.trip.id == tripId }
                            ?.transfers
                            .orEmpty()
                            .flatMap { it.stops.parentStopIds() },
                    )
                }
            }

        LaunchedEffect(filters, tripData?.vehicle) {
            _mapUpdates.tryEmit(
                MapUpdate.SelectedVehicle(
                    tripData?.vehicle?.takeIf { it.id == filters?.vehicleId },
                ),
            )
        }

        LaunchedEffect(parentStopIds, transfers) {
            _mapUpdates.tryEmit(MapUpdate.TripStops(parentStopIds, transfers))
        }

        val state =
            remember(context, tripData, stopList, awaitingPredictionsAfterBackground) {
                State(
                    tripData,
                    stopList,
                    context,
                    context == Context.TripDetails && awaitingPredictionsAfterBackground,
                )
            }

        return state
    }

    override val models: StateFlow<State>
        get() = internalModels

    private val _mapUpdates = MutableSharedFlow<MapUpdate>(extraBufferCapacity = 1)
    public override val mapUpdates: SharedFlow<MapUpdate> = _mapUpdates.asSharedFlow()

    override fun setActive(active: Boolean, wasSentToBackground: Boolean): Unit =
        fireEvent(Event.SetActive(active, wasSentToBackground))

    override fun setAlerts(alerts: AlertsStreamDataResponse?): Unit {
        this.alerts = alerts
    }

    override fun setContext(context: Context): Unit {
        this.context = context
    }

    override fun setFilters(filters: TripDetailsPageFilter?): Unit {
        this.filters = filters
    }
}

public class MockTripDetailsViewModel
@DefaultArgumentInterop.Enabled
constructor(initialState: TripDetailsViewModel.State = TripDetailsViewModel.State()) :
    ITripDetailsViewModel {
    public var onSetActive: (Boolean, Boolean) -> Unit = { _, _ -> }
    public var onSetAlerts: (AlertsStreamDataResponse?) -> Unit = {}
    public var onSetContext: (TripDetailsViewModel.Context) -> Unit = {}
    public var onSetFilters: (TripDetailsPageFilter?) -> Unit = {}

    override val models: MutableStateFlow<TripDetailsViewModel.State> =
        MutableStateFlow(initialState)
    override val mapUpdates: MutableSharedFlow<TripDetailsViewModel.MapUpdate> = MutableSharedFlow()

    override fun setActive(active: Boolean, wasSentToBackground: Boolean): Unit =
        onSetActive(active, wasSentToBackground)

    override fun setAlerts(alerts: AlertsStreamDataResponse?): Unit = onSetAlerts(alerts)

    override fun setContext(context: TripDetailsViewModel.Context): Unit = onSetContext(context)

    override fun setFilters(filters: TripDetailsPageFilter?): Unit = onSetFilters(filters)
}
