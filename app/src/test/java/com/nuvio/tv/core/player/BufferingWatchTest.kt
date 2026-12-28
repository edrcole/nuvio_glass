package com.nuvio.tv.core.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BufferingWatchTest {
    private val watch = BufferingWatch()
    private var now = 0L
    private var position = 0L

    /** Plays or waits for [seconds]; true when the link was found to keep buffering on the way. */
    private fun run(seconds: Int, buffering: Boolean = false): Boolean {
        var found = false
        repeat(seconds) {
            now += 1_000L
            if (!buffering) position += 1_000L
            found = watch.tick(now, position, buffering) || found
        }
        return found
    }

    @Test
    fun waitingAtTheStartOrAfterASkipDoesNotCount() {
        assertFalse(run(10, buffering = true))
        assertFalse(run(60))
        repeat(5) {
            position += 600_000L
            assertFalse(run(8, buffering = true))
            assertFalse(run(20))
        }
    }

    @Test
    fun threeStopsCloseTogetherCount() {
        run(30)
        assertFalse(run(2, buffering = true))
        assertFalse(run(40))
        assertFalse(run(2, buffering = true))
        assertFalse(run(40))
        assertTrue(run(2, buffering = true))
    }

    @Test
    fun stopsFarApartDoNotCount() {
        run(30)
        repeat(4) {
            assertFalse(run(3, buffering = true))
            assertFalse(run(200))
        }
    }

    @Test
    fun oneLongWaitCounts() {
        run(30)
        assertFalse(run(15, buffering = true))
        assertTrue(run(8, buffering = true))
    }

    @Test
    fun aBreakStartsOver() {
        run(30)
        run(2, buffering = true)
        run(10)
        now += 60_000L
        assertFalse(run(10, buffering = true))
    }

    @Test
    fun fasterPlaybackIsNotASkip() {
        run(30)
        var found = false
        repeat(3) {
            repeat(20) { now += 1_000L; position += 2_000L; watch.tick(now, position, false) }
            now += 1_000L
            found = watch.tick(now, position, true)
        }
        assertTrue(found)
    }
}
