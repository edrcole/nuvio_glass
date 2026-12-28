package com.nuvio.tv.ui.screens.player

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.flow.update

/** A small copy of the picture a video was showing. */
@Immutable
data class HeldVideoFrame(val videoId: String, val picture: ImageBitmap, val fillsScreen: Boolean)

private const val HELD_FRAME_WIDTH = 960

/** The size to copy a [width] by [height] picture at: its own shape, no wider than [HELD_FRAME_WIDTH]. */
internal fun heldFrameSize(width: Int, height: Int): Pair<Int, Int>? {
    if (width < 2 || height < 2) return null
    val w = minOf(width, HELD_FRAME_WIDTH)
    return w to (w.toLong() * height / width).toInt().coerceAtLeast(1)
}

/**
 * Keeps a copy of the picture on screen when a OneTube video stops to load. A skip normally leaves that
 * picture up by itself, but when YouTube refuses the video's links the player has to start again, which
 * would show the black title screen. The copy covers that. Boxes that can't copy a video picture
 * return an error or a plain colour, and those keep the title screen.
 */
internal fun PlayerRuntimeController.holdVideoFrame() {
    val videoId = oneTubeVideoId() ?: return
    if (!hasRenderedFirstFrame) return
    val view = exoPlayerView?.videoSurfaceView as? SurfaceView ?: return
    if (!view.isAttachedToWindow || !view.holder.surface.isValid) return
    val (w, h) = heldFrameSize(view.width, view.height) ?: return
    val fillsScreen = view.width > view.rootView.width || view.height > view.rootView.height
    val copy = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return
    runCatching {
        PixelCopy.request(view, copy, { result ->
            if (result == PixelCopy.SUCCESS && oneTubeVideoId() == videoId && !copy.isOneColour()) {
                _uiState.update { it.copy(heldFrame = HeldVideoFrame(videoId, copy.asImageBitmap(), fillsScreen)) }
            }
        }, Handler(Looper.getMainLooper()))
    }
}

/** Playing again: the copy is only needed while the loading screen is up. */
internal fun PlayerRuntimeController.dropHeldFrame() {
    _uiState.update { if (it.heldFrame == null || it.showLoadingOverlay) it else it.copy(heldFrame = null) }
}

private fun Bitmap.isOneColour(): Boolean {
    val first = getPixel(width / 2, height / 2)
    for (y in 0 until 9) for (x in 0 until 16) {
        if (getPixel(x * (width - 1) / 15, y * (height - 1) / 8) != first) return false
    }
    return true
}
