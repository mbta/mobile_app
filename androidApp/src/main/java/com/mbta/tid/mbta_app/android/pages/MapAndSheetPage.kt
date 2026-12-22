package com.mbta.tid.mbta_app.android.pages

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.mbta.tid.mbta_app.analytics.Analytics
import com.mbta.tid.mbta_app.analytics.AnalyticsScreen
import com.mbta.tid.mbta_app.android.EntrypointSaver
import com.mbta.tid.mbta_app.android.ModalRoutes
import com.mbta.tid.mbta_app.android.R
import com.mbta.tid.mbta_app.android.alertDetails.AlertDetailsPage
import com.mbta.tid.mbta_app.android.component.BarAndToastScaffold
import com.mbta.tid.mbta_app.android.component.DragHandle
import com.mbta.tid.mbta_app.android.component.ErrorBanner
import com.mbta.tid.mbta_app.android.component.LocationAuthButton
import com.mbta.tid.mbta_app.android.component.SheetHeader
import com.mbta.tid.mbta_app.android.component.routeCard.RouteCardList
import com.mbta.tid.mbta_app.android.component.sheet.BottomSheetScaffold
import com.mbta.tid.mbta_app.android.component.sheet.BottomSheetScaffoldState
import com.mbta.tid.mbta_app.android.component.sheet.SheetValue
import com.mbta.tid.mbta_app.android.fromNavBackStackEntry
import com.mbta.tid.mbta_app.android.location.IViewportProvider
import com.mbta.tid.mbta_app.android.location.LocationDataManager
import com.mbta.tid.mbta_app.android.map.HomeMapView
import com.mbta.tid.mbta_app.android.map.IMapboxConfigManager
import com.mbta.tid.mbta_app.android.modalRoute
import com.mbta.tid.mbta_app.android.nearbyTransit.NearbyTransitTabViewModel
import com.mbta.tid.mbta_app.android.routeDetails.RouteDetailsView
import com.mbta.tid.mbta_app.android.routePicker.RoutePickerView
import com.mbta.tid.mbta_app.android.routePicker.backgroundColor
import com.mbta.tid.mbta_app.android.search.SearchBarOverlay
import com.mbta.tid.mbta_app.android.state.getGlobalData
import com.mbta.tid.mbta_app.android.state.subscribeToVehicles
import com.mbta.tid.mbta_app.android.typeMap
import com.mbta.tid.mbta_app.android.util.IsLoadingSheetContents
import com.mbta.tid.mbta_app.android.util.SettingsCache
import com.mbta.tid.mbta_app.android.util.currentRoute
import com.mbta.tid.mbta_app.android.util.currentRouteAs
import com.mbta.tid.mbta_app.android.util.fromHex
import com.mbta.tid.mbta_app.android.util.navigateFrom
import com.mbta.tid.mbta_app.android.util.plus
import com.mbta.tid.mbta_app.android.util.rememberPrevious
import com.mbta.tid.mbta_app.android.util.selectedStopId
import com.mbta.tid.mbta_app.android.util.stateJsonSaver
import com.mbta.tid.mbta_app.android.util.timer
import com.mbta.tid.mbta_app.history.VisitHistory
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.RouteStopDirection
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.RouteStopPageFilters
import com.mbta.tid.mbta_app.model.StopOverviewPageFilters
import com.mbta.tid.mbta_app.model.TripDetailsFilter
import com.mbta.tid.mbta_app.model.TripDetailsPageFilter
import com.mbta.tid.mbta_app.model.Vehicle
import com.mbta.tid.mbta_app.model.response.AlertsStreamDataResponse
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.routeDetailsPage.RouteDetailsContext
import com.mbta.tid.mbta_app.repositories.ErrorKey
import com.mbta.tid.mbta_app.repositories.Settings
import com.mbta.tid.mbta_app.routes.DeepLinkState
import com.mbta.tid.mbta_app.routes.SheetRoutes
import com.mbta.tid.mbta_app.usecases.EditFavoritesContext
import com.mbta.tid.mbta_app.usecases.VisitHistoryUsecase
import com.mbta.tid.mbta_app.utils.NavigationCallbacks
import com.mbta.tid.mbta_app.viewModel.IErrorBannerViewModel
import com.mbta.tid.mbta_app.viewModel.IFavoritesViewModel
import com.mbta.tid.mbta_app.viewModel.IMapViewModel
import com.mbta.tid.mbta_app.viewModel.INearbyViewModel
import com.mbta.tid.mbta_app.viewModel.IRouteCardDataViewModel
import com.mbta.tid.mbta_app.viewModel.IStopCentricViewModel
import com.mbta.tid.mbta_app.viewModel.IToastViewModel
import com.mbta.tid.mbta_app.viewModel.ITripDetailsViewModel
import com.mbta.tid.mbta_app.viewModel.ToastViewModel
import com.mbta.tid.mbta_app.viewModel.TripDetailsViewModel
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.maplibre.spatialk.geojson.Position

@OptIn(ExperimentalMaterial3Api::class)
data class NearbyTransit(
    val alertData: AlertsStreamDataResponse?,
    val globalResponse: GlobalResponse?,
    val lastLoadedLocationState: MutableState<Position?>,
    val isTargetingState: MutableState<Boolean>,
    val scaffoldState: BottomSheetScaffoldState,
    val locationDataManager: LocationDataManager,
    val viewportProvider: IViewportProvider,
) {
    var lastLoadedLocation by this.lastLoadedLocationState
    var isTargeting by this.isTargetingState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapAndSheetPage(
    modifier: Modifier = Modifier,
    nearbyTransit: NearbyTransit,
    deepLinkStateFlow: StateFlow<DeepLinkState?>,
    deepLinkCallback: () -> Unit,
    sheetNavEntrypoint: SheetRoutes.Entrypoint?,
    navBarVisible: Boolean,
    showNavBar: () -> Unit,
    hideNavBar: () -> Unit,
    bottomBar: @Composable () -> Unit,
    mapViewModel: IMapViewModel = koinInject(),
    errorBannerViewModel: IErrorBannerViewModel = koinInject(),
    visitHistoryUsecase: VisitHistoryUsecase = koinInject(),
    clock: Clock = koinInject(),
    favoritesViewModel: IFavoritesViewModel = koinInject(),
    nearbyViewModel: INearbyViewModel = koinInject(),
    routeCardDataViewModel: IRouteCardDataViewModel = koinInject(),
    stopCentricViewModel: IStopCentricViewModel = koinInject(),
    toastViewModel: IToastViewModel = koinInject(),
    tripDetailsViewModel: ITripDetailsViewModel = koinInject(),
    mapboxConfigManager: IMapboxConfigManager = koinInject(),
) {
    val nearbyTabViewModel: NearbyTransitTabViewModel = viewModel()

    val coroutineScope = rememberCoroutineScope()
    val navController = rememberNavController()
    val hideMaps = SettingsCache.get(Settings.HideMaps)

    val currentNavBackStackEntry by
        navController.currentBackStackEntryFlow.collectAsStateWithLifecycle(initialValue = null)

    val currentNavEntry = currentNavBackStackEntry?.let { SheetRoutes.fromNavBackStackEntry(it) }
    val previousNavEntry: SheetRoutes? = rememberPrevious(currentNavEntry)
    var lastEntrypointNav: SheetRoutes.Entrypoint? by
        rememberSaveable(stateSaver = SheetRoutes.EntrypointSaver) { mutableStateOf(null) }

    val navControllerInitialized = currentNavBackStackEntry != null

    val modalSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var currentModalRoute by
        rememberSaveable(saver = stateJsonSaver()) { mutableStateOf<ModalRoutes?>(null) }
    var currentModalCallback by remember { mutableStateOf<(() -> Unit)?>(null) }

    val activity = LocalActivity.current
    val density = LocalDensity.current

    val now by timer(updateInterval = 5.seconds)

    val routeCardDataState by routeCardDataViewModel.models.collectAsStateWithLifecycle()
    val tileScrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    fun updateStopPageFilters(filters: RouteStopPageFilters) {
        nearbyTabViewModel.setRouteStopFilters(
            currentNavEntry,
            filters,
            { navController.popBackStack() },
            { navController.navigate(it) },
        )
    }

    fun updateRouteStopFilter(stopId: String, stopFilter: RouteStopFilter?) {
        nearbyTabViewModel.setRouteStopFilter(
            currentNavEntry,
            stopId,
            stopFilter,
            { navController.popBackStack() },
            { navController.navigate(it) },
        )
    }

    fun updateTripFilter(stopId: String, tripFilter: TripDetailsFilter?) {
        nearbyTabViewModel.setTripFilter(
            currentNavEntry,
            stopId,
            tripFilter,
            { navController.popBackStack() },
            { navController.navigate(it) },
        )
    }

    fun navigateToEntrypoint(entrypoint: SheetRoutes.Entrypoint) {
        // Before the graph is attached, NavHost uses the entrypoint as its start destination.
        if (navController.currentBackStackEntry == null) return
        navController.navigate(entrypoint) { popUpTo(entrypoint) }
        lastEntrypointNav = entrypoint
    }

    fun openModalWithCloseCallback(modal: ModalRoutes, onClose: () -> Unit) {
        currentModalRoute = modal
        currentModalCallback = onClose
        // modalSheetState.show() is implied by the `if (currentModal != null)`
    }

    val analytics: Analytics = koinInject()

    fun openModal(modal: ModalRoutes) {
        openModalWithCloseCallback(modal, {})
        if (modal is ModalRoutes.AlertDetails) {
            analytics.tappedAlertDetails(
                routeId = modal.lineId ?: modal.routeIds?.firstOrNull(),
                stopId = modal.stopId ?: "",
                alertId = modal.alertId,
            )
        }
    }

    fun closeModal() {
        scope
            .launch {
                currentModalCallback?.invoke()
                modalSheetState.hide()
            }
            .invokeOnCompletion {
                currentModalRoute = null
                currentModalCallback = null
            }
    }

    val routeStopFilters =
        when (currentNavEntry) {
            is SheetRoutes.RouteStop ->
                RouteStopPageFilters(
                    currentNavEntry.stopId,
                    currentNavEntry.routeStopFilter,
                    currentNavEntry.tripFilter,
                    currentNavEntry.predictionsNotYetAvailable,
                )
            is SheetRoutes.TripDetails ->
                RouteStopPageFilters(
                    currentNavEntry.filter.stopId,
                    currentNavEntry.filter.routeStopFilter,
                    currentNavEntry.filter.tripDetailsFilter,
                )
            else -> null
        }

    val mapUpdate by tripDetailsViewModel.mapUpdates.collectAsStateWithLifecycle(null)
    LaunchedEffect(mapUpdate) {
        when (val update = mapUpdate) {
            is TripDetailsViewModel.MapUpdate.SelectedVehicle -> {
                val follow =
                    currentNavEntry is SheetRoutes.TripDetails &&
                        nearbyTransit.viewportProvider.isVehicleOverview
                routeStopFilters?.tripFilter?.let {
                    mapViewModel.selectedVehicleUpdated(update.vehicle, follow)
                }
            }
            is TripDetailsViewModel.MapUpdate.TripStops ->
                mapViewModel.tripStopsUpdated(update.tripStops)
            else -> {}
        }
    }

    val deepLinkState by deepLinkStateFlow.collectAsStateWithLifecycle()
    LaunchedEffect(deepLinkState, navControllerInitialized) {
        val state = deepLinkState
        if (!navControllerInitialized || state == null || state == DeepLinkState.None)
            return@LaunchedEffect
        sheetNavEntrypoint?.let { navigateToEntrypoint(it) }
        when (state) {
            is DeepLinkState.Alert -> {
                state.stopId?.let {
                    navController.navigate(SheetRoutes.StopOverview(it))
                }
                openModal(state.modalRoute)
            }
            is DeepLinkState.Stop -> {
                navController.navigate(state.sheetRoute)
            }
        }
        deepLinkCallback()
    }

    LaunchedEffect(currentNavEntry) {
        val (previousStopId, previousFilter) =
            when (previousNavEntry) {
                is SheetRoutes.RouteStop ->
                    Pair(previousNavEntry.stopId, previousNavEntry.routeStopFilter)
                is SheetRoutes.StopOverview -> Pair(previousNavEntry.stopId, null)
                else -> Pair(null, null)
            }
        val (currentStopId, currentFilter) =
            when (currentNavEntry) {
                is SheetRoutes.RouteStop ->
                    Pair(currentNavEntry.stopId, currentNavEntry.routeStopFilter)
                is SheetRoutes.StopOverview -> Pair(currentNavEntry.stopId, null)
                else -> Pair(null, null)
            }
        if (
            previousStopId != null &&
                currentStopId != null &&
                (previousStopId != currentStopId || previousFilter != currentFilter)
        ) {
            tileScrollState.scrollTo(0)
        }
    }

    val filterUpdates by stopCentricViewModel.filterUpdates.collectAsStateWithLifecycle()
    LaunchedEffect(filterUpdates, navControllerInitialized) {
        // filterUpdates is a StateFlow on a shared view model, so it can replay a value before the
        // NavHost has attached its graph. Defer until the controller is ready rather than drop it.
        if (!navControllerInitialized) return@LaunchedEffect
        filterUpdates?.let { updateStopPageFilters(it) }
    }

    val vehiclesData: List<Vehicle> =
        subscribeToVehicles(
            routeDirection =
                when (currentNavEntry) {
                    is SheetRoutes.RouteStop -> currentNavEntry.routeStopFilter
                    is SheetRoutes.TripDetails -> currentNavEntry.filter.routeStopFilter
                    else -> null
                },
            errorKey =
                ErrorKey(
                    setOf(SheetRoutes.TripDetails::class, SheetRoutes.RouteStop::class),
                    "VehiclesViewModel.subscribeToVehicles",
                ),
        )

    LaunchedEffect(vehiclesData) { mapViewModel.vehiclesChanged(vehiclesData) }

    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    fun openSearch() = searchFocusRequester.requestFocus()

    val navCallbacks =
        NavigationCallbacks(
            onBack = { navController.popBackStack() },
            onClose = {
                if (sheetNavEntrypoint != null) navController.navigate(sheetNavEntrypoint)
                else navController.popBackStack(SheetRoutes.Entrypoint::class, inclusive = false)
            },
            backButtonPresentation =
                if (
                    nearbyTransit.scaffoldState.bottomSheetState.currentValue == SheetValue.Large ||
                        hideMaps ||
                        currentNavEntry?.hasFloatingBackButton != true
                )
                    NavigationCallbacks.BackButtonPresentation.Header
                else NavigationCallbacks.BackButtonPresentation.Floating,
        )

    fun recordVisitToStopOverview(stopId: String) {
        CoroutineScope(Dispatchers.Default).launch {
            visitHistoryUsecase.visitStopOverview(stopId)
        }
    }

    val favoritesSuggestionText = stringResource(R.string.add_this_stop_to_favorites)

    fun showFavoritesSuggestionToast(rsd: RouteStopDirection) {
        analytics.suggestFavoriteShown()
        toastViewModel.showToast(
            ToastViewModel.Toast(
                favoritesSuggestionText,
                duration = ToastViewModel.Duration.Indefinite,
                action =
                    ToastViewModel.ToastAction.ButtonWithClose(
                        button = ToastViewModel.ToastAction.ButtonWithClose.Button.FavoriteStar,
                        onAction = {
                            analytics.suggestFavoriteConfirmed()
                            toastViewModel.hideToast()
                            openModal(
                                ModalRoutes.SaveFavorite(
                                    rsd.route,
                                    rsd.stop,
                                    rsd.direction,
                                    EditFavoritesContext.RouteStop,
                                ),
                            )
                        },
                        onClose = {
                            analytics.suggestFavoriteDismissed()
                            toastViewModel.hideToast()
                            CoroutineScope(Dispatchers.Default).launch {
                                visitHistoryUsecase.dismissFavoriteSuggestion(rsd.route, rsd.stop)
                            }
                        },
                    ),
            ),
        )
    }

    fun recordVisitToRouteStop(routeId: LineOrRoute.Id, stopId: String, currentDirectionId: Int) {
        CoroutineScope(Dispatchers.Default).launch {
            val action = visitHistoryUsecase.visitRouteStop(routeId, stopId)
            when (action) {
                null -> {}
                VisitHistory.AfterAddAction.SuggestFavoriteIfNotAlready -> {
                    val favorites = favoritesViewModel.models.value.favorites
                    val rsd = RouteStopDirection(routeId, stopId, currentDirectionId)
                    if (favorites?.containsKey(rsd) == false) {
                        showFavoritesSuggestionToast(rsd)
                    }
                }
            }
        }
    }

    LaunchedEffect(currentNavEntry) {
        when (currentNavEntry) {
            is SheetRoutes.StopOverview -> recordVisitToStopOverview(currentNavEntry.stopId)
            is SheetRoutes.RouteStop ->
                recordVisitToRouteStop(
                    currentNavEntry.routeStopFilter.routeId,
                    currentNavEntry.stopId,
                    currentNavEntry.routeStopFilter.directionId,
                )
            else -> {}
        }
    }

    fun handleRouteSearchExpandedChange(expanded: Boolean) {
        if (expanded && !hideMaps) {
            scope.launch {
                nearbyTransit.scaffoldState.bottomSheetState.animateTo(SheetValue.Large)
            }
        }
    }

    fun handleSearchExpandedChange(expanded: Boolean) {
        searchExpanded = expanded
        if (expanded) {
            hideNavBar()
            if (!hideMaps) {
                scope.launch {
                    nearbyTransit.scaffoldState.bottomSheetState.animateTo(SheetValue.Hidden)
                }
            }
        } else {
            showNavBar()
            if (!hideMaps) {
                scope.launch {
                    nearbyTransit.scaffoldState.bottomSheetState.animateTo(SheetValue.Medium)
                }
            }
        }
    }

    fun handleStopNavigation(stopId: String) {
        if (navController.selectedStopId == stopId) return

        navController.navigate(SheetRoutes.StopOverview(stopId)) {
            popUpTo(SheetRoutes.NearbyTransit)
        }
    }

    fun handleRouteNavigation(
        routeId: LineOrRoute.Id,
        context: RouteDetailsContext = RouteDetailsContext.Details,
    ) {
        navController.navigate(SheetRoutes.RouteDetails(routeId, context)) {
            popUpTo(SheetRoutes.NearbyTransit)
        }
    }

    fun handlePickRouteNavigation(
        routeId: LineOrRoute.Id,
        context: RouteDetailsContext = RouteDetailsContext.Details,
    ) {
        navController.navigateFrom(
            SheetRoutes.RoutePicker::class,
            SheetRoutes.RouteDetails(routeId, context),
        ) {
            popUpTo(SheetRoutes.NearbyTransit)
        }
    }

    fun handleTripDetailsNavigation(
        tripId: String,
        vehicleId: String?,
        routeId: Route.Id,
        directionId: Int,
        stopId: String,
        stopSequence: Int?,
    ) {
        val filter =
            TripDetailsPageFilter(tripId, vehicleId, routeId, directionId, stopId, stopSequence)
        if (currentNavEntry is SheetRoutes.TripDetails) {
            navController.popBackStack()
        }
        navController.navigate(SheetRoutes.TripDetails(filter))
    }

    fun handleVehicleTap(vehicle: Vehicle) {
        val tripId = vehicle.tripId ?: return
        val routeCardData = routeCardDataState.data
        val (stopId, routeStopFilter, tripFilter) =
            when (currentNavEntry) {
                is SheetRoutes.RouteStop ->
                    Triple(
                        currentNavEntry.stopId,
                        currentNavEntry.routeStopFilter,
                        currentNavEntry.tripFilter,
                    )
                is SheetRoutes.TripDetails ->
                    Triple(
                        currentNavEntry.filter.stopId,
                        currentNavEntry.filter.routeStopFilter,
                        currentNavEntry.filter.tripDetailsFilter,
                    )
                else -> null
            } ?: return

        val routeCard = routeCardData?.find { it.lineOrRoute.containsRoute(vehicle.routeId) }
        val upcoming =
            routeCard
                ?.stopData
                ?.flatMap { it.data }
                ?.flatMap { it.upcomingTrips }
                ?.firstOrNull { upcoming -> upcoming.trip.id == tripId }
        val routeId =
            upcoming?.trip?.routeId ?: vehicle.routeId ?: routeCard?.lineOrRoute?.id as? Route.Id

        if (routeId != null) analytics.tappedVehicle(routeId)

        handleTripDetailsNavigation(
            tripId = tripId,
            vehicleId = vehicle.id,
            routeId = vehicle.routeId ?: routeId ?: routeStopFilter.routeId as? Route.Id ?: return,
            directionId = routeStopFilter.directionId,
            stopId = stopId,
            stopSequence = tripFilter?.stopSequence,
        )
    }

    var backgroundTimestamp: Long? by rememberSaveable { mutableStateOf(null) }
    LifecycleResumeEffect(null) {
        backgroundTimestamp?.let {
            val timeSinceBackground = clock.now().minus(Instant.fromEpochMilliseconds(it))
            if (timeSinceBackground > 1.hours && sheetNavEntrypoint != null) {
                navigateToEntrypoint(sheetNavEntrypoint)
                if (nearbyTransit.locationDataManager.hasPermission) {
                    coroutineScope.launch { nearbyTransit.viewportProvider.follow() }
                }
            }
        }
        backgroundTimestamp = null
        onPauseOrDispose { backgroundTimestamp = clock.now().toEpochMilliseconds() }
    }

    LaunchedEffect(nearbyTransit.alertData) { mapViewModel.alertsChanged(nearbyTransit.alertData) }

    LaunchedEffect(sheetNavEntrypoint) {
        if (sheetNavEntrypoint != null && sheetNavEntrypoint != lastEntrypointNav) {
            navigateToEntrypoint(sheetNavEntrypoint)
        }
    }

    LaunchedEffect(currentNavEntry) {
        if (currentNavEntry?.showSearchBar == true && searchExpanded) {
            nearbyTransit.scaffoldState.bottomSheetState.animateTo(SheetValue.Hidden)
        } else if (SheetRoutes.shouldResetSheetHeight(previousNavEntry, currentNavEntry)) {
            nearbyTransit.scaffoldState.bottomSheetState.animateTo(SheetValue.Medium)
        }

        if (currentNavEntry is SheetRoutes.Entrypoint) {
            showNavBar()
        } else if (currentNavEntry != null) {
            hideNavBar()
        }
    }

    LaunchedEffect(currentNavEntry) { errorBannerViewModel.setSheetRoute(currentNavEntry) }

    @Composable
    fun SheetPage(
        backgroundColor: Color = colorResource(R.color.sheet_background),
        body: @Composable () -> Unit,
    ) {
        val sheetState = nearbyTransit.scaffoldState.bottomSheetState.currentValue

        // While at an entrypoint, close the app on system back, unless search is open
        if (navController.currentRoute is SheetRoutes.Entrypoint) {
            BackHandler {
                if (searchExpanded) {
                    handleSearchExpandedChange(false)
                    return@BackHandler
                }

                activity?.finish()
                navController.popBackStack()
            }
        }

        Column(
            Modifier.background(backgroundColor)
                .padding(top = 12.dp)
                .fillMaxSize()
                .then(
                    if (sheetState != SheetValue.Large) Modifier else Modifier.statusBarsPadding(),
                ),
        ) {
            body()
        }
    }

    @Composable
    fun LoadingSheetContents() {
        CompositionLocalProvider(IsLoadingSheetContents provides true) {
            SheetPage {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetHeader(
                        title = stringResource(R.string.nearby_transit),
                        navCallbacks = navCallbacks,
                    )
                    ErrorBanner(errorBannerViewModel)
                    RouteCardList(
                        routeCardData = null,
                        emptyView = {},
                        global = null,
                        now = now,
                        isFavorite = { false },
                        onOpenRouteStop = { _, _ -> },
                    )
                }
            }
        }
    }

    @Composable
    fun FavoritesSheetContents() {
        LaunchedEffect(Unit) { analytics.track(AnalyticsScreen.Favorites) }

        fun navigate(route: SheetRoutes) {
            navController.navigateFrom(SheetRoutes.Favorites::class, route)
        }

        SheetPage {
            FavoritesPage(
                openSheetRoute = ::navigate,
                favoritesViewModel = favoritesViewModel,
                errorBannerViewModel = errorBannerViewModel,
                nearbyTransit = nearbyTransit,
            )
        }
    }

    @Composable
    fun EditFavoritesSheetContents() {
        SheetPage {
            EditFavoritesPage(
                global = nearbyTransit.globalResponse,
                favoritesViewModel = favoritesViewModel,
                navCallbacks = navCallbacks,
                openModalWithCloseCallback = ::openModalWithCloseCallback,
            )
        }
    }

    @Composable
    fun StopOverviewSheetContents(backStackEntry: NavBackStackEntry) {
        val navRoute: SheetRoutes.StopOverview = backStackEntry.toRoute()
        val filters = StopOverviewPageFilters(navRoute.stopId)

        LaunchedEffect(navRoute) {
            if (navBarVisible) {
                hideNavBar()
            }
            analytics.track(AnalyticsScreen.StopOverview)
        }

        SheetPage(colorResource(R.color.fill2)) {
            StopOverviewPage(
                modifier = modifier,
                filters = filters,
                allAlerts = nearbyTransit.alertData,
                navCallbacks = navCallbacks,
                updatePageFilters = ::updateStopPageFilters,
                openModal = ::openModal,
                errorBannerViewModel = errorBannerViewModel,
            )
        }
    }

    @Composable
    fun RouteStopSheetContents(backStackEntry: NavBackStackEntry) {
        val navRoute: SheetRoutes.RouteStop = backStackEntry.toRoute()
        val filters =
            RouteStopPageFilters(
                navRoute.stopId,
                navRoute.routeStopFilter,
                navRoute.tripFilter,
                navRoute.predictionsNotYetAvailable,
            )

        LaunchedEffect(navRoute) {
            if (navBarVisible) {
                hideNavBar()
            }
            analytics.track(AnalyticsScreen.RouteStop)
        }

        SheetPage(colorResource(R.color.fill2)) {
            RouteStopPage(
                modifier = modifier,
                filters = filters,
                allAlerts = nearbyTransit.alertData,
                navCallbacks = navCallbacks,
                updateRouteStopFilter = { updateRouteStopFilter(navRoute.stopId, it) },
                updateTripFilter = { updateTripFilter(navRoute.stopId, it) },
                tileScrollState = tileScrollState,
                openModal = ::openModal,
                openSheetRoute = navController::navigate,
                errorBannerViewModel = errorBannerViewModel,
            )
        }
    }

    @Composable
    fun TripDetailsSheetContents(backStackEntry: NavBackStackEntry) {
        val navRoute: SheetRoutes.TripDetails = backStackEntry.toRoute()
        LaunchedEffect(navRoute) {
            if (navBarVisible) {
                hideNavBar()
            }
            analytics.track(AnalyticsScreen.TripDetails)
        }

        val global =
            getGlobalData(
                ErrorKey(setOf(SheetRoutes.TripDetails::class), "TripDetailsSheetContents"),
            )
        val lineOrRoute = global?.getLineOrRoute(navRoute.filter.routeId)
        val routeColor = lineOrRoute?.backgroundColor?.let { Color.fromHex(it) }

        SheetPage(routeColor ?: colorResource(R.color.fill2)) {
            TripDetailsPage(
                filter = navRoute.filter,
                allAlerts = nearbyTransit.alertData,
                openModal = ::openModal,
                openSheetRoute = navController::navigate,
                navCallbacks = navCallbacks,
                errorBannerViewModel = errorBannerViewModel,
            )
        }
    }

    @Composable
    fun RoutePickerSheetContents(backStackEntry: NavBackStackEntry) {
        val navRoute: SheetRoutes.RoutePicker = backStackEntry.toRoute()

        LaunchedEffect(Unit) {
            if (navBarVisible) hideNavBar()
            analytics.track(AnalyticsScreen.RoutePicker)
        }

        SheetPage(navRoute.path.backgroundColor) {
            RoutePickerView(
                navRoute.path,
                navRoute.context,
                onOpenPickerPath = { newPath, context ->
                    val currentPickerRoute =
                        navController.currentRouteAs(SheetRoutes.RoutePicker::class)
                    if (currentPickerRoute == null || currentPickerRoute.path != newPath) {
                        navController.navigate(SheetRoutes.RoutePicker(newPath, context))
                    }
                },
                onOpenRouteDetails = ::handlePickRouteNavigation,
                onRouteSearchExpandedChange = ::handleRouteSearchExpandedChange,
                navCallbacks,
                errorBannerViewModel = errorBannerViewModel,
            )
        }
    }

    @Composable
    fun RouteDetailsSheetContents(backStackEntry: NavBackStackEntry) {
        val navRoute: SheetRoutes.RouteDetails = backStackEntry.toRoute()

        val lineOrRoute = nearbyTransit.globalResponse?.getLineOrRoute(navRoute.routeId)
        LaunchedEffect(Unit) {
            if (navBarVisible) hideNavBar()
            analytics.track(AnalyticsScreen.RouteDetails)
        }

        SheetPage(
            lineOrRoute?.backgroundColor?.let { Color.fromHex(it) }
                ?: colorResource(R.color.sheet_background),
        ) {
            RouteDetailsView(
                selectionId = navRoute.routeId,
                context = navRoute.context,
                onOpenStopOverview = ::handleStopNavigation,
                navCallbacks = navCallbacks,
                openModal = ::openModal,
                errorBannerViewModel = errorBannerViewModel,
            )
        }
    }

    @Composable
    fun NearbyTransitSheetContents() {
        LaunchedEffect(Unit) {
            if (!navBarVisible && !searchExpanded) showNavBar()
            analytics.track(AnalyticsScreen.NearbyTransit)
        }

        SheetPage {
            NearbyTransitPage(
                nearbyTransit,
                onOpenRouteStop = { stopId, filter ->
                    navController.navigate(SheetRoutes.RouteStop(stopId, filter, null))
                },
                openSearch = ::openSearch,
                nearbyViewModel = nearbyViewModel,
                errorBannerViewModel = errorBannerViewModel,
            )
        }
    }

    @Composable
    fun NavHost(sheetNavEntrypoint: SheetRoutes.Entrypoint, modifier: Modifier) {
        NavHost(
            navController,
            startDestination = sheetNavEntrypoint,
            modifier = modifier,
            enterTransition = {
                val initialRoute = SheetRoutes.fromNavBackStackEntry(this.initialState)
                val (initialStopId, initialRouteStopFilter) =
                    when (initialRoute) {
                        is SheetRoutes.StopOverview -> Pair(initialRoute.stopId, null)
                        is SheetRoutes.RouteStop ->
                            Pair(initialRoute.stopId, initialRoute.routeStopFilter)

                        else -> Pair(null, null)
                    }

                val targetRoute = SheetRoutes.fromNavBackStackEntry(this.targetState)

                val (targetStopId, targetRouteStopFilter) =
                    when (targetRoute) {
                        is SheetRoutes.StopOverview -> Pair(targetRoute.stopId, null)
                        is SheetRoutes.RouteStop ->
                            Pair(targetRoute.stopId, targetRoute.routeStopFilter)

                        else -> Pair(null, null)
                    }

                // Skip animation if navigating within a single stop
                if (
                    initialStopId != null &&
                        targetStopId != null &&
                        initialStopId == targetStopId &&
                        initialRouteStopFilter?.routeId == targetRouteStopFilter?.routeId
                ) {
                    EnterTransition.None
                } else if (initialRoute == targetRoute) {
                    EnterTransition.None
                } else if (
                    setOf(initialRoute, targetRoute) ==
                        setOf(SheetRoutes.EditFavorites, SheetRoutes.Favorites)
                ) {
                    fadeIn(animationSpec = tween(easing = EaseInOut, durationMillis = 700))
                } else {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Up,
                        animationSpec = tween(easing = EaseInOut),
                    )
                }
            },
        ) {
            composable<SheetRoutes.Favorites>(typeMap = SheetRoutes.typeMap) {
                FavoritesSheetContents()
            }
            composable<SheetRoutes.EditFavorites>(typeMap = SheetRoutes.typeMap) {
                EditFavoritesSheetContents()
            }
            composable<SheetRoutes.StopOverview>(typeMap = SheetRoutes.typeMap) { backStackEntry ->
                StopOverviewSheetContents(backStackEntry)
            }
            composable<SheetRoutes.RouteStop>(typeMap = SheetRoutes.typeMap) { backStackEntry ->
                RouteStopSheetContents(backStackEntry)
            }
            composable<SheetRoutes.TripDetails>(typeMap = SheetRoutes.typeMap) { backStackEntry ->
                TripDetailsSheetContents(backStackEntry)
            }

            composable<SheetRoutes.RoutePicker>(typeMap = SheetRoutes.typeMap) { backStackEntry ->
                RoutePickerSheetContents(backStackEntry)
            }

            composable<SheetRoutes.RouteDetails>(typeMap = SheetRoutes.typeMap) { backStackEntry ->
                RouteDetailsSheetContents(backStackEntry)
            }

            composable<SheetRoutes.NearbyTransit>(typeMap = SheetRoutes.typeMap) {
                NearbyTransitSheetContents()
            }
        }
    }

    @Composable
    fun SheetContent(modifier: Modifier = Modifier) {
        if (sheetNavEntrypoint == null) {
            LoadingSheetContents()
        } else {
            NavHost(sheetNavEntrypoint, modifier)
        }
    }

    // setting WindowInsets top to 0 to prevent the sheet from having extra padding on top even
    // when not fully expanded https://stackoverflow.com/a/77361483
    BarAndToastScaffold(bottomBar = bottomBar, contentWindowInsets = WindowInsets(top = 0.dp)) {
        outerSheetPadding ->
        val showSearchBar = remember(currentNavEntry) { currentNavEntry?.showSearchBar ?: true }
        if (hideMaps) {
            val location by
                nearbyTransit.locationDataManager.currentLocation.collectAsStateWithLifecycle()
            LaunchedEffect(location) { nearbyTransit.viewportProvider.updateCameraState(location) }

            Box(
                Modifier.fillMaxSize().background(colorResource(R.color.sheet_background)),
            ) {
                SearchBarOverlay(
                    searchExpanded,
                    showSearchBar,
                    ::handleSearchExpandedChange,
                    ::handleStopNavigation,
                    ::handleRouteNavigation,
                    searchFocusRequester,
                    onBarGloballyPositioned = {},
                ) {
                    Column {
                        val shouldShowAuthButton =
                            !nearbyTransit.locationDataManager.hasPermission &&
                                (currentNavEntry?.allowTargeting == true)
                        if (shouldShowAuthButton) {
                            LocationAuthButton(
                                nearbyTransit.locationDataManager,
                                modifier =
                                    Modifier.align(Alignment.CenterHorizontally)
                                        .padding(top = 64.dp)
                                        .statusBarsPadding(),
                            )
                        }
                        SheetContent(
                            Modifier.fillMaxSize()
                                .padding(outerSheetPadding)
                                .padding(
                                    top =
                                        if (showSearchBar && !shouldShowAuthButton) 64.dp else 0.dp,
                                ),
                        )
                    }
                }
            }
        } else {
            BottomSheetScaffold(
                sheetDragHandle = { DragHandle() },
                sheetContent = {
                    Box(Modifier.fillMaxSize()) {
                        SheetContent(Modifier.padding(outerSheetPadding))
                    }
                },
                sheetContainerColor = colorResource(R.color.sheet_background),
                scaffoldState = nearbyTransit.scaffoldState,
            ) { sheetPadding ->
                SearchBarOverlay(
                    searchExpanded,
                    showSearchBar,
                    ::handleSearchExpandedChange,
                    ::handleStopNavigation,
                    ::handleRouteNavigation,
                    searchFocusRequester,
                    onBarGloballyPositioned = { layoutCoordinates ->
                        with(density) {
                            nearbyTabViewModel.setSearchBarHeight(
                                layoutCoordinates.size.height.toDp(),
                            )
                        }
                    },
                ) {
                    val searchBarHeight by
                        nearbyTabViewModel.searchBarHeight.collectAsStateWithLifecycle()
                    val mapPadding =
                        remember(sheetPadding, searchBarHeight) {
                            sheetPadding.plus(
                                PaddingValues(
                                    start = 0.dp,
                                    end = 0.dp,
                                    top = (searchBarHeight ?: 0.dp),
                                    bottom = 0.dp,
                                ),
                            )
                        }
                    HomeMapView(
                        sheetPadding = mapPadding,
                        lastLoadedLocation = nearbyTransit.lastLoadedLocation,
                        isTargetingState = nearbyTransit.isTargetingState,
                        locationDataManager = nearbyTransit.locationDataManager,
                        viewportProvider = nearbyTransit.viewportProvider,
                        currentNavEntry = currentNavEntry,
                        handleStopNavigation = ::handleStopNavigation,
                        handleVehicleTap = { handleVehicleTap(it) },
                        vehiclesData = vehiclesData,
                        viewModel = mapViewModel,
                        mapboxConfigManager = mapboxConfigManager,
                        navCallbacks = navCallbacks,
                    )
                }
            }
        }
    }
    if (currentModalRoute != null) {
        ModalBottomSheet(
            onDismissRequest = { closeModal() },
            modifier = Modifier.fillMaxSize(),
            sheetState = modalSheetState,
            dragHandle = null,
            contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        ) {
            Box(Modifier.fillMaxSize()) {
                when (val modal = currentModalRoute) {
                    is ModalRoutes.AlertDetails ->
                        AlertDetailsPage(
                            modal.alertId,
                            modal.lineId,
                            modal.routeIds,
                            modal.stopId,
                            nearbyTransit.alertData,
                            goBack = { closeModal() },
                        )

                    is ModalRoutes.Explainer ->
                        ExplainerPage(modal.type, modal.routeAccents, goBack = { closeModal() })

                    is ModalRoutes.SaveFavorite ->
                        SaveFavoritePage(
                            modal.routeId,
                            modal.stopId,
                            modal.selectedDirection,
                            modal.context,
                            goBack = { closeModal() },
                        )

                    null -> {}
                }
            }
        }
    }
}
