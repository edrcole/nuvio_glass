package com.nuvio.tv.ui.screens.player

import androidx.media3.exoplayer.SeekParameters
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun shouldReadMpvChapters(
    fromRequestedMedia: Boolean,
    chaptersStreamUrl: String?,
    currentStreamUrl: String,
    hasSkipDetectionChapters: Boolean,
    showChapters: Boolean,
    hasUiChapters: Boolean
): Boolean {
    if (!fromRequestedMedia) return false
    if (chaptersStreamUrl == currentStreamUrl &&
        hasSkipDetectionChapters &&
        (!showChapters || hasUiChapters)
    ) {
        return false
    }
    return true
}

/**
 * mpv lists the chapters itself; they come with the file, so once read for a stream they are kept.
 * They always feed skip intro, and reach the UI only while the chapters setting is on, the same as
 * on ExoPlayer. Observed via `chapter-list` (and marked stale on first frame) and guarded by
 * [NuvioMpvSurfaceView.isPositionFromRequestedMedia] so an outgoing episode's chapters are never
 * stamped onto the next episode during an in-place `loadfile replace`.
 */
internal fun PlayerRuntimeController.refreshMpvChapters(view: NuvioMpvSurfaceView) {
    val fromRequestedMedia = view.isPositionFromRequestedMedia()
    val showChapters = _uiState.value.chaptersEnabled
    if (!shouldReadMpvChapters(
            fromRequestedMedia = fromRequestedMedia,
            chaptersStreamUrl = mpvChaptersStreamUrl,
            currentStreamUrl = currentStreamUrl,
            hasSkipDetectionChapters = skipDetectionChapters.isNotEmpty(),
            showChapters = showChapters,
            hasUiChapters = _uiState.value.chapters.isNotEmpty()
        )
    ) {
        if (fromRequestedMedia) {
            mpvChapterRefreshGate.onRefreshStarted()
        }
        return
    }
    mpvChapterRefreshGate.onRefreshStarted()
    val chapters = PlayerChapters.normalize(view.readChapters())
    if (chapters.isEmpty()) return
    mpvChaptersStreamUrl = currentStreamUrl
    if (showChapters) _uiState.update { it.copy(chapters = chapters) }
    onChaptersLoaded(chapters)
}

/**
 * Exact on both engines: a keyframe seek can land before the chapter start, and "next" would then
 * keep returning to the same chapter. On mpv, setting the position seeks to a keyframe when the
 * file was loaded with `hr-seek=no` (the Hi10P software fallback), so chapters ask for an exact seek.
 */
internal fun PlayerRuntimeController.seekToChapter(startMs: Long) {
    if (_playbackTimeline.value.isLive) return
    pendingPreviewSeekPosition = null
    clearSeekThumb()
    seekPlaybackTo(startMs, SeekParameters.EXACT, exact = true)
    updatePlaybackTimeline(currentPosition = startMs)
    scheduleProgressSyncAfterSeek()
    if (_uiState.value.showControls) {
        showControlsTemporarily()
    } else {
        showSeekOverlayTemporarily()
    }
}

internal fun PlayerRuntimeController.showChaptersPanel() {
    if (_uiState.value.chapters.isEmpty()) return
    hideControlsJob?.cancel()
    _uiState.update {
        it.copy(
            showChaptersPanel = true,
            showControls = true,
            showAudioOverlay = false,
            showSubtitleOverlay = false,
            showSubtitleStylePanel = false,
            showSubtitleTimingDialog = false,
            showSpeedDialog = false,
            showMoreDialog = false
        )
    }
}

internal fun PlayerRuntimeController.dismissChaptersPanel() {
    _uiState.update { it.copy(showChaptersPanel = false) }
    scheduleHideControls()
}

/**
 * ExoPlayer does not read Matroska chapters, so they are read from the file once its first frame
 * is shown. Chapters are loaded for movies, or when the chapters UI or skip intro is enabled,
 * and only for Matroska streams (the loader returns empty for non-MKV).
 */
internal fun PlayerRuntimeController.loadExoChapters() {
    exoChapterLoadJob?.cancel()
    if (isUsingMpvEngine() || _playbackTimeline.value.isLive ||
        com.nuvio.tv.core.player.isStalkerPlaybackAddress(currentStreamUrl)) return
    val url = currentStreamUrl
    val headers = currentHeaders
    exoChapterLoadJob = scope.launch {
        val settings = playerSettingsDataStore.playerSettings.first()
        // A movie's chapters also say when its credits start, which times the rating and the suggestions.
        val isMovie = contentType.equals("movie", ignoreCase = true)
        if (!settings.exoChaptersEnabled && !skipIntroEnabled && !isMovie) return@launch
        // Only probe for chapters if the container is Matroska/WebM.
        // This avoids the extra HTTP request for MP4, HLS, and other formats.
        val containerMime = _exoPlayer?.videoFormat?.containerMimeType
        if (containerMime != null
            && containerMime != "video/x-matroska"
            && containerMime != "video/webm"
        ) return@launch
        val chapters = MatroskaChapterLoader.load(url, headers)
        if (chapters.isEmpty() || isUsingMpvEngine() || currentStreamUrl != url) return@launch
        if (settings.exoChaptersEnabled) {
            _uiState.update { it.copy(chapters = chapters) }
        }
        onChaptersLoaded(chapters)
    }
}

/** YouTube fork: gives the player a YouTube video's chapters, which don't come with the stream. */
internal fun PlayerRuntimeController.setExternalChapters(chapters: List<PlayerChapter>) {
    val normalized = PlayerChapters.normalize(chapters)
    if (normalized.isEmpty() || _uiState.value.chapters == normalized) return
    _uiState.update { it.copy(chapters = normalized) }
}

/** YouTube fork: repeats the video that's playing instead of ending, or goes back to ending. */
internal fun PlayerRuntimeController.setRepeatOne(enabled: Boolean) {
    repeatOneRequested = enabled
    if (_uiState.value.repeatOne != enabled) {
        _uiState.update { it.copy(repeatOne = enabled) }
    }
    _exoPlayer?.repeatMode =
        if (enabled) androidx.media3.common.Player.REPEAT_MODE_ONE
        else androidx.media3.common.Player.REPEAT_MODE_OFF
    // mpv loops by itself; VLC and any other engine are restarted from the end handler.
    mpvView?.setRepeatFile(enabled)
}

/** Live TV fork: the movie/episode repeat button in the player controls. */
internal fun PlayerRuntimeController.toggleRepeatOne() {
    setRepeatOne(!repeatOneRequested)
}

/**
 * Store raw chapters for skip detection (independent of UI list) and compute intervals
 * if duration is already known. The raw chapters are kept so they survive the UI list
 * being cleared (e.g. chapters panel off on Exo) and can be recomputed when skip intro
 * is toggled on or the duration becomes available.
 */
private fun PlayerRuntimeController.onChaptersLoaded(chapters: List<PlayerChapter>) {
    skipDetectionChapters = chapters
    skipChaptersComputedForDuration = 0L
    if (skipIntroEnabled) {
        tryComputeChapterSkipIntervals()
    }
}

/**
 * Compute chapter skip intervals if the duration is known and we haven't already done so
 * for this stream at this duration. Sets a flag to avoid re-running regexes on every tick.
 */
private fun PlayerRuntimeController.tryComputeChapterSkipIntervals(): Boolean {
    val chapters = skipDetectionChapters.takeIf { it.size >= 2 } ?: return false
    val durationMs = _playbackTimeline.value.duration.takeIf { it > 0L } ?: return false
    if (skipChaptersComputedForDuration == durationMs) return false
    skipChaptersComputedForDuration = durationMs
    chapterSkipIntervals = ChapterSkipIntervals.fromChapters(chapters, durationMs)
    recomputeMergedSkipIntervals()
    return true
}

/**
 * Called from the playback tick. Retries chapter interval computation once the duration
 * becomes known, then stops. Guarded by skipIntroEnabled.
 */
internal fun PlayerRuntimeController.recomputeChapterSkipIntervalsIfNeeded() {
    if (!skipIntroEnabled) return
    if (skipChaptersComputedForDuration > 0L) return // already computed for this stream
    tryComputeChapterSkipIntervals()
}

internal fun PlayerRuntimeController.clearChapterSkipState() {
    exoChapterLoadJob?.cancel()
    exoChapterLoadJob = null
    mpvChaptersStreamUrl = null
    skipDetectionChapters = emptyList()
    chapterSkipIntervals = emptyList()
    skipChaptersComputedForDuration = 0L
}
