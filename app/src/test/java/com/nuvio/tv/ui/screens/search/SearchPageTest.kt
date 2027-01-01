package com.nuvio.tv.ui.screens.search

import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.livetv.ui.parseSearchOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPageTest {
    private fun title(id: String, name: String, year: String? = null, type: ContentType = ContentType.MOVIE) = MetaPreview(
        id = id, type = type, name = name, poster = null, posterShape = PosterShape.POSTER, background = null, logo = null, description = null,
        releaseInfo = year, imdbRating = null, genres = emptyList()
    )

    private fun row(addon: String, type: String, vararg items: MetaPreview, more: Boolean = false) = CatalogRow(
        addonId = addon, addonName = addon, addonBaseUrl = "base-$addon", catalogId = "search", catalogName = "Search",
        type = if (type == "movie") ContentType.MOVIE else ContentType.SERIES, rawType = type, items = items.toList(), hasMore = more
    )

    @Test fun oneRowForEachKind_moviesThenShowsThenTheRest() {
        val groups = mergeSearchRows(
            listOf(row("a", "anime", title("kitsu:1", "Heat")), row("a", "series", title("tt3", "Heat", type = ContentType.SERIES)), row("a", "movie", title("tt1", "Heat"))), "heat"
        )
        assertEquals(listOf("movie", "series", "anime"), groups.map { it.type })
    }

    @Test fun theClosestTitlesComeFirst_andEachOpensInItsOwnAddon() {
        val g = mergeSearchRows(
            listOf(
                row("a", "movie", title("tt1", "In the Heat of the Night", "1967"), title("tt2", "Heatwave", "2022")),
                row("b", "movie", title("tmdb:9", "Someone Else", "2001"), title("tmdb:949", "Heat", "1995"), more = true)
            ), "Heat "
        ).single()
        assertEquals(listOf("Heat", "Heatwave", "In the Heat of the Night", "Someone Else"), g.items.map { it.name })
        assertEquals("base-b", g.addonOf["tmdb:949"])
        assertEquals("base-a", g.addonOf["tt2"])
        assertTrue(g.canLoadMore)
    }

    @Test fun aTitleThatTwoAddonsHaveIsShownOnce_butNotTwoDifferentOnes() {
        val g = mergeSearchRows(
            listOf(
                row("a", "movie", title("tt1", "Heat", "1995"), title("tt5", "Heat", "1986")),
                row("b", "movie", title("tt1", "Heat", "1995"), title("tmdb:949", "Heat", "1995"), title("kitsu:7", "Heat", "1995"), title("tmdb:4", "Heat"))
            ), "heat"
        ).single()
        assertEquals(listOf("tt1", "tt5", "kitsu:7", "tmdb:4"), g.items.map { it.id }.sortedBy { listOf("tt1", "tt5", "kitsu:7", "tmdb:4").indexOf(it) })
        assertEquals(4, g.items.size)
    }

    @Test fun postersOnScreenStayWhereTheyAre_whenAnotherAddonAnswers() {
        val a = row("a", "movie", title("tt1", "Heatwave", "2022"), title("tt2", "In the Heat", "1967"))
        val first = mergeSearchRows(listOf(a), "heat")
        val b = row("b", "movie", title("tt3", "Heathers", "1989"), title("tt2", "In the Heat", "1967"))
        assertEquals(listOf("tt1", "tt2", "tt3"), mergeSearchRows(listOf(a, b), "heat", first).single().items.map { it.id })
        // The very title that was searched for isn't left at the end of a long row.
        val c = row("c", "movie", title("tt4", "Heat", "1995"))
        assertEquals(listOf("tt4", "tt1", "tt2"), mergeSearchRows(listOf(a, c), "heat", first).single().items.map { it.id })
        // Another search is sorted from the start.
        val next = row("a", "movie", title("tt2", "In the Heat", "1967"), title("tt3", "Heathers", "1989"))
        assertEquals(listOf("tt3", "tt2"), mergeSearchRows(listOf(next), "heath", first).single().items.map { it.id })
    }

    @Test fun rowsThatAreStillWaitingAreNotResults() {
        assertTrue(mergeSearchRows(listOf(row("a", "movie", title("__placeholder_1", " ")), row("b", "movie")), "heat").isEmpty())
    }

    @Test fun writingOnTheKeyboard() {
        assertEquals("", typeInto("", " "))
        assertEquals("die ", typeInto("die", " "))
        assertEquals("die h", typeInto("die ", "h"))
        assertEquals(MAX_QUERY, typeInto("a".repeat(MAX_QUERY), "b").length)
    }

    @Test fun onlyLettersOfARealKeyboardAreWritten() {
        assertEquals("a", letterOf('a'.code))
        assertEquals("ż", letterOf('ż'.code))
        assertNull(letterOf(0))
        assertNull(letterOf('\n'.code))
        assertNull(letterOf('`'.code or android.view.KeyCharacterMap.COMBINING_ACCENT))
    }

    @Test fun titlesComeFirstUnlessTheViewerChoseAnotherOrder() {
        assertEquals(listOf("catalog", "live", "ondemand"), parseSearchOrder(""))
        assertEquals(listOf("live", "catalog", "ondemand"), parseSearchOrder("live"))
        assertFalse(parseSearchOrder("ondemand,catalog,live").first() == "catalog")
    }
}
