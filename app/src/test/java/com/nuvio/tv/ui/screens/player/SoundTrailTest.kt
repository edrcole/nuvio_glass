package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundTrailTest {
    private var now = 0L
    private val trail = SoundTrail { now }

    @Test
    fun `it keeps sound lines only, never an address, and survives a rebuild of the same stream`() {
        trail.begin("a")
        trail.note("video_out x")
        trail.note("audio_out https://host/secret")
        assertNull(trail.text())
        trail.note("audio_out raw")
        trail.note("audio_out raw")
        now = 5_000
        trail.begin("a")
        trail.note("lossless_route next=DEVICE")
        assertEquals("0s audio_out raw | 5s lossless_route next=DEVICE", trail.text())
        trail.begin("b")
        assertNull(trail.text())
    }

    @Test
    fun `a long film keeps how it started and how it ended`() {
        trail.begin("a")
        repeat(100) { trail.note("audio_out $it") }
        val lines = trail.text()!!.split(" | ")
        assertEquals(24, lines.size)
        assertEquals("0s audio_out 0", lines.first())
        assertTrue(lines.last().endsWith(" 99"))
    }
}
