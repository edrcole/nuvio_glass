package com.nuvio.tv.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OneTubePreviewHandoffTest {
    private val preview = OneTubePreviewHandoff.Spot("a", 40_000, 600_000, 0)

    @Test fun `a video opened from its preview goes on from there`() {
        assertEquals(40_000L to 600_000L, OneTubePreviewHandoff.furthest(preview, null))
        assertEquals(40_000L to 600_000L, OneTubePreviewHandoff.furthest(preview, 12_000L to 600_000L))
    }

    @Test fun `someone already further into the video keeps their place`() {
        assertEquals(300_000L to 600_000L, OneTubePreviewHandoff.furthest(preview, 300_000L to 600_000L))
    }

    @Test fun `without a preview the saved place stands`() {
        assertEquals(300_000L to 600_000L, OneTubePreviewHandoff.furthest(null, 300_000L to 600_000L))
        assertNull(OneTubePreviewHandoff.furthest(null, null))
    }
}
