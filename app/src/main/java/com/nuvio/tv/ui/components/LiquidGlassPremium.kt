package com.nuvio.tv.ui.components

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import dev.chrisbanes.haze.HazeState

val LocalLiquidGlassPremiumEnabled = compositionLocalOf { false }
val LocalLiquidGlassBackdrop = compositionLocalOf<LayerBackdrop?> { null }
val LocalInsideLiquidGlassBackdrop = compositionLocalOf { false }
val LocalLiquidGlassOpacity = compositionLocalOf { 0.36f }
val LocalLiquidGlassTintColor = compositionLocalOf<Color?> { null }

fun isLiquidGlassPremiumSupported(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

@Composable
fun rememberKyantLiquidGlassBackdrop(): LayerBackdrop = rememberLayerBackdrop()

fun Modifier.recordLiquidGlassBackdrop(backdrop: LayerBackdrop): Modifier =
    this.layerBackdrop(backdrop)

/**
 * Kyant0's official AndroidLiquidGlass (io.github.kyant0:backdrop) surface:
 * Uses drawBackdrop with vibrancy, blur, and optical lens refraction/chromatic aberration
 * with configurable opacity & tint color and crisp undistorted children.
 */
@Composable
internal fun Modifier.appleLiquidGlassPremiumSurface(
    shape: Shape,
    hazeState: HazeState?,
    tintAlpha: Float = 0.36f,
    isHighlighted: Boolean = false,
    cornerRadiusHint: Dp = 24.dp,
    refractionHeight: Dp = 18.dp,
    refractionAmount: Dp = 38.dp
): Modifier {
    val liveBackdrop = LocalLiquidGlassBackdrop.current
    val insideBackdrop = LocalInsideLiquidGlassBackdrop.current
    val userOpacity = LocalLiquidGlassOpacity.current
    val userTintColor = LocalLiquidGlassTintColor.current
    val useLive = liveBackdrop != null && !insideBackdrop
    val resolvedBackdrop = if (useLive) {
        liveBackdrop!!
    } else {
        rememberCanvasBackdrop {
            drawRect(Color(0xFF1A1D24).copy(alpha = 0.56f))
        }
    }

    // Scale user opacity relative to the default 0.36f so dialogs (0.78f) remain darker than pills (0.28f-0.48f)
    val opacityScale = (userOpacity / 0.36f).coerceIn(0.25f, 2.4f)
    val effectiveAlpha = (tintAlpha * opacityScale).coerceIn(0.06f, 0.88f)
    val baseGlassColor = userTintColor ?: Color.White
    val darkFrostAlpha = if (tintAlpha >= 0.55f) {
        (effectiveAlpha * 0.82f).coerceIn(0.42f, 0.84f)
    } else if (userTintColor != null) {
        (effectiveAlpha * 0.45f).coerceIn(0.08f, 0.55f)
    } else {
        0f
    }
    val surfaceAlpha = if (userTintColor != null) {
        (effectiveAlpha * (if (isHighlighted) 0.52f else 0.34f)).coerceIn(0.08f, 0.65f)
    } else {
        (if (isHighlighted) 0.16f else 0.07f) * opacityScale.coerceIn(0.5f, 1.8f)
    }

    return this.drawBackdrop(
        backdrop = resolvedBackdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(if (tintAlpha >= 0.55f) 10.dp.toPx() else 5.dp.toPx())
            lens(
                refractionHeight = refractionHeight.toPx(),
                refractionAmount = refractionAmount.toPx(),
                depthEffect = true,
                chromaticAberration = true
            )
        },
        onDrawSurface = {
            if (darkFrostAlpha > 0f) {
                drawRect(Color(0xFF0E1016).copy(alpha = darkFrostAlpha))
            }
            drawRect(baseGlassColor.copy(alpha = surfaceAlpha.coerceIn(0.04f, 0.72f)))
        }
    )
}
