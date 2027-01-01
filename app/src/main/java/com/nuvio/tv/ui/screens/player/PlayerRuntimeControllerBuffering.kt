package com.nuvio.tv.ui.screens.player

import android.os.SystemClock
import android.util.Log
import com.nuvio.tv.R
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.core.player.BufferingWatch
import com.nuvio.tv.core.player.DeviceMatchScore
import com.nuvio.tv.core.player.LinkProbe
import com.nuvio.tv.core.player.PlayBest
import com.nuvio.tv.core.player.PlaybackLinkCheck
import com.nuvio.tv.core.player.StreamThroughputStore
import com.nuvio.tv.core.player.StreamTroubleStore
import com.nuvio.tv.data.local.BadStreamLinks
import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "BufferingWatch"
private const val SOURCE_WAIT_MS = 20_000L
private const val LIGHTER_TRIES = 3

/** Most times one title moves to a lighter link by itself. After that the connection is the likelier cause. */
private const val MAX_LIGHTER_SWITCHES = 2

/**
 * Looks once a second whether the film or episode that is on keeps buffering, on any engine. The first time a link
 * does, it is remembered for Play best, and a link Play best chose makes way for a lighter one. Each link is judged once.
 * With the sound coming from another source nothing is judged: either of the two may be the slow one.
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
            if (hasActiveExternalAudio()) {
                watch = BufferingWatch()
                continue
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
    val chosenByPlayBest = url == autoSelectedSourceUrl
    val title = "$contentId|$currentVideoId"
    if (chosenByPlayBest && lighterSwitches.first == title && lighterSwitches.second >= MAX_LIGHTER_SWITCHES) return
    if (sourceFallbackJob?.isActive == true) return
    val stillOn = { currentStreamUrl == url && !hasActiveExternalAudio() && !_uiState.value.playbackEnded && !_uiState.value.showSourcesPanel }
    val job = scope.launch {
        loadSourceStreams(forceRefresh = false)
        withTimeoutOrNull(SOURCE_WAIT_MS) { sourceStreamsJob?.join() }
        val choices = playBestChoices()
        var pool = _uiState.value.sourceAllStreams
        repeat(LIGHTER_TRIES) {
            val candidate = withContext(Dispatchers.Default) { PlayBest.lighter(pool, choices, size) } ?: return@launch
            if (!stillOn()) return@launch
            // A link picked by hand stays on. The viewer only hears that there is a lighter one.
            if (!chosenByPlayBest) {
                showPlayerTransientNotice(context.getString(R.string.play_best_lighter_in_sources))
                return@launch
            }
            // This one goes on playing until the other is known to work.
            val playable = (directDebridResolver.resolveToPlayableStream(candidate, currentSeason, currentEpisode)
                as? DirectDebridPlayableResult.Success)?.stream
            val address = playable?.getStreamUrl()
            val dead = playable == null || address.isNullOrBlank() || LinkProbe.isDead(
                url = address,
                headers = playable.behaviorHints?.proxyHeaders?.request,
                expectedBytes = playable.behaviorHints?.videoSize ?: candidate.behaviorHints?.videoSize,
                runtimeMinutes = choices.runtimeMinutes,
                listedBytes = null
            )
            if (!stillOn()) return@launch
            if (!dead && playable != null) {
                lighterSwitches = title to (if (lighterSwitches.first == title) lighterSwitches.second + 1 else 1)
                showPlayerTransientNotice(context.getString(R.string.play_best_lighter))
                switchToSourceStream(playable, listedKey = BadStreamLinks.keyOf(candidate))
                autoSelectedSourceUrl = currentStreamUrl
                return@launch
            }
            if (LinkProbe.isOnline(context)) StreamTroubleStore.failed(candidate)
            pool = pool.filterNot { it === candidate }
        }
    }
    if (chosenByPlayBest) sourceFallbackJob = job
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
