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
    var tripFilter: TripDetailsFilter?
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

    var leafFormat: LeafFormat { leaf.format(now: now, globalData: global) }

    var tiles: [TileData] { leafFormat.tileData(directionDestination: selectedDirection.destination) }
    var noPredictionsStatus: UpcomingFormat.NoTripsFormat? { leafFormat.noPredictionsStatus() }
    var isAllServiceDisrupted: Bool { leafFormat.isAllServiceDisrupted }
    var showPredictionsNotAvailableYet: Bool { leaf.hasLaterTripsWithoutPredictions(tiles: tiles) }
    @State var predictionsNotAvailableYetSelected = false

    var patternsHere: [RoutePattern] { leaf.routePatterns }
    var displayAlerts: Shared.DisplayAlerts {
        DisplayAlerts.companion.forAlertsAtStop(alertsHere: leaf.alertsHere(tripId: tripFilter?.tripId),
                                                alertsDownstream: leaf.alertsDownstream(tripId: tripFilter?.tripId),
                                                includeElevatorAlerts: settingsCache.get(.stationAccessibility),
                                                includeParkingAlerts: settingsCache.get(.parkingAlerts),
                                                now: now)
    }

    var stop: Stop? { global?.getStop(stopId: stopId) }

    var routeAccents: TripRouteAccents { .init(route: leaf.lineOrRoute.sortRoute) }

    var selectedTripIsCancelled: Bool {
        if let tripFilter {
            leaf.upcomingTrips.contains { upcoming in
                upcoming.trip.id == tripFilter.tripId && upcoming.isCancelled
            }
        } else {
            false
        }
    }

    @AccessibilityFocusState private var selectedDepartureFocus: String?
    private let cardFocusId = "_card"
    private let predictionsNotAvailableYetTileId = "_predictionsNotAvailableYet"

    init(
        stopId: String,
        routeStopFilter: RouteStopFilter,
        tripFilter: TripDetailsFilter?,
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
        self.tripFilter = tripFilter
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
        VStack(spacing: 16) {
            ScrollViewReader { view in
                if !isAllServiceDisrupted, !tiles.isEmpty {
                    departureTiles(view)
                        .dynamicTypeSize(...DynamicTypeSize.accessibility3)
                        .onAppear { if let id = tiles.first(where: { $0.isSelected(tripFilter: tripFilter) })?.id {
                            view.scrollTo(id)
                        } }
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
            } else if predictionsNotAvailableYetSelected {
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
        .onChange(of: routeStopFilter) { _ in predictionsNotAvailableYetSelected = false }
        .onChange(of: showPredictionsNotAvailableYet) { _ in predictionsNotAvailableYetSelected = false }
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
                let result = try? await schedulesRepository.getNextSchedule(
                    route: leaf.lineOrRoute,
                    stopId: stopId,
                    directionId: selectedDirection.id,
                    now: now,
                )
                switch onEnum(of: result) {
                case let .ok(result): nextScheduleResponse = result.data
                case .error, .none: nextScheduleResponse = nil
                }
            case .subwayEarlyMorning, .predictionsUnavailable, .none:
                nextScheduleResponse = nil
            }
        }
    }

    func setViewportToStop() {
        guard let stop else { return }
        viewportProvider.stopCenter(stop: stop)
    }

    @ViewBuilder
    func departureTiles(_ view: ScrollViewProxy) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(alignment: .top, spacing: 0) {
                ForEach(tiles, id: \.id) { tileData in
                    DepartureTile(
                        data: tileData,
                        onTap: {
                            predictionsNotAvailableYetSelected = false
                            navManager.navigationStack.lastTripDetailsFilter = .init(
                                tripId: tileData.upcoming.trip.id,
                                vehicleId: tileData.upcoming.prediction?.vehicleId,
                                stopSequence: tileData.upcoming.stopSequence,
                                selectionLock: false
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
                        isSelected: !predictionsNotAvailableYetSelected && tileData.isSelected(tripFilter: tripFilter)
                    )
                    .accessibilityFocused($selectedDepartureFocus, equals: tileData.id)
                    .padding(.horizontal, 4)
                }
                if showPredictionsNotAvailableYet {
                    PredictionsNotAvailableYetTile(
                        onTap: {
                            predictionsNotAvailableYetSelected = true
                            view.scrollTo(predictionsNotAvailableYetTileId)
                        },
                        isSelected: predictionsNotAvailableYetSelected
                    )
                    .id(predictionsNotAvailableYetTileId)
                    .accessibilityFocused($selectedDepartureFocus, equals: predictionsNotAvailableYetTileId)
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
