package com.nuvio.tv.core.plugin

import io.mockk.mockk
import io.mockk.verify
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginStopTest {

    @Test
    fun `a busy search is stopped at once and not only when it ends by itself`() = runBlocking {
        val started = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        val call = mockk<Call>(relaxed = true)
        var ended = false
        val search = launch(Dispatchers.IO) {
            val stop = PluginStop(coroutineContext[Job])
            stop.add(call)
            stop.interruptWith { interrupted.countDown() }
            started.countDown()
            // Blocks its thread, as a script does.
            ended = interrupted.await(10, TimeUnit.SECONDS)
            stop.close()
        }
        started.await(5, TimeUnit.SECONDS)
        search.cancel()
        withTimeout(5_000) { search.join() }
        assertTrue(ended)
        verify { call.cancel() }
    }

    @Test
    fun `a download that starts after the stop is cancelled`() {
        val caller = Job()
        val stop = PluginStop(caller)
        caller.cancel()
        assertTrue(stop.isStopped)
        val late = mockk<Call>(relaxed = true)
        stop.add(late)
        verify { late.cancel() }
    }

    @Test
    fun `a released script engine is never reached`() {
        val caller = Job()
        val stop = PluginStop(caller)
        var reached = 0
        stop.interruptWith { reached++ }
        stop.interruptWith(null)
        caller.cancel()
        assertEquals(0, reached)
    }

    @Test
    fun `a search that ends by itself is not a stop and does not hold its caller`() = runBlocking {
        val caller = Job()
        val stop = PluginStop(caller)
        stop.close()
        assertFalse(stop.isStopped)
        caller.complete()
        withTimeout(5_000) { caller.join() }
    }
}
