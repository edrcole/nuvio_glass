package com.nuvio.tv.link

import com.nuvio.one.link.*
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The real server with the real page, to open in a browser on this computer. Runs only when WEB_REMOTE names a folder. */
class WebRemoteTryTest {
    @Test fun `serve it`() {
        val dir = System.getenv("WEB_REMOTE")
        assumeTrue(dir != null)
        val known = object : KnownRemotes {
            val list = ConcurrentHashMap<String, KnownRemote>()
            override val tvId = "tv-1"
            override fun all() = list.values.toList()
            override fun save(remote: KnownRemote) { list[remote.id] = remote }
            override fun remove(id: String) { list -= id }
        }
        val log = File(dir, "log.txt").apply { writeText("") }
        val movie = Playing("m1", "movie", "The Long Way Home", "2024", pos = 1_200_000, length = 6_000_000, seek = true)
        lateinit var link: WatchLink
        link = WatchLink(known, { "Living Room" }, { from, m ->
            synchronized(log) { log.appendText("${from.remote.name}/${from.remote.kind}: ${m::class.simpleName} $m\n") }
            when (m) {
                is Open -> {
                    from.send("{\"t\":\"webTv\",\"fire\":false}")
                    from.send(State("Living Room", movie, Sound("tv", 12, 25)))
                    from.send(Can(listOf("movies", "library", "livetv", "music"), listOf(Person("1", "Sam"), Person("2", "Jordan", pin = true)), "1", "x"))
                }
                is Ping -> from.send(Pong)
                is Browse -> from.send(Page(m.id, m.tab, "Page", rows = listOf(Shelf("Continue watching", "posters", listOf(Item("i1", "movie", "Harbor Lights"))))))
                else -> Unit
            }
        }, makeCode = { "4826" }, page = { name ->
            File("src/main/assets/remote", name).takeIf { it.isFile }?.let {
                LinkServer.Page(when (it.extension) { "html" -> "text/html"; "js" -> "text/javascript"; "css" -> "text/css"; else -> "image/png" }, it.readBytes())
            }
        }, fromWeb = { from, text ->
            log.appendText("web $text\n")
            if ("\"webSetup\"" in text) for (s in listOf("wait", "allow", "code")) { from.send("{\"t\":\"webSetup\",\"step\":\"$s\"}"); Thread.sleep(700) }
            if ("\"webSetupCode\"" in text) from.send("{\"t\":\"webSetup\",\"step\":\"${if ("482913" in text) "done" else "wrong"}\"}")
        })
        link.start()
        val stop = File(dir, "stop")
        var last = -1
        while (!stop.exists()) {
            if (link.webJoined.value != last) { last = link.webJoined.value; File(dir, "offer.txt").writeText(link.offer()) }
            if (File(dir, "drop").delete()) { link.stop(); Thread.sleep(4_000); link.start() }
            Thread.sleep(200)
        }
        link.stop()
    }
}
