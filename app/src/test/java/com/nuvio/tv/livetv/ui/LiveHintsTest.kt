package com.nuvio.tv.livetv.ui

import com.nuvio.tv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveHintsTest {
    private fun guide(past: Boolean = false, future: Boolean = false, playing: Boolean = true, okFull: Boolean = false, catchup: Boolean = false, searching: Boolean = false) =
        LiveHints.guide(past, future, catchup, okFull, playing, catchup, leftOpensGroups = true, searching = searching)

    private fun List<LiveHint>.of(key: Int) = firstOrNull { it.key == key }?.does

    @Test
    fun `back goes full screen only while something plays`() {
        assertEquals(null, guide().of(R.string.iptv_hint_key_back))
        assertEquals(R.string.iptv_hint_full_screen, guide().of(R.string.iptv_hint_key_hold_back))
        assertEquals(null, guide(playing = false).of(R.string.iptv_hint_key_back))
        assertEquals(R.string.iptv_hint_leave_search, guide(searching = true).of(R.string.iptv_hint_key_back))
        assertEquals(R.string.iptv_hint_earlier, guide(catchup = true).of(R.string.iptv_hint_key_hold_left))
        assertEquals(R.string.iptv_hint_side_buttons, guide().of(R.string.iptv_hint_key_hold_left))
        assertEquals(R.string.iptv_hint_side_buttons, LiveHints.groups(onStrip = false).of(R.string.iptv_hint_key_hold_left))
    }

    @Test
    fun `another day goes back to now, and holding back goes full screen`() {
        val away = guide(future = true)
        assertEquals(R.string.iptv_hint_now, away.of(R.string.iptv_hint_key_back))
        assertEquals(R.string.iptv_hint_full_screen, away.of(R.string.iptv_hint_key_hold_back))
        assertEquals(null, guide(future = true, playing = false).of(R.string.iptv_hint_key_hold_back))
    }

    @Test
    fun `ok says full screen on the channel already in the preview`() {
        assertEquals(R.string.iptv_hint_watch, guide().of(R.string.iptv_hint_key_ok))
        assertEquals(R.string.iptv_hint_full_screen, guide(okFull = true).of(R.string.iptv_hint_key_ok))
        assertEquals(R.string.iptv_hint_details, guide(past = true).of(R.string.iptv_hint_key_ok))
        assertEquals(R.string.iptv_hint_watch, guide(past = true, catchup = true).of(R.string.iptv_hint_key_ok))
    }

    @Test
    fun `right is backups live and seeks in a replay`() {
        val live = LiveHints.info(recording = false, archive = false, canGoBack = false, behind = false, channelList = true)
        assertEquals(R.string.iptv_hint_backups, live.of(R.string.iptv_hint_key_right))
        assertEquals(R.string.iptv_hint_previous, live.of(R.string.iptv_hint_key_hold_right))
        val replay = LiveHints.info(recording = false, archive = true, canGoBack = false, behind = false, channelList = true)
        assertEquals(null, replay.of(R.string.iptv_hint_key_right))
        assertTrue(replay.any { it.key == R.string.iptv_hint_key_left_right })
        assertFalse(LiveHints.controls(false, hasSeekBar = false, paused = false, hasRow = false).any { it.key == R.string.iptv_hint_key_up })
    }
}
