package com.nuvio.tv.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkProbeTest {
    private val gb = 1_000_000_000L

    private fun dead(
        code: Int = 206, type: String? = "video/x-matroska", total: Long? = 4 * gb,
        playlist: Boolean = false, expected: Long? = null, runtime: Int? = 100
    ) = LinkProbe.looksDead(code, type, total, playlist, expected, runtime)

    @Test
    fun errorsAndWebPagesAreDead() {
        assertTrue(dead(code = 404))
        assertTrue(dead(code = 503))
        assertTrue(dead(type = "text/html; charset=utf-8"))
        assertFalse(dead())
    }

    @Test
    fun aRefusedProbeSaysNothing() {
        assertFalse(dead(code = 416))
        assertFalse(dead(code = 429))
        assertFalse("no size given", dead(code = 200, total = null, type = null))
    }

    @Test
    fun aShortClipIsDeadButAPlaylistIsNot() {
        assertTrue(dead(total = 5_000_000))
        assertTrue(dead(total = 60_000_000, expected = 4 * gb))
        assertFalse(dead(total = 5_000_000, runtime = 7))
        assertFalse(dead(total = 2_000, type = "application/vnd.apple.mpegurl"))
        assertFalse(dead(total = 2_000, type = "application/octet-stream", playlist = true))
    }

    @Test
    fun aTinyFileIsDeadWhenTheLengthIsUnknownOrTheListSaysItIsBig() {
        assertTrue("the clip a debrid add-on plays while it downloads", dead(total = 3_195_348, runtime = null))
        assertFalse(dead(total = 9_000_000, runtime = null))
        fun listed(total: Long) = LinkProbe.looksDead(206, "video/mp4", total, false, null, null, listedBytes = 60 * gb)
        assertTrue(listed(9_000_000))
        assertFalse("a season's size says nothing about one episode", listed(2 * gb))
    }

    @Test
    fun theFullSizeComesFromTheRange() {
        assertEquals(4 * gb, LinkProbe.totalBytes(206, "bytes 0-1023/${4 * gb}", "1024"))
        assertEquals(null, LinkProbe.totalBytes(206, "bytes 0-1023/*", "1024"))
        assertEquals(5L, LinkProbe.totalBytes(200, null, "5"))
    }
}
