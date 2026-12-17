//
//  TimeOrderedDeparturesView.swift
//  iosApp
//
//  Created by Kayla Brady on 12/3/26.
//  Copyright © 2026 MBTA. All rights reserved.
//
import Shared
import SwiftUI

struct TimeOrderedDeparturesView: View {
    @ObserveInjection var inject

    let data: TimeOrderedDepartures
    var favorites: Favorites?
    let onTapRow: (SheetNavigationStackEntry) -> Void

    let inspection = Inspection<Self>()

    var body: some View {
        Group {
            if !data.departures.isEmpty {
                VStack(spacing: 0) {
                    ForEach(Array(data.departures.enumerated()), id: \.element.id) { index, departure in
                        navigationLink(
                            headsign: departure.headsign,
                            predictions: .Some(
                                trip: departure.formatted,
                                warningAlert: departure.warningAlert
                            ),
                            route: departure.route,
                            filters: departure.routeStopPageFilters
                        )
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        // TODO: Add accessibility description for the row and translation
                        .accessibilityHint(Text(verbatim: "Open for trip details"))
                        if index < data.departures.count - 1 {
                            HaloSeparator()
                        }
                    }
                }
                .background(Color.fill3)
                .withRoundedBorder(width: 2)
                .padding(.top, 2)
                .padding(.horizontal, 16)
                .padding(.bottom, 14)
            }

            if data.laterPredictionsUnavailable {
                Text("Later predictions not available yet")
                    .font(Typography.footnote)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 16)
                    .padding(.bottom, 14)
            }

            if !data.noDepartures.isEmpty {
                Text("No upcoming departures")
                    .font(Typography.headlineBold)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 16)
                    .padding(.bottom, 14)
                ForEach(data.noDepartures, id: \.id) { item in
                    let filters = RouteStopPageFilters(
                        stopId: item.stop.id,
                        routeStopFilter: .init(routeId: item.lineOrRoute.id, directionId: item.direction.id),
                        tripFilter: nil
                    )
                    switch onEnum(of: item.format) {
                    case let .single(single):
                        row(
                            headsign: single.headsign ?? item.direction.destination ?? "",
                            predictions: single.format,
                            route: single.route ?? item.lineOrRoute.sortRoute,
                            filters: filters
                        )
                    case let .branched(branched):
                        ForEach(branched.branchRows) { branch in
                            row(
                                headsign: branch.headsign,
                                predictions: branch.format,
                                route: branch.route ?? item.lineOrRoute.sortRoute,
                                filters: filters,
                                warningAlertIconName: branched.warningAlert?.iconName
                            )
                        }
                    }
                }
            }
        }
        .onReceive(inspection.notice) { inspection.visit(self, $0) }
        .enableInjection()
    }

    private func row(
        headsign: String,
        predictions: UpcomingFormat,
        route: Route,
        filters: RouteStopPageFilters,
        warningAlertIconName: String? = nil
    ) -> some View {
        navigationLink(
            headsign: headsign,
            predictions: predictions,
            route: route,
            filters: filters,
            warningAlertIconName: warningAlertIconName
        )
        .padding(.horizontal, 16)
        .padding(.bottom, 14)
        .accessibilityHint(Text("Open for more arrivals"))
    }

    private func navigationLink(
        headsign: String,
        predictions: UpcomingFormat,
        route: Route,
        filters: RouteStopPageFilters,
        warningAlertIconName: String? = nil
    ) -> some View {
        SheetNavigationLink(
            value: .routeStop(
                stopId: filters.stopId,
                routeStopFilter: filters.routeStopFilter,
                tripFilter: filters.tripFilter
            ),
            action: { entry in
                onTapRow(entry)
            },
            showChevron: true
        ) {
            HeadsignRowView(
                headsign: headsign,
                predictions: predictions,
                pillDecoration: .onRow(
                    route: route,
                    isFavorite: favorites?.isFavorite(filters.routeStopDirection) ?? false,
                    warningAlertIconName: warningAlertIconName
                )
            )
        }
        .tint(.fill3)
    }
}

struct DepartureGroupingToggle: View {
    @ObserveInjection var inject

    let mode: DepartureGroupingMode
    let setMode: (DepartureGroupingMode) -> Void

    private let byRouteLabel = NSLocalizedString(
        "By route",
        comment: """
        A label for a picker that lets the user choose whether to see the departures \
        grouped by route or by time.
        """
    )
    private let byTimeLabel = NSLocalizedString(
        "By time",
        comment: "A label displayed in a picker that allows the user to sort the departures by time."
    )

    var body: some View {
        HStack(spacing: 0) {
            ForEach([DepartureGroupingMode.byRoute, .byTime], id: \.self) { option in
                let isSelected = mode == option
                Button(action: { setMode(option) }) {
                    Text(option == .byRoute ? byRouteLabel : byTimeLabel)
                        .font(Typography.callout)
                        .foregroundStyle(Color.text)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .background(isSelected ? Color.fill3 : Color.clear)
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                }
                .accessibilityAddTraits(isSelected ? [.isSelected] : [])
            }
        }
        .frame(height: 34)
        .padding(2)
        .background(Color.halo)
        .withRoundedBorder(radius: 10, width: 0)
        .padding(.horizontal, 14)
        .enableInjection()
    }
}
