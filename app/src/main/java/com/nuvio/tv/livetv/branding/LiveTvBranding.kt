package com.nuvio.tv.livetv.branding

import com.nuvio.tv.R

/**
 * Nuvio One branding. The fork's own logo images sit next to Nuvio's (they don't replace
 * them), so Nuvio's artwork stays untouched and future Nuvio updates merge cleanly.
 */
object LiveTvBranding {
    const val APP_NAME = "Nuvio Glass"
    const val TAGLINE = "Made by Intenditors"

    /** The Nuvio Glass version of a theme's Nuvio wordmark. */
    fun iptvWordmark(nuvioWordmark: Int): Int = nuvioWordmark
}
