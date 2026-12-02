package com.mbta.tid.mbta_app.android.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import com.mbta.tid.mbta_app.android.R
import com.mbta.tid.mbta_app.model.Route
import com.mbta.tid.mbta_app.model.RouteType
import com.mbta.tid.mbta_app.model.Vehicle

@Composable fun routeIcon(route: Route) = routeIcon(route.type)

@Composable
fun routeIcon(route: Route, decoration: Vehicle.Decoration) = routeIcon(route.type, decoration)

@Composable
fun routeIcon(route: RouteType, decoration: Vehicle.Decoration) =
    when (decoration) {
        Vehicle.Decoration.GooglyEyes -> painterResource(id = routeIconEyesId(route))
        Vehicle.Decoration.WinterHoliday -> painterResource(id = routeIconWinterHolidayId(route))
        else -> routeIcon(route)
    }

@Composable fun routeIcon(routeType: RouteType) = painterResource(id = routeIconId(routeType))

@Composable
fun routeSlashIcon(routeType: RouteType) = painterResource(id = routeSlashIconId(routeType))

@Composable
private fun routeIconEyesId(routeType: RouteType) =
    when (routeType) {
        RouteType.BUS -> R.drawable.vehicle_bus_eyes
        RouteType.COMMUTER_RAIL -> R.drawable.vehicle_cr_eyes
        RouteType.FERRY -> R.drawable.vehicle_ferry_eyes
        else -> R.drawable.vehicle_subway_eyes
    }

@Composable
private fun routeIconWinterHolidayId(routeType: RouteType) =
    when (routeType) {
        RouteType.BUS -> R.drawable.vehicle_bus_winter_holiday
        RouteType.COMMUTER_RAIL -> R.drawable.vehicle_cr_winter_holiday
        RouteType.FERRY -> R.drawable.vehicle_ferry_winter_holiday
        else -> R.drawable.vehicle_subway_winter_holiday
    }

@Composable
private fun routeIconId(routeType: RouteType) =
    when (routeType) {
        RouteType.BUS -> R.drawable.mode_bus
        RouteType.COMMUTER_RAIL -> R.drawable.mode_cr
        RouteType.FERRY -> R.drawable.mode_ferry
        else -> R.drawable.mode_subway
    }

@Composable
private fun routeSlashIconId(routeType: RouteType) =
    when (routeType) {
        RouteType.BUS -> R.drawable.mode_bus_slash
        RouteType.COMMUTER_RAIL -> R.drawable.mode_cr_slash
        RouteType.FERRY -> R.drawable.mode_ferry_slash
        else -> R.drawable.mode_subway_slash
    }
