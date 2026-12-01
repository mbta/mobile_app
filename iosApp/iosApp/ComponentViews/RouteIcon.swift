//
//  RouteIcon.swift
//  iosApp
//
//  Created by Brady, Kayla on 5/15/24.
//  Copyright © 2024 MBTA. All rights reserved.
//

import Foundation
import Shared
import SwiftUI

func routeIcon(_ route: Route, _ decoration: Vehicle.Decoration) -> Image {
    routeIcon(route.type, decoration)
}

func routeIcon(_ route: Route) -> Image {
    routeIcon(route.type)
}

func routeIcon(_ routeType: RouteType, _ decoration: Vehicle.Decoration) -> Image {
    Image(routeIconResource(routeType, decoration))
}

func routeIcon(_ routeType: RouteType) -> Image {
    Image(routeIconResource(routeType))
}

func routeIconResource(_ routeType: RouteType, _ decoration: Vehicle.Decoration) -> ImageResource {
    switch decoration {
    case .googlyEyes: routeIconEyesResource(routeType)
    case .winterHoliday: routeIconWinterHolidayResource(routeType)
    default: routeIconResource(routeType)
    }
}

func routeIconResource(_ routeType: RouteType) -> ImageResource {
    switch routeType {
    case .bus: .modeBus
    case .commuterRail: .modeCr
    case .ferry: .modeFerry
    default: .modeSubway
    }
}

func routeIconEyesResource(_ routeType: RouteType) -> ImageResource {
    switch routeType {
    case .bus: .vehicleBusEyes
    case .commuterRail: .vehicleCrEyes
    case .ferry: .vehicleFerryEyes
    default: .vehicleSubwayEyes
    }
}

func routeIconWinterHolidayResource(_ routeType: RouteType) -> ImageResource {
    switch routeType {
    case .bus: .vehicleBusWinterHoliday
    case .commuterRail: .vehicleCrWinterHoliday
    case .ferry: .vehicleFerryWinterHoliday
    default: .vehicleSubwayWinterHoliday
    }
}

func routeSlashIcon(_ route: Route) -> Image {
    routeSlashIcon(route.type)
}

func routeSlashIcon(_ routeType: RouteType) -> Image {
    Image(routeSlashIconResource(routeType))
}

func routeSlashIconResource(_ routeType: RouteType) -> ImageResource {
    switch routeType {
    case .bus: .modeBusSlash
    case .commuterRail: .modeCrSlash
    case .ferry: .modeFerrySlash
    default: .modeSubwaySlash
    }
}
