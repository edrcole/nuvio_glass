package com.nuvio.tv.ui.screens.curio

import com.nuvio.tv.core.curio.CurioReaction
import com.nuvio.tv.core.curio.contract.CurioRating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RateCelebrationTest {
    @Test fun `every rating plays and taking one off does not`() {
        val celebration = RateCelebration()
        celebration.play(CurioRating.Loved.toReaction())
        assertEquals(CurioReaction.Loved, celebration.run?.reaction)
        celebration.play(CurioRating.NotForMe.toReaction())
        assertEquals(CurioReaction.Hidden, celebration.run?.reaction)
        celebration.play(CurioRating.Cleared.toReaction())
        assertNull(celebration.run)
    }

    @Test fun `a new rating is not ended by the one before it`() {
        val celebration = RateCelebration()
        celebration.play(CurioReaction.Liked)
        val first = celebration.run!!
        celebration.play(CurioReaction.Liked)
        assertNotEquals(first, celebration.run)
        celebration.finished(first)
        assertEquals(CurioReaction.Liked, celebration.run?.reaction)
        celebration.finished(celebration.run!!)
        assertNull(celebration.run)
    }
}
