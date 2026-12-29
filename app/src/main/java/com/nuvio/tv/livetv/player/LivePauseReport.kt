package com.nuvio.tv.livetv.player

/**
 * Writes a line in the Start-Up Report each time a live channel that was playing stops to load:
 * how long it stopped, how long it had played, and what could explain it. Only watches; it never
 * changes how a channel plays. After [FULL_LINES] on a channel they are summed up instead, so a
 * bad stream can't push everything else out of the report.
 */
internal class LivePauseReport(
    private val clock: () -> Long,
    private val report: (String) -> Unit,
) {
    /** [now] is written every time, [setup] only with a channel's first stop. */
    data class Details(val channel: String, val now: String, val setup: String)

    private var playing = false
    private var playingSince = 0L
    private var stoppedAt: Long? = null
    private var details: Details? = null
    private var playedMs = 0L
    private var ignoredAt: Long? = null

    private var count = 0
    private var channel = ""
    private var extra = 0
    private var extraMs = 0L
    private var extraSince = 0L

    /** The picture runs (again). */
    fun ready() {
        finish("")
        if (!playing) playingSince = clock()
        playing = true
    }

    /** Playback ran dry. Loading at the start of a stream, or right after a skip, is not a stop. */
    fun loading(describe: () -> Details) {
        if (!playing || stoppedAt != null) return
        val now = clock()
        playing = false
        if (ignoredAt?.let { now - it < SKIP_MS } == true) return
        playedMs = now - playingSince
        stoppedAt = now
        details = describe()
    }

    /** A skip or a pause of your own. */
    fun ignore() {
        ignoredAt = clock()
        stoppedAt = null
        details = null
    }

    /** The stream ended, failed or is being opened again. */
    fun stopped() {
        finish(", then the stream was reloaded")
        playing = false
    }

    fun newChannel() {
        stopped()
        sumUp()
        count = 0
    }

    private fun finish(ending: String) {
        val from = stoppedAt ?: return
        val about = details
        stoppedAt = null
        details = null
        if (about == null) return
        val now = clock()
        val ms = now - from
        channel = about.channel
        count++
        if (count > FULL_LINES) {
            if (extra == 0) extraSince = now
            extra++
            extraMs += ms
            if (now - extraSince >= SUM_UP_MS) sumUp()
            return
        }
        report(
            "Live pause $count on $channel: stopped ${seconds(ms)} to load after playing ${seconds(playedMs)}$ending · ${about.now}" +
                if (count == 1) " · ${about.setup}" else ""
        )
    }

    private fun sumUp() {
        if (extra == 0) return
        report("Live pause: $extra more on $channel, ${seconds(extraMs)} in all")
        extra = 0
        extraMs = 0L
    }

    private fun seconds(ms: Long) = "${ms / 100 / 10.0}s"

    private companion object {
        const val FULL_LINES = 6
        const val SUM_UP_MS = 10 * 60_000L
        const val SKIP_MS = 2_000L
    }
}
