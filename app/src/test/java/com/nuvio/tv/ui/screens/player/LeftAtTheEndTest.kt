package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.repository.SkipInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.nuvio.tv.data.repository.toSkipIntervals
import org.junit.Test

class LeftAtTheEndTest {
    private val length = 100 * 60_000L
    private fun minutes(value: Int) = value * 60_000L
    private fun credits(startMinute: Int, type: String = "movie-credits") =
        listOf(SkipInterval(startMinute * 60.0, startMinute * 60.0 + 240.0, type, "introdb"))

    @Test
    fun `leaving during the credits counts as watched to the end`() {
        assertTrue(leftAtTheEnd(minutes(88), length, credits(87)))
        assertFalse(leftAtTheEnd(minutes(94), length, credits(95)))
        assertTrue(leftAtTheEnd(minutes(96), length, credits(95, "outro")))
    }

    @Test
    fun `without known credits the last tenth counts`() {
        assertFalse(leftAtTheEnd(minutes(89), length, emptyList()))
        assertTrue(leftAtTheEnd(minutes(91), length, emptyList()))
        assertFalse(leftAtTheEnd(minutes(20), length, credits(1, "credits")))
    }

    @Test
    fun `the credits start is only known from the end credits`() {
        assertEquals(minutes(95), endCreditsStartMs(length, credits(95)))
        assertEquals(minutes(95), endCreditsStartMs(length, credits(95, "outro")))
        assertNull(endCreditsStartMs(length, credits(1, "outro")))
        assertNull(endCreditsStartMs(length, credits(95, "intro")))
        assertNull(endCreditsStartMs(length, emptyList()))
    }

    @Test
    fun `skipping credits and watch next wait for the rating`() {
        assertTrue(PlayerUiState(ratingCardUp = true).blocksPostPlayRecommendation())
        assertFalse(PlayerUiState().blocksPostPlayRecommendation())
    }

    @Test
    fun `an unknown length or position never asks`() {
        assertFalse(leftAtTheEnd(minutes(91), 0L, emptyList()))
        assertFalse(leftAtTheEnd(0L, length, emptyList()))
    }

    @Test
    fun `the online list gives the credits when the skip times have none`() {
        val duration = 5_830_000L
        org.junit.Assert.assertEquals(5_471_546L, endCreditsStartMs(duration, emptyList(), listedMs = 5_471_546L))
        // A time from another cut, past the end or in the first half, is no use.
        org.junit.Assert.assertNull(endCreditsStartMs(duration, emptyList(), listedMs = 6_000_000L))
        org.junit.Assert.assertNull(endCreditsStartMs(duration, emptyList(), listedMs = 60_000L))
    }

    @Test
    fun `the listed credits are read, and a list without a start says nothing`() {
        val time = { ms: Long? -> com.nuvio.tv.data.remote.api.MovieCreditTime(ms) }
        org.junit.Assert.assertEquals(8_666_127L, com.nuvio.tv.data.remote.api.MovieCreditTimes(listOf(time(null), time(8_666_127L))).startMs())
        org.junit.Assert.assertNull(com.nuvio.tv.data.remote.api.MovieCreditTimes(null).startMs())
    }

    @Test
    fun `credits listed from the very start are dropped, or the whole film could be skipped`() {
        val credits = { start: Long ->
            com.nuvio.tv.data.remote.api.IntroDbSegmentsResponse(
                outro = com.nuvio.tv.data.remote.api.IntroDbSegment(startMs = start, endMs = 9_270_000L)
            )
        }
        org.junit.Assert.assertTrue(credits(0L).toSkipIntervals(movie = true).isEmpty())
        org.junit.Assert.assertEquals(1, credits(8_987_000L).toSkipIntervals(movie = true).size)
    }
}
