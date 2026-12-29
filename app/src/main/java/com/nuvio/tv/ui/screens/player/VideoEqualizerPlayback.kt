package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.music.MusicEqCurve
import com.nuvio.tv.music.MusicEqFilterType
import java.util.Locale

/** VLC's own scale: its bands sit 12 dB down, and a preamp of 12 brings the sound back to where it was. */
internal const val VLC_UNCHANGED_PREAMP_DB = 12.0

/** The equalizer as an mpv filter graph. */
internal fun mpvEqualizerGraph(curve: MusicEqCurve): String {
    fun number(value: Double) = String.format(Locale.US, "%.3f", value)
    val filters = curve.filters.map { filter ->
        val name = when (filter.type) {
            MusicEqFilterType.PEAK -> "equalizer"
            MusicEqFilterType.LOW_SHELF -> "lowshelf"
            MusicEqFilterType.HIGH_SHELF -> "highshelf"
        }
        "$name=f=${number(filter.frequencyHz)}:t=q:w=${number(filter.q)}:g=${number(filter.gainDb)}"
    }
    return (listOf("volume=${number(curve.preampDb)}dB") + filters).joinToString(",")
}
