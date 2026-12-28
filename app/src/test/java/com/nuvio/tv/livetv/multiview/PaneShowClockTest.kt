package com.nuvio.tv.livetv.multiview

import com.nuvio.tv.livetv.data.ChannelPin
import com.nuvio.tv.livetv.data.ChannelSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaneShowClockTest {
    private val minute = 60_000L

    @Test fun `a pane follows the clock until a show ends early or late`() {
        val clock = PaneShowClock()
        assertEquals(100 * minute, clock.at(100 * minute))
        clock.showEnded(endsMs = 110 * minute, nowMs = 107 * minute)
        assertEquals(110 * minute, clock.at(107 * minute))
        assertEquals(115 * minute, clock.at(112 * minute))
        clock.showEnded(endsMs = 130 * minute, nowMs = 132 * minute)
        assertEquals(130 * minute, clock.at(132 * minute))
    }

    @Test fun `a long pause or another channel goes back to what is on now`() {
        val clock = PaneShowClock()
        clock.showEnded(endsMs = 100 * minute, nowMs = 160 * minute)
        assertEquals(160 * minute, clock.at(160 * minute))
        clock.showEnded(endsMs = 200 * minute, nowMs = 190 * minute)
        clock.reset()
        assertEquals(190 * minute, clock.at(190 * minute))
    }

    @Test fun `panes keep the channel rules but nothing over 1080p`() {
        val pins = mapOf("movie:film" to ChannelPin("A", 2160, "BluRay"))
        val auto = ChannelSources(off = setOf("*"), maxGb = 2, pins = pins).forPane()
        assertEquals(ChannelSources(own = true, maxHeight = 1080, skipWhenNone = true, pins = pins), auto)
        val own = ChannelSources(own = true, off = setOf("B"), maxHeight = 720).forPane()
        assertEquals(720, own.maxHeight)
        assertTrue("B" in own.off)
        assertEquals(1080, ChannelSources(own = true, maxHeight = 2160).forPane().maxHeight)
    }

    @Test
    fun `a service's notice is told apart from a short show`() {
        val notice = com.nuvio.tv.livetv.data.SeriesPlaybackPolicy::isNotice
        // "Check your debrid subscription", where an episode or a film should be.
        org.junit.Assert.assertTrue(notice(30_000L, 22 * 60_000L))
        org.junit.Assert.assertTrue(notice(120_000L, 100 * 60_000L))
        // A seven-minute cartoon in a half-hour slot, a two-minute short, and a file of unknown length.
        org.junit.Assert.assertFalse(notice(7 * 60_000L, 30 * 60_000L))
        org.junit.Assert.assertFalse(notice(120_000L, 3 * 60_000L))
        org.junit.Assert.assertFalse(notice(0L, 22 * 60_000L))
    }
}
