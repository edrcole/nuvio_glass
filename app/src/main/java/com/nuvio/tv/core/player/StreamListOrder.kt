package com.nuvio.tv.core.player

import com.nuvio.tv.domain.model.DebridStreamLanguage
import com.nuvio.tv.domain.model.DebridStreamPreferences
import com.nuvio.tv.domain.model.Stream

/**
 * "Best quality first" for the source list: the order Best quality auto-play uses, worked out once for
 * all links that arrived, then applied to whichever view is shown (All, or one source). Links the rules
 * leave out aren't listed; a view made only of such links shows them all, ranked.
 */
class StreamListOrder private constructor(
    private val position: Map<String, Int>,
    private val hidden: Set<String>,
    private val places: Map<String, Place>,
    private val troubleVersion: Int,
    private val keyOf: (Stream) -> String
) {
    /** How a link did in the ranking: [sink] first (lower is better), then [score] (higher is better). */
    data class Place(val sink: Int, val score: Double)

    fun placeOf(stream: Stream): Place? = places[keyOf(stream)]

    fun apply(streams: List<Stream>): List<Stream> {
        val keyed = streams.map { it to keyOf(it) }
        val kept = keyed.filter { (_, key) -> key !in hidden }.ifEmpty { keyed }
        return kept.sortedBy { (_, key) -> position[key] ?: Int.MAX_VALUE }.map { it.first }
    }

    /** False once a link let this TV down after the ranking was made: that link would keep its old place. */
    fun covers(streams: List<Stream>): Boolean = troubleVersion == StreamTroubleStore.version && streams.all { keyOf(it) in position }

    companion object {
        fun of(
            streams: List<Stream>,
            rules: DebridStreamPreferences?,
            lowQuality: LowQualityGroups,
            runtimeMinutes: Int? = null,
            audioLanguages: Set<DebridStreamLanguage> = emptySet(),
            keyOf: (Stream) -> String
        ): StreamListOrder {
            val troubleVersion = StreamTroubleStore.version
            val order = StreamQualityRank.order(streams, rules, lowQuality, runtimeMinutes, audioLanguages)
            val position = HashMap<String, Int>(streams.size * 2)
            val places = HashMap<String, Place>(streams.size * 2)
            order.bestFirst.forEachIndexed { rank, index ->
                val key = keyOf(streams[index])
                position.putIfAbsent(key, rank)
                places.putIfAbsent(key, Place(order.sinks[index], order.scores[index]))
            }
            val hidden = order.hidden.mapTo(HashSet()) { keyOf(streams[it]) }
            return StreamListOrder(position, hidden, places, troubleVersion, keyOf)
        }
    }
}
