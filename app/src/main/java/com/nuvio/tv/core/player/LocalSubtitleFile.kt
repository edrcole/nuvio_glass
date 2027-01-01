package com.nuvio.tv.core.player

import android.net.Uri
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.buffer
import okio.source
import java.io.File
import java.io.IOException

/** Subtitles saved on this device, such as those kept with a downloaded video. The web downloader can't open them. */
internal object LocalSubtitleFile {
    fun isLocal(url: String): Boolean = url.startsWith("file:", ignoreCase = true)

    /** Blocking: call off the main thread. */
    fun read(url: String, languageHint: String?, maxBytes: Int? = null): String {
        val file = Uri.parse(url).path?.let(::File)?.takeIf { it.isFile } ?: throw IOException("Saved subtitle is missing")
        return file.source().buffer().asResponseBody(null, file.length()).use { SubtitleDownloadBody.decode(it, languageHint, maxBytes) }
    }
}
