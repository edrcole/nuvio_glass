package com.nuvio.tv.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.brandWordmarkResource

@Composable
fun BrandWordmark(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = 1f,
    drawableOverride: Int? = null,
    themeOverride: AppTheme? = null,
    animateGlassReveal: Boolean = false
) {
    val resolvedTheme = themeOverride ?: NuvioTheme.currentTheme
    val resolvedDrawable = drawableOverride ?: resolvedTheme.brandWordmarkResource

    var revealed by remember(animateGlassReveal) { mutableStateOf(!animateGlassReveal) }
    LaunchedEffect(animateGlassReveal) {
        if (animateGlassReveal) {
            revealed = true
        }
    }
    val isLegacyAndroid = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU
    val revealProgress by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isLegacyAndroid) 650 else 1050,
            delayMillis = if (isLegacyAndroid) 340 else 220,
            easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
        ),
        label = "glassWordmarkReveal"
    )

    if (animateGlassReveal) {
        Image(
            painter = painterResource(id = resolvedDrawable),
            contentDescription = contentDescription,
            contentScale = ContentScale.FillHeight,
            alpha = alpha,
            modifier = modifier
                .fillMaxHeight()
                .drawWithContent {
                    if (revealProgress < 0.999f) {
                        val revealRight = size.width * (0.56f + 0.44f * revealProgress.coerceIn(0f, 1f))
                        clipRect(right = revealRight) {
                            this@drawWithContent.drawContent()
                        }
                    } else {
                        drawContent()
                    }
                }
        )
    } else {
        Crossfade(
            targetState = resolvedDrawable,
            animationSpec = tween(durationMillis = 280),
            modifier = modifier,
            label = "nuvioGlassWordmarkCrossfade"
        ) { targetRes ->
            Image(
                painter = painterResource(id = targetRes),
                contentDescription = contentDescription,
                contentScale = ContentScale.FillHeight,
                alpha = alpha,
                modifier = Modifier.fillMaxHeight()
            )
        }
    }
}
