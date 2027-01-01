package com.nuvio.tv.ui.screens.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = android.app.Application::class, sdk = [34])
class EvenVolumeAudioProcessorTest {
    private var on = true
    private val even = EvenVolumeAudioProcessor { on }.apply { configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)); flush() }

    /** Mono content on both speakers whose two-speaker level is [db]. */
    private fun play(db: Float, seconds: Float): ShortArray {
        val amp = 10f.pow(db / 20f) // sine: rms = amp / sqrt 2, two speakers add back 3 dB
        var last = ShortArray(0)
        repeat((seconds * 20).toInt()) { block ->
            val input = ByteBuffer.allocateDirect(2400 * 4).order(ByteOrder.nativeOrder())
            repeat(2400) { i -> val v = (sin(2 * PI * 440 * (block * 2400 + i) / 48_000) * amp * 32767).toInt().toShort(); input.putShort(v); input.putShort(v) }
            input.flip(); even.queueInput(input)
            val out = even.output.order(ByteOrder.nativeOrder()).asShortBuffer(); last = ShortArray(out.remaining()); out.get(last)
        }
        return last
    }
    private fun level(s: ShortArray) = (20 * log10(sqrt(s.sumOf { (it / 32768.0) * (it / 32768.0) } / (s.size / 2)))).toFloat()

    @Test fun `a loud and a quiet channel end up about equally loud`() {
        val loud = level(play(-10f, 5f)); even.flush()
        val quiet = level(play(-27f, 5f))
        assertEquals(EvenVolumeAudioProcessor.TARGET_DB, loud, 1.5f)
        assertTrue("$loud and $quiet", abs(loud - quiet) < 2.5f)
    }
    @Test fun `a louder channel is turned down within two seconds`() {
        play(-29f, 5f); even.flush()
        assertEquals(EvenVolumeAudioProcessor.TARGET_DB, level(play(-8f, 2f)), 2f)
    }
    @Test fun `silence and a short quiet scene are not lifted`() {
        play(-20f, 5f); val before = even.currentGainDb
        play(-70f, 10f); assertEquals(before, even.currentGainDb, 0.01f)
        play(-38f, 5f); assertEquals(before, even.currentGainDb, 0.01f)
    }
    @Test fun `off leaves the sound exactly as it is`() {
        on = false
        val out = play(-10f, 0.05f)
        val amp = 10f.pow(-0.5f)
        assertArrayEquals(ShortArray(out.size) { i -> (sin(2 * PI * 440 * (i / 2) / 48_000) * amp * 32767).toInt().toShort() }, out)
    }
    @Test fun `turning it off goes back to the usual volume`() {
        play(-8f, 4f); on = false
        assertEquals(-8f, level(play(-8f, 3f)), 0.2f); assertEquals(0f, even.currentGainDb, 0f)
    }
    @Test fun `it never clips`() {
        play(-29f, 5f)
        assertTrue(play(-0.5f, 0.2f).all { abs(it.toInt()) <= 32767 * 0.9f })
    }
}
