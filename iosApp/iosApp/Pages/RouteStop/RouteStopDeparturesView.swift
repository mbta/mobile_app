//
//  RouteStopDeparturesView.swift
//  iosApp
//
//  Created by esimon on 12/2/24.
//  Copyright © 2024 MBTA. All rights reserved.
//

import Shared
import SwiftUI

struct NextScheduleKeys: Equatable {
    var selectedDirection: Direction
    var noPredictionStatus: UpcomingFormat.NoTripsFormat?
}

// swiftlint:disable:next type_body_length
struct RouteStopDeparturesView: View {
    @ObserveInjection var inject
    var stopId: String
    var routeStopFilter: RouteStopFilter
    var tileFilter: TileFilter?
    var setRouteStopFilter: (RouteStopFilter) -> Void
    var setTripFilter: (TripDetailsFilter?) -> Void

    var leaf: RouteCardData.Leaf
    var selectedDirection: Direction

    var favorite: Bool

    var now: EasternTimeInstant

    @State var nextScheduleResponse: NextScheduleResponse?

    var errorBannerVM: IErrorBannerViewModel
    var mapVM: IMapViewModel
    var stopCentricVM: IStopCentricViewModel
    var schedulesRepository: ISchedulesRepository

    @ObservedObject var navManager: NavigationManager

    @EnvironmentObject var viewportProvider: ViewportProvider
    @EnvironmentObject var settingsCache: SettingsCache

    let inspection = Inspection<Self>()

    var analytics: Analytics = AnalyticsProvider.shared

    @State var global: GlobalResponse?

    var tripFilter: TripDetailsFilter? { tileFilter as? TripDetailsFilter }
    var predictionsNotYetAvailable: Bool { tileFilter is TileFilter.PredictionsNotYetAvailable }

    var leafFormat: LeafFormat { leaf.format(now: now, globalData: global) }

    var tiles: [TileData] { leafFormat.tileData(directionDestination: selectedDirection.destination) }
    var noPredictionsStatus: UpcomingFormat.NoTripsFormat? { leafFormat.noPredictionsStatus() }
    var isAllServiceDisrupted: Bool { leafFormat.isAllServiceDisrupted }
    var tileGroups: TileGroups {
        leaf.groupTiles(leafFormat: leafFormat, directionDestination: selectedDirection.destination)
    }

    /// A selected tile that shows an informational card instead of trip details. At most one tile is selected at a
    /// time, so selecting one of these clears the trip selection and vice versa.
    enum InfoTileSelection: Equatable {
        case predictionsNotAvailableYet
        case serviceGap(LeafFormat.Branched.BranchedBranchRow)
    }

    @State var tappedInfoTile: InfoTileSelection?
    @State var serviceEndedNextScheduleResponse: NextScheduleResponse?
    /// The ``tappedInfoTile`` stays selected until a trip is tapped or the tile is no longer shown
    func selectedInfoTile(in tileGroups: TileGroups) -> InfoTileSelection? {
        switch tappedInfoTile {
        case .predictionsNotAvailableYet: tileGroups.showPredictionsNotYetAvailable ? tappedInfoTile : nil
        case let .serviceGap(branch): tileGroups.serviceGaps.contains(branch) ? tappedInfoTile : nil
        case nil: tileGroups.initialServiceGap.map { .serviceGap($0) }
        }
    }

    var patternsHere: [RoutePattern] { leaf.routePatterns }
    var downstreamAlerts: [Shared.Alert] {
        if tripFilter == nil, !leaf.upcomingTrips.isEmpty {
            // The auto-applied trip filter has not been set yet. Do not show downstream alerts
            // until we know which trip is selected.
            []
        } else {
            leaf.alertsDownstream(
                routeId: selectedTrip?.routeId
                    ?? (leaf.lineOrRoute as? LineOrRoute.Route)?.route.id,
                tripId: tripFilter?.tripId
            )
        }
    }

    var displayAlerts: Shared.DisplayAlerts {
        DisplayAlerts.companion.forAlertsAtStop(alertsHere: leaf.alertsHere(tripId: tripFilter?.tripId),
                                                alertsDownstream: downstreamAlerts,
                                                includeElevatorAlerts: settingsCache.get(.stationAccessibility),
                                                includeParkingAlerts: settingsCache.get(.parkingAlerts),
                                                now: now)
    }

    var stop: Stop? { global?.getStop(stopId: stopId) }

    var routeAccents: TripRouteAccents { .init(route: leaf.lineOrRoute.sortRoute) }

    var selectedTrip: UpcomingTrip? { leaf.upcomingTrips.first(where: { $0.trip.id == tripFilter?.tripId }) }

    var selectedTripIsCancelled: Bool {
        selectedTrip?.isCancelled == true
    }

    @AccessibilityFocusState private var selectedDepartureFocus: String?
    private let cardFocusId = "_card"
    private let predictionsNotAvailableYetTileId = "_predictionsNotAvailableYet"

    init(
        stopId: String,
        routeStopFilter: RouteStopFilter,
        tileFilter: TileFilter?,
        setRouteStopFilter: @escaping (RouteStopFilter) -> Void,
        setTripFilter: @escaping (TripDetailsFilter?) -> Void,
        leaf: RouteCardData.Leaf,
        selectedDirection: Direction,
        favorite: Bool,
        now: EasternTimeInstant,
        errorBannerVM: IErrorBannerViewModel,
        mapVM: IMapViewModel,
        stopCentricVM: IStopCentricViewModel,
        schedulesRepository: ISchedulesRepository = RepositoryDI().schedules,
        navManager: NavigationManager,
    ) {
        self.stopId = stopId
        self.routeStopFilter = routeStopFilter
        self.tileFilter = tileFilter
        _tappedInfoTile = State(
            initialValue: tileFilter is TileFilter.PredictionsNotYetAvailable ? .predictionsNotAvailableYet : nil
        )
        self.setRouteStopFilter = setRouteStopFilter
        self.setTripFilter = setTripFilter
        self.leaf = leaf
        self.selectedDirection = selectedDirection
        self.favorite = favorite
        self.now = now
        self.errorBannerVM = errorBannerVM
        self.mapVM = mapVM
        self.stopCentricVM = stopCentricVM
        self.schedulesRepository = schedulesRepository
        self.navManager = navManager
    }

    var body: some View {
        let tileGroups = tileGroups
        let selectedInfoTile = selectedInfoTile(in: tileGroups)
        VStack(spacing: 16) {
            ScrollViewReader { view in
                if !isAllServiceDisrupted, !tiles.isEmpty || !tileGroups.serviceGaps.isEmpty {
                    departureTiles(view, tileGroups, selectedInfoTile)
                        .dynamicTypeSize(...DynamicTypeSize.accessibility3)
                        .onAppear {
                            if selectedInfoTile == .predictionsNotAvailableYet {
                                view.scrollTo(predictionsNotAvailableYetTileId)
                            } else if let id = tiles.first(where: { $0.isSelected(tripFilter: tripFilter) })?.id {
                                view.scrollTo(id)
                            }
                        }
                        .onChange(of: selectedInfoTile) { selection in
                            if selection == .predictionsNotAvailableYet {
                                view.scrollTo(predictionsNotAvailableYetTileId)
                            }
                        }
                        .onChange(of: tripFilter) { filter in
                            if let id = tiles.first(where: { $0.isSelected(tripFilter: filter) })?.id {
                                view.scrollTo(id)
                            }
                        }
                }
            }
            alertCards
            if isAllServiceDisrupted || displayAlerts.hasTakeover(now: now,
                                                                  isAllServiceDisrupted: isAllServiceDisrupted,
                                                                  tripId: tripFilter?.tripId) {
                EmptyView()
            } else if case let .serviceGap(branch) = selectedInfoTile {
                let status = (branch.format as? UpcomingFormat.NoTrips)?.noTripsFormat
                    ?? UpcomingFormat.NoTripsFormatServiceEndedToday()
                RouteStopNoTripCard(
                    status: status,
                    accentColor: routeAccents.color,
                    directionLabel: branch.headsign,
                    routeType: routeAccents.type,
                    now: now,
                    nextScheduleResponse: serviceEndedNextScheduleResponse
                )
                .accessibilityHeading(noPredictionsStatus != nil ? .h3 : .h4)
                .accessibilityFocused($selectedDepartureFocus, equals: cardFocusId)
                .task(id: branch) {
                    serviceEndedNextScheduleResponse = nil
                    guard status is UpcomingFormat.NoTripsFormatServiceEndedToday else { return }
                    let route = branch.route.map { LineOrRoute.Route(route: $0) as LineOrRoute } ?? leaf.lineOrRoute
                    let response = await fetchNextSchedule(route, selectedDirection)
                    if !Task.isCancelled { serviceEndedNextScheduleResponse = response }
                }
            } else if let noPredictionsStatus {
                RouteStopNoTripCard(
                    status: noPredictionsStatus,
                    accentColor: routeAccents.color,
                    directionLabel: selectedDirection.destination ?? selectedDirection.name ?? "",
                    routeType: routeAccents.type,
                    now: now,
                    nextScheduleResponse: nextScheduleResponse
                )
                .accessibilityHeading(.h3)
                .accessibilityFocused($selectedDepartureFocus, equals: cardFocusId)
            } else if selectedInfoTile == .predictionsNotAvailableYet {
                RouteStopIconCard(
                    accentColor: routeAccents.color,
                    details: Text(
                        "We don’t have predictions for later trips yet, but they’ll appear here closer to the time of service.",
                        comment: "Explanation for the predictions not available yet card on route stop"
                    ),
                    header: Text("Predictions not\navailable yet"),
                    icon: Image(.liveDataSlash),
                    iconPadding: 3
                )
                .accessibilityHeading(.h4)
            } else if selectedTripIsCancelled {
                RouteStopIconCard(
                    accentColor: routeAccents.color,
                    details: Text(
                        "This trip has been cancelled. We’re sorry for the inconvenience.",
                        comment: "Explanation for a cancelled trip on route stop"
                    ),
                    header: Text(
                        "Trip cancelled",
                        comment: "Header for a cancelled trip card on route stop"
                    ),
                    icon: routeSlashIcon(routeAccents.type)
                )
                .accessibilityHeading(.h4)
            } else {
                let tripPageFilter: TripDetailsPageFilter? = if let tripFilter {
                    .init(stopId: stopId, routeStopFilter: routeStopFilter, tripFilter: tripFilter)
                } else { nil }
                TripDetailsView(
                    tripFilter: tripPageFilter,
                    context: .routeStop,
                    now: now,
                    routeAccents: routeAccents,
                    onOpenAlertDetails: { alert in getAlertDetailsHandler(alert.id, spec: .downstream) },
                    errorBannerVM: errorBannerVM,
                    mapVM: mapVM,
                    navManager: navManager,
                )
            }
        }
        .global(
            $global,
            errorKey: .companion.fromSheetTypes(sheetTypes: [.routeStop], id: "RouteStopDeparturesView")
        )
        .onAppear {
            setViewportToStop()
            loadNextScheduleForStatus(noPredictionsStatus, selectedDirection)
        }
        .onChange(of: NextScheduleKeys(
            selectedDirection: selectedDirection,
            noPredictionStatus: noPredictionsStatus
        )) { keys in
            setViewportToStop()
            loadNextScheduleForStatus(keys.noPredictionStatus, keys.selectedDirection)
        }
        .onChange(of: selectedTripIsCancelled) { if $0 { setViewportToStop() } }
        .onChange(of: routeStopFilter) { _ in
            tappedInfoTile = predictionsNotYetAvailable ? .predictionsNotAvailableYet : nil
        }
        .onChange(of: predictionsNotYetAvailable) { selected in
            tappedInfoTile = selected ? .predictionsNotAvailableYet : nil
        }
        .onChange(of: tripFilter) { tripFilter in
            selectedDepartureFocus = tiles.first { $0.isSelected(tripFilter: tripFilter) }?.id ?? cardFocusId
        }
        .onReceive(inspection.notice) { inspection.visit(self, $0) }
        .ignoresSafeArea(.all)
        .enableInjection()
    }

    func loadNextScheduleForStatus(_ status: UpcomingFormat.NoTripsFormat?, _ selectedDirection: Direction) {
        Task {
            switch onEnum(of: status) {
            case .serviceEndedToday, .noSchedulesToday:
                nextScheduleResponse = await fetchNextSchedule(leaf.lineOrRoute, selectedDirection)
            case .subwayEarlyMorning, .predictionsUnavailable, .none:
                nextScheduleResponse = nil
            }
        }
    }

    func fetchNextSchedule(_ route: LineOrRoute, _ direction: Direction) async -> NextScheduleResponse? {
        let result = try? await schedulesRepository.getNextSchedule(
            route: route,
            stopId: stopId,
            directionId: direction.id,
            now: now,
        )
        return if case let .ok(response) = onEnum(of: result) { response.data } else { nil }
    }

    func setViewportToStop() {
        guard let stop else { return }
        viewportProvider.stopCenter(stop: stop)
    }

    @ViewBuilder
    func departureTile(
        _ tileData: TileData,
        _ view: ScrollViewProxy,
        _ selectedInfoTile: InfoTileSelection?,
        _ isLastTrip: Bool? = false
    )
        -> some View {
        DepartureTile(
            data: tileData,
            onTap: {
                tappedInfoTile = nil
                navManager.navigationStack.lastTripDetailsFilter = .init(
                    tripId: tileData.upcoming.trip.id,
                    vehicleId: tileData.upcoming.prediction?.vehicleId,
                    stopSequence: tileData.upcoming.stopSequence,
                    selectionLock: false,
                    isLastTrip: isLastTrip ?? false
                )
                analytics.tappedDeparture(
                    routeId: leaf.lineOrRoute.id,
                    stopId: leaf.stop.id,
                    pinned: favorite,
                    alert: displayAlerts.allAlerts.count > 0,
                    routeType: routeAccents.type,
                    noTrips: nil
                )
                view.scrollTo(tileData.id)
            },
            pillDecoration: pillDecoration(tileData: tileData),
            isSelected: selectedInfoTile == nil && tileData.isSelected(tripFilter: tripFilter)
        )
        .accessibilityFocused($selectedDepartureFocus, equals: tileData.id)
        .padding(.horizontal, 4)
    }

    @ViewBuilder
    func departureTiles(_ view: ScrollViewProxy, _ tileGroups: TileGroups, _ selectedInfoTile: InfoTileSelection?)
        -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(alignment: .top, spacing: 0) {
                ForEach(tileGroups.predicted, id: \.id) { tileData in
                    departureTile(tileData, view, selectedInfoTile)
                }
                if tileGroups.showPredictionsNotYetAvailable {
                    PredictionsNotAvailableYetTile(
                        onTap: {
                            tappedInfoTile = .predictionsNotAvailableYet
                            view.scrollTo(predictionsNotAvailableYetTileId)
                        },
                        isSelected: selectedInfoTile == .predictionsNotAvailableYet
                    )
                    .id(predictionsNotAvailableYetTileId)
                    .accessibilityFocused($selectedDepartureFocus, equals: predictionsNotAvailableYetTileId)
                    .padding(.horizontal, 4)
                }
                ForEach(tileGroups.trailing, id: \.id) { tileData in
                    departureTile(tileData, view, selectedInfoTile, true)
                }
                ForEach(tileGroups.serviceGaps, id: \.self) { branch in
                    ServiceGapTile(
                        branch: branch,
                        onTap: { tappedInfoTile = .serviceGap(branch) },
                        isSelected: selectedInfoTile == .serviceGap(branch)
                    )
                    .padding(.horizontal, 4)
                }
            }

            .padding(.horizontal, 12)
            .padding(.vertical, 1)
            .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func pillDecoration(tileData: TileData) -> DepartureTile.PillDecoration {
        if case .line = onEnum(of: leaf.lineOrRoute), let route = tileData.route {
            .onPrediction(route: route)
        } else {
            .none
        }
    }

    func getAlertDetailsHandler(_ alertId: String, spec: AlertCardSpec) {
        let line: Line? = switch onEnum(of: leaf.lineOrRoute) {
        case let .line(line): line.line
        default: nil
        }
        let routes = switch onEnum(of: leaf.lineOrRoute) {
        case let .line(line): Array(line.routes)
        case let .route(route): [route.route]
        }
        navManager.pushNavEntry(.alertDetails(
            alertId: alertId,
            line: spec == .elevator || spec == .parking ? nil : line,
            routes: spec == .elevator || spec == .parking ? nil : routes,
            stop: leaf.stop
        ))
        analytics.tappedAlertDetails(
            routeId: leaf.lineOrRoute.id,
            stopId: leaf.stop.id,
            alertId: alertId,
            elevator: spec == .elevator
        )
    }

    @ViewBuilder
    var alertCards: some View {
        let showNotAccessibleCard = settingsCache
            .get(.stationAccessibility) && !global.isStopBlocklisted(leaf.stop.parentStationId ?? leaf.stop.id) && !leaf
            .stop
            .isWheelchairAccessible
        if !displayAlerts.allAlerts.isEmpty || showNotAccessibleCard {
            AlertListContainer(displayAlerts: displayAlerts,
                               showNotAccessibleCard: showNotAccessibleCard,
                               now: now,
                               isAllServiceDisrupted: isAllServiceDisrupted,
                               routeIdMatcher: MatcherAnyOf(values: leaf.lineOrRoute.allRoutes.map(\.id)),
                               stopIdMatcher: MatcherData(value: stopId as NSString),
                               directionIdMatcher: MatcherData(value: .init(int: selectedDirection.id)),
                               tripId: tripFilter?.tripId,
                               routeAccents: routeAccents,
                               onRowTap: { id, spec in getAlertDetailsHandler(id, spec: spec) })

                .padding(.horizontal, 16)
        }
    }
}
