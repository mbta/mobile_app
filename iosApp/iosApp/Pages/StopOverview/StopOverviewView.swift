//
//  StopOverviewView.swift
//  iosApp
//
//  Created by Brady, Kayla on 6/20/24.
//  Copyright © 2024 MBTA. All rights reserved.
//

import Foundation
import OrderedCollections
import Shared
import SwiftPhoenixClient
import SwiftUI

struct StopOverviewView: View {
    @ObserveInjection var inject

    var filters: StopOverviewPageFilters

    var routeData: StopCentricViewModel.RouteData?
    var departureGroupingMode: DepartureGroupingMode
    var setDepartureGroupingMode: (DepartureGroupingMode) -> Void
    var setTimeOrderedRouteFilter: (Set<LineOrRoute.Id>) -> Void
    var alerts: AlertsStreamDataResponse?
    var favorites: Favorites?
    var global: GlobalResponse?
    var now: EasternTimeInstant

    var setRouteStopFilter: (RouteStopFilter?) -> Void
    var navCallbacks: NavigationCallbacks

    var errorBannerVM: IErrorBannerViewModel

    @ObservedObject var navManager: NavigationManager

    @EnvironmentObject var settingsCache: SettingsCache

    var analytics: Analytics = AnalyticsProvider.shared
    let inspection = Inspection<Self>()

    init(
        filters: StopOverviewPageFilters,
        routeData: StopCentricViewModel.RouteData?,
        departureGroupingMode: DepartureGroupingMode = .byRoute,
        setDepartureGroupingMode: @escaping (DepartureGroupingMode) -> Void = { _ in },
        setTimeOrderedRouteFilter: @escaping (Set<LineOrRoute.Id>) -> Void = { _ in },
        favorites: Favorites?,
        global: GlobalResponse?,
        now: EasternTimeInstant,
        setRouteStopFilter: @escaping (RouteStopFilter?) -> Void,
        navCallbacks: NavigationCallbacks,
        errorBannerVM: IErrorBannerViewModel,
        navManager: NavigationManager,
    ) {
        self.filters = filters
        self.routeData = routeData
        self.departureGroupingMode = departureGroupingMode
        self.setDepartureGroupingMode = setDepartureGroupingMode
        self.setTimeOrderedRouteFilter = setTimeOrderedRouteFilter
        self.favorites = favorites
        self.global = global
        self.now = now
        self.setRouteStopFilter = setRouteStopFilter
        self.navCallbacks = navCallbacks
        self.errorBannerVM = errorBannerVM
        self.navManager = navManager
    }

    var stopId: String { filters.stopId }

    var stop: Stop? {
        global?.getStop(stopId: stopId)
    }

    var stationAccessibility: Bool {
        settingsCache.get(.stationAccessibility) && !global.isStopBlocklisted(stop?.parentStationId ?? stopId)
    }

<<<<<<< HEAD
    var parking: Bool {
        settingsCache.get(.parkingAlerts) && !global.isStopBlocklisted(stop?.parentStationId ?? stopId)
    }

    var routeCardData: [RouteCardData]? {
=======
    var stopOverviewData: StopCentricViewModel.RouteDataStopOverview? {
>>>>>>> 6c8afc73f (feat(ios.StopOverviewPage): By time basic UX)
        if case let .stopOverview(data) = onEnum(of: routeData),
           data.filteredWith.stopId == stopId {
            data
        } else { nil }
    }

    var routeCardData: [RouteCardData]? { stopOverviewData?.routeCards }

<<<<<<< HEAD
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
=======
    var servedRoutes: [PillFilter] { if let routeCardData, let global {
        PillFilter.companion.fromRouteCards(routeCardData: routeCardData, global: global)
    } else {
        []
    }
>>>>>>> 6c8afc73f (feat(ios.StopOverviewPage): By time basic UX)
    }

    var body: some View {
        StopOverviewRoutesView(
            stop: stop,
            timeOrderedEnabled: settingsCache.get(.timeOrderedDepartures),
            departureGroupingMode: departureGroupingMode,
            data: stopOverviewData,
            setGroupingMode: setDepartureGroupingMode,
            servedRoutes: servedRoutes,
            errorBannerVM: errorBannerVM,
            now: now,
            globalData: global,
            favorites: favorites,
            navCallbacks: navCallbacks,
            pillCallbacks: PillCallbacks(
                onTapRoutePill: tapRoutePill,
                onClearFilter: { _ in
                    if departureGroupingMode == .byTime {
                        setTimeOrderedRouteFilter([])
                    } else {
                        setRouteStopFilter(nil)
                    }
                },
                multiSelection: departureGroupingMode == .byTime
                    ? stopOverviewData?.timeOrdered.selectedRouteIds : nil
            ),
            onTapRow: { filters in
                setRouteStopFilter(filters.routeStopFilter)
            },
            navManager: navManager,
            analytics: analytics
        )
        .onReceive(inspection.notice) { inspection.visit(self, $0) }
        .enableInjection()
    }

    func tapRoutePill(_ filterBy: PillFilter) {
        let filterId = switch onEnum(of: filterBy) {
        case let .byLine(line):
            line.id
        case let .byRoute(route):
            route.id
        }

        guard let routeCardData,
              let route = routeCardData.first(where: { $0.lineOrRoute.id == filterId }) else { return }
        analytics.tappedRouteFilter(routeId: route.lineOrRoute.id, stopId: stopId)
        if departureGroupingMode == .byTime, let timeOrdered = stopOverviewData?.timeOrdered {
            let pill = PillFilter.companion.from(lineOrRoute: route.lineOrRoute, global: global)
            setTimeOrderedRouteFilter(TimeOrderedDepartures.companion.toggledRouteFilter(
                departures: timeOrdered,
                pillFilter: pill
            ))
            return
        }
        let defaultDirectionId = route.stopData.flatMap { stopData in
            stopData.data.map(\.direction.id)
        }.min() ?? 0
        setRouteStopFilter(.init(routeId: filterId, directionId: defaultDirectionId))
    }
}
