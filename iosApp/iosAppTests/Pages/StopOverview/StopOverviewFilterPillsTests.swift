//
//  StopOverviewFilterPillsTests.swift
//  iosAppTests
//
//  Created by Simon, Emma on 4/17/24.
//  Copyright © 2024 MBTA. All rights reserved.
//

@testable import iosApp
import Shared
import SwiftUI
import ViewInspector
import XCTest

final class StopOverviewFilterPillsTests: XCTestCase {
    func testFavoritesFirst() throws {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let routes = (0 ..< 4).map { _ in objects.route() }
        let line = objects.line()
        let lineOrRoutes: [LineOrRoute] = [
            .route(routes[0]), .route(routes[1]), .line(line, [routes[2]]), .route(routes[3]),
        ]
        let now = EasternTimeInstant.now()
        let cards = lineOrRoutes.map { lineOrRoute in
            let leaf = RouteCardData.Leaf(
                lineOrRoute: lineOrRoute,
                stop: stop,
                direction: .init(directionId: 0, route: lineOrRoute.sortRoute),
                routePatterns: [],
                stopIds: [stop.id],
                upcomingTrips: [],
                alertsHere: [],
                allDataLoaded: true,
                hasSchedulesToday: true,
                subwayServiceStartTime: nil,
                alertsDownstream: [],
                context: .stopOverview
            )
            return RouteCardData(
                lineOrRoute: lineOrRoute,
                stopData: [.init(lineOrRoute: lineOrRoute, stop: stop, data: [leaf])],
                at: now
            )
        }
        let sut = StopOverviewFilterPills(
            servedRoutes: PillFilter.companion.fromRouteCards(
                routeCardData: cards,
                global: GlobalResponse(objects: objects)
            ),
            tapRoutePill: { _ in },
            filter: nil,
            setFilter: { _ in },
            multiSelection: [routes[0].id, line.id],
            routeCards: cards,
            favorites: .init(routeStopDirection: [
                RouteStopDirection(route: routes[1].id, stop: stop.id, direction: 0): FavoriteSettings(),
                RouteStopDirection(route: line.id, stop: stop.id, direction: 0): FavoriteSettings(),
                RouteStopDirection(route: routes[3].id, stop: "another-stop", direction: 0): FavoriteSettings(),
            ])
        )

        let pills = try sut.inspect().findAll(RoutePill.self)
        XCTAssertEqual(try pills.map { try $0.actualView().isFavorite }, [true, true, false, false])
        XCTAssertEqual(try pills.map { try $0.actualView().isActive }, [false, true, true, false])
        XCTAssertEqual(try pills[0].actualView().route, routes[1])
        XCTAssertEqual(try pills[1].actualView().line, line)
        XCTAssertEqual(try pills[2].actualView().route, routes[0])
        XCTAssertEqual(try pills[3].actualView().route, routes[3])
    }

    func testRoutePillsDisplay() throws {
        let objects = ObjectCollectionBuilder()
        let route1 = objects.route()
        let route2 = objects.route()
        let sut = StopOverviewFilterPills(
            servedRoutes: [PillFilter.ByRoute(route: route1, line: nil), PillFilter.ByRoute(route: route2, line: nil)],
            tapRoutePill: { _ in },
            filter: nil,
            setFilter: { _ in }
        )

        let pills = try sut.inspect().findAll(RoutePill.self)
        XCTAssertEqual(pills.count, 2)
        XCTAssertEqual(try pills.first?.actualView().route, route1)
    }

    func testRoutePillsWithFilter() throws {
        let objects = ObjectCollectionBuilder()
        let route1 = objects.route()
        let route2 = objects.route()
        let sut = StopOverviewFilterPills(
            servedRoutes: [PillFilter.ByRoute(route: route1, line: nil), PillFilter.ByRoute(route: route2, line: nil)],
            tapRoutePill: { _ in },
            filter: .init(routeId: route1.id, directionId: 0),
            setFilter: { _ in }
        )

        let pills = try sut.inspect().findAll(RoutePill.self)
        XCTAssertTrue(try XCTUnwrap(try pills.first?.actualView().isActive))
        XCTAssertFalse(try XCTUnwrap(try pills.last?.actualView().isActive))
    }

    func testMultipleSelectedRoutesAndClear() throws {
        let objects = ObjectCollectionBuilder()
        let route1 = objects.route()
        let route2 = objects.route()
        let route3 = objects.route()
        var cleared = false
        let sut = StopOverviewFilterPills(
            servedRoutes: [
                PillFilter.ByRoute(route: route1, line: nil),
                PillFilter.ByRoute(route: route2, line: nil),
                PillFilter.ByRoute(route: route3, line: nil),
            ],
            tapRoutePill: { _ in },
            filter: nil,
            setFilter: { filter in
                XCTAssertNil(filter)
                cleared = true
            },
            multiSelection: [route1.id, route2.id]
        )

        let pills = try sut.inspect().findAll(RoutePill.self)
        XCTAssertEqual(pills.count, 3)
        XCTAssertTrue(try pills[0].actualView().isActive)
        XCTAssertTrue(try pills[1].actualView().isActive)
        XCTAssertFalse(try pills[2].actualView().isActive)
        try sut.inspect().find(button: "All").tap()
        XCTAssertTrue(cleared)
    }

    func testEmptyMultiSelectionShowsAllRoutesWithoutClearButton() throws {
        let objects = ObjectCollectionBuilder()
        let sut = StopOverviewFilterPills(
            servedRoutes: [
                PillFilter.ByRoute(route: objects.route(), line: nil),
                PillFilter.ByRoute(route: objects.route(), line: nil),
            ],
            tapRoutePill: { _ in },
            filter: nil,
            setFilter: { _ in },
            multiSelection: []
        )

        let pills = try sut.inspect().findAll(RoutePill.self)
        XCTAssertEqual(pills.count, 2)
        XCTAssertTrue(try pills[0].actualView().isActive)
        XCTAssertTrue(try pills[1].actualView().isActive)
        XCTAssertThrowsError(try sut.inspect().find(button: "All"))
    }

    func testRoutePillTap() throws {
        let objects = ObjectCollectionBuilder()
        let route1 = objects.route()
        let route2 = objects.route()
        let tapExpectation = XCTestExpectation()
        let sut = StopOverviewFilterPills(
            servedRoutes: [PillFilter.ByRoute(route: route1, line: nil), PillFilter.ByRoute(route: route2, line: nil)],
            tapRoutePill: { filter in
                tapExpectation.fulfill()
                guard case let .byRoute(route) = onEnum(of: filter) else {
                    XCTFail("Filter was not by route")
                    return
                }
                XCTAssertEqual(route.route, route2)
            },
            filter: nil,
            setFilter: { _ in }
        )

        let pills = try sut.inspect().findAll(RoutePill.self)
        try pills.last?.callOnTapGesture()
        wait(for: [tapExpectation])
    }

    func testLinePillTap() throws {
        let objects = ObjectCollectionBuilder()
        let route1 = objects.route()
        let route2 = objects.route()
        let line = objects.line()
        let tapExpectation = XCTestExpectation()
        let sut = StopOverviewFilterPills(
            servedRoutes: [
                PillFilter.ByRoute(route: route1, line: nil),
                PillFilter.ByRoute(route: route2, line: nil),
                PillFilter.ByLine(line: line),
            ],
            tapRoutePill: { filter in
                tapExpectation.fulfill()
                guard case let .byLine(selected) = onEnum(of: filter) else {
                    XCTFail("Filter was not by line")
                    return
                }
                XCTAssertEqual(selected.line, line)
            },
            filter: nil,
            setFilter: { _ in }
        )

        let pills = try sut.inspect().findAll(RoutePill.self)
        try pills.last?.callOnTapGesture()
        wait(for: [tapExpectation])
    }
}
