package com.nuvio.tv.ui.screens.player

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OneTubeScrubTest {
    private val minute = 60_000L

    /** Holds the button for [heldMs] on a remote that repeats every [repeatMs]; returns each move. */
    private fun hold(heldMs: Long, durationMs: Long, repeatMs: Long = 50, forward: Boolean = true): List<Long> {
        val scrub = OneTubeScrub()
        var count = 0
        return (listOf(0L) + (500L..heldMs step repeatMs)).map { at ->
            scrub.deltaMs(count++, 1_000 + at, 1_000, forward, 5_000, durationMs)
        }.filter { it != 0L }
    }

    @Test fun `every press moves one step`() {
        val scrub = OneTubeScrub()
        repeat(3) { assertEquals(5_000, scrub.deltaMs(0, 1_000L + it * 80, 1_000L + it * 80, true, 5_000, 10 * minute)) }
        assertEquals(-5_000, scrub.deltaMs(0, 1_300, 1_300, false, 5_000, 10 * minute))
    }

    @Test fun `holding moves at most five times a second on any remote`() {
        listOf(20L, 50L, 100L).forEach { repeatMs ->
            assertTrue(hold(3_000, 10 * minute, repeatMs).size <= 15)
        }
        assertTrue(hold(3_000, 10 * minute, forward = false).all { it < 0 })
    }

    @Test fun `holding starts gently and speeds up`() {
        val moves = hold(8_000, 60 * minute)
        assertEquals(5_000L, moves[1])
        assertEquals(24_000L, moves.last())
        assertTrue(moves.zipWithNext().all { (a, b) -> b >= a })
        // The first two seconds stay within a minute; the general player's steps pass eight.
        assertTrue(hold(2_000, 60 * minute).sumOf { abs(it) } <= minute)
    }

    @Test fun `short and long videos both stay usable`() {
        assertTrue(hold(6_000, minute).drop(1).all { it <= 1_500 })
        assertTrue(hold(45_000, 180 * minute).sum() >= 180 * minute)
        assertEquals(20_000L, hold(8_000, 0L).last())
    }
}
