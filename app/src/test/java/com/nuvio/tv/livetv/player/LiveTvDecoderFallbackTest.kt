package com.nuvio.tv.livetv.player

import org.junit.Assert.*
import org.junit.Test

class LiveTvDecoderFallbackTest {
    @Test fun `unsupported format stays on software across background resumes without affecting other codecs`() {
        val policy = LiveTvDecoderFallback()
        assertTrue(policy.fallBack("channel", "video/hevc", false))
        assertTrue(policy.usesSoftware("channel", "video/hevc"))
        assertFalse(policy.usesSoftware("channel", "video/avc"))
        assertFalse(policy.usesSoftware("other", "video/hevc"))
        repeat(3) { assertFalse(policy.retryAfterBackgroundStop("channel", "video/hevc")) }
        assertFalse(policy.fallBack("channel", "video/hevc", true))
        assertTrue(policy.usesSoftware("channel", "video/hevc"))
    }

    @Test fun `transient failure gets one natural restart attempt and can safely fall back again`() {
        val policy = LiveTvDecoderFallback()
        assertTrue(policy.fallBack("channel", "video/avc", true))
        assertFalse(policy.retryAfterBackgroundStop("other", "video/avc"))
        assertTrue(policy.usesSoftware("channel", "video/avc"))
        assertTrue(policy.retryAfterBackgroundStop("channel", "video/avc"))
        assertFalse(policy.usesSoftware("channel", "video/avc"))
        assertTrue(policy.fallBack("channel", "video/avc", true))
        repeat(3) { assertFalse(policy.retryAfterBackgroundStop("channel", "video/avc")) }
        assertTrue(policy.usesSoftware("channel", "video/avc"))
    }

    @Test fun `unknown failure format remains conservative and channel change resets ownership`() {
        val policy = LiveTvDecoderFallback()
        assertTrue(policy.fallBack("a", null, false))
        assertTrue(policy.usesSoftware("a", "video/avc"))
        assertFalse(policy.fallBack("a", "video/avc", true))
        policy.reset()
        assertFalse(policy.usesSoftware("a", "video/avc"))
        assertTrue(policy.fallBack("b", "video/hevc", true))
        assertTrue(policy.retryAfterBackgroundStop("b", "video/hevc"))
    }

    @Test fun `alternating formats retain permanent failures while only recoverable current format retries`() {
        val policy = LiveTvDecoderFallback()
        assertTrue(policy.fallBack("c", "video/hevc", false))
        assertTrue(policy.fallBack("c", "video/avc", true))
        assertTrue(policy.usesSoftware("c", "video/hevc"))
        assertFalse(policy.fallBack("c", "video/hevc", true))
        assertFalse(policy.retryAfterBackgroundStop("c", "video/hevc"))
        assertFalse(policy.retryAfterBackgroundStop("c", null))
        assertTrue(policy.retryAfterBackgroundStop("c", "video/avc"))
        assertTrue(policy.usesSoftware("c", "video/hevc"))
        assertFalse(policy.usesSoftware("c", "video/avc"))
        assertTrue(policy.fallBack("c", "video/avc", true))
        assertTrue(policy.usesSoftware("c", "video/hevc"))
        assertFalse(policy.retryAfterBackgroundStop("c", "video/avc"))
    }

    @Test fun `unknown or overflowing format failures remain bounded and conservative`() {
        val policy = LiveTvDecoderFallback()
        repeat(17) { assertTrue(policy.fallBack("c", "video/format$it", false)) }
        assertTrue(policy.usesSoftware("c", "video/new-format"))
        assertFalse(policy.retryAfterBackgroundStop("c", "video/new-format"))
        policy.reset()
        assertTrue(policy.fallBack("c", null, true))
        assertTrue(policy.retryAfterBackgroundStop("c", "video/avc"))
        assertFalse(policy.usesSoftware("c", "video/avc"))
        policy.reset()
        assertTrue(policy.fallBack("c", null, true))
        assertFalse(policy.fallBack("c", "video/hevc", false))
        assertFalse(policy.retryAfterBackgroundStop("c", "video/hevc"))
    }

    @Test fun `a choppy software decoder gives the hardware another chance now and then`() {
        val policy = LiveTvDecoderFallback()
        val minute = 60_000L
        assertTrue(policy.fallBack("c", "video/avc", false))
        assertTrue(policy.retryBecauseChoppy("c", 0))
        assertFalse(policy.usesSoftware("c", "video/avc"))
        // Failing right away goes back to software without more tries.
        assertFalse(policy.restartHardware("c", "video/avc", 1_000, 2_000))
        assertTrue(policy.fallBack("c", "video/avc", false))
        assertFalse(policy.retryBecauseChoppy("c", minute))
        assertTrue(policy.usesSoftware("c", "video/avc"))
        assertTrue(policy.retryBecauseChoppy("c", 2 * minute))
        assertFalse(policy.retryBecauseChoppy("c", 6 * minute))
        assertTrue(policy.retryBecauseChoppy("c", 7 * minute))
        assertFalse(policy.retryBecauseChoppy("c", 16 * minute))
        assertTrue(policy.retryBecauseChoppy("c", 17 * minute))
        policy.reset()
        assertTrue(policy.retryBecauseChoppy("c", 17 * minute))
        assertFalse(policy.retryBecauseChoppy(null, 17 * minute))
    }

    @Test fun `hardware that played well is started again rather than replaced`() {
        val policy = LiveTvDecoderFallback()
        repeat(20) { assertTrue(policy.restartHardware("c", "video/avc", 50_000, it * 60_000L)) }
        assertFalse(policy.usesSoftware("c", "video/avc"))
    }

    @Test fun `hardware that fails right away three times goes to software`() {
        val policy = LiveTvDecoderFallback()
        assertTrue(policy.restartHardware("c", "video/avc", 0, 0))
        assertTrue(policy.restartHardware("c", "video/avc", 500, 1_000))
        assertFalse(policy.restartHardware("c", "video/avc", 500, 2_000))
        assertTrue(policy.fallBack("c", "video/avc", false))
        // Already on software: nothing left to restart. Another channel starts fresh.
        assertFalse(policy.restartHardware("c", "video/avc", 60_000, 90_000))
        assertTrue(policy.restartHardware("d", "video/avc", 0, 90_000))
    }

    @Test fun `hardware that keeps stopping every few seconds goes to software`() {
        val policy = LiveTvDecoderFallback()
        repeat(5) { assertTrue(policy.restartHardware("c", "video/avc", 12_000, it * 15_000L)) }
        assertFalse(policy.restartHardware("c", "video/avc", 12_000, 75_000))
    }

    @Test fun `only video that keeps losing many frames counts as choppy`() {
        val video = ChoppySoftwareVideo()
        // As in the report: 50 frames lost every two to three seconds.
        assertFalse(video.dropped(50, 2_500))
        assertFalse(video.dropped(50, 2_500))
        assertFalse(video.dropped(50, 2_500))
        assertTrue(video.dropped(50, 2_500))
        video.reset()
        repeat(20) { assertFalse(video.dropped(50, 60_000)) }
        assertFalse(video.dropped(50, 6_000))
        assertFalse(video.dropped(1, 30_000))
        assertFalse(video.dropped(50, 6_000))
        assertFalse(video.dropped(50, 0))
    }

    @Test fun `unknown failure following a known format gets one conservative software attempt`() {
        val policy = LiveTvDecoderFallback()
        assertTrue(policy.fallBack("c", "video/hevc", false))
        assertTrue(policy.fallBack("c", null, true))
        assertTrue(policy.usesSoftware("c", "video/avc"))
        assertFalse(policy.retryAfterBackgroundStop("c", "video/avc"))
        assertFalse(policy.fallBack("c", null, true))
    }
}
