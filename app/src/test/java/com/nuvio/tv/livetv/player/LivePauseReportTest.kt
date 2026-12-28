package com.nuvio.tv.livetv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LivePauseReportTest {
    private var now = 0L
    private val lines = mutableListOf<String>()
    private val pauses = LivePauseReport({ now }, lines::add)

    private fun load() = pauses.loading { LivePauseReport.Details("Sports 4K", "0.2s loaded", "Buffer Size small") }
    private fun stop(playedMs: Long, ms: Long) { now += playedMs; load(); now += ms; pauses.ready() }

    @Test fun `a stop says how long it lasted, what was loaded and the setup once`() {
        load() // Starting the channel.
        now = 3_000
        pauses.ready()
        assertTrue(lines.isEmpty())
        stop(17_000, 2_500)
        stop(18_000, 1_000)
        assertEquals("Live pause 1 on Sports 4K: stopped 2.5s to load after playing 17.0s · 0.2s loaded · Buffer Size small", lines[0])
        assertEquals("Live pause 2 on Sports 4K: stopped 1.0s to load after playing 18.0s · 0.2s loaded", lines[1])
    }

    @Test fun `skips, own pauses and new streams are not stops`() {
        pauses.ready()
        now = 10_000
        pauses.ignore()
        load()
        now = 12_000
        pauses.ready()
        now = 20_000
        pauses.stopped()
        load()
        pauses.ready()
        now = 30_000
        load()
        pauses.ignore()
        pauses.ready()
        assertTrue(lines.isEmpty())
        stop(5_000, 1_000)
        assertEquals(1, lines.size)
    }

    @Test fun `a stop that ends in a reload is still written`() {
        pauses.ready()
        now = 15_000
        load()
        now = 31_000
        pauses.stopped()
        assertTrue(lines.single().contains("stopped 16.0s to load after playing 15.0s, then the stream was reloaded"))
    }

    @Test fun `many stops are summed up and a new channel starts over`() {
        pauses.ready()
        repeat(100) { stop(15_000, 1_000) }
        assertTrue(lines.size < 12)
        assertTrue(lines.any { it.startsWith("Live pause: ") && it.contains(" more on Sports 4K") })
        pauses.newChannel()
        val counted = lines.sumOf { Regex("Live pause: (\\d+) more").find(it)?.groupValues?.get(1)?.toInt() ?: 1 }
        assertEquals(100, counted)
        pauses.ready()
        stop(5_000, 1_000)
        assertTrue(lines.last().startsWith("Live pause 1 on"))
        assertFalse(lines.last().contains("reloaded"))
    }
}
