//
//  HomeMapView.swift
//  iosApp
//
//  Created by Brady, Kayla on 2/6/24.
//  Copyright © 2024 MBTA. All rights reserved.
//

import Combine
@_spi(Experimental) import MapboxMaps
import os
import Shared
import SwiftUI

struct HomeMapView: View {
    @ObserveInjection var inject
    var alerts: AlertsStreamDataResponse?
    var analytics: Analytics = AnalyticsProvider.shared
    @ObservedObject var contentVM: ContentViewModel
    var mapVM: IMapViewModel
    var routeCardDataVM: IRouteCardDataViewModel
    var tripDetailsVM: ITripDetailsViewModel
    @ObservedObject var navManager: NavigationManager
    @ObservedObject var viewportProvider: ViewportProvider

    @Environment(\.colorScheme) var colorScheme
    @EnvironmentObject var settingsCache: SettingsCache

    var errorBannerRepository: IErrorBannerStateRepository

    @State var vehiclesRepository: IVehiclesRepository
    @State var vehiclesData: [Vehicle]?

    @StateObject var locationDataManager: LocationDataManager
    @Binding var sheetHeight: CGFloat

    @State var mapVMState: MapViewModel.State = .init(
        layerState: MapViewModel.LayerStateOverview.shared,
        layersInitialized: false
    )
    @State var globalData: GlobalResponse?
    @Binding var selectedVehicle: Vehicle?
    @State var routeCardDataState: RouteCardDataViewModel.State?
    @State private var hasFollowedCurrentLocation = false

    let inspection = Inspection<Self>()
    let log = Logger()

    private var shouldShowLoadedLocation: Bool {
        !(viewportProvider.viewport?.isFollowing ?? false)
            && navManager.navigationStack.lastSafe().allowTargeting
            && !viewportProvider.isTargeting
    }

    private var allowTargeting: Bool {
        navManager.navigationStack.lastSafe().allowTargeting
    }

    init(
        alerts: AlertsStreamDataResponse?,
        contentVM: ContentViewModel,
        mapVM: IMapViewModel,
        routeCardDataVM: IRouteCardDataViewModel,
        errorBannerRepository: IErrorBannerStateRepository = RepositoryDI().errorBanner,
        vehiclesData: [Vehicle]? = nil,
        vehiclesRepository: IVehiclesRepository = RepositoryDI().vehicles,
        sheetHeight: Binding<CGFloat>,
        globalMapData _: GlobalMapData? = nil,
        selectedVehicle: Binding<Vehicle?>,
        tripDetailsVM: ITripDetailsViewModel = ViewModelDI().tripDetails,
        locationDataManager: LocationDataManager,
        navManager: NavigationManager,
        viewportProvider: ViewportProvider,
    ) {
        self.alerts = alerts
        self.contentVM = contentVM
        self.mapVM = mapVM
        self.routeCardDataVM = routeCardDataVM
        self.errorBannerRepository = errorBannerRepository
        self.vehiclesData = vehiclesData
        self.vehiclesRepository = vehiclesRepository
        self.tripDetailsVM = tripDetailsVM
        self.navManager = navManager
        self.viewportProvider = viewportProvider
        _locationDataManager = StateObject(wrappedValue: locationDataManager)
        _sheetHeight = sheetHeight
        _selectedVehicle = selectedVehicle
    }

    var body: some View {
        realtimeResponsiveMap
            .overlay(alignment: .center) {
                if viewportProvider.isTargeting, allowTargeting {
                    crosshairs
                }
            }
            .global($globalData, errorKey: ErrorKey(sheets: [], id: "HomeMapView"))
            .task {
                for await state in mapVM.models {
                    mapVMState = state
                }
            }
            .onChange(of: mapVMState.layerState) { layerState in
                var vehicle: Vehicle? = nil
                if case let .tripSelected(tripState) = onEnum(of: layerState) {
                    vehicle = tripState.vehicle
                }

                // If the selected vehicle already matches the vehicle filter, don't set it to nil
                let skipSettingVehicle = selectedVehicle?.id == navManager.navigationStack.lastSafe()
                    .vehicleId() && vehicle == nil
                guard !skipSettingVehicle else { return }
                selectedVehicle = vehicle
            }
            .onChange(of: navManager.navigationStack) { navStack in
                Task {
                    let currentNavEntry = navStack.lastSafe()
                    mapVM.navChanged(currentNavEntry: currentNavEntry.toSheetRoute())
                    handleNavStackChange(entry: currentNavEntry)
                }
            }
            .onChange(of: viewportProvider.isCurrentlyPanning) { isCurrentlyPanning in
                guard isCurrentlyPanning, navManager.navigationStack.lastSafe().allowTargeting else { return }
                // This will be set to false after nearby is loaded to avoid the crosshair dissapearing and re-appearing
                viewportProvider.isTargeting = true
            }
            .onChange(of: contentVM.onboardingScreensPending) { _ in
                checkOnboardingLoaded()
            }
            .onAppear {
                checkOnboardingLoaded()
                mapVM.colorPaletteChanged(isDarkMode: colorScheme == .dark)
            }
            .onChange(of: colorScheme) { newColorScheme in
                mapVM.colorPaletteChanged(isDarkMode: newColorScheme == .dark)
            }
            .onReceive(inspection.notice) { inspection.visit(self, $0) }
            .enableInjection()
    }

    @ViewBuilder
    var realtimeResponsiveMap: some View {
        staticResponsiveMap
            .manageVM(routeCardDataVM, $routeCardDataState)
            .onAppear { mapVM.alertsChanged(alerts: alerts) }
            .onChange(of: alerts) { _ in mapVM.alertsChanged(alerts: alerts) }
            .onDisappear {
                leaveVehiclesChannel()
                viewportProvider.saveCurrentViewport()
            }
            .withScenePhaseHandlers(
                onActive: {
                    let lastNavEntry = navManager.navigationStack.lastSafe()
                    handleNavStackChange(entry: lastNavEntry)
                    mapVM.alertsChanged(alerts: alerts)
                },
                onInactive: leaveVehiclesChannel,
                onBackground: leaveVehiclesChannel
            )
            .onChange(of: vehiclesData) { newVehicleData in
                guard let newVehicleData else { return }
                mapVM.vehiclesChanged(vehicles: newVehicleData)
            }
            .task {
                for await mapUpdate in tripDetailsVM.mapUpdates {
                    switch onEnum(of: mapUpdate) {
                    case let .selectedVehicle(mapUpdate):
                        let currentNavEntry = navManager.navigationStack.lastSafe()
                        let follow = switch currentNavEntry {
                        case .tripDetails: viewportProvider.isVehicleOverview
                        default: false
                        }
                        mapVM.selectedVehicleUpdated(vehicle: mapUpdate.vehicle, follow: follow)
                    case let .tripStops(mapUpdate):
                        mapVM.tripStopsUpdated(tripStops: mapUpdate.tripStops, transfers: mapUpdate.transfers)
                    }
                }
            }
    }

    @ViewBuilder
    var staticResponsiveMap: some View {
        annotatedMap
            .withLocationStateHandler(locationDataManager) { status, _ in
                guard !hasFollowedCurrentLocation else { return }
                guard status == .authorizedAlways || status == .authorizedWhenInUse,
                      viewportProvider.isDefault() else { return }
                hasFollowedCurrentLocation = true
                mapVM.locationPermissionsChanged(hasPermission: true)
            }
    }

    @ViewBuilder
    var annotatedMap: some View {
        let vehicles: [Vehicle]? = vehiclesData?.filter { $0.id != selectedVehicle?.id }
        AnnotatedMap(
            filter: navManager.navigationStack.lastRouteStopFilter,
            targetedLocation: shouldShowLoadedLocation ? viewportProvider.lastLoadedLocation : nil,
            globalData: globalData,
            selectedVehicle: selectedVehicle,
            sheetHeight: sheetHeight,
            showPuck: navManager.navigationStack.lastSafe().showCurrentLocation,
            vehicles: vehicles,
            handleAppear: handleAppear,
            handleAccessTokenLoaded: handleAccessTokenLoaded,
            handleCameraChange: handleCameraChange,
            handleStyleLoaded: { mapVM.mapStyleLoaded() },
            handleTapStopLayer: handleTapStopLayer,
            handleTapVehicle: handleTapVehicle,
            viewportProvider: viewportProvider
        )
    }

    private var crosshairs: some View {
        VStack {
            Image(.mapNearbyLocationCursor)
            Spacer().frame(height: sheetHeight + 4)
        }
    }

    var didAppear: ((Self) -> Void)?
}

struct ProxyModifiedMap: View {
    @ObserveInjection var inject
    var mapContent: AnyView
    var handleAppear: (_ location: LocationManager?, _ map: MapboxMap?) async throws -> Void
    var handleAccessTokenLoaded: (_ map: MapboxMap?) -> Void

    var body: some View {
        MapReader { proxy in
            mapContent
                .onChange(of: MapboxOptions.accessToken) { _ in
                    handleAccessTokenLoaded(proxy.map)
                }
                .task {
                    try? await handleAppear(proxy.location, proxy.map)
                }
        }
        .enableInjection()
    }
}
