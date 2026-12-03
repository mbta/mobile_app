//
//  StopOverviewRoutesView.swift
//  iosApp
//

import Foundation
import OrderedCollections
import Shared
import SwiftPhoenixClient
import SwiftUI

struct PillCallbacks {
    var onTapRoutePill: (PillFilter) -> Void
    var onClearFilter: ((RouteStopFilter?) -> Void)?
    var multiSelection: Set<LineOrRoute.Id>?

    init(
        onTapRoutePill: @escaping (PillFilter) -> Void = { _ in },
        onClearFilter: ((RouteStopFilter?) -> Void)? = nil,
        multiSelection: Set<LineOrRoute.Id>? = nil
    ) {
        self.onTapRoutePill = onTapRoutePill
        self.onClearFilter = onClearFilter
        self.multiSelection = multiSelection
    }
}

struct StopOverviewRoutesView: View {
    @ObserveInjection var inject

    var stop: Stop?
    var timeOrderedEnabled: Bool
    var departureGroupingMode: DepartureGroupingMode
    var data: StopCentricViewModel.RouteDataStopOverview?
    var setGroupingMode: (DepartureGroupingMode) -> Void
    var servedRoutes: [PillFilter]
    var errorBannerVM: IErrorBannerViewModel
    var now: EasternTimeInstant
    var globalData: GlobalResponse?
    var favorites: Favorites?
    var navCallbacks: NavigationCallbacks
    var pillCallbacks: PillCallbacks
    var onTapRow: (RouteStopPageFilters) -> Void
    var navManager: NavigationManager
    var analytics: Analytics

    @EnvironmentObject var settingsCache: SettingsCache

    var stopId: String { stop?.id ?? "" }
    var stationAccessibility: Bool {
        settingsCache.get(.stationAccessibility) && !globalData.isStopBlocklisted(stop?.parentStationId ?? stopId)
    }

    var stopLevelAlerts: [Shared.Alert]? {
        if let routeCardData {
            routeCardData.flatMap { routeCardData in routeCardData.stopData.flatMap { stopData in
                (stationAccessibility ? stopData.elevatorAlerts : []) + (parking ? stopData.parkingAlerts : [])
            } }.removingDuplicates()
        } else {
            nil
        }
    }

    var hasAccessibilityWarning: Bool {
        stationAccessibility && stop?.isWheelchairAccessible == false
    }

    var hasPillFilters: Bool { servedRoutes.count > 1 }

    init(
        stop: Stop?,
        timeOrderedEnabled: Bool = false,
        departureGroupingMode: DepartureGroupingMode = .byRoute,
        data: StopCentricViewModel.RouteDataStopOverview?,
        setGroupingMode: @escaping (DepartureGroupingMode) -> Void = { _ in },
        servedRoutes: [PillFilter] = [],
        errorBannerVM: IErrorBannerViewModel,
        now: EasternTimeInstant,
        globalData: GlobalResponse?,
        favorites: Favorites? = nil,
        navCallbacks: NavigationCallbacks,
        pillCallbacks: PillCallbacks = .init(),
        onTapRow: @escaping (RouteStopPageFilters) -> Void = { _ in },
        navManager: NavigationManager,
        analytics: Analytics = AnalyticsProvider.shared
    ) {
        self.stop = stop
        self.timeOrderedEnabled = timeOrderedEnabled
        self.departureGroupingMode = departureGroupingMode
        self.data = data
        self.setGroupingMode = setGroupingMode
        self.servedRoutes = servedRoutes
        self.errorBannerVM = errorBannerVM
        self.now = now
        self.globalData = globalData
        self.favorites = favorites
        self.navCallbacks = navCallbacks
        self.pillCallbacks = pillCallbacks
        self.onTapRow = onTapRow
        self.navManager = navManager
        self.analytics = analytics
    }
    
    var parking: Bool {
        settingsCache.get(.parkingAlerts) && !global.isStopBlocklisted(stop?.parentStationId ?? stopId)
    }


    var body: some View {
        ZStack {
            Color.fill2.ignoresSafeArea(.all)
            VStack(spacing: 0) {
                VStack(spacing: 0) {
                    SheetHeader(
                        title: stop?.name ?? "Invalid Stop",
                        buttonColor: .deemphasized,
                        buttonTextColor: .fill2,
                        navCallbacks: navCallbacks
                    ).padding(.bottom, hasPillFilters ? 4 : 16)
                    ChannelDebugView {
                        Text(verbatim: "stop id: \(stopId)")
                    }
                    if timeOrderedEnabled, data != nil {
                        Picker("Departure grouping", selection: Binding(
                            get: { departureGroupingMode },
                            set: setGroupingMode
                        )) {
                            Text("By route").tag(DepartureGroupingMode.byRoute)
                            Text("By time").tag(DepartureGroupingMode.byTime)
                        }
                        .pickerStyle(.segmented)
                        .padding(.horizontal, 15)
                        .padding(.bottom, 8)
                    }
                    ErrorBanner(errorBannerVM, padding: [
                        .init([.horizontal], 16),
                        .init([.top], hasPillFilters ? 8 : 0),
                        .init([.bottom], hasPillFilters ? 8 : 16)
                    ])
                    if hasPillFilters {
                        StopOverviewFilterPills(
                            servedRoutes: servedRoutes,
                            tapRoutePill: pillCallbacks.onTapRoutePill,
                            filter: nil,
                            setFilter: pillCallbacks.onClearFilter ?? { _ in },
                            multiSelection: pillCallbacks.multiSelection
                        ).padding(.bottom, 10)
                    }
                }
                .border(Color.halo.opacity(0.15), width: 2)

                ZStack {
                    Color.fill1.ignoresSafeArea(.all)
                    ScrollView {
                        LazyVStack(spacing: 0) {
                            if let stopLevelAlerts, !stopLevelAlerts.isEmpty {
                                                           let displayAlerts: DisplayAlerts = .init(highPriority: stopLevelAlerts.map { alert in
                                                               DisplayAlert(alert: alert, isDownstream: false)
                                                           },
                                                           lowPriority: [])
                                                           AlertListContainer(displayAlerts: displayAlerts,
                                                                              showNotAccessibleCard: false,
                                                                              now: now,
                                                                              isAllServiceDisrupted: false,
                                                                              routeIdMatcher: MatcherWildcard(),
                                                                              stopIdMatcher: MatcherData(value: stopId as NSString),
                                                                              directionIdMatcher: MatcherWildcard(),
                                                                              tripId: nil,
                                                                              routeAccents: .init(),
                                                                              onRowTap: { id, _ in
                                                                                  navManager.pushNavEntry(.alertDetails(
                                                                                      alertId: id,
                                                                                      line: nil,
                                                                                      routes: nil,
                                                                                      stop: stop
                                                                                  ))
                                                                                  analytics.tappedAlertDetails(
                                                                                      routeId: nil,
                                                                                      stopId: stopId,
                                                                                      alertId: id,
                                                                                      elevator: true
                                                                                  )
                                                                              })
                                                                              .padding(.horizontal, 16)
                                                                              .padding(.bottom, 16)

                                                       } else if hasAccessibilityWarning {
                                                           NotAccessibleCard()
                                                               .standaloneStyling()
                                                               .padding(.horizontal, 16)
                                                               .padding(.bottom, 16)
                                                       }

                            if let data, let globalData {
                                if departureGroupingMode == .byTime {
                                    timeOrderedBody(data.timeOrdered)
                                } else {
                                    ForEach(data.routeCards, id: \.lineOrRoute.id) { routeCardData in
                                        RouteCard(
                                            cardData: routeCardData,
                                            global: globalData,
                                            now: now,
                                            isFavorite: { favorites?.isFavorite($0) ?? false },
                                            pushNavEntry: { entry in navManager.pushNavEntry(entry) },
                                            showStopHeader: false
                                        )
                                        .padding(.top, 2)
                                        .padding(.horizontal, 16)
                                        .padding(.bottom, 14)
                                    }
                                }
                            } else {
                                loadingBody()
                            }
                        }
                    }
                    .padding(.top, 16)
                }
            }
        }
        .enableInjection()
    }

    @ViewBuilder private func timeOrderedBody(_ data: TimeOrderedDepartures) -> some View {
        ForEach(data.departures, id: \.id) { departure in
            let filters = departure.routeStopPageFilters
            timeOrderedRow(
                headsign: departure.headsign,
                predictions: .Some(trip: departure.formatted, warningAlert: nil),
                route: departure.route,
                filters: filters
            )
        }

        if data.laterPredictionsUnavailable {
            Text("Later predictions not available yet")
                .font(Typography.footnote)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 16)
                .padding(.bottom, 14)
        }

        if !data.noDepartures.isEmpty {
            Text("No upcoming departures")
                .font(Typography.headlineBold)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 16)
                .padding(.bottom, 14)
            ForEach(data.noDepartures, id: \.id) { item in
                let filters = RouteStopPageFilters(
                    stopId: item.stop.id,
                    routeStopFilter: .init(routeId: item.lineOrRoute.id, directionId: item.direction.id),
                    tripFilter: nil
                )
                switch onEnum(of: item.format) {
                case let .single(single):
                    timeOrderedRow(
                        headsign: single.headsign ?? item.direction.destination ?? "",
                        predictions: single.format,
                        route: single.route ?? item.lineOrRoute.sortRoute,
                        filters: filters
                    )
                case let .branched(branched):
                    ForEach(branched.branchRows) { branch in
                        timeOrderedRow(
                            headsign: branch.headsign,
                            predictions: branch.format,
                            route: branch.route ?? item.lineOrRoute.sortRoute,
                            filters: filters
                        )
                    }
                }
            }
        }
    }

    private func timeOrderedRow(
        headsign: String,
        predictions: UpcomingFormat,
        route: Route,
        filters: RouteStopPageFilters
    ) -> some View {
        SheetNavigationLink(
            value: .routeStop(
                stopId: filters.stopId,
                routeStopFilter: filters.routeStopFilter,
                tripFilter: filters.tripFilter
            ),
            action: { entry in
                navManager.pushNavEntry(entry)
                onTapRow(filters)
            },
            showChevron: true
        ) {
            HeadsignRowView(headsign: headsign, predictions: predictions, pillDecoration: .onRow(route: route))
        }
        .tint(.fill3)
        .padding(.horizontal, 16)
        .padding(.bottom, 14)
        .accessibilityHint(Text("Open for more arrivals"))
    }

    @ViewBuilder private func loadingBody() -> some View {
        let placeholderCards = LoadingPlaceholders.shared.stopOverviewRouteCards()
        VStack(spacing: 0) {
            ForEach(placeholderCards, id: \.id) { card in
                RouteCard(
                    cardData: card,
                    global: globalData,
                    now: now,
                    isFavorite: { _ in false },
                    pushNavEntry: { _ in },
                    showStopHeader: false
                )
                .padding(.horizontal, 16)
                .padding(.bottom, 16)
            }
        }.loadingPlaceholder()
    }
}
