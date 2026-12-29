package com.nuvio.tv.livetv.multiview

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.record.RecordingResume
import com.nuvio.tv.music.MusicChunkedDataSource
import com.nuvio.tv.ui.screens.player.PlayerPlaybackNetworking
import com.nuvio.tv.youtube.OneTubeLinkDataSource
import com.nuvio.tv.youtube.OneTubeLinkSwap
import com.nuvio.tv.youtube.YouTubeProgress
import com.nuvio.tv.youtube.YtPlayable

/**
 * OneTube videos in Multiview. A pane holds one as a channel that only names the video; its link is looked up
 * when the pane starts, so no stream link is ever kept here. The titles last as long as the app runs.
 */
internal object MultiviewOneTube {
    const val SOURCE_ID = "onetube"
    private const val PREFIX = "onetube:"
    private const val MAX_KNOWN = 60

    private val known = object : LinkedHashMap<String, LiveChannel>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LiveChannel>?) = size > MAX_KNOWN
    }

    fun keyOf(videoId: String): String = PREFIX + videoId

    fun isKey(key: String?): Boolean = key?.startsWith(PREFIX) == true

    fun videoIdOf(key: String): String = key.removePrefix(PREFIX)

    fun isVideo(channel: LiveChannel): Boolean = channel.sourceId == SOURCE_ID

    /** The video as something a pane can hold, kept so it can be found again by its key. */
    @Synchronized
    fun remember(videoId: String, title: String, author: String?, thumbnail: String?): LiveChannel {
        val key = keyOf(videoId)
        return LiveChannel(
            key = key, sourceId = SOURCE_ID, sourceName = "OneTube", name = title.ifBlank { "OneTube" },
            tvgId = null, tvgName = null, logo = thumbnail, groupId = SOURCE_ID, group = author.orEmpty(),
            number = 0, url = key,
        ).also { known[key] = it }
    }

    @Synchronized
    fun find(key: String): LiveChannel? = known[key]

    /** Where the video was left, shared with the OneTube player, so moving between the two keeps the place. */
    fun startMs(context: Context, channel: LiveChannel): Long =
        RecordingResume.load(context, contentId(channel))?.first?.coerceAtLeast(0L) ?: 0L

    fun savePlace(context: Context, channel: LiveChannel, positionMs: Long, durationMs: Long) {
        if (positionMs >= 1_000L && durationMs > 0L) RecordingResume.save(context, contentId(channel), positionMs, durationMs)
    }

    private fun contentId(channel: LiveChannel) = YouTubeProgress.ID_PREFIX + videoIdOf(channel.key)

    /** What kind of stream [url] is: this app's own manifest, one of YouTube's, or a plain file (null). */
    fun mimeOf(url: String): String? {
        val address = url.substringBefore('?').lowercase()
        return when {
            OneTubeLinkSwap.videoIdOf(url) != null || address.endsWith(".mpd") || "/manifest/dash/" in address ||
                "/api/manifest/dash" in address -> MimeTypes.APPLICATION_MPD
            address.endsWith(".m3u8") || "/manifest/hls" in address || "/api/manifest/hls" in address -> MimeTypes.APPLICATION_M3U8
            else -> null
        }
    }

    /** Opened the way the OneTube player does it: refused links are swapped, and long pieces read in parts. */
    @OptIn(UnstableApi::class)
    fun mediaSource(context: Context, video: YtPlayable): MediaSource {
        val ownManifest = OneTubeLinkSwap.videoIdOf(video.url)
        val http = DefaultDataSource.Factory(
            context, PlayerPlaybackNetworking.createHttpDataSourceFactory(video.headers, useLongReadTimeout = ownManifest != null)
        )
        val factory: DataSource.Factory = if (ownManifest == null) http else {
            val links = OneTubeLinkDataSource.Factory(ownManifest, http) { headers ->
                PlayerPlaybackNetworking.createHttpDataSourceFactory(headers)
            }
            DataSource.Factory { MusicChunkedDataSource(links.createDataSource(), PIECE_BYTES) }
        }
        val item = MediaItem.Builder().setUri(video.url).apply { mimeOf(video.url)?.let(::setMimeType) }.build()
        return DefaultMediaSourceFactory(factory).createMediaSource(item)
    }

    private const val PIECE_BYTES = 8L * 1024 * 1024
}
