package com.nuvio.tv.youtube

import android.os.SystemClock
import androidx.compose.ui.graphics.asImageBitmap
import com.nuvio.tv.ui.screens.player.HeldVideoFrame
import com.nuvio.tv.ui.screens.player.heldFrameSize

/**
 * Carries a card's preview over to the player: opening a video whose preview is playing goes on from
 * where the preview was, with the preview's last picture up until the player has its own.
 */
internal object OneTubePreviewHandoff {
    /** Less than this and the video simply starts at its beginning. */
    private const val WORTH_KEEPING_MS = 3_000L

    /** A handover the player never picked up must not move a later start of the same video. */
    private const val VALID_MS = 30_000L

    /** What the preview on screen can tell: where it is, how long the video is, and its picture. */
    class Live(val videoId: String, val spot: () -> Pair<Long, Long>, val texture: () -> android.view.TextureView?)

    data class Spot(val videoId: String, val positionMs: Long, val durationMs: Long, val atMs: Long, val frame: HeldVideoFrame? = null)

    private var live: Live? = null
    @Volatile private var spot: Spot? = null

    fun showing(preview: Live) { live = preview }

    fun gone(preview: Live) { if (live === preview) live = null }

    /** The video was opened. Main thread, while its preview is still on screen. */
    fun opened(videoId: String) {
        spot = null
        val preview = live?.takeIf { it.videoId == videoId } ?: return
        val (positionMs, durationMs) = preview.spot()
        if (positionMs < WORTH_KEEPING_MS || durationMs <= 0L) return
        val frame = runCatching {
            preview.texture()?.takeIf { it.isAvailable }?.let { view ->
                val (w, h) = heldFrameSize(view.width, view.height) ?: return@let null
                view.getBitmap(w, h)?.let { HeldVideoFrame(videoId, it.asImageBitmap(), fillsScreen = false) }
            }
        }.getOrNull()
        spot = Spot(videoId, positionMs, durationMs, SystemClock.elapsedRealtime(), frame)
    }

    fun frame(videoId: String?): HeldVideoFrame? = current(videoId)?.frame

    /** Where to start [videoId] and its length: the preview's spot, unless the viewer had already got further. */
    fun startFrom(videoId: String?, saved: Pair<Long, Long>?): Pair<Long, Long>? = furthest(current(videoId), saved)

    internal fun furthest(preview: Spot?, saved: Pair<Long, Long>?): Pair<Long, Long>? = when {
        preview == null -> saved
        saved != null && saved.first >= preview.positionMs -> saved
        else -> preview.positionMs to preview.durationMs
    }

    /** The player has its own picture now. */
    fun done() { spot = null }

    private fun current(videoId: String?): Spot? =
        spot?.takeIf { it.videoId == videoId && SystemClock.elapsedRealtime() - it.atMs < VALID_MS }
}
