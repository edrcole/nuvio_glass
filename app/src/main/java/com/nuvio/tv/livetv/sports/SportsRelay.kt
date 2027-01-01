package com.nuvio.tv.livetv.sports

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Our own small service that asks ESPN for the app, for networks ESPN refuses (a VPN on the router reaches every
 * request, so the app can't go around it). Asked only after ESPN itself said no.
 *
 * The service's daily requests are limited, so today's games of several leagues come in one answer, an answer is
 * used for almost a minute, and each device asks a limited number of times a day. When it can't answer, the shared
 * files are what is left, as before.
 */
internal class SportsRelay(private val http: OkHttpClient, private val base: HttpUrl = ADDRESS.toHttpUrl()) {
    private class Answer(val raw: String?, val at: Long)

    private val today = ConcurrentHashMap<String, Answer>()
    private val restUntil = AtomicLong()
    private var windowAt = 0L
    private var asked = 0

    /** Whether this league's games can be asked for here at all. */
    fun handles(league: League): Boolean = league.espnPath?.matches(PATH) == true

    /** Asks for [leagues]' games of [day] ("yyyyMMdd") together, leaving out what was asked for moments ago. */
    @Synchronized
    fun prepare(leagues: List<League>, day: String, now: Long) {
        val wanted = leagues.filter { l -> handles(l) && today[key(l, day)].let { it == null || now - it.at > FRESH_MS } }
        for (group in wanted.chunked(TOGETHER)) {
            if (!mayAsk(now)) return
            val url = base.newBuilder().addPathSegments("v1/scores").addQueryParameter("day", day)
            group.forEach { l -> url.addQueryParameter("l", l.espnPath + l.espnQuery.trimStart('&').let { if (it.isEmpty()) "" else "|$it" }) }
            val games = runCatching { read(url.build(), now) }.getOrNull()?.let(::split).orEmpty()
            // Also remembered when nothing came, so one round asks once.
            group.forEach { l -> today[key(l, day)] = Answer(games[l.espnPath], now) }
        }
        if (today.size > 400) today.values.removeAll { now - it.at > FRESH_MS }
    }

    /** [league]'s scoreboard of [day], or null when there is none to be had now. */
    fun scoreboard(league: League, day: String, now: Long): String? {
        if (!handles(league)) return null
        prepare(listOf(league), day, now)
        return today[key(league, day)]?.takeIf { now - it.at <= FRESH_MS }?.raw
    }

    /** One of ESPN's other pages (teams, a table, a game); null when this service doesn't pass it on. */
    fun page(url: HttpUrl, now: Long): String? {
        if (url.host != "site.api.espn.com" || !mayAsk(now)) return null
        val address = url.encodedPath + (url.encodedQuery?.let { "?$it" } ?: "")
        return runCatching { read(base.newBuilder().addPathSegments("v1/page").addQueryParameter("p", address).build(), now) }.getOrNull()
    }

    private fun read(url: HttpUrl, now: Long): String = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
        // Too many requests, or the service's own daily limit: left alone for a while.
        if (r.code == 429 || r.code == 403 || r.code == 503) restUntil.set(now + REST_MS)
        if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
        r.body?.string() ?: throw IOException("empty answer")
    }

    @Synchronized
    private fun mayAsk(now: Long): Boolean {
        if (now < restUntil.get()) return false
        if (now - windowAt > DAY_MS) { windowAt = now; asked = 0 }
        if (asked >= A_DAY) return false
        asked++
        return true
    }

    private fun key(league: League, day: String) = day + "|" + league.espnPath

    companion object {
        private const val ADDRESS = "https://nuvioone-scores.zoga2o3.workers.dev/"
        private const val FRESH_MS = 55_000L
        private const val REST_MS = 60 * 60_000L
        private const val DAY_MS = 24 * 3_600_000L
        const val TOGETHER = 8
        const val A_DAY = 800
        private val PATH = Regex("[A-Za-z0-9-]+/[A-Za-z0-9.-]+")

        /** The leagues of one answer: each starts with the character U+001E and its path on a line of its own. */
        fun split(text: String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            var at = text.indexOf(MARK)
            while (at >= 0) {
                val next = text.indexOf(MARK, at + 1)
                val line = text.indexOf('\n', at)
                val end = if (next < 0) text.length else next
                if (line in (at + 1) until end) out[text.substring(at + 1, line)] = text.substring(line + 1, end)
                at = next
            }
            return out
        }

        private const val MARK = '\u001e'
    }
}
