package com.nuvio.tv.link

import java.net.InetAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LinkLogTest {
    private val phone = InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 23))

    @Before @After fun empty() { LinkLog.clear() }

    @Test fun `says whether anything got here, without whole addresses`() {
        LinkLog.note("Home button setup: wait")
        assertTrue("=no" in LinkLog.steps())
        repeat(3) { LinkLog.note("found this TV", phone) }
        LinkLog.note("opened the page", phone)
        val said = LinkLog.steps()
        assertTrue(said, "=yes" in said && "device .23: found this TV (3 times" in said && "device .23: opened the page" in said)
        assertFalse("192.168" in said)
    }

    @Test fun `keeps only the newest`() {
        repeat(200) { LinkLog.note("step $it", phone) }
        val lines = LinkLog.steps().lines()
        assertEquals(61, lines.size)
        assertTrue(lines.last().endsWith("step 199"))
    }
}
