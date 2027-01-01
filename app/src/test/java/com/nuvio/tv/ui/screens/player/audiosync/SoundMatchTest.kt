package com.nuvio.tv.ui.screens.player.audiosync

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundMatchTest {
    private val length = 60

    /** Bursts of noise and tones at uneven moments, like effects or syllables. */
    private fun bursts(seed: Int, perSecond: Double, rate: Int, seconds: Int = length, speed: Double = 1.0): FloatArray {
        val random = Random(seed)
        val out = FloatArray(seconds * rate)
        var at = 0.0
        while (true) {
            at += -kotlin.math.ln(1 - random.nextDouble()) / perSecond
            val pitch = 120.0 * Math.pow(2.0, random.nextDouble() * 5)
            val loud = 0.1 + random.nextDouble() * 0.5
            val lasting = 0.03 + random.nextDouble() * 0.2
            val noisy = random.nextBoolean()
            val noise = Random(random.nextInt())
            val start = (at / speed * rate).toInt()
            if (start >= out.size) return out
            for (i in 0 until (lasting * 4 * rate).toInt()) {
                if (start + i >= out.size) break
                val t = i.toDouble() / rate
                val wave = if (noisy) noise.nextDouble() * 2 - 1 else sin(2 * PI * pitch * t)
                out[start + i] += (loud * wave * exp(-t / lasting)).toFloat()
            }
        }
    }

    private class Track(val left: FloatArray, val right: FloatArray, val rate: Int)

    /** Shared effects off to one side, and voices in the middle. */
    private fun film(voices: Int, rate: Int = 48_000, voiceLevel: Float = 1f, stereo: Boolean = true, speed: Double = 1.0): Track {
        val effects = bursts(1, 5.0, rate, speed = speed)
        val more = bursts(2, 3.0, rate, speed = speed)
        val speech = bursts(voices, 6.0, rate, speed = speed)
        val left = FloatArray(effects.size) { effects[it] + 0.3f * more[it] + voiceLevel * speech[it] }
        val right = FloatArray(effects.size) { 0.3f * effects[it] + more[it] + voiceLevel * speech[it] }
        if (!stereo) for (i in left.indices) { val m = (left[i] + right[i]) / 2; left[i] = m; right[i] = m }
        return Track(left, right, rate)
    }

    private fun print(track: Track, fromMs: Int, durationMs: Int, movedMs: Int = 0): SoundPrint {
        val print = SoundPrint(fromMs * 1_000L, durationMs)
        val block = 1_024
        var at = 0
        while (at < track.left.size) {
            val count = minOf(block, track.left.size - at)
            val together = FloatArray(count) { (track.left[at + it] + track.right[at + it]) / 2 }
            val sides = FloatArray(count) { track.left[at + it] - track.right[at + it] }
            print.accept(together, sides, count, track.rate, at * 1_000_000L / track.rate + movedMs * 1_000L)
            at += count
        }
        return print
    }

    /** What the second soundtrack must be moved by, as the app works it out. */
    private fun delay(video: Track, other: Track, movedMs: Int): Pair<Double, SoundMatch.Result?> {
        val match = SoundMatch.find(print(video, 15_000, 30_000), print(other, 9_000, 42_000, movedMs))
        return (6_000 - (match?.shiftFrames ?: 0.0) * SoundPrint.FRAME_MS) to match
    }

    @Test fun `the same sound, moved, is found to within a hundredth of a second`() {
        for (moved in listOf(0, 350, -1_275, 4_800)) {
            val (delay, match) = delay(film(voices = 3), film(voices = 3), moved)
            println("same moved=$moved delay=$delay $match")
            assertTrue(match!!.sure)
            assertEquals(-moved.toDouble(), delay, 10.0)
        }
    }

    @Test fun `another language still matches on its music and effects`() {
        val (delay, match) = delay(film(voices = 3), film(voices = 4), 640)
        println("dub $delay $match")
        assertTrue(match!!.sure)
        assertEquals(-640.0, delay, 10.0)
    }

    @Test fun `loud voices and another sample rate still match`() {
        val (delay, match) = delay(film(voices = 3, voiceLevel = 2f), film(voices = 4, rate = 44_100, voiceLevel = 2f), -900)
        println("loud $delay $match")
        assertTrue(match!!.sure)
        assertEquals(900.0, delay, 15.0)
    }

    @Test fun `mono sound matches too`() {
        val (delay, match) = delay(film(voices = 3), film(voices = 3, stereo = false), 200)
        println("mono $delay $match")
        assertTrue(match!!.sure)
        assertEquals(-200.0, delay, 10.0)
    }

    @Test fun `a different film never matches`() {
        for (seed in 10..17) {
            val other = Track(bursts(seed, 6.0, 48_000), bursts(seed + 50, 6.0, 48_000), 48_000)
            val (_, match) = delay(film(voices = 3), other, 0)
            println("other $match")
            assertFalse(match?.sure == true)
        }
    }

    @Test fun `a dub with nothing in common but voices never matches`() {
        val a = bursts(3, 6.0, 48_000)
        val b = bursts(4, 6.0, 48_000)
        val (_, match) = delay(Track(a, a, 48_000), Track(b, b, 48_000), 0)
        println("voices $match")
        assertFalse(match?.sure == true)
    }

    @Test fun `a film running at another speed is not called matched`() {
        val (_, match) = delay(film(voices = 3), film(voices = 3, speed = 25 / 23.976), 0)
        println("speed $match")
        assertFalse(match?.sure == true)
    }

    @Test fun `a steady beat that fits in several places is not called matched`() {
        val beat = FloatArray(length * 48_000) { i -> val t = i % 24_000 / 48_000.0; (0.5 * exp(-t / 0.05) * sin(2 * PI * 200 * t)).toFloat() }
        val (_, match) = delay(Track(beat, beat, 48_000), Track(beat, beat, 48_000), 0)
        println("beat $match")
        assertFalse(match?.sure == true)
    }

    @Test fun `silence says nothing`() {
        val quiet = FloatArray(length * 48_000)
        assertTrue(abs(delay(Track(quiet, quiet, 48_000), Track(quiet, quiet, 48_000), 0).second?.strength ?: 0.0) < 8)
    }
}
