package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.player.AudioPassthroughPolicy.Group
import com.nuvio.tv.ui.screens.player.LosslessRouteMemory.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LosslessRouteMemoryTest {
    private val memory = LosslessRouteMemory()
    private val route = "type:hdmi|name:soundbar"

    private fun next(
        url: String = "film",
        group: Group = Group.TRUEHD,
        canPassThrough: Boolean = true,
        deviceSends: Boolean = false,
        noDecoder: Boolean = true
    ) = memory.nextStep(url, group, canPassThrough, deviceSends, noDecoder)

    @Test
    fun `the device is tried first, then the sound is decoded, then nothing is left`() {
        assertEquals(Step.DEVICE, next())
        assertEquals(Step.DECODE, next(deviceSends = true))
        assertNull(next(deviceSends = true))
        assertEquals(Step.DEVICE, next(url = "next film"))
    }

    @Test
    fun `a device that was sending already goes straight to decoding`() {
        assertEquals(Step.DECODE, next(deviceSends = true))
    }

    @Test
    fun `an output that failed is left to the other fallbacks once the device was tried`() {
        assertEquals(Step.DEVICE, next(noDecoder = false))
        assertNull(next(noDecoder = false))
    }

    @Test
    fun `sound that has to be decoded anyway never goes to the device`() {
        assertEquals(Step.DECODE, next(canPassThrough = false))
        assertEquals(Step.DECODE, next(group = Group.DTS))
    }

    @Test
    fun `a failure counts for its own output and format only`() {
        memory.repackingFailed(route, Group.TRUEHD, whileOpening = true)
        assertEquals(setOf(Group.TRUEHD), memory.deviceGroups(route, emptySet(), 1))
        assertTrue(memory.deviceGroups("type:hdmi|name:other", emptySet(), 1).isEmpty())
        assertTrue(memory.deviceGroups(null, emptySet(), 1).isEmpty())
    }

    @Test
    fun `it is saved once it works, and only until the app is updated`() {
        assertNull(memory.confirmDevice(route, Group.TRUEHD, 1))
        memory.repackingFailed(route, Group.TRUEHD, whileOpening = true)
        val entry = memory.confirmDevice(route, Group.TRUEHD, 1)!!
        assertNull(memory.confirmDevice(route, Group.TRUEHD, 1))
        memory.forget()
        assertEquals(setOf(Group.TRUEHD), memory.deviceGroups(route, setOf(entry), 1))
        assertTrue(memory.deviceGroups(route, setOf(entry), 2).isEmpty())
    }

    @Test
    fun `an output that broke off during a film is not saved`() {
        memory.repackingFailed(route, Group.TRUEHD, whileOpening = false)
        assertEquals(setOf(Group.TRUEHD), memory.deviceGroups(route, emptySet(), 1))
        assertNull(memory.confirmDevice(route, Group.TRUEHD, 1))
    }
}
