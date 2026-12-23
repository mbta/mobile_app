package com.mbta.tid.mbta_app.android.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mbta.tid.mbta_app.android.R
import com.mbta.tid.mbta_app.android.util.Typography
import com.mbta.tid.mbta_app.model.Route

@Composable
fun PredictionsNotAvailableYetRow(route: Route, isFavorite: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.background(colorResource(R.color.fill2))
            .fillMaxWidth()
            .clickable(
                onClickLabel =
                    stringResource(R.string.predictions_not_available_yet_on_click_label),
                onClick = onClick,
            )
            .padding(vertical = 10.dp, horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoutePill(route, type = RoutePillType.Fixed, isFavorite = isFavorite)
        Text(
            stringResource(R.string.later_predictions_not_available_yet),
            Modifier.weight(1f),
            style = Typography.footnote,
        )
        Icon(
            painterResource(R.drawable.fa_circle_info),
            contentDescription = null,
            tint = colorResource(R.color.text),
        )
    }
}
