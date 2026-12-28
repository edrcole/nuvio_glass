package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * True where the player's bar and menus stand straight on the picture, with a see-through
 * panel or a soft shade behind them. False in the guide, in the Original layout, and with "Solid cards".
 */
internal val LocalStageOver = staticCompositionLocalOf { false }

/**
 * How dark the shade is at the screen's edge, and a little further in; past that it fades away.
 * As a [panel] it is a real background, the same all over, that still lets the picture through.
 */
internal data class OverShade(val edge: Float, val inner: Float, val panel: Boolean = false)

internal fun overShadeOf(level: String): OverShade = when (level) {
    "CLEAR" -> OverShade(0f, 0f)
    "LIGHT" -> OverShade(0.66f, 0.50f)
    else -> OverShade(0.75f, 0.75f, panel = true)
}

/** The choices for "Shade behind menus", from none to solid cards. */
internal object LiveShades {
    val ALL = listOf("CLEAR", "LIGHT", "SOFT", "SOLID")
    fun next(level: String): String = ALL[(ALL.indexOf(level) + 1).mod(ALL.size)]
    fun label(level: String): Int = when (level) {
        "CLEAR" -> R.string.iptv_look_shade_clear
        "LIGHT" -> R.string.iptv_look_shade_light
        "SOLID" -> R.string.iptv_look_shade_solid
        else -> R.string.iptv_look_shade_soft
    }
}

internal enum class OverEdge { LEFT, RIGHT, BOTTOM }

/** Around everything the full-screen player draws over the picture. */
@Composable
internal fun StageOver(content: @Composable () -> Unit) {
    val over = LocalLiveStage.current && LocalLiveLook.current.shade != "SOLID"
    CompositionLocalProvider(LocalStageOver provides over, content = content)
}

/** The menus over the picture have a background of their own, not a shade that fades out. */
internal val overPanel: Boolean
    @Composable get() = overShadeOf(LocalLiveLook.current.shade).panel

/** The see-through background: a dark touch of the theme's own color. */
@Composable
private fun overPanelColor(): Color = lerp(NuvioTheme.colors.Background, Color.Black, 0.35f)

/** The background behind a menu along one edge of the picture: a see-through panel, or a shade fading out towards the middle. */
@Composable
internal fun Modifier.overShade(edge: OverEdge): Modifier {
    val s = overShadeOf(LocalLiveLook.current.shade)
    if (s.edge == 0f) return this
    if (s.panel) {
        val shape = when (edge) {
            OverEdge.LEFT -> RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp)
            OverEdge.RIGHT -> RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp)
            OverEdge.BOTTOM -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
        }
        return background(overPanelColor().copy(alpha = s.edge), shape)
    }
    val dark = Color.Black.copy(alpha = s.edge)
    val inner = Color.Black.copy(alpha = s.inner)
    return background(
        when (edge) {
            OverEdge.LEFT -> Brush.horizontalGradient(0f to dark, 0.62f to inner, 1f to Color.Transparent)
            OverEdge.RIGHT -> Brush.horizontalGradient(0f to Color.Transparent, 0.38f to inner, 1f to dark)
            OverEdge.BOTTOM -> Brush.verticalGradient(0f to Color.Transparent, 0.40f to inner, 1f to dark)
        }
    )
}

/** A small box over the picture (a number, a note, a flyout): the same shade, all over. */
@Composable
internal fun overBox(): Color = (if (overPanel) overPanelColor() else Color.Black).copy(alpha = overShadeOf(LocalLiveLook.current.shade).inner)

/** A box with a lot to read in it: it keeps some shade even with "No shade". */
@Composable
internal fun overReadingBox(): Color = (if (overPanel) overPanelColor() else Color.Black).copy(alpha = overShadeOf(LocalLiveLook.current.shade).edge.coerceAtLeast(0.42f))

/** Quiet text is near white over the picture: gray gets lost there. */
@Composable
internal fun overText(color: Color): Color {
    if (!LocalStageOver.current) return color
    val colors = NuvioTheme.colors
    return if (color == colors.TextSecondary || color == colors.TextTertiary) Color.White.copy(alpha = 0.88f) else color
}

/** Light text over the picture gets a soft dark edge; dark text on a highlight doesn't. */
@Composable
internal fun overShadowed(color: Color): Boolean = LocalStageOver.current && color.luminance() > 0.5f

/** Inside a dialog: nothing behind it is dimmed, and the window itself doesn't fade in. */
@Composable
internal fun ClearDialogWindow() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        window.setDimAmount(0f)
        window.setWindowAnimations(0)
    }
}
