package com.nuvio.tv.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSettingsTunnelingAudioTest {

    @Test
    fun tunnelingActive_disablesNightMode_withoutLosingStoredValues() {
        val settings = PlayerSettings(
            decoderPriority = 1,
            tunnelingEnabled = true,
            skipSilence = true,
            nightMode = NightMode.STRONG,
            downmixEnabled = true
        )

        assertTrue(settings.effectiveTunnelingEnabled)
        assertFalse(settings.effectiveDownmixEnabled)
        assertEquals(NightMode.OFF, settings.effectiveNightMode)
        assertTrue(settings.skipSilence)
        assertEquals(NightMode.STRONG, settings.nightMode)
    }

    @Test
    fun tunnelingOff_withDeviceDecoderPriority_restoresNightMode() {
        val settings = PlayerSettings(
            decoderPriority = 1,
            tunnelingEnabled = false,
            skipSilence = true,
            nightMode = NightMode.MEDIUM
        )

        assertFalse(settings.effectiveTunnelingEnabled)
        assertFalse(settings.isPreferAppDecoder)
        assertEquals(NightMode.MEDIUM, settings.effectiveNightMode)
    }

    @Test
    fun preferAppDecoder_blocksTunneling_andEnablesNightMode() {
        val settings = PlayerSettings(
            decoderPriority = 2,
            tunnelingEnabled = true,
            skipSilence = true,
            nightMode = NightMode.LIGHT,
            downmixEnabled = true
        )

        assertFalse(settings.isTunnelingCompatible)
        assertFalse(settings.effectiveTunnelingEnabled)
        assertTrue(settings.effectiveDownmixEnabled)
        assertEquals(NightMode.LIGHT, settings.effectiveNightMode)
    }
}
