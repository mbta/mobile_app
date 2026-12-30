package com.mbta.tid.mbta_app.viewModel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import co.touchlab.skie.configuration.annotations.DefaultArgumentInterop
import com.mbta.tid.mbta_app.map.ColorPalette
import com.mbta.tid.mbta_app.map.MapViewportState
import com.mbta.tid.mbta_app.map.RouteFeaturesBuilder
import com.mbta.tid.mbta_app.map.RouteSourceData
import com.mbta.tid.mbta_app.map.StopFeaturesBuilder
import com.mbta.tid.mbta_app.map.StopLayerGenerator
import com.mbta.tid.mbta_app.map.style.FeatureCollection
import com.mbta.tid.mbta_app.model.GlobalMapData
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.Stop
import com.mbta.tid.mbta_app.model.TripDetailsFilter
import com.mbta.tid.mbta_app.model.TripTransfers
import com.mbta.tid.mbta_app.model.Vehicle
import com.mbta.tid.mbta_app.model.response.AlertsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.ApiResult
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.response.MapFriendlyRouteResponse
import com.mbta.tid.mbta_app.model.response.StopMapResponse
import com.mbta.tid.mbta_app.repositories.ErrorKey
import com.mbta.tid.mbta_app.repositories.IErrorBannerStateRepository
import com.mbta.tid.mbta_app.repositories.IGlobalRepository
import com.mbta.tid.mbta_app.repositories.IRailRouteShapeRepository
import com.mbta.tid.mbta_app.repositories.ISentryRepository
import com.mbta.tid.mbta_app.repositories.ISettingsRepository
import com.mbta.tid.mbta_app.repositories.IStopRepository
import com.mbta.tid.mbta_app.repositories.ITripRepository
import com.mbta.tid.mbta_app.repositories.Settings
import com.mbta.tid.mbta_app.routes.SheetRoutes
import com.mbta.tid.mbta_app.utils.EasternTimeInstant
import com.mbta.tid.mbta_app.utils.IMapLayerManager
import com.mbta.tid.mbta_app.utils.ViewportManager
import com.mbta.tid.mbta_app.utils.timer
import com.mbta.tid.mbta_app.viewModel.MapViewModel.Event
import com.mbta.tid.mbta_app.viewModel.MapViewModel.Event.RecenterType
import com.mbta.tid.mbta_app.viewModel.composeStateHelpers.fetchApi
import io.ktor.util.reflect.instanceOf
import kotlin.reflect.KClass
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

public interface IMapViewModel {

    public val models: StateFlow<MapViewModel.State>

    public fun selectedStop(stop: Stop, routeStopFilter: RouteStopFilter?)

    public fun selectedTrip(
        routeStopFilter: RouteStopFilter?,
        stop: Stop?,
        tripFilter: TripDetailsFilter,
        vehicle: Vehicle?,
        follow: Boolean,
    )

    public fun navChanged(currentNavEntry: SheetRoutes?)

    public fun recenter(type: RecenterType = RecenterType.CurrentLocation)

    public fun alertsChanged(alerts: AlertsStreamDataResponse?)

    public fun vehiclesChanged(vehicles: List<Vehicle>)

    public fun colorPaletteChanged(isDarkMode: Boolean)

    public fun densityChanged(density: Float)

    public fun mapStyleLoaded()

    public fun layerManagerInitialized(layerManager: IMapLayerManager)

    public fun locationPermissionsChanged(hasPermission: Boolean)

    public fun setViewportManager(viewportManager: ViewportManager)

    public fun selectedVehicleUpdated(vehicle: Vehicle?, follow: Boolean)

    public fun tripStopsUpdated(tripStops: List<String>?, transfers: TripTransfers?)
}

public class MapViewModel(
    private val routeCardDataViewModel: IRouteCardDataViewModel,
    private val errorBannerRepository: IErrorBannerStateRepository,
    private val globalRepository: IGlobalRepository,
    private val railRouteShapeRepository: IRailRouteShapeRepository,
    private val sentryRepository: ISentryRepository,
    private val stopRepository: IStopRepository,
    private val tripRepository: ITripRepository,
    private val settingsRepository: ISettingsRepository,
    private val clock: Clock,
    private val defaultCoroutineDispatcher: CoroutineDispatcher,
    private val iOCoroutineDispatcher: CoroutineDispatcher,
) : MoleculeViewModel<Event, MapViewModel.State>(), IMapViewModel {

    private lateinit var viewportManager: ViewportManager

    public sealed interface Event {

        public enum class RecenterType {
            CurrentLocation,
            Trip,
        }

        public data class SelectedStop
        internal constructor(val stop: Stop, val routeStopFilter: RouteStopFilter?) : Event

        public data class SelectedTrip
        internal constructor(
            val stop: Stop?,
            val routeStopFilter: RouteStopFilter?,
            val tripFilter: TripDetailsFilter,
            val vehicle: Vehicle?,
            val follow: Boolean,
        ) : Event

        public data class NavChanged internal constructor(val currentNavEntry: SheetRoutes?) : Event

        public data class Recenter(val type: RecenterType) : Event

        public data object MapStyleLoaded : Event

        public data class LayerManagerInitialized
        internal constructor(val layerManager: IMapLayerManager) : Event

        public data class LocationPermissionsChanged(val hasPermission: Boolean) : Event

        public data class SelectedVehicleUpdated(val vehicle: Vehicle?, val follow: Boolean) : Event

        public data class TripStopsUpdated(
            val tripStops: List<String>?,
            val transfers: TripTransfers?,
        ) : Event
    }

    public data class State(
        public val layerState: LayerState,
        public val layersInitialized: Boolean,
    )

    public sealed class LayerState {

        internal abstract val stop: Stop?
        internal abstract val routeStopFilter: RouteStopFilter?

        public data object Overview : LayerState() {
            override val stop: Stop? = null
            override val routeStopFilter: RouteStopFilter? = null
        }

        public data class StopSelected(
            override val stop: Stop,
            override val routeStopFilter: RouteStopFilter?,
        ) : LayerState()

        public data class TripSelected
        internal constructor(
            override val stop: Stop?,
            override val routeStopFilter: RouteStopFilter?,
            internal val tripFilter: TripDetailsFilter,
            val vehicle: Vehicle?,
            val tripStops: List<String>?,
            val following: Boolean,
        ) : LayerState()
    }

    private var alerts by mutableStateOf<AlertsStreamDataResponse?>(null)
    private var vehiclesData by mutableStateOf<List<Vehicle>>(emptyList())
    private var density by mutableStateOf<Float?>(null)
    private var isDarkMode by mutableStateOf(false)

    @Composable
    override fun runLogic(): State {
        val alertCheckTimer by timer(updateInterval = 300.seconds, clock = clock)
        val globalData by globalRepository.state.collectAsState()
        var globalMapData by remember { mutableStateOf<GlobalMapData?>(null) }
        val routeCardData by routeCardDataViewModel.models.collectAsState()

        // Cached sources to display in overview mode
        var allRailRouteSourceData by remember { mutableStateOf<List<RouteSourceData>?>(null) }
        var allRailRouteShapes by remember { mutableStateOf<MapFriendlyRouteResponse?>(null) }
        var allStopSourceData by remember { mutableStateOf<FeatureCollection?>(null) }

        // The current route source & stop layer state to display
        var routeSourceData by remember { mutableStateOf<List<RouteSourceData>?>(null) }
        var routeShapes by remember {
            mutableStateOf<List<MapFriendlyRouteResponse.RouteWithSegmentedShapes>?>(null)
        }
        var stopLayerGeneratorState: StopLayerGenerator.State by remember {
            mutableStateOf(StopLayerGenerator.State.Default)
        }

        var previousNavEntry by remember { mutableStateOf<SheetRoutes?>(null) }
        var layerManager by remember { mutableStateOf<IMapLayerManager?>(null) }
        var layersInitialized by remember { mutableStateOf(false) }
        var layerState by remember { mutableStateOf<LayerState>(LayerState.Overview) }
        var state by remember { mutableStateOf(State(layerState, layersInitialized)) }
        val (stopId: String?, routeStopFilter: RouteStopFilter?) =
            layerState.stop?.id to layerState.routeStopFilter
        val tripId = (layerState as? LayerState.TripSelected)?.tripFilter?.tripId

        var inSeatTransfersEnabled by remember { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(tripId) {
            if (tripId != null) {
                inSeatTransfersEnabled =
                    settingsRepository.getSettings()[Settings.InSeatTransfers] == true
            }
        }

        var tripTransfers by remember { mutableStateOf<TripTransfers?>(null) }
        val selectedTripTransfers = tripTransfers?.takeIf {
            inSeatTransfersEnabled == true && it.tripId == tripId
        }
        val tripStops =
            (layerState as? LayerState.TripSelected)?.tripStops?.let { stops ->
                selectedTripTransfers?.let { stops + it.stopIds } ?: stops
            }

        val shapeTripIds: List<String>? =
            if (tripId == null) null
            else
                when (inSeatTransfersEnabled) {
                    null -> null
                    false -> listOf(tripId)
                    true -> selectedTripTransfers?.let { listOf(tripId) + it.transferTripIds }
                }

        LaunchedEffect(null) { globalRepository.getGlobalData() }
        LaunchedEffect(null) { fetchRailRouteShapes { allRailRouteShapes = it } }
        LaunchedEffect(alertCheckTimer, globalData, alerts) {
            globalMapData = globalMapData(EasternTimeInstant.now(clock), globalData, alerts)
        }
        LaunchedEffect(allRailRouteShapes, globalData, globalMapData) {
            allRailRouteSourceData = routeLineData(globalData, globalMapData, allRailRouteShapes)
            allStopSourceData = stopSourceData(globalMapData, allRailRouteSourceData)
        }

        LaunchedEffect(allStopSourceData, layerManager) {
            allStopSourceData?.let { layerManager?.updateStopSourceData(it) }
        }

        LaunchedEffect(allRailRouteSourceData, allStopSourceData, layerState) {
            if (layerState is LayerState.Overview) {
                routeSourceData = allRailRouteSourceData
                routeShapes = allRailRouteShapes?.routesWithSegmentedShapes
                stopLayerGeneratorState = StopLayerGenerator.State.Default
            }
        }

        EventSink(eventHandlingTimeout = 10.seconds, sentryRepository = sentryRepository) { event ->
            when (event) {
                is Event.NavChanged -> {
                    layerState =
                        handleNavChange(
                            layerState,
                            event.currentNavEntry,
                            previousNavEntry,
                            globalData,
                            density,
                        )
                    previousNavEntry = event.currentNavEntry
                }
                is Event.Recenter -> {
                    when (layerState) {
                        is LayerState.Overview,
                        is LayerState.StopSelected -> {
                            followPuck()
                        }
                        is LayerState.TripSelected -> {
                            when (event.type) {
                                RecenterType.CurrentLocation -> followPuck()
                                RecenterType.Trip -> {
                                    val currentState = layerState as LayerState.TripSelected
                                    handleViewportCentering(
                                        currentState,
                                        density,
                                        isTripDetails = previousNavEntry is SheetRoutes.TripDetails,
                                    )
                                }
                            }
                        }
                    }
                }
                is Event.SelectedStop -> {
                    viewportManager.saveNearbyTransitViewport()
                    val newState = LayerState.StopSelected(event.stop, event.routeStopFilter)
                    handleViewportCentering(newState, density)
                    layerState = newState
                }
                is Event.SelectedTrip -> {
                    val currentState = (layerState as? LayerState.TripSelected)
                    val newState =
                        LayerState.TripSelected(
                            event.stop,
                            event.routeStopFilter,
                            event.tripFilter,
                            event.vehicle,
                            currentState?.tripStops,
                            event.follow,
                        )
                    if (currentState?.vehicle?.id != newState.vehicle?.id || event.follow) {
                        handleViewportCentering(newState, density)
                    }
                    layerState = newState
                }
                is Event.MapStyleLoaded -> {
                    layerManager?.run {
                        layersInitialized = false
                        val state = stopLayerGeneratorState
                        val globalResponse = globalData ?: return@run
                        val colorPalette = if (isDarkMode) ColorPalette.dark else ColorPalette.light
                        routeShapes?.let { addLayers(it, state, globalResponse, colorPalette) }
                            ?: allRailRouteShapes?.let {
                                addLayers(it, state, globalResponse, colorPalette)
                            }
                            ?: return@run
                        resetPuckPosition()
                        layersInitialized = true
                    }
                }
                is Event.LayerManagerInitialized -> {
                    layerManager = event.layerManager
                }
                is Event.LocationPermissionsChanged -> {
                    if (event.hasPermission && viewportManager.isDefault()) {
                        followPuck(instantly = true)
                        layerManager?.run { resetPuckPosition() }
                    }
                }
                is Event.SelectedVehicleUpdated -> {
                    val currentState = (layerState as? LayerState.TripSelected)
                    currentState?.let {
                        val newState =
                            LayerState.TripSelected(
                                it.stop,
                                it.routeStopFilter,
                                it.tripFilter,
                                event.vehicle,
                                it.tripStops,
                                event.follow,
                            )
                        if (it.vehicle?.id != newState.vehicle?.id || event.follow) {
                            handleViewportCentering(newState, density)
                        }
                        layerState = newState
                    }
                }
                is Event.TripStopsUpdated -> {
                    tripTransfers = event.transfers
                    val currentState = (layerState as? LayerState.TripSelected)
                    currentState?.let {
                        val newState =
                            LayerState.TripSelected(
                                it.stop,
                                it.routeStopFilter,
                                it.tripFilter,
                                it.vehicle,
                                event.tripStops,
                                it.following,
                            )
                        layerState = newState
                    }
                }
            }
        }

        var stopMapData: StopMapResponse? by remember { mutableStateOf(null) }
        LaunchedEffect(stopId) {
            stopMapData = if (stopId != null) getStopMapData(stopId = stopId) else null
        }

        var tripShapes: List<MapFriendlyRouteResponse.RouteWithSegmentedShapes>? by remember {
            mutableStateOf(null)
        }
        LaunchedEffect(shapeTripIds) {
            tripShapes =
                if (shapeTripIds != null) {
                    withContext(iOCoroutineDispatcher) {
                        when (val data = tripRepository.getTripShape(shapeTripIds)) {
                            is ApiResult.Ok -> data.data.routesWithSegmentedShapes
                            is ApiResult.Error -> null
                        }
                    }
                } else {
                    null
                }
        }

        LaunchedEffect(
            stopId,
            stopMapData,
            routeStopFilter,
            tripId,
            tripShapes,
            allRailRouteShapes,
            globalData,
            globalMapData,
            routeCardData.data,
        ) {
            if (tripId != null) {
                val tripShapes = tripShapes
                val resolvedGlobal = globalData
                if (tripShapes != null && resolvedGlobal != null) {
                    routeSourceData =
                        RouteFeaturesBuilder.generateRouteSources(
                            tripShapes,
                            resolvedGlobal,
                            globalMapData,
                        )
                    routeShapes = tripShapes
                    stopLayerGeneratorState =
                        StopLayerGenerator.State.TripDetails(stopId, routeStopFilter, tripStops)
                }
            } else if (stopId != null) {
                val featuresToDisplayForStop =
                    featuresToDisplayForStop(
                        globalResponse = globalData,
                        railRouteShapes = allRailRouteShapes,
                        stopId = stopId,
                        stopMapData = stopMapData,
                        routeStopFilter = routeStopFilter,
                        globalMapData = globalMapData,
                        routeCardData = routeCardData.data,
                    )
                featuresToDisplayForStop?.let {
                    routeSourceData = it.first
                    routeShapes = it.second
                    stopLayerGeneratorState = it.third
                }
            }
        }

        LaunchedEffect(
            globalData,
            routeSourceData,
            routeShapes,
            stopLayerGeneratorState,
            isDarkMode,
            layerManager,
        ) {
            updateMapDisplay(
                globalData,
                routeSourceData,
                routeShapes,
                stopLayerGeneratorState,
                isDarkMode,
                layerManager,
            )
        }

        LaunchedEffect(layerState, layersInitialized) {
            state = State(layerState, layersInitialized)
        }

        return state
    }

    override val models: StateFlow<State>
        get() = internalModels

    override fun selectedStop(stop: Stop, routeStopFilter: RouteStopFilter?): Unit =
        fireEvent(Event.SelectedStop(stop, routeStopFilter))

    override fun selectedTrip(
        routeStopFilter: RouteStopFilter?,
        stop: Stop?,
        tripFilter: TripDetailsFilter,
        vehicle: Vehicle?,
        follow: Boolean,
    ): Unit = fireEvent(Event.SelectedTrip(stop, routeStopFilter, tripFilter, vehicle, follow))

    override fun navChanged(currentNavEntry: SheetRoutes?): Unit =
        fireEvent(Event.NavChanged(currentNavEntry))

    override fun recenter(type: RecenterType): Unit = fireEvent(Event.Recenter(type))

    override fun alertsChanged(alerts: AlertsStreamDataResponse?) {
        this.alerts = alerts
    }

    override fun vehiclesChanged(vehicles: List<Vehicle>) {
        this.vehiclesData = vehicles
    }

    override fun colorPaletteChanged(isDarkMode: Boolean) {
        this.isDarkMode = isDarkMode
    }

    override fun densityChanged(density: Float) {
        this.density = density
    }

    override fun mapStyleLoaded(): Unit = fireEvent(Event.MapStyleLoaded)

    override fun layerManagerInitialized(layerManager: IMapLayerManager): Unit =
        fireEvent(Event.LayerManagerInitialized(layerManager))

    override fun locationPermissionsChanged(hasPermission: Boolean): Unit =
        fireEvent(Event.LocationPermissionsChanged(hasPermission))

    override fun setViewportManager(viewportManager: ViewportManager) {
        this.viewportManager = viewportManager
    }

    override fun selectedVehicleUpdated(vehicle: Vehicle?, follow: Boolean) {
        fireEvent(Event.SelectedVehicleUpdated(vehicle, follow))
    }

    override fun tripStopsUpdated(tripStops: List<String>?, transfers: TripTransfers?) {
        fireEvent(Event.TripStopsUpdated(tripStops, transfers))
    }

    private fun handleNavChange(
        currentState: LayerState,
        newNavEntry: SheetRoutes?,
        previousNavEntry: SheetRoutes?,
        globalResponse: GlobalResponse?,
        density: Float?,
    ): LayerState {
        val currentNavEntryStopOverview =
            when (newNavEntry) {
                is SheetRoutes.StopOverview -> newNavEntry
                else -> null
            }
        val currentNavEntryRouteStop =
            when (newNavEntry) {
                is SheetRoutes.RouteStop -> newNavEntry
                else -> null
            }
        val currentNavEntryTripDetails =
            when (newNavEntry) {
                is SheetRoutes.TripDetails -> newNavEntry
                else -> null
            }
        val stop =
            globalResponse?.getStop(
                currentNavEntryStopOverview?.stopId
                    ?: currentNavEntryRouteStop?.stopId
                    ?: currentNavEntryTripDetails?.filter?.stopId,
            )
        val routePickerOrDetails =
            newNavEntry is SheetRoutes.RoutePicker || newNavEntry is SheetRoutes.RouteDetails
        val newState =
            if (routePickerOrDetails && currentState is LayerState.TripSelected) {
                currentState.stop?.let { LayerState.StopSelected(it, currentState.routeStopFilter) }
                    ?: LayerState.Overview
            } else if (currentNavEntryTripDetails != null) {
                val vehicle =
                    currentNavEntryTripDetails.filter.vehicleId?.let { vehicleId ->
                        vehiclesData.firstOrNull { it.id == vehicleId }
                    }
                LayerState.TripSelected(
                    stop,
                    currentNavEntryTripDetails.filter.routeStopFilter,
                    currentNavEntryTripDetails.filter.tripDetailsFilter,
                    vehicle,
                    tripStops = null,
                    true,
                )
            } else if (currentNavEntryRouteStop != null && stop != null) {
                val tripFilter = currentNavEntryRouteStop.tripFilter
                if (tripFilter != null) {
                    val vehicle =
                        tripFilter.vehicleId?.let { vehicleId ->
                            vehiclesData.firstOrNull { it.id == vehicleId }
                        }
                    LayerState.TripSelected(
                        stop,
                        currentNavEntryRouteStop.routeStopFilter,
                        tripFilter,
                        vehicle,
                        tripStops = null,
                        false,
                    )
                } else {
                    LayerState.StopSelected(stop, currentNavEntryRouteStop.routeStopFilter)
                }
            } else if (currentNavEntryStopOverview != null && stop != null) {
                LayerState.StopSelected(stop, null)
            } else {
                LayerState.Overview
            }
        // If we're already in this state, there's no need to perform these actions again,
        // except if we're transitioning from trip to stop overview or route stop, then the state
        // will be the same but we still need to recenter
        val isNavigatingTripToStop =
            (currentNavEntryStopOverview != null || currentNavEntryRouteStop != null) &&
                previousNavEntry is SheetRoutes.TripDetails
        if (newState == currentState && !isNavigatingTripToStop) return currentState
        handleViewportRestoration(newNavEntry, previousNavEntry)
        handleViewportCentering(newState, density)

        return newState
    }

    private fun handleViewportCentering(
        layerState: LayerState,
        density: Float?,
        isTripDetails: Boolean = false,
    ) {
        CoroutineScope(defaultCoroutineDispatcher).launch {
            when (layerState) {
                LayerState.Overview -> {}
                is LayerState.StopSelected -> {
                    viewportManager.applyState(
                        MapViewportState.StopCenter(layerState.stop.position),
                    )
                }
                is LayerState.TripSelected -> {
                    // there is no vehicle associated with the trip, so just center on the stop
                    // if there is one
                    if (layerState.tripFilter.vehicleId == null) {
                        layerState.stop?.let {
                            viewportManager.applyState(MapViewportState.StopCenter(it.position))
                        }
                    } else {
                        val isFollowing = layerState.following || isTripDetails
                        val targetSequence = layerState.tripFilter.stopSequence
                        val vehicleSequence = layerState.vehicle?.currentStopSequence
                        val hasPassedTarget =
                            targetSequence != null &&
                                vehicleSequence != null &&
                                layerState.vehicle.tripId == layerState.tripFilter.tripId &&
                                vehicleSequence > targetSequence
                        val stop = layerState.stop.takeUnless { isFollowing && hasPassedTarget }
                        // if there is a vehicle id associated with the trip but there
                        // isn't a vehicle yet, wait for one to load before centering
                        layerState.vehicle?.let {
                            viewportManager.applyState(
                                MapViewportState.VehicleOverview(
                                    it.position,
                                    stop?.position,
                                    density,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun routeMatches(
        navEntry: SheetRoutes?,
        matchRoutes: List<KClass<out SheetRoutes>>,
    ): Boolean = matchRoutes.any { navEntry?.instanceOf(it) ?: false }

    private val entrypoints: List<KClass<out SheetRoutes>> =
        listOf(SheetRoutes.NearbyTransit::class, SheetRoutes.Favorites::class)

    private val deepRoutes: List<KClass<out SheetRoutes>> =
        listOf(
            SheetRoutes.StopOverview::class,
            SheetRoutes.RouteStop::class,
            SheetRoutes.TripDetails::class,
        )

    private fun handleViewportRestoration(
        currentNavEntry: SheetRoutes?,
        previousNavEntry: SheetRoutes?,
    ) {
        CoroutineScope(defaultCoroutineDispatcher).launch {
            if (
                routeMatches(previousNavEntry, entrypoints) &&
                    routeMatches(currentNavEntry, deepRoutes)
            ) {
                viewportManager.saveNearbyTransitViewport()
            } else if (
                routeMatches(previousNavEntry, deepRoutes) &&
                    routeMatches(currentNavEntry, entrypoints)
            ) {
                viewportManager.restoreNearbyTransitViewport()
            }
        }
    }

    private fun followPuck(instantly: Boolean = false) {
        CoroutineScope(defaultCoroutineDispatcher).launch {
            viewportManager.applyState(MapViewportState.FollowingPuck, instantly)
        }
    }

    /**
     * Get the features that should be displayed on the map for the selected stop. Returns null if
     * missing key data, and therefore nothing to show for the stop.
     */
    private suspend fun featuresToDisplayForStop(
        globalResponse: GlobalResponse?,
        railRouteShapes: MapFriendlyRouteResponse?,
        stopId: String,
        stopMapData: StopMapResponse?,
        routeStopFilter: RouteStopFilter?,
        globalMapData: GlobalMapData?,
        routeCardData: List<RouteCardData>?,
    ): Triple<
        List<RouteSourceData>,
        List<MapFriendlyRouteResponse.RouteWithSegmentedShapes>,
        StopLayerGenerator.State,
    >? {
        if (
            globalResponse == null ||
                railRouteShapes == null ||
                globalMapData == null ||
                stopMapData == null
        )
            return null

        val filteredRouteShapes =
            if (routeStopFilter != null) {
                RouteFeaturesBuilder.filteredRouteShapesForStop(
                    stopMapData,
                    routeStopFilter,
                    routeCardData,
                )
            } else {
                RouteFeaturesBuilder.forRailAtStop(
                    stopMapData.routeShapes,
                    railRouteShapes.routesWithSegmentedShapes,
                    globalResponse,
                )
            }
        val filteredRouteSourceData =
            RouteFeaturesBuilder.generateRouteSources(
                filteredRouteShapes,
                globalResponse,
                globalMapData,
            )
        val mapDisplayState =
            if (routeStopFilter != null)
                StopLayerGenerator.State.TripDetails(stopId, routeStopFilter, null)
            else StopLayerGenerator.State.StopOverview(stopId)

        return Triple(filteredRouteSourceData, filteredRouteShapes, mapDisplayState)
    }

    /** Set the map's sources and layers based on the given data */
    private suspend fun updateMapDisplay(
        globalResponse: GlobalResponse?,
        routeSourceData: List<RouteSourceData>?,
        routeShapes: List<MapFriendlyRouteResponse.RouteWithSegmentedShapes>?,
        stopLayerGeneratorState: StopLayerGenerator.State,
        isDarkMode: Boolean?,
        layerManager: IMapLayerManager?,
    ) {
        if (globalResponse == null || routeSourceData == null || routeShapes == null) return

        layerManager?.updateRouteSourceData(routeSourceData)
        layerManager?.addLayers(
            routeShapes,
            stopLayerGeneratorState,
            globalResponse,
            if (isDarkMode == true) ColorPalette.dark else ColorPalette.light,
        )
    }

    private suspend fun stopSourceData(
        globalMapData: GlobalMapData?,
        railRouteSourceData: List<RouteSourceData>?,
    ) =
        withContext(defaultCoroutineDispatcher) {
            StopFeaturesBuilder.buildCollection(globalMapData, railRouteSourceData.orEmpty())
        }

    private suspend fun globalMapData(
        now: EasternTimeInstant,
        globalResponse: GlobalResponse?,
        alertsData: AlertsStreamDataResponse?,
    ): GlobalMapData? =
        withContext(defaultCoroutineDispatcher) {
            globalResponse?.let { GlobalMapData(it, alertsData, now) }
        }

    private suspend fun getStopMapData(stopId: String): StopMapResponse? =
        withContext(iOCoroutineDispatcher) {
            when (val data = stopRepository.getStopMapData(stopId)) {
                is ApiResult.Ok -> data.data
                is ApiResult.Error -> null
            }
        }

    private suspend fun routeLineData(
        globalResponse: GlobalResponse?,
        globalMapData: GlobalMapData?,
        railRouteShapes: MapFriendlyRouteResponse?,
    ): List<RouteSourceData>? {
        if (globalResponse == null || railRouteShapes == null) return null
        return RouteFeaturesBuilder.generateRouteSources(
            railRouteShapes.routesWithSegmentedShapes,
            globalResponse,
            globalMapData,
            defaultCoroutineDispatcher,
        )
    }

    private fun fetchRailRouteShapes(onSuccess: (MapFriendlyRouteResponse) -> Unit) {
        CoroutineScope(iOCoroutineDispatcher).launch {
            val errorKey = ErrorKey(setOf(), "MapViewModel.fetchRailRouteShapes")
            fetchApi(
                errorBannerRepo = errorBannerRepository,
                errorKey = errorKey,
                getData = { railRouteShapeRepository.getRailRouteShapes() },
                onSuccess = onSuccess,
                onRefreshAfterError = { fetchRailRouteShapes(onSuccess) },
            )
        }
    }
}

public class MockMapViewModel
@DefaultArgumentInterop.Enabled
constructor(
    initialState: MapViewModel.State = MapViewModel.State(MapViewModel.LayerState.Overview, false),
) : IMapViewModel {

    public var onSelectedStop: (Stop, RouteStopFilter?) -> Unit = { _, _ -> }
    public var onSelectedTrip:
        (RouteStopFilter?, Stop?, TripDetailsFilter, Vehicle?, Boolean) -> Unit =
        { _, _, _, _, _ ->
        }
    public var onNavChanged: (SheetRoutes?) -> Unit = {}
    public var onRecenter: (RecenterType) -> Unit = {}
    public var onAlertsChanged: (AlertsStreamDataResponse?) -> Unit = {}
    public var onVehiclesChanged: (List<Vehicle>) -> Unit = {}
    public var onColorPaletteChanged: (Boolean) -> Unit = {}
    public var onDensityChanged: (Float) -> Unit = {}
    public var onMapStyleLoaded: () -> Unit = {}
    public var onLayerManagerInitialized: (IMapLayerManager) -> Unit = {}
    public var onLocationPermissionsChanged: (Boolean) -> Unit = {}
    public var onSetViewportManager: (ViewportManager) -> Unit = {}
    public var onSelectedVehicleUpdated: (Vehicle?, Boolean) -> Unit = { _, _ -> }
    public var onTripStopsUpdated: (List<String>?, TripTransfers?) -> Unit = { _, _ -> }

    override val models: MutableStateFlow<MapViewModel.State> = MutableStateFlow(initialState)

    override fun selectedStop(stop: Stop, routeStopFilter: RouteStopFilter?): Unit =
        onSelectedStop(stop, routeStopFilter)

    override fun selectedTrip(
        routeStopFilter: RouteStopFilter?,
        stop: Stop?,
        tripFilter: TripDetailsFilter,
        vehicle: Vehicle?,
        follow: Boolean,
    ): Unit = onSelectedTrip(routeStopFilter, stop, tripFilter, vehicle, follow)

    override fun navChanged(currentNavEntry: SheetRoutes?): Unit = onNavChanged(currentNavEntry)

    override fun recenter(type: RecenterType): Unit = onRecenter(type)

    override fun alertsChanged(alerts: AlertsStreamDataResponse?): Unit = onAlertsChanged(alerts)

    override fun vehiclesChanged(vehicles: List<Vehicle>): Unit = onVehiclesChanged(vehicles)

    override fun colorPaletteChanged(isDarkMode: Boolean): Unit = onColorPaletteChanged(isDarkMode)

    override fun densityChanged(density: Float): Unit = onDensityChanged(density)

    override fun mapStyleLoaded(): Unit = onMapStyleLoaded()

    override fun layerManagerInitialized(layerManager: IMapLayerManager): Unit =
        onLayerManagerInitialized(layerManager)

    override fun locationPermissionsChanged(hasPermission: Boolean): Unit =
        onLocationPermissionsChanged(hasPermission)

    override fun setViewportManager(viewportManager: ViewportManager): Unit =
        onSetViewportManager(viewportManager)

    override fun selectedVehicleUpdated(vehicle: Vehicle?, follow: Boolean) {
        onSelectedVehicleUpdated(vehicle, follow)
    }

    override fun tripStopsUpdated(tripStops: List<String>?, transfers: TripTransfers?) {
        onTripStopsUpdated(tripStops, transfers)
    }
}
