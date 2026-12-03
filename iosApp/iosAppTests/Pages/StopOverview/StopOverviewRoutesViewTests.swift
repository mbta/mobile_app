//
//  StopOverviewRoutesViewTests.swift
//  iosAppTests
//

@testable import iosApp
import Shared
import SwiftUI
import ViewInspector
import XCTest

final class StopOverviewRoutesViewTests: XCTestCase {
    @MainActor func testFilterPillCallbacks() throws {
        let objects = ObjectCollectionBuilder()
        let route1 = objects.route { $0.shortName = "57" }
        let route2 = objects.route { $0.shortName = "66" }
        let stop = objects.stop { _ in }
        let now = EasternTimeInstant.now()
        let filters = StopOverviewPageFilters(stopId: stop.id)
        loadKoinMocks(objects: objects)
        var tapped: [LineOrRoute.Id] = []
        var clearCount = 0

        let sut = StopOverviewRoutesView(
            stop: stop,
            departureGroupingMode: .byTime,
            data: .init(
                filteredWith: filters,
                routeCards: [],
                timeOrdered: TimeOrderedDepartures.companion.empty()
            ),
            servedRoutes: [
                PillFilter.ByRoute(route: route1, line: nil),
                PillFilter.ByRoute(route: route2, line: nil),
            ],
            errorBannerVM: MockErrorBannerViewModel(),
            now: now,
            globalData: .init(objects: objects),
            navCallbacks: .companion.empty,
            pillCallbacks: .init(
                onTapRoutePill: { tapped.append($0.id) },
                onClearFilter: { _ in clearCount += 1 },
                multiSelection: []

            ),
            navManager: .init()
        ).withFixedSettings([:])

        XCTAssertThrowsError(try sut.inspect().find(button: "All"))
        let pills = try sut.inspect().find(StopOverviewFilterPills.self).findAll(RoutePill.self)
        try pills[0].callOnTapGesture()
        XCTAssertEqual(tapped, [route1.id])
    }

    @MainActor func testDepartureGroupingToggleVisibilityAndCallback() throws {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        loadKoinMocks(objects: objects)
        var selectedMode: DepartureGroupingMode?

        let enabled = StopOverviewRoutesView(
            stop: stop,
            timeOrderedEnabled: true,
            departureGroupingMode: .byRoute,
            data: .init(
                filteredWith: .init(stopId: stop.id),
                routeCards: [],
                timeOrdered: TimeOrderedDepartures.companion.empty()
            ),
            setGroupingMode: { selectedMode = $0 },
            errorBannerVM: MockErrorBannerViewModel(),
            now: .now(),
            globalData: .init(objects: objects),
            navCallbacks: .companion.empty,
            navManager: .init()
        ).withFixedSettings([:])
        XCTAssertNotNil(try enabled.inspect().find(text: "By route"))
        XCTAssertNotNil(try enabled.inspect().find(text: "By time"))
        try enabled.inspect().find(ViewType.Picker.self).select(value: DepartureGroupingMode.byTime)
        XCTAssertEqual(selectedMode, .byTime)
    }

    @MainActor func testShowsAndOpensTimeOrderedDepartures() throws {
        let objects = ObjectCollectionBuilder()
        let now = EasternTimeInstant.now()
        let route = objects.route {
            $0.type = .bus
            $0.shortName = "57"
            $0.directionNames = ["Outbound", "Inbound"]
            $0.directionDestinations = ["Watertown", "Kenmore"]
        }
        let stop = objects.stop { _ in }
        let trip = objects.trip {
            $0.routeId = route.id.idText
            $0.headsign = "Watertown Yard"
        }
        let prediction = objects.prediction {
            $0.trip = trip
            $0.stopId = stop.id
            $0.stopSequence = 4
            $0.departureTime = now.plus(minutes: 3)
        }
        let leaf = RouteCardData.Leaf(
            lineOrRoute: .route(route),
            stop: stop,
            direction: .init(directionId: 0, route: route),
            routePatterns: [],
            stopIds: [stop.id],
            upcomingTrips: [.init(trip: trip, prediction: prediction)],
            alertsHere: [],
            allDataLoaded: true,
            hasSchedulesToday: true,
            subwayServiceStartTime: nil,
            alertsDownstream: [],
            context: .stopOverview
        )
        let cards = [RouteCardData(
            lineOrRoute: .route(route),
            stopData: [.init(route: route, stop: stop, data: [leaf])],
            at: now
        )]
        let global = GlobalResponse(objects: objects)
        let departures = TimeOrderedDepartures.companion.build(
            routeCards: cards,
            selectedRouteIds: [],
            favoriteRouteIds: [],
            globalData: global,
            now: now
        )
        loadKoinMocks(objects: objects)
        var opened: RouteStopPageFilters?
        let sut = StopOverviewRoutesView(
            stop: stop,
            timeOrderedEnabled: true,
            departureGroupingMode: .byTime,
            data: .init(
                filteredWith: .init(stopId: stop.id),
                routeCards: cards,
                timeOrdered: departures
            ),
            errorBannerVM: MockErrorBannerViewModel(),
            now: now,
            globalData: global,
            navCallbacks: .companion.empty,
            onTapRow: { opened = $0 },
            navManager: .init(navigationStack: [.stopOverview(stopId: stop.id)])
        ).withFixedSettings([:])

        XCTAssertNotNil(try sut.inspect().find(text: "3 min"))
        try sut.inspect().find(text: "Watertown Yard").find(ViewType.Button.self, relation: .parent).tap()
        XCTAssertEqual(opened, RouteStopPageFilters(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tripFilter: .init(tripId: trip.id, vehicleId: nil, stopSequence: 4, selectionLock: false)
        ))
    }
}
