package com.mbta.tid.mbta_app.android.stopOverview

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mbta.tid.mbta_app.android.R
import com.mbta.tid.mbta_app.android.component.RoutePill
import com.mbta.tid.mbta_app.android.component.RoutePillType
import com.mbta.tid.mbta_app.android.util.Typography
import com.mbta.tid.mbta_app.android.util.contrast
import com.mbta.tid.mbta_app.android.util.modifiers.haloContainer
import com.mbta.tid.mbta_app.model.LineOrRoute
import com.mbta.tid.mbta_app.model.RouteCardData
import com.mbta.tid.mbta_app.model.RouteStopDirection
import com.mbta.tid.mbta_app.model.RouteStopFilter
import com.mbta.tid.mbta_app.model.stopOverviewPage.PillFilter

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StopOverviewFilterPills(
    servedRoutes: List<PillFilter>,
    filter: RouteStopFilter? = null,
    onTapRoutePill: (PillFilter) -> Unit,
    onClearFilter: (() -> Unit)?,
    multiSelection: Set<LineOrRoute.Id>? = null,
    routeCards: List<RouteCardData> = emptyList(),
    isFavorite: (RouteStopDirection) -> Boolean? = { false },
) {
    val selectedIds = multiSelection ?: setOfNotNull(filter?.routeId)
    val favoriteIds = PillFilter.favoriteIds(routeCards, isFavorite)
    val sortedRoutes = PillFilter.favoritesFirst(servedRoutes, favoriteIds)

    @Composable
    fun pillHint(pillFilter: PillFilter): String {
        val filteredToPill = pillFilter.id in selectedIds
        return if (filteredToPill) {
            stringResource(R.string.stop_filter_pills_remove_hint)
        } else {
            stringResource(R.string.stop_filter_pills_filter_hint)
        }
    }

    Box(Modifier.fillMaxWidth().height(56.dp)) {
        val scrollState = rememberScrollState()

        Row(
            Modifier.horizontalScroll(scrollState)
                .padding(horizontal = 15.dp)
                .align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (filterBy in sortedRoutes) {
                key(filterBy.id) {
                    val isActive = selectedIds.isEmpty() || filterBy.id in selectedIds
                    val requester = remember { BringIntoViewRequester() }
                    val pillModifier =
                        Modifier.padding(end = 8.dp)
                            .minimumInteractiveComponentSize()
                            .bringIntoViewRequester(requester)
                            .clickable(
                                onClickLabel = pillHint(filterBy),
                                onClick = { onTapRoutePill(filterBy) },
                            )
                            .semantics {
                                role = Role.Button
                                selected = isActive
                            }

                    when (filterBy) {
                        is PillFilter.ByRoute -> {
                            RoutePill(
                                filterBy.route,
                                line = filterBy.line,
                                type = RoutePillType.Flex,
                                isActive = isActive,
                                modifier = pillModifier,
                                isFavorite = filterBy.id in favoriteIds,
                            )
                        }
                        is PillFilter.ByLine -> {
                            RoutePill(
                                route = null,
                                line = filterBy.line,
                                type = RoutePillType.Flex,
                                isActive = isActive,
                                modifier = pillModifier,
                                isFavorite = filterBy.id in favoriteIds,
                            )
                        }
                    }

                    LaunchedEffect(filter) {
                        if (filter?.routeId == filterBy.id) {
                            requester.bringIntoView()
                        }
                    }
                }
            }
        }

        if (selectedIds.isNotEmpty() && onClearFilter != null) {
            Button(
                modifier =
                    Modifier.height(36.dp)
                        .align(Alignment.CenterEnd)
                        .padding(end = 14.dp)
                        .haloContainer(2.dp),
                onClick = onClearFilter,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.contrast(),
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    stringResource(R.string.filter_show_all),
                    modifier = Modifier.padding(horizontal = 16.dp),
                    style = Typography.body.merge(colorResource(R.color.fill1)),
                )
            }
        }
    }
}
