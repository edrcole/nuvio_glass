package com.nuvio.tv.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicePerformanceTest {
    private var now = 0L

    /** [seconds] of steady scrolling on [screen], with [late] of every 100 frames late. True if it asked for help. */
    private fun StutterWatch.browse(screen: String?, seconds: Int, late: Int): Boolean {
        var asked = false
        repeat(seconds * 50) { i ->
            now += 20
            if (frame(now, screen, i % 100 < late)) asked = true
        }
        return asked
    }

    @Test fun `steady stutter while browsing is noticed`() {
        assertTrue(StutterWatch().browse("home", 60, 40))
        assertFalse(StutterWatch().browse("home", 60, 10))
    }

    @Test fun `start up, short stutters and players do not count`() {
        val starting = StutterWatch()
        assertFalse(starting.browse("home", 29, 90))
        assertFalse(starting.browse("home", 20, 0))
        val brief = StutterWatch()
        brief.browse("home", 31, 0)
        repeat(4) {
            assertFalse(brief.browse("home", 10, 50))
            assertFalse(brief.browse("home", 10, 0))
        }
        assertFalse(StutterWatch().browse(null, 90, 90))
    }

    @Test fun `everything is off until accepted, and it is offered only once`() {
        val big = PerformanceState()
        assertFalse(big.lighter || big.seeAllRows || big.shouldOffer)
        val small = PerformanceState(smallBox = true)
        assertFalse(small.lighter || small.seeAllRows)
        assertTrue(small.shouldOffer)
        assertTrue(big.copy(stuttered = true).shouldOffer)
        assertFalse(small.copy(offered = true).shouldOffer)
        assertFalse(small.copy(lighter = true).shouldOffer)
    }

    @Test fun `See all comes with Performance mode unless the viewer chose otherwise`() {
        assertTrue(PerformanceState(lighter = true).seeAllRows)
        assertFalse(PerformanceState(lighter = true, seeAllChoice = false).seeAllRows)
        assertTrue(PerformanceState(seeAllChoice = true).seeAllRows)
    }

    @Test fun `box size and screens`() {
        val gb = 1024L * 1024 * 1024
        assertTrue(DevicePerformance.isSmallBox(false, gb))
        assertTrue(DevicePerformance.isSmallBox(true, 4 * gb))
        assertFalse(DevicePerformance.isSmallBox(false, 2 * gb))
        assertFalse(DevicePerformance.isSmallBox(false, 0))
        assertEquals("detail", DevicePerformance.browsingScreen("detail/{id}?x={x}"))
        assertNull(DevicePerformance.browsingScreen("player/{url}"))
        assertNull(DevicePerformance.browsingScreen(null))
    }

    @Test fun `only a known launcher on its own keeps the screen description empty`() {
        val projectivy = "com.spocky.projengmenu"
        assertTrue(onlyKnownLaunchers(listOf(projectivy), exploresByTouch = false))
        assertFalse(onlyKnownLaunchers(listOf(projectivy), exploresByTouch = true))
        assertFalse(onlyKnownLaunchers(listOf(projectivy, "com.google.android.marvin.talkback"), false))
        assertFalse(onlyKnownLaunchers(listOf(projectivy, ""), false))
        assertFalse(onlyKnownLaunchers(emptyList(), false))
        assertEquals(listOf(projectivy, "a.b"), servicePackages("$projectivy/.Keys:a.b/c.D"))
        assertTrue(servicePackages(null).isEmpty())
    }
}
