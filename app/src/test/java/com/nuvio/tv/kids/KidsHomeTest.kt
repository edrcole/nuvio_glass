package com.nuvio.tv.kids

import com.nuvio.tv.core.sync.unsentProfiles
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.screens.home.GridItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KidsHomeTest {
    private fun title(id: String, vararg genres: String, art: String? = "art") = MetaPreview(
        id = id, type = ContentType.MOVIE, name = id, poster = null, posterShape = PosterShape.POSTER, background = art,
        logo = null, description = null, releaseInfo = null, imdbRating = null, genres = genres.toList()
    )

    private fun row(vararg items: MetaPreview) = CatalogRow(
        addonId = "a", addonName = "a", addonBaseUrl = "a", catalogId = "c", catalogName = "c", type = ContentType.MOVIE, items = items.toList()
    )

    private fun heading(name: String) = GridItem.SectionDivider(name, name, "a", "a", "movie")
    private fun card(t: MetaPreview) = GridItem.Content(t, "a", "c", "c")
    private val all = GridItem.SeeAll("c", "a", "a", "movie")

    @Test
    fun `the turning titles are filled up from the rows, made for children first`() {
        val rows = listOf(row(title("cartoon", "Animation"), title("plain", "Drama"), title("no art", "Family", art = null), title("hero", "Drama")))
        assertEquals(listOf("cartoon", "hero", "plain"), kidsHero(listOf(title("hero", "Drama")), rows).map { it.id })
        assertEquals(7, kidsHero(emptyList(), listOf(row(*Array(20) { title("t$it") }))).size)
        assertTrue(kidsHero(emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun `the poster grid keeps only what may be shown`() {
        val ok = title("ok")
        val no = title("no")
        val grid = listOf(GridItem.Hero(listOf(no)), heading("one"), card(no), all, heading("two"), card(ok), card(no), all, GridItem.LiveRow("live", "Live"))
        assertEquals(
            listOf(GridItem.Hero(listOf(ok)), heading("two"), card(ok), all, GridItem.LiveRow("live", "Live")),
            kidsGrid(grid, listOf(ok), setOf(ok))
        )
        assertEquals(listOf(GridItem.LiveRow("live", "Live")), kidsGrid(grid, emptyList(), emptySet()))
    }

    @Test
    fun `a profile that never reached the account is kept, a deleted one is not`() {
        fun p(id: Int, name: String = "$id") = UserProfile(id = id, name = name, avatarColorHex = "#fff")
        val here = listOf(p(1), p(2), p(3), p(4, "mine"))
        assertEquals(listOf(3), unsentProfiles(setOf(3, 4), here, listOf(p(1), p(4, "other"))).map { it.id })
        assertTrue(unsentProfiles(emptySet(), here, listOf(p(1))).isEmpty())
    }
}
