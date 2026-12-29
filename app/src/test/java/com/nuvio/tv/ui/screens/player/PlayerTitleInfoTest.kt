package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.domain.model.MetaCastMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerTitleInfoTest {
    private fun person(name: String, role: String? = null, photo: String? = null, id: Int? = null) =
        MetaCastMember(name = name, character = role, photo = photo, tmdbId = id)

    @Test
    fun `someone who directs and acts is shown once with both roles`() {
        val people = titleInfoPeople(
            cast = listOf(person("Ann Lee", "Captain", "a.jpg", 1), person("Bo Kim", "Pilot", "b.jpg", 2)),
            crew = listOf(person("Ann Lee", "Director", null, 1), person("Ann Lee", "Writer", null, 1)),
            tmdbCast = emptyList()
        )
        assertEquals(listOf("Ann Lee", "Bo Kim"), people.map { it.name })
        assertEquals("Director, Writer, Captain", people.first().character)
        assertEquals("a.jpg", people.first().photo)
    }

    @Test
    fun `two people with the same name stay apart when their ids differ`() {
        val people = mergeRepeatedPeople(listOf(person("Sam Roe", "A", id = 1), person("Sam Roe", "B", id = 2)))
        assertEquals(2, people.size)
    }

    @Test
    fun `a cast of plain names is replaced by the one with photos`() {
        val people = titleInfoPeople(
            cast = listOf(person("Ann Lee")),
            crew = emptyList(),
            tmdbCast = listOf(person("Ann Lee", "Captain", "a.jpg", 1), person("Bo Kim", "Pilot", "b.jpg", 2))
        )
        assertEquals(listOf(1, 2), people.map { it.tmdbId })
    }

    @Test
    fun `an add-on cast with photos is kept and only filled in`() {
        val people = titleInfoPeople(
            cast = listOf(person("Ann Lee", null, "own.jpg"), person("Cy Orr", "Cook")),
            crew = emptyList(),
            tmdbCast = listOf(person("ann lee", "Captain", "a.jpg", 1))
        )
        assertEquals(listOf("Ann Lee", "Cy Orr"), people.map { it.name })
        assertEquals("own.jpg", people[0].photo)
        assertEquals("Captain", people[0].character)
        assertEquals(1, people[0].tmdbId)
    }

    @Test
    fun `facts fill gaps and leave out an unknown length`() {
        val facts = TitleInfoFacts(year = "2024", runtime = "0")
            .orElse(TitleInfoFacts(year = "1999", genres = listOf("Drama", "War")))
        assertTrue(facts.line().startsWith("2024"))
        assertTrue(facts.line().endsWith("Drama, War"))
        assertFalse(facts.line().contains("0m"))
        assertTrue(TitleInfoFacts(runtime = "142 min").line() == "2h 22m")
    }

    @Test
    fun `the panel is only offered when it has something to show`() {
        val movie = PlayerUiState(contentType = "movie", description = "A story.", showLoadingOverlay = false)
        assertTrue(movie.titleInfoAvailable)
        assertFalse(movie.copy(description = null).titleInfoAvailable)
        assertTrue(movie.copy(description = null, castMembers = listOf(person("Ann Lee"))).titleInfoAvailable)
        assertFalse(movie.copy(contentType = "youtube").titleInfoAvailable)
        assertFalse(movie.copy(isLive = true).titleInfoAvailable)
        assertFalse(movie.copy(error = "x").titleInfoAvailable)
        assertFalse(movie.copy(showLoadingOverlay = true).titleInfoAvailable)
        assertFalse(movie.copy(deadLinkCardVisible = true).titleInfoAvailable)
    }

    @Test
    fun `the end recommendation waits while the panel is open`() {
        assertTrue(PlayerUiState(showTitleInfo = true).blocksPostPlayRecommendation())
    }
}
