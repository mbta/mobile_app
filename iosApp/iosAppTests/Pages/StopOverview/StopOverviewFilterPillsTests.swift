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
