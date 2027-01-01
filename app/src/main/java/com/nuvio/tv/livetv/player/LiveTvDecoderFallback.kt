package com.nuvio.tv.livetv.player

/** Keep format failures sticky, with at most one recovery attempt after a natural background stop. */
internal class LiveTvDecoderFallback {
    private var channel: String? = null
    private val failures = LinkedHashMap<String?, Boolean>()
    private var retryUsed = false
    private var choppyRetryKey: String? = null

    @Synchronized fun reset() {
        choppyRetryKey = null
        channel = null
        failures.clear()
        retryUsed = false
    }

    @Synchronized fun usesSoftware(key: String?, mime: String?): Boolean =
        channel == key && failures.isNotEmpty() &&
            (failures.containsKey(null) || mime == null || failures.containsKey(mimeKey(mime)))

    @Synchronized fun fallBack(key: String, mime: String?, transientFailure: Boolean): Boolean {
        if (channel != key) reset()
        channel = key
        val format = mimeKey(mime)
        if (failures.containsKey(null) || (format != null && failures.containsKey(format))) {
            if (!transientFailure) {
                if (format == null) failures.clear()
                failures[if (failures.containsKey(null)) null else format] = false
            }
            return false
        }
        if (format == null) {
            val canRecover = transientFailure && !retryUsed && failures.values.all { it }
            failures.clear()
            failures[null] = canRecover
            return true
        }
        if (failures.size >= 16) {
            // An unusual source that keeps changing formats must not create unbounded retry state.
            failures.clear()
            failures[null] = false
        } else {
            failures[format] = transientFailure && !retryUsed
        }
        return true
    }

    /** Called only once playback was already stopped in the background, never during working video. */
    @Synchronized fun retryAfterBackgroundStop(key: String?, stoppedMime: String?): Boolean {
        if (key == null || key != channel || retryUsed) return false
        val format = if (failures.containsKey(null)) null else (mimeKey(stoppedMime) ?: return false)
        if (failures[format] != true) return false
        failures.remove(format)
        retryUsed = true
        return true
    }

    /**
     * The software decoder can't keep up on this channel (see [ChoppySoftwareVideo]): gives the
     * hardware decoder one more chance, once per channel. A second failure stays on software.
     */
    @Synchronized fun retryBecauseChoppy(key: String?): Boolean {
        if (key == null || choppyRetryKey == key) return false
        if (channel == key) failures.clear()
        choppyRetryKey = key
        return true
    }

    private fun mimeKey(mime: String?): String? = mime?.takeIf { it.length <= 128 }
}

/** Notices a software decoder that keeps throwing frames away: a slide show rather than video. */
internal class ChoppySoftwareVideo {
    private var choppyMs = 0L

    fun reset() { choppyMs = 0L }

    /** [dropped] frames in the last [elapsedMs]. True once it has been choppy for a while. */
    fun dropped(dropped: Int, elapsedMs: Long): Boolean {
        if (elapsedMs <= 0L) return false
        // A few lost frames now and then are normal, also while a channel starts.
        choppyMs = if (dropped * 1000L / elapsedMs >= MIN_LOST_PER_SECOND) choppyMs + elapsedMs else 0L
        return choppyMs >= CHOPPY_FOR_MS
    }

    private companion object {
        const val MIN_LOST_PER_SECOND = 8L
        const val CHOPPY_FOR_MS = 8_000L
    }
}
