package com.nuvio.tv.livetv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/** How far the small picture has grown: 0 in its place in the guide, 1 over the whole screen. */
@Stable
internal class StageGrow(full: Boolean) {
    private val moving = Animatable(if (full) 1f else 0f)
    var full by mutableStateOf(full)
    /** False where there is nothing to grow from: the picture then changes place at once. */
    var able by mutableStateOf(false)

    val at: Float get() = if (able) moving.value else if (full) 1f else 0f
    /** The picture sits still in the guide: its corners and messages may be drawn. */
    val resting: Boolean by derivedStateOf { at == 0f }

    suspend fun go() {
        val end = if (full) 1f else 0f
        if (able) moving.animateTo(end, tween(380, easing = CubicBezierEasing(0.3f, 0.7f, 0.1f, 1f))) else moving.snapTo(end)
    }
}

@Composable
internal fun DriveStageGrow(grow: StageGrow, full: Boolean, able: Boolean) {
    grow.full = full
    grow.able = able
    LaunchedEffect(full, able) { grow.go() }
}

/** The player's own controls come in once the picture nearly fills the screen. */
internal fun controlsAlpha(at: Float): Float = ((at - 0.75f) / 0.25f).coerceIn(0f, 1f)

/** From [small] to all of [wide] x [high], [at] of the way. */
internal fun grownRect(small: Rect, wide: Int, high: Int, at: Float): Rect = Rect(
    small.left * (1 - at),
    small.top * (1 - at),
    small.right + (wide - small.right) * at,
    small.bottom + (high - small.bottom) * at
)

/** Sizes and places the picture without redrawing the guide around it. */
internal fun Modifier.stageGrow(grow: StageGrow, small: () -> Rect): Modifier = layout { measurable, constraints ->
    val r = grownRect(small(), constraints.maxWidth, constraints.maxHeight, grow.at)
    val picture = measurable.measure(Constraints.fixed(r.width.roundToInt().coerceAtLeast(1), r.height.roundToInt().coerceAtLeast(1)))
    layout(constraints.maxWidth, constraints.maxHeight) { picture.place(r.left.roundToInt(), r.top.roundToInt()) }
}
