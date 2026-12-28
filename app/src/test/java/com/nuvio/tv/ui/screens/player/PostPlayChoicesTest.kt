package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.curio.contract.CurioPick
import com.nuvio.tv.core.curio.contract.CurioTitleKind
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PostPlayChoicesTest {
    private fun similar(id: String, name: String = id, year: String? = "2020") = MetaPreview(
        id = id, type = ContentType.MOVIE, name = name, poster = null, posterShape = PosterShape.POSTER,
        background = null, logo = null, description = null, releaseInfo = year, imdbRating = 7f, genres = emptyList()
    )

    private fun pick(id: String, name: String = id, genre: String = "Drama", year: Int? = 2021) = CurioPick(
        key = "movie:$id", metaId = id, metaType = "movie", kind = CurioTitleKind.Movie, title = name, year = year,
        poster = null, backdrop = null, logo = null, overview = null, runtimeMinutes = null, genres = listOf(genre),
        rating = 8f, certification = null, reason = "Because of $id", reasonTitleKey = null, isDiscovery = false,
        scoreParts = emptyList(), trailerHint = null
    )

    private fun ids(choices: List<PostPlayChoice>) = choices.map { it.title.id }

    @Test
    fun `offers three, taking turns between similar titles and Curio`() {
        val choices = choosePostPlayTitles(listOf("a", "b", "c").map { similar(it) }, listOf("x", "y").map { pick(it) }, emptyList())
        assertEquals(listOf("a", "x", "b"), ids(choices))
        assertNull(choices[0].reason)
        assertEquals("Because of x", choices[1].reason)
        assertNull(choices[1].title.imdbRating)
    }

    @Test
    fun `a title on both lists goes first and only once`() {
        val choices = choosePostPlayTitles(listOf(similar("a"), similar("b")), listOf(pick("x"), pick("b")), emptyList())
        assertEquals(listOf("b", "a", "x"), ids(choices))
        assertEquals("Because of b", choices[0].reason)
    }

    @Test
    fun `the same film under another id counts as the same`() {
        assertTrue(similar("tmdb:5", "Heat", "1995").sameTitleAs(similar("tt5", "heat", "1995-12-15")))
        val choices = choosePostPlayTitles(listOf(similar("tmdb:5", "Heat", "1995")), listOf(pick("tt5", "Heat", year = 1995)), emptyList())
        assertEquals(1, choices.size)
    }

    @Test
    fun `Curio titles of the same genre go first`() {
        val choices = choosePostPlayTitles(emptyList(), listOf(pick("x"), pick("y", genre = "Horror")), listOf("horror"))
        assertEquals(listOf("y", "x"), ids(choices))
    }

    @Test
    fun `either list alone is enough`() {
        assertEquals(3, choosePostPlayTitles(listOf("a", "b", "c", "d").map { similar(it) }, emptyList(), emptyList()).size)
        assertEquals(2, choosePostPlayTitles(emptyList(), listOf(pick("x"), pick("y")), emptyList()).size)
        assertTrue(choosePostPlayTitles(emptyList(), emptyList(), emptyList()).isEmpty())
    }
}
