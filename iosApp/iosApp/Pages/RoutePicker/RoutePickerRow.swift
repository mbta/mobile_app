//
//  RoutePickerRow.swift
//  iosApp
//
//  Created by Brandon Rodriguez on 7/21/25.
//  Copyright © 2025 MBTA. All rights reserved.
//

import Shared
import SwiftUI

struct RoutePickerRow: View {
    @ObserveInjection var inject
    let route: LineOrRoute
    let onTap: () -> Void

    var body: some View {
        Button(
            action: onTap,
            label: {
                HStack(spacing: 0) {
                    HStack(spacing: 8) {
                        RoutePill(
                            route: route.sortRoute,
                            line: (route as? LineOrRoute.Line)?.line,
                            type: .fixed
                        )
                        // Route pill VoiceOver text is redundant except for bus
                        .accessibilityHidden(route.type != .bus)
                        Text(route.longName)
                            .multilineTextAlignment(.leading)
                            .foregroundColor(Color.text)
                    }
                    .padding(.leading, 4)
                    Spacer()
                    Image(.faChevronRight)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 8)
                        .padding(.horizontal, 8)
                        .foregroundColor(Color.deemphasized)
                }
                .padding(.horizontal, 8)
                .padding(.vertical, 12)
            }
        ).preventScrollTaps()
            .enableInjection()
    }
}
