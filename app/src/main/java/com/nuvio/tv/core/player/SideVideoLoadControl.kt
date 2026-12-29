package com.nuvio.tv.core.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import com.nuvio.tv.core.performance.DevicePerformance

/**
 * Download-ahead for the small players beside the main one (music videos, OneTube Shorts and card
 * previews). The player's own default may take about 130 MB of the app's memory, and a music video
 * can have a second player waiting next to the first.
 */
@OptIn(UnstableApi::class)
internal fun sideVideoLoadControl(): LoadControl = DefaultLoadControl.Builder()
    .setBufferDurationsMs(
        15_000,
        30_000,
        DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
        DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
    )
    .setTargetBufferBytes(sideVideoBufferBytes(DevicePerformance.state.value.smallBox))
    .build()

internal fun sideVideoBufferBytes(smallBox: Boolean): Int = (if (smallBox) 16 else 48) * 1024 * 1024
