package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerFullBufferStallTest {
    private fun fullBufferStall(
        isLoading: Boolean = false,
        isInitialLoad: Boolean = false,
        playheadMs: Long = 60_000L,
        lastRebuildPositionMs: Long? = null,
    ) = PlayerStallWatchdogPolicy.evaluate(
        PlayerStallWatchdogPolicy.Input(
            bufferedPositionMs = 120_000L,
            playheadMs = playheadMs,
            durationMs = 600_000L,
            stalledForMs = PlayerRuntimeController.STALL_WATCHDOG_THRESHOLD_MS,
            isLoading = isLoading,
            isInitialLoad = isInitialLoad,
            lastRebuildPositionMs = lastRebuildPositionMs,
        )
    )

    @Test
    fun `a full buffer that still does not play rebuilds the player once per spot`() {
        assertEquals(PlayerStallWatchdogPolicy.Decision.RebuildPlayer(60_000L), fullBufferStall())
        assertEquals(PlayerStallWatchdogPolicy.Decision.SkipAlreadyRebuilt, fullBufferStall(lastRebuildPositionMs = 58_000L))
        assertEquals(PlayerStallWatchdogPolicy.Decision.RebuildPlayer(60_000L), fullBufferStall(lastRebuildPositionMs = 5_000L))
    }

    @Test
    fun `a first load that is still loading is left alone`() {
        assertEquals(PlayerStallWatchdogPolicy.Decision.KeepWaiting, fullBufferStall(isLoading = true, isInitialLoad = true))
    }
}
