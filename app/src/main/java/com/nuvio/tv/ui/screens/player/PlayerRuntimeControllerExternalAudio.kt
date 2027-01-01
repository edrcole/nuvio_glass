// Adapted from CRaulD, Nuvio-DirectMux (GPL-3.0). Modified for Nuvio TV.
package com.nuvio.tv.ui.screens.player

import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal fun PlayerRuntimeController.hasActiveExternalAudio(): Boolean {
    if (currentAudioUrl == null) return false
    if (isUsingVlcEngine()) return false
    return ExternalAudioMergePolicy.canMerge(
        videoUrl = currentStreamUrl,
        audioUrl = currentAudioUrl,
        videoFilename = currentFilename,
        videoMimeType = currentStreamMimeType,
        videoDeclaredType = currentDeclaredType
    )
}

internal fun PlayerRuntimeController.syncExternalAudioUiState() {
    val active = hasActiveExternalAudio()
    val displayName = if (active) {
        currentAudioSourceName?.takeIf { it.isNotBlank() }
            ?: context.getString(com.nuvio.tv.R.string.audio_external_source_addon)
    } else {
        null
    }
    _uiState.update { state ->
        if (state.externalAudioActive == active && state.externalAudioSourceName == displayName) {
            state
        } else {
            state.copy(externalAudioActive = active, externalAudioSourceName = displayName)
        }
    }
}

internal fun PlayerRuntimeController.resetExternalAudioForStream(audioUrl: String?, audioHeaders: Map<String, String>?) {
    externalAudioLoadingJob?.cancel()
    externalAudioLoadingJob = null
    externalAudioProbeJob?.cancel()
    externalAudioProbeJob = null
    cancelExternalAudioSync()
    val normalized = ExternalAudioMergePolicy.normalizeAudioUrl(audioUrl)
    currentAudioUrl = normalized
    currentAudioHeaders = audioHeaders?.takeIf { it.isNotEmpty() }
    currentAudioSourceName = null
    externalAudioOriginalChosen = false
    externalAudioLanguages = emptyList()
    subtitleBeforeSoundChange = null
    ownSoundBeforeChange = null
    externalAudioDelayMs = 0
    currentExternalAudioPairKey = normalized?.let { ExternalAudioMergePolicy.pairKey(currentStreamUrl, it) }
    externalAudioVideoDurationForWarningMs = 0L
    externalAudioDurationMs = null
    externalAudioFallbackInProgress = false
    _uiState.update {
        it.copy(
            showExternalAudioPanel = false,
            externalAudioPickingKey = null,
            audioExternalNotice = null,
            audioMergeLengthWarning = null
        )
    }
    syncExternalAudioUiState()
}

internal fun PlayerRuntimeController.validateExternalAudioForCurrentStream() {
    if (currentAudioUrl == null) {
        syncExternalAudioUiState()
        return
    }
    val mergeable = ExternalAudioMergePolicy.canMerge(
        videoUrl = currentStreamUrl,
        audioUrl = currentAudioUrl,
        videoFilename = currentFilename,
        videoMimeType = currentStreamMimeType,
        videoDeclaredType = currentDeclaredType
    )
    if (!mergeable) {
        currentAudioUrl = null
        currentAudioHeaders = null
        currentAudioSourceName = null
        currentExternalAudioPairKey = null
        externalAudioDurationMs = null
        externalAudioVideoDurationForWarningMs = 0L
        _uiState.update { it.copy(audioMergeLengthWarning = null, audioExternalNotice = null) }
    } else if (currentExternalAudioPairKey == null) {
        currentExternalAudioPairKey = ExternalAudioMergePolicy.pairKey(currentStreamUrl, currentAudioUrl)
    }
    syncExternalAudioUiState()
    if (hasActiveExternalAudio() && externalAudioDurationMs == null && externalAudioProbeJob?.isActive != true) {
        scheduleExternalAudioDurationProbe()
    }
}

internal suspend fun PlayerRuntimeController.restoreExternalAudioPairDelayIfNeeded() {
    if (!hasActiveExternalAudio()) {
        externalAudioDelayMs = 0
        if (_uiState.value.externalAudioActive) syncExternalAudioUiState()
        return
    }
    val key = ExternalAudioMergePolicy.pairKey(currentStreamUrl, currentAudioUrl)
    if (key == null) {
        externalAudioDelayMs = 0
        return
    }
    currentExternalAudioPairKey = key
    val saved = runCatching { audioDelayRouteDataStore.loadPairDelayMs(key) }.getOrNull() ?: 0
    if (currentExternalAudioPairKey == key && hasActiveExternalAudio()) {
        externalAudioDelayMs = saved.coerceIn(AUDIO_DELAY_MIN_MS, AUDIO_DELAY_MAX_MS)
    }
}

internal fun PlayerRuntimeController.persistExternalAudioPairDelay() {
    if (!hasActiveExternalAudio()) return
    val key = currentExternalAudioPairKey
        ?: ExternalAudioMergePolicy.pairKey(currentStreamUrl, currentAudioUrl)
        ?: return
    currentExternalAudioPairKey = key
    val delayMs = externalAudioDelayMs
    scope.launch {
        runCatching { audioDelayRouteDataStore.savePairDelayMs(key, delayMs) }
    }
}

internal fun PlayerRuntimeController.showPlayerTransientNotice(message: String) {
    _uiState.update {
        it.copy(showAspectRatioIndicator = true, aspectRatioIndicatorText = message)
    }
    hideAspectRatioIndicatorJob?.cancel()
    hideAspectRatioIndicatorJob = scope.launch {
        delay(2600)
        _uiState.update { it.copy(showAspectRatioIndicator = false) }
    }
}

internal fun PlayerRuntimeController.showExternalAudioPanel() {
    _uiState.update {
        it.copy(
            showExternalAudioPanel = true,
            showAudioOverlay = false,
            audioExternalNotice = null,
            externalAudioFailedKey = null,
            showSourcesPanel = false,
            showSubtitleOverlay = false,
            showSubtitleStylePanel = false,
            showMoreDialog = false,
            showControls = true
        )
    }
    if (_uiState.value.sourceAllStreams.isEmpty() && !_uiState.value.isLoadingSourceStreams) {
        loadSourceStreams(forceRefresh = false)
    }
}

internal fun PlayerRuntimeController.dismissExternalAudioPanel() {
    // Back to the audio menu it was opened from.
    _uiState.update { it.copy(showExternalAudioPanel = false, showAudioOverlay = true) }
}

/** Whether the video on screen can be played with the sound of another source. */
internal fun PlayerRuntimeController.canChooseExternalAudio(): Boolean =
    !isUsingVlcEngine() && oneTubeVideoId() == null && !contentType.equals("tv", ignoreCase = true) &&
        _uiState.value.serverAudioTracks.isEmpty() &&
        ExternalAudioMergePolicy.canMerge(
            videoUrl = currentStreamUrl,
            audioUrl = "https://sound.invalid/a.mkv",
            videoFilename = currentFilename,
            videoMimeType = currentStreamMimeType,
            videoDeclaredType = currentDeclaredType
        )

/** The separate sound is the one being heard, so its own delay applies. */
internal fun PlayerRuntimeController.isExternalAudioHeard(): Boolean =
    hasActiveExternalAudio() && !externalAudioOriginalChosen

private fun PlayerRuntimeController.externalAudioPickFailed(key: String?) {
    _uiState.update { it.copy(externalAudioPickingKey = null, externalAudioFailedKey = key) }
    if (!_uiState.value.showExternalAudioPanel) {
        showPlayerTransientNotice(context.getString(com.nuvio.tv.R.string.audio_external_source_failed))
    }
}

private fun PlayerRuntimeController.setExternalAudioUnsupported(message: String = context.getString(com.nuvio.tv.R.string.audio_external_source_unsupported)) {
    _uiState.update { it.copy(audioExternalNotice = message) }
    showPlayerTransientNotice(message)
}

internal fun PlayerRuntimeController.selectExternalAudioSource(stream: com.nuvio.tv.domain.model.Stream, languages: List<String> = emptyList()) {
    externalAudioLanguages = languages
    if (isUsingVlcEngine()) {
        setExternalAudioUnsupported()
        return
    }
    if (stream.isTorrent() || stream.isUsenet() || stream.serverTarget != null || stream.youTubeIdToResolve() != null) {
        setExternalAudioUnsupported()
        return
    }
    val directUrl = stream.getStreamUrl()?.takeIf { it.isNotBlank() }
    if (directUrl != null) {
        applyExternalAudioSource(stream, directUrl, stream.behaviorHints?.proxyHeaders?.request)
        return
    }
    if (!stream.isDirectDebrid()) {
        setExternalAudioUnsupported()
        return
    }
    externalAudioLoadingJob?.cancel()
    _uiState.update {
        it.copy(
            externalAudioPickingKey = stream.stableKey(),
            externalAudioFailedKey = null,
            audioExternalNotice = null,
            showExternalAudioPanel = true,
            showAudioOverlay = false,
            showControls = true
        )
    }
    externalAudioLoadingJob = scope.launch {
        val resolved = runCatching {
            resolveDirectDebridStreamIfNeeded(stream, currentSeason, currentEpisode)
        }.getOrNull()
        externalAudioLoadingJob = null
        val url = resolved?.getStreamUrl()?.takeIf { it.isNotBlank() }
        if (resolved == null || url == null) {
            externalAudioPickFailed(stream.stableKey())
            return@launch
        }
        applyExternalAudioSource(resolved, url, resolved.behaviorHints?.proxyHeaders?.request, stream)
    }
}

private fun PlayerRuntimeController.applyExternalAudioSource(
    stream: com.nuvio.tv.domain.model.Stream,
    audioUrl: String?,
    audioHeaders: Map<String, String>?,
    /** The link as it stands in the list, before it was resolved. */
    listed: com.nuvio.tv.domain.model.Stream = stream
) {
    val normalized = ExternalAudioMergePolicy.normalizeAudioUrl(audioUrl)
    if (normalized == null || !ExternalAudioMergePolicy.canMerge(
            videoUrl = currentStreamUrl,
            audioUrl = normalized,
            videoFilename = currentFilename,
            videoMimeType = currentStreamMimeType,
            videoDeclaredType = currentDeclaredType
        )
    ) {
        externalAudioPickFailed(listed.stableKey())
        return
    }
    if (currentAudioUrl == normalized) {
        _uiState.update {
            it.copy(
                showExternalAudioPanel = false,
                showAudioOverlay = true,
                showSourcesPanel = false,
                externalAudioPickingKey = null,
                audioExternalNotice = null
            )
        }
        syncExternalAudioUiState()
        externalAudioOriginalChosen = false
        selectExternalAudioTrackIfNeeded(_uiState.value.audioTracks)
        applyEffectiveAudioDelay()
        return
    }
    val player = _exoPlayer
    val inPlace = player != null && canChangeSoundInPlace(player)
    if (inPlace) {
        // Tried first while the video goes on: a link that doesn't answer never touches it.
        externalAudioLoadingJob?.cancel()
        _uiState.update { it.copy(externalAudioPickingKey = listed.stableKey(), externalAudioFailedKey = null, audioExternalNotice = null) }
        val videoUrl = currentStreamUrl
        externalAudioLoadingJob = scope.launch {
            val answers = withContext(Dispatchers.IO) { soundLinkAnswers(normalized, audioHeaders) }
            externalAudioLoadingJob = null
            if (currentStreamUrl != videoUrl) return@launch
            if (answers) startExternalAudio(listed, normalized, audioHeaders) else externalAudioPickFailed(listed.stableKey())
        }
    } else startExternalAudio(listed, normalized, audioHeaders)
}

/** The same player can go on with other sound. Not with tunneled playback, which ties picture and sound together, nor after an error. */
private fun PlayerRuntimeController.canChangeSoundInPlace(player: androidx.media3.common.Player): Boolean =
    !isUsingMpvEngine() && !isUsingVlcEngine() && !isTunnelingActiveForCurrentPlayback && hasRenderedFirstFrame &&
        mediaSourceFactory.stalkerMediaPolicy == null &&
        (player.playbackState == androidx.media3.common.Player.STATE_READY || player.playbackState == androidx.media3.common.Player.STATE_BUFFERING)

private fun PlayerRuntimeController.soundLinkAnswers(url: String, audioHeaders: Map<String, String>?): Boolean {
    val headers = PlayerMediaSourceFactory.sanitizeHeaders(
        ExternalAudioMergePolicy.effectiveAudioHeaders(currentStreamUrl, url, currentHeaders, audioHeaders)
    )
    val source = PlayerPlaybackNetworking.createDataSourceFactory(context, headers).createDataSource()
    return try {
        source.open(androidx.media3.datasource.DataSpec.Builder().setUri(url).setLength(1024).build())
        source.read(ByteArray(1024), 0, 1024) > 0
    } catch (error: Exception) {
        // Never the message: it can hold the link.
        android.util.Log.w(PlayerRuntimeController.TAG, "External audio link did not open: ${error.javaClass.simpleName}")
        soundTrail.note("audio_separate link: ${error.javaClass.simpleName}")
        false
    } finally {
        runCatching { source.close() }
    }
}

/** Goes on from the same moment with the sound in [currentAudioUrl], or the video's own when there is none, without closing the player. */
private fun PlayerRuntimeController.changeSoundInPlace(player: androidx.media3.exoplayer.ExoPlayer) {
    val positionMs = player.currentPosition
    val play = player.playWhenReady
    val state = _uiState.value
    subtitleBeforeSoundChange = state.selectedSubtitleTrackIndex.takeIf { it >= 0 && state.selectedAddonSubtitle == null }
    val attached = (state.addonSubtitles + listOfNotNull(state.selectedAddonSubtitle))
        .distinctBy { addonSubtitleKey(it) }.filter { addonSubtitleKey(it) in attachedAddonSubtitleKeys }
    cancelStallWatchdog()
    player.setMediaSource(
        mediaSourceFactory.createMediaSource(
            context = context,
            url = currentStreamUrl,
            headers = currentHeaders,
            subtitleConfigurations = attached.map(::toSubtitleConfiguration),
            subtitleRoutes = subtitleRoutes(attached),
            filename = currentFilename,
            responseHeaders = currentStreamResponseHeaders,
            mimeTypeOverride = currentStreamMimeType,
            mediaMetadata = buildMediaSessionMetadata(),
            cacheKey = currentStreamCacheKey,
            clearKeys = currentClearKeys,
            audioUrl = currentAudioUrl,
            audioHeaders = currentAudioHeaders
        ),
        positionMs
    )
    player.prepare()
    player.playWhenReady = play
    scope.launch {
        restoreExternalAudioPairDelayIfNeeded()
        applyEffectiveAudioDelay()
    }
}

private fun PlayerRuntimeController.startExternalAudio(
    listed: com.nuvio.tv.domain.model.Stream,
    normalized: String,
    audioHeaders: Map<String, String>?
) {
    val state = _uiState.value
    if (currentAudioUrl == null) {
        ownSoundBeforeChange = state.selectedAudioTrackIndex.takeIf { state.audioTracks.getOrNull(it)?.isExternalAudio == false }
    }
    val positionMs = currentPlaybackPositionMs()?.takeIf { it > 0L } ?: 0L
    val wasPaused = userPausedManually
    val videoDurationMs = currentPlaybackDurationMs()?.takeIf { it > 0L } ?: 0L
    currentAudioUrl = normalized
    currentAudioHeaders = PlayerMediaSourceFactory.sanitizeHeaders(audioHeaders)
        .takeIf { it.isNotEmpty() }
    currentAudioSourceName = AudioSourceChoices.of(listOf(listed), currentStreamUrl, emptyList()).list.firstOrNull()?.detail
        ?: listed.addonName
    externalAudioPickedOn = _exoPlayer
    externalAudioPickedAtMs = android.os.SystemClock.elapsedRealtime()
    cancelExternalAudioSync()
    // What was remembered from before would go back to the old language as soon as the new sound is there.
    persistedTrackPreference = persistedTrackPreference?.copy(audio = null)
    externalAudioOriginalChosen = false
    externalAudioDelayMs = 0
    currentExternalAudioPairKey = ExternalAudioMergePolicy.pairKey(currentStreamUrl, normalized)
    externalAudioVideoDurationForWarningMs = videoDurationMs
    externalAudioDurationMs = null
    externalAudioFallbackInProgress = false
    _uiState.update {
        it.copy(
            externalAudioPickingKey = listed.stableKey(),
            externalAudioFailedKey = null,
            audioExternalNotice = null,
            audioMergeLengthWarning = null,
            showControls = true
        )
    }
    syncExternalAudioUiState()
    scheduleExternalAudioDurationProbe()
    val player = _exoPlayer
    if (player != null && canChangeSoundInPlace(player)) {
        // The tracks that come next are the new sound's, though the player is the same one.
        externalAudioPickedOn = null
        changeSoundInPlace(player)
    } else {
        scheduleDeferredPlayerReinitialize(fromPositionMs = positionMs, startPaused = wasPaused)
    }
}

internal fun PlayerRuntimeController.fallbackFromExternalAudioFailure(resumePositionMs: Long) {
    if (externalAudioFallbackInProgress) return
    externalAudioFallbackInProgress = true
    val positionMs = resumePositionMs.takeIf { it > 0L }
        ?: currentPlaybackPositionMs()?.takeIf { it > 0L }
        ?: 0L
    val wasPaused = userPausedManually
    // Still on the list: the row itself says it didn't work, and another can be picked.
    val picking = _uiState.value.externalAudioPickingKey
    val listOpen = picking != null && _uiState.value.showExternalAudioPanel
    externalAudioLoadingJob?.cancel()
    externalAudioLoadingJob = null
    externalAudioProbeJob?.cancel()
    externalAudioProbeJob = null
    cancelExternalAudioSync()
    currentAudioUrl = null
    currentAudioHeaders = null
    currentAudioSourceName = null
    externalAudioOriginalChosen = false
    externalAudioLanguages = emptyList()
    externalAudioDelayMs = 0
    currentExternalAudioPairKey = null
    externalAudioVideoDurationForWarningMs = 0L
    externalAudioDurationMs = null
    _uiState.update {
        it.copy(
            externalAudioActive = false,
            externalAudioSourceName = null,
            showExternalAudioPanel = listOpen,
            externalAudioPickingKey = null,
            externalAudioFailedKey = picking,
            audioMergeLengthWarning = null,
            audioExternalNotice = if (listOpen) null else context.getString(com.nuvio.tv.R.string.audio_external_source_failed)
        )
    }
    if (!listOpen) showPlayerTransientNotice(context.getString(com.nuvio.tv.R.string.audio_external_source_failed))
    applyEffectiveAudioDelay()
    val player = _exoPlayer
    if (player != null && canChangeSoundInPlace(player)) {
        externalAudioFallbackInProgress = false
        changeSoundInPlace(player)
        return
    }
    errorRetryJob?.cancel()
    errorRetryJob = scope.launch {
        releasePlayer(flushPlaybackState = false)
        if (positionMs > 0L) {
            _uiState.update { it.copy(pendingSeekPosition = positionMs) }
        }
        externalAudioFallbackInProgress = false
        reinitializeCurrentStream(startPaused = wasPaused)
    }
}

internal fun PlayerRuntimeController.scheduleExternalAudioDurationProbe() {
    if (!hasActiveExternalAudio()) return
    val audioUrl = currentAudioUrl ?: return
    val headers = currentAudioHeaders.orEmpty()
    val pairKey = currentExternalAudioPairKey
        ?: ExternalAudioMergePolicy.pairKey(currentStreamUrl, audioUrl)
        ?: return
    externalAudioProbeJob?.cancel()
    externalAudioProbeJob = scope.launch {
        val durationMs = withTimeoutOrNull(10_000L) {
            withContext(Dispatchers.IO) {
                probeMediaDurationMs(audioUrl, headers)
            }
        }
        if (currentAudioUrl == audioUrl && currentExternalAudioPairKey == pairKey) {
            externalAudioDurationMs = durationMs
            refreshExternalAudioLengthWarning()
        }
    }
}

private fun probeMediaDurationMs(url: String, headers: Map<String, String>): Long? {
    val retriever = MediaMetadataRetriever()
    return try {
        if (headers.isEmpty()) {
            retriever.setDataSource(url)
        } else {
            retriever.setDataSource(url, headers)
        }
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull()
            ?.takeIf { it > 0L }
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

internal fun PlayerRuntimeController.refreshExternalAudioLengthWarning(videoDurationMs: Long? = null) {
    val audioDurationMs = externalAudioDurationMs
    val videoDuration = videoDurationMs?.takeIf { it > 0L }
        ?: externalAudioVideoDurationForWarningMs.takeIf { it > 0L }
        ?: currentPlaybackDurationMs()?.takeIf { it > 0L }
    if (videoDuration != null) externalAudioVideoDurationForWarningMs = videoDuration
    val warning = ExternalAudioMergePolicy.lengthWarning(videoDuration, audioDurationMs)
    val text = warning?.let {
        val difference = ExternalAudioMergePolicy.formatLengthDifference(it.differenceMs)
        context.getString(
            if (it.audioShorter) {
                com.nuvio.tv.R.string.audio_merge_length_warning_shorter
            } else {
                com.nuvio.tv.R.string.audio_merge_length_warning_longer
            },
            difference
        )
    }
    _uiState.update { state ->
        if (state.audioMergeLengthWarning == text) state else state.copy(audioMergeLengthWarning = text)
    }
}

/** After the sound was changed in place: the subtitle that was on, and on the way back the video's own track that was on. */
private fun PlayerRuntimeController.restoreTracksAfterSoundChange(audioTracks: List<TrackInfo>) {
    if (audioTracks.isEmpty()) return
    subtitleBeforeSoundChange?.let { index ->
        subtitleBeforeSoundChange = null
        if (index in _uiState.value.subtitleTracks.indices) selectSubtitleTrack(index)
    }
    if (currentAudioUrl != null) return
    ownSoundBeforeChange?.let { index ->
        ownSoundBeforeChange = null
        if (index in audioTracks.indices && _uiState.value.selectedAudioTrackIndex != index) selectAudioTrack(index)
    }
}

internal fun PlayerRuntimeController.selectExternalAudioTrackIfNeeded(audioTracks: List<TrackInfo>) {
    restoreTracksAfterSoundChange(audioTracks)
    if (!hasActiveExternalAudio() || externalAudioOriginalChosen) return
    val externalTracks = audioTracks.filter { it.isExternalAudio }
    val picking = _uiState.value.externalAudioPickingKey != null
    if (externalTracks.isEmpty()) {
        // The new player is up and the picked source brought no sound along.
        val player = _exoPlayer
        if (picking && player != null && player !== externalAudioPickedOn && audioTracks.isNotEmpty() && !isUsingMpvEngine()) {
            fallbackFromExternalAudioFailure(currentPlaybackPositionMs() ?: 0L)
        }
        return
    }
    if (picking && (isUsingMpvEngine() || _exoPlayer !== externalAudioPickedOn)) {
        externalAudioPickedOn = null
        _uiState.update {
            // Closed meanwhile: the sound changes, the menu stays closed.
            it.copy(externalAudioPickingKey = null, showAudioOverlay = it.showExternalAudioPanel || it.showAudioOverlay, showExternalAudioPanel = false)
        }
    }
    val state = _uiState.value
    val picked = externalAudioLanguages
    externalAudioLanguages = emptyList()
    val current = audioTracks.getOrNull(state.selectedAudioTrackIndex)?.takeIf { it.isExternalAudio }
    if (picked.isEmpty() && current != null) return
    val selectedLanguage = audioTracks.getOrNull(state.selectedAudioTrackIndex)?.language?.takeIf { it.isNotBlank() }
    val target = AudioSourceChoices.trackFor(externalTracks, picked, selectedLanguage) ?: return
    AudioSourceChoices.missing(externalTracks, picked)?.let { missing ->
        val languages = missing.languages.joinToString(", ")
        val notice = if (missing.has.isEmpty()) context.getString(com.nuvio.tv.R.string.audio_external_source_unnamed, languages)
            else context.getString(com.nuvio.tv.R.string.audio_external_source_not_in_it, languages, missing.has.joinToString(", "))
        _uiState.update { it.copy(audioExternalNotice = notice) }
    }
    if (target.index == current?.index) return
    selectAudioTrack(target.index)
    _uiState.update { current ->
        current.copy(
            audioTracks = audioTracks.map { track ->
                when {
                    track.index == target.index -> track.copy(isSelected = true)
                    track.isSelected -> track.copy(isSelected = false)
                    else -> track
                }
            },
            selectedAudioTrackIndex = target.index
        )
    }
}
