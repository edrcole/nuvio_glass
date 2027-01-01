package com.nuvio.one.wear.link

/** What the phone last said about its music, by the clock on the wall. */
data class HeardMusic(val playing: Boolean, val at: Long, val quietAt: Long) {
    /** What is known after the phone said whether it plays. */
    fun next(plays: Boolean, now: Long) = HeardMusic(plays, now, if (!plays && playing) now else quietAt)

    /** Music that starts is new after a while of silence, not after a short pause or at the next song. */
    fun isStart(plays: Boolean, now: Long): Boolean = plays && !(playing && now - at < FORGET_MS) && now - quietAt > PAUSE_MS

    companion object {
        const val PAUSE_MS = 5 * 60_000L
        /** A phone that said nothing for this long has stopped without saying so. */
        const val FORGET_MS = 30 * 60_000L
    }
}
