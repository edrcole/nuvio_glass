package com.nuvio.tv.ui.theme

import androidx.annotation.DrawableRes
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AppTheme

@get:DrawableRes
val AppTheme.brandWordmarkResource: Int
    get() = when (this) {
        AppTheme.GOLD -> R.drawable.nuvio_glass_wordmark_gold
        AppTheme.JADE -> R.drawable.nuvio_glass_wordmark_jade
        AppTheme.ROSE_GOLD -> R.drawable.nuvio_glass_wordmark_rose_gold
        AppTheme.ARCTIC_BLUE -> R.drawable.nuvio_glass_wordmark_arctic_blue
        AppTheme.GRAPHITE -> R.drawable.nuvio_glass_wordmark_graphite
        AppTheme.CRIMSON -> R.drawable.nuvio_glass_wordmark_crimson
        AppTheme.VIOLET -> R.drawable.nuvio_glass_wordmark_violet
        AppTheme.EMERALD -> R.drawable.nuvio_glass_wordmark_emerald
        AppTheme.AMBER -> R.drawable.nuvio_glass_wordmark_amber
        AppTheme.ROSE -> R.drawable.nuvio_glass_wordmark_rose
        AppTheme.WHITE -> R.drawable.nuvio_glass_wordmark_white
        else -> R.drawable.nuvio_glass_wordmark_default
    }
