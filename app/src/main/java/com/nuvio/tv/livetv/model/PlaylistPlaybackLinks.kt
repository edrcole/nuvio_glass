package com.nuvio.tv.livetv.model

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLEncoder

/** Query encoding uses '+' for spaces. In a stream path a literal '+' is a different credential. */
internal fun streamSegment(value: String): String =
    URLEncoder.encode(value, "UTF-8").replace("+", "%20")

internal fun PlaylistSource.streamPrefix(kind: String): String =
    "${xtreamBase()}/$kind/${streamSegment(xtreamUsername.trim())}/${streamSegment(xtreamPassword.trim())}/"

internal fun streamFile(id: String, extension: String?): String {
    val ext = extension?.trim()?.trimStart('.')?.takeUnless { it.isBlank() || it.equals("null", true) } ?: "mp4"
    val encoded = streamSegment(id)
    return if (encoded.endsWith(".$ext", ignoreCase = true)) encoded else "$encoded.${streamSegment(ext)}"
}

/** Preserve signed URLs byte-for-byte. Never turn a malformed direct_source into a local file,
 * playlist directive, or a set of injected headers. */
internal fun directStreamLink(raw: String?, base: String): String? {
    val link = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (link.any { it <= ' ' || it == '|' || it == '\\' }) return null
    val url = when {
        link.startsWith("/") -> base.toHttpUrlOrNull()?.resolve(link)?.toString()
        link.startsWith("https://", true) || link.startsWith("http://", true) -> link
        else -> null
    } ?: return null
    val parsed = url.toHttpUrlOrNull() ?: return null
    return url.takeIf { parsed.username.isEmpty() && parsed.password.isEmpty() }
}

private val fileExtension = Regex("[a-zA-Z0-9]{1,10}")

internal fun movieExtension(detail: String?, catalog: String?): String =
    sequenceOf(detail, catalog).filterNotNull().map { it.trim().trimStart('.') }
        .firstOrNull { it.matches(fileExtension) && !it.equals("null", true) } ?: "mp4"

/** Resolve relative editor exports without carrying the playlist's login query into each URL. */
internal fun resolvePlaylistEntry(base: String, entry: String): String {
    if (entry.startsWith("http://", true) || entry.startsWith("https://", true) ||
        entry.isBlank() || entry.startsWith('?') || entry.startsWith('#')) return entry
    return base.toHttpUrlOrNull()?.resolve(entry)?.toString() ?: entry
}

private val liveEndpoint = Regex("""^(https?://.+?)/live/([^/]+/[^/]+/\d+)\.(ts|m3u8)$""", RegexOption.IGNORE_CASE)

/**
 * The ways a provider may write the same live channel. Most answer ".../live/user/pass/123.ts";
 * some playlist editors only answer the short link, ".../user/pass/123", with or without an ending.
 */
internal enum class LiveLinkForm(val short: Boolean, val ending: String) {
    TS(false, ".ts"), HLS(false, ".m3u8"), SHORT_TS(true, ".ts"), SHORT(true, "")
}

/** [url] (a full live link) written as [form]; null when it isn't a full live link. */
internal fun liveLinkAs(url: String, form: LiveLinkForm): String? {
    val path = url.substringBefore('?')
    val (host, channel) = liveEndpoint.find(path)?.destructured ?: return null
    return host + (if (form.short) "/" else "/live/") + channel + form.ending + url.substring(path.length)
}

/** The provider's own id for the channel, from its live link; null when it isn't a full live link. */
internal fun liveStreamId(url: String): String? =
    liveEndpoint.find(url.substringBefore('?'))?.groupValues?.get(2)?.substringAfterLast('/')

/** Which form of the channel link [url] is [playing]; null when it is none of them. */
internal fun liveLinkForm(url: String, playing: String): LiveLinkForm? =
    LiveLinkForm.entries.firstOrNull { liveLinkAs(url, it) == playing }

/**
 * The other links to try, in order, after [playing] answered [status] at [failedUrl]. Only for the
 * channel link itself: a missing HLS segment must never retune the channel. When this provider
 * already played another channel ([known]), only the ending is changed.
 */
internal fun alternateLiveLinks(
    url: String, playing: String, failedUrl: String, status: Int, known: LiveLinkForm? = null
): List<String> {
    if (status != 404 || failedUrl != playing || liveLinkForm(url, playing) == null) return emptyList()
    return LiveLinkForm.entries.filter { known == null || it.short == known.short }
        .mapNotNull { liveLinkAs(url, it) }.filter { it != playing }
}
