package com.nuvio.tv.core.diagnostics

import java.util.concurrent.TimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashCaptureTest {
    @Test
    fun `only the system's own clean-up timeout is ignored`() {
        val timeout = TimeoutException("GcWatcher.finalize() timed out after 10 seconds")
        assertTrue(CrashCapture.isSystemStall("FinalizerWatchdogDaemon", timeout))
        assertFalse(CrashCapture.isSystemStall("main", timeout))
        assertFalse(CrashCapture.isSystemStall("FinalizerWatchdogDaemon", OutOfMemoryError()))
        assertFalse(CrashCapture.isSystemStall("FinalizerDaemon", IllegalStateException()))
    }

    @Test
    fun `the memory trail keeps the newest lines`() {
        val lines = ArrayDeque<String>()
        repeat(MemoryTrail.MAX_LINES + 5) { MemoryTrail.keep(lines, "$it") }
        assertEquals(MemoryTrail.MAX_LINES, lines.size)
        assertEquals("5", lines.first())
    }

    @Test
    fun `a line says when the box itself is short`() {
        assertEquals(
            "01-01 10:42:00 app=336/384 MB native=90 MB boxFree=120 MB LOW",
            MemoryTrail.line("01-01 10:42:00", 336, 384, 90, 120, true)
        )
    }
}
