package com.nuvio.tv.ui.screens.player

/** How the sound of the current stream was sent, kept for the debug report after the log has moved on. */
internal class SoundTrail(private val nowMs: () -> Long = System::currentTimeMillis) {

    private var stream: String? = null
    private var startedMs = 0L
    private val first = ArrayDeque<String>()
    private val last = ArrayDeque<String>()
    private var previous: String? = null

    /** A rebuild of the same stream keeps its lines; they show what the first try did. */
    @Synchronized
    fun begin(streamUrl: String) {
        if (streamUrl == stream) return
        stream = streamUrl
        startedMs = nowMs()
        first.clear()
        last.clear()
        previous = null
    }

    @Synchronized
    fun note(line: String) {
        if (PREFIXES.none(line::startsWith) || "health" in line || "://" in line || line == previous) return
        previous = line
        val entry = "${(nowMs() - startedMs) / 1000}s ${line.take(MAX_LINE)}"
        if (first.size < KEEP_FIRST) {
            first.addLast(entry)
        } else {
            last.addLast(entry)
            if (last.size > KEEP_LAST) last.removeFirst()
        }
    }

    @Synchronized
    fun text(): String? = (first + last).takeIf { it.isNotEmpty() }?.joinToString(" | ")

    private companion object {
        val PREFIXES = listOf("audio_", "surround_", "iec_", "lossless_")
        const val KEEP_FIRST = 12
        const val KEEP_LAST = 12
        const val MAX_LINE = 260
    }
}
