package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MovieCreditsChapterTest {
    private val film = 109 * 60_000L

    private fun numbered(lastStartMs: Long, lastTitle: String? = "Chapter 5") =
        (0 until 4).map { PlayerChapter(it * 20 * 60_000L, "Chapter ${it + 1}") } + PlayerChapter(lastStartMs, lastTitle)

    @Test fun `the last numbered chapter near the end is the credits`() {
        val start = film - 7 * 60_000L
        for (title in listOf("Chapter 5", "05", null, "01:42:00.000", "Scene 5")) {
            assertEquals(start, creditsStartFromChapters(numbered(start, title), film))
        }
    }

    @Test fun `a last chapter that is too early, too short or has a name of its own is not`() {
        assertNull(creditsStartFromChapters(numbered(film - 20 * 60_000L), film))
        assertNull(creditsStartFromChapters(numbered(film - 20_000L), film))
        assertNull(creditsStartFromChapters(numbered(film - 7 * 60_000L, "Epilogue"), film))
        assertNull(creditsStartFromChapters(numbered(film - 3 * 60_000L, "Post-Credits Scene"), film))
    }

    @Test fun `a chapter named for the credits wins over the last one`() {
        val credits = film - 9 * 60_000L
        for (title in listOf("End Credits", "Credits", "End Titles", "Chapter 5: Credits")) {
            assertEquals(credits, creditsStartFromChapters(numbered(credits, title) + PlayerChapter(film - 2 * 60_000L, "Chapter 6"), film))
        }
    }

    @Test fun `opening credits and short videos do not count`() {
        assertNull(creditsStartFromChapters(listOf(PlayerChapter(0L, "Credits"), PlayerChapter(300_000L, "The Road")), film))
        assertNull(creditsStartFromChapters(numbered(27 * 60_000L), 30 * 60_000L))
    }
}
