package com.nuvio.tv.data.local

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.tv.domain.model.Stream
import java.security.MessageDigest

/**
 * Links marked as not working on this TV (for example a debrid addon's "Not ready yet" placeholder
 * that plays like a real link), either by hand (long-press OK on a source) or automatically when a
 * playback is far shorter than the title. Play best and the list leave them out until they're unmarked.
 * Kept on the device, not per profile, so a link that's dead for one profile is dead for all.
 */
object BadStreamLinks {
    private const val KEY_SET = "keys"
    private const val RELEASE_PREFIX = "r:"
    @Volatile private var prefs: SharedPreferences? = null

    /** Call once at app start, before any stream is listed. */
    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences("bad_stream_links", Context.MODE_PRIVATE)
    }

    /** A link is bad when any identity it has is marked: its address, and its torrent hash when it has one. */
    fun isBad(stream: Stream): Boolean {
        val set = marked()
        if (set.isEmpty()) return false
        return identityKeys(stream).any { it in set }
    }

    /** Changes whenever a link is marked, so a caller that remembers isBad answers knows when they went stale. */
    @Volatile var version: Int = 0
        private set

    fun mark(stream: Stream) = markKeys(identityKeys(stream))

    /** Takes the mark off again, under every identity the link has. */
    fun unmark(streams: Collection<Stream>) {
        val p = prefs ?: return
        val keys = streams.flatMapTo(HashSet()) { identityKeys(it) }
        val left = marked() - keys
        if (left.size == marked().size) return
        p.edit().putStringSet(KEY_SET, left).apply()
        version++
    }

    fun markKey(key: String) = markKeys(listOf(key))

    fun markKeys(keys: Collection<String>) {
        val p = prefs ?: return
        val fresh = keys.filter { it.isNotBlank() }
        if (fresh.isEmpty()) return
        p.edit().putStringSet(KEY_SET, marked() + fresh).apply()
        version++
        android.util.Log.i("BadStreamLinks", "stored keys=${fresh.map { it.take(12) }} total=${marked().size}")
    }

    /** Every identity the link has, so a mark made under any of them still matches the list. */
    fun identityKeys(stream: Stream): List<String> = buildList {
        stream.url?.takeIf { it.isNotBlank() }?.let { add(keyForUrl(stream.addonName, it)) }
        stream.infoHash?.takeIf { it.isNotBlank() }?.let { add(keyForUrl(stream.addonName, "$it#${stream.fileIdx ?: -1}")) }
        if (isEmpty()) add(keyOf(stream))
        releaseKey(stream)?.let(::add)
    }

    /**
     * The file itself, for add-ons that hand out a new address on every search: a mark on the address alone
     * would be forgotten the next time. Null when the add-on doesn't name the file.
     */
    private fun releaseKey(stream: Stream): String? {
        val file = stream.behaviorHints?.filename?.takeIf { it.isNotBlank() } ?: return null
        return RELEASE_PREFIX + keyForUrl(stream.addonName, "${stream.name}|$file|${stream.behaviorHints.videoSize ?: 0L}")
    }

    internal fun isReleaseKey(key: String): Boolean = key.startsWith(RELEASE_PREFIX)

    private fun marked(): Set<String> = prefs?.getStringSet(KEY_SET, emptySet()).orEmpty()

    /** The link's identity: its add-on and its address (or torrent hash and file), hashed. */
    fun keyOf(stream: Stream): String {
        val where = stream.url?.takeIf { it.isNotBlank() }
            ?: stream.infoHash?.let { "$it#${stream.fileIdx ?: -1}" }
            ?: stream.ytId
            ?: stream.name.orEmpty()
        val raw = "${stream.addonName}|$where"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** The key for a link known only by its add-on and address (the player's current link). */
    fun keyForUrl(addonName: String?, url: String): String {
        val raw = "$addonName|$url"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
