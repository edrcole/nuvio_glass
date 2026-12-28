package com.nuvio.tv.music

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.nuvio.tv.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The clip for tuning by ear with nothing else playing: talking, music and deep bass, the same seconds over and over,
 * through [equalizer]. It takes the sound over, so a movie or song that was playing pauses. Main thread only.
 */
@OptIn(UnstableApi::class)
internal class EqualizerSample(context: Context, private val equalizer: EqualizerEngine, private val scope: CoroutineScope) {
    private val app = context.applicationContext
    private var player: ExoPlayer? = null
    private var follow: Job? = null

    val isOn: Boolean get() = player != null

    fun start(onFailed: () -> Unit) {
        stop()
        val processor = MusicEqAudioProcessor()
        processor.setCurve(equalizer.output.value.curve)
        val renderers = object : DefaultRenderersFactory(app) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink = DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf<AudioProcessor>(processor)).build()
        }
        follow = scope.launch { equalizer.output.collect { processor.setCurve(it.curve) } }
        player = ExoPlayer.Builder(app, renderers).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true
            )
            setMediaItem(MediaItem.fromUri("android.resource://${app.packageName}/${R.raw.equalizer_sample}"))
            repeatMode = Player.REPEAT_MODE_ONE
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    stop()
                    onFailed()
                }
            })
            prepare()
            play()
        }
    }

    /** Quiet while the app is not on screen. */
    fun hold(held: Boolean) {
        player?.playWhenReady = !held
    }

    fun stop() {
        follow?.cancel()
        follow = null
        player?.release()
        player = null
    }
}
