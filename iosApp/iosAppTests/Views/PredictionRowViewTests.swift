//
//  PredictionRowViewTests.swift
//  iosAppTests
//
//  Created by Horn, Melody on 2024-09-10.
//  Copyright © 2024 MBTA. All rights reserved.
//

@testable import iosApp
import Shared
import SwiftUI
import ViewInspector
import XCTest

final class PredictionRowViewTests: XCTestCase {
    func testFavoritePillInheritsWarningAndPrefersItsOwnWarning() throws {
        let objects = ObjectCollectionBuilder()
        let route = objects.route { $0.type = .bus }
        for ownWarning in [nil, "alert-large-bus-issue"] {
            let sut = PredictionRowView(
                predictions: UpcomingFormat.NoTrips(
                    noTripsFormat: UpcomingFormat.NoTripsFormatPredictionsUnavailable(),
                    warningAlert: ownWarning.map { .init(iconName: $0) }
                ),
                pillDecoration: .onRow(
                    lineOrRoute: LineOrRoute.Route(route: route),
                    isFavorite: true,
                    warningAlertIconName: "alert-large-green-issue"
                ),
                destination: { Text("Destination") }
            )
            let pill = try sut.inspect().find(RoutePill.self).actualView()
            XCTAssertTrue(pill.isFavorite)
            XCTAssertEqual(pill.warningAlertIconName, ownWarning ?? "alert-large-green-issue")
            XCTAssertNotNil(try sut.inspect().find(viewWithAccessibilityLabel: "Alert"))
        }
    }

    func testWarningAlert() throws {
        let sut = PredictionRowView(
            predictions: UpcomingFormat.NoTrips(
                noTripsFormat: UpcomingFormat.NoTripsFormatPredictionsUnavailable(),
                warningAlert: .init(iconName: "alert-large-bus-issue")
            ),
            pillDecoration: .none,
            destination: { EmptyView() }
        )

        XCTAssertEqual(try sut.inspect().find(ViewType.Image.self).actualImage().name(), "alert-large-bus-issue")
        XCTAssertEqual(try sut.inspect().find(ViewType.Image.self).accessibilityLabel().string(), "Alert")
    }
}
