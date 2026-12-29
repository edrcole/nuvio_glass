package com.nuvio.tv.livetv.data

import com.nuvio.tv.livetv.data.LiveTvPosterResolver.Clues
import com.nuvio.tv.livetv.data.LiveTvPosterResolver.Kind
import com.nuvio.tv.livetv.data.LiveTvPosterResolver.TypeHint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTitleLogosTest {
    private val series = TypeHint(Kind.SERIES, strong = true)
    private val movie = TypeHint(Kind.MOVIE, strong = true)

    @Test fun `only the same name counts`() {
        assertTrue(LiveTitleLogos.sameName("Harbor Lights", series, "Harbor Lights"))
        assertTrue(LiveTitleLogos.sameName("Salt & Stone", series, "Salt and Stone"))
        assertFalse(LiveTitleLogos.sameName("Harbor Lights", series, "Harbor Lights Tonight"))
        assertFalse(LiveTitleLogos.sameName("Harbor Lights", series, ""))
    }

    @Test fun `the show in a combined title counts`() {
        assertTrue(LiveTitleLogos.sameName("Harbor Lights - The Long Pier", series, "Harbor Lights"))
    }

    @Test fun `episodes share a logo and films with one name do not`() {
        fun key(hint: TypeHint, text: String) = LiveTitleLogos.keyOf("Harbor", hint, Clues(description = text), "en-US")
        assertEquals(key(series, "one"), key(series, "two"))
        assertNotEquals(key(movie, "one"), key(movie, "two"))
    }
}
