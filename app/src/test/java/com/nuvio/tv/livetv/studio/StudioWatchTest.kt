package com.nuvio.tv.livetv.studio

import com.nuvio.tv.livetv.data.CustomChannelEntry
import com.nuvio.tv.livetv.model.LiveChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioWatchTest {
    private fun channel(n: Int) = LiveChannel("k$n", "s", "s", "Channel $n", null, null, null, "g", "Group", n, "")
    private val all = (1..3).map(::channel)
    private val film = CustomChannelEntry("movie", "f", "Film", "f", null, null, "Film", 60_000L)
    private val episode = film.copy(parentType = "series", season = 1, episode = 1)

    @Test fun `what Live TV plays carries on without being started again`() {
        val started = mutableListOf<String>()
        val watch = StudioWatch()
        watch.carryOn(all[0], all) { started += it.key }
        assertTrue(watch.on)
        assertEquals("k1", watch.live?.key)
        assertTrue(started.isEmpty())
        assertTrue(watch.step(-1))
        assertEquals(listOf("k3"), started)
        watch.step(1)
        assertEquals("k1", watch.live?.key)
    }

    @Test fun `a title takes the channel's place`() {
        val watch = StudioWatch()
        watch.watch(all[0], all) {}
        watch.watch(film, null)
        assertNull(watch.live)
        assertFalse(watch.step(1))
        watch.close()
        assertFalse(watch.on)
        assertNull(watch.title)
    }

    @Test fun `back goes one card at a time`() {
        val watch = StudioWatch()
        watch.picked = StudioTitle("series:f", "Show", null, listOf(episode))
        watch.card = WatchCard.SOURCES
        assertEquals(WatchCard.EPISODES, watch.cardBefore(true))
        watch.picked = StudioTitle("movie:f", "Film", null, listOf(film))
        assertEquals(WatchCard.TITLES, watch.cardBefore(true))
        watch.card = WatchCard.TITLES
        assertEquals(WatchCard.CHOOSE, watch.cardBefore(true))
        assertNull(watch.cardBefore(false))
        watch.card = WatchCard.CHOOSE
        assertNull(watch.cardBefore(true))
    }
}
