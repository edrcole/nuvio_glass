package com.nuvio.tv.core.player

import com.nuvio.tv.core.debrid.DirectDebridStreamFilter.StreamFacts
import com.nuvio.tv.domain.model.DebridStreamAudioTag
import com.nuvio.tv.domain.model.DebridStreamEncode
import com.nuvio.tv.domain.model.DebridStreamLanguage
import com.nuvio.tv.domain.model.DebridStreamQuality
import com.nuvio.tv.domain.model.DebridStreamVisualTag
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamDebridCacheState
import com.nuvio.tv.ui.screens.settings.MemoryBudget
import kotlin.math.log2
import kotlin.math.min

/**
 * "Play best for this device": one score per link, ported from Nuvio Enhanced's SmartStreamRanking
 * (same weights, same bitrate sweet spot, same 4K, HEVC/AV1 and HDR rules). What this box can show
 * comes from [PlaybackDeviceSupport] (decoders and screen) instead of Enhanced's device profile.
 * Higher is better; the caller breaks ties by the incoming order.
 */
internal object DeviceMatchScore {
    /** The length used for the bitrate check when the title's own isn't known. */
    private const val DEFAULT_RUNTIME_MINUTES = 120
    /** No disc or web release is near this: such a size belongs to a whole season, not to this episode. */
    private const val IMPOSSIBLE_MBPS = 160.0
    private const val HEAVY_4K_MBPS = 40.0
    private const val OTHER_LANGUAGE = 25.0

    /** The most lines this box plays comfortably: 4K only when its decoders take a 4K picture. */
    fun maxComfortableLines(): Int = if (PlaybackDeviceSupport.decodes4k) 2160 else 1080

    /** The speed this link needs, from its size and the title's length; null when the size is unknown or isn't this title's own. */
    fun neededMbps(sizeBytes: Long?, runtimeMinutes: Int?): Double? {
        val seconds = (runtimeMinutes?.takeIf { it > 0 } ?: DEFAULT_RUNTIME_MINUTES) * 60
        return sizeBytes?.takeIf { it > 0L }?.let { it * 8.0 / seconds / 1_000_000.0 }?.takeIf { it < IMPOSSIBLE_MBPS }
    }

    /** Whether the debrid service has the file ready; null when nobody checked. */
    fun isCached(stream: Stream): Boolean? = stream.clientResolve?.isCached ?: when (stream.debridCacheStatus?.state) {
        StreamDebridCacheState.CACHED -> true
        StreamDebridCacheState.NOT_CACHED -> false
        else -> null
    }

    /** What this source gave on this TV, else the last speed test; null when neither is known. */
    fun measuredMbps(stream: Stream): Double? = StreamThroughputStore.mbpsFor(stream.addonName) ?: StreamThroughputStore.baselineMbps()

    /** Known to need more speed than there is. False when either isn't known. */
    fun isTooHeavy(stream: Stream, facts: StreamFacts, runtimeMinutes: Int?): Boolean =
        isTooHeavy(neededMbps(facts.size, runtimeMinutes), measuredMbps(stream))

    internal fun isTooHeavy(needed: Double?, measured: Double?): Boolean = needed != null && measured != null && needed > measured

    /** Only labeled with languages that aren't wanted. A link without a label, or with several languages, may well have the right one. */
    fun isOtherLanguage(languages: Collection<DebridStreamLanguage>, wanted: Set<DebridStreamLanguage>): Boolean =
        wanted.isNotEmpty() && languages.isNotEmpty() &&
            languages.none { it in wanted || it == DebridStreamLanguage.MULTI || it == DebridStreamLanguage.UNKNOWN }

    /** [audioLanguages]: what the viewer listens to, used when the Quality rules name no language. */
    fun score(
        stream: Stream, facts: StreamFacts, runtimeMinutes: Int? = null, audioLanguages: Set<DebridStreamLanguage> = emptySet()
    ): Double {
        val maxLines = maxComfortableLines()
        val lines = facts.resolution.value.takeIf { it > 0 }
        var score = 0.0

        // Instant: cached on a debrid service, or a direct link that plays straight away.
        val cached = isCached(stream)
        score += when {
            cached == true -> 40.0
            cached == false -> 0.0
            // A plain link nobody checked can be a placeholder that plays but isn't the film (a debrid
            // "Not ready yet" video): below a link confirmed cached, above one that's unknown.
            stream.clientResolve == null && stream.url != null -> 20.0
            else -> 15.0
        }

        // Sharpest picture this box can show; a picture above what it plays comfortably is penalised.
        // On a 4K box the picture size is the first thing that counts: 4K beats 1080p by more than any
        // other single rule, so a playable 4K link is picked over a 1080p one.
        score += if (lines == null) 15.0 else 80.0 * min(lines, maxLines).toDouble() / maxLines
        if (lines != null && lines > maxLines) score -= 60.0

        // Bitrate: inside the sweet spot for this picture size is best; far above it costs points.
        val mbps = neededMbps(facts.size, runtimeMinutes)
        val (low, high) = sweetSpotMbps(maxLines)
        score += when {
            mbps == null -> 4.0
            mbps < low -> 10.0 * mbps / low
            mbps <= high -> 10.0
            // A remux's size costs a few points, not the whole picture: a 4K link stays above a 1080p one.
            else -> 10.0 - min(4.0, 10.0 * log2(mbps / high))
        }

        // Throughput: how fast this source has actually delivered data on this TV (learned while playing).
        // A film needing more than that source gives is penalised; one with headroom gets a small bonus.
        // A source not played yet uses the line speed from the last speed test, while that's recent.
        val measured = measuredMbps(stream)
        if (measured != null && mbps != null) {
            score += when {
                mbps > measured -> -15.0
                mbps > measured * 0.7 -> -5.0
                else -> 4.0
            }
        }

        score += when (facts.encode) {
            DebridStreamEncode.AV1 -> when {
                PlaybackDeviceSupport.hardwareAv1 -> 6.0
                lines != null && lines >= 2160 -> -50.0
                else -> -30.0
            }
            DebridStreamEncode.HEVC -> if (PlaybackDeviceSupport.hardwareHevc) 6.0 else -30.0
            DebridStreamEncode.AVC -> 4.0
            DebridStreamEncode.XVID, DebridStreamEncode.DIVX -> -5.0
            DebridStreamEncode.UNKNOWN -> 0.0
        }

        // HDR formats only count on a screen that can show them (as Enhanced does).
        val tags = facts.visualTags
        val dolby = tags.any { it == DebridStreamVisualTag.DV_ONLY || it == DebridStreamVisualTag.DV || it == DebridStreamVisualTag.HDR_DV }
        if (PlaybackDeviceSupport.hdrScreen) {
            score += when {
                dolby && PlaybackDeviceSupport.dolbyVisionScreen -> 22.0
                DebridStreamVisualTag.DV_ONLY in tags -> -10.0
                DebridStreamVisualTag.HDR10_PLUS in tags -> 18.0
                tags.any {
                    it == DebridStreamVisualTag.HDR10 || it == DebridStreamVisualTag.HDR ||
                        it == DebridStreamVisualTag.HDR_ONLY || it == DebridStreamVisualTag.HLG ||
                        it == DebridStreamVisualTag.HDR_DV
                } -> 14.0
                else -> 0.0
            }
        }

        // A huge file on a low-memory box is heavy to play.
        if (MemoryBudget.isLowRamTier && lines != null && lines >= 2160) {
            val heavy = facts.quality == DebridStreamQuality.BLURAY_REMUX || (mbps != null && mbps > HEAVY_4K_MBPS)
            if (heavy) score -= 20.0
        }

        score += when (facts.quality) {
            DebridStreamQuality.BLURAY_REMUX, DebridStreamQuality.BLURAY, DebridStreamQuality.WEB_DL -> 6.0
            DebridStreamQuality.WEBRIP -> 3.0
            DebridStreamQuality.HDTV, DebridStreamQuality.HDRIP, DebridStreamQuality.HD_RIP, DebridStreamQuality.DVDRIP -> 1.0
            DebridStreamQuality.UNKNOWN -> 2.0
            DebridStreamQuality.CAM, DebridStreamQuality.TS, DebridStreamQuality.TC, DebridStreamQuality.SCR -> -100.0
        }

        score += audioScore(facts.audioTags, PlaybackDeviceSupport.surround())

        // Didn't start, or kept buffering, on this TV lately.
        score -= StreamTroubleStore.penalty(stream)
        score -= StreamTroubleStore.addonPenalty(stream.addonName)

        // Your first preferred language is best; any other you listed comes next.
        score += when (facts.languageRank) {
            0 -> 30.0
            in 1 until Int.MAX_VALUE -> 20.0
            else -> 0.0
        }
        if (isOtherLanguage(facts.languages, audioLanguages)) score -= OTHER_LANGUAGE

        return score
    }

    /**
     * Sound this setup plays as it is counts most. Always a small part of the score: it picks between links
     * with the same picture. [output] is null when what the TV or soundbar takes can't be told.
     */
    internal fun audioScore(tags: Collection<DebridStreamAudioTag>, output: PlaybackDeviceSupport.Surround?): Double {
        val audio = tags.filter { it != DebridStreamAudioTag.UNKNOWN }
        if (audio.isEmpty()) return 0.0
        val dolby = audio.any { it == DebridStreamAudioTag.ATMOS || it == DebridStreamAudioTag.DD_PLUS || it == DebridStreamAudioTag.DD }
        if (output == null) return if (dolby) 3.0 else 1.0
        val atmos = DebridStreamAudioTag.ATMOS in audio
        val trueHd = DebridStreamAudioTag.TRUEHD in audio
        val dts = audio.any {
            it == DebridStreamAudioTag.DTS || it == DebridStreamAudioTag.DTS_HD || it == DebridStreamAudioTag.DTS_HD_MA ||
                it == DebridStreamAudioTag.DTS_ES || it == DebridStreamAudioTag.DTS_X
        }
        return when {
            trueHd && output.trueHd -> if (atmos) 7.0 else 6.0
            dolby && output.dolby -> when {
                // Atmos inside a TrueHD track this output doesn't take: no Atmos is heard.
                atmos && !trueHd -> 6.0
                atmos -> 3.0
                else -> 4.0
            }
            dts && output.dts -> 4.0
            else -> 1.0
        }
    }

    /** Bitrate (Mbps) that looks right for this many lines, as Enhanced's target table. */
    private fun sweetSpotMbps(lines: Int): Pair<Double, Double> = when {
        lines <= 800 -> 1.5 to 5.0
        lines <= 1300 -> 4.0 to 12.0
        lines <= 1700 -> 6.0 to 25.0
        else -> 12.0 to 40.0
    }
}
