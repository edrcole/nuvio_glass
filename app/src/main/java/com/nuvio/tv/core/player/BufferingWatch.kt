package com.nuvio.tv.core.player

/**
 * Tells a link that can't keep up from an ordinary hiccup. Fed about once a second while a film or episode is on.
 * Waiting right after the start or after a skip is normal and doesn't count.
 */
internal class BufferingWatch {
    private var lastAt = -1L
    private var lastPosition = 0L
    private var quietUntil = 0L
    private var inStall = false
    private val stalls = ArrayDeque<Long>()
    private val waits = ArrayDeque<Pair<Long, Long>>()

    /** True once this link has kept buffering: three stops, or [WAITED_TOO_LONG_MS] of waiting, within five minutes. */
    fun tick(now: Long, positionMs: Long, buffering: Boolean): Boolean {
        val sinceLast = now - lastAt
        if (lastAt < 0L || sinceLast > GAP_MS) {
            // The first look, or playback was away for a while (paused, in the background).
            quietUntil = now + SETTLE_MS
        } else if (positionMs < lastPosition - 1_500L || positionMs - lastPosition > sinceLast * 4 + 2_000L) {
            quietUntil = now + SETTLE_MS
        }
        val counts = buffering && now >= quietUntil
        if (counts) {
            if (!inStall) stalls += now
            if (lastAt >= 0L && sinceLast <= GAP_MS) waits += now to sinceLast
        }
        // A wait that began in the quiet time isn't a stop of its own once that time is over.
        inStall = if (buffering) inStall || counts else false
        lastAt = now
        lastPosition = positionMs
        while (stalls.isNotEmpty() && now - stalls.first() > WINDOW_MS) stalls.removeFirst()
        while (waits.isNotEmpty() && now - waits.first().first > WINDOW_MS) waits.removeFirst()
        return stalls.size >= STOPS || waits.sumOf { it.second } >= WAITED_TOO_LONG_MS
    }

    private companion object {
        const val SETTLE_MS = 12_000L
        const val GAP_MS = 5_000L
        const val WINDOW_MS = 5 * 60_000L
        const val STOPS = 3
        const val WAITED_TOO_LONG_MS = 20_000L
    }
}
