package com.nuvio.tv.link

import com.nuvio.one.link.*
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The real server on this computer, with a real WebSocket at the other end. */
class WatchLinkTest {
    private class Memory : KnownRemotes {
        val list = java.util.concurrent.ConcurrentHashMap<String, KnownRemote>()
        override val tvId = "tv-1"
        override fun all() = list.values.toList()
        override fun save(remote: KnownRemote) { list[remote.id] = remote }
        override fun remove(id: String) { list -= id }
    }

    private val known = Memory()
    private val got = LinkedBlockingQueue<kotlin.Pair<LinkedRemote, Msg>>()
    private var clock = 0L
    private val web = LinkedBlockingQueue<String>()
    private val link = WatchLink(known, { "Living Room" }, { r, m -> got += r to m }, port = 0, now = { clock }, makeCode = { "4826" },
        page = { if (it == "index.html") LinkServer.Page("text/html", "hi".toByteArray()) else null }, fromWeb = { _, text -> web += text })
    private val http = OkHttpClient()

    private inner class Watch(origin: String? = null) : WebSocketListener() {
        val heard = LinkedBlockingQueue<Msg>()
        val closed = LinkedBlockingQueue<String>()
        val ws: WebSocket = http.newWebSocket(Request.Builder().url("http://127.0.0.1:${link.port}$SOCKET_PATH")
            .apply { if (origin != null) header("Origin", origin).header("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0)") }.build(), this)
        override fun onMessage(webSocket: WebSocket, text: String) { heard += Wire.read(text)!! }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); closed += "closed" }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { closed += "failed" }
        fun say(m: Msg) = ws.send(Wire.write(m))
        inline fun <reified T : Msg> hear(): T = heard.poll(5, TimeUnit.SECONDS) as T
        fun gone() = assertNotNull(closed.poll(5, TimeUnit.SECONDS))
    }

    private fun until(what: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000L
        while (!what()) { assertTrue("took too long", System.nanoTime() < end); Thread.sleep(5) }
    }

    /** Connects a new watch and returns it with its key. */
    private fun pair(id: String = "w1"): kotlin.Pair<Watch, String> {
        val w = Watch()
        val p = PairingRemote(id, "Test Watch", "watch")
        w.say(p.start())
        assertTrue(p.started(w.hear()))
        assertEquals(PairingAsk("Test Watch", "4826"), link.ask.value)
        w.say(p.code("4826")!!)
        return w to p.done(w.hear())!!
    }

    @After fun close() { link.stop() }

    @Test fun `it says which TV it is, and nothing to a web page`() {
        link.start()
        fun get(path: String, origin: Boolean = false) = http.newCall(
            Request.Builder().url("http://127.0.0.1:${link.port}$path").apply { if (origin) header("Origin", "https://example.com") }.build()
        ).execute().use { it.code to it.body.string() }
        assertEquals(Hello("nuvio-one", LINK_VERSION, "tv-1", "Living Room"), Wire.readHello(get(HELLO_PATH).second))
        assertEquals(403, get(HELLO_PATH, origin = true).first)
        assertEquals(404, get("/anything").first)
    }

    @Test fun `a browser gets the page and only this TV's own page may connect`() {
        link.start()
        val here = "http://127.0.0.1:${link.port}"
        http.newCall(Request.Builder().url("$here/").build()).execute().use {
            assertEquals("hi", it.body.string())
            assertTrue(it.header("Content-Security-Policy")!!.contains("frame-ancestors 'none'"))
        }
        // A website whose name was pointed at this TV.
        http.newCall(Request.Builder().url("$here/").header("Host", "evil.example:${link.port}").build()).execute().use { assertEquals(404, it.code) }
        assertNotNull(Watch("https://example.com").closed.poll(5, TimeUnit.SECONDS))
        val own = Watch(here)
        own.say(Key("ok"))
        assertEquals(Denied, own.hear<Msg>())
    }

    @Test fun `the QR code lets one browser in, which then comes back by itself`() {
        link.start()
        val (id, key) = link.offer().split('.')
        fun enter(): Watch = Watch("http://127.0.0.1:${link.port}").also { w ->
            val login = LoginRemote(id, key)
            w.say(login.start())
            val m = w.hear<Msg>()
            if (m is Challenge) w.say(login.answer(m)!!)
        }
        val w = enter()
        until { link.remotes.size == 1 }
        assertNull(link.ask.value)
        assertEquals("iPhone" to WatchLink.WEB, known.list[id]!!.let { it.name to it.kind })
        assertEquals(1, link.webJoined.value)
        w.ws.send("{\"t\":\"webSetup\"}")
        assertTrue(web.poll(5, TimeUnit.SECONDS)!!.contains("webSetup"))
        w.ws.close(1000, null)
        until { link.remotes.isEmpty() }
        // A new code replaces the one that was used. The browser's own key goes on working.
        link.offer()
        enter()
        until { link.remotes.size == 1 }
        link.remove(id)
        until { link.remotes.isEmpty() }
    }

    @Test fun `a QR code that is off the screen stops working soon`() {
        link.start()
        val offer = link.offer()
        link.offerShown(offer)
        clock += 61_000
        val w = Watch("http://127.0.0.1:${link.port}")
        w.say(LoginRemote(offer.substringBefore('.'), offer.substringAfter('.')).start())
        assertEquals(Denied, w.hear<Msg>())
        assertTrue(known.list.isEmpty())
    }

    @Test fun `a new watch enters the code, then comes back without one`() {
        link.start()
        val (w, key) = pair()
        until { link.remotes.size == 1 }
        assertNull(link.ask.value)
        w.say(Key("up"))
        assertEquals(Key("up"), got.poll(5, TimeUnit.SECONDS)!!.second)
        // A long one, to use every length the frames have.
        link.tell(Picture("p", 480, "x".repeat(80_000)))
        assertEquals(80_000, w.hear<Picture>().jpeg.length)
        link.tell(Notice("é".repeat(200)))
        assertEquals("é".repeat(200), w.hear<Notice>().text)
        w.ws.close(1000, null)
        until { link.remotes.isEmpty() }

        val again = Watch()
        val login = LoginRemote("w1", key)
        again.say(login.start())
        again.say(login.answer(again.hear())!!)
        again.say(Open(LINK_VERSION))
        assertEquals(Open(LINK_VERSION), got.poll(5, TimeUnit.SECONDS)!!.second)
        assertNull(link.ask.value)
    }

    @Test fun `a phone and a watch are connected at once, and one can go without the other`() {
        link.start()
        val (watch, _) = pair("w1")
        val (phone, _) = pair("p1")
        until { link.remotes.size == 2 }
        link.tell(Notice("hi"))
        assertEquals("hi", watch.hear<Notice>().text)
        assertEquals("hi", phone.hear<Notice>().text)
        phone.say(Key("up"))
        assertEquals("p1", got.poll(5, TimeUnit.SECONDS)!!.first.remote.id)
        link.remove("w1")
        watch.gone()
        until { link.remotes.size == 1 }
        phone.say(Key("ok"))
        assertEquals("p1", got.poll(5, TimeUnit.SECONDS)!!.first.remote.id)
        assertEquals(setOf("p1"), known.list.keys.toSet())
    }

    @Test fun `nothing is passed on before it has shown who it is`() {
        link.start()
        val w = Watch()
        w.say(Key("ok"))
        assertEquals(Denied, w.hear<Msg>())
        w.gone()
        assertTrue(got.isEmpty())
    }

    @Test fun `three wrong codes end it, and after three rounds the TV stays quiet for a while`() {
        link.start()
        repeat(3) { round ->
            val w = Watch()
            val p = PairingRemote("w$round", "Test Watch", "watch")
            w.say(p.start())
            assertTrue(p.started(w.hear()))
            w.say(p.code("0000")!!)
            assertEquals(2, w.hear<PairNo>().left)
            until { link.ask.value?.triesLeft == 2 }
            repeat(2) { w.say(p.code("0000")!!); w.hear<PairNo>() }
            w.gone()
            until { link.ask.value == null }
            clock += 4_000
        }
        val w = Watch()
        w.say(PairingRemote("w9", "Test Watch", "watch").start())
        assertEquals(Denied, w.hear<Msg>())
        assertNull(link.ask.value)
        clock += 300_000
        pair("w9")
        assertEquals(1, known.list.size)
    }

    @Test fun `one code at a time, and Back on the TV refuses it`() {
        link.start()
        val first = Watch()
        first.say(PairingRemote("a", "First", "watch").start())
        first.hear<PairStart>()
        val second = Watch()
        second.say(PairingRemote("b", "Second", "watch").start())
        assertEquals(Denied, second.hear<Msg>())
        assertEquals("First", link.ask.value?.name)
        link.refuse()
        assertNull(link.ask.value)
        assertEquals(Denied, first.hear<Msg>())
        first.gone()
        assertTrue(known.list.isEmpty())
    }

    @Test fun `a removed watch is let go and can't come back`() {
        link.start()
        val (w, key) = pair()
        until { link.remotes.size == 1 }
        link.remove("w1")
        assertEquals(Denied, w.hear<Msg>())
        w.gone()
        val again = Watch()
        again.say(LoginRemote("w1", key).start())
        assertEquals(Denied, again.hear<Msg>())
    }

    @Test fun `a taken port is said, not moved`() {
        link.start()
        val other = WatchLink(Memory(), { "" }, { _, _ -> }, port = link.port)
        other.start()
        assertEquals(WatchLink.Status.PORT_TAKEN, other.status.value)
    }

    @Test fun `an enormous message is not read`() {
        link.start()
        Socket("127.0.0.1", link.port).use { s ->
            s.soTimeout = 5_000
            s.getOutputStream().write(("GET $SOCKET_PATH HTTP/1.1\r\nUpgrade: websocket\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n").toByteArray())
            val input = s.getInputStream()
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
            // The example from the WebSocket standard.
            assertTrue(head.contains("s3pPLMBiTxaQ9kYGzzhZRbK+xOo="))
            s.getOutputStream().write(byteArrayOf(0x81.toByte(), 0xFF.toByte(), 0, 0, 0, 0, 0x7F, 0, 0, 0, 1, 2, 3, 4))
            assertEquals(-1, runCatching { input.read() }.getOrDefault(-1))
        }
    }

    @Test fun `only the home network gets in`() {
        fun home(a: String) = LinkServer.isHome(java.net.InetAddress.getByName(a))
        fun tailnet(a: String) = LinkServer.inTailnet(java.net.InetAddress.getByName(a))
        check(tailnet("100.64.0.1") && tailnet("100.127.255.254"))
        check(!tailnet("100.63.0.1") && !tailnet("100.128.0.1") && !tailnet("192.168.1.2") && !home("100.64.0.1"))
        assertTrue(home("192.168.1.4") && home("10.0.0.2") && home("fe80::1") && home("fd00::1") && home("127.0.0.1"))
        assertFalse(home("8.8.8.8") || home("2001:4860:4860::8888"))
    }
}
