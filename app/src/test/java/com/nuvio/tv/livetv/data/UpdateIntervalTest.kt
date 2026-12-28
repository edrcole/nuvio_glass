package com.nuvio.tv.livetv.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateIntervalTest {
    private val hour = 60L * 60L * 1000L
    private val now = 1_000 * hour

    @Test
    fun onlyWhenAskedNeverComesDueByItself() {
        assertFalse(UpdateInterval.due(UpdateInterval.MANUAL, now - 2 * hour, now))
        assertFalse(UpdateInterval.due(UpdateInterval.MANUAL, 0L, now))
    }

    @Test
    fun aNewPlaylistLoadsEvenWhenUpdatesAreManual() {
        assertTrue(UpdateInterval.due(UpdateInterval.MANUAL, null, now))
        assertTrue(UpdateInterval.due(24, null, now))
    }

    @Test
    fun anIntervalComesDueOnlyOncePassed() {
        assertFalse(UpdateInterval.due(24, now - 23 * hour, now))
        assertTrue(UpdateInterval.due(24, now - 25 * hour, now))
    }
}
