package com.nuvio.tv.remote

import android.view.KeyEvent
import com.nuvio.tv.remote.ui.RemoteButtonGroup
import com.nuvio.tv.remote.ui.groupOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteButtonGroupsTest {
    @Test fun `every standard button has a section of its own kind`() {
        val groups = RemoteCatalog.standardButtons.groupBy(::groupOf)
        assertEquals(setOf(RemoteButtonGroup.ARROWS, RemoteButtonGroup.BACK, RemoteButtonGroup.CHANNELS, RemoteButtonGroup.PLAYBACK), groups.keys)
        assertEquals(listOf(5, 3, 3, 3), listOf(RemoteButtonGroup.ARROWS, RemoteButtonGroup.BACK, RemoteButtonGroup.CHANNELS, RemoteButtonGroup.PLAYBACK).map { groups.getValue(it).size })
        assertTrue(groups.values.sumOf { it.size } == RemoteCatalog.standardButtons.size)
    }
    @Test fun `colors, numbers and unknown buttons`() {
        assertEquals(RemoteButtonGroup.COLORS, groupOf(RemoteButton(KeyEvent.KEYCODE_PROG_RED)))
        assertEquals(RemoteButtonGroup.COLORS, groupOf(RemoteButton(KeyEvent.KEYCODE_5)))
        assertEquals(RemoteButtonGroup.EXTRA, groupOf(RemoteButton(KeyEvent.KEYCODE_BOOKMARK)))
    }
}
