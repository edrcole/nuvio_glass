package com.nuvio.tv.livetv.player

import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException

/**
 * What the Live TV players learn about how a provider's links really play, shared by the
 * full-screen player and Multiview so a channel fixed in one plays the same way in the other.
 */
internal object LiveStreamFormats {
    /** Live channels whose HLS playlist couldn't be read: played as TS instead (until the app restarts). */
    val tsInstead: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())
    /** Live channels whose link looks like HLS but sends plain TS: read as TS (until the app restarts). */
    val plainTs: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    /** Live channels whose ".ts" link answered with an HLS playlist: read as HLS (until the app restarts). */
    val playlistAnswers: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    /** A link ending ".ts". Some providers answer it with an HLS playlist all the same. */
    fun isTsLink(url: String): Boolean = url.substringBefore('?').endsWith(".ts", ignoreCase = true)

    /** A ".ts" link whose answer is still worth a look for a playlist. */
    fun mayBePlaylist(key: String, url: String): Boolean = isTsLink(url) && key !in playlistAnswers && key !in plainTs

    /** The link answered with a playlist. True once: it should be opened again, as HLS. */
    fun takePlaylistAnswer(key: String, url: String): Boolean = mayBePlaylist(key, url) && playlistAnswers.add(key)

    /** The format already known for this channel's link; null: as its address says. */
    fun knownMime(key: String, url: String): String? = when {
        key in plainTs -> MimeTypes.VIDEO_MP2T
        key in playlistAnswers && isTsLink(url) -> MimeTypes.APPLICATION_M3U8
        else -> null
    }

    /** Reading it as HLS (or as its address says) didn't work: plain TS from here on. */
    fun readAsPlainTs(key: String) {
        playlistAnswers -= key
        plainTs += key
    }

    /** A playlist's direct links by stream id, read from storage (blocking). */
    @Volatile var directLinks: (sourceId: String) -> Map<String, String> = { emptyMap() }
    /** Playlists whose login links never played but whose direct links did (until the app restarts). */
    private val directSources = java.util.concurrent.ConcurrentHashMap<String, Map<String, String>>()
    private class DirectTry(val sourceId: String, val link: String, val links: Map<String, String>)
    @Volatile private var directTry: DirectTry? = null

    /** The login link was refused or is missing: worth asking for the provider's own direct link. */
    fun mayHaveDirect(channel: com.nuvio.tv.livetv.model.LiveChannel, playing: String, error: Throwable): Boolean {
        if (channel.drm != null || channel.sourceId !in autoFormatSources()) return false
        if (com.nuvio.tv.livetv.model.liveLinkForm(channel.url, playing) == null) return false
        val status = generateSequence(error) { it.cause }
            .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()?.responseCode ?: return false
        return status in 400..499
    }

    /** The provider's direct link for this channel, or null. Reads storage: not on the main thread. */
    fun directLinkFor(channel: com.nuvio.tv.livetv.model.LiveChannel): String? {
        val id = com.nuvio.tv.livetv.model.liveStreamId(channel.url) ?: return null
        val links = directLinks(channel.sourceId)
        val link = links[id] ?: return null
        directTry = DirectTry(channel.sourceId, link, links)
        return link
    }

    /** The direct link in use was refused: the next start uses the login link again. */
    fun directRefused(channel: com.nuvio.tv.livetv.model.LiveChannel, playing: String) {
        if (com.nuvio.tv.livetv.model.liveLinkForm(channel.url, playing) == null) directSources.remove(channel.sourceId)
    }

    /** Playlists on the automatic stream format: only their links may be rewritten. */
    @Volatile var autoFormatSources: () -> Set<String> = { emptySet() }
    /** How each playlist's live links really play, once one did (until the app restarts). */
    val linkForms = java.util.concurrent.ConcurrentHashMap<String, com.nuvio.tv.livetv.model.LiveLinkForm>()

    /** The channel's link, written the way its provider answers when that is known. */
    fun linkFor(channel: com.nuvio.tv.livetv.model.LiveChannel): String {
        if (channel.key in tsInstead) return tsLinkFor(channel.url) ?: channel.url
        directSources[channel.sourceId]?.takeIf { channel.sourceId in autoFormatSources() }?.let { links ->
            com.nuvio.tv.livetv.model.liveStreamId(channel.url)?.let(links::get)?.let { return it }
        }
        val form = linkForms[channel.sourceId]?.takeIf { it.short } ?: return channel.url
        if (channel.sourceId !in autoFormatSources()) return channel.url
        return com.nuvio.tv.livetv.model.liveLinkAs(channel.url, form) ?: channel.url
    }

    /** [playing] shows a picture: the first form that works for a playlist is kept for its other channels. */
    fun played(channel: com.nuvio.tv.livetv.model.LiveChannel, playing: String) {
        if (linkForms.containsKey(channel.sourceId)) return
        val form = com.nuvio.tv.livetv.model.liveLinkForm(channel.url, playing)
        if (form != null) {
            linkForms[channel.sourceId] = form
            directSources.remove(channel.sourceId)
        } else directTry?.takeIf { it.sourceId == channel.sourceId && it.link == playing }?.let {
            directSources[it.sourceId] = it.links
            directTry = null
        }
    }

    /** Links still worth trying after [playing] was not found. */
    fun afterNotFound(
        channel: com.nuvio.tv.livetv.model.LiveChannel, playing: String, error: Throwable
    ): List<String> {
        if (channel.drm != null || channel.sourceId !in autoFormatSources()) return emptyList()
        val failure = generateSequence(error) { it.cause }
            .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull() ?: return emptyList()
        return com.nuvio.tv.livetv.model.alternateLiveLinks(
            channel.url, playing, failure.dataSpec.uri.toString(), failure.responseCode, linkForms[channel.sourceId]
        )
    }

    /** MIME supplied by a resolver wins over clues in the URL. */
    fun isHls(url: String, mimeType: String? = null): Boolean =
        if (mimeType != null) mimeType == MimeTypes.APPLICATION_M3U8
        else url.contains("m3u8", ignoreCase = true) ||
            url.substringBefore('?').contains("/hls/", ignoreCase = true) ||
            com.nuvio.tv.livetv.model.PlaylistSource.asksForHls(url)

    /** Formats tried, in order, for a link that doesn't say what it is ("container unsupported"). */
    val FORMAT_GUESSES = listOf(MimeTypes.APPLICATION_M3U8, MimeTypes.APPLICATION_MPD)

    /** Xtream live links: ".../live/user/pass/123.m3u8" or "host/user/pass/123.m3u8". */
    private val XTREAM_HLS = Regex("""/(?:live/)?[^/]+/[^/]+/\d+\.m3u8$""", RegexOption.IGNORE_CASE)
    /** An Xtream live link with no ending: ".../live/user/pass/123" or ".../user/pass/123". */
    private val XTREAM_BARE = Regex("""/(?:live/)?[^/]+/[^/]+/\d+$""")

    /**
     * The TS version of an Xtream live link: ".../123.m3u8" -> ".../123.ts", and a link with no
     * ending at all (".../user/pass/123", which the server answers as HLS) -> ".../123.ts".
     * Null if it isn't one.
     */
    fun tsLinkFor(url: String): String? {
        val base = url.substringBefore('?')
        if (base.endsWith(".m3u8", ignoreCase = true) && XTREAM_HLS.containsMatchIn(base))
            return base.dropLast(5) + ".ts" + url.substring(base.length)
        if (XTREAM_BARE.containsMatchIn(base)) return base + ".ts" + url.substring(base.length)
        return null
    }

    fun isMalformedManifest(error: PlaybackException): Boolean {
        if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED) return true
        var c: Throwable? = error
        while (c != null) {
            if (c is androidx.media3.common.ParserException && c.message?.contains("malformed", true) == true) return true
            c = c.cause
        }
        return false
    }

    fun isUnrecognizedFormat(error: PlaybackException): Boolean {
        var c: Throwable? = error
        while (c != null) {
            if (c is androidx.media3.exoplayer.source.UnrecognizedInputFormatException) return true
            if (c is androidx.media3.common.ParserException && c.message?.contains("ontainer", true) == true) return true
            c = c.cause
        }
        return error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
    }

    /** A link for the start-up report, with the username and password hidden. */
    fun redact(url: String): String =
        url.replace(Regex("""(/(?:timeshift|live|movie|series)/)[^/]+/[^/]+/"""), "$1***/***/")
            .replace(Regex("""(username|password)=[^&]*"""), "$1=***")
            // Xtream links without "/live": http://host:port/user/pass/123.ts
            .replace(Regex("""^(https?://[^/]+)/(?!\*\*\*)[^/]+/[^/]+/(\d+(?:\.[A-Za-z0-9]+)?(?:\?.*)?)$"""), "$1/***/***/$2")
}
