package com.nuvio.tv.youtube

import android.util.Log
import java.io.InterruptedIOException
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** One of YouTube's media addresses, and the headers a request to it must carry. */
internal data class OneTubeLink(val url: String, val headers: Map<String, String>)

/**
 * Replaces a OneTube video's links while it plays.
 *
 * YouTube serves some links for about the first minute of a video only and answers anything later with
 * HTTP 403. Rebuilding the player for that shows a loading screen, and a skip past the minute meets it
 * at once. The same file is offered under other links though, byte for byte, so the request that was
 * refused can simply be sent to one of those, and the player never notices.
 *
 * [checkAhead] asks for a few bytes past the minute soon after the start, so the new links are usually
 * there before anyone gets that far.
 */
internal object OneTubeLinkSwap {
    private const val TAG = "OneTubeLinkSwap"
    private const val LOOKUP_WAIT_MS = 15_000L
    private const val CHECK_DELAY_MS = 3_000L
    private const val CHECK_AT_SECONDS = 120.0
    private const val SHORTEST_CHECKED_SECONDS = 90.0
    private const val MAX_HOPS = 3
    private const val MAX_BATCHES = 64

    /** Which file an address serves: the format, and when and how large it was encoded. */
    private data class MediaFile(val itag: String, val modified: String, val length: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Addresses YouTube handed out in one answer share an id; a refusal always concerns all of them.
    private val replacements = ConcurrentHashMap<String, Map<MediaFile, OneTubeLink>>()
    private val batchHeaders = ConcurrentHashMap<String, Map<String, String>>()
    private val checked: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val unused = ConcurrentHashMap<String, YtPlayable>()
    private val lookups = HashMap<String, Deferred<Boolean>>()

    private val manifestAddress = Regex("^http://127\\.0\\.0\\.1:\\d+/yt/([^/]+)\\.mpd$")

    /** The video a player address belongs to, when it is a manifest from [YouTubeMpdServer]. */
    fun videoIdOf(playerUrl: String): String? = manifestAddress.find(playerUrl)?.groupValues?.get(1)

    fun isMediaLink(url: String): Boolean = batchOf(url) != null && fileOf(url) != null

    /** What to ask instead of [url], or null when [url] itself is the one to use. */
    fun linkFor(url: String): OneTubeLink? {
        var current: OneTubeLink? = null
        repeat(MAX_HOPS) {
            val at = current?.url ?: url
            val file = fileOf(at) ?: return current
            current = replacements[batchOf(at)]?.get(file) ?: return@repeat
        }
        // A rebuilt player reads the new links from the manifest but may still carry the old headers.
        return current ?: batchHeaders[batchOf(url)]?.let { OneTubeLink(url, it) }
    }

    /**
     * YouTube refused [url]. Waits for other links and says whether [linkFor] now has one for this file.
     * Blocks, so only for a loading thread. An interrupted wait leaves the lookup running for the next request.
     */
    fun replace(
        videoId: String,
        url: String,
        lookUp: suspend (String) -> YtPlayable? = { OneTubeStreamRefresh.lookUpAgain(it) },
        linksOf: (String) -> List<String> = YouTubeMpdServer::mediaLinks
    ): Boolean {
        val batch = batchOf(url) ?: return false
        val file = fileOf(url) ?: return false
        replacements[batch]?.let { return file in it }
        if (unused.containsKey(videoId)) return false
        val lookup = synchronized(lookups) {
            lookups[videoId]?.takeIf { it.isActive } ?: run {
                if (replacements[batch] != null) return@run null
                if (!OneTubeStreamRefresh.takeAttempt(videoId)) return false
                scope.async { fetch(videoId, batch, file, lookUp, linksOf) }.also { lookups[videoId] = it }
            }
        }
        try {
            if (lookup != null) runBlocking { withTimeoutOrNull(LOOKUP_WAIT_MS) { lookup.await() } }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("Stopped while waiting for new links")
        }
        return replacements[batch]?.containsKey(file) == true
    }

    private suspend fun fetch(
        videoId: String,
        batch: String,
        file: MediaFile,
        lookUp: suspend (String) -> YtPlayable?,
        linksOf: (String) -> List<String>
    ): Boolean {
        val refusedClient = OneTubeStreamRefresh.clientFor(videoId)
        val fresh = runCatching { lookUp(videoId) }.getOrNull()
        if (fresh == null || fresh.isLive) {
            OneTubeStreamRefresh.allowClient(refusedClient)
            Log.w(TAG, "$videoId: no other links")
            return false
        }
        OneTubeStreamRefresh.rememberRefreshed(videoId, fresh)
        val links = linksOf(videoId).mapNotNull { link -> fileOf(link)?.let { it to OneTubeLink(link, fresh.headers) } }.toMap()
        if (batchHeaders.size > MAX_BATCHES) batchHeaders.clear()
        links.values.forEach { link -> batchOf(link.url)?.let { batchHeaders[it] = fresh.headers } }
        val found = file in links
        if (found) {
            if (replacements.size > MAX_BATCHES) replacements.clear()
            replacements[batch] = links
        } else {
            // Not the same file, so the player has to start again; these links are kept for that.
            unused[videoId] = fresh
        }
        Log.i(TAG, "$videoId: ${links.size} new links from ${OneTubeStreamRefresh.clientFor(videoId)}, same file=$found")
        return found
    }

    /** New links [replace] fetched for a file the player was not reading. Handed out once. */
    fun takeUnused(videoId: String): YtPlayable? = unused.remove(videoId)?.takeIf { it.isFresh }

    /**
     * Runs [refusedAt] once for the answer [url] came from, a moment after the start: it asks for a few bytes at the
     * position given and says whether YouTube refused them. New links are then fetched before they are needed.
     */
    fun checkAhead(videoId: String, url: String, refusedAt: (Long) -> Boolean) {
        val batch = batchOf(url) ?: return
        val position = checkPosition(url) ?: return
        if (checked.size > MAX_BATCHES) checked.clear()
        if (!checked.add(batch)) return
        scope.launch {
            delay(CHECK_DELAY_MS)
            if (replacements.containsKey(batch)) return@launch
            val refused = runCatching { refusedAt(position) }.getOrDefault(false)
            Log.i(TAG, "$videoId: later part refused=$refused client=${OneTubeStreamRefresh.clientFor(videoId)}")
            if (refused) runCatching { replace(videoId, url) }
        }
    }

    /** The byte about two minutes in, or near the end of a shorter video; null when there is no minute to pass. */
    fun checkPosition(url: String): Long? {
        val length = parameter(url, "clen")?.toLongOrNull() ?: return null
        val seconds = parameter(url, "dur")?.toDoubleOrNull() ?: return null
        if (seconds < SHORTEST_CHECKED_SECONDS || length <= 0L) return null
        return (length * minOf(0.9, CHECK_AT_SECONDS / seconds)).toLong()
    }

    private fun batchOf(url: String): String? =
        if ("/videoplayback" !in url) null else parameter(url, "id") ?: parameter(url, "ei")

    private fun fileOf(url: String): MediaFile? {
        return MediaFile(
            itag = parameter(url, "itag") ?: return null,
            modified = parameter(url, "lmt") ?: return null,
            length = parameter(url, "clen") ?: return null
        )
    }

    private fun parameter(url: String, name: String): String? {
        val query = url.substringAfter('?', "").substringBefore('#')
        val raw = query.split('&').firstOrNull { it.startsWith("$name=") }?.substringAfter('=') ?: return null
        return runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw).takeIf { it.isNotBlank() }
    }

    internal fun resetForTest() {
        replacements.clear()
        batchHeaders.clear()
        checked.clear()
        unused.clear()
        synchronized(lookups) { lookups.clear() }
    }
}
