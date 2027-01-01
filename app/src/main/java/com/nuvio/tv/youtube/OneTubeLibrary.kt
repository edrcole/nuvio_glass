package com.nuvio.tv.youtube

import android.content.Context
import java.io.StringReader
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** A channel followed on this TV. */
data class OwnChannel(val id: String, val name: String, val image: String? = null)

/** A video kept in a playlist on this TV. */
data class OwnVideo(val id: String, val title: String, val channel: String? = null, val image: String? = null, val length: String? = null)

/** A playlist made on this TV; the video added last comes first. */
data class OwnPlaylist(val id: String, val title: String, val videos: List<OwnVideo> = emptyList())

data class OwnLibrary(val channels: List<OwnChannel> = emptyList(), val playlists: List<OwnPlaylist> = emptyList())

/** A video in a channel's public feed. */
internal data class FeedVideo(val id: String, val channelId: String, val title: String, val channel: String, val published: Long, val isShort: Boolean)

/**
 * Subscriptions and playlists for using OneTube without an account. Each profile has its own, on this TV
 * only. While an account is signed in its own lists are used instead, and these wait for when it isn't.
 */
object OneTubeLibrary {
    private const val PREFS = "onetube_library"
    private const val KEY = "library"
    private const val LOCAL = "local:"
    /** The playlist that is always offered, so a video can be saved without typing a name first. */
    const val WATCH_LATER = LOCAL + "later"

    @Volatile private var profile = 1
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private fun prefs(context: Context, id: Int = profile) =
        context.applicationContext.getSharedPreferences(if (id <= 1) PREFS else "${PREFS}_p$id", Context.MODE_PRIVATE)

    fun setProfile(id: Int) {
        profile = id
        _changes.value++
    }

    fun removeProfile(context: Context, id: Int) {
        if (id > 1) prefs(context, id).edit().clear().commit()
    }

    /** The saved lists of a profile as text, for the setup backup. */
    fun export(context: Context, id: Int): String? = prefs(context, id).getString(KEY, null)
    fun restore(context: Context, id: Int, text: String) {
        prefs(context, id).edit().putString(KEY, write(read(text))).apply()
        _changes.value++
    }

    fun isLocal(playlistId: String?): Boolean = playlistId?.startsWith(LOCAL) == true

    fun library(context: Context): OwnLibrary = read(prefs(context).getString(KEY, null))

    @Synchronized
    private fun change(context: Context, how: (OwnLibrary) -> OwnLibrary) {
        prefs(context).edit().putString(KEY, write(how(library(context)))).apply()
        _changes.value++
    }

    // ---- channels ----

    fun isSubscribed(context: Context, channelId: String?): Boolean = library(context).channels.any { it.id == channelId }

    fun subscribe(context: Context, channel: OwnChannel) =
        change(context) { l -> l.copy(channels = l.channels.filter { it.id != channel.id } + channel) }

    fun unsubscribe(context: Context, channelId: String) =
        change(context) { l -> l.copy(channels = l.channels.filter { it.id != channelId }) }

    // ---- playlists ----

    fun playlist(context: Context, id: String): OwnPlaylist? = library(context).playlists.firstOrNull { it.id == id }

    /** The playlists to choose from when saving a video, Watch later first whether it exists yet or not. */
    fun choices(context: Context, videoId: String, watchLater: String): List<YtPlaylistRow> {
        val all = library(context).playlists
        val later = all.firstOrNull { it.id == WATCH_LATER } ?: OwnPlaylist(WATCH_LATER, watchLater)
        return (listOf(later) + all.filter { it.id != WATCH_LATER }).map { p -> YtPlaylistRow(p.id, p.title, p.videos.any { it.id == videoId }) }
    }

    /** A name already used gets the video put in that playlist: two cards with one name can't be told apart. */
    fun create(context: Context, title: String, first: OwnVideo) {
        val same = library(context).playlists.firstOrNull { it.title.equals(title, ignoreCase = true) }
        add(context, same?.id ?: (LOCAL + java.util.UUID.randomUUID()), title, first)
    }

    /** Puts [video] in a playlist, making the playlist with [title] when it isn't there yet. */
    fun add(context: Context, playlistId: String, title: String, video: OwnVideo) = change(context) { l ->
        val p = l.playlists.firstOrNull { it.id == playlistId } ?: OwnPlaylist(playlistId, title)
        val next = p.copy(videos = listOf(video) + p.videos.filter { it.id != video.id })
        l.copy(playlists = if (l.playlists.any { it.id == playlistId }) l.playlists.map { if (it.id == playlistId) next else it } else l.playlists + next)
    }

    fun take(context: Context, playlistId: String, videoId: String) = change(context) { l ->
        l.copy(playlists = l.playlists.map { p -> if (p.id == playlistId) p.copy(videos = p.videos.filter { it.id != videoId }) else p })
    }

    fun delete(context: Context, playlistId: String) = change(context) { l -> l.copy(playlists = l.playlists.filter { it.id != playlistId }) }

    // ---- how it is kept ----

    internal fun write(l: OwnLibrary): String = JSONObject()
        .put("channels", JSONArray().also { a -> l.channels.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).putOpt("image", it.image)) } })
        .put("playlists", JSONArray().also { a ->
            l.playlists.forEach { p ->
                a.put(JSONObject().put("id", p.id).put("title", p.title).put("videos", JSONArray().also { v ->
                    p.videos.forEach { v.put(JSONObject().put("id", it.id).put("title", it.title).putOpt("channel", it.channel).putOpt("image", it.image).putOpt("length", it.length)) }
                }))
            }
        }).toString()

    internal fun read(text: String?): OwnLibrary = runCatching {
        val o = JSONObject(text ?: return OwnLibrary())
        OwnLibrary(
            o.optJSONArray("channels").each { c -> c.text("id")?.let { OwnChannel(it, c.optString("name"), c.text("image")) } },
            o.optJSONArray("playlists").each { p ->
                p.text("id")?.let { id ->
                    OwnPlaylist(id, p.optString("title"), p.optJSONArray("videos").each { v ->
                        v.text("id")?.let { OwnVideo(it, v.optString("title"), v.text("channel"), v.text("image"), v.text("length")) }
                    })
                }
            }
        )
    }.getOrDefault(OwnLibrary())

    private fun <T : Any> JSONArray?.each(make: (JSONObject) -> T?): List<T> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { i -> optJSONObject(i)?.let(make) }
    private fun JSONObject.text(k: String): String? = if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() }
}

/**
 * The newest videos of the channels followed on this TV, from the public feed YouTube has for each channel.
 * It needs no account and has exact dates, but only the last 15 videos of a channel.
 */
internal object OneTubeChannelFeeds {
    private const val KEEP_MS = 15 * 60 * 1000L
    private val known = ConcurrentHashMap<String, Pair<Long, List<FeedVideo>>>()

    // OneTube's requests leave from this device's address, not the VPN tunnel (see VpnBypassSockets).
    private val http by lazy {
        OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS)
            .socketFactory(com.nuvio.vpn.android.VpnBypassSockets.factory(javax.net.SocketFactory.getDefault()))
            .build()
    }

    /** Asks for every channel again the next time. */
    fun forget() = known.clear()

    /**
     * All channels together, the newest first. [other] is asked for a channel whose feed doesn't answer.
     * Fails only when no channel at all could be read.
     */
    suspend fun newest(channels: List<OwnChannel>, ask: (String) -> List<FeedVideo> = ::fetch, other: (OwnChannel) -> List<FeedVideo> = { emptyList() }): List<FeedVideo> = coroutineScope {
        val slots = Semaphore(8)
        val answers = channels.map { c -> async { slots.withPermit { withContext(Dispatchers.IO) { runCatching { of(c, ask, other) } } } } }.awaitAll()
        if (answers.isNotEmpty() && answers.all { it.isFailure }) throw answers.first().exceptionOrNull()!!
        // Uploads without a date (a feed that didn't answer) come after the others, the channels in turn.
        val (dated, undated) = answers.map { it.getOrDefault(emptyList()) }.partition { l -> l.all { it.published > 0 } }
        (dated.flatten().sortedByDescending { it.published } + interleave(undated)).distinctBy { it.id }
    }

    fun of(c: OwnChannel, ask: (String) -> List<FeedVideo> = ::fetch, other: (OwnChannel) -> List<FeedVideo> = { emptyList() }): List<FeedVideo> {
        val now = System.currentTimeMillis()
        known[c.id]?.takeIf { now - it.first < KEEP_MS }?.let { return it.second }
        val found = runCatching { ask(c.id) }.getOrElse { problem ->
            runCatching { other(c) }.getOrDefault(emptyList()).ifEmpty { throw problem }
        }
        known[c.id] = now to found
        return found
    }

    private fun fetch(channelId: String): List<FeedVideo> =
        http.newCall(Request.Builder().url("https://www.youtube.com/feeds/videos.xml?channel_id=$channelId").build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("The channel's feed answered ${r.code}")
            parse(r.body?.string().orEmpty())
        }

    internal fun parse(xml: String): List<FeedVideo> {
        val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
        val out = ArrayList<FeedVideo>()
        var inEntry = false
        var id = ""; var channelId = ""; var title = ""; var channel = ""; var at = 0L; var short = false
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.END_TAG && p.name == "entry") {
                if (id.isNotEmpty()) out += FeedVideo(id, channelId, title, channel, at, short)
                inEntry = false
            }
            if (p.eventType != XmlPullParser.START_TAG) continue
            if (p.name == "entry") {
                inEntry = true
                id = ""; channelId = ""; title = ""; channel = ""; at = 0L; short = false
            } else if (inEntry) when (p.name) {
                "yt:videoId" -> id = p.nextText()
                "yt:channelId" -> channelId = p.nextText()
                "title" -> title = p.nextText()
                "name" -> channel = p.nextText()
                "published" -> at = runCatching { OffsetDateTime.parse(p.nextText()).toInstant().toEpochMilli() }.getOrDefault(0L)
                "link" -> short = "/shorts/" in p.getAttributeValue(null, "href").orEmpty()
            }
        }
        return out
    }
}
