package com.mbta.tid.mbta_app.android.stopOverview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mbta.tid.mbta_app.android.R
import com.mbta.tid.mbta_app.android.component.HeadsignRowView
import com.mbta.tid.mbta_app.android.component.NavDrilldownRow
import com.mbta.tid.mbta_app.android.component.PillDecoration
import com.mbta.tid.mbta_app.android.component.PredictionsNotAvailableYetRow
import com.mbta.tid.mbta_app.android.util.Typography
import com.mbta.tid.mbta_app.android.util.modifiers.haloContainer
import com.mbta.tid.mbta_app.model.DepartureGroupingMode
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.RouteStopDirection
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.RouteStopPageFilters
import com.mbta.tid.mbta_app.model.TileFilter
import com.mbta.tid.mbta_app.model.UpcomingFormat
import com.mbta.tid.mbta_app.model.stopOverviewPage.TimeOrderedDepartures

@Composable
fun DepartureGroupingToggle(
    mode: DepartureGroupingMode,
    setMode: (DepartureGroupingMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = DepartureGroupingMode.entries
    Box(modifier.padding(horizontal = 14.dp)) {
        SingleChoiceSegmentedButtonRow(
            Modifier.fillMaxWidth()
                .height(38.dp)
                // 2.dp makes the border and background color overlap
                .haloContainer(
                    2.1.dp,
                    backgroundColor = MaterialTheme.colorScheme.outline,
                ),
            space = (-2).dp,
        ) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = mode == option,
                    onClick = { setMode(option) },
                    shape = RoundedCornerShape(6.dp),
                    colors =
                        SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.background,
                            inactiveContainerColor = Color.Transparent,
                        ),
                    icon = {},
                    border = BorderStroke(0.dp, Color.Transparent),
                    contentPadding = PaddingValues(0.dp),
                    label = {
                        Text(
                            when (option) {
                                DepartureGroupingMode.ByRoute -> stringResource(R.string.by_route)
                                DepartureGroupingMode.ByTime -> stringResource(R.string.by_time)
                            },
                            style = Typography.callout,
                        )
                    },
                )
            }
        }
    }
}

fun LazyListScope.timeOrderedDepartureItems(
    departures: TimeOrderedDepartures,
    openRouteStop: (RouteStopPageFilters) -> Unit,
    isFavorite: (RouteStopDirection) -> Boolean? = { false },
) {
    if (departures.departures.isNotEmpty()) {
        item(key = "departures-rows") {
            Column(
                verticalArrangement = Arrangement.spacedBy(1.dp),
                modifier =
                    Modifier.haloContainer(2.dp).background(MaterialTheme.colorScheme.outline),
            ) {
                departures.departures.forEach { departure ->
                    val routeStopDirection = departure.routeStopPageFilters.routeStopDirection
                    val isFavorited = isFavorite(routeStopDirection) == true
                    NavDrilldownRow(
                        onClick = {
                            openRouteStop(departure.routeStopPageFilters)
                        },
                        onClickLabel = stringResource(R.string.departure_tile_on_click_label),
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 16.dp),
                    ) { modifier ->
                        HeadsignRowView(
                            departure.headsign,
                            UpcomingFormat.Some(departure.formatted, departure.warningAlert),
                            modifier,
                            pillDecoration =
                                PillDecoration.OnRow(
                                    LineOrRoute.Route(departure.route),
                                    isFavorited,
                                ),
                        )
                    }
                    if (departure.showLaterPredictionsUnavailable) {
                        PredictionsNotAvailableYetRow(departure.route, isFavorited) {
                            openRouteStop(
                                departure.routeStopPageFilters.copy(
                                    tileFilter = TileFilter.PredictionsNotYetAvailable,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    if (departures.predictionsUnavailable.isNotEmpty() || departures.noDepartures.isNotEmpty()) {
        item(key = "missing-departures-section") {
            Column(
                verticalArrangement = Arrangement.spacedBy(1.dp),
                modifier =
                    Modifier.haloContainer(2.dp).background(MaterialTheme.colorScheme.outline),
            ) {
                if (departures.predictionsUnavailable.isNotEmpty()) {
                    MissingDeparturesSection(
                        stringResource(R.string.predictions_not_available),
                        departures.predictionsUnavailable,
                        openRouteStop,
                        isFavorite,
                    )
                }

                if (departures.noDepartures.isNotEmpty()) {
                    MissingDeparturesSection(
                        stringResource(R.string.no_upcoming_departures),
                        departures.noDepartures,
                        openRouteStop,
                        isFavorite,
                    )
                }
            }
        }
    }
}

@Composable
fun MissingDeparturesSection(
    header: String,
    noDepartureRows: List<TimeOrderedDepartures.NoDepartures>,
    openRouteStop: (RouteStopPageFilters) -> Unit,
    isFavorite: (RouteStopDirection) -> Boolean?,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(
                    colorResource(R.color.fill2),
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            header,
            style = Typography.subheadlineSemibold,
        )
    }
    noDepartureRows.forEach { noDepartures ->
        val routeStopPageFilters =
            RouteStopPageFilters(
                noDepartures.stop.id,
                RouteStopFilter(noDepartures.lineOrRoute.id, noDepartures.direction.id),
                null,
            )
        val isFavorite = isFavorite(routeStopPageFilters.routeStopDirection) == true
        NavDrilldownRow(
            onClick = {
                openRouteStop(routeStopPageFilters)
            },
            onClickLabel = stringResource(R.string.departure_tile_on_click_label),
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 16.dp),
        ) { modifier ->
            HeadsignRowView(
                noDepartures.headsign ?: noDepartures.direction.destination ?: "",
                noDepartures.format,
                modifier,
                pillDecoration =
                    PillDecoration.OnRow(
                        noDepartures.displayRoute?.let { LineOrRoute.Route(it) }
                            ?: noDepartures.lineOrRoute,
                        isFavorite = isFavorite,
                    ),
            )
        }
    }
}
