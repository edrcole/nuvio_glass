package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeldVideoFrameTest {
    @Test fun `the copy keeps the shape of the picture and stays small`() {
        assertEquals(960 to 540, heldFrameSize(3840, 2160))
        assertEquals(960 to 400, heldFrameSize(1920, 800))
        assertEquals(405 to 720, heldFrameSize(405, 720))
    }

    @Test fun `no picture, no copy`() {
        assertNull(heldFrameSize(0, 0))
        assertNull(heldFrameSize(1920, 1))
    }
}
