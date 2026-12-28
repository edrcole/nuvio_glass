package com.nuvio.tv.ui.screens.player

import android.util.Log
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.core.curio.CurioKind
import com.nuvio.tv.core.curio.CurioPromptGate
import com.nuvio.tv.core.curio.CurioStore
import com.nuvio.tv.core.curio.contract.CurioPick
import com.nuvio.tv.core.curio.contract.CurioPicksSource
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.TrailerPlayerPool
import com.nuvio.tv.core.tmdb.TmdbMetadataService
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.core.util.isUnreleased
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.local.MoreLikeThisSourcePreference
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.local.TrailerSettingsDataStore
import com.nuvio.tv.data.local.TraktAuthDataStore
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.data.repository.MDBListRepository
import com.nuvio.tv.data.repository.TraktRelatedService
import com.nuvio.tv.data.simkl.SimklAuthRepository
import com.nuvio.tv.data.simkl.SimklRelatedService
import com.nuvio.tv.data.trailer.TrailerService
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.ui.screens.curio.toMetaPreview
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal class PostPlayRecommendationController(
    private val playbackController: PlayerRuntimeController,
    private val playerSettingsDataStore: PlayerSettingsDataStore,
    private val metaRepository: MetaRepository,
    private val tmdbService: TmdbService,
    private val tmdbMetadataService: TmdbMetadataService,
    private val tmdbSettingsDataStore: TmdbSettingsDataStore,
    private val mdbListRepository: MDBListRepository,
    private val mdbListSettingsDataStore: MDBListSettingsDataStore,
    private val traktRelatedService: TraktRelatedService,
    private val traktAuthDataStore: TraktAuthDataStore,
    private val traktSettingsDataStore: TraktSettingsDataStore,
    private val simklRelatedService: SimklRelatedService,
    private val simklAuthRepository: SimklAuthRepository,
    private val layoutPreferenceDataStore: LayoutPreferenceDataStore,
    private val watchProgressRepository: WatchProgressRepository,
    private val watchedSeriesStateHolder: WatchedSeriesStateHolder,
    private val trailerService: TrailerService,
    private val trailerSettingsDataStore: TrailerSettingsDataStore,
    private val trailerPlayerPool: TrailerPlayerPool,
    private val curioPicksSource: CurioPicksSource,
    private val curioStore: CurioStore,
    private val scope: CoroutineScope
) {
    private data class PlaybackIdentity(
        val contentType: String?,
        val contentId: String?,
        val videoId: String?,
        val season: Int?,
        val episode: Int?
    )

    private data class PlaybackSnapshot(
        val identity: PlaybackIdentity,
        val contentType: String?,
        val postPlayRecommendationsEnabled: Boolean,
        val postPlayMovieThresholdPercent: Int,
        val isNextEpisodeMetadataResolved: Boolean,
        val nextEpisodeHasAired: Boolean?,
        val nextEpisodeAvailable: Boolean?,
        val nextEpisodeReleased: String?,
    val nextEpisodeSeason: Int?,
        val hasError: Boolean,
        val hasBlockingInteraction: Boolean,
        val playbackEnded: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val hasActiveAutoPlay: Boolean
    )

    private data class ResolvedCandidate(
        val recommendation: PostPlayRecommendation,
        val meta: Meta?
    )

    private data class RatingPreferences(
        val isMdbListActive: Boolean,
        val showStandardRatings: Boolean
    )

    private val _uiState = MutableStateFlow(PostPlayRecommendationUiState())
    val uiState: StateFlow<PostPlayRecommendationUiState> = _uiState.asStateFlow()

    private var recommendationJob: Job? = null
    private var recommendationSelectionJob: Job? = null
    private var recommendationPrefetchJob: Job? = null
    private var postEndCountdownJob: Job? = null
    private var afterRatingJob: Job? = null
    private var returnToPlayerAnimationJob: Job? = null
    private var recommendationCandidates = emptyList<MetaPreview>()
    private var candidateReasons = emptyList<String?>()
    private var ratingPreferences: RatingPreferences? = null
    private val candidateResolutionJobs = mutableMapOf<Int, Deferred<ResolvedCandidate?>>()
    private val recommendationDetailJobs = mutableMapOf<Int, Job>()
    private val recommendationCache = mutableMapOf<Int, PostPlayRecommendation>()
    private var recommendationLoadAttempted = false
    private var recommendationLoadTries = 0
    private var recommendationRetryJob: Job? = null
    private val postPlayTrailerPlaybackEnabled = AppFeaturePolicy.youTubeTrailerPlaybackEnabled
    private var autoPlayTrailerEnabled = postPlayTrailerPlaybackEnabled
    private var lastSnapshot: PlaybackSnapshot? = null
    private var lastPlaybackIdentity: PlaybackIdentity? = null

    init {
        scope.launch {
            combine(
                playbackController.uiState,
                playbackController.playbackTimeline,
                playerSettingsDataStore.playerSettings
            ) { playerState, timeline, playerSettings ->
                PlaybackSnapshot(
                    identity = PlaybackIdentity(
                        contentType = playerState.contentType?.trim()?.lowercase(),
                        contentId = playbackController.contentId,
                        videoId = playerState.currentVideoId,
                        season = playerState.currentSeason,
                        episode = playerState.currentEpisode
                    ),
                    contentType = playerState.contentType,
                    postPlayRecommendationsEnabled = playerSettings.postPlayRecommendationsEnabled,
                    postPlayMovieThresholdPercent = playerSettings.postPlayMovieThresholdPercent,
                    isNextEpisodeMetadataResolved = playerState.isNextEpisodeMetadataResolved,
                    nextEpisodeHasAired = playerState.nextEpisode?.hasAired,
                    nextEpisodeAvailable = playerState.nextEpisode?.available,
                    nextEpisodeReleased = playerState.nextEpisode?.released,
                    nextEpisodeSeason = playerState.nextEpisode?.season,
                    hasError = !playerState.error.isNullOrBlank(),
                    hasBlockingInteraction = playerState.blocksPostPlayRecommendation(),
                    playbackEnded = playerState.playbackEnded,
                    positionMs = timeline.currentPosition,
                    durationMs = timeline.duration,
                    hasActiveAutoPlay = playerState.postPlayMode is PostPlayMode.AutoPlay &&
                        playerState.nextEpisode?.hasAired == true
                )
            }
                .distinctUntilChanged()
                .collect { snapshot ->
                    if (lastPlaybackIdentity?.let { it != snapshot.identity } == true) {
                        clearRecommendationState()
                    }
                    lastPlaybackIdentity = snapshot.identity
                    lastSnapshot = snapshot
                    evaluate(snapshot)
                }
        }
        // The suggestions are ready before the rating is given, so "Not for me" chooses them again.
        scope.launch {
            curioStore.reactions
                .map { playingReactionKey() in it.hidden }
                .distinctUntilChanged()
                .drop(1)
                .collect { disliked ->
                    if (disliked && recommendationLoadAttempted && !_uiState.value.hasReturnedToPlayer) {
                        clearRecommendationState()
                        lastSnapshot?.let(::evaluate)
                    }
                }
        }
    }

    /** The key Curio keeps a rating of what is playing under. */
    private fun playingReactionKey(): String? {
        val id = playbackController.contentId?.takeIf { it.isNotBlank() } ?: return null
        val kind = when (resolvePostPlayContentType(playbackController.contentType)) {
            ContentType.MOVIE -> CurioKind.Movie
            ContentType.SERIES -> CurioKind.Series
            else -> return null
        }
        return CurioPromptGate.reactionKey(kind, id)
    }

    fun playTrailer() {
        startTrailer()
    }

    fun onTrailerEnded() {
        trailerPlayerPool.stop()
        _uiState.update {
            it.copy(
                countdownSeconds = null,
                isTrailerPlaying = false,
                hasAutoPlayedTrailer = true
            )
        }
    }

    /** Shows the title at [index] large, with its own details and trailer. */
    fun showRecommendation(index: Int) = selectRecommendation(index)

    fun returnToPlayer() {
        val state = _uiState.value
        val returnedState = state.returnToPlayer()
        if (returnedState == state) return
        recommendationJob?.cancel()
        recommendationJob = null
        clearRecommendationPipeline()
        postEndCountdownJob?.cancel()
        postEndCountdownJob = null
        returnToPlayerAnimationJob?.cancel()
        _uiState.value = returnedState
        returnToPlayerAnimationJob = scope.launch {
            delay(POST_PLAY_RECOMMENDATION_TRANSITION_MS.toLong())
            _uiState.update { it.copy(isVisible = false, hasReturnedToPlayer = true, countdownSeconds = null, isTrailerPlaying = false) }
            returnToPlayerAnimationJob = null
        }
    }

    fun stop() {
        clearRecommendationState()
        lastSnapshot = null
        lastPlaybackIdentity = null
    }

    private fun clearRecommendationState() {
        recommendationJob?.cancel()
        recommendationJob = null
        clearRecommendationPipeline()
        postEndCountdownJob?.cancel()
        postEndCountdownJob = null
        returnToPlayerAnimationJob?.cancel()
        returnToPlayerAnimationJob = null
        recommendationLoadAttempted = false
        recommendationLoadTries = 0
        autoPlayTrailerEnabled = postPlayTrailerPlaybackEnabled
        if (_uiState.value.isTrailerPlaying) {
            trailerPlayerPool.stop()
        }
        _uiState.value = PostPlayRecommendationUiState()
    }

    private fun clearRecommendationPipeline() {
        recommendationRetryJob?.cancel()
        recommendationRetryJob = null
        recommendationSelectionJob?.cancel()
        recommendationSelectionJob = null
        recommendationPrefetchJob?.cancel()
        recommendationPrefetchJob = null
        candidateResolutionJobs.values.forEach { it.cancel() }
        candidateResolutionJobs.clear()
        recommendationDetailJobs.values.forEach { it.cancel() }
        recommendationDetailJobs.clear()
        recommendationCandidates = emptyList()
        candidateReasons = emptyList()
        recommendationCache.clear()
        ratingPreferences = null
    }

    private fun evaluate(snapshot: PlaybackSnapshot) {
        // If the player already has an active auto-play (next episode found and queued),
        // recommendations must not appear — clear any in-flight state and bail out.
        if (snapshot.hasActiveAutoPlay) {
            if (_uiState.value.recommendation != null ||
                _uiState.value.isVisible ||
                _uiState.value.isLoadingRecommendation ||
                recommendationJob != null
            ) {
                clearRecommendationState()
            }
            return
        }

        val shouldUseRecommendation = shouldUsePostPlayRecommendation(
            contentType = snapshot.contentType,
            isNextEpisodeMetadataResolved = snapshot.isNextEpisodeMetadataResolved,
            nextEpisodeHasAired = snapshot.nextEpisodeHasAired,
            nextEpisodeAvailable = snapshot.nextEpisodeAvailable,
            nextEpisodeReleased = snapshot.nextEpisodeReleased,
            enabled = snapshot.postPlayRecommendationsEnabled,
            currentSeason = snapshot.identity.season,
            nextEpisodeSeason = snapshot.nextEpisodeSeason
        )
        if (!shouldUseRecommendation || snapshot.hasError) {
            if (_uiState.value.recommendation != null ||
                _uiState.value.isVisible ||
                _uiState.value.isLoadingRecommendation ||
                recommendationJob != null
            ) {
                clearRecommendationState()
            }
            return
        }

        if (_uiState.value.hasReturnedToPlayer) return

        val effectiveDuration = snapshot.durationMs
            .takeIf { it > 0L }
            ?: playbackController.lastKnownDuration
        if (isShortPlaceholderDuration(effectiveDuration)) return

        if (!recommendationLoadAttempted &&
            shouldPrefetchPostPlayRecommendation(
                positionMs = snapshot.positionMs,
                durationMs = effectiveDuration,
                progressThreshold = postPlayRecommendationPrefetchProgress(
                    contentType = snapshot.contentType,
                    movieThresholdPercent = snapshot.postPlayMovieThresholdPercent,
                    durationMs = effectiveDuration,
                    skipIntervals = playbackController.skipIntervals,
                    episodeThresholdMode = playbackController.nextEpisodeThresholdModeSetting,
                    episodeThresholdPercent = playbackController.nextEpisodeThresholdPercentSetting,
                    episodeThresholdMinutesBeforeEnd = playbackController.nextEpisodeThresholdMinutesBeforeEndSetting,
                    listedCreditsStartMs = playbackController.listedCreditsStartMs()
                )
            )
        ) {
            loadRecommendation()
        }

        var state = _uiState.value
        val recommendation = state.recommendation ?: return
        val shouldShow = shouldShowPostPlayRecommendation(
            contentType = snapshot.contentType,
            positionMs = snapshot.positionMs,
            durationMs = effectiveDuration,
            skipIntervals = playbackController.skipIntervals,
            movieThresholdPercent = snapshot.postPlayMovieThresholdPercent,
            episodeThresholdMode = playbackController.nextEpisodeThresholdModeSetting,
            episodeThresholdPercent = playbackController.nextEpisodeThresholdPercentSetting,
            episodeThresholdMinutesBeforeEnd = playbackController.nextEpisodeThresholdMinutesBeforeEndSetting,
            listedCreditsStartMs = playbackController.listedCreditsStartMs()
        ) || snapshot.playbackEnded

        if (!shouldShow) return
        if (!state.isVisible && snapshot.hasBlockingInteraction) return
        // The rating comes first, even when it has to wait for the controls to hide; these fade in once it is
        // answered or closes.
        if (!state.isVisible && playbackController.askForRatingAtCredits(snapshot.positionMs, beforeSuggestions = true)) {
            // Nothing moves any more once the video has ended, so look again when the card is gone.
            if (snapshot.playbackEnded && afterRatingJob?.isActive != true) afterRatingJob = scope.launch {
                playbackController.uiState.first { !it.ratingCardUp }
                lastSnapshot?.let(::evaluate)
            }
            return
        }

        if (!state.isVisible) {
            val needsPostEndCountdown = snapshot.playbackEnded &&
                recommendation.hasTrailer &&
                autoPlayTrailerEnabled
            _uiState.update {
                it.copy(
                    isVisible = true,
                    countdownSeconds = if (needsPostEndCountdown) {
                        POST_PLAY_RECOMMENDATION_TRAILER_COUNTDOWN_SECONDS
                    } else {
                        postPlayRecommendationCountdownSeconds(snapshot.positionMs, effectiveDuration)
                    }
                )
            }
            state = _uiState.value
            if (needsPostEndCountdown) {
                startPostEndCountdown()
                return
            }
        }

        if (state.isTrailerPlaying || state.hasAutoPlayedTrailer || !recommendation.hasTrailer) return
        if (!autoPlayTrailerEnabled) {
            if (state.countdownSeconds != null) {
                _uiState.update { it.copy(countdownSeconds = null) }
            }
            return
        }

        if (snapshot.playbackEnded) {
            if (state.countdownSeconds != null) {
                startTrailer()
            } else {
                startPostEndCountdown()
            }
            return
        }

        val countdown = postPlayRecommendationCountdownSeconds(snapshot.positionMs, effectiveDuration)
        if (countdown != state.countdownSeconds) {
            _uiState.update { it.copy(countdownSeconds = countdown) }
        }
    }

    private fun loadRecommendation() {
        recommendationLoadAttempted = true
        recommendationLoadTries++
        recommendationJob = scope.launch {
            _uiState.update { it.copy(isLoadingRecommendation = true) }
            val choices = try {
                loadCurrentMeta()?.let { loadCandidates(it) }.orEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            Log.i(TAG, "suggestions found: ${choices.size} (try $recommendationLoadTries)")
            val candidates = choices.map { it.title }
            if (candidates.isEmpty()) {
                _uiState.update { it.copy(isLoadingRecommendation = false) }
                recommendationJob = null
                retryLoadLater()
                return@launch
            }

            recommendationCandidates = candidates
            candidateReasons = choices.map { it.reason }
            val preferences = loadRatingPreferences()
            ratingPreferences = preferences
            // Propagate rating order to UI state.
            val mdbSettings = mdbListSettingsDataStore.settings.first()
            _uiState.update { it.copy(mdbListRatingOrder = mdbSettings.enabledRatingOrder()) }
            autoPlayTrailerEnabled = postPlayTrailerPlaybackEnabled && runCatching {
                trailerSettingsDataStore.settings.first().enabled
            }.getOrDefault(true)
            candidates.indices.forEach(::startCandidateResolution)
            val resolvedCandidate = awaitCandidateResolution(0)
            if (resolvedCandidate == null) {
                clearRecommendationPipeline()
                _uiState.update { it.copy(isLoadingRecommendation = false) }
                recommendationJob = null
                retryLoadLater()
                return@launch
            }
            val recommendation = cacheRecommendation(0, resolvedCandidate, preferences)
            _uiState.update {
                it.copy(
                    recommendation = recommendation,
                    recommendationIndex = 0,
                    recommendationCount = candidates.size,
                    isLoadingRecommendation = false,
                    isLoadingTrailer = postPlayTrailerPlaybackEnabled
                )
            }
            lastSnapshot?.let(::evaluate)
            prefetchRecommendationDetails(preferences)
            recommendationJob = null
        }
    }

    /** A slow or failed lookup gets another chance while the title is still on. */
    private fun retryLoadLater() {
        if (recommendationLoadTries >= LOAD_TRIES) return
        recommendationRetryJob?.cancel()
        recommendationRetryJob = scope.launch {
            delay(LOAD_RETRY_PAUSE_MS)
            recommendationLoadAttempted = false
            lastSnapshot?.let(::evaluate)
        }
    }

    private fun prefetchRecommendationDetails(preferences: RatingPreferences) {
        recommendationPrefetchJob?.cancel()
        recommendationPrefetchJob = scope.launch {
            recommendationCandidates.indices.forEach { index ->
                launch {
                    val resolvedCandidate = awaitCandidateResolution(index) ?: return@launch
                    cacheRecommendation(index, resolvedCandidate, preferences)
                    loadRecommendationDetails(index, resolvedCandidate, preferences)
                }
            }
        }
    }

    private fun startCandidateResolution(index: Int) {
        if (index !in recommendationCandidates.indices || candidateResolutionJobs.containsKey(index)) return
        val candidate = recommendationCandidates[index]
        candidateResolutionJobs[index] = scope.async {
            try {
                resolveCandidate(candidate)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }

    private suspend fun awaitCandidateResolution(index: Int): ResolvedCandidate? {
        startCandidateResolution(index)
        return candidateResolutionJobs[index]?.await()
    }

    private fun cacheRecommendation(
        index: Int,
        resolvedCandidate: ResolvedCandidate,
        preferences: RatingPreferences
    ): PostPlayRecommendation {
        return recommendationCache.getOrPut(index) {
            resolvedCandidate.recommendation.copy(
                showStandardRatings = preferences.showStandardRatings,
                reason = candidateReasons.getOrNull(index)
            )
        }.also { publishChoices() }
    }

    private fun publishChoices() {
        val choices = recommendationCandidates.indices.map { recommendationCache[it] }
        _uiState.update { it.copy(choices = choices) }
    }

    private fun selectRecommendation(targetIndex: Int) {
        val state = _uiState.value
        if (!state.isVisible || targetIndex !in recommendationCandidates.indices) return
        // Moving along the row quickly: only the last title moved to counts.
        recommendationSelectionJob?.cancel()
        recommendationSelectionJob = null
        if (targetIndex == state.recommendationIndex) {
            _uiState.update { it.copy(isChangingRecommendation = false) }
            return
        }

        postEndCountdownJob?.cancel()
        postEndCountdownJob = null
        if (state.isTrailerPlaying) {
            trailerPlayerPool.stop()
        }
        autoPlayTrailerEnabled = false
        _uiState.update {
            it.copy(
                isChangingRecommendation = true,
                countdownSeconds = null,
                isTrailerPlaying = false
            )
        }
        recommendationSelectionJob = scope.launch {
            val resolvedCandidate = awaitCandidateResolution(targetIndex)
            val preferences = ratingPreferences
            if (resolvedCandidate == null || preferences == null) {
                _uiState.update { it.copy(isChangingRecommendation = false) }
                return@launch
            }
            val recommendation = cacheRecommendation(targetIndex, resolvedCandidate, preferences)
            _uiState.update {
                it.copy(
                    recommendation = recommendation,
                    recommendationIndex = targetIndex,
                    isChangingRecommendation = false,
                    isLoadingTrailer = postPlayTrailerPlaybackEnabled &&
                        recommendationDetailJobs[targetIndex]?.isCompleted != true
                )
            }
            loadRecommendationDetails(targetIndex, resolvedCandidate, preferences)
        }
    }

    private fun loadRecommendationDetails(
        index: Int,
        resolvedCandidate: ResolvedCandidate,
        preferences: RatingPreferences
    ) {
        if (index !in recommendationCandidates.indices || recommendationDetailJobs.containsKey(index)) return
        val candidate = recommendationCandidates[index]
        recommendationDetailJobs[index] = scope.launch {
            _uiState.update { state ->
                if (state.recommendationIndex == index) {
                    state.copy(isLoadingTrailer = postPlayTrailerPlaybackEnabled)
                } else {
                    state
                }
            }
            val ratingsJob = launch {
                val ratings = loadRatings(
                    candidate = candidate,
                    meta = resolvedCandidate.meta,
                    enabled = preferences.isMdbListActive
                )
                updateCachedRecommendation(index) {
                    it.copy(mdbListRatings = ratings)
                }
            }

            val trailerJob = launch {
                if (!postPlayTrailerPlaybackEnabled) return@launch
                val recommendation = recommendationCache[index] ?: return@launch
                val trailerSource = try {
                    withTimeoutOrNull(15_000L) {
                        trailerService.getTrailerPlaybackSource(
                            title = recommendation.title,
                            year = recommendation.releaseInfo,
                            tmdbId = recommendation.tmdbId,
                            type = recommendation.contentType,
                            ignoreUseTrailersGate = true
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                updateCachedRecommendation(index) {
                    it.copy(
                        trailerVideoUrl = trailerSource?.videoUrl,
                        trailerAudioUrl = trailerSource?.audioUrl
                    )
                }
                _uiState.update { state ->
                    if (state.recommendationIndex == index) state.copy(isLoadingTrailer = false) else state
                }
                if (_uiState.value.recommendationIndex == index) {
                    lastSnapshot?.let(::evaluate)
                }
            }

            ratingsJob.join()
            trailerJob.join()
            _uiState.update { state ->
                if (state.recommendationIndex == index) state.copy(isLoadingTrailer = false) else state
            }
        }
    }

    private fun updateCachedRecommendation(
        index: Int,
        transform: (PostPlayRecommendation) -> PostPlayRecommendation
    ) {
        val recommendation = recommendationCache[index]?.let(transform) ?: return
        recommendationCache[index] = recommendation
        publishChoices()
        _uiState.update { state ->
            if (state.recommendationIndex == index) {
                state.copy(recommendation = recommendation)
            } else {
                state
            }
        }
    }

    private suspend fun loadRatingPreferences(): RatingPreferences {
        val settings = mdbListSettingsDataStore.settings.first()
        val isMdbListActive = mdbListRepository.isAvailable(settings)
        val visibility = layoutPreferenceDataStore.homeImdbRatingsVisibility.first()
        return RatingPreferences(
            isMdbListActive = isMdbListActive,
            showStandardRatings = visibility.showStandardDetailRatings(isMdbListActive)
        )
    }

    private suspend fun loadRatings(
        candidate: MetaPreview,
        meta: Meta?,
        enabled: Boolean
    ) = if (!enabled || meta == null) {
        null
    } else {
        try {
            mdbListRepository.getRatingsForMeta(
                meta = meta,
                fallbackItemId = candidate.id,
                fallbackItemType = candidate.apiType
            )?.ratings
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun loadCurrentMeta(): Meta? {
        val id = playbackController.contentId ?: return null
        val type = playbackController.contentType ?: return null
        if (com.nuvio.tv.livetv.ondemand.VodHomeIds.isOnDemandContentId(id)) return null
        metaRepository.getCachedMeta(type, id)?.let { return it }
        return withTimeoutOrNull(8_000L) {
            when (
                val result = metaRepository.getMetaFromAllAddons(type = type, id = id)
                    .first { it !is NetworkResult.Loading }
            ) {
                is NetworkResult.Success -> result.data
                else -> null
            }
        }
    }

    private suspend fun loadCandidates(meta: Meta): List<PostPlayChoice> {
        val tmdbContentType = resolvePostPlayContentType(
            apiType = playbackController.contentType,
            fallback = meta.type
        ) ?: return emptyList()
        val candidates = withTimeoutOrNull(10_000L) {
            val sourcePreference = traktSettingsDataStore.moreLikeThisSource.first()
            val traktAuthenticated = traktAuthDataStore.isAuthenticated.first()
            if (sourcePreference == MoreLikeThisSourcePreference.SIMKL && simklAuthRepository.state.value.isAuthenticated) {
                runCatching {
                    simklRelatedService.getRelated(
                        meta = meta,
                        fallbackItemId = playbackController.contentId,
                        fallbackItemType = playbackController.contentType
                    )
                }.getOrDefault(emptyList())
            } else if (sourcePreference == MoreLikeThisSourcePreference.TRAKT && traktAuthenticated) {
                runCatching {
                    traktRelatedService.getRelated(
                        meta = meta,
                        fallbackItemId = playbackController.contentId,
                        fallbackItemType = playbackController.contentType
                    )
                }.getOrDefault(emptyList())
            } else {
                val settings = tmdbSettingsDataStore.settings.first()
                if (!settings.enabled || !settings.useMoreLikeThis) return@withTimeoutOrNull emptyList()
                val lookupType = tmdbContentType.toApiString(playbackController.contentType)
                val tmdbId = tmdbService.ensureTmdbId(meta.id, lookupType, fallbackImdbId = meta.imdbId)
                    ?: playbackController.contentId?.let { tmdbService.ensureTmdbId(it, lookupType, fallbackImdbId = meta.imdbId) }
                    ?: return@withTimeoutOrNull emptyList()
                runCatching {
                    tmdbMetadataService.fetchMoreLikeThis(
                        tmdbId = tmdbId,
                        contentType = tmdbContentType,
                        language = settings.language
                    )
                }.getOrDefault(emptyList())
            }
        }.orEmpty()

        val hideUnreleased = layoutPreferenceDataStore.hideUnreleasedContent.first()
        val watchedIds = combine(
            watchProgressRepository.observeWatchedMovieIds(),
            watchedSeriesStateHolder.fullyWatchedSeriesIds
        ) { movieIds, seriesIds -> movieIds to seriesIds }.first()
        // Anything marked Not for me stays away.
        val curioKind = if (tmdbContentType == ContentType.MOVIE) CurioKind.Movie else CurioKind.Series
        val hidden = curioStore.reactions.value.hidden
        val currentIds = setOfNotNull(meta.id.normalizedId(), playbackController.contentId?.normalizedId())
        val filtered = candidates
            .asSequence()
            .filterNot { it.id.normalizedId() in currentIds }
            .filterNot { candidate ->
                isPostPlayCandidateWatched(
                    candidate = candidate,
                    watchedMovieIds = watchedIds.first,
                    watchedSeriesIds = watchedIds.second
                )
            }
            .filterNot { CurioPromptGate.reactionKey(curioKind, it.id) in hidden }
            .filterNot { hideUnreleased && it.isUnreleased(LocalDate.now()) }
            .distinctBy { it.apiType.normalizedId() to it.id.normalizedId() }
            .toList()
        // Titles without a wide picture go last: the first one fills the screen.
        val similar = filtered.sortedBy { it.backdropUrl.isNullOrBlank() }
        val picks = curioPicks(tmdbContentType).filterNot { pick ->
            val title = pick.toMetaPreview()
            title.id.normalizedId() in currentIds ||
                (title.name.equals(meta.name, ignoreCase = true) && title.releaseInfo == meta.releaseInfo?.take(4)) ||
                isPostPlayCandidateWatched(title, watchedIds.first, watchedIds.second)
        }
        // Not for me: offer Curio's own picks and not more of the same.
        val disliked = CurioPromptGate.reactionKey(curioKind, meta.id) in hidden || playingReactionKey() in hidden
        return choosePostPlayTitles(
            similar = if (disliked && picks.isNotEmpty()) emptyList() else similar,
            curio = picks,
            genres = if (disliked) emptyList() else meta.genres
        )
    }

    /** What Curio has saved for this profile; reading it is quick and never starts a build. */
    private suspend fun curioPicks(type: ContentType): List<CurioPick> = try {
        withTimeoutOrNull(1_000L) { curioPicksSource.picks.first { it != null } }?.ofKind(type).orEmpty()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }

    private suspend fun resolveCandidate(candidate: MetaPreview): ResolvedCandidate {
        val settings = tmdbSettingsDataStore.settings.first()
        val meta = try {
            loadCandidateMeta(candidate)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val candidateContentType = resolvePostPlayContentType(
            apiType = meta?.apiType ?: candidate.apiType,
            fallback = meta?.type ?: candidate.type
        )
        val candidateImdbId = meta?.imdbId ?: candidate.imdbId
        val tmdbId = try {
            tmdbService.ensureTmdbId(
                videoId = meta?.id ?: candidate.id,
                mediaType = meta?.apiType ?: candidate.apiType,
                fallbackImdbId = candidateImdbId
            ) ?: if (meta?.id != candidate.id) {
                tmdbService.ensureTmdbId(candidate.id, candidate.apiType, fallbackImdbId = candidateImdbId)
            } else {
                null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val enrichment = if (settings.enabled && tmdbId != null && candidateContentType != null) {
            try {
                withTimeoutOrNull(12_000L) {
                    tmdbMetadataService.fetchEnrichment(
                        tmdbId = tmdbId,
                        contentType = candidateContentType,
                        language = settings.language
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        return ResolvedCandidate(
            recommendation = resolvePostPlayRecommendation(
                candidate = candidate,
                meta = meta,
                enrichment = enrichment,
                settings = settings,
                tmdbId = tmdbId
            ),
            meta = meta
        )
    }

    private suspend fun loadCandidateMeta(candidate: MetaPreview): Meta? {
        if (com.nuvio.tv.livetv.ondemand.VodHomeIds.isOnDemandContentId(candidate.id)) return null
        metaRepository.getCachedMeta(candidate.apiType, candidate.id)?.let { return it }
        return withTimeoutOrNull(8_000L) {
            when (
                val result = metaRepository.getMetaFromAllAddons(
                    type = candidate.apiType,
                    id = candidate.id,
                    sourceAddonBaseUrl = candidate.sourceAddonBaseUrl
                ).first { it !is NetworkResult.Loading }
            ) {
                is NetworkResult.Success -> result.data
                else -> null
            }
        }
    }

    private fun startPostEndCountdown() {
        val state = _uiState.value
        if (!postPlayTrailerPlaybackEnabled ||
            postEndCountdownJob?.isActive == true ||
            state.isTrailerPlaying ||
            state.hasAutoPlayedTrailer ||
            state.recommendation?.hasTrailer != true
        ) {
            return
        }
        postEndCountdownJob = scope.launch {
            for (seconds in POST_PLAY_RECOMMENDATION_TRAILER_COUNTDOWN_SECONDS downTo 1) {
                _uiState.update { it.copy(countdownSeconds = seconds) }
                delay(1_000L)
            }
            startTrailer()
        }
    }

    private fun startTrailer() {
        val state = _uiState.value
        if (!postPlayTrailerPlaybackEnabled ||
            state.isTrailerPlaying ||
            state.recommendation?.hasTrailer != true
        ) {
            return
        }
        postEndCountdownJob?.cancel()
        postEndCountdownJob = null
        playbackController.releasePlayer()
        trailerPlayerPool.reclaim()
        _uiState.update {
            it.copy(
                isVisible = true,
                countdownSeconds = null,
                isTrailerPlaying = true,
                hasAutoPlayedTrailer = true
            )
        }
    }
}

private const val TAG = "WatchNext"
private const val LOAD_TRIES = 3
private const val LOAD_RETRY_PAUSE_MS = 5_000L

private fun String.normalizedId(): String = trim().lowercase()
