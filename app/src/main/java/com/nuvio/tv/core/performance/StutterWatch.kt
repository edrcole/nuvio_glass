package com.nuvio.tv.core.performance

/** Notices when browsing keeps stuttering: twenty seconds of steady use with at least a fifth of the frames late. */
internal class StutterWatch {
    private var screen: String? = null
    private var started = false
    private var warmUntil = 0L
    private var windowStart = 0L
    private var lastFrame = 0L
    private var frames = 0
    private var late = 0
    private var badWindows = 0

    /** True once browsing has kept stuttering; [screen] null means frames don't count here (a player). */
    @Synchronized
    fun frame(nowMs: Long, screen: String?, isLate: Boolean): Boolean {
        if (!started) {
            started = true
            warmUntil = nowMs + WARM_UP_MS
        }
        // Another screen, or a pause in which nothing moved, is not steady use.
        if (screen != this.screen || nowMs - lastFrame > GAP_MS) {
            this.screen = screen
            restart(nowMs)
        }
        lastFrame = nowMs
        if (screen == null || nowMs < warmUntil) {
            windowStart = nowMs
            return false
        }
        if (nowMs - windowStart >= WINDOW_MS) {
            val bad = frames >= MIN_FRAMES && late * 100 >= frames * LATE_PERCENT
            badWindows = if (bad) badWindows + 1 else 0
            windowStart = nowMs
            frames = 0
            late = 0
        }
        frames++
        if (isLate) late++
        return badWindows >= WINDOWS
    }

    private fun restart(nowMs: Long) {
        windowStart = nowMs
        frames = 0
        late = 0
        badWindows = 0
    }

    companion object {
        const val WARM_UP_MS = 30_000L
        const val WINDOW_MS = 5_000L
        const val WINDOWS = 4
        const val MIN_FRAMES = 100
        const val LATE_PERCENT = 20
        const val GAP_MS = 1_000L
    }
}
