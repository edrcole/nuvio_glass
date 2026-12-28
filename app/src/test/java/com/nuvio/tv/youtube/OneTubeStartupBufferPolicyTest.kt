package com.nuvio.tv.youtube

import com.nuvio.tv.core.player.LoadControlPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OneTubeStartupBufferPolicyTest {
    private fun limits(seconds: Int, refused: Boolean = false, small: Boolean = false, budget: Int = 400) =
        OneTubeStartupBufferPolicy.limits(seconds, refused, small, budget)

    @Test fun `the start waits for little, whatever the player is set to`() {
        assertEquals(2_500, OneTubeStartupBufferPolicy.initialBufferMs(5_000))
        assertEquals(2_000, OneTubeStartupBufferPolicy.initialBufferMs(2_000))
        assertEquals(1, OneTubeStartupBufferPolicy.initialBufferMs(0))
        assertEquals(1, OneTubeStartupBufferPolicy.initialBufferMs(-10))
    }

    @Test fun `automatic stays near the playhead but has room for 4K`() {
        assertEquals(OneTubeBufferLimits(20_000, 96), limits(0, budget = 120))
        assertEquals(OneTubeBufferLimits(20_000, 32), limits(0, small = true))
        // 20 seconds at 38 Mbps.
        assertTrue(limits(0).targetBytes >= 20L * 38_000_000 / 8)
    }

    @Test fun `a chosen length replaces the player's own, within the memory there is`() {
        val minute = limits(60)
        assertEquals(60_000, minute.maxBufferMs)
        assertEquals(360, minute.targetMb)
        assertEquals(380, limits(120).targetMb)
        assertEquals(100, limits(120, small = true).targetMb)
        assertEquals(60, limits(120, budget = 60).targetMb)
        val resolved = LoadControlPolicy.resolve(
            minBufferMs = minute.minMs(50_000), maxBufferMs = minute.maxMs(50_000),
            bufferForPlaybackMs = 2_500, bufferForPlaybackAfterRebufferMs = 5_000,
            targetBufferBytes = minute.targetBytes, capMaxMs = minute.maxBufferMs, capTargetBytes = minute.targetBytes
        )
        assertEquals(60_000, resolved.minBufferMs)
        assertEquals(60_000, resolved.maxBufferMs)
    }

    @Test fun `a skip back stays in memory only when there is memory to spare`() {
        assertEquals(12_000, limits(0).backBufferMs)
        // The kept video gets its own room, so as much is still loaded ahead.
        assertEquals(limits(0, budget = 120).targetMb + 60, limits(0).targetMb)
        assertEquals(1_500, limits(0, budget = 120).backBufferMs)
        assertEquals(1_500, limits(0, small = true).backBufferMs)
        assertEquals(1_500, limits(0, refused = true).backBufferMs)
    }

    @Test fun `a refused video goes back to the short buffer`() {
        assertEquals(OneTubeBufferLimits(20_000, 24), limits(120, refused = true))
        OneTubeStreamRefresh.resetForTest()
        assertFalse(OneTubeStreamRefresh.wasRefused("v", 0L))
        OneTubeStreamRefresh.takeAttempt("v", 0L)
        assertTrue(OneTubeStreamRefresh.wasRefused("v", 1_000L))
        assertFalse(OneTubeStreamRefresh.wasRefused("v", OneTubeStreamRefresh.ATTEMPT_WINDOW_MS))
        OneTubeStreamRefresh.resetForTest()
    }
}
