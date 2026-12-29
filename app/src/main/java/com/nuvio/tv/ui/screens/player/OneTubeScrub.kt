package com.nuvio.tv.ui.screens.player

/**
 * Seeking in a OneTube video. A press moves one small step. A held button moves a few times a second,
 * however fast the remote repeats, so each preview picture stays up long enough to be seen; the steps
 * grow the longer it is held.
 */
internal class OneTubeScrub {
    private var lastMoveAt = 0L

    /** How far to move for this key event, or 0 to leave the position alone. Times are the event's own. */
    fun deltaMs(repeatCount: Int, eventTimeMs: Long, downTimeMs: Long, forward: Boolean, stepMs: Long, durationMs: Long): Long {
        if (repeatCount > 0 && eventTimeMs - lastMoveAt < MOVE_EVERY_MS) return 0L
        lastMoveAt = eventTimeMs
        val step = if (repeatCount <= 0) stepMs else heldStep(eventTimeMs - downTimeMs, stepMs, durationMs)
        return if (forward) step else -step
    }

    private fun heldStep(heldMs: Long, stepMs: Long, durationMs: Long): Long {
        val step = when {
            heldMs < FASTER_AFTER_MS -> stepMs
            heldMs < FASTEST_AFTER_MS -> stepMs * 2
            // A long video still has to be crossed in about half a minute.
            else -> maxOf(stepMs * 4, durationMs / 150)
        }
        // On a short video a few steps would already be the end.
        return if (durationMs > 0L) step.coerceAtMost(maxOf(durationMs / 40, 1_000L)) else step
    }

    companion object {
        const val MOVE_EVERY_MS = 200L
        const val FASTER_AFTER_MS = 2_000L
        const val FASTEST_AFTER_MS = 5_000L
    }
}
