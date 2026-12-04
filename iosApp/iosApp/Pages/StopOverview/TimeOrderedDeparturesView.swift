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
    let onTapRow: (SheetNavigationStackEntry) -> Void

    let inspection = Inspection<Self>()

    var body: some View {
        Group {
            ForEach(data.departures, id: \.id) { departure in
                let filters = departure.routeStopPageFilters
                row(
                    headsign: departure.headsign,
                    predictions: .Some(trip: departure.formatted, warningAlert: nil),
                    route: departure.route,
                    filters: filters
                )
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
                                filters: filters
                            )
                        }
                    }
                }
            }
        }
        .onReceive(inspection.notice) { inspection.visit(self, $0) }
        .enableInjection()
    }

    @ViewBuilder
    private func row(
        headsign: String,
        predictions: UpcomingFormat,
        route: Route,
        filters: RouteStopPageFilters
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
            HeadsignRowView(headsign: headsign, predictions: predictions, pillDecoration: .onRow(route: route))
        }
        .tint(.fill3)
        .padding(.horizontal, 16)
        .padding(.bottom, 14)
        .accessibilityHint(Text("Open for more arrivals"))
    }
}
