package com.nuvio.tv.livetv.player

import com.nuvio.tv.data.repository.SkipInterval
import com.nuvio.tv.livetv.data.SeriesEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MovieCreditsTest {
    private val credits = SkipInterval(6_000.0, 6_300.0, "movie-credits", "introdb")
    private val scene = SkipInterval(6_300.0, 6_400.0, "post-credits", "introdb")

    @Test
    fun `offered only while the credits run`() {
        assertNull(MovieCredits.offer("c", listOf(credits), 5_999_000L, 6_302_000L))
        assertEquals(CreditsOffer("c", null), MovieCredits.offer("c", listOf(credits), 6_000_000L, 6_302_000L))
        assertNull(MovieCredits.offer("c", listOf(credits), 6_300_000L, 6_302_000L))
        assertNull(MovieCredits.offer("c", emptyList(), 6_100_000L, 6_302_000L))
    }

    @Test
    fun `a scene after the credits is not skipped`() {
        assertEquals(6_300_000L, MovieCredits.offer("c", listOf(credits, scene), 6_100_000L, 6_410_000L)?.sceneStartMs)
        // A good stretch of the file is left after the credits: probably a scene too.
        assertEquals(6_300_000L, MovieCredits.offer("c", listOf(credits), 6_100_000L, 6_400_000L)?.sceneStartMs)
    }

    @Test
    fun `other kinds of times are left alone`() {
        val outro = credits.copy(type = "outro")
        assertNull(MovieCredits.offer("c", listOf(outro), 6_100_000L, 6_302_000L))
    }

    @Test
    fun `movies are told apart from episodes`() {
        val movie = SeriesEpisode("tt1", null, null, "A film", 1L, parentType = "movie")
        assertTrue(MovieCredits.isMovie(movie))
        assertTrue(MovieCredits.isMovie(movie.copy(parentType = "")))
        assertFalse(MovieCredits.isMovie(movie.copy(parentType = "series", season = 1, episode = 1)))
        assertFalse(MovieCredits.isMovie(movie.copy(parentType = "series")))
    }
}
