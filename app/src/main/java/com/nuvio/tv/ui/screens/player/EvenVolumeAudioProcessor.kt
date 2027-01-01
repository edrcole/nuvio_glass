package com.nuvio.tv.ui.screens.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.nuvio.tv.data.local.EvenVolume
import com.nuvio.tv.livetv.player.SeriesPlayerEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** "Even Out Volume" as it is set right now, for every player in the app. */
internal object EvenVolumeSetting {
    @Volatile
    var mode: EvenVolume = EvenVolume.OFF

    private val following = AtomicBoolean(false)

    /** Keeps [mode] in step with the settings from the first player on. */
    fun follow(context: Context) {
        if (!following.compareAndSet(false, true)) return
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            runCatching {
                EntryPointAccessors.fromApplication(app, SeriesPlayerEntryPoint::class.java)
                    .playerSettingsDataStore().playerSettings.map { it.evenVolume }.distinctUntilChanged().collect { mode = it }
            }.onFailure { following.set(false) }
        }
    }

    /** For Live TV, OneTube and Shorts. */
    fun forLive(context: Context): EvenVolumeAudioProcessor {
        follow(context)
        return EvenVolumeAudioProcessor { mode != EvenVolume.OFF }
    }

    /** The usual renderers of a small player, with the volume evened out. */
    fun renderers(context: Context): DefaultRenderersFactory = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf<AudioProcessor>(forLive(context)))
                .build()
    }
}

/**
 * Brings what is playing to about the same loudness: loud channels down, quiet ones up. The level is
 * followed slowly, so a program keeps its own quiet and loud moments, and silence is never lifted.
 * Only sound that is decoded here comes through; Dolby and DTS sent on as they are stay untouched.
 *
 * It is always in the chain and copies the sound unchanged while [wanted] is false, so turning it on
 * or off takes effect at once and without a gap.
 */
internal class EvenVolumeAudioProcessor(private val wanted: () -> Boolean) : BaseAudioProcessor() {
    private var frame = FloatArray(0)
    private var blockFrames = 960
    private var filled = 0
    private var power = 0.0
    private var levelDb = Float.NaN
    private var gainDb = 0f
    private var gain = 1f
    private var step = 0f
    private var heardBlocks = 0
    private var quietBlocks = 0
    private val limiter = PeakLimiter()

    /** For tests: what is added right now. */
    internal val currentGainDb: Float get() = gainDb

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }

    /** Another channel, or a jump: starts from the gain it had and finds the new level quickly. */
    override fun onFlush() {
        val format = inputAudioFormat
        if (format.channelCount <= 0 || format.sampleRate <= 0) return
        if (frame.size != format.channelCount) frame = FloatArray(format.channelCount)
        blockFrames = max(1, format.sampleRate / BLOCKS_PER_SECOND)
        limiter.configure(format.sampleRate)
        limiter.reset()
        filled = 0; power = 0.0; step = 0f; gain = linear(gainDb)
        levelDb = Float.NaN; heardBlocks = 0; quietBlocks = 0
    }

    override fun onReset() {
        frame = FloatArray(0); gainDb = 0f; gain = 1f; step = 0f
        levelDb = Float.NaN; heardBlocks = 0; quietBlocks = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val on = wanted()
        if ((on || gainDb != 0f || gain != 1f) && frame.isNotEmpty()) {
            inputBuffer.order(ByteOrder.nativeOrder())
            output.order(ByteOrder.nativeOrder())
            val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
            val size = frame.size * if (float) 4 else 2
            while (inputBuffer.remaining() >= size) {
                var peak = 0f
                for (c in frame.indices) {
                    var v = if (float) inputBuffer.float else inputBuffer.short / PCM16
                    if (!v.isFinite()) v = 0f
                    frame[c] = v
                    peak = max(peak, abs(v))
                    power += (v * v).toDouble()
                }
                if (++filled >= blockFrames) nextBlock(on)
                gain += step
                val g = gain * limiter.gainFor(peak * gain)
                for (c in frame.indices) {
                    val v = (frame[c] * g).coerceIn(-1f, 1f)
                    if (float) output.putFloat(v)
                    else output.putShort((v * PCM16).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                }
            }
        }
        if (inputBuffer.hasRemaining()) output.put(inputBuffer)
        output.flip()
    }

    private fun nextBlock(on: Boolean) {
        // Every speaker counts, the way they add up in a room, whatever the number of channels.
        val db = (10 * log10(power / filled + 1e-12)).toFloat()
        filled = 0; power = 0.0
        if (!on) return moveTo(0f, UP_FAST)
        val learning = heardBlocks < LEARN_BLOCKS
        // Silence and pauses say nothing about how loud the program is.
        if (db < SILENCE_DB) return hold()
        val quiet = !levelDb.isNaN() && db < levelDb - QUIET_BELOW_DB
        quietBlocks = if (quiet) quietBlocks + 1 else 0
        // A quiet scene keeps its place, unless it lasts so long that it is the new normal.
        if (quiet && quietBlocks < QUIET_BLOCKS) return hold()
        heardBlocks++
        levelDb = when {
            levelDb.isNaN() -> db
            learning -> levelDb + (db - levelDb) * LEARN_SHARE
            else -> levelDb + (db - levelDb) * FOLLOW_SHARE
        }
        val target = (TARGET_DB - levelDb).coerceIn(LOWEST_DB, HIGHEST_DB)
        if (!learning && abs(target - gainDb) < DEAD_BAND_DB) return hold()
        moveTo(target, if (learning) UP_FAST else UP)
    }

    private fun hold() { gain = linear(gainDb); step = 0f }

    /** One block's worth of the way to [target]. */
    private fun moveTo(target: Float, up: Float) {
        gain = linear(gainDb)
        gainDb = if (target > gainDb) minOf(target, gainDb + up / BLOCKS_PER_SECOND) else maxOf(target, gainDb - DOWN / BLOCKS_PER_SECOND)
        step = (linear(gainDb) - gain) / blockFrames
        if (gainDb == 0f && gain == 1f) step = 0f
    }

    private fun linear(db: Float) = if (db == 0f) 1f else 10f.pow(db / 20f)

    internal companion object {
        const val TARGET_DB = -20f
        const val HIGHEST_DB = 9f
        const val LOWEST_DB = -15f
        private const val PCM16 = 32768f
        private const val BLOCKS_PER_SECOND = 20
        private const val SILENCE_DB = -50f
        private const val QUIET_BELOW_DB = 12f
        private const val QUIET_BLOCKS = 8 * BLOCKS_PER_SECOND
        private const val LEARN_BLOCKS = 2 * BLOCKS_PER_SECOND
        private const val LEARN_SHARE = 0.12f
        private const val FOLLOW_SHARE = 0.012f
        private const val DEAD_BAND_DB = 1f
        /** Decibels a second. */
        private const val DOWN = 14f
        private const val UP = 1.5f
        private const val UP_FAST = 10f
    }
}
