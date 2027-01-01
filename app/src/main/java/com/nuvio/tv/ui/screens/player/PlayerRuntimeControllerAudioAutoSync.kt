package com.nuvio.tv.ui.screens.player

import android.util.Log
import com.nuvio.tv.ui.screens.player.audiosync.SoundMatch
import com.nuvio.tv.ui.screens.player.audiosync.SoundPrint
import com.nuvio.tv.ui.screens.player.audiosync.SoundReader
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where to listen, and how far apart the two may be there. */
internal data class SoundWindow(val fromMs: Long, val lengthMs: Int, val reachMs: Int) {
    val otherFromMs: Long get() = (fromMs - reachMs).coerceAtLeast(0L)
    val otherLengthMs: Int get() = (fromMs + lengthMs + reachMs - otherFromMs).toInt()

    companion object {
        /**
         * First around the scene on screen, looking a few seconds either way. If that says nothing (a quiet
         * scene, or an extra logo at the start), another part of the film with a much wider look.
         */
        fun plan(positionMs: Long, durationMs: Long): List<SoundWindow> {
            val last = (durationMs - 45_000L).coerceAtLeast(0L)
            val near = (positionMs - 10_000L).coerceIn(0L, last)
            val far = (if (near + 180_000L < last) near + 120_000L else near - 120_000L).coerceIn(0L, last)
            return listOf(SoundWindow(near, 30_000, 6_000), SoundWindow(far, 40_000, 25_000))
        }

        /** How much later the other sound must play, from where [match] found the video's moment in it. */
        fun delayMs(window: SoundWindow, match: SoundMatch.Result): Int =
            (window.fromMs - window.otherFromMs - match.shiftFrames * SoundPrint.FRAME_MS).roundToInt()
    }
}

/** Moves the separate sound so it lines up with the video's own. Only ever on the viewer's press. */
internal fun PlayerRuntimeController.syncExternalAudioAutomatically() {
    if (!isExternalAudioHeard() || _uiState.value.audioAutoSync == AudioAutoSync.RUNNING) return
    val videoUrl = currentStreamUrl ?: return
    val audioUrl = currentAudioUrl ?: return
    val tracks = _uiState.value.audioTracks
    val heard = tracks.getOrNull(_uiState.value.selectedAudioTrackIndex)?.takeIf { it.isExternalAudio } ?: return
    val otherTrack = tracks.filter { it.isExternalAudio }.indexOf(heard)
    val own = tracks.filterNot { it.isExternalAudio }
    // The same language shares the voices too; a commentary shares nothing.
    val ownTrack = (own.firstOrNull { !it.isCommentary() && it.language != null && it.language.equals(heard.language, true) }
        ?: own.firstOrNull { !it.isCommentary() } ?: own.firstOrNull() ?: return).let(own::indexOf)
    val headers = PlayerMediaSourceFactory.sanitizeHeaders(currentHeaders)
    val otherHeaders = PlayerMediaSourceFactory.sanitizeHeaders(
        ExternalAudioMergePolicy.effectiveAudioHeaders(videoUrl, audioUrl, headers, currentAudioHeaders)
    )
    val windows = SoundWindow.plan(currentPlaybackPositionMs() ?: 0L, currentPlaybackDurationMs() ?: 0L)
    _uiState.update { it.copy(audioAutoSync = AudioAutoSync.RUNNING) }
    externalAudioSyncJob = scope.launch {
        val began = System.nanoTime()
        var found: Int? = null
        withContext(Dispatchers.IO) {
            for ((index, window) in windows.withIndex()) {
                val cancelled = { !isActive || (System.nanoTime() - began) / 1_000_000_000L > LIMIT_SECONDS }
                val (first, second) = coroutineScope {
                    val a = async {
                        SoundReader(videoUrl, PlayerPlaybackNetworking.createDataSourceFactory(context, headers), ownTrack)
                            .read(window.fromMs, window.lengthMs, cancelled)
                    }
                    val b = async {
                        SoundReader(audioUrl, PlayerPlaybackNetworking.createDataSourceFactory(context, otherHeaders), otherTrack)
                            .read(window.otherFromMs, window.otherLengthMs, cancelled)
                    }
                    a.await() to b.await()
                }
                val match = if (first != null && second != null) withContext(Dispatchers.Default) { SoundMatch.find(first, second) } else null
                Log.i(
                    "AudioAutoSync", "look ${index + 1}: heard=${first != null}/${second != null} strength=${match?.strength} " +
                        "next=${match?.runnerUp} after ${(System.nanoTime() - began) / 1_000_000}ms"
                )
                if (match != null && match.sure) {
                    found = SoundWindow.delayMs(window, match)
                    break
                }
                if (cancelled()) break
            }
        }
        if (currentAudioUrl != audioUrl || currentStreamUrl != videoUrl) return@launch
        found?.let { applyAudioDelay(it) }
        _uiState.update { it.copy(audioAutoSync = if (found != null) AudioAutoSync.MATCHED else AudioAutoSync.FAILED) }
    }
}

private fun TrackInfo.isCommentary() = name.contains("comment", ignoreCase = true)

internal fun PlayerRuntimeController.cancelExternalAudioSync() {
    externalAudioSyncJob?.cancel()
    externalAudioSyncJob = null
    _uiState.update { if (it.audioAutoSync == AudioAutoSync.IDLE) it else it.copy(audioAutoSync = AudioAutoSync.IDLE) }
}

/** Past this the connection is too slow to be worth the wait. */
private const val LIMIT_SECONDS = 120L
