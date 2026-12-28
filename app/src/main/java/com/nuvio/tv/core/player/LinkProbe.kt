package com.nuvio.tv.core.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.nuvio.tv.ui.screens.player.PlayerMediaSourceFactory
import com.nuvio.tv.ui.screens.player.PlayerPlaybackNetworking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Asks a link for its first bytes before it is played, to catch the ones that answer with an error, a web page
 * or a short "not ready" clip. Only links that are clearly dead are turned down: when in doubt the player tries.
 */
internal object LinkProbe {
    private const val TAG = "LinkProbe"
    /** A debrid add-on may need well over ten seconds to answer the first time it is asked for a file. */
    private const val TIMEOUT_SECONDS = 15L
    private const val MB = 1_000_000L
    /** Smaller than this can't be a film or an episode. */
    private const val SMALLEST_VIDEO_BYTES = 15 * MB
    /** Far less than any title takes; the "not ready" clips are about 3 MB. */
    private const val CLIP_BYTES = 5 * MB
    private const val MIN_RUNTIME_MINUTES = 20
    /** Answers about the way it was asked, or about being busy: they say nothing about the link. */
    private val UNSURE_CODES = setOf(405, 406, 408, 416, 425, 429)

    suspend fun isDead(
        url: String?,
        headers: Map<String, String>?,
        expectedBytes: Long?,
        runtimeMinutes: Int?,
        listedBytes: Long? = null
    ): Boolean {
        val address = url?.toHttpUrlOrNull() ?: return false
        if (address.host == "localhost" || address.host == "127.0.0.1" || address.host == "::1") return false
        return withContext(Dispatchers.IO) {
            val startedAt = System.nanoTime()
            val dead = runCatching {
                val given = headers.orEmpty().filterKeys { !it.equals("Range", ignoreCase = true) }
                val client = PlayerPlaybackNetworking.createHttpClient(given).newBuilder()
                    .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .build()
                val request = Request.Builder().url(address).header("Range", "bytes=0-1023")
                if (given.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                    request.header("User-Agent", PlayerMediaSourceFactory.DEFAULT_USER_AGENT)
                }
                given.forEach { (key, value) -> request.header(key, value) }
                client.newCall(request.build()).firstAnswer { response ->
                    looksDead(
                        code = response.code,
                        contentType = response.header("Content-Type"),
                        totalBytes = totalBytes(response.code, response.header("Content-Range"), response.header("Content-Length")),
                        isPlaylist = response.request.url.encodedPath.let { it.endsWith(".m3u8") || it.endsWith(".mpd") },
                        expectedBytes = expectedBytes,
                        runtimeMinutes = runtimeMinutes,
                        listedBytes = listedBytes
                    )
                }
            }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else false }
            Log.i(TAG, "dead=$dead in ${(System.nanoTime() - startedAt) / 1_000_000} ms")
            dead
        }
    }

    /** [judge] on the answer, or false when there was none in time. The body is never read. */
    private suspend fun Call.firstAnswer(judge: (Response) -> Boolean): Boolean = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = waiting.resume(false)
            override fun onResponse(call: Call, response: Response) {
                val dead = runCatching { response.use(judge) }.getOrDefault(false)
                // A server that ignores the range would go on sending the whole file.
                call.cancel()
                waiting.resume(dead)
            }
        })
    }

    internal fun totalBytes(code: Int, contentRange: String?, contentLength: String?): Long? =
        if (code == 206) contentRange?.substringAfterLast('/')?.trim()?.toLongOrNull() else contentLength?.trim()?.toLongOrNull()

    internal fun looksDead(
        code: Int,
        contentType: String?,
        totalBytes: Long?,
        isPlaylist: Boolean,
        expectedBytes: Long?,
        runtimeMinutes: Int?,
        listedBytes: Long? = null
    ): Boolean {
        if (code in UNSURE_CODES) return false
        if (code >= 400) return true
        val type = contentType.orEmpty().substringBefore(';').trim().lowercase()
        if (type == "text/html" || type == "application/json") return true
        // A playlist is a small text file; its size says nothing.
        if (isPlaylist || type.startsWith("text/") || "mpegurl" in type || "dash" in type || type.endsWith("xml")) return false
        val total = totalBytes?.takeIf { it > 0L } ?: return false
        if (expectedBytes != null && expectedBytes >= 100 * MB && total < expectedBytes / 10) return true
        if (total >= SMALLEST_VIDEO_BYTES) return false
        // The size in the link's text can be a whole season's, so it only counts against a tiny file.
        if (listedBytes != null && listedBytes >= 100 * MB) return true
        return if (runtimeMinutes == null) total < CLIP_BYTES else runtimeMinutes >= MIN_RUNTIME_MINUTES
    }

    /** Whether the internet works, so a link isn't blamed for a connection that is down. */
    fun isOnline(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }.getOrDefault(true)
}
