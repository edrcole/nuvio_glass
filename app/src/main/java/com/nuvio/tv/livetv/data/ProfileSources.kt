package com.nuvio.tv.livetv.data

import com.nuvio.tv.livetv.model.EpgSource
import com.nuvio.tv.livetv.model.PlaylistSource

/** How playlists and guides go from one profile to another. Nothing here reads or writes storage. */
internal object ProfileSources {

    /**
     * [from]'s playlists, then those only [to] had. The same playlist added separately on both
     * counts once, under [from]'s id: the favorites copied along point to that one. The 24/7
     * playlist is one per profile, so its channels are put together.
     */
    fun playlists(from: List<PlaylistSource>, to: List<PlaylistSource>): List<PlaylistSource> {
        val ids = from.mapTo(HashSet()) { it.id }
        val keys = from.mapTo(HashSet(), ::key)
        val own247 = to.firstOrNull { it.id == SeriesChannels.AGGREGATE_ID }
        return from.map { s ->
            if (s.id != SeriesChannels.AGGREGATE_ID || own247 == null) s
            else s.copy(seriesEntries = SeriesChannels.parseEntries(s.seriesEntries).fold(own247.seriesEntries, SeriesChannels::withEntry))
        } + to.filter { it.id !in ids && key(it) !in keys }
    }

    fun guides(from: List<EpgSource>, to: List<EpgSource>): List<EpgSource> {
        val ids = from.mapTo(HashSet()) { it.id }
        val urls = from.mapTo(HashSet()) { it.url.trim() }
        return from + to.filter { it.id !in ids && it.url.trim() !in urls }
    }

    /** What changed from [before] to [after] on one profile, done to the list of one matched with it. */
    fun mirrorPlaylists(
        before: List<PlaylistSource>, after: List<PlaylistSource>, mate: List<PlaylistSource>, mateHasOwn247: Boolean
    ): List<PlaylistSource> {
        val was = before.firstOrNull { it.id == SeriesChannels.AGGREGATE_ID }
        val now = after.firstOrNull { it.id == SeriesChannels.AGGREGATE_ID }
        return mirror(before, after, mate, PlaylistSource::id) { mine, changed ->
            if (mine.id != SeriesChannels.AGGREGATE_ID) changed
            else {
                // Only the 24/7 channels added or taken out: the mate may have others.
                val kept = SeriesChannels.withoutEntries(mine.seriesEntries, was?.let(SeriesChannels::entryIds).orEmpty())
                val entries = SeriesChannels.parseEntries(now?.seriesEntries.orEmpty()).fold(kept, SeriesChannels::withEntry)
                if (changed != null) changed.copy(seriesEntries = entries)
                else mine.copy(seriesEntries = entries).takeIf { mateHasOwn247 || SeriesChannels.entryIds(it).isNotEmpty() }
            }
        }
    }

    fun mirrorGuides(before: List<EpgSource>, after: List<EpgSource>, mate: List<EpgSource>): List<EpgSource> =
        mirror(before, after, mate, EpgSource::id) { _, changed -> changed }

    /** [apply] gives a mate's entry that was changed (or, with null, removed) its new value. */
    private fun <T> mirror(before: List<T>, after: List<T>, mate: List<T>, id: (T) -> String, apply: (T, T?) -> T?): List<T> {
        val old = before.associateBy(id)
        val new = after.associateBy(id)
        val mateIds = mate.mapTo(HashSet(), id)
        val out = mate.mapNotNull { m ->
            val key = id(m)
            when {
                key !in old || old[key] == new[key] -> m
                else -> apply(m, new[key])
            }
        } + after.filter { id(it) !in old && id(it) !in mateIds }
        // The same list on both: a new order goes along too.
        val order = after.map(id)
        return if (out.mapTo(HashSet(), id) == order.toSet()) out.sortedBy { order.indexOf(id(it)) } else out
    }

    private fun key(s: PlaylistSource): String = when {
        s.isStalker -> "stalker|${s.stalkerConfig?.portalUrl}|${s.stalkerConfig?.mac}"
        s.xtreamServer.isNotBlank() -> "xtream|${s.xtreamServer.trim().trimEnd('/')}|${s.xtreamUsername}|${s.xtreamPassword}"
        s.url.isNotBlank() -> "url|${s.sourceType}|${s.url.trim()}|${s.addonType}|${s.addonCatalog}"
        else -> "id|${s.id}"
    }
}
