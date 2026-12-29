package com.nuvio.tv.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.tanh

/**
 * Plays decoded sound through a [MusicEqCurve]. It stays in the audio path even when the curve is
 * flat (the sound is then copied untouched), so a change is heard at once instead of at the next
 * song. Going from one curve to another blends the two over a few hundredths of a second, which
 * keeps sliders and A/B free of clicks.
 */
@UnstableApi
internal class MusicEqAudioProcessor : BaseAudioProcessor() {

    /** A curve made ready for one sample rate, with the memory its filters need. */
    private class Bank(val curve: MusicEqCurve, sampleRate: Int, private val channels: Int) {
        private val sections = curve.filters.mapNotNull { MusicEqSection.design(it, sampleRate.toDouble()) }.toTypedArray()
        private val gain = 10.0.pow(curve.preampDb / 20.0)
        private val z1 = DoubleArray(sections.size * channels)
        private val z2 = DoubleArray(sections.size * channels)
        val isFlat: Boolean get() = sections.isEmpty() && gain == 1.0

        fun process(input: Double, channel: Int): Double {
            var sample = input
            var slot = channel
            for (section in sections) {
                val out = section.b0 * sample + z1[slot]
                z1[slot] = section.b1 * sample - section.a1 * out + z2[slot]
                z2[slot] = section.b2 * sample - section.a2 * out
                sample = out
                slot += channels
            }
            return softLimit(sample * gain)
        }

        /** Silence would otherwise leave the filters working on numbers too small to matter. */
        fun settle() {
            for (i in z1.indices) {
                if (!(abs(z1[i]) > TINY)) z1[i] = 0.0
                if (!(abs(z2[i]) > TINY)) z2[i] = 0.0
            }
        }
    }

    @Volatile
    private var wanted: MusicEqCurve = MusicEqCurve.FLAT
    private var current: Bank? = null
    private var incoming: Bank? = null
    private var fadeFrame = 0
    private var fadeFrames = 1

    fun setCurve(curve: MusicEqCurve) {
        wanted = curve
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val format = inputAudioFormat
        val channels = format.channelCount
        var bank = current ?: Bank(wanted, format.sampleRate, channels).also { current = it }
        if (incoming == null && bank.curve !== wanted) {
            incoming = Bank(wanted, format.sampleRate, channels)
            fadeFrame = 0
            fadeFrames = (format.sampleRate * FADE_SECONDS).toInt().coerceAtLeast(1)
        }
        val output = replaceOutputBuffer(inputBuffer.remaining())
        if (incoming == null && bank.isFlat) {
            output.put(inputBuffer)
            output.flip()
            return
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        output.order(ByteOrder.nativeOrder())
        val isFloat = format.encoding == C.ENCODING_PCM_FLOAT
        val frameBytes = channels * if (isFloat) 4 else 2
        while (inputBuffer.remaining() >= frameBytes) {
            val next = incoming
            val blend = fadeFrame.toDouble() / fadeFrames
            for (channel in 0 until channels) {
                val raw = if (isFloat) inputBuffer.float.toDouble() else inputBuffer.short / PCM16
                val input = if (raw.isFinite()) raw else 0.0
                var sample = bank.process(input, channel)
                if (next != null) sample += (next.process(input, channel) - sample) * blend
                if (isFloat) output.putFloat(sample.toFloat())
                else output.putShort(Math.round(sample * PCM16).coerceIn(-32768L, 32767L).toInt().toShort())
            }
            if (next != null && ++fadeFrame >= fadeFrames) {
                bank = next
                current = next
                incoming = null
            }
        }
        if (inputBuffer.hasRemaining()) output.put(inputBuffer)
        output.flip()
        bank.settle()
        incoming?.settle()
    }

    override fun onFlush() = forget()

    override fun onReset() = forget()

    private fun forget() {
        current = null
        incoming = null
    }

    private companion object {
        const val PCM16 = 32768.0
        const val FADE_SECONDS = 0.04
        const val TINY = 1e-18

        /** Rounds off peaks near full scale instead of cutting them. */
        fun softLimit(sample: Double): Double {
            val size = abs(sample)
            if (size <= 0.95) return sample
            return sign(sample) * (0.95 + 0.05 * tanh((size - 0.95) * 20.0))
        }
    }
}
