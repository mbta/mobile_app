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
                            lineOrRoute: LineOrRoute.Route(route: departure.route),
                            filters: departure.routeStopPageFilters
                        )
                        .padding(.vertical, 10)
                        .accessibilityHint(Text(
                            "displays more information about this trip",
                            comment: "Screen reader hint for tapping a departure card in stop details"
                        ))
                        if departure.showLaterPredictionsUnavailable {
                            HaloSeparator()
                            predictionsUnavailableLink(departure)
                                .padding(.horizontal, 16)
                                .padding(.vertical, 10)
                                .background(Color.fill2)
                        }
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

            if !data.predictionsUnavailable.isEmpty || !data.noDepartures.isEmpty {
                VStack(spacing: 0) {
                    if !data.predictionsUnavailable.isEmpty {
                        missingDeparturesSection(
                            header: NSLocalizedString("Predictions not available",
                                                      comment: "Header on a section of routes with service but missing predictions"),
                            noDepartureRows: data.predictionsUnavailable
                        )
                    }

                    if !data.noDepartures.isEmpty {
                        missingDeparturesSection(
                            header: NSLocalizedString("No upcoming departures",
                                                      comment: "Header on a section of routes without service today"),
                            noDepartureRows: data.noDepartures
                        )
                    }
                }.background(Color.fill3)
                    .withRoundedBorder(width: 2)
                    .padding(.top, 2)
                    .padding(.horizontal, 16)
                    .padding(.bottom, 14)
            }
        }
        .onReceive(inspection.notice) { inspection.visit(self, $0) }
        .enableInjection()
    }

    private func predictionsUnavailableLink(_ departure: TimeOrderedDepartures.Departure) -> some View {
        let filters = departure.routeStopPageFilters
        return SheetNavigationLink(
            value: .routeStop(
                stopId: filters.stopId,
                routeStopFilter: filters.routeStopFilter,
                tileFilter: TileFilter.PredictionsNotYetAvailable()
            ),
            action: onTapRow,
            showChevron: false
        ) {
            HStack(spacing: 8) {
                RoutePill(
                    route: departure.route,
                    type: .fixed,
                    isFavorite: favorites?.isFavorite(filters.routeStopDirection) ?? false
                )
                Text("Later predictions not available yet")
                    .font(Typography.footnote)
                    .multilineTextAlignment(.leading)
                Spacer()
                Image(.faCircleInfo)
                    .resizable()
                    .frame(width: 16, height: 16)
                    .accessibilityHidden(true)
            }
            .foregroundStyle(Color.text)
        }
        .accessibilityHint(Text(
            "displays more information about later trips",
            comment: "Screen reader hint for tapping the predictions not available yet tile in stop details"
        ))
    }

    @ViewBuilder
    private func missingDeparturesSection(header: String,
                                          noDepartureRows: [TimeOrderedDepartures.NoDepartures]) -> some View {
        Text(header)
            .font(Typography.subheadlineSemibold)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(Color.fill2)
        ForEach(Array(noDepartureRows.enumerated()), id: \.element.id) { index, noDepartureRow in
            let filters = RouteStopPageFilters(
                stopId: noDepartureRow.stop.id,
                routeStopFilter: .init(
                    routeId: noDepartureRow.lineOrRoute.id,
                    directionId: noDepartureRow.direction.id
                ),
                tileFilter: nil
            )
            navigationLink(
                headsign: noDepartureRow.headsign ?? noDepartureRow.direction.destination ?? "",
                predictions: noDepartureRow.format,
                lineOrRoute: noDepartureRow.route.map {
                    LineOrRoute.Route(route: $0)
                } ?? noDepartureRow.lineOrRoute,
                filters: filters,
            )
            .padding(.vertical, 10)
            .accessibilityHint(Text("Open for more arrivals"))

            if index < data.departures.count - 1 {
                HaloSeparator()
            }
        }
    }

    private func navigationLink(
        headsign: String,
        predictions: UpcomingFormat,
        lineOrRoute: LineOrRoute,
        filters: RouteStopPageFilters,
        warningAlertIconName: String? = nil
    ) -> some View {
        SheetNavigationLink(
            value: .routeStop(
                stopId: filters.stopId,
                routeStopFilter: filters.routeStopFilter,
                tileFilter: filters.tileFilter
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
                    lineOrRoute: lineOrRoute,
                    isFavorite: favorites?.isFavorite(filters.routeStopDirection) ?? false,
                    warningAlertIconName: warningAlertIconName
                )
            )
        }
        .tint(.fill3)
        .padding(.leading, 16)
        .padding(.trailing, 11)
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
