package com.nuvio.tv.core.player

import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.domain.model.DebridStreamLanguage
import com.nuvio.tv.domain.model.DebridStreamPreferences
import com.nuvio.tv.domain.model.DebridStreamResolution
import com.nuvio.tv.domain.model.DebridStreamVisualTag
import com.nuvio.tv.domain.model.Stream

/**
 * Best-first order of links from every source, by the Quality rules. Idea from Nuvio Arc (GPL-3).
 *
 * Kept: links that pass the "Never" rules and the "Only" rules; if none do, those that pass "Never";
 * if none do, all of them (a pick is always possible). Then, best first:
 * playable on this box ??? not a low-quality group (when set to push down) ??? resolution ??? source
 * (Remux, BluRay, WEB???) ??? trusted release group ??? HDR / Dolby Vision ??? audio ??? channels ??? codec ???
 * bigger file ??? MKV. Ties keep the incoming (source) order.
 */
object StreamQualityRank {

    private val MKV = Regex("\\.mkv\\b|\\bmkv\\b", RegexOption.IGNORE_CASE)

    /**
     * [sinks] and [scores] are per link, by its place in the list that was ranked: a link with a higher sink
     * always comes after one with a lower sink, whatever their scores.
     */
    data class Order(
        val bestFirst: List<Int>,
        val hidden: Set<Int>,
        val sinks: IntArray = IntArray(0),
        val scores: DoubleArray = DoubleArray(0)
    )

    fun rank(
        streams: List<Stream>,
        rules: DebridStreamPreferences? = null,
        lowQuality: LowQualityGroups = LowQualityGroups.PUSH_DOWN
    ): List<Stream> {
        if (streams.size <= 1) return streams
        val order = order(streams, rules, lowQuality)
        return order.bestFirst.filter { it !in order.hidden }.map(streams::get)
    }

    /** Every link's place, with the ones the rules leave out reported in [Order.hidden]. */
    fun order(
        streams: List<Stream>,
        rules: DebridStreamPreferences? = null,
        lowQuality: LowQualityGroups = LowQualityGroups.PUSH_DOWN,
        runtimeMinutes: Int? = null,
        audioLanguages: Set<DebridStreamLanguage> = emptySet()
    ): Order {
        val effective = rules ?: QualityRules.DEFAULT
        val facts = streams.map { DirectDebridStreamFilter.factsFor(it, effective) }
        // A language named in the rules is the one that counts.
        val listened = if (effective.preferredLanguages.isEmpty()) audioLanguages else emptySet()
        val lq = BooleanArray(streams.size) { QualityRules.isLowQualityGroup(facts[it].releaseGroup) }
        val passNever = streams.indices.filter {
            DirectDebridStreamFilter.passesExclusionFilters(facts[it], effective) &&
                !(lowQuality == LowQualityGroups.HIDE && lq[it])
        }
        val passOnly = passNever.filter { DirectDebridStreamFilter.passesRequirementFilters(facts[it], effective) }
        val kept = passOnly.ifEmpty { passNever }.ifEmpty { streams.indices.toList() }.toHashSet()
        val sinks = IntArray(streams.size) { i ->
            var s = 0
            if (!dolbyVisionOkHere(facts[i])) s += 2
            // Above what this box decodes (4K on a 1080p-only box): kept in the list, but always after the links it can play.
            if (facts[i].resolution == DebridStreamResolution.P2160 && !PlaybackDeviceSupport.decodes4k) s += 4
            if (lowQuality == LowQualityGroups.PUSH_DOWN && lq[i]) s += 1
            s
        }
        val scores = DoubleArray(streams.size) { DeviceMatchScore.score(streams[it], facts[it], runtimeMinutes, listened) }
        val mkv = IntArray(streams.size) { if (isMkv(streams[it])) 1 else 0 }
        val sorted = streams.indices.sortedWith(
            compareBy<Int> { sinks[it] }
                .thenByDescending { scores[it] }
                .thenBy { facts[it].resolutionRank }
                .thenBy { facts[it].qualityRank }
                .thenBy { facts[it].groupRank }
                .thenBy { facts[it].visualRank }
                .thenBy { facts[it].audioRank }
                .thenBy { facts[it].channelRank }
                .thenBy { facts[it].encodeRank }
                .thenByDescending { facts[it].size ?: -1L }
                .thenByDescending { mkv[it] }
        )
        return Order(sorted, streams.indices.filterTo(HashSet()) { it !in kept }, sinks, scores)
    }

    /** A Dolby Vision-only link on a screen without Dolby Vision goes to the bottom; the rest is scored by [DeviceMatchScore]. */
    private fun dolbyVisionOkHere(facts: DirectDebridStreamFilter.StreamFacts): Boolean =
        DebridStreamVisualTag.DV_ONLY !in facts.visualTags || PlaybackDeviceSupport.dolbyVisionScreen

    private fun isMkv(stream: Stream): Boolean {
        val text = listOfNotNull(stream.behaviorHints?.filename, stream.url, stream.name, stream.title).joinToString(" ")
        return MKV.containsMatchIn(text)
    }
}
