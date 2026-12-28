package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.AnimeSharpenLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimeShaderStatusTest {
    private val both = AnimeShaderConfig(upscale = true, sharpen = AnimeSharpenLevel.BALANCED)

    @Test
    fun `names only what really runs`() {
        assertEquals(AnimeShaderStatus(true, AnimeSharpenLevel.BALANCED), AnimeShaderStatus.of(both, upscaled = true, lowered = false))
        // Upscale is switched on but this picture was not made larger.
        assertFalse(AnimeShaderStatus.of(both, upscaled = false, lowered = false).upscaled)
    }

    @Test
    fun `says off when the GPU refuses`() {
        assertTrue(AnimeShaderStatus.of(both, upscaled = null, lowered = false).isOff)
    }
}
