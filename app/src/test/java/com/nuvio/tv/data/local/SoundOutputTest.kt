package com.nuvio.tv.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class SoundOutputTest {

    @Test
    fun automaticIsTheDefault() {
        assertEquals(SoundOutput.AUTO, PlayerSettings().soundOutput)
    }

    @Test
    fun dolbyNeedsTheAppsOwnDecoders() {
        assertEquals(
            SoundOutput.DOLBY_51,
            PlayerSettings(forceOpticalPassthrough = true, decoderPriority = 1).soundOutput
        )
        assertEquals(
            SoundOutput.AUTO,
            PlayerSettings(forceOpticalPassthrough = true, decoderPriority = 0).soundOutput
        )
    }

    @Test
    fun stereoIsManualModeWithTwoChannels() {
        val stereo = PlayerSettings(
            surroundFormatMode = SurroundFormatMode.MANUAL,
            surroundChannelTarget = SurroundChannelTarget.CH_2_0
        )
        assertEquals(SoundOutput.STEREO, stereo.soundOutput)
        assertEquals(
            SoundOutput.AUTO,
            stereo.copy(surroundFormatMode = SurroundFormatMode.AUTO).soundOutput
        )
    }
}
