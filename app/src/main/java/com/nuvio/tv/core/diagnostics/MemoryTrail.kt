package com.nuvio.tv.core.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * How much memory the app used over time, for the debug report. It is kept in a file, because the
 * interesting part is what came before a crash, and the log in memory is gone by then.
 */
internal object MemoryTrail {
    private const val FILE_NAME = "memory_trail.txt"
    private const val PREVIOUS_FILE_NAME = "memory_trail_previous.txt"
    private const val EVERY_MS = 2 * 60_000L
    private const val MB = 1024L * 1024L

    /** The start of a run tells little; the last two hours before a crash are enough. */
    internal const val MAX_LINES = 60

    private val lines = ArrayDeque<String>()
    private var app: Context? = null
    private var lastAt = 0L

    /** The trail of the run before this one is kept apart, so a restart after a crash doesn't lose it. */
    @Synchronized
    fun start(context: Context) {
        if (app != null) return
        app = context.applicationContext
        runCatching {
            val last = File(context.filesDir, FILE_NAME)
            if (last.isFile) last.copyTo(File(context.filesDir, PREVIOUS_FILE_NAME), overwrite = true)
            last.delete()
        }
    }

    /** Called often; writes a line every two minutes. */
    @Synchronized
    fun tick(now: Long = System.currentTimeMillis()) {
        if (lastAt != 0L && now - lastAt in 0 until EVERY_MS) return
        lastAt = now
        add(now, "")
    }

    @Synchronized
    fun note(what: String) = add(System.currentTimeMillis(), " · $what")

    private fun add(now: Long, suffix: String) {
        val context = app ?: return
        runCatching {
            val rt = Runtime.getRuntime()
            val info = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
            val line = line(
                time = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(now)),
                usedMb = (rt.totalMemory() - rt.freeMemory()) / MB,
                limitMb = rt.maxMemory() / MB,
                nativeMb = Debug.getNativeHeapAllocatedSize() / MB,
                freeMb = info.availMem / MB,
                boxLow = info.lowMemory
            ) + suffix
            keep(lines, line)
            File(context.filesDir, FILE_NAME).writeText(lines.joinToString("\n"))
        }
    }

    internal fun keep(lines: ArrayDeque<String>, line: String) {
        lines.addLast(line)
        while (lines.size > MAX_LINES) lines.removeFirst()
    }

    internal fun line(time: String, usedMb: Long, limitMb: Long, nativeMb: Long, freeMb: Long, boxLow: Boolean): String =
        "$time app=$usedMb/$limitMb MB native=$nativeMb MB boxFree=$freeMb MB" + if (boxLow) " LOW" else ""

    fun text(context: Context): String {
        fun read(name: String) = runCatching { File(context.filesDir, name).takeIf { it.isFile }?.readText() }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: "(nothing yet)"
        return "This run:\n${read(FILE_NAME)}\nThe run before:\n${read(PREVIOUS_FILE_NAME)}"
    }
}
