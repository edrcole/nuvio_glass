package com.nuvio.tv.ui.screens.player

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Effect
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import com.nuvio.tv.core.player.AnimeShaderSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val HDR_NAME = Regex("""(?i)\b(hdr|hdr10\+?|dv|dolby\s*vision)\b""")

/** Whether the release name or description says HDR or Dolby Vision. */
internal fun PlayerRuntimeController.streamNameSaysHdr(): Boolean = HDR_NAME.containsMatchIn(
    buildString {
        currentFilename?.let { appendLine(it) }
        streamName?.let { appendLine(it) }
        currentStreamDescription?.let { appendLine(it) }
        append(title)
    }
)

/** Whether the title playing is anime. May wait up to 3 seconds for its details to load. */
internal suspend fun PlayerRuntimeController.isAnimePlayback(): Boolean {
    if (AnimeShaderPolicy.isAnimeId(currentVideoId) || AnimeShaderPolicy.isAnimeId(contentId)) return true
    metaFetchJob?.let { job -> withTimeoutOrNull(3000L) { job.join() } }
    return AnimeShaderPolicy.isAnimeMeta(metaGenres, metaCountry)
}

private fun PlayerRuntimeController.chosenAnimeShaders() = AnimeShaderConfig(
    upscale = mpvAnimeUpscalerEnabledSetting,
    sharpen = mpvAnimeSharpenLevelSetting.takeIf { mpvAnimeLineSharpenEnabledSetting }
)

/** Whether Anime4K is switched on and this device's GPU can run it. */
internal suspend fun PlayerRuntimeController.animeShadersAvailable(): Boolean =
    !chosenAnimeShaders().isOff &&
        withContext(Dispatchers.IO) { AnimeShaderSupport.probe().level } != AnimeShaderSupport.Level.UNSUPPORTED

/**
 * The Anime4K effects for the player being built, or an empty list. With an empty list the player is left exactly
 * as it was: no effects and no extra GPU work.
 */
internal suspend fun PlayerRuntimeController.prepareAnimeShaderEffects(): List<Effect> {
    activeAnimeShaders = AnimeShaderConfig.OFF
    animeShaderSlowDetector.reset()
    val chosen = chosenAnimeShaders()
    if (!chosen.isOff && reducedAnimeShaders == null) {
        // Too slow in an earlier video: starts with what worked, instead of the same stutter again.
        reducedAnimeShaders = withContext(Dispatchers.IO) {
            AnimeShaderSpeed.load(context)
            AnimeShaderSpeed.learned(context, chosen)
        }
    }
    // Nothing is claimed until the GPU reports what it runs. Shaders dropped for being too slow stay named as off.
    val droppedForSpeed = !chosen.isOff && reducedAnimeShaders?.isOff == true
    _uiState.update {
        it.copy(animeShaders = if (droppedForSpeed && it.animeShaders != null) AnimeShaderStatus.TURNED_OFF else null)
    }
    if (animeShadersSkippedStreamUrl != currentStreamUrl) animeShadersSkippedStreamUrl = null
    if (animeShadersSkippedStreamUrl != null || contentType.equals("youtube", ignoreCase = true)) return emptyList()
    val config = reducedAnimeShaders ?: chosen
    if (config.isOff || !animeShadersAvailable() || streamNameSaysHdr() || !isAnimePlayback()) return emptyList()
    val lowered = reducedAnimeShaders != null
    val effects = AnimeShaderFiles.exoVideoEffects(context, config) { upscaled ->
        if (activeAnimeShaders === config) {
            _uiState.update { it.copy(animeShaders = AnimeShaderStatus.of(config, upscaled, lowered)) }
        }
    }
    if (effects.isNotEmpty()) {
        activeAnimeShaders = config
        Log.i(PlayerRuntimeController.TAG, "ANIME4K: on upscale=${config.upscale} sharpen=${config.sharpen}")
    }
    return effects
}

/** Takes the shaders off a stream they don't suit, now that its real format is known. */
internal fun PlayerRuntimeController.onVideoInputFormatForAnimeShaders(format: Format, positionMs: Long) {
    if (activeAnimeShaders.isOff) return
    if (AnimeShaderPolicy.suitsVideo(format.width, format.height, format.isHdrVideoFormat())) return
    Log.i(PlayerRuntimeController.TAG, "ANIME4K: off for this stream, ${format.width}x${format.height}")
    activeAnimeShaders = AnimeShaderConfig.OFF
    animeShadersSkippedStreamUrl = currentStreamUrl
    _uiState.update { it.copy(animeShaders = null) }
    scheduleDeferredPlayerReinitialize(fromPositionMs = positionMs)
}

/** Lightens the shaders, then drops them, when the GPU can't keep up. Remembered until the setting is changed. */
internal fun PlayerRuntimeController.onDroppedFramesForAnimeShaders(
    droppedFrames: Int,
    elapsedMs: Long,
    positionMs: Long
) {
    if (activeAnimeShaders.isOff) return
    val measured = AnimeShaderSpeed.state.value.results
    fun tooSlow(config: AnimeShaderConfig) = measured?.verdict(config) == AnimeShaderVerdict.SLOW
    if (!animeShaderSlowDetector.onDroppedFrames(
            droppedFrames, elapsedMs, SystemClock.elapsedRealtime(), expectedSlow = tooSlow(activeAnimeShaders)
        )
    ) return
    val lighter = activeAnimeShaders.stepDown(::tooSlow)
    AnimeShaderSpeed.learn(context, chosenAnimeShaders(), lighter)
    reduceAnimeShaders(lighter, "dropped $droppedFrames frames in $elapsedMs ms", positionMs)
}

/** True when [error] came from the shaders and not the stream: the same stream carries on without them. */
internal fun PlayerRuntimeController.recoverFromAnimeShaderError(error: PlaybackException, positionMs: Long): Boolean {
    if (activeAnimeShaders.isOff) return false
    if (error.errorCode != PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED &&
        error.errorCode != PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED
    ) return false
    reduceAnimeShaders(AnimeShaderConfig.OFF, error.errorCodeName, positionMs)
    return true
}

private fun PlayerRuntimeController.reduceAnimeShaders(config: AnimeShaderConfig, reason: String, positionMs: Long) {
    Log.w(
        PlayerRuntimeController.TAG,
        "ANIME4K: $activeAnimeShaders -> $config, $reason"
    )
    reducedAnimeShaders = config
    activeAnimeShaders = AnimeShaderConfig.OFF
    scheduleDeferredPlayerReinitialize(fromPositionMs = positionMs)
}
