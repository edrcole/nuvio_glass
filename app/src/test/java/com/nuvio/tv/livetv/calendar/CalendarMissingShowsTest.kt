package com.nuvio.tv.livetv.calendar

import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Shows with dates that never reached the Calendar and the Upcoming row. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CalendarMissingShowsTest {
    private val server = MockWebServer()
    private val answers = HashMap<String, String>()
    private var down = false
    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val context = RuntimeEnvironment.getApplication()
    private val dir get() = File(context.filesDir, "calendar").apply { mkdirs() }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!.replace(Regex("[?&]api_key=k"), "")
                asked += path
                if (down) return MockResponse().setResponseCode(503)
                val body = answers[path] ?: return MockResponse().setResponseCode(404)
                return if (body.startsWith("/")) MockResponse().setResponseCode(301).setHeader("Location", body) else MockResponse().setBody(body)
            }
        }
        server.start()
    }

    @After fun stop() = server.shutdown()

    private fun sources() = server.url("").toString().trimEnd('/').let { CalendarSources(context, it, it, "k") }

    @Test fun aFailedLookUpIsNotKeptAsNotFound() = runBlocking {
        val s = sources()
        down = true
        assertNull(s.tvmazeId("tt1", null))
        down = false
        answers["/lookup/shows?imdb=tt1"] = "/shows/75144"
        assertEquals(75144, s.tvmazeId("tt1", null))
    }

    @Test fun notFoundFromAnOlderVersionIsAskedAgainAndARealOneIsNot() = runBlocking {
        File(dir, "tvmaze_ids.json").writeText(JSONObject().put("tt2", JSONObject().put("id", 0).put("at", System.currentTimeMillis())).toString())
        val s = sources()
        answers["/find/tt2?external_source=imdb_id"] = "{\"tv_results\":[]}"
        assertNull(s.tvmazeId("tt2", null))
        assertTrue(asked.isNotEmpty())
        asked.clear()
        assertNull(s.tvmazeId("tt2", null))
        assertEquals(emptyList<String>(), asked.toList())
    }

    @Test fun aShowOnlyTmdbKnowsGetsItsDates() = runBlocking {
        val day = LocalDate.now().plusDays(1)
        answers["/tv/339650?append_to_response=external_ids"] = """{"name":"The Day","status":"Returning Series","last_episode_to_air":null,
            "next_episode_to_air":{"season_number":1},"networks":[{"name":"ITV"}],"poster_path":null,"backdrop_path":"/b.jpg","external_ids":{"imdb_id":null}}"""
        answers["/tv/339650/season/1"] = """{"episodes":[{"episode_number":1,"name":"Episode 1","air_date":"$day","runtime":45},
            {"episode_number":2,"name":"Later","air_date":"${day.plusDays(7)}","overview":"More."},{"episode_number":3,"name":"No date","air_date":null}]}"""
        val s = sources()
        assertNull(s.tmdbShow(null, 339650, fetch = false) { true })
        val d = s.tmdbShow(null, 339650, fetch = true) { true }!!
        assertEquals(listOf(day, day.plusDays(7)), d.episodes.map { it.airDate })
        assertNull(d.show.imdb)
        assertEquals("ITV", d.show.network)
        // Kept: read again without asking, and still there when it can't be asked.
        asked.clear()
        assertEquals(2, s.tmdbShow(null, 339650, fetch = true) { false }!!.episodes.size)
        assertEquals(emptyList<String>(), asked.toList())
        down = true
        assertEquals(2, s.tmdbShow(null, 339650, fetch = true) { true }!!.episodes.size)
    }

    @Test fun aShowIsNotKeptEmptyWhenHalfOfItCouldNotBeRead() = runBlocking {
        answers["/shows/5?embed[]=images"] = """{"id":5,"name":"Baywatch","type":"Scripted","status":"In Development"}"""
        val s = sources()
        assertNull(s.fetchShow(5))
        assertNull(s.cachedShow(5))
    }

    private fun entry(id: String, ids: Set<String> = emptySet()) = CalendarEntry(
        key = "ep|$id|1|1", kind = CalendarKind.EPISODE, contentId = id, type = "series", title = "The Land", poster = null, background = null,
        season = 1, episode = 1, day = LocalDate.now().plusDays(1), ids = ids
    )

    @Test fun aBellUnderAnotherIdFindsItsShow() {
        val bell = CalendarFollow(id = "tmdb:9", type = "series", name = "The Land")
        assertTrue(bell.isFor(entry("tt33998048", setOf("tmdb:9"))))
        assertFalse(bell.isFor(entry("tt33998048")))
    }

    @Test fun aShowWithoutAnImdbIdGetsItsUpcomingCard() {
        assertEquals("tmdb:339650:1:1", entry("tmdb:339650").videoId)
        assertNull(entry("tvmaze:91281").videoId)
        CalendarHomeFeed.publish(emptyList(), listOf(entry("tmdb:339650")))
        val (_, upcoming) = CalendarHomeFeed.apply(emptyList(), emptyList())
        CalendarHomeFeed.publish(emptyList(), emptyList())
        assertEquals(1, upcoming.size)
    }
}
