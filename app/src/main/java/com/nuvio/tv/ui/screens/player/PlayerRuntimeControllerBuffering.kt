package com.nuvio.tv.ui.screens.player

import android.os.SystemClock
import android.util.Log
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.core.player.BufferingWatch
import com.nuvio.tv.core.player.DeviceMatchScore
import com.nuvio.tv.core.player.PlayBest
import com.nuvio.tv.core.player.PlaybackLinkCheck
import com.nuvio.tv.core.player.StreamThroughputStore
import com.nuvio.tv.core.player.StreamTroubleStore
import com.nuvio.tv.data.local.BadStreamLinks
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.screens.stream.bestMatchDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "BufferingWatch"
private const val SOURCE_WAIT_MS = 20_000L
private const val LIGHTER_TRIES = 3

/** Offered while the link that is playing keeps buffering. */
data class LighterLinkOffer(val stream: Stream, val detail: String?)

/**
 * Looks once a second whether the film or episode that is on keeps buffering, on any engine. The first time a link
 * does, it is remembered for Play best, and a lighter link is offered. Each link is judged once.
 */
internal fun PlayerRuntimeController.watchForBuffering() {
    scope.launch {
        var watchedUrl = ""
        var watch = BufferingWatch()
        while (true) {
            delay(1_000L)
            val state = _uiState.value
            if (currentStreamUrl != watchedUrl) {
                watchedUrl = currentStreamUrl
                watch = BufferingWatch()
                linkKeepsBuffering = false
            }
            if (linkKeepsBuffering || !hasRenderedFirstFrame || isInBackground || userPausedManually ||
                state.error != null || state.playbackEnded || !usesEqualizer(playbackTimeline.value.isLive)
            ) continue
            val position = currentPlaybackPositionMs() ?: continue
            if (!watch.tick(SystemClock.elapsedRealtime(), position, state.isBuffering)) continue
            linkKeepsBuffering = true
            onLinkKeepsBuffering(watchedUrl)
        }
    }
}

private fun PlayerRuntimeController.onLinkKeepsBuffering(url: String) {
    val minutes = playingMinutes()
    val size = currentVideoSize
    val needed = DeviceMatchScore.neededMbps(size, minutes)
    Log.i(TAG, "keeps buffering: ${currentAddonName} needs=${needed?.toInt()}Mbps")
    StreamTroubleStore.buffered(PlaybackLinkCheck.lastArmedKeys())
    needed?.let { StreamThroughputStore.recordStall(currentAddonName, it) }
    if (size == null) return
    scope.launch {
        loadSourceStreams(forceRefresh = false)
        withTimeoutOrNull(SOURCE_WAIT_MS) { sourceStreamsJob?.join() }
        val choices = playBestChoices()
        val lighter = withContext(Dispatchers.Default) {
            PlayBest.lighter(_uiState.value.sourceAllStreams, choices, size)?.let { LighterLinkOffer(it, bestMatchDetail(it)) }
        } ?: return@launch
        if (currentStreamUrl != url || _uiState.value.deadLinkCardVisible || _uiState.value.playbackEnded) return@launch
        _uiState.update { it.copy(lighterLinkOffer = lighter) }
    }
}

/** Plays the lighter link from the same spot; when it can't be opened, the next lighter ones are tried. */
internal fun PlayerRuntimeController.switchToLighterLink() {
    val offer = _uiState.value.lighterLinkOffer ?: return
    dismissLighterLinkOffer()
    val size = currentVideoSize
    val fromUrl = currentStreamUrl
    sourceFallbackJob?.cancel()
    sourceFallbackJob = scope.launch {
        val choices = playBestChoices()
        var pool = _uiState.value.sourceAllStreams
        var next: Stream? = offer.stream
        repeat(LIGHTER_TRIES) {
            val candidate = next ?: return@repeat
            val playable = (directDebridResolver.resolveToPlayableStream(candidate, currentSeason, currentEpisode)
                as? DirectDebridPlayableResult.Success)?.stream
            if (currentStreamUrl != fromUrl) return@launch
            if (playable != null && !playable.getStreamUrl().isNullOrBlank()) {
                switchToSourceStream(playable, listedKey = BadStreamLinks.keyOf(candidate))
                return@launch
            }
            StreamTroubleStore.failed(candidate)
            pool = pool.filterNot { it === candidate }
            next = withContext(Dispatchers.Default) { PlayBest.lighter(pool, choices, size) }
        }
        // None of them opened: let the user choose.
        showSourcesPanel()
    }
}

internal fun PlayerRuntimeController.dismissLighterLinkOffer() {
    _uiState.update { it.copy(lighterLinkOffer = null) }
}

private fun PlayerRuntimeController.playingMinutes(): Int? =
    // A "not ready" clip's length isn't the title's.
    playbackTimeline.value.duration.takeUnless(::isShortPlaceholderDuration)?.let { (it / 60_000L).toInt() }?.takeIf { it > 0 }

/** What Play best goes by for the title that is on. */
internal suspend fun PlayerRuntimeController.playBestChoices(): PlayBest.Choices {
    val videoId = currentVideoId ?: contentId.orEmpty()
    return PlayBest.Choices.of(
        settings = playerSettingsDataStore.playerSettings.first(),
        addonOrder = streamSourceOrder(streamAddonsFor(videoId)),
        runtimeMinutes = PlayBest.runtimeFor(playingMinutes(), isEpisode = currentSeason != null)
    )
}
