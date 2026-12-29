package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.AnimeSharpenLevel
import com.nuvio.tv.data.local.AnimeSharpenLevel.BALANCED
import com.nuvio.tv.data.local.AnimeSharpenLevel.PERFORMANCE
import com.nuvio.tv.data.local.AnimeSharpenLevel.QUALITY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimeShaderSpeedTest {
    private fun set(upscale: Boolean, sharpen: AnimeSharpenLevel?) = AnimeShaderConfig(upscale, sharpen)

    /** A box where every kind of pass costs the same share of time. */
    private fun cost(config: AnimeShaderConfig, unit: Float): Float =
        unit * ((if (config.upscale) 6 else 0) + when (config.sharpen) { null -> 0; PERFORMANCE -> 1; BALANCED -> 4; QUALITY -> 7 })

    @Test
    fun `a slow stick is told so after the lightest one, without running the rest`() {
        val ran = ArrayList<AnimeShaderConfig>()
        val results = AnimeShaderSpeedResults.collect { ran += it; cost(it, 60f) }
        assertEquals(listOf(set(false, PERFORMANCE), set(true, null)), ran)
        assertNull(results.best)
        AnimeShaderSpeedResults.ALL.forEach { assertEquals(AnimeShaderVerdict.SLOW, results.verdict(it)) }
    }

    @Test
    fun `a middling box gets the most it runs well`() {
        val results = AnimeShaderSpeedResults.collect { cost(it, 5f) }
        assertEquals(set(false, BALANCED), results.best)
        assertEquals(AnimeShaderVerdict.TIGHT, results.verdict(set(true, null)))
        assertEquals(AnimeShaderVerdict.SLOW, results.verdict(set(true, QUALITY)))
    }

    @Test
    fun `a strong box runs everything, and one that refuses a shader counts as too slow for it`() {
        assertEquals(set(true, QUALITY), AnimeShaderSpeedResults.collect { cost(it, 1f) }.best)
        val noUpscale = AnimeShaderSpeedResults.collect { if (it.upscale) null else 1f }
        assertEquals(set(false, QUALITY), noUpscale.best)
    }

    @Test
    fun `every set keeps its name`() {
        (AnimeShaderSpeedResults.ALL + AnimeShaderConfig.OFF).forEach {
            assertEquals(it, AnimeShaderSpeedResults.configOf(AnimeShaderSpeedResults.key(it)))
        }
    }

    @Test
    fun `what the test ruled out is skipped, and acted on at the first stutter`() {
        val everything = set(true, QUALITY)
        assertEquals(AnimeShaderConfig.OFF, everything.stepDown { true })
        assertEquals(set(false, PERFORMANCE), everything.stepDown())
        val detector = AnimeShaderSlowDetector()
        assertTrue(detector.onDroppedFrames(50, 5_000, nowMs = 10_000, expectedSlow = true))
        assertFalse("a few after a seek", detector.onDroppedFrames(6, 200, nowMs = 11_000, expectedSlow = true))
    }
}
