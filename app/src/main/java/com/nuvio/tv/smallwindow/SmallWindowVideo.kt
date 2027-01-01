package com.nuvio.tv.smallwindow

import android.content.Context
import android.view.LayoutInflater
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.nuvio.tv.R
import com.nuvio.tv.livetv.record.RecordingResume
import com.nuvio.tv.youtube.OneTubePreviewHandoff
import com.nuvio.tv.youtube.SponsorBlockSession
import com.nuvio.tv.youtube.YouTubeProgress
import com.nuvio.tv.youtube.YouTubeSettings

/**
 * Plays a OneTube video in the small window, from where the full-screen player was. It keeps the
 * video's place the way that player does, so opening it again, here or there, goes on from it.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class SmallWindowVideo(context: Context, val play: WindowPlay.Video, private val onEnded: () -> Unit) {
    private val app = context.applicationContext
    private val video = play.video
    private val contentId = YouTubeProgress.ID_PREFIX + video.videoId
    private var view: PlayerView? = null
    private var retries = 0
    private var released = false

    var paused by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    /** How far it is, from 0 to 1. */
    var progress by mutableFloatStateOf(if (play.durationMs > 0) play.positionMs.toFloat() / play.durationMs else 0f)
        private set

    // Asking before each skip needs a card this window has no room for, so then nothing is skipped here.
    private val sponsors = if (video.isLive || YouTubeSettings.sponsorAsk(app)) null else SponsorBlockSession(app, video.videoId)

    private val listener = object : Player.Listener {
        private var originalPicked = false

        override fun onTracksChanged(tracks: Tracks) {
            if (originalPicked) return
            fun original(group: Tracks.Group, i: Int) = group.isTrackSupported(i) && group.getTrackFormat(i).let { f ->
                listOfNotNull(f.language, f.label, f.id).any { it.contains("original", ignoreCase = true) }
            }
            val group = tracks.groups.firstOrNull { g -> g.type == C.TRACK_TYPE_AUDIO && (0 until g.length).any { original(g, it) } } ?: return
            originalPicked = true
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, (0 until group.length).filter { original(group, it) }))
                .build()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { paused = !playWhenReady }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) { failed = false; retries = 0 }
            if (state == Player.STATE_ENDED) { save(); onEnded() }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (retries++ < 2) player.prepare() else failed = true
        }
    }

    private val player: ExoPlayer = ExoPlayer.Builder(context, com.nuvio.tv.ui.screens.player.EvenVolumeSetting.renderers(context))
        .setLoadControl(com.nuvio.tv.core.player.sideVideoLoadControl())
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                DefaultDataSource.Factory(app, DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setDefaultRequestProperties(video.headers))
            )
        )
        .build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            // It is a small picture: the biggest streams would only cost a slow TV its smoothness.
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .setMaxVideoSize(1280, 720)
                .build()
            if (!video.isLive) setPlaybackSpeed(YouTubeSettings.playbackSpeed(app))
            setMediaItem(MediaItem.fromUri(video.url))
            if (!video.isLive && play.positionMs > 0) seekTo(play.positionMs)
        }

    private val spot = OneTubePreviewHandoff.Live(
        videoId = video.videoId,
        spot = { if (video.isLive) 0L to 0L else player.currentPosition to player.duration.coerceAtLeast(0L) },
        texture = { view?.videoSurfaceView as? android.view.TextureView }
    )

    fun start() {
        player.addListener(listener)
        player.prepare()
        player.playWhenReady = true
    }

    fun pause(on: Boolean) {
        if (released) return
        if (!on && failed) { failed = false; retries = 0; player.prepare() }
        player.playWhenReady = !on
        if (on) save()
    }

    /** Called about twice a second. */
    fun tick() {
        if (released || video.isLive) return
        val length = player.duration
        if (length > 0) progress = player.currentPosition.toFloat() / length
        if (player.isPlaying) sponsors?.onPosition(player.currentPosition) { player.seekTo(it) }
    }

    fun save() {
        if (released || video.isLive) return
        val at = player.currentPosition
        val length = player.duration.takeIf { it > 0 } ?: return
        if (at < 1_000) return
        RecordingResume.save(app, contentId, at, length)
        YouTubeProgress.record(app, contentId, at, length, title = video.title, channel = play.channel, poster = video.poster)
    }

    /** Hands its place and last picture to the full-screen player that is about to open, and stops. */
    fun handOver() {
        if (released) return
        save()
        OneTubePreviewHandoff.showing(spot)
        OneTubePreviewHandoff.opened(video.videoId)
        OneTubePreviewHandoff.gone(spot)
        release()
    }

    fun release() {
        if (released) return
        save()
        released = true
        view?.player = null
        player.removeListener(listener)
        runCatching { player.stop() }
        player.release()
    }

    @Composable
    fun Picture() = AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            (LayoutInflater.from(ctx).inflate(R.layout.trailer_player_view, null) as PlayerView).apply {
                useController = false
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                if (!released) this.player = this@SmallWindowVideo.player
                view = this
            }
        },
        onRelease = { it.player = null; if (view === it) view = null }
    )
}
