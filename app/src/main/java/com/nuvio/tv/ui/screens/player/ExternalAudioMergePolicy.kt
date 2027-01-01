// Adapted from CRaulD, Nuvio-DirectMux (GPL-3.0). Modified for Nuvio TV.
package com.nuvio.tv.ui.screens.player

import java.io.IOException
import java.net.URI
import java.security.MessageDigest

internal const val EXTERNAL_AUDIO_TRACK_ID_PREFIX = "nuvio-ext-audio:"

/** Raised when the separate audio source fails, so playback can return to the video's own audio. */
internal class ExternalAudioException : IOException("External audio source failed")

internal object ExternalAudioMergePolicy {
    private const val LENGTH_DIFFERENCE_THRESHOLD_MS = 5_000L
    private val ADAPTIVE_URL = Regex(
        """(?i)(\.m3u8?|\.mpd|\.isml?|\.f4m)([?#]|$)|/(hls|dash|manifest)/"""
    )
    private val ADAPTIVE_FILENAME = Regex("""(?i)\.(m3u8?|mpd|isml?|f4m)$""")

    data class LengthWarning(val audioShorter: Boolean, val differenceMs: Long)

    fun normalizeAudioUrl(raw: String?): String? =
        raw?.trim()?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }

    /** Ordinary progressive video files only: HLS, DASH, Blu-ray folders, local and live sources stay out. */
    fun canMerge(
        videoUrl: String?,
        audioUrl: String?,
        videoFilename: String? = null,
        videoMimeType: String? = null,
        videoDeclaredType: String? = null
    ): Boolean {
        val video = normalizeAudioUrl(videoUrl) ?: return false
        val audio = normalizeAudioUrl(audioUrl) ?: return false
        if (video == audio) return false
        if (isAdaptive(video, videoDeclaredType, videoMimeType)) return false
        if (isAdaptive(audio, null, null)) return false
        if (videoFilename?.let(ADAPTIVE_FILENAME::containsMatchIn) == true) return false
        val videoPath = safeUri(video)?.path.orEmpty()
        if (videoPath.endsWith("/", ignoreCase = true)) return false
        return true
    }

    private fun isAdaptive(url: String, declaredType: String?, mimeType: String?): Boolean {
        if (url.contains("/bdmv/", ignoreCase = true)) return true
        if (ADAPTIVE_URL.containsMatchIn(url)) return true
        val type = declaredType?.lowercase().orEmpty()
        val mime = mimeType?.lowercase().orEmpty()
        if (type.contains("m3u8") || type.contains("hls") || type.contains("dash") || type.contains("mpd") || type.contains("ism")) return true
        return mime.contains("mpegurl") || mime.contains("dash") || mime.contains("mpd") || mime.contains("smoothstreaming")
    }

    /**
     * Explicit audio headers are used as given. Without them, the video's headers are only sent when both
     * links share a host; a different host never receives the video's credentials.
     */
    fun effectiveAudioHeaders(
        videoUrl: String?,
        audioUrl: String?,
        videoHeaders: Map<String, String>?,
        audioHeaders: Map<String, String>?
    ): Map<String, String> {
        val explicit = cleanHeaders(audioHeaders)
        if (explicit.isNotEmpty()) return explicit
        if (!sameHost(videoUrl, audioUrl)) return emptyMap()
        return cleanHeaders(videoHeaders)
    }

    private fun cleanHeaders(headers: Map<String, String>?): Map<String, String> {
        if (headers.isNullOrEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        headers.forEach { (rawKey, rawValue) ->
            val key = rawKey.trim()
            val value = rawValue.trim()
            if (key.isEmpty() || value.isEmpty()) return@forEach
            if (key.equals("Range", ignoreCase = true)) return@forEach
            out[key] = value
        }
        return out
    }

    private fun sameHost(first: String?, second: String?): Boolean {
        val firstHost = safeUri(first)?.host?.lowercase() ?: return false
        val secondHost = safeUri(second)?.host?.lowercase() ?: return false
        return firstHost.isNotEmpty() && firstHost == secondHost
    }

    private fun safeUri(value: String?): URI? = runCatching { URI(value) }.getOrNull()

    /** Stable, URL-free storage key for the delay of one video and audio source pair. */
    fun pairKey(videoUrl: String?, audioUrl: String?): String? {
        val video = videoUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val audio = audioUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$video\n$audio".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun lengthWarning(videoDurationMs: Long?, audioDurationMs: Long?): LengthWarning? {
        if (videoDurationMs == null || audioDurationMs == null) return null
        if (videoDurationMs <= 0L || audioDurationMs <= 0L) return null
        val difference = videoDurationMs - audioDurationMs
        if (kotlin.math.abs(difference) < LENGTH_DIFFERENCE_THRESHOLD_MS) return null
        return LengthWarning(audioShorter = difference > 0L, differenceMs = kotlin.math.abs(difference))
    }

    fun formatLengthDifference(differenceMs: Long): String {
        val totalSeconds = (differenceMs.coerceAtLeast(0L) + 500L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    /** This long after a source was picked, any failure is put down to it: the video played fine before. */
    private const val NEW_SOUND_MS = 30_000L

    /**
     * Whether the video should go on with its own sound after an error. Not every failure of the second
     * source says so itself: its sound may not decode, or the two together may be too much for the device.
     * Later on, a lost connection has the usual retries, which keep the chosen sound.
     */
    fun returnsToOwnAudio(error: Throwable?, errorCode: Int, sincePickedMs: Long): Boolean =
        isExternalAudioFailure(error) || sincePickedMs < NEW_SOUND_MS || errorCode !in 2000..2999

    fun isExternalAudioFailure(error: Throwable?): Boolean {
        var cause: Throwable? = error
        var depth = 0
        while (cause != null && depth < 12) {
            if (cause is ExternalAudioException) return true
            if (cause.cause === cause) break
            cause = cause.cause
            depth++
        }
        return false
    }
}
