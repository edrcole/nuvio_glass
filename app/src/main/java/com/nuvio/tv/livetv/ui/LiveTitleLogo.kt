package com.nuvio.tv.livetv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import com.nuvio.tv.ui.theme.NuvioTheme

/** The widest a logo gets, however long and thin it is. */
private val LOGO_MAX_WIDTH = 380.dp

/** The logo's own size on screen: [height] tall, or less when it would get wider than [maxWidth]. */
internal fun titleLogoSize(own: Size, height: Dp, maxWidth: Dp): DpSize? {
    if (!own.isSpecified || own.width <= 0f || own.height <= 0f) return null
    val ratio = own.width / own.height
    val h = minOf(height.value, maxWidth.value / ratio)
    return DpSize((h * ratio).dp, h.dp)
}

/**
 * A show's official logo in place of its [name]. [title] (the name in letters) stays until the logo
 * has loaded, and for good when there is none or it would be lost against the background.
 */
@Composable
internal fun TitleLogoOr(url: String?, name: String, height: Dp, title: @Composable () -> Unit) {
    if (url.isNullOrBlank()) title() else key(url) { LoadedTitleLogo(url, name, height, title) }
}

@Composable
private fun LoadedTitleLogo(url: String, name: String, height: Dp, title: @Composable () -> Unit) {
    val painter = rememberAsyncImagePainter(url)
    val state by painter.state.collectAsState()
    val lightBackground = NuvioTheme.colors.Background.luminance() > 0.5f
    val readable by produceState(false, state, lightBackground) {
        val done = state as? AsyncImagePainter.State.Success
        value = done != null &&
            LogoShades.find(done.result.image) != (if (lightBackground) LogoShades.Shade.LIGHT else LogoShades.Shade.DARK)
    }
    if (!readable) title()
    else BoxWithConstraints(Modifier.fillMaxWidth()) {
        val size = titleLogoSize(painter.intrinsicSize, height, minOf(maxWidth, LOGO_MAX_WIDTH))
        if (size == null) title()
        else {
            val shown = remember { Animatable(0f) }
            LaunchedEffect(Unit) { shown.animateTo(1f, tween(220)) }
            Image(
                painter, contentDescription = name, contentScale = ContentScale.Fit,
                modifier = Modifier.size(size).graphicsLayer { alpha = shown.value }
            )
        }
    }
}
