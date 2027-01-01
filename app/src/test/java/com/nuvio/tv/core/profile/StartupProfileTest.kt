package com.nuvio.tv.core.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class StartupProfileTest {
    private fun start(remember: Boolean = true, ever: Boolean = true, id: Int = 2, ready: Boolean = true, pins: Map<Int, Boolean>? = emptyMap()) =
        StartupProfile.of(remember, ever, id, ready, pins)

    @Test fun `the last profile opens by itself`() = assertEquals(StartupProfile.OPEN, start(pins = mapOf(1 to true, 2 to false)))

    @Test fun `a profile with a PIN always asks`() = assertEquals(StartupProfile.ASK, start(pins = mapOf(2 to true)))

    @Test fun `nothing opens before the PINs and the saved profile are known`() {
        assertEquals(StartupProfile.WAIT, start(pins = null))
        assertEquals(StartupProfile.WAIT, start(id = 1, ready = false))
    }

    @Test fun `with the setting off, or nothing picked yet, it asks`() {
        assertEquals(StartupProfile.ASK, start(remember = false))
        assertEquals(StartupProfile.ASK, start(ever = false))
    }
}
