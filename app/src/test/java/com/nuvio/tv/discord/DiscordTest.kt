package com.nuvio.tv.discord

import android.app.Application
import com.nuvio.tv.domain.model.AppIconOption
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class DiscordTest {
    private val heat = DiscordItem(DiscordItem.Kind.TITLE, "Heat", "1995 · Crime, Drama", null, 1_000, 9_000)
    private val words = DiscordWords("Paused", "Live", "Get Nuvio One", "View on IMDb", "Watch on YouTube", "Join my watch party")
    private fun card(item: DiscordItem, c: DiscordChoices = DiscordChoices(), picture: String? = "mp:x") = DiscordCard.activity(item, c, picture, "nuvio_one", words)

    @Test fun `a movie as it was agreed on`() {
        val a = card(heat)
        assertEquals("Heat on Nuvio One", a.getString("name"))
        assertEquals(3, a.getInt("type"))
        assertEquals("Heat", a.getString("details"))
        assertEquals("1995 · Crime, Drama", a.getString("state"))
        assertEquals(9_000, a.getJSONObject("timestamps").getLong("end"))
        assertEquals("mp:x", a.getJSONObject("assets").getString("large_image"))
        assertEquals("nuvio_one", a.getJSONObject("assets").getString("small_image"))
        assertEquals("Get Nuvio One", a.getJSONArray("buttons").getString(0))
        assertEquals(2, card(heat.copy(kind = DiscordItem.Kind.MUSIC)).getInt("type"))
    }

    @Test fun `each choice is kept to`() {
        val a = card(heat, DiscordChoices(time = false, button1 = "none", button2 = "none"), picture = null)
        assertFalse(a.has("timestamps"))
        assertFalse(a.has("buttons"))
        assertEquals("nuvio_one", a.getJSONObject("assets").getString("large_image"))
        assertFalse(a.getJSONObject("assets").has("small_image"))
        val paused = card(heat.copy(paused = true))
        assertFalse(paused.has("timestamps"))
        assertEquals("Paused", paused.getJSONObject("assets").getString("large_text"))
        assertFalse(DiscordChoices(all = false).shows(DiscordItem.Kind.LIVE))
        assertFalse(DiscordChoices(live = false).shows(DiscordItem.Kind.LIVE))
        val c = DiscordChoices(movies = false, logo = "EMERALD", hidePaused = true)
        assertEquals(c, DiscordChoices.from(c.toJson()))
        assertEquals(DiscordChoices(), DiscordChoices.from(null))
        assertEquals("none", DiscordChoices.from("""{"button":false}""").button1)
        assertEquals("get", DiscordChoices.from("""{"button":true}""").button1)
    }

    @Test fun `episode details, first line and buttons`() {
        val item = DiscordItem(DiscordItem.Kind.TITLE, "Frasier", "1993", null, episode = "S2 E3", name = "The Matchmaker", id = "tt0106004", about = "https://www.imdb.com/title/tt0106004/", road = "Comedy road map · 2 of 9")
        assertEquals("S2 E3 · The Matchmaker", card(item).getString("state"))
        assertEquals("Comedy road map · 2 of 9", card(item).getJSONObject("assets").getString("large_text"))
        assertEquals("S2 E3", card(item, DiscordChoices(episode = "number")).getString("state"))
        assertFalse(card(item, DiscordChoices(episode = "none")).has("state"))
        assertFalse(card(item, DiscordChoices(road = false)).getJSONObject("assets").has("large_text"))
        assertEquals("Nuvio One", card(item, DiscordChoices(line = "app")).getString("name"))
        assertEquals(0, card(item, DiscordChoices(type = "play")).getInt("type"))
        fun of(c: DiscordChoices, party: String? = null) = DiscordCard.buttons(item, c, party, words).map { it.first }
        assertEquals(listOf("Get Nuvio One", "View on IMDb"), of(DiscordChoices()))
        assertEquals(listOf("Get Nuvio One"), of(DiscordChoices(button2 = "get")))
        assertEquals(emptyList<String>(), of(DiscordChoices(button1 = "party", button2 = "none")))
        assertEquals(listOf("Join my watch party"), of(DiscordChoices(button1 = "party", button2 = "none"), "https://nuvio.tv/party/ABC234"))
    }

    @Test fun `hidden titles, a break, and the newest choices win`() {
        val c = DiscordChoices().hiding("tt0106004:2:3", "Frasier", true)
        assertTrue(c.hides("tt0106004:5:1", "x") && c.hides("tmdb:3452", "frasier"))
        assertFalse(c.hides("tt0113277", "Heat") || c.hiding("tmdb:3452", "Frasier", false).hides("tt0106004", "Frasier"))
        assertFalse(DiscordChoices(until = 5_000).shows(DiscordItem.Kind.MUSIC, 4_999))
        assertTrue(DiscordChoices(until = 5_000).shows(DiscordItem.Kind.MUSIC, 5_000))
        assertEquals(c, DiscordChoices.from(c.toJson()))
        val old = DiscordChoices(line = "app", changed = 10)
        val new = DiscordChoices(changed = 20)
        val saved = DiscordSync.join("", mapOf(1 to old, 2 to DiscordChoices()))
        assertEquals(setOf(1), DiscordSync.decode(saved).keys)
        assertEquals(saved, DiscordSync.join(saved, mapOf(1 to new.copy(same = false))))
        assertEquals(mapOf(1 to old), DiscordSync.newer(saved, mapOf(1 to DiscordChoices())))
        assertTrue(DiscordSync.newer(saved, mapOf(1 to new)).isEmpty())
        assertEquals(new, DiscordSync.newer(DiscordSync.join(saved, mapOf(1 to new)), mapOf(1 to old))[1])
    }

    @Test fun `with nothing playing it says browsing, unless that is turned off`() {
        val a = card(DiscordItem(DiscordItem.Kind.BROWSING, "Browsing Nuvio One", "", null), picture = null)
        assertEquals("Nuvio One", a.getString("name"))
        assertEquals(0, a.getInt("type"))
        assertEquals("Browsing Nuvio One", a.getString("details"))
        assertFalse(a.has("timestamps"))
        assertTrue(DiscordChoices.from("{}").shows(DiscordItem.Kind.BROWSING))
        val off = DiscordChoices(browsing = false)
        assertFalse(off.shows(DiscordItem.Kind.BROWSING))
        assertEquals(off, DiscordChoices.from(off.toJson()))
    }

    @Test fun `long and very short titles fit`() {
        val long = "Restoring a 1962 radio that sat in a barn for forty years"
        val a = card(heat.copy(title = long))
        assertEquals("Restoring a 1962 radio that sat… on Nuvio One", a.getString("name"))
        assertEquals(long, a.getString("details"))
        assertEquals(128, card(heat.copy(title = "x".repeat(300))).getString("details").length)
        assertEquals("M ", card(heat.copy(title = "M")).getString("details"))
        assertFalse(card(heat.copy(sub = " ")).has("state"))
    }

    @Test fun `only pictures that are public leave the TV`() {
        assertEquals("https://image.tmdb.org/t/p/w500/a.jpg", DiscordCard.publicPicture("https://image.tmdb.org/t/p/w500/a.jpg"))
        assertNull(DiscordCard.publicPicture("https://posters.example/secretkey/tt1.jpg"))
        assertNull(DiscordCard.publicPicture("http://provider.example:8080/user/pass/logo.png"))
        assertNull(DiscordCard.publicPicture("https://image.tmdb.org/a.jpg?api_key=1"))
        assertNull(DiscordCard.publicPicture("https://me:pw@image.tmdb.org/a.jpg"))
        assertNull(DiscordCard.publicPicture(null))
        assertEquals("https://images.metahub.space/poster/medium/tt0106004/img", DiscordCard.posterOf("tt0106004:2:3"))
        assertNull(DiscordCard.posterOf("tmdb:949"))
    }

    @Test fun `the logo follows the app icon until a color is picked`() {
        assertEquals("1587924324684406945", DiscordCard.logo("", AppIconOption.ORIGINAL))
        assertEquals("1587927042626822204", DiscordCard.logo("", AppIconOption.ARCTIC_BLUE))
        assertEquals("1587927042375028767", DiscordCard.logo("COPPER", AppIconOption.ARCTIC_BLUE))
        assertEquals("1587924324684406945", DiscordCard.logo("ORIGINAL", AppIconOption.EMERALD))
    }

    @Test fun `the clock alone is no news, a jump is`() {
        assertTrue(heat.sameAs(heat.copy(start = 1_900, end = 9_900)))
        assertFalse(heat.sameAs(heat.copy(start = 61_000, end = 69_000)))
        assertFalse(heat.sameAs(null))
        assertTrue(heat.copy(paused = true).sameAs(heat.copy(paused = true, start = 90_000, end = 99_000)))
    }

    @Test fun `signing in waits until it is approved, and a refusal ends it`() = runBlocking {
        MockWebServer().use { web ->
            val api = DiscordApi(web.url("/").toString().trimEnd('/'))
            web.enqueue(MockResponse().setBody("""{"device_code":"d","user_code":"KTRM-WXPQ","verification_uri_complete":"https://discord.com/activate?user_code=KTRM-WXPQ","expires_in":300,"interval":1}"""))
            val code = api.code()!!
            assertEquals("KTRM-WXPQ", code.code)
            web.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"authorization_pending"}"""))
            web.enqueue(MockResponse().setBody("""{"access_token":"a","refresh_token":"r","expires_in":604800}"""))
            val t = api.approved(code)!!
            assertEquals("a", t.token)
            assertEquals("r", t.refresh)
            web.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"access_denied"}"""))
            assertNull(api.approved(code))
            web.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_grant"}"""))
            assertEquals(DiscordRenewal.Refused, api.renew("r"))
            web.enqueue(MockResponse().setResponseCode(503))
            assertEquals(DiscordRenewal.Later, api.renew("r"))
        }
    }

    @Test fun `a line says who it is, shows a card and takes it away`() {
        val heard = CopyOnWriteArrayList<JSONObject>()
        val server = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send("""{"op":10,"s":null,"d":{"heartbeat_interval":400}}""") }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val m = JSONObject(text)
                heard += m
                if (m.getInt("op") == 1) webSocket.send("""{"op":11}""")
                if (m.getInt("op") == 2) webSocket.send("""{"op":0,"s":1,"t":"READY","d":{"user":{"username":"sam","global_name":"Sam"}}}""")
            }
        }
        val scope = CoroutineScope(Dispatchers.IO.limitedParallelism(1))
        val http = OkHttpClient()
        fun wait(what: () -> Boolean) { val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8); while (!what() && System.nanoTime() < end) Thread.sleep(20); assertTrue(what()) }
        MockWebServer().use { web ->
            web.enqueue(MockResponse().withWebSocketUpgrade(server))
            var name = ""
            val line = DiscordLine(http, "tok", scope, { name = it }, {}, web.url("/").toString().replace("http", "ws"))
            wait { name == "Sam" }
            assertEquals("Bearer tok", heard.first { it.getInt("op") == 2 }.getJSONObject("d").getString("token"))
            scope.launch { line.show(card(heat)) }
            wait { heard.any { it.getInt("op") == 3 } }
            assertEquals("Heat", heard.last { it.getInt("op") == 3 }.getJSONObject("d").getJSONArray("activities").getJSONObject(0).getString("details"))
            wait { heard.count { it.getInt("op") == 1 } >= 2 }
            assertTrue("still open after its heartbeats", line.ready)
            scope.launch { line.close() }
            wait { heard.last { it.getInt("op") == 3 }.getJSONObject("d").getJSONArray("activities").length() == 0 }
        }
        scope.cancel()
        http.dispatcher.executorService.shutdown()
    }
}
