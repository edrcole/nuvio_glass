package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

/** Titles a long Home row shows before See all, where that is on. Every title is still on the See all page. */
internal const val HOME_ROW_SEE_ALL_AFTER = 60

/** Only catalog rows have a page to open; Continue Watching and collections never end this way. */
internal fun homeRowEndsWithSeeAll(row: HeroCarouselRow): Boolean {
    if (row.catalogId.isNullOrBlank() || row.addonId.isNullOrBlank() || row.apiType.isNullOrBlank()) return false
    val count = row.items.list.size
    return count > HOME_ROW_SEE_ALL_AFTER || (count == HOME_ROW_SEE_ALL_AFTER && row.hasMore)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ModernSeeAllCard(width: Dp, height: Dp, cornerRadius: Dp, onFocused: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(cornerRadius)
    Card(
        onClick = onClick,
        modifier = Modifier.width(width).height(height).onFocusChanged { if (it.isFocused) onFocused() },
        shape = CardDefaults.shape(shape = shape),
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            focusedContainerColor = NuvioTheme.colors.BackgroundCard
        ),
        border = CardDefaults.border(
            focusedBorder = Border(border = NuvioTheme.focusRing.border(2.dp), shape = shape)
        ),
        scale = CardDefaults.scale(focusedScale = 1f)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm, Alignment.CenterVertically)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(NuvioTheme.spacing.xxl),
                tint = NuvioTheme.colors.TextSecondary
            )
            Text(
                text = stringResource(R.string.action_see_all),
                style = MaterialTheme.typography.titleSmall,
                color = NuvioTheme.colors.TextSecondary
            )
        }
    }
}
