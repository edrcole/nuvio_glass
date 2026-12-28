package com.nuvio.tv.livetv.ui

import androidx.compose.ui.graphics.Color
import com.nuvio.tv.livetv.model.LIVE_LAYOUT_CLASSIC
import com.nuvio.tv.livetv.model.LIVE_LAYOUT_NEW
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.newLiveLayout
import com.nuvio.tv.ui.theme.NuvioColorScheme
import com.nuvio.tv.ui.theme.ThemeColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveStageTest {
    private val theme = NuvioColorScheme(ThemeColors.White)
    private val black = NuvioColorScheme(ThemeColors.White, amoledMode = true, amoledSurfacesMode = true)
    private val min = 60_000L

    @Test
    fun `the new layout is the default and only Classic turns it off`() {
        assertTrue(LiveTvSettings().newLiveLayout)
        assertTrue(LiveTvSettings(liveLayout = LIVE_LAYOUT_NEW).newLiveLayout)
        assertTrue(LiveTvSettings(liveLayout = "SOMETHING_LATER").newLiveLayout)
        assertFalse(LiveTvSettings(liveLayout = LIVE_LAYOUT_CLASSIC).newLiveLayout)
    }

    @Test
    fun `match theme becomes the theme's plain background and picked backdrops stay`() {
        val flat = GuideColors.stageBackdrop("auto", theme)
        assertTrue(GuideColors.isFlat(flat))
        assertEquals(theme.Background, GuideColors.flatColor(flat))
        assertEquals(flat, GuideColors.stageBackdrop(flat, theme))
        assertEquals(GuideColors.BLACK_BACKDROP, GuideColors.stageBackdrop("auto", black))
        listOf("ocean", "forest", "berry").forEach {
            assertEquals(GuideColors.backdrop(it, theme).let { key -> if (key.startsWith("auto:")) flat else key }, GuideColors.stageBackdrop(it, theme))
        }
    }

    @Test
    fun `fills are told apart on a normal theme and by their edge on pure black`() {
        val p = stagePaletteOf(theme)
        assertEquals(5, setOf(p.cell, p.channel, p.onNow, p.focus, p.past).size)
        assertEquals(Color.Transparent, p.edge)
        val b = stagePaletteOf(black)
        listOf(b.cell, b.channel, b.onNow, b.past, b.panel).forEach { assertEquals(Color.Black, it) }
        assertNotEquals(Color.Transparent, b.edge)
        assertNotEquals(Color.Black, b.focus)
    }

    @Test
    fun `second line says what is left, that it ended, or when it starts`() {
        val now = 100 * min
        assertEquals("30m left", stageShowLine(now - 30 * min, now + 30 * min, now, true))
        assertEquals("Ended", stageShowLine(now - 60 * min, now, now, true))
        val next = stageShowLine(now + 30 * min, now + 120 * min, now, true)
        assertEquals(formatClock(now + 30 * min, true) + " · 1h 30m", next)
        assertEquals(formatClock(now + 30 * min, true), stageShowLine(now + 30 * min, now + 120 * min, now, true, narrow = true))
        assertEquals("30m", stageLength(30 * min))
        assertEquals("2h", stageLength(120 * min))
    }
}
