package com.mbta.tid.mbta_app.android.stopOverview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mbta.tid.mbta_app.android.component.HeadsignRowView
import com.mbta.tid.mbta_app.android.component.PillDecoration
import com.mbta.tid.mbta_app.android.util.Typography
import com.mbta.tid.mbta_app.model.DepartureGroupingMode
import com.mbta.tid.mbta_app.model.LeafFormat
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.RouteStopPageFilters
import com.mbta.tid.mbta_app.model.UpcomingFormat
import com.mbta.tid.mbta_app.model.response.GlobalResponse
import com.mbta.tid.mbta_app.model.stopOverviewPage.TimeOrderedDepartures

// TODO: All strings in this file are placeholders until designs are finalized, then localize them

/** Everything needed to show the "By time" mode. Only provided when the feature flag is enabled. */
data class TimeOrderedProps(
    val mode: DepartureGroupingMode,
    val departures: TimeOrderedDepartures?,
    val setMode: (DepartureGroupingMode) -> Unit,
    val setRouteFilter: (Set<LineOrRoute.Id>) -> Unit,
    val openRouteStop: (RouteStopPageFilters) -> Unit,
)

@Composable
fun DepartureGroupingToggle(
    mode: DepartureGroupingMode,
    setMode: (DepartureGroupingMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = DepartureGroupingMode.entries
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth().padding(horizontal = 15.dp)) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = mode == option,
                onClick = { setMode(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) {
                Text(
                    when (option) {
                        DepartureGroupingMode.ByRoute -> "By route"
                        DepartureGroupingMode.ByTime -> "By time"
                    },
                )
            }
        }
    }
}

fun timeOrderedPillFilters(
    departures: TimeOrderedDepartures,
    globalData: GlobalResponse?,
): List<PillFilter> = departures.filterOptions.map { PillFilter.from(it.lineOrRoute, globalData) }

fun toggledRouteFilter(
    departures: TimeOrderedDepartures,
    pillFilter: PillFilter,
): Set<LineOrRoute.Id> =
    if (pillFilter.id in departures.selectedRouteIds) departures.selectedRouteIds - pillFilter.id
    else departures.selectedRouteIds + pillFilter.id

fun LazyListScope.timeOrderedDepartureItems(
    departures: TimeOrderedDepartures,
    openRouteStop: (RouteStopPageFilters) -> Unit,
) {
    items(departures.departures, key = { it.id }) { departure ->
        HeadsignRowView(
            departure.headsign,
            UpcomingFormat.Some(departure.formatted, null),
            Modifier.clickable { openRouteStop(departure.routeStopPageFilters) },
            pillDecoration = PillDecoration.OnRow(departure.route),
        )
    }

    if (departures.laterPredictionsUnavailable) {
        item(key = "later-predictions-unavailable") {
            Text("Later predictions not available yet", style = Typography.footnote)
        }
    }

    if (departures.noDepartures.isNotEmpty()) {
        item(key = "no-departures-header") {
            Text("No upcoming departures", style = Typography.headlineBold)
        }
        items(departures.noDepartures, key = { it.id }) { noDepartures ->
            val routeStopPageFilters =
                RouteStopPageFilters(
                    noDepartures.stop.id,
                    RouteStopFilter(noDepartures.lineOrRoute.id, noDepartures.direction.id),
                    null,
                )
            val defaultRoute = noDepartures.lineOrRoute.sortRoute
            val modifier = Modifier.clickable { openRouteStop(routeStopPageFilters) }
            when (val format = noDepartures.format) {
                is LeafFormat.Single ->
                    HeadsignRowView(
                        format.headsign ?: noDepartures.direction.destination ?: "",
                        format.format,
                        modifier,
                        pillDecoration = PillDecoration.OnRow(format.route ?: defaultRoute),
                    )
                is LeafFormat.Branched ->
                    format.branchRows.forEach { branch ->
                        HeadsignRowView(
                            branch.headsign,
                            branch.format,
                            modifier,
                            pillDecoration = PillDecoration.OnRow(branch.route ?: defaultRoute),
                        )
                    }
            }
        }
    }
}
