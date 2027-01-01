package com.nuvio.tv.ui.screens.player.audiosync

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What a stretch of a soundtrack sounds like: how loud each of a few pitch bands is, 100 times a second.
 *
 * It keeps two versions. One is everything together. The other is only what differs between left and
 * right, which leaves out the voices (they sit in the middle) and keeps the music and effects. A dub
 * shares those with the original, so two languages of one film still match.
 */
internal class SoundPrint(private val startUs: Long, durationMs: Int) {
    val frames = durationMs / FRAME_MS
    val together = Array(BANDS) { FloatArray(frames) }
    val sides = Array(BANDS) { FloatArray(frames) }
    val known = BooleanArray(frames)

    private val fft = Fft.of(SIZE)
    private val window = DoubleArray(SIZE) { 0.5 - 0.5 * cos(2 * PI * it / (SIZE - 1)) }
    private val re = DoubleArray(SIZE)
    private val im = DoubleArray(SIZE)

    // The sound of the current unbroken run that is still needed.
    private var mid = FloatArray(SIZE * 8)
    private var side = FloatArray(SIZE * 8)
    private var held = 0
    private var heldFrom = 0L
    private var received = 0L
    private var runUs = Long.MIN_VALUE
    private var rate = 0
    private var next = 0
    private var bins = IntArray(BANDS + 1)

    fun accept(together: FloatArray, sides: FloatArray, count: Int, sampleRate: Int, timeUs: Long) {
        if (count <= 0 || sampleRate <= 0) return
        val expected = runUs + received * 1_000_000L / max(1, rate)
        if (runUs == Long.MIN_VALUE || sampleRate != rate || abs(timeUs - expected) > GAP_US) start(sampleRate, timeUs)
        if (held + count > mid.size) {
            val size = max(held + count, mid.size * 2)
            mid = mid.copyOf(size)
            side = side.copyOf(size)
        }
        together.copyInto(mid, held, 0, count)
        sides.copyInto(side, held, 0, count)
        held += count
        received += count
        analyse()
    }

    private fun start(sampleRate: Int, timeUs: Long) {
        rate = sampleRate
        runUs = timeUs
        held = 0
        heldFrom = 0
        received = 0
        bins = IntArray(BANDS + 1) { (EDGES_HZ[it].toLong() * SIZE / sampleRate).toInt().coerceIn(1, SIZE / 2) }
        next = ((timeUs - startUs) / FRAME_US).toInt().coerceAtLeast(0)
    }

    private fun analyse() {
        while (next < frames) {
            val centre = (startUs + next * FRAME_US - runUs) * rate / 1_000_000L
            val from = centre - SIZE / 2
            if (from < 0) { next++; continue }
            if (from + SIZE > received) break
            val at = (from - heldFrom).toInt()
            if (at < 0) { next++; continue }
            measure(at, next)
            next++
        }
        val keepFrom = if (next >= frames) received else (startUs + next * FRAME_US - runUs) * rate / 1_000_000L - SIZE / 2
        val drop = (keepFrom - heldFrom).coerceIn(0L, held.toLong()).toInt()
        if (drop > 0) {
            mid.copyInto(mid, 0, drop, held)
            side.copyInto(side, 0, drop, held)
            held -= drop
            heldFrom += drop
        }
    }

    /** One transform measures both versions: one is its real part, the other its imaginary part. */
    private fun measure(at: Int, frame: Int) {
        for (i in 0 until SIZE) {
            re[i] = mid[at + i] * window[i]
            im[i] = side[at + i] * window[i]
        }
        fft.transform(re, im)
        for (band in 0 until BANDS) {
            var a = 0.0
            var b = 0.0
            for (k in bins[band] until max(bins[band] + 1, bins[band + 1])) {
                val m = SIZE - k
                val ar = re[k] + re[m]
                val ai = im[k] - im[m]
                val br = im[k] + im[m]
                val bi = re[m] - re[k]
                a += ar * ar + ai * ai
                b += br * br + bi * bi
            }
            together[band][frame] = log10(a + SILENCE).toFloat()
            sides[band][frame] = log10(b + SILENCE).toFloat()
        }
        known[frame] = true
    }

    companion object {
        const val FRAME_MS = 10
        private const val FRAME_US = FRAME_MS * 1_000L
        private const val SIZE = 1024
        private const val GAP_US = 60_000L
        private const val SILENCE = 1e-3
        private val EDGES_HZ = intArrayOf(80, 200, 450, 900, 1_800, 3_500, 8_000)
        val BANDS = EDGES_HZ.size - 1
    }
}

/** Finds how far apart the same moment is in two soundtracks. */
internal object SoundMatch {
    /**
     * [shiftFrames] is where a moment of the first print is in the second, counted in the second's own
     * frames; [strength] says how far it stands out from chance and [runnerUp] how close the next best came.
     */
    data class Result(val shiftFrames: Double, val strength: Double, val runnerUp: Double) {
        val sure: Boolean get() = strength >= SURE && runnerUp <= CLEAR
    }

    private const val SURE = 8.0
    private const val CLEAR = 0.7
    private const val AROUND = 25
    private const val NEAR_PEAK = 20

    /** Looks for all of [first] inside [second], which must be the longer one. */
    fun find(first: SoundPrint, second: SoundPrint): Result? {
        val scores = listOfNotNull(
            curve(changes(first.together, first.known), first.known, changes(second.together, second.known), second.known),
            curve(changes(first.sides, first.known), first.known, changes(second.sides, second.known), second.known)
        )
        if (scores.isEmpty()) return null
        // Both versions vote; the one that says nothing (mono sound has no sides) adds nothing.
        val total = DoubleArray(scores[0].size) { i -> scores.sumOf { it[i] } / sqrt(scores.size.toDouble()) }
        val single = (scores + listOf(total)).maxByOrNull { it.max() } ?: return null
        val peak = single.indices.maxByOrNull { single[it] } ?: return null
        val strength = single[peak]
        if (strength <= 0) return null
        var other = 0.0
        for (i in single.indices) if (abs(i - peak) > NEAR_PEAK) other = max(other, single[i])
        val fraction = if (peak in 1 until single.lastIndex) {
            val l = single[peak - 1]
            val r = single[peak + 1]
            val bend = l - 2 * strength + r
            if (bend < 0) (0.5 * (l - r) / bend).coerceIn(-0.5, 0.5) else 0.0
        } else 0.0
        return Result(peak + fraction, strength, other / strength)
    }

    /** The rises and falls in each band, evened out so a louder or duller mix still looks the same. */
    private fun changes(bands: Array<FloatArray>, known: BooleanArray): Array<FloatArray> = Array(bands.size) { band ->
        val x = bands[band]
        val n = x.size
        val sums = DoubleArray(n + 1)
        val counts = IntArray(n + 1)
        for (i in 0 until n) {
            sums[i + 1] = sums[i] + if (known[i]) x[i].toDouble() else 0.0
            counts[i + 1] = counts[i] + if (known[i]) 1 else 0
        }
        val out = FloatArray(n)
        var power = 0.0
        for (i in 0 until n) if (known[i]) {
            val from = max(0, i - AROUND)
            val to = min(n, i + AROUND + 1)
            out[i] = (x[i] - (sums[to] - sums[from]) / max(1, counts[to] - counts[from])).toFloat()
            power += out[i] * out[i]
        }
        val spread = sqrt(power / max(1, counts[n]))
        // A band that hardly moves is silence or steady noise and has no say.
        if (spread < 0.02) out.fill(0f) else for (i in 0 until n) out[i] = (out[i] / spread).toFloat().coerceIn(-3f, 3f)
        out
    }

    /** How alike the two are at every shift, as a distance from chance. Null when there is nothing to compare. */
    private fun curve(a: Array<FloatArray>, knownA: BooleanArray, b: Array<FloatArray>, knownB: BooleanArray): DoubleArray? {
        val length = knownA.size
        val shifts = knownB.size - length + 1
        if (shifts < 200) return null
        val bands = a.indices.filter { band -> a[band].any { it != 0f } && b[band].any { it != 0f } }
        val enough = knownA.count { it } * 6 / 10
        if (bands.isEmpty() || enough < 500) return null
        val seen = IntArray(knownB.size + 1)
        for (i in knownB.indices) seen[i + 1] = seen[i] + if (knownB[i]) 1 else 0
        val raw = DoubleArray(shifts)
        for (shift in 0 until shifts) {
            if (seen[shift + length] - seen[shift] < enough) continue
            var sum = 0.0
            var power = 0.0
            for (band in bands) {
                val x = a[band]
                val y = b[band]
                var s = 0f
                var p = 0f
                for (i in 0 until length) {
                    val v = y[i + shift]
                    s += x[i] * v
                    p += v * v
                }
                sum += s
                power += p
            }
            raw[shift] = if (power > 0) sum / sqrt(power) else 0.0
        }
        // Chance is what most shifts score.
        val sorted = raw.map { abs(it) }.sorted()
        val usual = sorted[(sorted.size * 0.68).roundToInt().coerceAtMost(sorted.lastIndex)]
        if (usual <= 0.0) return null
        for (i in raw.indices) raw[i] /= usual
        return raw
    }
}
