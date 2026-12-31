//
//  TimeOrderedDeparturesViewTests.swift
//  iosAppTests
//

@testable import iosApp
import Shared
import SwiftUI
import ViewInspector
import XCTest

final class TimeOrderedDeparturesViewTests: XCTestCase {
    let now = EasternTimeInstant.now()

    private func upcomingTrip(
        objects: ObjectCollectionBuilder,
        stop: Stop,
        route: Route,
        headsign: String,
        minutes: Int32
    ) -> UpcomingTrip {
        let trip = objects.trip {
            $0.routeId = route.id.idText
            $0.headsign = headsign
        }
        let prediction = objects.prediction {
            $0.trip = trip
            $0.stopId = stop.id
            $0.stopSequence = 4
            $0.departureTime = self.now.plus(minutes: minutes)
        }
        return objects.upcomingTrip(prediction: prediction)
    }

    private func leaf(
        stop: Stop,
        route: Route,
        directionId: Int32 = 0,
        upcomingTrips: [UpcomingTrip],
        alertsHere: [Shared.Alert] = []
    ) -> RouteCardData.Leaf {
        RouteCardData.Leaf(
            lineOrRoute: .route(route),
            stop: stop,
            direction: .init(directionId: directionId, route: route),
            routePatterns: [],
            stopIds: [stop.id],
            upcomingTrips: upcomingTrips,
            alertsHere: alertsHere,
            allDataLoaded: true,
            hasSchedulesToday: true,
            subwayServiceStartTime: nil,
            alertsDownstream: [],
            context: .stopOverview
        )
    }

    private func card(stop: Stop, route: Route, leaves: [RouteCardData.Leaf]) -> RouteCardData {
        RouteCardData(
            lineOrRoute: .route(route),
            stopData: [.init(route: route, stop: stop, data: leaves)],
            at: now
        )
    }

    func testRowFavoritesAndWarningsStayScopedToStopAndDirection() throws {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route {
            $0.type = .bus
            $0.shortName = "57"
        }
        let noDeparturesRoute = objects.route {
            $0.type = .bus
            $0.shortName = "66"
        }
        let warning = objects.alert { $0.effect = .serviceChange }
        let cards = [
            card(stop: stop, route: route, leaves: [
                leaf(stop: stop, route: route, upcomingTrips: [
                    upcomingTrip(objects: objects, stop: stop, route: route, headsign: "Outbound", minutes: 2),
                ], alertsHere: [warning]),
                leaf(stop: stop, route: route, directionId: 1, upcomingTrips: [
                    upcomingTrip(objects: objects, stop: stop, route: route, headsign: "Inbound", minutes: 3),
                ]),
            ]),
            card(stop: stop, route: noDeparturesRoute, leaves: [
                leaf(stop: stop, route: noDeparturesRoute, upcomingTrips: [], alertsHere: [warning]),
            ]),
        ]
        let global = GlobalResponse(objects: objects)
        let data = TimeOrderedDepartures.companion.build(
            routeCards: cards, selectedRouteIds: [], favorites: [], globalData: global, now: now
        )
        let favorites = Favorites(routeStopDirection: [
            RouteStopDirection(route: route.id, stop: stop.id, direction: 0): FavoriteSettings(),
            RouteStopDirection(route: route.id, stop: "another-stop", direction: 1): FavoriteSettings(),
            RouteStopDirection(route: noDeparturesRoute.id, stop: stop.id, direction: 0): FavoriteSettings(),
        ])
        let sut = TimeOrderedDeparturesView(
            data: data,
            favorites: favorites,
            onTapRow: { _ in }
        )
        let pills = try sut.inspect().findAll(RoutePill.self).map { try $0.actualView() }
        XCTAssertEqual(pills.map(\.isFavorite), [true, false, true])
        XCTAssertEqual(pills.map(\.warningAlertIconName), [
            "alert-large-bus-issue", nil, "alert-large-bus-issue",
        ])
        XCTAssertEqual(
            try sut.inspect().findAll(HeadsignRowView.self).map { try $0.actualView().headsign }.prefix(2),
            ["Outbound", "Inbound"]
        )
    }

    func testDisplaysDeparturesInTimeOrderAndOpensSelectedTrip() throws {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { $0.name = "Sample Stop" }
        let bus = objects.route {
            $0.type = .bus
            $0.shortName = "57"
            $0.directionDestinations = ["Watertown", "Kenmore"]
        }
        let red = objects.route {
            $0.id = "Red"
            $0.lineId = "line-Red"
            $0.type = .heavyRail
            $0.directionDestinations = ["Ashmont", "Alewife"]
        }

        let busTrip = upcomingTrip(objects: objects, stop: stop, route: bus, headsign: "Harvard", minutes: 1)
        let laterBusTrip = upcomingTrip(objects: objects, stop: stop, route: bus, headsign: "Harvard 2", minutes: 12)
        let data = TimeOrderedDepartures.companion.build(
            routeCards: [
                card(
                    stop: stop,
                    route: bus,
                    leaves: [leaf(stop: stop, route: bus, upcomingTrips: [busTrip, laterBusTrip])]
                ),
            ],
            selectedRouteIds: [],
            favorites: [],
            globalData: GlobalResponse(objects: objects),
            now: now
        )
        var opened: SheetNavigationStackEntry?
        let sut = TimeOrderedDeparturesView(data: data) { opened = $0 }

        XCTAssertEqual(try sut.inspect().findAll(HeadsignRowView.self).map { try $0.actualView().headsign },
                       ["Harvard", "Harvard 2"])

        try sut.inspect().find(text: "Harvard").find(ViewType.Button.self, relation: .parent).tap()
        XCTAssertEqual(
            opened,
            .routeStop(
                stopId: stop.id,
                routeStopFilter: .init(routeId: bus.id, directionId: 0),
                tileFilter: TripDetailsFilter(
                    tripId: busTrip.trip.id,
                    vehicleId: nil,
                    stopSequence: 4,
                    selectionLock: false
                )
            )
        )
    }

    func testShowsNoDeparturesAlongsideOtherDepartures() throws {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { $0.name = "Sample Stop" }
        let bus = objects.route {
            $0.type = .bus
            $0.shortName = "57"
            $0.directionDestinations = ["Watertown", "Kenmore"]
        }

        let trip = upcomingTrip(objects: objects, stop: stop, route: bus, headsign: "Watertown Yard", minutes: 3)
        let data = TimeOrderedDepartures.companion.build(
            routeCards: [
                card(stop: stop,
                     route: bus,
                     leaves: [
                         leaf(stop: stop, route: bus, upcomingTrips: [trip]),
                         leaf(stop: stop, route: bus, directionId: 1, upcomingTrips: []),
                     ]),
            ],
            selectedRouteIds: [],
            favorites: [],
            globalData: GlobalResponse(objects: objects),
            now: now
        )
        let sut = TimeOrderedDeparturesView(data: data) { _ in }

        let view = try sut.inspect()
        XCTAssertNotNil(try view.find(text: "No upcoming departures"))
        XCTAssertThrowsError(try view.find(text: "Predictions not available"))
        XCTAssertNotNil(try view.find(text: "Watertown Yard"))
        XCTAssertNotNil(try view.find(text: "3 min"))
        XCTAssertNotNil(try view.find(text: "Service ended"))
    }

    func testPredictionsUnavailableWithOtherDepartures() throws {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { $0.name = "Sample Stop" }
        let red = objects.route {
            $0.type = .heavyRail
            $0.longName = "Red"
            $0.directionDestinations = ["Alewife", "Ashmont"]
        }
        let trip0 = objects.trip {
            $0.routeId = red.id.idText
            $0.directionId = 0
            $0.headsign = "Alewife"
        }
        let prediction = objects.prediction {
            $0.trip = trip0
            $0.stopId = stop.id
            $0.departureTime = self.now.plus(minutes: 3)
        }
        let upcomingTrip0 = UpcomingTrip(trip: trip0, prediction: prediction)
        let trip1 = objects.trip {
            $0.routeId = red.id.idText
            $0.directionId = 1
        }
        let schedule = objects.schedule {
            $0.trip = trip1
            $0.stopId = stop.id
            $0.departureTime = self.now.plus(minutes: 5)
        }

        let upcomingTrip1 = UpcomingTrip(trip: trip1, schedule: schedule)
        let data = TimeOrderedDepartures.companion.build(
            routeCards: [
                card(stop: stop,
                     route: red,
                     leaves: [
                         leaf(stop: stop, route: red, upcomingTrips: [upcomingTrip0]),
                         leaf(stop: stop, route: red, directionId: 1, upcomingTrips: [upcomingTrip1]),
                     ]),
            ],
            selectedRouteIds: [],
            favorites: [],
            globalData: GlobalResponse(objects: objects),
            now: now
        )
        let sut = TimeOrderedDeparturesView(data: data) { _ in }

        let view = try sut.inspect()
        XCTAssertThrowsError(try view.find(text: "No upcoming departures"))
        XCTAssertNotNil(try view.find(text: "Predictions not available"))
        XCTAssertNotNil(try view.find(text: "Predictions unavailable"))
        XCTAssertNotNil(try view.find(text: "Alewife"))
        XCTAssertNotNil(try view.find(text: "3 min"))
    }

    func testShowsLaterPredictionsUnavailableMessage() throws {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { $0.name = "Sample Stop" }
        let red = objects.route {
            $0.id = "Red"
            $0.type = .heavyRail
            $0.longName = "Red Line"
            $0.directionDestinations = ["Ashmont", "Alewife"]
        }

        let predicted = upcomingTrip(objects: objects, stop: stop, route: red, headsign: "Ashmont", minutes: 2)
        let scheduledTrip = objects.trip { $0.routeId = red.id.idText }
        let schedule = objects.schedule {
            $0.trip = scheduledTrip
            $0.stopId = stop.id
            $0.departureTime = self.now.plus(minutes: 20)
        }
        let scheduled = objects.upcomingTrip(schedule: schedule)
        let data = TimeOrderedDepartures.companion.build(
            routeCards: [
                card(stop: stop,
                     route: red,
                     leaves: [leaf(stop: stop, route: red, upcomingTrips: [predicted, scheduled])]),
            ],
            selectedRouteIds: [],
            favorites: [],
            globalData: GlobalResponse(objects: objects),
            now: now
        )
        var opened: SheetNavigationStackEntry?
        let sut = TimeOrderedDeparturesView(data: data) { opened = $0 }

        try sut.inspect().find(text: "Later predictions not available yet")
            .find(ViewType.Button.self, relation: .parent).tap()
        XCTAssertEqual(
            opened,
            .routeStop(
                stopId: stop.id,
                routeStopFilter: .init(routeId: red.id, directionId: 0),
                tileFilter: TileFilter.PredictionsNotYetAvailable()
            )
        )
    }
}
