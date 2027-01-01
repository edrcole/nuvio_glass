package com.nuvio.tv.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ButtonBorder
import androidx.tv.material3.ButtonDefaults

/** How the viewer wants the app's gray buttons to look (Settings, Appearance, Buttons). */
@Immutable
data class ButtonLook(
    /** The button with the highlight is filled with the theme's color; off, it only has the ring. */
    val fullHighlight: Boolean = true,
    /** How much of what is behind shows through, 0 to 100. */
    val transparency: Int = 50,
    /** A thin line around the ones without the highlight. */
    val border: Boolean = false
)

val LocalButtonLook = compositionLocalOf { ButtonLook() }

/** The thin line around a button, when the viewer wants one. */
val ButtonLine = Color.White.copy(alpha = 0.26f)

/** Fully rounded for a button of the usual height, and softly rounded for one with several lines. */
val RoundButtonShape = RoundedCornerShape(24.dp)

/** The gray of a button without the highlight. */
@Composable
fun buttonGray(): Color = Color(0xFF6E6E73).copy(alpha = 1f - LocalButtonLook.current.transparency / 100f)

/** The fill of the button with the highlight; [idle] is what it has without. */
@Composable
fun buttonFocusFill(idle: Color = buttonGray()): Color = if (LocalButtonLook.current.fullHighlight) NuvioTheme.colors.Secondary else idle

/** What is written on the button with the highlight; [idle] is the color it has without. */
@Composable
fun buttonFocusInk(idle: Color = NuvioTheme.colors.TextPrimary): Color =
    if (LocalButtonLook.current.fullHighlight) NuvioTheme.colors.OnSecondary else idle

/** The ring a little way out from the button with the highlight, and the thin line around the others if that is on. */
@Composable
fun buttonBorder(shape: Shape = RoundButtonShape): ButtonBorder = ButtonDefaults.border(
    border = if (LocalButtonLook.current.border) Border(BorderStroke(1.dp, ButtonLine), shape = shape) else Border.None,
    focusedBorder = Border(NuvioTheme.focusRing.border(2.dp), inset = 3.dp, shape = shape)
)

/** The same ring for a row in a list. It stays inside the row, or the list would cut it off. */
@Composable
fun rowBorder(shape: Shape): androidx.tv.material3.ClickableSurfaceBorder = androidx.tv.material3.ClickableSurfaceDefaults.border(
    border = if (LocalButtonLook.current.border) Border(BorderStroke(1.dp, ButtonLine), shape = shape) else Border.None,
    focusedBorder = Border(NuvioTheme.focusRing.border(2.dp), shape = shape)
)

/** What a [pillControl] has on it. */
@Composable
fun pillContent(focused: Boolean): Color = if (focused) buttonFocusInk() else NuvioTheme.colors.TextPrimary

/** With little gray left behind them, words need a shadow to be read over a bright picture. */
@Composable
fun pillShadow(focused: Boolean): Boolean = LocalButtonLook.current.let { it.transparency > 60 && !(focused && it.fullHighlight) }

/** The same button for places that draw their own; [idle] is its fill without the highlight. */
@Composable
fun Modifier.pillControl(focused: Boolean, shape: Shape = CircleShape, idle: Color = buttonGray()): Modifier {
    if (!focused) return clip(shape).background(idle).then(if (LocalButtonLook.current.border) Modifier.border(1.dp, ButtonLine, shape) else Modifier)
    val ring = NuvioTheme.focusRing.brush()
    return drawBehind {
        val line = 2.dp.toPx()
        val out = 2.dp.toPx() + line / 2
        val corner = (shape.createOutline(size, layoutDirection, this) as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
        drawRoundRect(
            ring, topLeft = Offset(-out, -out), size = Size(size.width + out * 2, size.height + out * 2),
            cornerRadius = CornerRadius(corner + out), style = Stroke(line)
        )
    }.clip(shape).background(buttonFocusFill(idle))
}
