package com.nuvio.tv.link.home

import android.content.Context
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The Home button setup a phone does over Wi-Fi, done by the TV on itself when its page in a browser asks. */
internal object OwnHomeSetup {
    /** [step] gets the names the page knows: wait, allow, work, and one for how it ended. */
    suspend fun run(context: Context, undo: Boolean, step: (String) -> Unit) {
        step("wait")
        var busy = false
        val end = try {
            val key = withContext(Dispatchers.IO) { AdbKey.load(File(context.noBackupFilesDir, "own_adb.key")) }
            // This TV itself. Nothing leaves it.
            TvAdb.use("127.0.0.1", key, asking = { step("allow") }) { adb ->
                step("work")
                if (undo) HomeSetup.undo(adb::shell) else HomeSetup.run(adb::shell)
            }
        } catch (e: IOException) {
            busy = e is TvBusy
            null
        }
        step(
            when (end) {
                HomeSetup.End.DONE -> "done"
                HomeSetup.End.DONE_SLOWER -> "slower"
                HomeSetup.End.UNDONE -> "undone"
                HomeSetup.End.OTHER_TV -> "other"
                HomeSetup.End.NO_APP -> "old"
                HomeSetup.End.NOT_CHOSEN -> "off"
                HomeSetup.End.NOT_KEPT -> "kept"
                null -> if (busy) "busy" else "fail"
            }
        )
    }
}
