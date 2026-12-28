/*
 * Anime-only use, the sharpen levels and carrying on without the shaders after a GPU failure are adapted from
 * Zangetsu (https://github.com/Spyou/Zangetsu), GPL-3.0. Stepping down on dropped frames is Nuvio's own.
 */
package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.AnimeSharpenLevel

/** The Anime4K passes to run: the 2x upscale, and the line sharpen at a level (null for none). */
internal data class AnimeShaderConfig(val upscale: Boolean, val sharpen: AnimeSharpenLevel?) {
    val isOff: Boolean get() = !upscale && sharpen == null

    /**
     * What to try when the GPU can't keep up: the lightest sharpen alone if sharpening is wanted, then nothing.
     * [tooSlow] says what the speed test already ruled out.
     */
    fun stepDown(tooSlow: (AnimeShaderConfig) -> Boolean = { false }): AnimeShaderConfig {
        val lightest = AnimeShaderConfig(upscale = false, sharpen = AnimeSharpenLevel.PERFORMANCE)
        return if (sharpen != null && this != lightest && !tooSlow(lightest)) lightest else OFF
    }

    companion object {
        val OFF = AnimeShaderConfig(upscale = false, sharpen = null)
    }
}

internal object AnimeShaderPolicy {
    private val ANIME_ID_PREFIXES = listOf("kitsu:", "mal:", "anilist:", "anidb:")

    fun isAnimeId(id: String?): Boolean =
        id != null && ANIME_ID_PREFIXES.any { id.startsWith(it, ignoreCase = true) }

    fun isAnimeMeta(genres: List<String>, country: String?): Boolean =
        genres.any { it.equals("anime", ignoreCase = true) } ||
            (genres.any { it.equals("animation", ignoreCase = true) } &&
                country?.contains("Japan", ignoreCase = true) == true)

    /**
     * HDR and Dolby Vision lose their HDR in the effect pipeline, and a 1440p or larger picture is already as
     * sharp as the upscale aims for, so both play untouched.
     */
    fun suitsVideo(width: Int, height: Int, isHdr: Boolean): Boolean =
        !isHdr && width.toLong() * height <
            AnimeShaderFiles.MINIMUM_LONG_SIDE.toLong() * AnimeShaderFiles.MINIMUM_SHORT_SIDE
}

/**
 * Decides from ExoPlayer's dropped-frame reports whether the GPU is too slow. One bad report can be a seek or a
 * busy moment, so it takes two within a minute, or one when the speed test already found the shaders too slow.
 */
internal class AnimeShaderSlowDetector {
    private var lastSlowReportMs: Long? = null

    fun reset() {
        lastSlowReportMs = null
    }

    /** [elapsedMs] is how long the [droppedFrames] took to add up. True when the shaders should be lightened. */
    fun onDroppedFrames(droppedFrames: Int, elapsedMs: Long, nowMs: Long, expectedSlow: Boolean = false): Boolean {
        val slow = droppedFrames >= MIN_FRAMES &&
            droppedFrames * 1000L >= MIN_DROPS_PER_SECOND * elapsedMs.coerceAtLeast(1L)
        if (!slow) return false
        val previous = lastSlowReportMs
        if (expectedSlow || (previous != null && nowMs - previous <= WINDOW_MS)) {
            lastSlowReportMs = null
            return true
        }
        lastSlowReportMs = nowMs
        return false
    }

    private companion object {
        const val MIN_FRAMES = 20
        const val MIN_DROPS_PER_SECOND = 4L
        const val WINDOW_MS = 60_000L
    }
}
