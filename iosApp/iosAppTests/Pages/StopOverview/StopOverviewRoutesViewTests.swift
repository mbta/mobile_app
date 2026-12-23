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
    @MainActor func testFavoritesReachFilterPills() throws {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let routes = [objects.route(), objects.route()]
        let now = EasternTimeInstant.now()
        let cards = routes.map { route in
            RouteCardData(
                lineOrRoute: .route(route),
                stopData: [.init(route: route, stop: stop, data: [
                    RouteCardData.Leaf(
                        lineOrRoute: .route(route),
                        stop: stop,
                        direction: .init(directionId: 0, route: route),
                        routePatterns: [],
                        stopIds: [stop.id],
                        upcomingTrips: [],
                        alertsHere: [],
                        allDataLoaded: true,
                        hasSchedulesToday: true,
                        subwayServiceStartTime: nil,
                        alertsDownstream: [],
                        context: .stopOverview
                    ),
                ])],
                at: now
            )
        }
        let global = GlobalResponse(objects: objects)
        loadKoinMocks(objects: objects)
        let sut = StopOverviewRoutesView(
            stop: stop,
            departureGroupingMode: .byTime,
            data: .init(
                filteredWith: .init(stopId: stop.id),
                routeCards: cards,
                timeOrdered: TimeOrderedDepartures.companion.build(
                    routeCards: cards, selectedRouteIds: [],
                    favorites: [RouteStopDirection(route: routes[1].id, stop: stop.id, direction: 0)],
                    globalData: global, now: now
                )
            ),
            servedRoutes: PillFilter.companion.fromRouteCards(routeCardData: cards, global: global),
            errorBannerVM: MockErrorBannerViewModel(),
            now: now,
            globalData: global,
            favorites: .init(routeStopDirection: [
                RouteStopDirection(route: routes[1].id, stop: stop.id, direction: 0): FavoriteSettings(),
            ]),
            navCallbacks: .companion.empty,
            navManager: .init()
        ).withFixedSettings([:])
        let pills = try sut.inspect().find(StopOverviewFilterPills.self).findAll(RoutePill.self)
        XCTAssertEqual(try pills[0].actualView().route, routes[1])
        XCTAssertEqual(try pills.map { try $0.actualView().isFavorite }, [true, false])
    }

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
        try enabled.inspect().find(button: "By time").tap()
        XCTAssertEqual(selectedMode, .byTime)
    }

    @MainActor func testShowsTimeOrderedDepartures() throws {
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
            favorites: [],
            globalData: global,
            now: now
        )
        loadKoinMocks(objects: objects)

        let navManager = NavigationManager(navigationStack: [.stopOverview(stopId: stop.id)])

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
            navManager: .init(navigationStack: [.stopOverview(stopId: stop.id)])
        ).withFixedSettings([:])

        XCTAssertNotNil(try sut.inspect().find(text: "3 min"))
        XCTAssertNotNil(try sut.inspect().find(text: "Watertown Yard"))
    }
}
