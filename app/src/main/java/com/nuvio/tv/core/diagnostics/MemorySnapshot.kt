package com.nuvio.tv.core.diagnostics

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Debug
import androidx.core.content.ContextCompat
import com.nuvio.tv.BuildConfig
import java.io.File
import kotlin.concurrent.thread

/**
 * Writes down what the app holds in memory, to find what fills it up. Only in test builds, and only when a computer
 * connected for debugging asks: `adb shell am broadcast -a nuvio.MEMORY_SNAPSHOT`.
 */
internal object MemorySnapshot {
    private const val ASK = "nuvio.MEMORY_SNAPSHOT"
    private var listening = false

    fun listen(context: Context) {
        val app = context.applicationContext
        if (listening || !BuildConfig.DEBUG || !app.packageName.endsWith(".test")) return
        listening = true
        // Only the debugging shell holds this permission; other apps can't ask.
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                thread(name = "memory-snapshot") {
                    val file = File(app.getExternalFilesDir(null) ?: return@thread, "memory.hprof")
                    runCatching { file.delete(); Debug.dumpHprofData(file.path) }.onFailure { file.delete() }
                }
            }
        }, IntentFilter(ASK), android.Manifest.permission.DUMP, null, ContextCompat.RECEIVER_EXPORTED)
    }
}
