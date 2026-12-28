package com.nuvio.tv.music

import android.content.Context
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink

@UnstableApi
internal class MusicEqualizerRenderersFactory(
    context: Context,
    private val processor: MusicEqAudioProcessor,
    private val extraProcessors: Array<androidx.media3.common.audio.AudioProcessor> = emptyArray()
) : DefaultRenderersFactory(context) {
    init {
        // Android has no FLAC decoder before 8.1: those songs, and any other format the device lacks, are decoded
        // by the app's own FFmpeg. The device's decoder still goes first wherever it has one.
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
    }

    @Volatile
    private var listener: AudioSink.Listener? = null

    fun notifyEqualizerRequirementChanged() {
        listener?.onAudioCapabilitiesChanged()
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val sink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf<androidx.media3.common.audio.AudioProcessor>(processor) + extraProcessors)
            .build()

        return object : ForwardingAudioSink(sink) {
            override fun setListener(listener: AudioSink.Listener) {
                this@MusicEqualizerRenderersFactory.listener = listener
                super.setListener(listener)
            }

            override fun getFormatSupport(format: Format): Int {
                if (MusicEqualizer.changesSound && isEncodedAudio(format)) {
                    return AudioSink.SINK_FORMAT_UNSUPPORTED
                }
                return super.getFormatSupport(format)
            }

            override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport {
                if (MusicEqualizer.changesSound && isEncodedAudio(format)) {
                    return AudioOffloadSupport.DEFAULT_UNSUPPORTED
                }
                return super.getFormatOffloadSupport(format)
            }
        }
    }

    private fun isEncodedAudio(format: Format): Boolean =
        format.sampleMimeType?.startsWith("audio/") == true && format.sampleMimeType != "audio/raw"
}
