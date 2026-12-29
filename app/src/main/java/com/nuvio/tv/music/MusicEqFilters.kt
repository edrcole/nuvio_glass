package com.nuvio.tv.music

// The AutoEq index parsing and the RBJ biquad design are adapted from Mochy Music
// (https://github.com/realidkroo/Mochy-Music), GPL-3.0.

import java.net.URLDecoder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class MusicEqFilterType { PEAK, LOW_SHELF, HIGH_SHELF }

internal data class MusicEqFilter(
    val type: MusicEqFilterType,
    val frequencyHz: Double,
    val gainDb: Double,
    val q: Double
)

/** One second-order section, normalised so that a0 is 1. */
internal class MusicEqSection(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double
) {
    /** Magnitude in dB at the digital frequency [omega], in radians per sample. */
    fun magnitudeDb(omega: Double): Double {
        val cos1 = cos(omega)
        val sin1 = sin(omega)
        val cos2 = cos(2.0 * omega)
        val sin2 = sin(2.0 * omega)
        val numRe = b0 + b1 * cos1 + b2 * cos2
        val numIm = -(b1 * sin1 + b2 * sin2)
        val denRe = 1.0 + a1 * cos1 + a2 * cos2
        val denIm = -(a1 * sin1 + a2 * sin2)
        val ratio = (numRe * numRe + numIm * numIm) / max(denRe * denRe + denIm * denIm, 1e-20)
        return 10.0 * log10(max(ratio, 1e-20))
    }

    companion object {
        /** RBJ cookbook design. A filter above what [sampleRate] can carry has no section. */
        fun design(filter: MusicEqFilter, sampleRate: Double): MusicEqSection? {
            if (filter.gainDb == 0.0 || filter.frequencyHz <= 0.0 || filter.frequencyHz >= sampleRate * 0.49) return null
            val omega = 2.0 * PI * filter.frequencyHz.coerceAtLeast(5.0) / sampleRate
            val cosW = cos(omega)
            val alpha = sin(omega) / (2.0 * filter.q.coerceIn(0.05, 30.0))
            val a = 10.0.pow(filter.gainDb.coerceIn(-30.0, 30.0) / 40.0)
            return when (filter.type) {
                MusicEqFilterType.PEAK -> normalised(
                    1 + alpha * a, -2 * cosW, 1 - alpha * a,
                    1 + alpha / a, -2 * cosW, 1 - alpha / a
                )
                MusicEqFilterType.LOW_SHELF -> {
                    val t = 2 * sqrt(a) * alpha
                    normalised(
                        a * ((a + 1) - (a - 1) * cosW + t),
                        2 * a * ((a - 1) - (a + 1) * cosW),
                        a * ((a + 1) - (a - 1) * cosW - t),
                        (a + 1) + (a - 1) * cosW + t,
                        -2 * ((a - 1) + (a + 1) * cosW),
                        (a + 1) + (a - 1) * cosW - t
                    )
                }
                MusicEqFilterType.HIGH_SHELF -> {
                    val t = 2 * sqrt(a) * alpha
                    normalised(
                        a * ((a + 1) + (a - 1) * cosW + t),
                        -2 * a * ((a - 1) + (a + 1) * cosW),
                        a * ((a + 1) + (a - 1) * cosW - t),
                        (a + 1) - (a - 1) * cosW + t,
                        2 * ((a - 1) - (a + 1) * cosW),
                        (a + 1) - (a - 1) * cosW - t
                    )
                }
            }
        }

        private fun normalised(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
            MusicEqSection(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }
}

/** What the sound engine plays: filters in series, then one overall volume change. */
internal class MusicEqCurve(filters: List<MusicEqFilter>, val preampDb: Double) {
    val filters: List<MusicEqFilter> = filters.filter { it.gainDb != 0.0 }
    val isFlat: Boolean get() = filters.isEmpty() && preampDb == 0.0

    fun withPreamp(db: Double) = MusicEqCurve(filters, db)

    override fun equals(other: Any?) = other is MusicEqCurve && other.filters == filters && other.preampDb == preampDb

    override fun hashCode() = 31 * filters.hashCode() + preampDb.hashCode()

    companion object {
        val FLAT = MusicEqCurve(emptyList(), 0.0)
    }
}

/** Sums over a set of filters, worked out once at a fixed set of pitches. */
internal class MusicEqResponse(filters: List<MusicEqFilter>) {
    private val sections = filters.mapNotNull { MusicEqSection.design(it, DESIGN_RATE) }

    fun gainDbAt(frequencyHz: Double): Double {
        val omega = 2.0 * PI * frequencyHz.coerceIn(1.0, DESIGN_RATE / 2) / DESIGN_RATE
        return sections.sumOf { it.magnitudeDb(omega) }
    }

    /**
     * The response as a line to draw over the ten sliders: [points] values from half an octave below
     * the first slider to half an octave above the last.
     */
    fun line(points: Int): List<Double> = List(points) { index ->
        val octaves = index.toDouble() / (points - 1) * MusicEqBands.COUNT
        gainDbAt(1_000.0 * 2.0.pow(octaves - 5.5))
    }

    private val centers = filters.map { it.frequencyHz }.filter { it in 20.0..20_000.0 }

    /** The highest point, never below 0. The filters' own centers count too: a narrow one peaks between the pitches. */
    val peakDb: Double by lazy { (PITCHES + centers).maxOf { gainDbAt(it) }.coerceAtLeast(0.0) }

    /**
     * How much louder music sounds through these filters, in dB. Music carries about the same energy
     * in every octave, and the ear notices the middle ones most, so those count the most.
     */
    val loudnessDb: Double by lazy {
        var weighted = 0.0
        var weights = 0.0
        PITCHES.forEach { hz ->
            val weight = 10.0.pow(earWeightDb(hz) / 10.0)
            weighted += weight * 10.0.pow(gainDbAt(hz) / 10.0)
            weights += weight
        }
        10.0 * log10(weighted / weights)
    }

    private companion object {
        const val DESIGN_RATE = 48_000.0

        /** 20 Hz to 20 kHz, twelve to the octave. */
        val PITCHES = List(120) { 20.0 * 2.0.pow(it / 12.0) }.filter { it <= 20_000.0 }

        fun earWeightDb(hz: Double): Double = when {
            hz < 100 -> -10.0
            hz < 200 -> -5.0
            hz < 400 -> -2.0
            hz < 6_000 -> 0.0
            hz < 10_000 -> -2.0
            else -> -7.0
        }
    }
}

/** The ten sliders. */
internal object MusicEqBands {
    val frequenciesHz = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)
    const val COUNT = 10
    const val MAX_DB = 12

    /** One octave wide, so neighbours meet without piling up. */
    private const val QUALITY = 1.41

    val FLAT: List<Int> = List(COUNT) { 0 }

    fun label(index: Int): String {
        val hz = frequenciesHz[index]
        return if (hz >= 1_000) "${hz / 1_000}k" else hz.toString()
    }

    /** What the band does, in words. */
    fun meaning(index: Int): String = when (index) {
        0 -> "Deep rumble"
        1 -> "Bass thump"
        2 -> "Punch"
        3 -> "Warmth"
        4 -> "Body"
        5 -> "Voices"
        6 -> "Voice clarity"
        7 -> "Presence"
        8 -> "Brightness"
        else -> "Sparkle"
    }

    fun clean(bands: List<Int>): List<Int> =
        List(COUNT) { (bands.getOrNull(it) ?: 0).coerceIn(-MAX_DB, MAX_DB) }

    fun filters(bands: List<Int>): List<MusicEqFilter> = bands.mapIndexedNotNull { index, gain ->
        if (gain == 0) null
        else MusicEqFilter(MusicEqFilterType.PEAK, frequenciesHz[index].toDouble(), gain.toDouble(), QUALITY)
    }

    /** A sound saved with the older seven sliders (125 Hz to 8 kHz), on the ten. */
    fun fromSeven(gains: List<Int>): List<Int> {
        if (gains.size != 7) return FLAT
        return clean(listOf(0, gains.first() / 2) + gains + (gains.last() / 2))
    }
}

/** Reads the correction files of AutoEq and Spinorama, and AutoEq's list of results. */
internal object MusicEqParser {
    private const val NUMBER = """([-+]?\d+(?:\.\d+)?)"""
    private val filterPattern = Regex(
        """^Filter\s*\d*\s*:\s*(ON|OFF)\s+(\S+)\s+Fc\s+$NUMBER\s*Hz\s+Gain\s+$NUMBER\s*dB(?:\s+Q\s+$NUMBER)?""",
        RegexOption.IGNORE_CASE
    )
    private const val MAX_FILTERS = 24

    /**
     * The filters of a correction. The file's own preamp is left out: the volume is worked out for the
     * correction and the sliders together. Null when nothing in [text] can be used.
     */
    fun parse(text: String): List<MusicEqFilter>? {
        val filters = text.lineSequence().mapNotNull { raw ->
            val match = filterPattern.find(raw.trim()) ?: return@mapNotNull null
            val (state, code, frequency, gain, quality) = match.destructured
            if (!state.equals("ON", ignoreCase = true)) return@mapNotNull null
            val type = when (code.uppercase()) {
                "PK", "PEQ" -> MusicEqFilterType.PEAK
                "LS", "LSC", "LSQ" -> MusicEqFilterType.LOW_SHELF
                "HS", "HSC", "HSQ" -> MusicEqFilterType.HIGH_SHELF
                else -> return@mapNotNull null
            }
            val hz = frequency.toDoubleOrNull()?.takeIf { it > 0.0 } ?: return@mapNotNull null
            val db = gain.toDoubleOrNull()?.takeIf { it != 0.0 } ?: return@mapNotNull null
            val q = if (quality.isEmpty()) 0.707 else quality.toDoubleOrNull()?.takeIf { it > 0.0 } ?: return@mapNotNull null
            MusicEqFilter(type, hz, db, q)
        }.take(MAX_FILTERS).toList()
        return filters.ifEmpty { null }
    }

    /** One line per result, for example "- [Name](./source/rig/folder) by source on rig". */
    fun parseHeadphones(text: String): List<MusicEqModel> {
        val entries = ArrayList<MusicEqModel>()
        for (line in text.lineSequence()) {
            if (!line.startsWith("- [")) continue
            val nameEnd = line.indexOf("](./")
            if (nameEnd < 0) continue
            val pathEnd = line.indexOf(") by ", nameEnd)
            if (pathEnd < 0) continue
            val path = line.substring(nameEnd + 4, pathEnd).split('/').map(::decodeSegment)
            if (path.any { it.isEmpty() || it == "." || it == ".." }) continue
            entries += MusicEqModel(
                name = line.substring(3, nameEnd),
                detail = "Headphones · measured by ${line.substring(pathEnd + 5).trim()}",
                kind = MusicEqModelKind.HEADPHONES,
                path = path
            )
        }
        return entries
    }

    fun parseSpeakers(text: String): List<MusicEqModel> = text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && '/' !in it && it != "." && it != ".." }
        .map { MusicEqModel(it, "Speaker · Spinorama", MusicEqModelKind.SPEAKER, listOf(it)) }
        .toList()

    private val nonAlphanumeric = Regex("[^\\p{L}\\p{N}]+")

    /** Models whose name has every word of [query], those that start with it first. */
    fun search(models: List<MusicEqModel>, query: String, limit: Int): List<MusicEqModel> {
        val words = query.lowercase().split(nonAlphanumeric).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val compact = words.joinToString("")
        return models.asSequence()
            .mapNotNull { model ->
                val name = model.name.lowercase()
                val joined = name.filter(Char::isLetterOrDigit)
                when {
                    joined == compact -> 0 to model
                    joined.startsWith(compact) -> 1 to model
                    words.all { it in name } || compact in joined -> 2 to model
                    else -> null
                }
            }
            .sortedBy { it.first }
            .map { it.second }
            .take(limit)
            .toList()
    }

    /** Percent escapes back to text; a literal plus stays a plus. */
    private fun decodeSegment(text: String): String =
        runCatching { URLDecoder.decode(text.replace("+", "%2B"), "UTF-8") }.getOrDefault("")
}

internal enum class MusicEqModelKind { HEADPHONES, SPEAKER }

/** One measured headphone or speaker that has a ready-made correction. */
internal data class MusicEqModel(
    val name: String,
    val detail: String,
    val kind: MusicEqModelKind,
    val path: List<String>
) {
    val key: String get() = kind.name + "/" + path.joinToString("/")
}
