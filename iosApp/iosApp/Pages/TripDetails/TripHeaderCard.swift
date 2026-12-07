//
//  TripHeaderCard.swift
//  iosApp
//
//  Created by esimon on 12/3/24.
//  Copyright © 2024 MBTA. All rights reserved.
//

import Foundation
import Shared
import SwiftUI

enum TripHeaderSpec {
    case finishingAnotherTrip(Vehicle)
    case noVehicle
    case scheduled(Stop, TripDetailsStopList.Entry)
    case vehicle(Vehicle, Stop, TripDetailsStopList.Entry?, Bool)
}

// swiftlint:disable:next type_body_length
struct TripHeaderCard: View {
    @ObserveInjection var inject
    let spec: TripHeaderSpec
    let trip: Trip
    let targeted: Bool
    let route: Route
    let routeAccents: TripRouteAccents
    let onTap: (() -> Void)?
    let now: EasternTimeInstant
    let onFollowTrip: (() -> Void)?
    var onOpenAlertDetails: (Shared.Alert) -> Void = { _ in }
    var openExplainer: (ExplainerType) -> Void = { _ in }
    var debugData: TripHeaderDebugData?

    @Environment(\.layoutDirection) var layoutDirection

    /// The track change alert for the stop shown in the header, if there is one and it is being displayed.
    private var trackChange: Shared.TrackChange? {
        guard targeted else { return nil }
        return switch spec {
        case let .scheduled(_, entry): entry.trackChange
        case let .vehicle(_, _, entry, _): entry?.trackChange
        default: nil
        }
    }

    private var onTrackChangeTap: (() -> Void)? {
        switch onEnum(of: trackChange) {
        case let .some(.alert(alert)): { onOpenAlertDetails(alert.alert) }
        case let .some(.scheduled(change)): { openExplainer(ExplainerType.ScheduledTrackChange(data: change)) }
        default: nil
        }
    }

    /// The whole card is only tappable if there's no competing track change tap handler.
    /// If both exist, they have separate tap areas within the card.
    private var onCardTap: (() -> Void)? { onTrackChangeTap == nil ? onTap : nil }

    private var moreInformationHint: String {
        NSLocalizedString(
            "displays more information",
            comment: "Screen reader hint for tapping on the trip details header on the stop page"
        )
    }

    var body: some View {
        ZStack(alignment: .leading) {
            VStack(spacing: 0) {
                switch spec {
                case .vehicle, .scheduled:
                    StickDiagram(
                        routeAccents.color,
                        [.init(
                            fromStop: "",
                            toStop: "",
                            fromLane: .center,
                            toLane: .center,
                            fromVPos: .center,
                            toVPos: .bottom
                        )]
                    )
                default: EmptyView()
                }
            }.padding(.leading, 12)
            HStack(spacing: 8) {
                tripMarker
                VStack(spacing: 0) {
                    HStack(spacing: 8) {
                        description
                            .accessibilityHeading(.h4)
                            .accessibilityAddTraits([.isHeader, .updatesFrequently])
                        Spacer()
                        tripIndicator
                    }
                    if case let .vehicle(vehicle, _, _, atTerminal) = spec, vehicle.hasCarLevelCrowding, !atTerminal {
                        carLevelCrowding
                    }
                    if let debugData {
                        debugView(debugData)
                    }
                }
            }
            .padding(.vertical, 16)
            .padding(.horizontal, 14)
            .frame(maxWidth: .infinity, minHeight: 56, alignment: .leading)
        }
        .background(Color.fill3)
        .foregroundStyle(Color.text)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(RoundedRectangle(cornerRadius: 8).stroke(Color.halo, lineWidth: 2))
        .padding([.horizontal], 6)
        .fixedSize(horizontal: false, vertical: true)
        .dynamicTypeSize(...DynamicTypeSize.accessibility3)
        .onTapGesture { if let onCardTap { onCardTap() } }
        .accessibilityElement(children: onCardTap != nil ? .combine : .contain)
        .accessibilityAddTraits(onCardTap != nil ? .isButton : [])
        .accessibilityHint(onCardTap != nil ? moreInformationHint : "")
        .enableInjection()
    }

    private func debugView(_ debugData: TripHeaderDebugData) -> some View {
        DebugView(content: {
            VStack(alignment: .leading) {
                ForEach(Array(debugData.lines.enumerated()), id: \.offset) { _, line in
                    Text(verbatim: line)
                }
            }
        })
    }

    @ViewBuilder private var carLevelCrowding: some View {
        switch spec {
        case let .vehicle(vehicle, _, _, atTerminal):
            let onlyHasNotAcceptingPassengers = vehicle.carriages?
                .allSatisfy { $0.occupancyStatus == .noDataAvailable || $0.occupancyStatus == .notAcceptingPassengers
                } ??
                false
            if vehicle.hasCarLevelCrowding, !atTerminal {
                HStack(spacing: 1) {
                    Image(.crowdingVehicleFrontIcon)
                        .foregroundStyle(routeAccents.color)
                        .accessibilityLabel(Text(
                            "Train crowding diagram",
                            comment: "Header for a diagram showing which train cars are crowded and which are not"
                        ))
                        .accessibilityHeading(.h5)
                        .accessibilityAddTraits(.isHeader)
                    ForEach(Array((vehicle.carriages ?? []).enumerated()), id: \.offset) { index, carriage in
                        let weebleIcon: ImageResource? = switch carriage.occupancyStatus.crowdingLevel {
                        case .notCrowded: .crowdingCarNotCrowded
                        case .someCrowding: .crowdingCarSomeCrowding
                        case .crowded: .crowdingCarCrowded
                        case .notAcceptingPassengers: .crowdingCarNotAcceptingPassengers
                        case nil: onlyHasNotAcceptingPassengers ? nil : .crowdingCarUnknown
                        }
                        let background = carLevelBackground(
                            crowding: carriage.occupancyStatus.crowdingLevel,
                            routeColor: routeAccents.color
                        )
                        if let weebleIcon {
                            Image(weebleIcon)
                                .foregroundStyle(routeAccents.textColor)
                                .frame(height: 18)
                                .frame(maxWidth: .infinity)
                                .background { background.clipShape(RoundedRectangle(cornerRadius: 2)) }
                                .accessibilityLabel(Text(
                                    "Car \(index + 1) of \((vehicle.carriages ?? []).count), \(crowdingText(carriage.occupancyStatus.crowdingLevel))",
                                    comment: "Screen reader text for a car within a train and its crowding level, ex. “Car 2 of 6, some crowding”"
                                ))
                                .accessibilityRemoveTraits(.isImage)
                        } else {
                            background.clipShape(RoundedRectangle(cornerRadius: 2))
                                .frame(height: 18)
                                .frame(maxWidth: .infinity)
                        }
                    }
                }
                .accessibilityElement(children: .contain)
                .padding(.top, 16)
                .environment(\.layoutDirection, layoutDirection == .leftToRight ? .rightToLeft : .leftToRight)
            }
        default: EmptyView()
        }
    }

    @ViewBuilder private func carLevelBackground(crowding: Vehicle.CrowdingLevel?, routeColor: Color) -> some View {
        ZStack {
            switch crowding {
            case .notCrowded:
                Color.white
                routeColor.opacity(0.5)
            case .someCrowding, nil: routeColor
            case .crowded:
                routeColor
                routeColor.blendMode(.multiply)
            case .notAcceptingPassengers: Color.deemphasized
            }
        }
    }

    @ViewBuilder private var vehicleCrowding: some View {
        switch spec {
        case let .vehicle(vehicle, _, _, atTerminal):
            if let crowding = vehicle.occupancyStatus.crowdingLevel, !vehicle.hasCarLevelCrowding, !atTerminal {
                HStack(alignment: .center, spacing: 8) {
                    let crowdingImage: ImageResource? = switch crowding {
                    case .crowded: .crowdingBusCrowded
                    case .notCrowded: .crowdingBusNotCrowded
                    case .someCrowding: .crowdingBusSomeCrowding
                    case .notAcceptingPassengers: nil
                    }
                    if let crowdingImage {
                        Image(crowdingImage).resizable().frame(width: 16, height: 12, alignment: .center).scaledToFit()
                        Text(crowdingText(crowding)).font(.footnote).foregroundStyle(Color.deemphasized)
                    }
                }
            }
        default: EmptyView()
        }
    }

    private func crowdingText(_ crowding: Vehicle.CrowdingLevel?) -> String {
        switch crowding {
        case .crowded: NSLocalizedString(
                "Crowded",
                comment: "Text for the highest crowding level, with no seats available"
            )
        case .notCrowded: NSLocalizedString(
                "Not crowded",
                comment: "Text for the lowest crowding level, with many available seats"
            )
        case .someCrowding: NSLocalizedString(
                "Some crowding",
                comment: "Text for a moderate crowding level, with some seats available"
            )
        case .notAcceptingPassengers: NSLocalizedString(
                "Not accepting passengers",
                comment: "Text for no crowding level because the car is not accepting passengers"
            )
        case nil: NSLocalizedString(
                "Crowding unknown",
                comment: "Text for a crowding level that is not known"
            )
        }
    }

    @ViewBuilder private var description: some View {
        switch spec {
        case let .finishingAnotherTrip(vehicle): finishingAnotherTripDescription(vehicle)
        case .noVehicle: noVehicleDescription
        case let .scheduled(_, stopEntry): scheduleDescription(stopEntry)
        case let .vehicle(vehicle, stop, stopEntry, atTerminal): vehicleDescription(
                vehicle,
                stop,
                stopEntry,
                atTerminal
            )
        }
    }

    @ViewBuilder private func finishingAnotherTripDescription(_ vehicle: Vehicle) -> some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 0) {
                vehicleLabel(vehicle)
                Text("Finishing another trip").font(Typography.footnote)
            }
            .fixedSize(horizontal: true, vertical: false)
            VStack(alignment: .leading) {
                vehicleLabel(vehicle)
                Text("Finishing another trip").font(Typography.footnote)
            }
        }
    }

    @ViewBuilder private var noVehicleDescription: some View {
        Text("Location not available yet").font(Typography.footnote)
    }

    @ViewBuilder private func scheduleDescription(
        _ stopEntry: TripDetailsStopList.Entry?
    ) -> some View {
        if let stopEntry {
            VStack(alignment: .leading, spacing: 4) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Scheduled to depart").font(Typography.footnote)
                    Text(stopEntry.stop.name)
                        .font(Typography.headlineBold)
                }
                .accessibilityElement(children: .combine)
                .accessibilityLabel(scheduleDescriptionAccessibilityText(stopEntry))
                if let track = stopEntry.trackNumber, targeted {
                    TrackNumber(track: track)
                }
            }
            .tappableWhenAction(onTrackChangeTap, hint: moreInformationHint)
        }
    }

    private func scheduleDescriptionAccessibilityText(
        _ stopEntry: TripDetailsStopList.Entry
    ) -> Text {
        targeted ? Text(
            "Selected \(routeAccents.type.typeText(isOnly: true)) scheduled to depart \(stopEntry.stop.name), selected stop",
            comment: """
            Screen reader text for the departure status on the trip details page when the stop is selected,
            ex '[train] scheduled to depart [Alewife]' or '[bus] scheduled to depart [Harvard], selected stop'
            """
        ) : Text(
            "Selected \(routeAccents.type.typeText(isOnly: true)) scheduled to depart \(stopEntry.stop.name)",
            comment: """
            Screen reader text for the departure status on the trip details page,
            ex '[train] scheduled to depart [Alewife]' or '[bus] scheduled to depart [Harvard]'
            """
        )
    }

    @ViewBuilder private func vehicleDescription(
        _ vehicle: Vehicle, _ stop: Stop, _ entry: TripDetailsStopList.Entry?, _ atTerminal: Bool
    ) -> some View {
        if vehicle.tripId == trip.id {
            VStack(alignment: .leading, spacing: 2) {
                VStack(alignment: .leading, spacing: 4) {
                    VStack(alignment: .leading, spacing: 4) {
                        ViewThatFits(in: .horizontal) {
                            HStack(spacing: 0) {
                                vehicleLabel(vehicle)
                                vehicleStatusDescription(vehicle.currentStatus, atTerminal)
                                    .font(Typography.footnote)
                            }
                            VStack(alignment: .leading) {
                                vehicleLabel(vehicle)
                                vehicleStatusDescription(vehicle.currentStatus, atTerminal)
                                    .font(Typography.footnote)
                            }
                        }
                        Text(stop.name)
                            .font(Typography.headlineBold)
                    }
                    .accessibilityElement(children: .combine)
                    .accessibilityLabel(vehicleDescriptionAccessibilityText(vehicle, stop, atTerminal))

                    if let track = entry?.trackNumber, targeted {
                        TrackNumber(track: track)
                    }
                }
                .tappableWhenAction(onTrackChangeTap, hint: moreInformationHint)
                vehicleCrowding
            }
            .accessibilityElement(children: .combine)
        }
    }

    @ViewBuilder private func vehicleLabel(_ vehicle: Vehicle) -> some View {
        if routeAccents.type == .ferry, let label = vehicle.label {
            HStack(spacing: 0) {
                Text(label)
                    .font(Typography.footnoteItalic)
                Text(verbatim: " • ")
                    .font(Typography.footnoteItalic)
            }
        }
    }

    private func vehicleDescriptionAccessibilityText(
        _ vehicle: Vehicle, _ stop: Stop, _ atTerminal: Bool
    ) -> Text {
        let typeLabel = routeAccents.type.typeText(isOnly: true)
        let statusLabel = vehicleStatusString(vehicle.currentStatus, atTerminal)
        return targeted ? Text(
            "Selected \(typeLabel) \(statusLabel) \(stop.name), selected stop",
            comment: """
            Screen reader text for the vehicle status on the trip details page when the stop is selected,
            ex 'Selected [train] [approaching] [Alewife], selected stop' or 'Selected [bus] [now at] [Harvard], selected stop'
            Possible values for the vehicle status are "Approaching", "Next stop", or "Now at"
            """
        ) : Text(
            "Selected \(typeLabel) \(statusLabel) \(stop.name)",
            comment: """
            Screen reader text for the vehicle status on the trip details page,
            ex 'Selected [train] [approaching] [Alewife]' or 'Selected [bus] [now at] [Harvard]'
            Possible values for the vehicle status are "Approaching", "Next stop", or "Now at"
            """
        )
    }

    @ViewBuilder private func vehicleStatusDescription(
        _ vehicleStatus: Vehicle.CurrentStatus,
        _ atTerminal: Bool
    ) -> some View {
        Text(vehicleStatusString(vehicleStatus, atTerminal))
    }

    private func vehicleStatusString(
        _ vehicleStatus: Vehicle.CurrentStatus,
        _ atTerminal: Bool
    ) -> String {
        switch vehicleStatus {
        case .incomingAt: NSLocalizedString(
                "Approaching",
                comment: "Label for a vehicle's next stop. For example: Approaching Alewife"
            )
        case .inTransitTo: NSLocalizedString(
                "Next stop",
                comment: "Label for a vehicle's next stop. For example: Next stop Alewife"
            )
        case .stoppedAt: atTerminal ? NSLocalizedString(
                "Waiting to depart",
                comment: """
                Label for a vehicle stopped at a terminal station waiting to start a trip.
                For example: Waiting to depart Alewife
                """
            ) : NSLocalizedString(
                "Now at",
                comment: "Label for a where a vehicle is currently stopped. For example: Now at Alewife"
            )
        }
    }

    @ViewBuilder private var tripMarker: some View {
        switch spec {
        case .finishingAnotherTrip, .noVehicle: vehicleCircle
        case .scheduled:
            StopDot(routeAccents: routeAccents, targeted: targeted)
                .frame(width: 36, height: 36)
        case let .vehicle(vehicle, stop, _, _): vehiclePuck(vehicle, stop)
        }
    }

    @ViewBuilder private var vehicleCircle: some View {
        ZStack {
            Circle()
                .frame(width: 32, height: 32)
                .foregroundStyle(routeAccents.color)
            routeIcon(routeAccents.type)
                .resizable()
                .frame(width: 27.5, height: 27.5)
                .foregroundColor(routeAccents.textColor)
        }
        .frame(width: 36, height: 36)
        .accessibilityHidden(true)
    }

    @ViewBuilder private func vehiclePuck(_ vehicle: Vehicle, _: Stop) -> some View {
        ZStack {
            VehicleMarkerView(
                vehicle: vehicle.butWith(bearing: 180),
                routeAccents: routeAccents,
                isSelected: false,
                onTap: {},
                enlargeIfDecorated: false
            )
            .padding(-8)
            .overlay {
                if targeted, vehicle.currentStatus == .stoppedAt {
                    Image(.stopPinIndicator)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 20, height: 26)
                        .padding(.bottom, 36)
                }
            }
        }
        .accessibilityHidden(true)
        .padding(.bottom, 6)
    }

    @ViewBuilder private var tripIndicator: some View {
        VStack(alignment: .trailing) {
            switch spec {
            case .finishingAnotherTrip, .noVehicle: if onTap != nil { InfoIcon() }
            case .vehicle:
                if let onFollowTrip {
                    FollowButton(action: onFollowTrip, routeAccents: routeAccents)
                } else { liveIndicator }
            case .scheduled: EmptyView()
            }

            if let upcomingTripViewState {
                HStack(alignment: .center, spacing: 4) {
                    if case .scheduled = spec, let onTap {
                        scheduledInfoIcon(onTap)
                    }
                    UpcomingTripView(
                        prediction: upcomingTripViewState,
                        routeType: routeAccents.type,
                        hideRealtimeIndicators: true
                    ).foregroundStyle(Color.deemphasized)
                }
            }
        }
    }

    /// If the whole card is tappable, the icon is purely decorative. Otherwise, the card has a competing track change
    /// tap target, so the icon is the only thing that triggers `onTap`.
    @ViewBuilder private func scheduledInfoIcon(_ onTap: @escaping () -> Void) -> some View {
        if onTrackChangeTap == nil {
            InfoIcon()
        } else {
            Button(action: onTap) {
                InfoIcon()
                    .padding(4)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(moreInformationHint))
        }
    }

    @ViewBuilder private var liveIndicator: some View {
        HStack {
            Image(.liveData)
                .resizable()
                .frame(width: 16, height: 16)
            Text("Live", comment: "Indicates that data is being updated in real-time")
                .font(Typography.footnote)
        }
        .opacity(0.6)
        .accessibilityElement()
        .accessibilityAddTraits(.isHeader)
        .accessibilityLabel(Text(
            "Real-time arrivals updating live",
            comment: "VoiceOver label for real-time indicator icon"
        ))
    }

    var upcomingTripViewState: UpcomingTripView.State? {
        let entry: TripDetailsStopList.Entry? = switch spec {
        case let .vehicle(_, _, stopEntry, atTerminal): atTerminal ? stopEntry : nil
        case let .scheduled(_, stopEntry): stopEntry
        default: nil
        }
        guard let entry else { return nil }
        guard let formatted = entry.format(trip: trip, now: now, route: route)
        else { return nil }
        switch onEnum(of: formatted) {
        case let .disruption(disruption): return .disruption(
                .init(alert: disruption.alert),
                iconName: disruption.iconName
            )
        case let .some(some): return .some(some.trips[0].format)
        default: return nil
        }
    }
}

private extension View {
    /// Makes the view its own tap target, separate from the rest of the trip header card.
    @ViewBuilder func tappableWhenAction(_ action: (() -> Void)?, hint: String) -> some View {
        if let action {
            contentShape(Rectangle())
                .onTapGesture(perform: action)
                .accessibilityAddTraits(.isButton)
                .accessibilityHint(hint)
        } else {
            self
        }
    }
}

struct TripVehicleCard_Previews: PreviewProvider {
    static var previews: some View {
        let now = EasternTimeInstant.now()
        let objects = ObjectCollectionBuilder()
        let red = objects.route { route in
            route.id = "Red"
            route.longName = "Red Line"
            route.color = "DA291C"
            route.type = RouteType.heavyRail
            route.textColor = "FFFFFF"
        }
        let trip = objects.trip { trip in
            trip.id = "1234"
            trip.headsign = "Alewife"
        }
        let vehicle = Vehicle(
            id: "y1234",
            bearing: nil,
            carriages: [],
            currentStatus: __Bridge__Vehicle_CurrentStatus.inTransitTo,
            currentStopSequence: 30,
            directionId: 1,
            label: "1234",
            latitude: 0.0,
            longitude: 0.0,
            occupancyStatus: .noDataAvailable,
            updatedAt: now.minus(seconds: 10),
            routeId: .init("66"),
            stopId: "place-davis",
            tripId: trip.id,
            decoration: .pride
        )

        let stop = objects.stop { stop in
            stop.name = "Davis"
        }

        List {
            TripHeaderCard(
                spec: .vehicle(vehicle, stop, nil, false),
                trip: trip,
                targeted: false,
                route: red,
                routeAccents: TripRouteAccents(route: red),
                onTap: nil,
                now: now,
                onFollowTrip: nil,
            )
        }
        .withFixedSettings([:])
        .previewDisplayName("VehicleCard")
    }
}

#Preview("Car Level Crowding") {
    let objects = TestData.clone()
    let ol = objects.getRoute(id: "Orange")
    let rl = objects.getRoute(id: "Red")
    let bl = objects.route {
        $0.color = "003DA5"
        $0.textColor = "FFFFFF"
    }
    let olTrip = objects.trip { $0.routeId = ol.id.idText }
    let rlTrip = objects.trip { $0.routeId = rl.id.idText }
    let blTrip = objects.trip { $0.routeId = bl.id.idText }
    let backBay = objects.getStop(id: "place-bbsta")
    let kendallMIT = objects.getStop(id: "place-knncl")
    let orientHeights = objects.stop { $0.name = "Orient Heights" }
    let olVehicle = objects.vehicle { vehicle in
        vehicle.carriage { $0.occupancyStatus = .manySeatsAvailable }
        vehicle.carriage { $0.occupancyStatus = .fewSeatsAvailable }
        vehicle.carriage { $0.occupancyStatus = .standingRoomOnly }
        vehicle.carriage { $0.occupancyStatus = .fewSeatsAvailable }
        vehicle.carriage { $0.occupancyStatus = .fewSeatsAvailable }
        vehicle.carriage { $0.occupancyStatus = .manySeatsAvailable }
        vehicle.currentStatus = .incomingAt
        vehicle.stopId = backBay.id
        vehicle.tripId = olTrip.id
    }
    let rlVehicle = objects.vehicle { vehicle in
        vehicle.carriage { $0.occupancyStatus = .manySeatsAvailable }
        vehicle.carriage { $0.occupancyStatus = .fewSeatsAvailable }
        vehicle.carriage { $0.occupancyStatus = .standingRoomOnly }
        vehicle.carriage { $0.occupancyStatus = .noDataAvailable }
        vehicle.carriage { $0.occupancyStatus = .manySeatsAvailable }
        vehicle.currentStatus = .incomingAt
        vehicle.stopId = kendallMIT.id
        vehicle.tripId = rlTrip.id
    }
    let rlVehicleNoPassengers = objects.vehicle { vehicle in
        vehicle.carriage { $0.occupancyStatus = .manySeatsAvailable }
        vehicle.carriage { $0.occupancyStatus = .fewSeatsAvailable }
        vehicle.carriage { $0.occupancyStatus = .standingRoomOnly }
        vehicle.carriage { $0.occupancyStatus = .fewSeatsAvailable }
        vehicle.carriage { $0.occupancyStatus = .notAcceptingPassengers }
        vehicle.carriage { $0.occupancyStatus = .fewSeatsAvailable }
        vehicle.currentStatus = .incomingAt
        vehicle.stopId = kendallMIT.id
        vehicle.tripId = rlTrip.id
    }
    let blVehicle = objects.vehicle { vehicle in
        vehicle.carriage { _ in }
        vehicle.carriage { _ in }
        vehicle.carriage { _ in }
        vehicle.carriage { _ in }
        vehicle.carriage { $0.occupancyStatus = .notAcceptingPassengers }
        vehicle.carriage { _ in }
        vehicle.currentStatus = .incomingAt
        vehicle.stopId = orientHeights.id
        vehicle.tripId = blTrip.id
    }
    let olEntry = TripDetailsStopList.Entry(
        stop: backBay,
        stopSequence: 0,
        disruption: nil,
        schedule: nil,
        prediction: objects.prediction { $0.departureTime = .now().plus(minutes: 3) },
        vehicle: olVehicle,
        routes: [ol]
    )
    let rlEntry = TripDetailsStopList.Entry(
        stop: kendallMIT,
        stopSequence: 0,
        disruption: nil,
        schedule: nil,
        prediction: objects.prediction { $0.departureTime = .now().plus(minutes: 3) },
        vehicle: rlVehicle,
        routes: [rl]
    )
    let blEntry = TripDetailsStopList.Entry(
        stop: orientHeights,
        stopSequence: 0,
        disruption: nil,
        schedule: nil,
        prediction: objects.prediction { $0.departureTime = .now().plus(minutes: 3) },
        vehicle: blVehicle,
        routes: [bl]
    )

    VStack {
        TripHeaderCard(
            spec: .vehicle(olVehicle, backBay, olEntry, false),
            trip: olTrip,
            targeted: false,
            route: ol,
            routeAccents: .init(route: ol),
            onTap: nil,
            now: .now(),
            onFollowTrip: {}
        )
        TripHeaderCard(
            spec: .vehicle(rlVehicle, kendallMIT, rlEntry, false),
            trip: rlTrip,
            targeted: false,
            route: rl,
            routeAccents: .init(route: rl),
            onTap: nil,
            now: .now(),
            onFollowTrip: {}
        )
        TripHeaderCard(
            spec: .vehicle(rlVehicleNoPassengers, kendallMIT, rlEntry, false),
            trip: rlTrip,
            targeted: false,
            route: rl,
            routeAccents: .init(route: rl),
            onTap: nil,
            now: .now(),
            onFollowTrip: {}
        )
        TripHeaderCard(
            spec: .vehicle(blVehicle, orientHeights, blEntry, false),
            trip: blTrip,
            targeted: false,
            route: bl,
            routeAccents: .init(route: bl),
            onTap: nil,
            now: .now(),
            onFollowTrip: {}
        )
    }
}
