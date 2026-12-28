package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import android.util.Log
import com.nuvio.tv.core.player.LinkProbe
import com.nuvio.tv.core.player.PlayBest
import com.nuvio.tv.core.player.StreamTroubleStore
import com.nuvio.tv.data.local.BadStreamLinks
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Longest wait for the source search to finish before the next-best pick is made from what has arrived. */
private const val DEAD_LINK_SOURCE_WAIT_MS = 15_000L

/** Most other sources tried before giving up. The time budget usually ends the search first. */
private const val DEAD_LINK_MAX_TRIES = 60

/** Time budget for trying sources, so the viewer is not left waiting for long. */
private const val DEAD_LINK_TRY_BUDGET_MS = 60_000L

private const val DEAD_LINK_TAG = "DeadLinkNextBest"

/** The link that is playing stopped like a placeholder: offer the next best source instead of playing it on. */
internal fun PlayerRuntimeController.showDeadLinkCard() {
    com.nuvio.tv.core.player.StreamTroubleStore.addonResult(currentAddonName, played = false)
    // Play best chose it, so Play best moves on by itself. A link picked by hand asks first.
    if (playBestQueue.isNotEmpty() && currentStreamUrl == autoSelectedSourceUrl &&
        sourceFallbackAttempts < com.nuvio.tv.core.player.PlayBest.MAX_FURTHER_LINKS
    ) {
        sourceFallbackAttempts++
        playNextBestMatchAfterDeadLink(movedOnAlone = true)
        return
    }
    _uiState.update { it.copy(deadLinkCardVisible = true) }
}

internal fun PlayerRuntimeController.dismissDeadLinkCard() {
    _uiState.update { it.copy(deadLinkCardVisible = false) }
}

/**
 * Plays the best source other than the dead one. The dead link is already marked, so the list no
 * longer offers it. Play best's order comes first, then auto source selection's pick, then the list.
 * Each link is asked for its first bytes before it plays, so one dead link isn't swapped for another.
 * When none of the first few plays, the sources panel opens so the user can choose.
 */
internal fun PlayerRuntimeController.playNextBestMatchAfterDeadLink(movedOnAlone: Boolean = false) {
    dismissDeadLinkCard()
    val failedUrl = currentStreamUrl
    val failedAddonName = currentAddonName
    val failedFilename = currentFilename
    val failedInfoHash = _uiState.value.currentStreamInfoHash ?: navigationArgs.infoHash
    val videoId = currentVideoId ?: contentId
    if (videoId == null) {
        showSourcesPanel()
        return
    }
    val season = currentSeason
    val episode = currentEpisode

    sourceFallbackJob?.cancel()
    if (!movedOnAlone) sourceFallbackAttempts = 0
    sourceFallbackJob = scope.launch {
        // The clip stops and the loading screen shows while the next link is looked for.
        setPlaybackPaused(true)
        showRecoveryOverlay()
        // Joins the shared source search, so results the stream screen already found are reused. Waits on the
        // search job itself: it starts asynchronously, so reading the list right after starting it can see nothing.
        loadSourceStreams(forceRefresh = false)
        withTimeoutOrNull(DEAD_LINK_SOURCE_WAIT_MS) { sourceStreamsJob?.join() }

        val settings = playerSettingsDataStore.playerSettings.first()
        val installedAddonNames = streamAddonsFor(videoId).map { it.displayName }.toSet()
        val pool = _uiState.value.sourceAllStreams.filter { stream ->
            !stream.isExternal() &&
                !BadStreamLinks.isBad(stream) &&
                stream.getStreamUrl() != failedUrl &&
                !(failedInfoHash != null && stream.addonName == failedAddonName &&
                    stream.getEffectiveInfoHash().equals(failedInfoHash, ignoreCase = true))
        }
        val best = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            PlayBest.queue(pool, playBestChoices()).filter(PlayBest::canFollow)
        }
        val autoPick = nextSourceFallbackCandidate(
            streams = pool,
            settings = settings,
            installedAddonNames = installedAddonNames,
            triedKeys = emptySet(),
            failedAddonName = failedAddonName,
            failedInfoHash = failedInfoHash
        )
        // Sources that already have a direct link go first, since they need no resolve step.
        val rest = pool.filterNot { it === autoPick }
        val byAutoSelection = listOfNotNull(autoPick)
        val inOrder = ((if (settings.playBestEnabled) best + byAutoSelection else byAutoSelection + best) +
            rest.filter { it.clientResolve == null } + rest.filter { it.clientResolve != null }).distinct()
        // Another listing of the dead file, and links that failed lately, only when nothing else is left.
        val (doubtful, good) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            inOrder.partition { PlayBest.isSameFile(it, failedFilename) || StreamTroubleStore.failedLately(it) }
        }
        val candidates = good + doubtful
        Log.i(DEAD_LINK_TAG, "dead link: pool=${pool.size} candidates=${candidates.size}")
        val startedAt = System.currentTimeMillis()
        for ((index, candidate) in candidates.take(DEAD_LINK_MAX_TRIES).withIndex()) {
            if (System.currentTimeMillis() - startedAt > DEAD_LINK_TRY_BUDGET_MS) {
                Log.i(DEAD_LINK_TAG, "dead link: time budget used after $index tries")
                break
            }
            val resolved = directDebridResolver.resolveToPlayableStream(candidate, season, episode)
            val playable = (resolved as? DirectDebridPlayableResult.Success)?.stream
            val url = playable?.getStreamUrl()
            if (playable == null || url.isNullOrBlank() || url == failedUrl) {
                Log.i(DEAD_LINK_TAG, "dead link: try $index skipped (${resolved::class.simpleName}) ${candidate.addonName}")
                continue
            }
            val dead = LinkProbe.isDead(
                url = url,
                headers = playable.behaviorHints?.proxyHeaders?.request,
                expectedBytes = playable.behaviorHints?.videoSize ?: candidate.behaviorHints?.videoSize,
                runtimeMinutes = PlayBest.runtimeFor(null, isEpisode = season != null),
                listedBytes = listedSize(candidate, settings)
            )
            if (dead && LinkProbe.isOnline(context)) {
                Log.i(DEAD_LINK_TAG, "dead link: try $index is dead too ${candidate.addonName}")
                StreamTroubleStore.failed(candidate)
                continue
            }
            Log.i(DEAD_LINK_TAG, "dead link: try $index plays ${candidate.addonName}")
            // Keyed by the candidate as the list has it, so Mark link and Play best keep matching the list.
            switchToSourceStream(playable, listedKey = BadStreamLinks.keyOf(candidate))
            // Should this one turn out dead as well, the player goes on from here without asking again.
            if (settings.playBestEnabled || movedOnAlone) {
                sourceFallbackTriedKeys += candidate.sourceFallbackKey()
                playBestQueue = candidates.asSequence().drop(index + 1).filter(PlayBest::canFollow)
                    .take(PlayBest.MAX_FURTHER_LINKS).toList()
                autoSelectedSourceUrl = currentStreamUrl
            }
            return@launch
        }
        _uiState.update { it.copy(isBuffering = false, showLoadingOverlay = false) }
        Log.i(DEAD_LINK_TAG, "dead link: nothing playable, opening the sources panel")
        showSourcesPanel()
    }
}
