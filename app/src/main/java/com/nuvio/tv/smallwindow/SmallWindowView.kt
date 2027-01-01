package com.nuvio.tv.smallwindow

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.performance.LocalLighterLooks
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlin.math.roundToInt

/** What the window says about what it plays. */
internal data class WindowInfo(
    val title: String,
    val subtitle: String = "",
    val paused: Boolean = false,
    val live: Boolean = false,
    /** Up and Down have other channels to go to. */
    val canStep: Boolean = false,
    /** Shown over the picture when it isn't playing. */
    val problem: String? = null,
)

/**
 * The window itself, over the whole page: the dimmed page when the remote is on it, the picture in
 * its corner, its buttons, and the line under it. [progress] is how far a video is, or null.
 */
@Composable
internal fun SmallWindowView(
    info: WindowInfo,
    page: WindowPage,
    highlight: Rect?,
    hint: Boolean,
    /** The picture is a real video layer, which can't have round corners. */
    square: Boolean,
    progress: () -> Float?,
    modifier: Modifier = Modifier,
    picture: @Composable BoxScope.() -> Unit,
) {
    val focused = SmallWindow.focused
    val moving = SmallWindow.moving
    val growing = SmallWindow.growing
    val covered = SmallWindow.covers > 0
    val corner = SmallWindow.corner ?: restingCorner(page)
    val target = if (growing) SCREEN_AREA else windowPlace(page, corner, SmallWindow.size, highlight.takeIf { !focused })
    val still = LocalLighterLooks.current
    val at by animateRectAsState(target, if (still) snap() else tween(300), label = "window")
    val dim by animateFloatAsState(if (focused) 0.55f else 0f, if (still) snap() else tween(200), label = "dim")
    val ring = NuvioTheme.colors.FocusRing
    val shape = RoundedCornerShape(if (growing || square) 0.dp else 11.dp)
    Box(modifier.fillMaxSize().drawBehind { if (dim > 0f) drawRect(Color.Black, alpha = dim) }) {
        // Everything is laid out for a screen 960 dp wide, whatever size the app's own things are set to.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = constraints.maxWidth.toFloat()
            CompositionLocalProvider(LocalDensity provides Density(wide / 960f, 1f)) {
                Box(
                    (if (covered) Modifier.size(1.dp) else Modifier.placed { at })
                        .then(if (growing) Modifier else Modifier.border(if (focused) 2.5.dp else 1.dp, if (focused) ring else Color.White.copy(alpha = 0.2f), shape))
                        .padding(if (growing) 0.dp else if (focused) 2.5.dp else 1.dp)
                        .clip(shape)
                        .background(Color.Black)
                ) {
                    picture()
                    if (!growing && !covered) WindowOver(info, focused, moving, corner, progress)
                }
                val caption = when {
                    growing || covered -> null
                    moving -> stringResource(R.string.small_window_move_help, stringResource(sizeName(SmallWindow.size)))
                    focused -> stringResource(buttonName(SmallWindow.button, info.paused)) +
                        if (info.canStep) " · " + stringResource(R.string.small_window_channels) else ""
                    hint -> stringResource(R.string.small_window_hint)
                    else -> null
                }
                if (caption != null) Text(
                    caption,
                    Modifier.captionUnder { at }
                        .clip(RoundedCornerShape(7.dp))
                        .background(NuvioTheme.colors.Background.copy(alpha = 0.94f))
                        .padding(horizontal = 9.dp, vertical = 4.5.dp),
                    color = NuvioTheme.colors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BoxScope.WindowOver(info: WindowInfo, focused: Boolean, moving: Boolean, corner: WindowCorner, progress: () -> Float?) {
    if (focused) Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.72f), 0.38f to Color.Transparent,
                0.48f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.84f)
            )
        )
    )
    if (info.problem != null) Text(
        info.problem, Modifier.align(Alignment.Center).padding(horizontal = 14.dp),
        color = Color.White, fontSize = 11.sp, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center
    )
    when {
        moving -> {
            if (!corner.left) Arrow(Icons.Default.KeyboardArrowLeft, AbsoluteAlignment.CenterLeft)
            if (corner.left) Arrow(Icons.Default.KeyboardArrowRight, AbsoluteAlignment.CenterRight)
            if (!corner.top) Arrow(Icons.Default.KeyboardArrowUp, Alignment.TopCenter)
            if (corner.top) Arrow(Icons.Default.KeyboardArrowDown, Alignment.BottomCenter)
        }
        focused -> {
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(info.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (info.subtitle.isNotBlank()) Text(info.subtitle, color = Color(0xFFE2E2E6), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    WindowButton.entries.forEach { b ->
                        val on = b == SmallWindow.button
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(if (on) Color.White else Color(0xD1141418)),
                            contentAlignment = Alignment.Center
                        ) { Icon(buttonIcon(b, info.paused), stringResource(buttonName(b, info.paused)), Modifier.size(18.dp), tint = if (on) Color(0xFF111111) else Color.White) }
                    }
                }
            }
        }
        info.paused && info.problem == null -> Box(
            Modifier.align(Alignment.Center).size(38.dp).clip(CircleShape).background(Color(0xB80A0A0C)), contentAlignment = Alignment.Center
        ) { Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp), tint = Color.White) }
    }
    val line = NuvioTheme.colors.Secondary
    if (!info.live && !moving) Box(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.5.dp).drawBehind {
            val far = progress() ?: return@drawBehind
            drawRect(Color.White, alpha = 0.28f)
            drawRect(line, size = Size(size.width * far.coerceIn(0f, 1f), size.height))
        }
    )
}

@Composable
private fun BoxScope.Arrow(icon: ImageVector, at: Alignment) = Box(
    Modifier.align(at).padding(7.dp).size(28.dp).clip(CircleShape).background(Color(0xCC0A0A0C)), contentAlignment = Alignment.Center
) { Icon(icon, null, Modifier.size(20.dp), tint = Color.White) }

private fun buttonIcon(b: WindowButton, paused: Boolean) = when (b) {
    WindowButton.PLAY -> if (paused) Icons.Default.PlayArrow else Icons.Default.Pause
    WindowButton.FULL -> Icons.Default.Fullscreen
    WindowButton.MOVE -> Icons.Default.OpenWith
    WindowButton.CLOSE -> Icons.Default.Close
}

private fun buttonName(b: WindowButton, paused: Boolean) = when (b) {
    WindowButton.PLAY -> if (paused) R.string.small_window_play else R.string.small_window_pause
    WindowButton.FULL -> R.string.small_window_full
    WindowButton.MOVE -> R.string.small_window_move
    WindowButton.CLOSE -> R.string.small_window_close
}

private fun sizeName(size: WindowSize) = when (size) {
    WindowSize.SMALL -> R.string.small_window_size_small
    WindowSize.MEDIUM -> R.string.small_window_size_medium
    WindowSize.LARGE -> R.string.small_window_size_large
}

/** Puts this at a place counted on a 1920 wide screen, without composing again while it moves. */
private fun Modifier.placed(at: () -> Rect) = layout { measurable, outer ->
    val r = at()
    val u = outer.maxWidth / 1920f
    val child = measurable.measure(Constraints.fixed((r.width * u).roundToInt().coerceAtLeast(1), (r.height * u).roundToInt().coerceAtLeast(1)))
    layout(outer.maxWidth, outer.maxHeight) { child.place((r.left * u).roundToInt(), (r.top * u).roundToInt()) }
}

/** Under the window, or over it when there is no room under. Never off the screen. */
private fun Modifier.captionUnder(at: () -> Rect) = layout { measurable, outer ->
    val r = at()
    val u = outer.maxWidth / 1920f
    val side = (40 * u).roundToInt()
    val child = measurable.measure(Constraints(maxWidth = outer.maxWidth - 2 * side))
    layout(outer.maxWidth, outer.maxHeight) {
        val below = r.bottom + 66 < 1080f
        val x = ((r.left + r.width / 2) * u - child.width / 2f).roundToInt().coerceIn(side, (outer.maxWidth - side - child.width).coerceAtLeast(side))
        child.place(x, if (below) ((r.bottom + 14) * u).roundToInt() else ((r.top - 14) * u).roundToInt() - child.height)
    }
}
