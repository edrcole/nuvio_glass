package com.nuvio.tv.core.plugin

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.Job
import okhttp3.Call

/**
 * Ends one plugin search the moment its caller gives up on it. The search itself can be deep inside a script or a
 * download, where a cancelled coroutine isn't noticed, so a child job listens instead: it has no work of its own and
 * is done as soon as the caller is cancelled.
 */
class PluginStop(caller: Job?) {
    private val calls: MutableSet<Call> = ConcurrentHashMap.newKeySet()
    private val lock = Any()
    private var interrupt: (() -> Unit)? = null

    @Volatile
    var isStopped: Boolean = false
        private set

    private val listener: CompletableJob = Job(caller)

    init {
        listener.invokeOnCompletion { cause -> if (cause != null) stop() }
    }

    /** What ends the running script; null once the script engine is about to be released. */
    fun interruptWith(action: (() -> Unit)?) = synchronized(lock) {
        interrupt = action
        if (isStopped) runInterrupt()
    }

    fun add(call: Call) {
        calls.add(call)
        if (isStopped) call.cancel()
    }

    fun remove(call: Call) {
        calls.remove(call)
    }

    /** Must be called when the search is over, because the caller waits for the listener. */
    fun close() {
        listener.complete()
        calls.forEach { it.cancel() }
        calls.clear()
    }

    private fun stop() {
        isStopped = true
        calls.forEach { it.cancel() }
        synchronized(lock) { runInterrupt() }
    }

    private fun runInterrupt() {
        runCatching { interrupt?.invoke() }
    }
}
