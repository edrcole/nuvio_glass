package com.nuvio.tv.livetv.ui

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveStagePartsTest {
    private fun logo(vararg colors: Long) = colors.map { it.toInt() }.toIntArray()

    @Test fun `only logos of one shade need an edge`() {
        assertEquals(LogoShades.Shade.DARK, LogoShades.shadeOf(logo(0xFF101010, 0xFF202020, 0x00FFFFFF)))
        assertEquals(LogoShades.Shade.LIGHT, LogoShades.shadeOf(logo(0xFFFFFFFF, 0xFFF0F0F0, 0x00000000)))
        assertEquals(LogoShades.Shade.MIXED, LogoShades.shadeOf(logo(0xFF101010, 0xFFFFFFFF)))
        assertEquals(LogoShades.Shade.MIXED, LogoShades.shadeOf(logo(0xFFFF0000)))
        assertEquals(LogoShades.Shade.MIXED, LogoShades.shadeOf(logo(0x00000000)))
    }

    @Test fun `the picture grows from its place to the whole screen`() {
        val small = Rect(100f, 50f, 500f, 275f)
        assertEquals(small, grownRect(small, 1920, 1080, 0f))
        assertEquals(Rect(0f, 0f, 1920f, 1080f), grownRect(small, 1920, 1080, 1f))
        assertEquals(Rect(50f, 25f, 1210f, 677.5f), grownRect(small, 1920, 1080, 0.5f))
        assertEquals(0f, controlsAlpha(0.5f))
        assertEquals(1f, controlsAlpha(1f))
    }

    @Test fun `every settings section has its own part of the settings`() {
        val keys = CardSection.entries.flatMap { it.keys }
        assertEquals(keys.size, keys.toSet().size)
    }
}
