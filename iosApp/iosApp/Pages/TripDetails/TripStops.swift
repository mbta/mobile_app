//
//  TripStops.swift
//  iosApp
//
//  Created by esimon on 12/3/24.
//  Copyright © 2024 MBTA. All rights reserved.
//

import Shared
import SwiftUI

struct TripStops: View {
    @ObserveInjection var inject
    let targetId: String
    let stops: TripDetailsStopList
    let stopSequence: Int?
    let headerSpec: TripHeaderSpec?
    let now: EasternTimeInstant
    let onTapLink: (TripDetailsStopList.Entry) -> Void
    let onOpenAlertDetails: (Shared.Alert) -> Void
    let openExplainer: (ExplainerType) -> Void
    let route: Route
    let routeAccents: TripRouteAccents
    let global: GlobalResponse?
    let showTransfers: Bool
    let splitStops: TripDetailsStopList.TargetSplit

    @State private var stopsExpanded = false

    private var routeTypeText: String { routeAccents.type.typeText(isOnly: true) }
    private var collapsedStops: [TripDetailsStopList.Entry]? { splitStops.collapsedStops }
    private var stopsAway: Int? { collapsedStops?.count }
    private var target: TripDetailsStopList.Entry? { splitStops.targetStop }
    private var hideTarget: Bool {
        if case .scheduled = headerSpec, target != nil, target == stops.startTerminalEntry { true } else { false }
    }

    init(
        targetId: String,
        stops: TripDetailsStopList,
        stopSequence: Int?,
        headerSpec: TripHeaderSpec?,
        now: EasternTimeInstant,
        onTapLink: @escaping (TripDetailsStopList.Entry) -> Void,
        onOpenAlertDetails: @escaping (Shared.Alert) -> Void,
        openExplainer: @escaping (ExplainerType) -> Void = { _ in },
        route: Route,
        routeAccents: TripRouteAccents,
        global: GlobalResponse?,
        showTransfers: Bool = false
    ) {
        self.targetId = targetId
        self.stops = stops
        self.stopSequence = stopSequence
        self.headerSpec = headerSpec
        self.now = now
        self.onTapLink = onTapLink
        self.onOpenAlertDetails = onOpenAlertDetails
        self.openExplainer = openExplainer
        self.route = route
        self.routeAccents = routeAccents
        self.global = global
        self.showTransfers = showTransfers

        splitStops = stops.splitForTarget(
            targetStopId: targetId,
            targetStopSequence: KotlinInt(value: stopSequence),
            globalData: global
        )
    }

    var showFirstStopSeparately: Bool {
        switch headerSpec {
        case .finishingAnotherTrip, .noVehicle: true
        default: false
        }
    }

    var stopListContext: StopListContext {
        .trip(MatcherData(value: route.id), stops.trip.directionId, stops.trip.id)
    }

    private var transfers: [TripDetailsStopList] { showTransfers ? splitStops.followingTransfers : [] }
    private var lastDisplayedEntry: TripDetailsStopList.Entry? {
        transfers.last?.stops.last ?? splitStops.followingStops.last
    }

    @ViewBuilder
    func stopList(
        list: [TripDetailsStopList.Entry],
        trip: Trip? = nil,
        route listRoute: Route? = nil,
        lastStopSequence: Int32? = nil,
        showDownstreamAlerts: Bool = false
    ) -> some View {
        ForEach(list, id: \.stopSequence) { stop in
            TripStopRow(
                stop: stop,
                trip: trip ?? stops.trip,
                now: now,
                onTapLink: onTapLink,
                onOpenAlertDetails: onOpenAlertDetails,
                route: listRoute ?? route,
                routeAccents: routeAccents,
                stopListContext: stopListContext,
                globalData: global,
                showDownstreamAlert: showDownstreamAlerts,
                lastStop: stop.stopSequence == lastStopSequence,
                background: Color.fill2
            )
        }
    }

    var body: some View {
        ZStack {
            Color.fill2
                .withRoundedBorder(color: Color.halo, width: 2)
                .padding(.horizontal, 6)
                .padding(
                    .bottom,
                    lastDisplayedEntry?.disruption?.alert.significance(atTime: now) == .major ? 6 : 0
                )
            VStack(alignment: .center, spacing: 0) {
                if showFirstStopSeparately, let firstStop = splitStops.firstStop {
                    TripStopRow(
                        stop: firstStop,
                        trip: stops.trip,
                        now: now,
                        onTapLink: onTapLink,
                        onOpenAlertDetails: onOpenAlertDetails,
                        route: route,
                        routeAccents: routeAccents,
                        stopListContext: stopListContext,
                        globalData: global,
                        firstStop: true,
                        background: .fill2
                    )
                }
                if let collapsedStops, !collapsedStops.isEmpty, let stopsAway, let target {
                    DisclosureGroup(
                        isExpanded: $stopsExpanded,
                        content: {
                            VStack(spacing: 0) {
                                stopList(list: collapsedStops, lastStopSequence: stops.stops.last?.stopSequence)
                            }
                        },
                        label: {
                            HStack(spacing: 0) {
                                Text(
                                    "\(stopsAway, specifier: "%ld") stops away",
                                    comment: "How many stops away the vehicle is from the target stop"
                                )
                                .foregroundStyle(Color.text)
                                .padding(.leading, 0)
                                .accessibilityLabel(nStopsAwayLabel(stopsAway: stopsAway, target: target))
                                .accessibilityInputLabels([
                                    Text(
                                        "\(stopsAway, specifier: "%ld")stops away",
                                        comment: "Voice Control alias to abbreviate “7 stops away” to “7stops” rather than just “7”"
                                    ),
                                    nStopsAwayLabel(stopsAway: stopsAway, target: target),
                                ])
                                .accessibilityHint(stopsExpanded ? Text(
                                    "Hides remaining stops",
                                    comment: """
                                    Screen reader hint explaining what happens when 'x stops away'
                                    is selected when it's already open (closes the accordion listing those stops)
                                    """
                                ) : Text(
                                    "Lists remaining stops",
                                    comment: """
                                    Screen reader hint explaining what happens when 'x stops away'
                                    is selected (open an accordion listing those stops)
                                    """
                                ))
                                .accessibilityAddTraits(.updatesFrequently)
                                Spacer()
                            }
                            .frame(maxWidth: .infinity, minHeight: 56)
                        }
                    )
                    .disclosureGroupStyle(.stopList(routeAccents: routeAccents, context: stopListContext))
                }
                if let target, !hideTarget {
                    // If the target is the first stop and there's no vehicle,
                    // it's already displayed in the trip header
                    TripStopRow(
                        stop: target,
                        trip: stops.trip,
                        now: now,
                        onTapLink: onTapLink,
                        onOpenAlertDetails: onOpenAlertDetails,
                        openExplainer: openExplainer,
                        route: route,
                        routeAccents: routeAccents,
                        stopListContext: stopListContext,
                        globalData: global,
                        targeted: true,
                        firstStop: showFirstStopSeparately && target == stops.startTerminalEntry,
                        background: Color.fill3
                    )
                }
                stopList(
                    list: splitStops.followingStops,
                    lastStopSequence: transfers.isEmpty ? stops.stops.last?.stopSequence : nil,
                    showDownstreamAlerts: true
                )
                ForEach(Array(transfers.enumerated()), id: \.offset) { index, transfer in
                    stopList(
                        list: transfer.stops,
                        trip: transfer.trip,
                        route: global?.getRoute(routeId: transfer.trip.routeId) ?? route,
                        lastStopSequence: index == transfers.count - 1 ? transfer.stops.last?.stopSequence : nil,
                        showDownstreamAlerts: true
                    )
                }
            }
            .padding(.top, 56)
            .overlay(alignment: .topLeading) {
                if !showFirstStopSeparately {
                    StickDiagram(
                        routeAccents.color,
                        RouteBranchSegment.StickConnection.companion.forward(
                            stopBefore: "",
                            stop: nil,
                            stopAfter: "",
                            lane: .center
                        )
                    ).frame(maxHeight: 56).padding(.leading, 42)
                }
            }
        }
        .padding(.horizontal, 10)
        .padding(.bottom, 48)
        .enableInjection()
    }

    private func nStopsAwayLabel(stopsAway: Int, target: TripDetailsStopList.Entry) -> Text {
        Text(
            "\(routeTypeText) is \(stopsAway, specifier: "%ld") stops away from \(target.stop.name)",
            comment: """
            VoiceOver label for how many stops away a vehicle is from a stop,
            ex 'bus is 4 stops away from Harvard'
            """
        )
    }
}

#Preview {
    let objects = ObjectCollectionBuilder()
    let route = objects.route { route in
        route.color = "FFC72C"
        route.shortName = "109"
        route.textColor = "000000"
        route.type = .bus
    }
    let stops = (1 ... 10).map { index in
        objects.stop { stop in
            stop.name = "Stop \(index)"
            stop.wheelchairBoarding = .accessible
        }
    }
    let trip = objects.trip { _ in }
    let now = EasternTimeInstant.now()
    let alertStartIndex = 7
    let alert = objects.alert { $0.effect = .shuttle }
    let stopList = TripDetailsStopList(
        trip: trip,
        stops: stops.enumerated().map { index, stop in
            .init(
                stop: stop,
                stopSequence: Int32(index),
                disruption: index >= alertStartIndex ? .init(alert: alert, iconName: "alert-borderless-suspension") :
                    nil,
                schedule: nil,
                prediction: objects
                    .prediction { $0.departureTime = now.plus(minutes: Int32(2 * index)) },
                vehicle: nil,
                routes: []
            )
        }
    )

    ScrollView {
        TripStops(
            targetId: stops[4].id,
            stops: stopList,
            stopSequence: 4,
            headerSpec: .noVehicle,
            now: now,
            onTapLink: { _ in },
            onOpenAlertDetails: { _ in },
            route: route,
            routeAccents: .init(route: route),
            global: .init(objects: objects)
        )
    }
    .padding(12)
    .font(Typography.body)
    .withFixedSettings([:])
}
