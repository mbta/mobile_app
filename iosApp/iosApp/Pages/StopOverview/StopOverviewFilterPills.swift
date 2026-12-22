//
//  StopOverviewFilterPills.swift
//  iosApp
//
//  Created by Simon, Emma on 4/17/24.
//  Copyright © 2024 MBTA. All rights reserved.
//

import Shared
import SwiftUI

struct StopOverviewFilterPills: View {
    @ObserveInjection var inject

    let servedRoutes: [PillFilter]
    let tapRoutePill: (PillFilter) -> Void
    var filter: RouteStopFilter?
    var setFilter: (RouteStopFilter?) -> Void
    var multiSelection: Set<LineOrRoute.Id>?
    var routeCards: [RouteCardData] = []
    var favorites: Favorites?

    private var favoriteIds: Set<LineOrRoute.Id> {
        PillFilter.companion.favoriteIds(routeCards: routeCards, isFavorite: {
            KotlinBoolean(bool: favorites?.isFavorite($0) ?? false)
        })
    }

    private var selectedIds: Set<LineOrRoute.Id> {
        multiSelection ?? Set([filter?.routeId].compactMap { $0 })
    }

    var body: some View {
        let favoriteIds = favoriteIds
        let sortedRoutes = PillFilter.companion.favoritesFirst(pills: servedRoutes, favoriteIds: favoriteIds)
        HStack(spacing: 0) {
            ScrollViewReader { proxy in
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack {
                        ForEach(sortedRoutes, id: \.id) { filterBy in
                            let isSelected = selectedIds.contains(filterBy.id)
                            let isActive = selectedIds.isEmpty || isSelected
                            let routePillHint = isSelected
                                ? "Removes the filter for this route"
                                : "Applies a filter so that only arrivals from this route are displayed"
                            switch onEnum(of: filterBy) {
                            case let .byRoute(route):
                                RoutePill(
                                    route: route.route,
                                    line: nil,
                                    type: .flex,
                                    isActive: isActive,
                                    isFavorite: favoriteIds.contains(filterBy.id)
                                )
                                .accessibilityAddTraits(isSelected ? [.isSelected] : [])
                                .accessibilityAddTraits(.isButton)
                                .accessibilityHint(routePillHint)
                                .frame(minWidth: 44, minHeight: 44, alignment: .center)
                                .onTapGesture { tapRoutePill(filterBy) }
                            case let .byLine(line):
                                RoutePill(
                                    route: nil,
                                    line: line.line,
                                    type: .flex,
                                    isActive: isActive,
                                    isFavorite: favoriteIds.contains(filterBy.id)
                                )
                                .accessibilityAddTraits(isSelected ? [.isSelected] : [])
                                .accessibilityAddTraits(.isButton)
                                .accessibilityHint(routePillHint)
                                .frame(minWidth: 44, minHeight: 44, alignment: .center)
                                .onTapGesture { tapRoutePill(filterBy) }
                            }
                        }
                    }
                    .padding(.horizontal, 15)
                }
                .task {
                    // no way to run code after appear, so instead, launch task before and wait
                    try? await Task.sleep(for: .milliseconds(10))
                    if let filteredRoute = filter?.routeId {
                        proxy.scrollTo(filteredRoute, anchor: .center)
                    }
                }
                .onChange(of: filter) { newFilter in
                    if let filteredRoute = newFilter?.routeId {
                        proxy.scrollTo(filteredRoute, anchor: .center)
                    }
                }
            }
            if !selectedIds.isEmpty {
                Button(action: { setFilter(nil) }) {
                    Text("All", comment: "Button label for clearing selected route to display all routes at a station")
                        .foregroundStyle(Color.fill1)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 6)
                        .frame(minHeight: 32)
                        .background(Color.contrast)
                        .withRoundedBorder(width: 2)
                        .accessibilityLabel(Text(
                            "All routes",
                            comment: """
                            VoiceOver label for the button to clear
                            selected route to display all routes at a station"
                            """
                        ))
                        .accessibilityHint(Text(
                            "Removes selected filter so that arrivals from all routes are displayed",
                            comment: """
                            VoiceOver hint for the button to
                            clear selected route to display all routes at a station
                            """
                        ))
                }
                .padding(.trailing, 16)
            }
        }
        .frame(height: 56)
        .enableInjection()
    }
}
