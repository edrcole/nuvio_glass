package com.nuvio.tv.livetv.sports

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsRelayTest {
    private val asked = mutableListOf<okhttp3.HttpUrl>()
    private var code = 200
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        asked += url
        val body = url.queryParameterValues("l").joinToString("") { "\u001e" + it!!.substringBefore('|') + "\n{\"n\":\"$it\"}" }
        val refused = url.host == "site.api.espn.com"
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("x")
            .code(if (refused) 403 else code).body((if (url.encodedPath == "/v1/page") "page" else body).toResponseBody()).build()
    }.build()
    private val relay = SportsRelay(http, "https://relay.test/".toHttpUrl())
    private val nfl = League("football/nfl", Sport.AMERICAN_FOOTBALL, "NFL", "NFL", "football/nfl")
    private val college = League("x", Sport.BASKETBALL, "College", "C", "basketball/ncaa", espnQuery = "&groups=50")
    private val day = "20261231"

    @Test fun `several leagues cost one request and are kept for a while`() {
        relay.prepare(listOf(nfl, college), day, 1_000)
        assertEquals("{\"n\":\"football/nfl\"}", relay.scoreboard(nfl, day, 30_000))
        assertEquals("{\"n\":\"basketball/ncaa|groups=50\"}", relay.scoreboard(college, day, 30_000))
        assertEquals(1, asked.size)
        relay.scoreboard(nfl, day, 90_000)
        assertEquals(2, asked.size)
    }

    @Test fun `rests when the service says stop and never passes the day's limit`() {
        code = 429
        assertNull(relay.scoreboard(nfl, day, 0))
        assertNull(relay.scoreboard(nfl, day, 60_000))
        assertEquals(1, asked.size)
        code = 200
        assertTrue(relay.scoreboard(nfl, day, 2 * 3_600_000L) != null)
        repeat(2_000) { relay.page("https://site.api.espn.com/a".toHttpUrl(), 3 * 3_600_000L) }
        assertTrue(asked.size <= SportsRelay.A_DAY)
    }

    @Test fun `other pages go through the service when ESPN refuses`() {
        assertEquals("page", SportsFeeds(http).teamsRaw(nfl))
        assertEquals(listOf("site.api.espn.com", "nuvioone-scores.zoga2o3.workers.dev"), asked.map { it.host })
    }

    @Test fun `four refused leagues mean the whole network is refused`() {
        val refusals = SportsScoreRefusals()
        (1..3).forEach { refusals.record("l$it", 403, 0) }
        assertNull(refusals.codeFor("new", SportsScoreProvider.ESPN, 1))
        refusals.record("l4", 403, 0)
        assertEquals(403, refusals.codeFor("new", SportsScoreProvider.ESPN, 1))
        refusals.record("l4", 200, 2)
        assertNull(refusals.codeFor("new", SportsScoreProvider.ESPN, 3))
    }
}
