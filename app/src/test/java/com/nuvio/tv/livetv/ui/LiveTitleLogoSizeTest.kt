package com.nuvio.tv.livetv.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveTitleLogoSizeTest {
    @Test fun `a usual logo is as tall as asked`() {
        val size = titleLogoSize(Size(500f, 200f), 60.dp, 380.dp)!!
        assertEquals(60f, size.height.value, 0.01f)
        assertEquals(150f, size.width.value, 0.01f)
    }

    @Test fun `a long thin logo stops at the widest and keeps its shape`() {
        val size = titleLogoSize(Size(1000f, 100f), 60.dp, 380.dp)!!
        assertEquals(380f, size.width.value, 0.01f)
        assertEquals(38f, size.height.value, 0.01f)
    }

    @Test fun `no size, no logo`() = assertNull(titleLogoSize(Size.Unspecified, 60.dp, 380.dp))
}
