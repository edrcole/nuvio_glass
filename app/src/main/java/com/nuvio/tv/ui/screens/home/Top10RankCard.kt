package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text

internal val LocalTop10NetflixStyleEnabled = compositionLocalOf { true }
internal val LocalLiquidGlassSidebarInset = compositionLocalOf { 0.dp }

internal fun isTop10CatalogRow(title: String, catalogId: String?): Boolean {
    return title.contains("top 10", ignoreCase = true) ||
        title.contains("top10", ignoreCase = true) ||
        catalogId?.contains("top10", ignoreCase = true) == true ||
        catalogId?.contains("top_10", ignoreCase = true) == true
}

/**
 * Wraps a catalog poster card with a Netflix / Nuviofy-style giant rank number (1..10)
 * positioned behind the left edge of the poster.
 */
@Composable
internal fun Top10RankedCardWrapper(
    rank: Int,
    cardHeight: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val rankText = rank.toString()
    val isDoubleDigit = rank >= 10
    val numberSlotWidth = if (isDoubleDigit) 66.dp else 46.dp
    val fontSizeSp = remember(cardHeight, isDoubleDigit) {
        val base = (cardHeight.value * 0.72f).coerceIn(96f, 154f)
        if (isDoubleDigit) (base * 0.84f).sp else base.sp
    }
    val strokeWidthPx = with(LocalDensity.current) { 3.5.dp.toPx() }
    val letterSpacing = if (isDoubleDigit) (-10).sp else 0.sp

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .width(numberSlotWidth + 18.dp)
                .height(cardHeight)
                .zIndex(0f),
            contentAlignment = Alignment.BottomStart
        ) {
            val baseStyle = TextStyle(
                fontSize = fontSizeSp,
                fontWeight = FontWeight.Black,
                letterSpacing = letterSpacing,
                lineHeight = fontSizeSp
            )
            // Crisp metallic-white outer stroke
            Text(
                text = rankText,
                style = baseStyle.copy(
                    drawStyle = Stroke(
                        width = strokeWidthPx,
                        join = StrokeJoin.Round
                    )
                ),
                color = Color(0xFFD6D8DE).copy(alpha = 0.88f),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.offset(y = 10.dp)
            )
            // Deep dark inner fill for high contrast against any background
            Text(
                text = rankText,
                style = baseStyle,
                color = Color(0xFF0E1015),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.offset(y = 10.dp)
            )
        }

        Box(
            modifier = Modifier
                .padding(start = numberSlotWidth)
                .zIndex(1f),
            content = content
        )
    }
}
