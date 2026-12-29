package com.nuvio.tv.livetv.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

/** Videos can follow each other all day, and the guide still has to be updated: after this, work only slows down. */
private const val FULL_HOLD_MS = 30 * 60_000L

/** Keeps automatic work out of the way of a video that doesn't play in the main player (music videos, Shorts). */
@Composable
fun HoldWorkForVideo(playing: Boolean) {
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        val owner = Any()
        try {
            BackgroundWork.sideVideo(owner, hold = true)
            delay(FULL_HOLD_MS)
            BackgroundWork.sideVideo(owner, hold = false)
            awaitCancellation()
        } finally {
            BackgroundWork.endSideVideo(owner)
        }
    }
}
