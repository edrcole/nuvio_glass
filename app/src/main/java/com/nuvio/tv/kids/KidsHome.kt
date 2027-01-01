package com.nuvio.tv.kids

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.screens.home.ContinueWatchingItem
import com.nuvio.tv.ui.screens.home.GridItem
import com.nuvio.tv.ui.screens.home.HomeRow
import com.nuvio.tv.ui.screens.home.HomeUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.map

/** Home with only what a kids profile may see; untouched for any other profile. */
internal fun Flow<HomeUiState>.forKids(): Flow<HomeUiState> =
    combine(this, KidsProfiles.active, KidsProfiles.once) { state, _, _ -> state }.conflate().map {
        // Stamped with the rules it was checked against: Home draws it only while those are still the ones in force.
        val rules = KidsProfiles.now
        if (rules.on) kidsHome(it).copy(kidsRules = rules) else it
    }

private suspend fun kidsHome(state: HomeUiState): HomeUiState {
    suspend fun watching(list: List<ContinueWatchingItem>) = KidsRatings.keep(list) {
        when (it) {
            is ContinueWatchingItem.InProgress -> allows(it.progress.contentId, it.progress.contentType)
            is ContinueWatchingItem.NextUp -> allows(it.info.contentId, it.info.contentType)
        }
    }
    val rows = same(state.catalogRows) { KidsRatings.row(it) }
    val hero = if (state.heroItems.isEmpty()) state.heroItems else kidsHero(KidsRatings.titles(state.heroItems), rows)
    val cards = KidsRatings.titles(state.gridItems.mapNotNull { (it as? GridItem.Content)?.item }).toSet()
    return state.copy(
        catalogRows = rows,
        homeRows = same(state.homeRows) { r ->
            if (r is HomeRow.Catalog && r.row.addonId != com.nuvio.tv.livetv.home.HomeFilesRows.HOME_ADDON) KidsRatings.row(r.row).let { if (it === r.row) r else HomeRow.Catalog(it) } else r
        },
        heroItems = hero,
        gridItems = kidsGrid(state.gridItems, hero, cards),
        continueWatchingItems = watching(state.continueWatchingItems),
        upcomingItems = watching(state.upcomingItems),
        onDemandContinueWatchingItems = emptyList(),
        // These have their own row on the OneTube page, where the channels are checked.
        youtubeContinueWatchingItems = emptyList()
    )
}

/** The list itself when [change] changed nothing, so Home isn't drawn again for it. */
private inline fun <T> same(list: List<T>, change: (T) -> T): List<T> {
    val next = list.map { change(it) }
    return if (next.indices.all { next[it] === list[it] }) list else next
}

/** A Live TV row's channels in the profile in use. The row itself takes a moment to follow a switch to a kids profile. */
@Composable
internal fun kidsChannels(entries: List<LiveTvViewModel.HomeRowEntry>): List<LiveTvViewModel.HomeRowEntry> {
    val kids by KidsProfiles.active.collectAsState()
    return remember(entries, kids) { if (kids.on) entries.filter { it.channel.key in kids.live } else entries }
}

private const val HERO = 7
private val KIDS_GENRES = setOf("animation", "family", "kids", "children")

private fun forChildren(title: MetaPreview) = title.genres.any { it.lowercase() in KIDS_GENRES }

/** The turning titles at the top: made for children first, and filled up from the rows when most of them were left out. */
internal fun kidsHero(allowed: List<MetaPreview>, rows: List<CatalogRow>): List<MetaPreview> =
    (allowed + rows.flatMap { it.items }.filter { !it.background.isNullOrBlank() })
        .distinctBy { it.id }.sortedByDescending(::forChildren).take(HERO)

/** The poster grid with only the [cards] that may be shown; a heading or See All with nothing left goes too. */
internal fun kidsGrid(grid: List<GridItem>, hero: List<MetaPreview>, cards: Set<MetaPreview>): List<GridItem> {
    val out = ArrayList<GridItem>(grid.size)
    var heading: GridItem? = null
    var any = false
    for (item in grid) when (item) {
        is GridItem.Hero -> if (hero.isNotEmpty()) out += item.copy(items = hero)
        is GridItem.SectionDivider -> { heading = item; any = false }
        is GridItem.Content -> if (item.item in cards) {
            heading?.let(out::add)
            heading = null
            any = true
            out += item
        }
        is GridItem.SeeAll -> if (any) out += item
        else -> out += item
    }
    return out
}
