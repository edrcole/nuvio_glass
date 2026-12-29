package com.nuvio.tv.ui.screens.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.core.curio.CurioKind
import com.nuvio.tv.core.curio.CurioPromptGate
import com.nuvio.tv.core.curio.CurioReaction
import com.nuvio.tv.core.curio.CurioStoreEntryPoint
import com.nuvio.tv.data.repository.SkipInterval
import com.nuvio.tv.domain.model.WatchProgress
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Carries "a film or a season just finished" from the player to the card that asks how it was.
 *
 * The card is drawn by [CurioRatingPromptHost] at the root of the app, not inside the player, because a
 * finished film leaves the player at once. It is a nudge that expires: a request older than
 * [REQUEST_LIFETIME_MS] is ignored, so an old one never shows on the next screen.
 */
object CurioRatingPromptBus {
    data class Request(
        val title: String,
        val reactionKey: String,
        val promptKey: String,
        val logo: String? = null,
        val atMs: Long = System.currentTimeMillis(),
    )

    private val _request = MutableStateFlow<Request?>(null)
    val request: StateFlow<Request?> = _request.asStateFlow()

    fun request(request: Request) {
        _request.value = request
    }

    fun consume() {
        _request.value = null
    }

    const val REQUEST_LIFETIME_MS = 15_000L
}

/**
 * Where the end credits start, or null when that isn't known. [listedMs] is the online lists' own answer, for
 * when the skip times are switched off or have nothing.
 */
internal fun endCreditsStartMs(durationMs: Long, skipIntervals: List<SkipInterval>, listedMs: Long? = null): Long? = skipIntervals
    .filter { it.type == "movie-credits" || it.type in PlayerNextEpisodeRules.OUTRO_SEGMENT_TYPES }
    .map { (it.startTime * 1_000.0).toLong() }
    // A chapter called "Credits" at the start is the opening.
    .filter { it >= durationMs / 2 && it < durationMs }
    .minOrNull()
    ?: listedMs?.takeIf { it >= durationMs / 2 && it < durationMs }

/** Where a movie's credits start by the online lists or, when they have nothing, by the file's own chapters. */
internal fun PlayerRuntimeController.listedCreditsStartMs(): Long? = movieCreditsStartMs
    ?: skipDetectionChapters.takeIf { contentType.equals("movie", ignoreCase = true) }
        ?.let { creditsStartFromChapters(it, _playbackTimeline.value.duration) }

private fun PlayerRuntimeController.ratingAskKey(): String = "$contentId|$currentSeason|$currentEpisode"

/** Whether the show goes on after this episode; see [endsLastSeason]. */
private fun PlayerRuntimeController.hasMoreEpisodes(): Boolean {
    val next = _uiState.value.nextEpisode ?: return nextEpisodeVideo != null
    return !endsLastSeason(
        currentSeason = currentSeason,
        hasNextEpisode = true,
        nextEpisodeIsOut = next.hasAired && !(next.released.isNullOrBlank() && next.available == false),
        nextEpisodeSeason = next.season
    )
}

/** The "watch next" screen is due here, by the viewer's own timing setting. */
private fun PlayerRuntimeController.suggestionsDue(positionMs: Long, durationMs: Long): Boolean {
    val settings = currentPlayerSettingsForReport
    return settings.postPlayRecommendationsEnabled && shouldShowPostPlayRecommendation(
        contentType = contentType,
        positionMs = positionMs,
        durationMs = durationMs,
        skipIntervals = skipIntervals,
        movieThresholdPercent = settings.postPlayMovieThresholdPercent,
        episodeThresholdMode = nextEpisodeThresholdModeSetting,
        episodeThresholdPercent = nextEpisodeThresholdPercentSetting,
        episodeThresholdMinutesBeforeEnd = nextEpisodeThresholdMinutesBeforeEndSetting,
        listedCreditsStartMs = listedCreditsStartMs()
    )
}

/**
 * Asks as the credits start, over the picture; the suggestions follow once it is answered or closes. When it
 * isn't known where the credits start, it asks when the suggestions are due. With those switched off a guess
 * could land on the film itself, so the question waits until the player closes ([askForRatingOnExit]).
 * Waits while the controls or a panel are up.
 *
 * With [beforeSuggestions] the suggestions are about to show, so it is due whatever the position, and also once
 * the video has ended. Returns true when the question is on screen or only waiting its turn: they must wait too.
 */
internal fun PlayerRuntimeController.askForRatingAtCredits(positionMs: Long, beforeSuggestions: Boolean = false): Boolean {
    if (ratingAskedFor == ratingAskKey()) return _uiState.value.ratingCardUp
    val timeline = _playbackTimeline.value
    if (timeline.isLive || timeline.duration <= 0L) return false
    val creditsStartMs = endCreditsStartMs(timeline.duration, skipIntervals, listedCreditsStartMs())
    val due = beforeSuggestions || if (creditsStartMs != null) positionMs >= creditsStartMs else suggestionsDue(positionMs, timeline.duration)
    if (!due) return false
    val state = _uiState.value
    if (!hasRenderedFirstFrame || state.error != null || state.deadLinkCardVisible || state.postPlayMode != null ||
        isShortPlaceholderStream()
    ) return false
    if (!contentType.equals("movie", ignoreCase = true) && (!state.isNextEpisodeMetadataResolved || hasMoreEpisodes())) return false
    val ended = beforeSuggestions && state.playbackEnded
    if (!ended && (!state.isPlaying || state.playbackEnded || state.showControls || state.showLoadingOverlay)) return true
    if (state.blocksPostPlayRecommendation()) return true
    ratingAskedFor = ratingAskKey()
    // Already set while it is checked whether to ask, so the suggestions can't get in first.
    _uiState.update { it.copy(ratingCardUp = true) }
    scope.launch {
        try {
            val request = curioRatingRequest() ?: return@launch
            CurioRatingPromptBus.request(request)
            CurioRatingPromptBus.request.first { it != request }
        } finally {
            _uiState.update { it.copy(ratingCardUp = false) }
        }
    }
    return true
}

/**
 * Whether what is playing was watched to its end: it finished, or it was left during the credits. Without
 * known credits, the last tenth counts, as it does for marking something watched.
 */
internal fun leftAtTheEnd(positionMs: Long, durationMs: Long, skipIntervals: List<SkipInterval>, listedMs: Long? = null): Boolean {
    if (durationMs <= 0L || positionMs <= 0L) return false
    return positionMs >= (endCreditsStartMs(durationMs, skipIntervals, listedMs) ?: (durationMs * WatchProgress.COMPLETED_THRESHOLD.toDouble()).toLong())
}

/**
 * Asks for a rating as the player closes, when the title was watched to its end. Called on the way out and
 * not when the video stops, so the question never lands on top of the "watch next" screen.
 */
internal fun PlayerRuntimeController.askForRatingOnExit() {
    val timeline = _playbackTimeline.value
    val finished = _uiState.value.playbackEnded ||
        (!timeline.isLive && leftAtTheEnd(timeline.currentPosition, timeline.duration, skipIntervals, listedCreditsStartMs()))
    if (!finished || !hasRenderedFirstFrame || _uiState.value.error != null || isShortPlaceholderStream()) return
    // The detail page can ask for a movie's rating too, when that setting is on.
    if (contentType.equals("movie", ignoreCase = true)) contentId?.let(MovieRatingPromptBus::request)
    if (ratingAskedFor == ratingAskKey()) return
    ratingAskedFor = ratingAskKey()
    // Not the player's own scope: the player is closing, which would cancel the question.
    promptScope.launch { curioRatingRequest()?.let(CurioRatingPromptBus::request) }
}

/**
 * Curio's "How was it?" for what is playing, or null when it isn't worth asking.
 *
 * It asks rarely: a film at the end, or the last episode of a season or show after three or more episodes,
 * never during Live TV or with the party panel open, never when the setting is off, and never twice for the
 * same film or season. [CurioPromptGate] and the store decide; this only gathers the facts.
 */
private suspend fun PlayerRuntimeController.curioRatingRequest(): CurioRatingPromptBus.Request? {
    val id = contentId?.takeIf { it.isNotBlank() } ?: return null
    val isMovie = contentType.equals("movie", ignoreCase = true)
    val isSeries = contentType.equals("series", ignoreCase = true)
    // Live TV, channels, cloud files and the like are never asked about.
    if (!isMovie && !isSeries) return null
    val season = currentSeason
    val showName = title
    val hasNext = hasMoreEpisodes()
    val inParty = _uiState.value.showPartyPanel
    val store = EntryPointAccessors.fromApplication(context.applicationContext, CurioStoreEntryPoint::class.java).curioStore()
    if (!store.askAfterWatching.value) return null
    val kind = if (isMovie) CurioKind.Movie else CurioKind.Series
    val episodes = if (isMovie) 0 else runCatching {
        watchProgressRepository.getWatchedShowEpisodes()[id]?.size ?: 0
    }.getOrDefault(0)
    val ask = CurioPromptGate.shouldAsk(
        isMovie = isMovie,
        hasNextEpisode = hasNext,
        episodesWatched = episodes,
        reachedEnd = true,
        suppressedByPlayer = inParty,
    )
    if (!ask) return null
    val promptKey = CurioPromptGate.promptKey(kind, id, season)
    val reactionKey = CurioPromptGate.reactionKey(kind, id)
    if (!store.isPromptDue(store.state.value, promptKey, reactionKey)) return null
    return CurioRatingPromptBus.Request(showName, reactionKey, promptKey, _uiState.value.logo)
}

/** Outlives the card, so an answer is saved even though the card is gone the moment it is given. */
private val promptScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * Shows the "How was it?" card until it has been left alone for [CARD_SECONDS], then closes it. An answer is saved as a rating
 * and counts as having asked, so the card never comes back for the same title. Place it once, over the whole app.
 */
@Composable
fun CurioRatingPromptHost() {
    val request by CurioRatingPromptBus.request.collectAsStateWithLifecycle()
    val current = request ?: return
    // Judged once, as it arrives: the card itself may stay up longer than that.
    val tooOld = remember(current) { System.currentTimeMillis() - current.atMs > CurioRatingPromptBus.REQUEST_LIFETIME_MS }
    if (tooOld) {
        LaunchedEffect(current) { CurioRatingPromptBus.consume() }
        return
    }
    val context = LocalContext.current
    var rated by remember(current) { mutableStateOf<CurioReaction?>(null) }
    var moves by remember(current) { mutableStateOf(0) }
    LaunchedEffect(current, rated, moves) {
        if (rated != null) {
            // The card closes itself after its animation; this is only for when that never ends.
            delay(CELEBRATION_LIMIT_MS)
            CurioRatingPromptBus.consume()
            return@LaunchedEffect
        }
        delay(CARD_SECONDS * 1_000L)
        // Closing on its own still counts as asking, so a title that was ignored is not asked about again.
        EntryPointAccessors.fromApplication(context.applicationContext, CurioStoreEntryPoint::class.java)
            .curioStore().markPrompted(current.promptKey)
        CurioRatingPromptBus.consume()
    }

    CurioRatingCard(
        title = current.title,
        logo = current.logo,
        seconds = CARD_SECONDS,
        rated = rated,
        moves = moves,
        onMove = { moves++ },
        onCelebrated = CurioRatingPromptBus::consume,
        onReaction = { reaction ->
            rated = reaction
            // An app-level scope: the card leaves the screen at once, and a scope tied to it would cancel the write.
            promptScope.launch {
                EntryPointAccessors.fromApplication(context.applicationContext, CurioStoreEntryPoint::class.java)
                    .curioStore().react(current.reactionKey, reaction, promptKey = current.promptKey)
            }
        },
        onDismiss = {
            promptScope.launch {
                EntryPointAccessors.fromApplication(context.applicationContext, CurioStoreEntryPoint::class.java)
                    .curioStore().markPrompted(current.promptKey)
            }
            CurioRatingPromptBus.consume()
        },
        modifier = Modifier.zIndex(10f),
    )
}

private const val CARD_SECONDS = 20
private const val CELEBRATION_LIMIT_MS = 4_000L

