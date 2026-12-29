package com.nuvio.tv.livetv.data

/** Where a moment in a series channel's loop falls: which episode, and how far into it. */
data class SeriesSlot(
    val episode: SeriesEpisode,
    val index: Int,
    /** How far into [episode] this moment is. */
    val offsetMs: Long,
    /** Wall-clock start of this showing of [episode]. */
    val startsMs: Long,
    /** A set time starts when this showing ends, so it stops there even with video left to play. */
    val cut: Boolean = false
)
