package com.nuvio.tv.ui.screens.search

import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.stableKey

/** One kind of title in the results: everything the add-ons found for it, in one row. */
internal data class SearchGroup(
    /** "movie", "series", or an add-on's own type. */
    val type: String,
    val items: List<MetaPreview>,
    /** Which add-on each title came from, by its id: its page is opened there. */
    val addonOf: Map<String, String>,
    val sources: List<CatalogRow>
) {
    val canLoadMore: Boolean get() = sources.any { it.hasMore && !it.isLoading }
    val loading: Boolean get() = sources.any { it.isLoading }
}

private val SHARED_IDS = listOf("tt", "tmdb:", "tvdb:")

/** 0 the title itself, 1 starts with it, 2 has it somewhere, 3 found another way (an actor, another language). */
internal fun titleTier(name: String, query: String): Int {
    val n = name.trim().lowercase()
    val q = query.trim().lowercase()
    return when {
        n == q -> 0
        n.startsWith(q) -> 1
        q in n -> 2
        else -> 3
    }
}

/** [now] has the same answer that is in this row, perhaps with more after it. */
private fun SearchGroup.goesOnWith(now: List<CatalogRow>): Boolean = sources.any { old ->
    now.any { new ->
        new.stableKey() == old.stableKey() && new.items.size >= old.items.size && old.items.indices.all { new.items[it].id == old.items[it].id }
    }
}

/** What is on screen stays where it is and what came later goes after it, except the very title that was searched for. */
private fun inPlace(sorted: List<MetaPreview>, before: List<MetaPreview>, query: String): List<MetaPreview> {
    val at = before.withIndex().associate { (i, item) -> item.id to i }
    val (old, new) = sorted.partition { it.id in at }
    val exact = if (old.any { titleTier(it.name, query) == 0 }) emptyList() else new.filter { titleTier(it.name, query) == 0 }
    return exact + old.sortedBy { at.getValue(it.id) } + new.filter { it !in exact }
}

/**
 * The add-ons' rows as one row for each kind. The closest titles come first, then each add-on's own order in turn, and a
 * title that several add-ons have is shown once. With [before], the rows on screen, the posters already there don't move when
 * another add-on answers the same search.
 */
internal fun mergeSearchRows(rows: List<CatalogRow>, query: String, before: List<SearchGroup> = emptyList()): List<SearchGroup> {
    val real = rows.filter { row -> row.items.isNotEmpty() && !row.items.first().id.startsWith("__placeholder_") }
    return real.groupBy { it.apiType.lowercase() }.map { (type, sources) ->
        class Found(val item: MetaPreview, val base: String, val at: Int, val source: Int)
        val seen = HashSet<String>()
        val found = sources.flatMapIndexed { s, row -> row.items.mapIndexed { i, item -> Found(item, row.addonBaseUrl, i, s) } }
            .sortedWith(compareBy({ titleTier(it.item.name, query) }, { it.at }, { it.source }))
            .filter { f ->
                val year = f.item.releaseInfo?.take(4)?.takeIf { y -> y.length == 4 && y.all(Char::isDigit) }
                val same = if (year != null && SHARED_IDS.any { f.item.id.startsWith(it) }) "${f.item.name.trim().lowercase()}|$year" else null
                val newId = seen.add(f.item.id)
                val newTitle = same == null || seen.add(same)
                newId && newTitle
            }
        val items = found.map { it.item }
        val shown = before.firstOrNull { it.type == type && it.goesOnWith(sources) }
        SearchGroup(type, if (shown == null) items else inPlace(items, shown.items, query), found.associate { it.item.id to it.base }, sources)
    }.sortedBy { when (it.type) { "movie" -> 0; "series" -> 1; else -> 2 } }
}
