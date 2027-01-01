package com.nuvio.one.wear

import com.nuvio.one.wear.link.Status
import com.nuvio.one.wear.ui.NOW
import com.nuvio.one.wear.ui.REMOTE
import com.nuvio.one.wear.ui.SPORTS
import com.nuvio.one.wear.ui.TOOLS
import com.nuvio.one.wear.ui.pagesFor
import org.junit.Assert.assertEquals
import org.junit.Test

class PagesTest {
    @Test fun `pages for the TV are there only with a TV`() {
        assertEquals(5, pagesFor(Status.ON, known = true, music = false).size)
        assertEquals(5, pagesFor(Status.CONNECTING, known = false, music = false).size)
        for (s in listOf(Status.TV_OFF, Status.LET_GO, Status.PHONE_AWAY)) {
            assertEquals(listOf(SPORTS, TOOLS), pagesFor(s, known = true, music = false))
            assertEquals(listOf(NOW, SPORTS, TOOLS), pagesFor(s, known = true, music = true))
        }
    }

    @Test fun `a new watch says how to connect`() {
        assertEquals(listOf(REMOTE, SPORTS, TOOLS), pagesFor(Status.NO_TV, known = false, music = false))
        assertEquals(listOf(NOW, SPORTS, TOOLS), pagesFor(Status.NO_TV, known = false, music = true))
    }
}
