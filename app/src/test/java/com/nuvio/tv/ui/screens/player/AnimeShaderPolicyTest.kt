package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.AnimeSharpenLevel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reads the shader files the app ships, so a changed file that ExoPlayer can't run fails here. */
class AnimeShaderPolicyTest {
    private val assets = generateSequence(File("").absoluteFile) { it.parentFile }
        .flatMap { sequenceOf(File(it, "src/main/assets/anime4k"), File(it, "app/src/main/assets/anime4k")) }
        .first { it.isDirectory }

    private fun passes(config: AnimeShaderConfig) = AnimeShaderFiles.fileNames(config).flatMap { name ->
        val source = File(assets, name).readText().replace("\r\n", "\n")
        MpvUserShaderParser.parse(
            if ("Upscale" in name) AnimeShaderFiles.withMinimumUpscaleTarget(source) else source
        )
    }

    private fun plan(config: AnimeShaderConfig, width: Int, height: Int) =
        AnimeShaderEffect.planFor(passes(config), width, height, 1920, 1080)

    private val upscale = AnimeShaderConfig(upscale = true, sharpen = null)
    private val everything = AnimeShaderConfig(upscale = true, sharpen = AnimeSharpenLevel.QUALITY)
    private val lightest = AnimeShaderConfig(upscale = false, sharpen = AnimeSharpenLevel.PERFORMANCE)

    @Test
    fun `each level does more work than the last`() {
        val counts = AnimeSharpenLevel.entries.map { plan(AnimeShaderConfig(false, it), 1920, 1080).passes.size }
        assertEquals(1, counts[0])
        assertTrue("$counts", counts[0] < counts[1] && counts[1] < counts[2])
    }

    @Test
    fun `every pass runs on 720p and the picture aims for 1440p`() {
        assertEquals(passes(everything).size, plan(everything, 1280, 720).passes.size)
        assertEquals(MpvTextureSize(2560, 1440), plan(upscale, 1280, 720).outputSize)
        assertEquals(MpvTextureSize(2560, 1440), plan(upscale, 1920, 1080).outputSize)
        assertTrue(plan(upscale, 2560, 1440).passes.isEmpty())
    }

    @Test
    fun `sharpening alone keeps the size`() {
        assertEquals(MpvTextureSize(1920, 1080), plan(lightest, 1920, 1080).outputSize)
    }

    @Test
    fun `a slow GPU gets the lightest sharpen, then nothing`() {
        assertEquals(lightest, everything.stepDown())
        assertEquals(AnimeShaderConfig.OFF, lightest.stepDown())
        // Sharpening is never added for someone who only asked for the upscale.
        assertEquals(AnimeShaderConfig.OFF, upscale.stepDown())
        assertTrue(AnimeShaderConfig.OFF.isOff)
    }

    @Test
    fun `only anime counts as anime`() {
        assertTrue(AnimeShaderPolicy.isAnimeId("kitsu:265:3"))
        assertTrue(AnimeShaderPolicy.isAnimeId("anidb:1"))
        assertFalse(AnimeShaderPolicy.isAnimeId("tt0903747:1:1"))
        assertFalse(AnimeShaderPolicy.isAnimeId(null))
        assertTrue(AnimeShaderPolicy.isAnimeMeta(listOf("Animation", "Drama"), "Japan"))
        assertTrue(AnimeShaderPolicy.isAnimeMeta(listOf("Anime"), null))
        assertFalse(AnimeShaderPolicy.isAnimeMeta(listOf("Animation"), "United States"))
        assertFalse(AnimeShaderPolicy.isAnimeMeta(listOf("Drama"), "Japan"))
    }

    @Test
    fun `HDR and large pictures are left alone`() {
        assertTrue(AnimeShaderPolicy.suitsVideo(1920, 1080, isHdr = false))
        assertFalse(AnimeShaderPolicy.suitsVideo(1920, 1080, isHdr = true))
        assertFalse(AnimeShaderPolicy.suitsVideo(2560, 1440, isHdr = false))
        assertFalse(AnimeShaderPolicy.suitsVideo(3840, 2160, isHdr = false))
    }

    @Test
    fun `it takes two bad reports close together to count as slow`() {
        val detector = AnimeShaderSlowDetector()
        assertFalse(detector.onDroppedFrames(50, 5_000, nowMs = 10_000))
        assertTrue(detector.onDroppedFrames(50, 5_000, nowMs = 15_000))

        assertFalse(detector.onDroppedFrames(50, 5_000, nowMs = 20_000))
        assertFalse("too far apart", detector.onDroppedFrames(50, 5_000, nowMs = 200_000))

        detector.reset()
        repeat(5) { assertFalse("slow trickle", detector.onDroppedFrames(50, 60_000, nowMs = 1_000L * it)) }
        repeat(5) { assertFalse("a few after a seek", detector.onDroppedFrames(6, 200, nowMs = 1_000L * it)) }
    }

    @Test
    fun `a 1080p picture is made larger whatever the shader file's line ends`() {
        val name = AnimeShaderFiles.fileNames(AnimeShaderConfig(upscale = true, sharpen = null)).single()
        val unix = java.io.File("src/main/assets/anime4k/$name").readText().replace("\r\n", "\n")
        listOf(unix, unix.replace("\n", "\r\n")).forEach { source ->
            val passes = MpvUserShaderParser.parse(AnimeShaderFiles.withMinimumUpscaleTarget(source))
            val plan = AnimeShaderEffect.planFor(passes, 1920, 1080, 1920, 1080)
            org.junit.Assert.assertEquals(MpvTextureSize(2560, 1440), plan.outputSize)
        }
    }
}
