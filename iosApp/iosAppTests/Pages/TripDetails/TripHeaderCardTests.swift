//
//  TripHeaderCardTests.swift
//  iosAppTests
//
//  Created by esimon on 12/11/24.
//  Copyright © 2024 MBTA. All rights reserved.
//

@testable import iosApp
import Shared
import SwiftUI
import ViewInspector
import XCTest

final class TripHeaderCardTests: XCTestCase {
    override func setUp() {
        executionTimeAllowance = 60
    }

    @MainActor func testDebugInformation() throws {
        struct TestCase {
            let spec: iosApp.TripHeaderSpec
            var vehicle: Vehicle?
            var debugEnabled = true
            var updateText: String?
            var sequenceText: String?
        }

        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { _ in }
        let trip = objects.trip { $0.routePatternId = "pattern_1" }
        let vehicle = objects.vehicle {
            $0.currentStatus = .inTransitTo
            $0.updatedAt = now.minus(seconds: 65)
            $0.currentStopSequence = 3
        }
        let vehicleWithoutSequence = objects.vehicle {
            $0.currentStatus = .inTransitTo
            $0.updatedAt = now.plus(seconds: 5)
            $0.currentStopSequence = nil
        }
        let cases: [TestCase] = [
            .init(
                spec: .vehicle(vehicle, stop, nil, false),
                vehicle: vehicle,
                updateText: "vehicle updated 01m 05s ago",
                sequenceText: "current stop sequence: 3"
            ),
            .init(
                spec: .vehicle(vehicleWithoutSequence, stop, nil, true),
                vehicle: vehicleWithoutSequence,
                updateText: "vehicle updated 00m 05s ago"
            ),
            .init(spec: .noVehicle),
            .init(
                spec: .finishingAnotherTrip(vehicle),
                vehicle: vehicle,
                updateText: "vehicle updated 01m 05s ago",
                sequenceText: "current stop sequence: 3"
            ),
            .init(spec: .vehicle(vehicle, stop, nil, false), vehicle: vehicle, debugEnabled: false),
        ]

        for testCase in cases {
            let sut = TripHeaderCard(
                spec: testCase.spec,
                trip: trip,
                targeted: false,
                route: route,
                routeAccents: .init(route: route),
                onTap: nil,
                now: now,
                onFollowTrip: nil,
                debugData: TripHeaderDebugData.companion.from(
                    trip: trip, vehicleId: "selected-vehicle", vehicle: testCase.vehicle, now: now
                )
            ).withFixedSettings([.devDebugMode: testCase.debugEnabled])

            ViewHosting.host(view: sut)
            defer { ViewHosting.expel() }

            if testCase.debugEnabled {
                XCTAssertNotNil(try sut.inspect().find(text: "pattern id: pattern_1"))
                XCTAssertNotNil(try sut.inspect().find(text: "trip id: \(trip.id)"))
                XCTAssertNotNil(try sut.inspect().find(text: "vehicle id: selected-vehicle"))
            } else {
                XCTAssertThrowsError(try sut.inspect().find(text: "pattern id: pattern_1"))
                XCTAssertThrowsError(try sut.inspect().find(text: "trip id: \(trip.id)"))
                XCTAssertThrowsError(try sut.inspect().find(text: "vehicle id: selected-vehicle"))
            }
            if let updateText = testCase.updateText {
                XCTAssertNotNil(try sut.inspect().find(text: updateText))
            } else {
                XCTAssertThrowsError(try sut.inspect().find(text: "vehicle updated 01m 05s ago"))
            }
            if let sequenceText = testCase.sequenceText {
                XCTAssertNotNil(try sut.inspect().find(text: sequenceText))
            } else {
                XCTAssertThrowsError(try sut.inspect().find(text: "current stop sequence: 3"))
            }
        }
    }

    func testDisplaysStopName() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { stop in stop.name = "Stop Name" }
        let route = objects.route { $0.type = .bus }
        let trip = objects.trip { _ in }
        let vehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .inTransitTo
            vehicle.tripId = trip.id
            vehicle.label = "Vehicle 123"
        }
        let sut = TripHeaderCard(
            spec: .vehicle(vehicle, stop, nil, false),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )

        try XCTAssertNotNil(sut.inspect().find(text: stop.name))
        XCTAssertThrowsError(try sut.inspect().find(text: "Vehicle 123"))
    }

    func testDisplaysFerryVehicleLabel() throws {
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { $0.type = .ferry }
        let trip = objects.trip { _ in }
        let vehicle = objects.vehicle {
            $0.currentStatus = .inTransitTo
            $0.tripId = trip.id
            $0.label = "Ferry 123"
        }
        let sut = TripHeaderCard(
            spec: .vehicle(vehicle, stop, nil, false),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: EasternTimeInstant.now(),
            onFollowTrip: nil
        )

        try XCTAssertNotNil(sut.inspect().find(text: "Ferry 123"))
        try XCTAssertNotNil(sut.inspect().find(text: " • "))
        try XCTAssertNotNil(sut.inspect().find(text: "Next stop"))
    }

    func testDisplaysStatusDescription() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { _ in }
        let trip = objects.trip { _ in }

        let inTransitVehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .inTransitTo
            vehicle.tripId = trip.id
        }
        let inTransitSut = TripHeaderCard(
            spec: .vehicle(inTransitVehicle, stop, nil, false),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )
        try XCTAssertNotNil(inTransitSut.inspect().find(text: "Next stop"))

        let incomingVehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .incomingAt
            vehicle.tripId = trip.id
        }
        let incomingSut = TripHeaderCard(
            spec: .vehicle(incomingVehicle, stop, nil, false),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )
        try XCTAssertNotNil(incomingSut.inspect().find(text: "Approaching"))

        let stoppedVehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .stoppedAt
            vehicle.tripId = trip.id
        }
        let stoppedSut = TripHeaderCard(
            spec: .vehicle(stoppedVehicle, stop, nil, false),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )
        try XCTAssertNotNil(stoppedSut.inspect().find(text: "Now at"))
    }

    func testDisplaysBusCrowding() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { route in
            route.type = .bus
        }
        let trip = objects.trip { _ in }

        let notCrowdedVehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .inTransitTo
            vehicle.tripId = trip.id
            vehicle.occupancyStatus = .manySeatsAvailable
        }
        let notCrowdedSut = TripHeaderCard(
            spec: .vehicle(notCrowdedVehicle, stop, nil, false),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )
        try XCTAssertNotNil(notCrowdedSut.inspect().find(text: "Not crowded"))

        let someCrowdingVehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .inTransitTo
            vehicle.tripId = trip.id
            vehicle.occupancyStatus = .fewSeatsAvailable
        }
        let someCrowdingSut = TripHeaderCard(
            spec: .vehicle(someCrowdingVehicle, stop, nil, false),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )
        try XCTAssertNotNil(someCrowdingSut.inspect().find(text: "Some crowding"))

        let crowdedVehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .inTransitTo
            vehicle.tripId = trip.id
            vehicle.occupancyStatus = .standingRoomOnly
        }
        let crowdedSut = TripHeaderCard(
            spec: .vehicle(crowdedVehicle, stop, nil, false),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )
        try XCTAssertNotNil(crowdedSut.inspect().find(text: "Crowded"))
    }

    func testDifferentTrip() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { stop in stop.name = "Stop Name" }
        let route = objects.route { $0.type = .bus }
        let trip = objects.trip { _ in }
        let vehicle = objects.vehicle {
            $0.currentStatus = .inTransitTo
            $0.label = "Vehicle 123"
        }

        let sut = TripHeaderCard(
            spec: .finishingAnotherTrip(vehicle),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )
        try XCTAssertNotNil(sut.inspect().find(text: "Finishing another trip"))
        XCTAssertThrowsError(try sut.inspect().find(text: "Vehicle 123"))
        try XCTAssertThrowsError(sut.inspect().find(text: stop.name))
    }

    func testFinishingAnotherTripDisplaysFerryVehicleLabel() throws {
        let objects = ObjectCollectionBuilder()
        let route = objects.route { $0.type = .ferry }
        let trip = objects.trip { _ in }
        let vehicle = objects.vehicle {
            $0.currentStatus = .inTransitTo
            $0.label = "Ferry 123"
        }
        let sut = TripHeaderCard(
            spec: .finishingAnotherTrip(vehicle),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: EasternTimeInstant.now(),
            onFollowTrip: nil
        )

        try XCTAssertNotNil(sut.inspect().find(text: "Ferry 123"))
        try XCTAssertNotNil(sut.inspect().find(text: " • "))
        try XCTAssertNotNil(sut.inspect().find(text: "Finishing another trip"))
    }

    func testNoVehicle() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { stop in stop.name = "Stop Name" }
        let route = objects.route { _ in }
        let trip = objects.trip { _ in }

        let sut = TripHeaderCard(
            spec: .noVehicle,
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )
        try XCTAssertNotNil(sut.inspect().find(text: "Location not available yet"))
        try XCTAssertThrowsError(sut.inspect().find(text: stop.name))
    }

    func testAtTarget() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { _ in }
        let trip = objects.trip { _ in }

        let vehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .stoppedAt
            vehicle.tripId = trip.id
            vehicle.stopId = stop.id
        }
        let targeted = TripHeaderCard(
            spec: .vehicle(vehicle, stop, nil, false),
            trip: trip,
            targeted: true,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )

        XCTAssertNotNil(try targeted.inspect().find(imageName: "stop-pin-indicator"))

        let notTargeted = TripHeaderCard(
            spec: .vehicle(vehicle, stop, nil, false),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )

        XCTAssertThrowsError(try notTargeted.inspect().find(imageName: "stop-pin-indicator"))
    }

    func testAtTerminal() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { _ in }
        let trip = objects.trip { _ in }

        let vehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .stoppedAt
            vehicle.tripId = trip.id
            vehicle.stopId = stop.id
            vehicle.currentStopSequence = 0
        }
        let prediction = objects.prediction { prediction in
            prediction.departureTime = now.plus(minutes: 5)
        }

        let sut = TripHeaderCard(
            spec: .vehicle(vehicle, stop, .init(
                stop: stop,
                stopSequence: 0,
                disruption: nil,
                schedule: nil,
                prediction: prediction,
                vehicle: vehicle,
                routes: [],
                elevatorAlerts: []
            ), true),
            trip: trip,
            targeted: true,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )

        try XCTAssertNotNil(sut.inspect().find(text: "Waiting to depart"))
        try XCTAssertNotNil(sut.inspect().find(imageName: "stop-pin-indicator"))
        try XCTAssertNotNil(sut.inspect().find(UpcomingTripView.self))
    }

    func testTrackNumber() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { stop in stop.id = "place-rugg" }
        let platformStop = objects.stop { platformStop in
            platformStop.platformCode = "4"
            platformStop.vehicleType = .commuterRail
            platformStop.parentStationId = stop.id
        }
        let trip = objects.trip { _ in }

        let vehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .stoppedAt
            vehicle.tripId = trip.id
            vehicle.stopId = stop.id
            vehicle.currentStopSequence = 0
        }
        let prediction = objects.prediction { prediction in
            prediction.departureTime = now.plus(minutes: 5)
            prediction.stopId = platformStop.id
        }
        let route = objects.route { route in route.type = .commuterRail }

        let sut = TripHeaderCard(
            spec: .vehicle(vehicle, stop, .init(
                stop: stop,
                stopSequence: 0,
                disruption: nil,
                schedule: nil,
                prediction: prediction,
                predictionStop: platformStop,
                vehicle: vehicle,
                routes: [],
                elevatorAlerts: []
            ), true),
            trip: trip,
            targeted: true,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )

        try XCTAssertNotNil(sut.inspect().find(text: "Track 4"))
    }

    func testScheduled() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { stop in stop.name = "Stop Name" }
        let route = objects.route { $0.type = .bus }
        let trip = objects.trip { _ in }

        let schedule = objects.schedule { schedule in
            schedule.departureTime = now.plus(minutes: 5)
        }

        let sut = TripHeaderCard(
            spec: .scheduled(stop, .init(
                stop: stop,
                stopSequence: 0,
                disruption: nil,
                schedule: schedule,
                prediction: nil,
                vehicle: nil,
                routes: [],
                elevatorAlerts: []
            )),
            trip: trip,
            targeted: true,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )

        try XCTAssertNotNil(sut.inspect().find(text: "Scheduled to depart"))
        try XCTAssertNotNil(sut.inspect().find(text: stop.name))
        try XCTAssertNotNil(sut.inspect().find(UpcomingTripView.self))
        try XCTAssertThrowsError(sut.inspect().find(imageName: "fa-circle-info"))
    }

    func testScheduledTap() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { $0.type = .commuterRail }
        let trip = objects.trip { _ in }

        let schedule = objects.schedule { schedule in
            schedule.departureTime = now.plus(minutes: 5)
        }

        let tapExpectation = expectation(description: "card tapped")

        let sut = TripHeaderCard(
            spec: .scheduled(stop, .init(
                stop: stop,
                stopSequence: 0,
                disruption: nil,
                schedule: schedule,
                prediction: nil,
                vehicle: nil,
                routes: [route],
                elevatorAlerts: []
            )),
            trip: trip,
            targeted: true,
            route: route,
            routeAccents: .init(route: route),
            onTap: { tapExpectation.fulfill() },
            now: now,
            onFollowTrip: nil,
        )

        try sut.inspect().find(ViewType.ZStack.self).callOnTapGesture()
        wait(for: [tapExpectation], timeout: 1)
        try XCTAssertNotNil(sut.inspect().find(imageName: "fa-circle-info"))
    }

    func testAccessibility() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { stop in stop.name = "stop" }
        let route = objects.route { $0.type = .bus }
        let trip = objects.trip { _ in }
        let finishingVehicle = objects.vehicle { $0.currentStatus = .inTransitTo }

        let withTap = TripHeaderCard(
            spec: .finishingAnotherTrip(finishingVehicle),
            trip: trip,
            targeted: true,
            route: route,
            routeAccents: .init(route: route),
            onTap: {},
            now: now,
            onFollowTrip: nil,
        )
        XCTAssertEqual(
            "displays more information",
            try withTap.inspect().find(TripHeaderCard.self).find(ViewType.ZStack.self).accessibilityHint().string()
        )

        let withoutTap = TripHeaderCard(
            spec: .finishingAnotherTrip(finishingVehicle),
            trip: trip,
            targeted: true,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
        )
        XCTAssertEqual(
            "",
            try withoutTap.inspect().find(TripHeaderCard.self).find(ViewType.ZStack.self).accessibilityHint().string()
        )

        let vehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .incomingAt
            vehicle.tripId = trip.id
        }

        let withVehicleAtStop = TripHeaderCard(
            spec: .vehicle(vehicle, stop, nil, false),
            trip: trip,
            targeted: true,
            route: route,
            routeAccents: .init(route: route),
            onTap: {},
            now: now,
            onFollowTrip: nil,
        )
        XCTAssertNotNil(try withVehicleAtStop.inspect().find(
            viewWithAccessibilityLabel: "Selected bus Approaching stop, selected stop"
        ))

        let otherStop = objects.stop { stop in
            stop.name = "other stop"
        }
        let withVehicleAtOtherStop = TripHeaderCard(
            spec: .vehicle(vehicle, otherStop, nil, false),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: {},
            now: now,
            onFollowTrip: nil,
        )
        XCTAssertNotNil(try withVehicleAtOtherStop.inspect().find(
            viewWithAccessibilityLabel: "Selected bus Approaching other stop"
        ))

        let schedule = objects.schedule { schedule in
            schedule.departureTime = now.plus(minutes: 5)
        }
        let withScheduleAtStop = TripHeaderCard(
            spec: .scheduled(stop, .init(
                stop: stop,
                stopSequence: 0,
                disruption: nil,
                schedule: schedule,
                prediction: nil,
                vehicle: nil,
                routes: [],
                elevatorAlerts: []
            )),
            trip: trip,
            targeted: true,
            route: route,
            routeAccents: .init(route: route),
            onTap: {},
            now: now,
            onFollowTrip: nil,
        )
        XCTAssertNotNil(try withScheduleAtStop.inspect().find(
            viewWithAccessibilityLabel: "Selected bus scheduled to depart stop, selected stop"
        ))

        let withScheduleAtOtherStop = TripHeaderCard(
            spec: .scheduled(otherStop, .init(
                stop: otherStop,
                stopSequence: 0,
                disruption: nil,
                schedule: schedule,
                prediction: nil,
                vehicle: nil,
                routes: [],
                elevatorAlerts: []
            )),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: {},
            now: now,
            onFollowTrip: nil,
        )
        XCTAssertNotNil(try withScheduleAtOtherStop.inspect().find(
            viewWithAccessibilityLabel: "Selected bus scheduled to depart other stop"
        ))

        let boardingVehicle = objects.vehicle { boardingVehicle in
            boardingVehicle.currentStatus = .stoppedAt
            boardingVehicle.tripId = trip.id
        }
        let coreCRStop = objects.stop { stop in
            stop.name = "North Station"
            stop.id = "place-north"
        }
        let crRoute = objects.route { $0.type = .commuterRail }
        let platformStop = objects.stop { platformStop in
            platformStop.platformCode = "4"
            platformStop.vehicleType = .commuterRail
            platformStop.parentStationId = coreCRStop.id
        }
        let withTrackNumber = TripHeaderCard(
            spec: .vehicle(boardingVehicle, coreCRStop, .init(
                stop: stop, stopSequence: 0, disruption: nil, schedule: nil,
                prediction: objects.prediction { prediction in
                    prediction.departureTime = now.plus(minutes: 5)
                    prediction.stopId = platformStop.id
                }, predictionStop: platformStop, vehicle: boardingVehicle, routes: [], elevatorAlerts: []
            ), false),
            trip: trip,
            targeted: true,
            route: crRoute,
            routeAccents: .init(type: .commuterRail),
            onTap: {},
            now: now,
            onFollowTrip: nil,
        )
        XCTAssertNotNil(try withTrackNumber.inspect().find(viewWithAccessibilityLabel: "Boarding on track 4"))
        XCTAssertNotNil(try withTrackNumber.inspect().find(
            viewWithAccessibilityLabel: "Selected train Now at North Station, selected stop"
        ))
    }

    func testFollowButton() throws {
        let followExp = expectation(description: "follow button tapped")
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { _ in }
        let route = objects.route { _ in }
        let trip = objects.trip { _ in }
        let vehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .inTransitTo
            vehicle.tripId = trip.id
        }
        let sut = TripHeaderCard(
            spec: .vehicle(vehicle, stop, nil, false),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: { followExp.fulfill() }
        )

        try sut.inspect().find(button: "Follow").tap()
        wait(for: [followExp])
    }

    func testCarLevelCrowding() throws {
        let objects = TestData.clone()
        let rl = objects.getRoute(id: "Red")
        let rlTrip = objects.trip { $0.routeId = rl.id.idText }
        let kendallMIT = objects.getStop(id: "place-knncl")
        let rlVehicle = objects.vehicle { vehicle in
            vehicle.carriage { $0.occupancyStatus = .manySeatsAvailable }
            vehicle.carriage { $0.occupancyStatus = .fewSeatsAvailable }
            vehicle.carriage { $0.occupancyStatus = .standingRoomOnly }
            vehicle.carriage { $0.occupancyStatus = .noDataAvailable }
            vehicle.carriage { $0.occupancyStatus = .manySeatsAvailable }
            vehicle.carriage { $0.occupancyStatus = .notAcceptingPassengers }
            vehicle.currentStatus = .incomingAt
            vehicle.stopId = kendallMIT.id
            vehicle.tripId = rlTrip.id
        }
        let rlEntry = TripDetailsStopList.Entry(
            stop: kendallMIT,
            stopSequence: 0,
            disruption: nil,
            schedule: nil,
            prediction: objects.prediction { $0.departureTime = .now().plus(minutes: 3) },
            vehicle: rlVehicle,
            routes: [rl]
        )
        let sut = TripHeaderCard(
            spec: .vehicle(rlVehicle, kendallMIT, rlEntry, false),
            trip: rlTrip,
            targeted: false,
            route: rl,
            routeAccents: .init(route: rl),
            onTap: nil,
            now: .now(),
            onFollowTrip: {}
        )
        XCTAssertNotNil(try sut.inspect().find(imageName: "crowding-vehicle-front-icon"))
        XCTAssertNotNil(try sut.inspect().find(viewWithAccessibilityLabel: "Train crowding diagram"))
        XCTAssertEqual(
            try sut.inspect().find(viewWithAccessibilityLabel: "Car 1 of 6, Not crowded").image().actualImage().name(),
            "crowding-car-not-crowded"
        )
        XCTAssertEqual(
            try sut.inspect().find(viewWithAccessibilityLabel: "Car 2 of 6, Some crowding").image().actualImage()
                .name(),
            "crowding-car-some-crowding"
        )
        XCTAssertEqual(
            try sut.inspect().find(viewWithAccessibilityLabel: "Car 3 of 6, Crowded").image().actualImage().name(),
            "crowding-car-crowded"
        )
        XCTAssertEqual(
            try sut.inspect().find(viewWithAccessibilityLabel: "Car 4 of 6, Crowding unknown").image().actualImage()
                .name(),
            "crowding-car-unknown"
        )
        XCTAssertEqual(
            try sut.inspect().find(viewWithAccessibilityLabel: "Car 5 of 6, Not crowded").image().actualImage().name(),
            "crowding-car-not-crowded"
        )
        XCTAssertEqual(
            try sut.inspect().find(viewWithAccessibilityLabel: "Car 6 of 6, Not accepting passengers").image()
                .actualImage().name(),
            "crowding-car-not-accepting-passengers"
        )
    }

    func testTrackChangeAlert() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { stop in stop.name = "Stop Name" }
        let route = objects.route { $0.type = .commuterRail }
        let trip = objects.trip { _ in }
        let alert = objects.alert { $0.effect = .trackChange }

        let schedule = objects.schedule { schedule in
            schedule.departureTime = now.plus(minutes: 5)
        }

        let entry = TripDetailsStopList.Entry(
            stop: stop,
            stopSequence: 0,
            disruption: nil,
            schedule: schedule,
            prediction: nil,
            vehicle: nil,
            routes: [],
            elevatorAlerts: [],
            trackChange: TrackChange.Alert(alert: alert)
        )

        let sut = TripHeaderCard(
            spec: .scheduled(stop, entry),
            trip: trip,
            targeted: true,
            route: route,
            routeAccents: .init(route: route),
            onTap: {},
            now: now,
            onFollowTrip: nil,
        )

        try XCTAssertNotNil(sut.inspect().find(TrackChangePill.self))
        // The info icon should be its own button, since the card has a separate track change tap target
        try XCTAssertNotNil(sut.inspect().find(ViewType.Button.self))

        let notTargeted = TripHeaderCard(
            spec: .scheduled(stop, entry),
            trip: trip,
            targeted: false,
            route: route,
            routeAccents: .init(route: route),
            onTap: {},
            now: now,
            onFollowTrip: nil,
        )
        XCTAssertThrowsError(try notTargeted.inspect().find(TrackChangePill.self))
    }

    func testTrackChangeAlertTapWithFollowButton() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { stop in stop.name = "Stop Name" }
        let route = objects.route { $0.type = .commuterRail }
        let trip = objects.trip { _ in }
        let alert = objects.alert { $0.effect = .trackChange }
        let vehicle = objects.vehicle { vehicle in
            vehicle.currentStatus = .stoppedAt
            vehicle.tripId = trip.id
            vehicle.stopId = stop.id
            vehicle.currentStopSequence = 0
        }
        let prediction = objects.prediction { prediction in
            prediction.departureTime = now.plus(minutes: 5)
            prediction.stopId = stop.id
        }
        let entry = TripDetailsStopList.Entry(
            stop: stop,
            stopSequence: 0,
            disruption: nil,
            schedule: nil,
            prediction: prediction,
            vehicle: vehicle,
            routes: [],
            elevatorAlerts: [],
            trackChange: TrackChange.Alert(alert: alert)
        )

        let alertTapped = expectation(description: "alert details opened")
        let followTapped = expectation(description: "follow tapped")
        followTapped.isInverted = true

        let sut = TripHeaderCard(
            spec: .vehicle(vehicle, stop, entry, true),
            trip: trip,
            targeted: true,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: { followTapped.fulfill() },
            onOpenAlertDetails: { tapped in
                XCTAssertEqual(alert.id, tapped.id)
                alertTapped.fulfill()
            }
        )

        // The follow button is displayed alongside the track change pill
        try XCTAssertNotNil(sut.inspect().find(button: "Follow"))
        try XCTAssertNotNil(sut.inspect().find(TrackChangePill.self))

        // The innermost column containing both the stop name and the track change pill is the tap target
        let column = try XCTUnwrap(sut.inspect().findAll(ViewType.VStack.self, where: {
            (try? $0.find(text: "Stop Name")) != nil && (try? $0.find(TrackChangePill.self)) != nil
        }).last)
        try column.callOnTapGesture()

        wait(for: [alertTapped, followTapped], timeout: 1)
    }

    func testTrackChangeScheduledTap() throws {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let stop = objects.stop { stop in stop.name = "Stop Name" }
        let route = objects.route { $0.type = .commuterRail }
        let trip = objects.trip { _ in }
        let scheduledTrackChange = TrackChange.Scheduled(platformCode: "2", platformName: "Track 2")

        let schedule = objects.schedule { schedule in
            schedule.departureTime = now.plus(minutes: 5)
        }

        let entry = TripDetailsStopList.Entry(
            stop: stop,
            stopSequence: 0,
            disruption: nil,
            schedule: schedule,
            prediction: nil,
            vehicle: nil,
            routes: [],
            elevatorAlerts: [],
            trackChange: scheduledTrackChange
        )

        let explainerOpened = expectation(description: "scheduled track change explainer opened")

        let sut = TripHeaderCard(
            spec: .scheduled(stop, entry),
            trip: trip,
            targeted: true,
            route: route,
            routeAccents: .init(route: route),
            onTap: nil,
            now: now,
            onFollowTrip: nil,
            openExplainer: { type in
                switch onEnum(of: type) {
                case let .scheduledTrackChange(trackChange):
                    XCTAssertEqual("2", trackChange.data.platformCode)
                    XCTAssertEqual("Track 2", trackChange.data.platformName)
                    explainerOpened.fulfill()
                default:
                    XCTFail("expected scheduled track change explainer")
                }
            }
        )

        try XCTAssertNotNil(sut.inspect().find(TrackChangePill.self))

        // The innermost column containing both the stop name and the track change pill is the tap target
        let column = try XCTUnwrap(sut.inspect().findAll(ViewType.VStack.self, where: {
            (try? $0.find(text: "Stop Name")) != nil && (try? $0.find(TrackChangePill.self)) != nil
        }).last)
        try column.callOnTapGesture()

        wait(for: [explainerOpened], timeout: 1)
    }
}
