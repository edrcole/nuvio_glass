package com.nuvio.one.wear

import com.nuvio.one.link.*
import com.nuvio.one.wear.link.PhoneMusic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PhoneMusicTest {
    private val song = State("Phone", Playing("a", "music", "Song", "Artist", length = 200_000, pos = 10_000), Sound("tv", 5, 15))

    @Test fun `it asks, keeps asking, and lets go`() = runTest {
        val sent = mutableListOf<Msg>()
        val m = PhoneMusic(backgroundScope, { sent += it; true }, { currentTime })
        m.hold(); runCurrent(); assertEquals(listOf<Msg>(Open(LINK_VERSION)), sent)
        m.take(song); advanceTimeBy(5_100); assertEquals(Ping, sent.last())
        m.release(); runCurrent(); assertEquals(Close, sent.last())
    }
    @Test fun `a press shows at once and keeps the place`() = runTest {
        val sent = mutableListOf<Msg>()
        val m = PhoneMusic(backgroundScope, { sent += it; true }, { currentTime })
        m.take(song); advanceTimeBy(4_000); m.playPause(); runCurrent()
        assertTrue(m.now.value!!.state.play!!.paused); assertEquals(14_000, m.now.value!!.state.play!!.pos); assertEquals(Key("pp"), sent.last())
        m.volume(1); assertEquals(6, m.now.value!!.state.sound.level)
    }
    @Test fun `a dimmed watch asks rarely and does not take the silence for a phone that left`() = runTest {
        val sent = mutableListOf<Msg>(); val told = mutableListOf<State?>()
        val m = PhoneMusic(backgroundScope, { sent += it; true }, { currentTime }, { told += it })
        m.hold(); runCurrent(); m.take(song); m.calm(true); runCurrent(); sent.clear()
        advanceTimeBy(10 * 60_000L); assertTrue("${sent.size}", sent.size <= 5); assertNotNull(m.now.value)
        m.calm(false); runCurrent(); assertEquals(Ping, sent.last()); assertNotNull(m.now.value)
        advanceTimeBy(60_000); assertNull("awake, a phone that doesn't answer is gone", m.now.value); assertEquals(listOf(song, null), told)
    }
    @Test fun `music opens after a silence, not after a short pause or at the next song`() {
        val min = 60_000L; var h = com.nuvio.one.wear.link.HeardMusic(false, 0, 0); val t = 1_000 * min
        assertTrue(h.isStart(true, t)); h = h.next(true, t)
        assertFalse("next song", h.isStart(true, t + 4 * min)); h = h.next(true, t + 4 * min)
        h = h.next(false, t + 5 * min); assertFalse("short pause", h.isStart(true, t + 7 * min)); assertFalse(h.isStart(false, t + 50 * min))
        assertTrue("later", h.isStart(true, t + 12 * min))
        assertTrue("it stopped without a word", h.next(true, t + 12 * min).isStart(true, t + 100 * min))
    }
    @Test fun `each switch does its own part`() {
        assertTrue(WristMusic.wanted(true, here = false, stays = false, icon = true)); assertFalse(WristMusic.wanted(true, here = true, stays = false, icon = true))
        assertTrue(WristMusic.wanted(true, here = true, stays = true, icon = false)); assertFalse(WristMusic.wanted(true, here = false, stays = true, icon = false))
        assertFalse(WristMusic.wanted(false, here = true, stays = true, icon = true))
    }
    @Test fun `nothing is left over when the phone goes away or the music ends`() = runTest {
        var near = true
        val m = PhoneMusic(backgroundScope, { near }, { currentTime })
        m.hold(); m.take(song); runCurrent(); near = false; advanceTimeBy(16_000); assertNull(m.now.value)
        near = true; m.take(song); m.take(State("Phone")); assertNull(m.now.value)
    }
}
