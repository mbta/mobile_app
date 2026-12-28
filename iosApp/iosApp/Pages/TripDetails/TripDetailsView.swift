//
//  TripDetailsView.swift
//  iosApp
//
//  Created by esimon on 11/14/24.
//  Copyright © 2024 MBTA. All rights reserved.
//

import Combine
import Shared
import SwiftPhoenixClient
import SwiftUI

struct TripDetailsView: View {
    @ObserveInjection var inject
    var tripFilter: TripDetailsPageFilter?

    var context: TripDetailsViewModel.Context
    var now: EasternTimeInstant
    var routeAccents: TripRouteAccents

    let onOpenAlertDetails: (Shared.Alert) -> Void

    var errorBannerVM: IErrorBannerViewModel
    var mapVM: IMapViewModel
    var tripDetailsVM: ITripDetailsViewModel

    @ObservedObject var navManager: NavigationManager

    @EnvironmentObject var settingsCache: SettingsCache
    @State var explainer: Explainer?
    @State var global: GlobalResponse?
    @State var tripDetailsVMState: TripDetailsViewModel.State?

    let analytics: Analytics
    var didLoadData: ((Self) -> Void)?
    let inspection = Inspection<Self>()

    init(
        tripFilter: TripDetailsPageFilter?,
        context: TripDetailsViewModel.Context,
        now: EasternTimeInstant,
        routeAccents: TripRouteAccents,
        onOpenAlertDetails: @escaping (Shared.Alert) -> Void,
        errorBannerVM: IErrorBannerViewModel,
        mapVM: IMapViewModel,
        tripDetailsVM: ITripDetailsViewModel = ViewModelDI().tripDetails,
        navManager: NavigationManager,
        analytics: Analytics = AnalyticsProvider.shared,
    ) {
        self.tripFilter = tripFilter
        self.context = context
        self.now = now
        self.routeAccents = routeAccents
        self.onOpenAlertDetails = onOpenAlertDetails
        self.errorBannerVM = errorBannerVM
        self.mapVM = mapVM
        self.tripDetailsVM = tripDetailsVM
        self.navManager = navManager
        self.analytics = analytics
    }

    func getParentFor(_ stopId: String?) -> Stop? {
        if let global {
            global.getStop(stopId: stopId)?.resolveParent(global: global)
        } else { nil }
    }

    func onFollowTrip() {
        if let tripData = tripDetailsVMState?.tripData, let trip = tripData.trip, tripData.tripFilter == tripFilter {
            let dataFilter = tripData.tripFilter
            navManager.pushNavEntry(.tripDetails(filter: TripDetailsPageFilter(
                tripId: dataFilter.tripId,
                vehicleId: dataFilter.vehicleId,
                routeId: trip.routeId,
                directionId: trip.directionId,
                stopId: dataFilter.stopId,
                stopSequence: dataFilter.stopSequence,
                isLastTrip: dataFilter.isLastTrip,
            )))
        }
    }

    var body: some View {
        content
            .explainer($explainer)
            .global($global, errorKey: .companion.fromSheetTypes(sheetTypes: [.tripDetails], id: "TripDetailsView"))
            .onAppear {
                tripDetailsVMState = tripDetailsVM.models.value
            }
            .task {
                for await models in tripDetailsVM.models {
                    tripDetailsVMState = models
                }
            }
            .task(id: global) {
                for await mapUpdate in tripDetailsVM.mapUpdates {
                    switch onEnum(of: mapUpdate) {
                    case let .selectedVehicle(mapUpdate):
                        setVehicle(mapUpdate.vehicle)
                    case let .tripStops(mapUpdate):
                        mapVM.tripStopsUpdated(tripStops: mapUpdate.tripStops, transfers: mapUpdate.transfers)
                    }
                }
            }
            .onReceive(inspection.notice) { inspection.visit(self, $0) }
            .enableInjection()
    }

    @ViewBuilder private var content: some View {
        VStack(spacing: 16) {
            let vehicle = tripDetailsVMState?.tripData?.vehicle
            if let tripFilter,
               tripFilter.vehicleId != nil ? vehicle != nil : true,
               let stops = tripDetailsVMState?.stopList,
               let tripData = tripDetailsVMState?.tripData,
               let trip = tripData.trip,
               tripData.tripFilter == tripFilter,
               let global,
               let route = global.getRoute(routeId: trip.routeId) {
                let terminalStop = getParentFor(trip.stopIds?.first)
                let vehicleStop = getParentFor(vehicle?.stopId)
                tripDetails(
                    tripFilter,
                    trip,
                    tripData.vehicleOnOtherTrip,
                    stops,
                    terminalStop,
                    vehicle,
                    vehicleStop,
                    route
                )
                .onAppear { didLoadData?(self) }
            } else if tripFilter != nil,
                      let tripData = tripDetailsVMState?.tripData,
                      tripData.vehicle != nil,
                      tripData.trip == nil {
                MissingTripCard(type: .notAvailable, routeAccents: routeAccents)
                    .padding(.horizontal, 14)
                    .padding(.top, 6)
                    .onAppear { didLoadData?(self) }
            } else {
                loadingBody()
            }
        }
    }

    @ViewBuilder private func tripDetails(
        _ filter: TripDetailsPageFilter,
        _ trip: Trip,
        _ vehicleOnOtherTrip: Bool,
        _ stops: TripDetailsStopList,
        _ terminalStop: Stop?,
        _ vehicle: Vehicle?,
        _ vehicleStop: Stop?,
        _ route: Route,
    ) -> some View {
        let routeAccents = TripRouteAccents(route: route)
        let headerSpec: TripHeaderSpec? = {
            if let vehicle, let vehicleStop {
                let atTerminal = terminalStop != nil && terminalStop?.id == vehicleStop.id
                    && vehicle.currentStatus == .stoppedAt
                let entry = atTerminal ? stops.startTerminalEntry : stops.stops.first { entry in
                    entry.stop.id == vehicleStop.id
                }
                return vehicle.tripId == trip.id
                    ? .vehicle(vehicle, vehicleStop, entry, atTerminal)
                    : .finishingAnotherTrip(vehicle)
            } else if stops.stops.contains(where: { entry in entry.prediction != nil }) {
                return .noVehicle
            } else if let terminalStop, let terminalEntry = stops.startTerminalEntry {
                return .scheduled(terminalStop, terminalEntry)
            } else { return nil }
        }()

        let explainerType: ExplainerType? = switch headerSpec {
        case .scheduled: routeAccents.type != .ferry ? ExplainerType.NoPrediction() : nil
        case .finishingAnotherTrip: ExplainerType.FinishingAnotherTrip()
        case .noVehicle: ExplainerType.NoVehicle()
        default: nil
        }
        let onHeaderTap: (() -> Void)? = if let explainerType { {
            explainer = .init(type: explainerType, routeAccents: routeAccents)
        } } else { nil }

        // You can't open track this trip before the trip has started,
        // so if this is true, it means that the selected trip is complete
        if context == .tripDetails, vehicleOnOtherTrip {
            MissingTripCard(type: .complete, routeAccents: routeAccents).padding(.horizontal, 16)
        } else {
            VStack(spacing: 0) {
                tripHeaderCard(
                    filter.stopId, trip, headerSpec, onHeaderTap, route, routeAccents,
                    TripHeaderDebugData.companion.from(
                        trip: trip,
                        vehicleId: filter.vehicleId,
                        vehicle: vehicle,
                        now: now
                    )
                ).zIndex(1)
                    .padding(.horizontal, 6)
                    .padding(.top, 2)
                TripStops(
                    targetId: filter.stopId,
                    stops: stops,
                    stopSequence: filter.stopSequence?.intValue,
                    headerSpec: headerSpec,
                    now: now,
                    onTapLink: onTapStop,
                    onOpenAlertDetails: onOpenAlertDetails,
                    openExplainer: { type in explainer = .init(type: type, routeAccents: routeAccents) },
                    route: route,
                    routeAccents: routeAccents,
                    global: global,
                    showTransfers: settingsCache.get(.inSeatTransfers)
                )
                .padding(.top, -56)
            }
        }
    }

    @ViewBuilder
    func tripHeaderCard(
        _ stopId: String,
        _ trip: Trip,
        _ spec: TripHeaderSpec?,
        _ onTap: (() -> Void)?,
        _ route: Route,
        _ routeAccents: TripRouteAccents,
        _ debugData: TripHeaderDebugData,
    ) -> some View {
        if let spec {
            let targetedStop: Stop? = switch spec {
            case let .scheduled(_, entry): entry.stop
            case let .vehicle(_, _, entry, _): entry?.stop
            default: nil
            }
            let targeted = if let global {
                targetedStop?.resolveParent(global: global).id == stopId
            } else { targetedStop?.id == stopId }

            TripHeaderCard(
                spec: spec,
                trip: trip,
                targeted: targeted,
                route: route,
                routeAccents: routeAccents,
                onTap: onTap,
                now: now,
                onFollowTrip: context != .tripDetails ? onFollowTrip : nil,
                onOpenAlertDetails: onOpenAlertDetails,
                openExplainer: { explainerType in
                    explainer = .init(type: explainerType, routeAccents: routeAccents)
                },
                debugData: debugData
            )
        }
    }

    @ViewBuilder private func loadingBody() -> some View {
        let placeholderInfo = LoadingPlaceholders.shared.tripDetailsInfo()
        tripDetails(
            .init(
                stopId: "",
                routeStopFilter: .init(routeId: Route.Id(""), directionId: 0),
                tripFilter: .init(
                    tripId: "",
                    vehicleId: nil,
                    stopSequence: nil,
                    selectionLock: false,
                    isLastTrip: false
                )
            ),
            placeholderInfo.trip,
            false,
            placeholderInfo.stops,
            nil,
            placeholderInfo.vehicle,
            placeholderInfo.vehicleStop,
            placeholderInfo.route,
        ).loadingPlaceholder()
    }

    private func setVehicle(_ vehicle: Vehicle?) {
        let stop = global?.getStop(stopId: navManager.navigationStack.lastStopId)
        let routeStopFilter = navManager.navigationStack.lastRouteStopFilter
        let tripDetailsFilter = navManager.navigationStack.lastTripDetailsFilter
        if let tripDetailsFilter {
            mapVM.selectedTrip(
                routeStopFilter: routeStopFilter,
                stop: stop,
                tripFilter: tripDetailsFilter,
                vehicle: vehicle,
                follow: false
            )
        }
    }

    func onTapStop(stop: TripDetailsStopList.Entry) {
        let parentStop = if let global { stop.stop.resolveParent(global: global) }
        else { stop.stop }
        navManager.appendNavEntry(.stopOverview(stopId: parentStop.id))
        analytics.tappedDownstreamStop(
            routeId: tripDetailsVMState?.tripData?.trip?.routeId,
            stopId: stop.stop.id,
            tripId: tripFilter?.tripId ?? "",
            connectingRouteId: nil
        )
    }
}
