//
//  RouteStopDeparturesViewTests.swift
//  iosAppTests
//
//  Created by esimon on 12/2/24.
//  Copyright © 2024 MBTA. All rights reserved.
//

@testable import iosApp
import Shared
import SwiftUI
import ViewInspector
import XCTest

final class RouteStopDeparturesViewTests: XCTestCase {
    override func setUp() {
        executionTimeAllowance = 60
    }

    func makeLeaf(
        route: Route,
        stop: Stop? = nil,
        patterns: [RoutePattern]? = nil,
        upcomingTrips: [UpcomingTrip]? = nil,
        alerts: [Shared.Alert] = [],
        alertsDownstream: [Shared.Alert] = [],
        objects: ObjectCollectionBuilder = ObjectCollectionBuilder(),
        subwayServiceStartTime: EasternTimeInstant? = nil
    ) -> RouteCardData.Leaf {
        makeLeaf(
            lineOrRoute: .route(route),
            stop: stop,
            patterns: patterns,
            upcomingTrips: upcomingTrips,
            alerts: alerts,
            alertsDownstream: alertsDownstream,
            objects: objects,
            subwayServiceStartTime: subwayServiceStartTime
        )
    }

    func makeLeaf(
        line: Line,
        routes: Set<Route>? = nil,
        stop: Stop? = nil,
        patterns: [RoutePattern]? = nil,
        upcomingTrips: [UpcomingTrip]? = nil,
        alerts: [Shared.Alert] = [],
        alertsDownstream: [Shared.Alert] = [],
        objects: ObjectCollectionBuilder = ObjectCollectionBuilder(),
        subwayServiceStartTime: EasternTimeInstant? = nil
    ) -> RouteCardData.Leaf {
        let routes = routes ?? Set([objects.route { $0.lineId = line.id.idText }])
        return makeLeaf(
            lineOrRoute: .line(line, routes),
            stop: stop,
            patterns: patterns,
            upcomingTrips: upcomingTrips,
            alerts: alerts,
            alertsDownstream: alertsDownstream,
            objects: objects,
            subwayServiceStartTime: subwayServiceStartTime
        )
    }

    func makeLeaf(
        lineOrRoute: LineOrRoute,
        stop: Stop? = nil,
        patterns: [RoutePattern]? = nil,
        upcomingTrips: [UpcomingTrip]? = nil,
        alerts: [Shared.Alert] = [],
        alertsDownstream: [Shared.Alert] = [],
        objects: ObjectCollectionBuilder = ObjectCollectionBuilder(),
        subwayServiceStartTime: EasternTimeInstant? = nil
    ) -> RouteCardData.Leaf {
        let route = lineOrRoute.sortRoute
        let stop = stop ?? objects.stop { _ in }
        let patterns = patterns ?? [objects.routePattern(route: route) { _ in }]
        let upcomingTrips = upcomingTrips ?? []

        return RouteCardData.Leaf(
            lineOrRoute: lineOrRoute,
            stop: stop,
            direction: .init(directionId: 0, route: route),
            routePatterns: patterns,
            stopIds: Set([stop.id]).union(Set(stop.childStopIds)),
            upcomingTrips: upcomingTrips,
            alertsHere: alerts,
            allDataLoaded: true,
            hasSchedulesToday: true,
            subwayServiceStartTime: subwayServiceStartTime,
            alertsDownstream: alertsDownstream,
            context: .routeStop
        )
    }

    func testDisplaysTrips() throws {
        let objects = ObjectCollectionBuilder()
        let now = EasternTimeInstant.now()
        let stop = objects.stop { _ in }
        let route = objects.route()
        let trip1 = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip { $0.headsign = "A" }
            prediction.departureTime = now.plus(seconds: 15)
        })
        let trip2 = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip { $0.headsign = "B" }
            prediction.departureTime = now.plus(minutes: 3)
        })
        let trip3 = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip { $0.headsign = "C" }
            prediction.departureTime = now.plus(minutes: 7)
        })

        let leaf = makeLeaf(route: route, stop: stop, upcomingTrips: [trip1, trip2, trip3], objects: objects)

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: nil,
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        ).environmentObject(ViewportProvider()).withFixedSettings([:])

        XCTAssertNotNil(try sut.inspect().find(text: "A"))
        XCTAssertNotNil(try sut.inspect().find(text: "ARR"))
        XCTAssertNotNil(try sut.inspect().find(text: "B"))
        XCTAssertNotNil(try sut.inspect().find(text: "3 min"))
        XCTAssertNotNil(try sut.inspect().find(text: "C"))
        XCTAssertNotNil(try sut.inspect().find(text: "7 min"))
    }

    @MainActor
    func testShowsHeadsignAndPillsWhenBranchingLine() {
        let objects = ObjectCollectionBuilder()
        let now = EasternTimeInstant.now()
        let stop = objects.stop { _ in }
        let line = objects.line { line in line.id = "Green" }
        let routeB = objects.route { route in
            route.id = "Green-B"
            route.lineId = line.id.idText
        }
        let routePatternB = objects.routePattern(route: routeB) { pattern in
            pattern.representativeTrip { $0.headsign = "Headsign B" }
        }
        let trip1 = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip(routePattern: routePatternB)
            prediction.departureTime = now.plus(seconds: 15)
        })
        let trip2 = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip(routePattern: routePatternB)
            prediction.departureTime = now.plus(minutes: 3)
        })
        let routeC = objects.route { route in
            route.id = "Green-C"
            route.lineId = line.id.idText
        }
        let routePatternC = objects.routePattern(route: routeC) { pattern in
            pattern.representativeTrip { $0.headsign = "Headsign C" }
        }
        let trip3 = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip(routePattern: routePatternC)
            prediction.departureTime = now.plus(minutes: 7)
        })

        loadKoinMocks(objects: objects)

        let leaf = makeLeaf(
            line: line,
            routes: [routeB, routeC],
            stop: stop,
            patterns: [routePatternB, routePatternC],
            upcomingTrips: [trip1, trip2, trip3],
            objects: objects
        )

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: line.id, directionId: 0),
            tileFilter: TripDetailsFilter(tripId: trip1.id, vehicleId: nil, stopSequence: nil, selectionLock: false),
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        )

        let departuresExp = sut.inspection.inspect(after: 0.5) { view in
            XCTAssertNotNil(try view.find(DepartureTile.self).find(text: trip1.headsign))
            XCTAssertNotNil(try view.find(DepartureTile.self).find(RoutePill.self))
            XCTAssertNotNil(try view.find(text: "ARR"))
            XCTAssertNotNil(try view.find(text: "3 min"))
            XCTAssertNotNil(try view.find(text: "7 min"))
        }

        ViewHosting.host(view: sut.environmentObject(ViewportProvider()).withFixedSettings([:]))
        defer { ViewHosting.expel() }
        wait(for: [departuresExp], timeout: 2)
    }

    func testShowsTripDetails() throws {
        let objects = ObjectCollectionBuilder()
        let now = EasternTimeInstant.now()
        let stop = objects.stop { _ in }
        let route = objects.route { route in route.id = "Green-B" }
        let pattern = objects.routePattern(route: route) { pattern in
            pattern.representativeTrip { $0.headsign = "Matching" }
        }
        let line = objects.line { line in line.id = "Green" }
        let trip1 = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip(routePattern: pattern)
            prediction.departureTime = now.plus(minutes: 2)
        })
        let trip2 = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip(routePattern: pattern)
            prediction.departureTime = now.plus(minutes: 3)
        })
        let trip3 = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip(routePattern: pattern)
            prediction.departureTime = now.plus(minutes: 7)
        })

        let leaf = makeLeaf(
            line: line,
            routes: [route],
            stop: stop,
            upcomingTrips: [trip1, trip2, trip3],
            objects: objects
        )

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: TripDetailsFilter(
                tripId: trip1.trip.id,
                vehicleId: nil,
                stopSequence: nil,
                selectionLock: false
            ),
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        ).environmentObject(ViewportProvider()).withFixedSettings([:])

        XCTAssertNotNil(try sut.inspect().find(TripDetailsView.self))
    }

    func testShowsCancelledTripCard() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { route in
            route.id = "66"
            route.type = .bus
        }
        let pattern = objects.routePattern(route: route) { _ in }
        let trip1 = objects.trip(routePattern: pattern)
        let schedule1 = objects.schedule { schedule in
            schedule.trip = trip1
            schedule.departureTime = now.plus(seconds: 10)
        }
        let prediction1 = objects.prediction(schedule: schedule1) { prediction in
            prediction.trip = trip1
            prediction.scheduleRelationship = .cancelled
        }
        let upcoming1 = objects.upcomingTrip(schedule: schedule1, prediction: prediction1)
        let trip2 = objects.trip(routePattern: pattern)
        let schedule2 = objects.schedule { schedule in
            schedule.trip = trip2
            schedule.departureTime = now.plus(seconds: 10)
        }
        let prediction2 = objects.prediction(schedule: schedule2) { prediction in
            prediction.trip = trip2
            prediction.scheduleRelationship = .cancelled
        }
        let upcoming2 = objects.upcomingTrip(schedule: schedule2, prediction: prediction2)

        let leaf = makeLeaf(
            route: route,
            stop: stop,
            patterns: [pattern],
            upcomingTrips: [upcoming1, upcoming2],
            objects: objects
        )
        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: TripDetailsFilter(tripId: trip1.id, vehicleId: nil, stopSequence: nil, selectionLock: false),
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        ).environmentObject(ViewportProvider()).withFixedSettings([:])
        XCTAssertNotNil(try sut.inspect().find(text: "Trip cancelled"))
        XCTAssertNotNil(try sut.inspect()
            .find(text: "This trip has been cancelled. We’re sorry for the inconvenience."))
        XCTAssertNotNil(try sut.inspect().find(imageName: "mode-bus-slash"))
    }

    func testShowsCancelledTripCardOnlyOnceWhenAlert() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { route in
            route.id = "66"
            route.type = .bus
        }
        let pattern = objects.routePattern(route: route) { _ in }
        let trip1 = objects.trip(routePattern: pattern)
        let schedule1 = objects.schedule { schedule in
            schedule.trip = trip1
            schedule.departureTime = now.plus(seconds: 10)
        }
        let prediction1 = objects.prediction(schedule: schedule1) { prediction in
            prediction.trip = trip1
            prediction.scheduleRelationship = .cancelled
        }
        let upcoming1 = objects.upcomingTrip(schedule: schedule1, prediction: prediction1)
        let trip2 = objects.trip(routePattern: pattern)
        let schedule2 = objects.schedule { schedule in
            schedule.trip = trip2
            schedule.departureTime = now.plus(seconds: 10)
        }
        let prediction2 = objects.prediction(schedule: schedule2) { prediction in
            prediction.trip = trip2
            prediction.scheduleRelationship = .cancelled
        }
        let upcoming2 = objects.upcomingTrip(schedule: schedule2, prediction: prediction2)

        let alert = objects.alert { alert in
            alert.effect = .cancellation
            alert.informedEntity(
                directionId: 0,
                facility: nil,
                route: route.id.idText,
                stop: stop.id,
                trip: trip1.id
            )
            alert.summaries = [.init(summary: "This bus is cancelled today")]
        }
        let leaf = makeLeaf(
            route: route,
            stop: stop,
            patterns: [pattern],
            upcomingTrips: [upcoming1, upcoming2],
            alerts: [alert],
            objects: objects
        )
        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: TripDetailsFilter(tripId: trip1.id, vehicleId: nil, stopSequence: nil, selectionLock: false),
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        ).environmentObject(ViewportProvider()).withFixedSettings([:])

        XCTAssertNotNil(try sut.inspect().find(text: "Bus cancelled"))
        XCTAssertThrowsError(try sut.inspect().find(text: "Trip cancelled"))
        XCTAssertThrowsError(try sut.inspect()
            .find(text: "This trip has been cancelled. We’re sorry for the inconvenience."))
    }

    func testShowsNoTripCard() throws {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { route in route.id = "Green-B" }
        let line = objects.line { line in line.id = "Green" }

        let leaf = makeLeaf(line: line, routes: [route], stop: stop, upcomingTrips: [], objects: objects)

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: nil,
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: .now(),
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        ).environmentObject(ViewportProvider()).withFixedSettings([:])

        XCTAssertThrowsError(try sut.inspect().find(TripDetailsView.self))
        XCTAssertThrowsError(try sut.inspect().find(DepartureTile.self))
        XCTAssertNotNil(try sut.inspect().find(RouteStopNoTripCard.self))
    }

    @MainActor
    func testShowsSuspensionFallback() {
        let objects = ObjectCollectionBuilder()
        let now = EasternTimeInstant.now()
        let stop = objects.stop { _ in }
        let route = objects.route { _ in }
        let alert = objects.alert { alert in
            alert.effect = .suspension
            alert.header = "Fuchsia Line suspended from Here to There"
            alert.informedEntity(stop: stop.id)
        }

        // in practice any trips should be skipped but for major alerts we want to hide trips if they somehow aren't
        // skipped
        let trip = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip { _ in }
            prediction.departureTime = now.plus(seconds: 15)
        })

        let routeStopFilter = RouteStopFilter(routeId: route.id, directionId: 0)

        let leaf = makeLeaf(route: route, stop: stop, upcomingTrips: [trip], alerts: [alert], objects: objects)

        loadKoinMocks(objects: objects)

        let navManager = NavigationManager()

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: routeStopFilter,
            tileFilter: nil,
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: navManager,
        )

        let alertCardExp = sut.inspection.inspect(after: 0.5) { view in
            XCTAssertNotNil(try view.find(AlertCard.self))
            XCTAssertNotNil(try view.find(text: "Suspension"))
            XCTAssertNotNil(try view.find(text: alert.header!))
            try sut.inspect().find(button: "View details").tap()
            XCTAssertEqual(
                navManager.navigationStack.last,
                .alertDetails(alertId: alert.id, line: nil, routes: [route], stop: stop)
            )
        }

        ViewHosting.host(view: sut.environmentObject(ViewportProvider()).withFixedSettings([:]))
        defer { ViewHosting.expel() }
        wait(for: [alertCardExp], timeout: 2)
    }

    @MainActor
    func testShowsDownstreamAlertFallback() {
        let objects = ObjectCollectionBuilder()
        let now = EasternTimeInstant.now()
        let stop = objects.stop { _ in }
        let route = objects.route { _ in }
        let alert = objects.alert { alert in
            alert.effect = .suspension
            alert.header = "Fuchsia Line suspended from Here to There"
            alert.informedEntity(stop: stop.id)
        }
        let trip = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip { _ in }
            prediction.departureTime = now.plus(seconds: 15)
        })

        loadKoinMocks(objects: objects)

        let navManager = NavigationManager()

        let leaf = makeLeaf(
            route: route,
            stop: stop,
            upcomingTrips: [trip],
            alertsDownstream: [alert],
            objects: objects
        )

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: TripDetailsFilter(tripId: trip.id, vehicleId: nil, stopSequence: nil),
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: navManager,
        )

        let departureTileExp = sut.inspection.inspect { view in
            XCTAssertNotNil(try view.find(DepartureTile.self))
        }

        let alertCardExp = sut.inspection.inspect(after: 1) { view in
            XCTAssertNotNil(try view.find(AlertCard.self))
            XCTAssertNotNil(try view.find(text: "Service suspended ahead"))
            XCTAssertThrowsError(try view.find(text: alert.header!))
            try view.find(AlertCard.self).find(ViewType.Button.self).tap()
            XCTAssertEqual(
                navManager.navigationStack.last,
                .alertDetails(alertId: alert.id, line: nil, routes: [route], stop: stop)
            )
        }

        ViewHosting.host(view: sut.environmentObject(ViewportProvider()).withFixedSettings([:]))
        defer { ViewHosting.expel() }
        wait(for: [departureTileExp, alertCardExp], timeout: 2)
    }

    func testShowsElevatorAlertOnlyOnce() throws {
        let objects = ObjectCollectionBuilder()
        let now = EasternTimeInstant.now()
        let stop = objects.stop { _ in }
        let route = objects.route { _ in }
        let alert = objects.alert { alert in
            alert.effect = .elevatorClosure
            alert.header = "Elevator closed at stop"
            alert.informedEntity(
                activities: [.usingWheelchair],
                directionId: nil,
                facility: nil,
                route: nil,
                routeType: nil,
                stop: stop.id,
                trip: nil
            )
        }
        let trip = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip { $0.headsign = "A" }
            prediction.departureTime = now.plus(seconds: 15)
        })

        let navManager = NavigationManager()

        let leaf = makeLeaf(
            route: route,
            stop: stop,
            patterns: [],
            upcomingTrips: [trip],
            alerts: [alert],
            objects: objects
        )

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: nil,
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: navManager,
        ).environmentObject(ViewportProvider()).withFixedSettings([.stationAccessibility: true])

        XCTAssertNotNil(try sut.inspect().find(DepartureTile.self))
        XCTAssertNotNil(try sut.inspect().find(AlertCard.self))
        XCTAssertNil(try? sut.inspect().find(text: "Elevator Closure"))
        XCTAssertNotNil(try sut.inspect().find(text: XCTUnwrap(alert.header)))
        try sut.inspect().find(AlertCard.self).find(ViewType.Button.self).tap()
        XCTAssertEqual(
            navManager.navigationStack.last,
            .alertDetails(alertId: alert.id, line: nil, routes: nil, stop: stop)
        )
    }

    @MainActor func testShowsParkingAlertOnlyOnce() async throws {
        let objects = ObjectCollectionBuilder()
        let now = EasternTimeInstant.now()
        let stop = objects.stop { _ in }
        let route = objects.route { _ in }
        let pattern = objects.routePattern(route: route) { pattern in
            pattern.typicality = .typical
            pattern.representativeTrip { $0.stopIds = [stop.id] }
        }
        let alert = objects.alert { alert in
            alert.effect = .parkingClosure
            alert.summaries = [.init(summary: "Parking summary")]
            // board makes this a general stop alert as well as a parking alert
            alert.informedEntity(
                activities: [.board, .parkCar],
                directionId: nil,
                facility: nil,
                route: nil,
                routeType: nil,
                stop: stop.id,
                trip: nil
            )
        }
        objects.prediction { prediction in
            prediction.trip = objects.trip(routePattern: pattern)
            prediction.stopId = stop.id
            prediction.departureTime = now.plus(seconds: 15)
        }

        let routeCardData = try await RouteCardData.companion.routeCardsForStopList(
            stopIds: [stop.id],
            globalData: GlobalResponse(objects: objects),
            sortByDistanceFrom: nil,
            schedules: ScheduleResponse(objects: objects),
            predictions: PredictionsStreamDataResponse(objects: objects),
            alerts: .init(alerts: [alert.id: alert]),
            now: now,
            context: .routeStop
        )
        let routeStopData = try XCTUnwrap(routeCardData?.first?.stopData.first)
        let leaf = try XCTUnwrap(routeStopData.data.first { $0.direction.id == 0 })

        let navManager = NavigationManager()

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: nil,
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: navManager,
        ).environmentObject(ViewportProvider()).withFixedSettings([.parkingAlerts: true])

        XCTAssertNotNil(try sut.inspect().find(DepartureTile.self))
        XCTAssertEqual(try sut.inspect().findAll(AlertCard.self).count, 1)
        XCTAssertNotNil(try sut.inspect().find(text: "Parking summary"))
        try sut.inspect().find(AlertCard.self).find(ViewType.Button.self).tap()
        XCTAssertEqual(
            navManager.navigationStack.last,
            .alertDetails(alertId: alert.id, line: nil, routes: nil, stop: stop)
        )
    }

    func testShowsInaccessible() throws {
        let objects = ObjectCollectionBuilder()
        let now = EasternTimeInstant.now()
        let stop = objects.stop { stop in
            stop.wheelchairBoarding = .inaccessible
        }
        let route = objects.route { _ in }
        let trip = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip { _ in }
            prediction.departureTime = now.plus(seconds: 15)
        })

        let leaf = makeLeaf(route: route, stop: stop, upcomingTrips: [trip], objects: objects)

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: nil,
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        ).environmentObject(ViewportProvider()).withFixedSettings([.stationAccessibility: true])

        XCTAssertNotNil(try sut.inspect().find(text: "This stop is not accessible"))
    }

    @MainActor
    func testShowsSubwayDelayAlertFallback() {
        let objects = ObjectCollectionBuilder()
        let now = EasternTimeInstant.now()
        let stop = objects.stop { _ in }
        let route = objects.route { _ in }
        let alert = objects.alert { alert in
            alert.effect = .delay
            alert.header = "Delay header"
            alert.cause = .heavyRidership
            alert.severity = 10
            alert.informedEntity(
                activities: [.board, .exit, .ride],
                directionId: 0, facility: nil,
                route: route.id.idText, routeType: .lightRail,
                stop: nil, trip: nil
            )
        }
        let trip = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip { $0.headsign = "A" }
            prediction.departureTime = now.plus(seconds: 15)
        })

        loadKoinMocks(objects: objects)

        let leaf = makeLeaf(route: route, stop: stop, upcomingTrips: [trip], alerts: [alert], objects: objects)

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: nil,
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        )

        let departureTileExp = sut.inspection.inspect { view in
            XCTAssertNotNil(try view.find(DepartureTile.self))
        }

        let alertCardExp = sut.inspection.inspect(after: 1) { _ in
            XCTAssertNotNil(try sut.inspect().find(AlertCard.self))
            XCTAssertNotNil(try sut.inspect().find(text: "Delays due to heavy ridership"))
        }

        ViewHosting
            .host(view: sut.environmentObject(ViewportProvider()).withFixedSettings([.stationAccessibility: true]))
        wait(for: [departureTileExp, alertCardExp], timeout: 2)
    }

    @MainActor
    func testShowsPredictionsAndAlertOnBranchingTrunk() async throws {
        let now = EasternTimeInstant.now()

        let objects = Shared.TestData.clone()
        let stop = objects.getStop(id: "place-kencl")
        let line = objects.getLine(id: "line-Green")
        let routeB = objects.getRoute(id: "Green-B")
        let routeC = objects.getRoute(id: "Green-C")
        let routeD = objects.getRoute(id: "Green-D")

        let alert =
            objects.alert { alert in
                alert.effect = .shuttle
                alert.header = "Green line shuttle on B and C branches"
                alert.informedEntity(
                    activities: [.board, .exit, .ride],
                    directionId: 0, facility: nil,
                    route: routeB.id.idText, routeType: nil,
                    stop: "71151", trip: nil
                )
                alert.informedEntity(
                    activities: [.board, .exit, .ride],
                    directionId: 0, facility: nil,
                    route: routeC.id.idText, routeType: nil,
                    stop: "70151", trip: nil
                )
                alert.summaries = [.init(summary: "**Shuttle buses** at **\(stop.name)**")]
            }
        let alertResponse = AlertsStreamDataResponse(alerts: [alert.id: alert])

        objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.departureTime = now.plus(seconds: 300)
            prediction.routeId = routeD.id.idText
            prediction.stopId = stop.id
            prediction.trip = objects.trip { trip in
                trip.routeId = routeD.id.idText
                trip.routePatternId = "Green-D-855-0"
            }
        })

        loadKoinMocks(objects: objects)

        let global = GlobalResponse(objects: objects)
        let routeCardData = try await RouteCardData.companion.routeCardsForStopList(
            stopIds: [stop.id] + stop.childStopIds,
            globalData: global,
            sortByDistanceFrom: nil,
            schedules: ScheduleResponse(objects: objects),
            predictions: PredictionsStreamDataResponse(objects: objects),
            alerts: alertResponse,
            now: now,
            context: .routeStop
        )!.first!
        let routeStopData = try XCTUnwrap(routeCardData.stopData.first)
        let leaf = try XCTUnwrap(routeStopData.data.first { $0.direction.id == 0 })

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: line.id, directionId: 0),
            tileFilter: nil,
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        )

        let exp = sut.inspection.inspect(after: 1) { view in
            XCTAssertNotNil(try view.find(ViewType.Text.self) { text in
                try text.string().starts(with: "Shuttle buses at \(stop.name)")
            })
            XCTAssertNotNil(try view.find(text: "5 min"))
        }

        try await ViewHosting.host(sut.environmentObject(ViewportProvider()).withFixedSettings([:])) {
            await fulfillment(of: [exp], timeout: 3)
        }
    }

    @MainActor
    func testDoesntShowDownstreamAlertDifferentRouteThanSelectedTrip() {
        let objects = Shared.TestData.clone()
        let now = EasternTimeInstant.now()
        let line = objects.getLine(id: "line-Green")
        let copley = objects.getStop(id: "place-coecl")
        let pru = objects.getStop(id: "place-prmnl")
        let greenE = objects.getRoute(id: "Green-E")
        let greenB = objects.getRoute(id: "Green-B")

        let downstreamAlert = objects.alert { alert in
            alert.effect = .suspension
            alert.informedEntity(
                directionId: 0,
                facility: nil,
                route: greenE.id.idText,
                stop: copley.id,
                trip: nil
            )
            alert.summaries = [.init(summary: "Green E downstream suspension")]
        }
        let otherDownstreamAlert = objects.alert { alert in
            alert.effect = .suspension
            alert.informedEntity(
                directionId: 0,
                facility: nil,
                route: greenB.id.idText,
                stop: pru.id,
                trip: nil
            )
            alert.summaries = [.init(summary: "Green B downstream suspension")]
        }

        let selectedTrip = objects.trip { trip in
            trip.id = "trip_1"
            trip.routeId = greenE.id.idText
            trip.directionId = 0
            trip.routePatternId = "Green-E-886-0"
            trip.stopIds = objects.getTrip(id: "canonical-Green-E-C1-0").stopIds
        }
        let prediction = objects.prediction { prediction in
            prediction.id = "prediction_1"
            prediction.stopId = copley.childStopIds.first!
            prediction.tripId = selectedTrip.id
            prediction.routeId = greenE.id.idText
            prediction.directionId = 0
            prediction.stopSequence = 14
            prediction.departureTime = now.plus(minutes: 10)
        }

        let upcomingTrip = UpcomingTrip(trip: selectedTrip, prediction: prediction)
        let leaf = makeLeaf(
            line: line,
            routes: [greenB, greenE],
            stop: copley,
            patterns: [
                objects.getRoutePattern(id: "Green-E-886-0"),
                objects.getRoutePattern(id: "Green-B-812-0"),
            ],
            upcomingTrips: [upcomingTrip],
            alertsDownstream: [downstreamAlert, otherDownstreamAlert],
            objects: objects
        )

        loadKoinMocks(objects: objects)

        let sut = RouteStopDeparturesView(
            stopId: copley.id,
            routeStopFilter: .init(routeId: line.id, directionId: 0),
            tileFilter: TripDetailsFilter(
                tripId: selectedTrip.id,
                vehicleId: nil,
                stopSequence: nil,
                selectionLock: false
            ),
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: "Outbound", destination: "Westbound", id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init()
        )

        let exp = sut.inspection.inspect(after: 1) { view in
            XCTAssertNotNil(try view.find(text: "Green E downstream suspension"))
            XCTAssertThrowsError(try view.find(text: "Green B downstream suspension"))
        }

        ViewHosting.host(view: sut.environmentObject(ViewportProvider()).withFixedSettings([:]))
        defer { ViewHosting.expel() }
        wait(for: [exp], timeout: 2)
    }

    @MainActor func testLoadsNextTrip() {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { route in route.id = "Red" }

        let now = EasternTimeInstant.now()
        let nextSchedule = objects.schedule { schedule in
            schedule.departureTime = .init(
                year: now.local.year + 1,
                month: .december,
                day: 8,
                hour: 8,
                minute: 0,
                second: 0
            )
        }
        let schedulesRepo = MockScheduleRepository(nextScheduleResponse: .init(nextSchedule: nextSchedule))

        let leaf = makeLeaf(route: route, stop: stop, upcomingTrips: [], objects: objects)

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: nil,
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: .now(),
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            schedulesRepository: schedulesRepo,
            navManager: .init(),
        )

        let exp = sut.inspection.inspect(after: 0.5) { view in
            XCTAssertNotNil(try view.find(textWhere: { text, _ in
                text.hasPrefix("Next trip on") && text.hasSuffix(", Dec 8")
            }))
        }

        ViewHosting.host(view: sut.environmentObject(ViewportProvider()).withFixedSettings([:]))
        defer { ViewHosting.expel() }

        wait(for: [exp], timeout: 2)
    }

    @MainActor func testLoadsNextTripAgainWhenSelectedDirectionChanges() {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { route in route.id = "Red" }

        let now = EasternTimeInstant.now()
        let nextSchedule = objects.schedule { schedule in
            schedule.departureTime = .init(
                year: now.local.year + 1,
                month: .december,
                day: 8,
                hour: 8,
                minute: 0,
                second: 0
            )
        }

        let reloadExp = expectation(description: "Loads next schedule for initial and updated directions")
        reloadExp.expectedFulfillmentCount = 2
        var requestedDirections: [Int] = []
        let directionReloadRepo = MockScheduleRepository(
            nextScheduleResponse: .init(nextSchedule: nextSchedule),
            nextScheduleCallback: { _, directionId in
                requestedDirections.append(Int(directionId))
                reloadExp.fulfill()
            }
        )

        let leaf = makeLeaf(route: route, stop: stop, upcomingTrips: [], objects: objects)

        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: nil,
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            schedulesRepository: directionReloadRepo,
            navManager: .init(),
        )

        let directionChangeExp = sut.inspection.inspect(after: 0.5) { view in
            try view.find(ViewType.VStack.self).callOnChange(newValue: NextScheduleKeys(
                selectedDirection: .init(name: nil, destination: nil, id: 1),
                noPredictionStatus: UpcomingFormat.NoTripsFormatNoSchedulesToday()
            ))
        }

        ViewHosting.host(view: sut.environmentObject(ViewportProvider()).withFixedSettings([:]))
        defer { ViewHosting.expel() }
        wait(for: [directionChangeExp, reloadExp], timeout: 2)
        XCTAssertEqual(requestedDirections, [0, 1])
    }

    func testHidesEarlyMorningCardWhenPredictionExists() {
        let now = EasternTimeInstant(year: 2025, month: .november, day: 17, hour: 3, minute: 30, second: 0)
        let subwayStartTime = EasternTimeInstant(year: 2025, month: .november, day: 17, hour: 9, minute: 44, second: 0)
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { stop in stop.id = "stop_1" }
        let route = objects.route { route in
            route.id = "route_1"
            route.type = .lightRail
            route.routePatternIds = ["pattern_1"]
        }
        let pattern = objects.routePattern(route: route) { pattern in
            pattern.id = "pattern_1"
            pattern.directionId = 0
            pattern.representativeTripId = "trip_1"
        }
        let trip1 = objects.trip { trip in
            trip.id = "trip_1"
            trip.routeId = "route_1"
            trip.directionId = 0
            trip.routePatternId = "pattern_1"
        }
        let schedule1 = objects.schedule { schedule in
            schedule.tripId = "trip_1"
            schedule.stopId = "stop_1"
            schedule.departureTime = now.plus(minutes: 10)
        }
        let prediction1 = objects.prediction(schedule: schedule1) { prediction in
            prediction.id = "prediction_1"
            prediction.stopId = "stop_1"
            prediction.tripId = "trip_1"
            prediction.routeId = "route_1"
            prediction.directionId = 0
            prediction.departureTime = now.plus(minutes: 10)
        }
        let upcoming1 = UpcomingTrip(trip: trip1, schedule: schedule1, prediction: prediction1)

        let leaf = makeLeaf(
            route: route,
            stop: stop,
            patterns: [pattern],
            upcomingTrips: [upcoming1],
            objects: objects,
            subwayServiceStartTime: subwayStartTime
        )
        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: trip1.directionId),
            tileFilter: TripDetailsFilter(tripId: trip1.id, vehicleId: nil, stopSequence: nil, selectionLock: false),
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        ).environmentObject(ViewportProvider()).withFixedSettings([:])
        XCTAssertNil(try? sut.inspect().find(text: "Good morning!"))
    }

    func testShowsEarlyMorningCard() throws {
        let now = EasternTimeInstant(year: 2025, month: .november, day: 17, hour: 3, minute: 30, second: 0)
        let subwayStartTime = EasternTimeInstant(year: 2025, month: .november, day: 17, hour: 9, minute: 44, second: 0)
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { stop in stop.id = "stop_1" }
        let route = objects.route { route in
            route.id = "route_1"
            route.type = .lightRail
            route.routePatternIds = ["pattern_1"]
        }
        let pattern = objects.routePattern(route: route) { pattern in
            pattern.id = "pattern_1"
            pattern.directionId = 0
            pattern.representativeTripId = "trip_1"
        }
        let trip1 = objects.trip { trip in
            trip.id = "trip_1"
            trip.routeId = "route_1"
            trip.directionId = 0
            trip.routePatternId = "pattern_1"
        }
        let schedule1 = objects.schedule { schedule in
            schedule.tripId = "trip_1"
            schedule.stopId = "stop_1"
            schedule.departureTime = now.plus(minutes: 10)
        }
        let upcoming1 = UpcomingTrip(trip: trip1, schedule: schedule1, prediction: nil)

        let leaf = makeLeaf(
            route: route,
            stop: stop,
            patterns: [pattern],
            upcomingTrips: [upcoming1],
            objects: objects,
            subwayServiceStartTime: subwayStartTime
        )
        let sut = RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: trip1.directionId),
            tileFilter: TripDetailsFilter(tripId: trip1.id, vehicleId: nil, stopSequence: nil, selectionLock: false),
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        ).environmentObject(ViewportProvider()).withFixedSettings([:])
        XCTAssertNotNil(try sut.inspect().find(text: "Good morning!"))
    }

    /// Green Line B (Boston College) and C (Cleveland Circle) branches, with only scheduled trips
    private func makeBranchesSut(
        now: EasternTimeInstant,
        bMinutes: [Int32],
        cMinutes: [Int32],
        subwayServiceStartTime: EasternTimeInstant?
    ) -> RouteStopDeparturesView {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let line = objects.line { line in line.id = "line-Green" }
        func route(_ id: String) -> Route {
            objects.route { route in
                route.id = id
                route.type = .lightRail
                route.lineId = line.id.idText
            }
        }
        func pattern(_ route: Route, _ headsign: String) -> RoutePattern {
            objects.routePattern(route: route) { pattern in
                pattern.typicality = .typical
                pattern.representativeTrip { $0.headsign = headsign }
            }
        }
        func scheduled(_ pattern: RoutePattern, _ minutes: [Int32]) -> [UpcomingTrip] {
            minutes.map { minutes in
                objects.upcomingTrip(schedule: objects.schedule { schedule in
                    schedule.trip = objects.trip(routePattern: pattern)
                    schedule.stopId = stop.id
                    schedule.departureTime = now.plus(minutes: minutes)
                })
            }
        }
        let routeB = route("Green-B")
        let routeC = route("Green-C")
        let patternB = pattern(routeB, "Boston College")
        let patternC = pattern(routeC, "Cleveland Circle")

        loadKoinMocks(objects: objects)

        let leaf = makeLeaf(
            line: line,
            routes: [routeB, routeC],
            stop: stop,
            patterns: [patternB, patternC],
            upcomingTrips: scheduled(patternB, bMinutes) + scheduled(patternC, cMinutes),
            objects: objects,
            subwayServiceStartTime: subwayServiceStartTime
        )
        return RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: line.id, directionId: 0),
            tileFilter: nil,
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: "West", destination: "Kenmore & West", id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        )
    }

    @MainActor
    func testShowsFirstTripTileForEachBranchBeforeServiceStarts() {
        let now = EasternTimeInstant(year: 2025, month: .november, day: 17, hour: 4, minute: 0, second: 0)
        let sut = makeBranchesSut(
            now: now,
            bMinutes: [70],
            cMinutes: [60],
            subwayServiceStartTime: now.plus(minutes: 60)
        )
        func matching(_ pattern: String) -> (String, ViewType.Text.Attributes) throws -> Bool {
            { value, _ in try value.firstMatch(of: Regex(pattern)) != nil }
        }
        func firstTrain(_ headsign: String, _ time: String) -> (String, ViewType.Text.Attributes) throws -> Bool {
            matching("^The first \(headsign) train is scheduled to arrive at \(time)\\sAM\\.")
        }

        let tilesExp = sut.inspection.inspect(after: 0.5) { view in
            XCTAssertNotNil(try view.find(textWhere: matching("^First 5:00\\sAM$")))
            XCTAssertNotNil(try view.find(textWhere: matching("^First 5:10\\sAM$")))
            XCTAssertNotNil(try view.find(text: "Good morning!"))
            // The tiles are in time order, and the first one starts selected
            XCTAssertNotNil(try view.find(textWhere: firstTrain("Cleveland Circle", "5:00")))
            try view.find(text: "Boston College").find(ViewType.Button.self, relation: .parent).tap()
        }
        let cardExp = sut.inspection.inspect(after: 1) { view in
            XCTAssertNotNil(try view.find(textWhere: firstTrain("Boston College", "5:10")))
            XCTAssertThrowsError(try view.find(textWhere: firstTrain("Cleveland Circle", "5:00")))
        }

        ViewHosting.host(view: sut.environmentObject(ViewportProvider()).withFixedSettings([:]))
        defer { ViewHosting.expel() }
        wait(for: [tilesExp, cardExp], timeout: 3)
    }

    @MainActor
    func testShowsServiceEndedTileForEachBranchWithoutPredictions() {
        let sut = makeBranchesSut(now: .now(), bMinutes: [], cMinutes: [10], subwayServiceStartTime: nil)

        let tileExp = sut.inspection.inspect(after: 0.5) { view in
            XCTAssertNotNil(try view.find(ServiceGapTile.self).find(text: "Boston College"))
            XCTAssertNotNil(try view.find(ServiceGapTile.self).find(text: "Service ended"))
            XCTAssertThrowsError(try view.find(text: "Cleveland Circle"))
            // The card for the whole stop says something else, so the tile doesn't start selected
            XCTAssertNotNil(try view.find(RouteStopNoTripCard.self).find(text: "Predictions unavailable"))
            try view.find(ServiceGapTile.self).find(ViewType.Button.self).tap()
        }
        // Tapping the tile shows its card in place of the card for the whole stop
        let cardExp = sut.inspection.inspect(after: 1) { view in
            XCTAssertThrowsError(try view.find(text: "Predictions unavailable"))
            XCTAssertNotNil(try view.find(RouteStopNoTripCard.self).find(text: "Service ended"))
        }

        ViewHosting.host(view: sut.environmentObject(ViewportProvider()).withFixedSettings([:]))
        defer { ViewHosting.expel() }
        wait(for: [tileExp, cardExp], timeout: 3)
    }

    private func makePredictionsNotAvailableYetSut(
        includeLaterSchedule: Bool,
        initiallySelected: Bool = false
    ) -> RouteStopDeparturesView {
        let objects = ObjectCollectionBuilder()
        let now = EasternTimeInstant.now()
        let stop = objects.stop { _ in }
        let route = objects.route { route in
            route.id = "Red"
            route.type = .heavyRail
        }
        let predicted = objects.upcomingTrip(prediction: objects.prediction { prediction in
            prediction.trip = objects.trip { _ in }
            prediction.stopId = stop.id
            prediction.departureTime = now.plus(minutes: 5)
        })
        let scheduled = objects.upcomingTrip(schedule: objects.schedule { schedule in
            schedule.trip = objects.trip { _ in }
            schedule.stopId = stop.id
            schedule.departureTime = now.plus(minutes: 30)
        })
        let leaf = makeLeaf(
            route: route,
            stop: stop,
            upcomingTrips: includeLaterSchedule ? [predicted, scheduled] : [predicted],
            objects: objects
        )
        return RouteStopDeparturesView(
            stopId: stop.id,
            routeStopFilter: .init(routeId: route.id, directionId: 0),
            tileFilter: initiallySelected ? TileFilter.PredictionsNotYetAvailable() : nil,
            setRouteStopFilter: { _ in },
            setTripFilter: { _ in },
            leaf: leaf,
            selectedDirection: .init(name: nil, destination: nil, id: 0),
            favorite: false,
            now: now,
            errorBannerVM: MockErrorBannerViewModel(),
            mapVM: MockMapViewModel(),
            stopCentricVM: MockStopCentricViewModel(),
            navManager: .init(),
        )
    }

    func testPredictionsNotAvailableYetInitiallySelected() throws {
        let sut = makePredictionsNotAvailableYetSut(includeLaterSchedule: true, initiallySelected: true)
            .environmentObject(ViewportProvider()).withFixedSettings([:])
        XCTAssertTrue(try sut.inspect().find(PredictionsNotAvailableYetTile.self).actualView().isSelected)
        XCTAssertNotNil(try sut.inspect().find(text:
            "We don’t have predictions for later trips yet, but they’ll appear here closer to the time of service."))
    }

    @MainActor
    func testShowsPredictionsNotAvailableYetTile() {
        let sut = makePredictionsNotAvailableYetSut(includeLaterSchedule: true)
        let details = "We don’t have predictions for later trips yet, but they’ll appear here closer to the time of service."

        let tapExp = sut.inspection.inspect(after: 0.5) { view in
            XCTAssertNotNil(try view.find(text: "5 min"))
            XCTAssertThrowsError(try view.find(text: details))
            try view.find(PredictionsNotAvailableYetTile.self).find(ViewType.Button.self).tap()
        }
        let cardExp = sut.inspection.inspect(after: 1) { view in
            XCTAssertNotNil(try view.find(text: details))
            XCTAssertNotNil(try view.find(RouteStopIconCard<Text, Text>.self))
        }

        ViewHosting.host(view: sut.environmentObject(ViewportProvider()).withFixedSettings([:]))
        defer { ViewHosting.expel() }
        wait(for: [tapExp, cardExp], timeout: 3)
    }

    func testHidesPredictionsNotAvailableYetTileWithoutLaterSchedules() throws {
        let sut = makePredictionsNotAvailableYetSut(includeLaterSchedule: false)
            .environmentObject(ViewportProvider()).withFixedSettings([:])

        XCTAssertNotNil(try sut.inspect().find(text: "5 min"))
        XCTAssertThrowsError(try sut.inspect().find(PredictionsNotAvailableYetTile.self))
    }
}
