package com.nuvio.tv.youtube

import android.content.Context
import com.nuvio.tv.core.performance.DevicePerformance
import com.nuvio.tv.ui.screens.settings.MemoryBudget

/** How far ahead a OneTube video may load, in time and in memory, whichever is reached first. */
internal data class OneTubeBufferLimits(
    val maxBufferMs: Int,
    val targetMb: Int,
    /** The viewer picked this length, so it replaces the general player's own lengths. */
    val chosen: Boolean = false,
    /** How much already played video stays in memory, so a skip back does not fetch it again. */
    val backBufferMs: Int = OneTubeStartupBufferPolicy.SHORT_BACK_BUFFER_MS
) {
    val targetBytes: Long get() = targetMb * 1024L * 1024L

    fun minMs(configuredMs: Int): Int = if (chosen) maxBufferMs else configuredMs

    fun maxMs(configuredMs: Int): Int = if (chosen) maxBufferMs else configuredMs
}

/** Avoids making OneTube VOD playback wait on the general-purpose player's larger startup buffer. */
internal object OneTubeStartupBufferPolicy {
    const val MAX_INITIAL_BUFFER_MS = 2_500
    const val SHORT_BACK_BUFFER_MS = 1_500

    // One 10 second skip back, plus a little.
    private const val LONG_BACK_BUFFER_MS = 12_000
    private const val LONG_BACK_BUFFER_MB = 60

    /**
     * googlevideo answers segment requests near the playhead reliably; racing far ahead gets
     * requests rejected with HTTP 403 on some videos. So the automatic length stays short, and a
     * video that was refused goes back to [CAUTIOUS] whatever the viewer picked.
     */
    private const val AUTO_BUFFER_MS = 20_000
    private val CAUTIOUS = OneTubeBufferLimits(AUTO_BUFFER_MS, targetMb = 24)

    // 4K at 60 frames can pass 35 Mbps, so 20 seconds of it needs this much; 24 MB held about five.
    private const val AUTO_MB = 96
    private const val AUTO_SMALL_BOX_MB = 32

    // 40 Mbps.
    private const val MB_PER_SECOND = 5
    private const val MAX_MB = 320
    private const val MAX_SMALL_BOX_MB = 100

    fun initialBufferMs(configuredMs: Int): Int =
        configuredMs.coerceAtLeast(1).coerceAtMost(MAX_INITIAL_BUFFER_MS)

    /** [seconds] is the viewer's choice, 0 for automatic; [budgetMb] is what this device can spare for a buffer. */
    fun limits(seconds: Int, refused: Boolean, smallBox: Boolean, budgetMb: Int): OneTubeBufferLimits {
        if (refused) return CAUTIOUS
        val base = aheadLimits(seconds, smallBox, budgetMb)
        // Only with memory to spare: the kept video must not take room from what is still to play.
        val withBack = base.targetMb + LONG_BACK_BUFFER_MB
        return if (smallBox || withBack > budgetMb) base
        else base.copy(targetMb = withBack, backBufferMs = LONG_BACK_BUFFER_MS)
    }

    private fun aheadLimits(seconds: Int, smallBox: Boolean, budgetMb: Int): OneTubeBufferLimits {
        val auto = if (smallBox) AUTO_SMALL_BOX_MB else AUTO_MB
        val room = budgetMb.coerceAtLeast(CAUTIOUS.targetMb)
        if (seconds <= 0) return OneTubeBufferLimits(AUTO_BUFFER_MS, minOf(auto, room))
        val most = if (smallBox) MAX_SMALL_BOX_MB else MAX_MB
        return OneTubeBufferLimits(
            maxBufferMs = seconds * 1_000,
            targetMb = (seconds * MB_PER_SECOND).coerceIn(auto, most).coerceAtMost(room),
            chosen = true
        )
    }

    fun limitsFor(context: Context, videoId: String?): OneTubeBufferLimits = limits(
        seconds = YouTubeSettings.bufferSeconds(context),
        refused = videoId != null && OneTubeStreamRefresh.wasRefused(videoId),
        smallBox = DevicePerformance.state.value.smallBox,
        budgetMb = MemoryBudget.budgetMb
    )
}
