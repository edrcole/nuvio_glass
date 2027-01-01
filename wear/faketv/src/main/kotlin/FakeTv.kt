import com.nuvio.one.link.*
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO

/**
 * A pretend TV for trying the watch app without the TV app: ./gradlew :faketv:run --args="8230 4826"
 * Titles are made up. Type a line to change things: theme e53935 ffffff | sound tv|app|none | say text | drop | forget | off | on | nothing
 * Games: goal | final | multi
 */
private val known = java.util.concurrent.ConcurrentHashMap<String, KnownRemote>()
private val open = CopyOnWriteArrayList<WebSocket>()
private val shows = listOf(
    Item("s1", "show", "Northern Lights", "S1 E8 · Ice", "a1"), Item("m1", "movie", "The Long Weekend", "1995 · Movie", "a2"), Item("s2", "show", "Corner Table", "S2 E3 · The Matchmaker", "a3"),
    Item("v1", "video", "Four Days Alone in the High Alps", "Slow Miles · OneTube", "a4"), Item("u1", "music", "Lamplight", "Nora Vale", "a5"), Item("u2", "music", "Slow Tide", "The Harbor Lights", "a1"))
private val channels = listOf(Item("c0", "live", "Harbor News", "Evening Report", color = "#c8453b"), Item("c1", "live", "Field Sports 1", "Northgate v Eastmoor", color = "#2f8f57"), Item("c2", "live", "Mystery Channel", "The Locked Room", color = "#7a4fa3"))
private val hour = 3_600_000L
private fun side(name: String, short: String, score: String, n: Int, color: String) = Side(name, score, "crest:demo:$n", color, short)
@Volatile private var games = System.currentTimeMillis().let { t -> listOf(
    Game("g1", "Premier Division", "football", "live", listOf(side("Northgate", "NOR", "2", 1, "#c8453b"), side("Eastmoor", "EAS", "1", 2, "#2b62c9")), at = t - hour, clock = "64'", done = .7f, mine = true, channel = "Field Sports 1", table = true),
    Game("g2", "Premier Division", "football", "live", listOf(side("Port Alder", "ALD", "0", 3, "#111111"), side("Westbrook", "WES", "0", 4, "#e0a500")), at = t - hour / 2, clock = "31'", done = .34f, channel = "Field Sports 2", table = true),
    Game("g3", "Coast Basketball", "basketball", "live", listOf(side("Harbor Kites", "HAR", "88", 5, "#7a3fc0"), side("Mill City", "MIL", "91", 6, "#1f8f57")), at = t - 2 * hour, clock = "Q4 3:12", done = .93f, channel = "Court TV"),
    Game("g4", "Premier Division", "football", "pre", listOf(side("Stonebridge", "STO", "", 7, "#1c8ca8"), side("Northgate", "NOR", "", 1, "#c8453b")), at = t + 20 * 60_000L, mine = true, channel = "Field Sports 1", table = true),
    Game("g5", "Northern Hockey", "hockey", "pre", listOf(side("Ice Harbor", "ICE", "", 8, "#3a6ea5"), side("Pinefield", "PIN", "", 9, "#2d6b3c")), at = t + 3 * hour),
    Game("g6", "Premier Division", "football", "post", listOf(side("Lakemont", "LAK", "3", 10, "#d9722e"), side("Fairhaven", "FAI", "3", 11, "#5b4bd1")), at = t - 5 * hour, clock = "Final", done = 1f, table = true)) }
private fun info(g: Game) = GameInfo(g.id,
    if (g.state == "pre") emptyList() else listOf(Moment("goal", "12'", "Hale", "Assist: Brook", 0), Moment("yellow", "27'", "Tarn", side = 1), Moment("goal", "38'", "Moss", side = 1), Moment("break", "45'", "Half time"), Moment("sub", "57'", "Reed", "for Lund", 0), Moment("goal", "61'", "Hale", "Penalty", 0)),
    if (g.state == "pre") emptyList() else listOf(Stat("Possession", "58%", "42%", .58f), Stat("Shots", "11", "7", .61f), Stat("Corners", "5", "5", .5f)), g.sides.map { Fact(it.name, "WWDLW") },
    if (g.table) g.league else "", if (g.table) games.flatMap { it.sides }.distinctBy { it.name }.take(8).mapIndexed { i, s -> Rank("${i + 1}", s.name, s.art, s.color, "18", "${40 - i * 3}", g.sides.any { it.name == s.name }) } else emptyList(), "Points", g.state == "live")
private fun swap(id: String, f: (Game) -> Game) { games = games.map { if (it.id == id) f(it) else it }; tell(Sports(games.filter { it.id == id }, part = true)) }
private fun crest(id: String, px: Int): String {
    val n = id.substringAfterLast(':').toIntOrNull() ?: return ""; val b = BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB); val g = b.createGraphics()
    g.color = if (n == 3) Color(12, 12, 14) else Color.getHSBColor(n * .13f, .75f, .8f); g.fillPolygon(intArrayOf(px / 8, px * 7 / 8, px * 7 / 8, px / 2, px / 8), intArrayOf(px / 10, px / 10, px * 6 / 10, px * 9 / 10, px * 6 / 10), 5); g.dispose()
    return ByteArrayOutputStream().also { ImageIO.write(b, "png", it) }.toByteArray().let(Base64.getEncoder()::encodeToString)
}
private fun pane(g: Game, on: Boolean) = Pane(g.channel, g, on)
private var state = State("Living Room", sound = Sound("tv", 14, 30), theme = Theme("#22d37c", "#06150d"))
private var since = 0L
private var on = true

@Synchronized private fun now(): State { val p = state.play ?: return state; if (p.paused || p.loading) return state; val t = System.currentTimeMillis(); state = state.copy(play = p.copy(pos = (p.pos + t - since).coerceIn(0, p.length))); since = t; return state }
private fun tell(m: Msg) = open.forEach { it.send(Wire.write(m)) }
@Synchronized private fun change(f: (State) -> State) { now(); state = f(state); since = System.currentTimeMillis(); tell(state) }
private fun start(i: Item) {
    val live = i.kind == "live"
    val p = Playing(i.id, i.kind, if (live) i.sub else i.title, if (live) "" else i.sub, if (live) i.title else "", if (live && i.id != "c1") "" else i.art.ifEmpty { "a4" }, color = i.color,
        pos = 1_080_000L.takeIf { i.kind != "music" } ?: 20_000, length = if (i.kind == "music") 221_000 else 2_700_000, loading = true, next = if (i.kind == "show") "S1 E9 · Space" else "",
        audio = if (i.kind == "music") emptyList() else listOf(Choice("1", "English · 5.1", true), Choice("2", "Spanish · 5.1")), subtitles = if (i.kind == "music") emptyList() else listOf(Choice("0", "Off", true), Choice("1", "English")))
    change { it.copy(play = p) }; Thread { Thread.sleep(900); change { s -> if (s.play?.id == i.id) s.copy(play = s.play!!.copy(loading = false)) else s } }.start()
}
private fun art(id: String, px: Int): String {
    val n = id.drop(1).toIntOrNull() ?: return ""; val b = BufferedImage(px, px, BufferedImage.TYPE_INT_RGB); val g = b.createGraphics(); val h = n * .19f
    g.paint = GradientPaint(0f, 0f, Color.getHSBColor(h, .7f, .9f), px.toFloat(), px.toFloat(), Color.getHSBColor(h + .12f, .8f, .25f)); g.fillRect(0, 0, px, px)
    g.color = Color(255, 255, 255, 150); g.font = Font("Arial", Font.BOLD, px / 2); g.drawString("$n", px * 36 / 100, px * 68 / 100); g.dispose()
    return ByteArrayOutputStream().also { ImageIO.write(b, "jpg", it) }.toByteArray().let(Base64.getEncoder()::encodeToString)
}
private fun served(ws: WebSocket, m: Msg) {
    println("got ${if (m is Art) "art ${m.id}" else m}")
    when (m) {
        is Open -> { ws.send(Wire.write(now())); ws.send(Wire.write(Picks(shows.take(4), channels))) }
        is Key -> when (m.k) {
            "pp" -> change { it.copy(play = it.play?.let { p -> p.copy(paused = !p.paused) }) }
            "rew", "ff" -> change { it.copy(play = it.play?.let { p -> p.copy(pos = (p.pos + if (m.k == "ff") 10_000 else -10_000).coerceIn(0, p.length)) }) }
            "home" -> change { it.copy(play = null) }
        }
        is Volume -> change { s -> val v = s.sound; s.copy(sound = when { m.full -> v.copy(level = v.max, muted = false); m.mute -> v.copy(muted = !v.muted); else -> v.copy(level = (v.level + m.step).coerceIn(0, v.max), muted = false) }) }
        is Play -> (shows + channels).firstOrNull { it.id == m.id }?.let(::start)
        is Channel -> channels.indexOfFirst { it.id == state.play?.id }.takeIf { it >= 0 }?.let { start(channels[(it + m.step + channels.size) % channels.size]) }
        is Song -> start(shows.last { it.kind == "music" && it.id != state.play?.id })
        is NextEpisode -> change { it.copy(play = it.play?.copy(sub = "S1 E9 · Space", next = "", pos = 0)) }
        is Track -> change { s -> val f = { l: List<Choice> -> l.map { it.copy(on = it.id == m.id) } }; s.copy(play = s.play?.let { if (m.kind == "audio") it.copy(audio = f(it.audio)) else it.copy(subtitles = f(it.subtitles)) }) }
        is Stop -> change { it.copy(play = null) }
        is Find -> ws.send(Wire.write(Found(m.q, (shows + channels).filter { (it.title + it.sub).contains(m.q, true) })))
        is Art -> ws.send(Wire.write(Picture(m.id, m.px, if (m.id.startsWith("crest:")) crest(m.id, m.px) else art(m.id, m.px))))
        is GetGames -> ws.send(Wire.write(Sports(games)))
        is GetGame -> games.firstOrNull { it.id == m.id }?.let { ws.send(Wire.write(info(it))) }
        is GameDo -> games.firstOrNull { it.id == m.id }?.let { g -> when (m.act) {
            "watch" -> { start(channels[1]); change { it.copy(play = it.play?.copy(channel = g.channel, game = g), panes = emptyList()) } }
            "multi" -> change { s -> s.copy(panes = (s.panes.ifEmpty { listOf(pane(games[0], true)) } + pane(g, false)).distinctBy { it.game?.id }.take(4)) }
            "clips" -> ws.send(Wire.write(Notice("No highlights yet.")))
            "remind" -> swap(g.id) { it.copy(remind = true) }; "unremind" -> swap(g.id) { it.copy(remind = false, switch = false) }
            "switch" -> swap(g.id) { it.copy(remind = true, switch = true) }; "unswitch" -> swap(g.id) { it.copy(switch = false) }
            "alert" -> swap(g.id) { it.copy(alert = true) }; "unalert" -> swap(g.id) { it.copy(alert = false) }
        } }
        is PanePick -> change { s -> s.copy(panes = s.panes.mapIndexed { i, p -> p.copy(on = i == m.at) }) }
        is Ping -> ws.send(Wire.write(Pong)); else -> Unit
    }
}
private fun socket(fixed: String?) = object : WebSocketListener() {
    val door = TvDoor("faketv", "Living Room", known::get, { n, c -> println(if (c != null) "CODE for $n: $c" else "code hidden") }, { known[it.id] = it }, { fixed ?: Keys.code() })
    override fun onMessage(webSocket: WebSocket, text: String) {
        val m = Wire.read(text) ?: return
        if (door.remote != null) return served(webSocket, m)
        door.take(m)?.let { webSocket.send(Wire.write(it)) }
        if (door.finished) webSocket.close(1000, null) else if (door.remote != null) { println("connected ${door.remote!!.name}"); open += webSocket }
    }
    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); left(webSocket) }
    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = left(webSocket)
    private fun left(ws: WebSocket) { door.gone(); if (open.remove(ws)) println("left") }
}
fun main(args: Array<String>) {
    val s = MockWebServer()
    s.dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest) = when (request.url.encodedPath.takeIf { on }) {
            HELLO_PATH -> MockResponse(body = Wire.writeHello(Hello("nuvio-one", LINK_VERSION, "faketv", "Living Room")))
            SOCKET_PATH -> MockResponse.Builder().webSocketUpgrade(socket(args.getOrNull(1))).build()
            else -> MockResponse(code = 404)
        }
    }
    s.start(InetAddress.getByName("127.0.0.1"), args.getOrNull(0)?.toInt() ?: LINK_PORT); println("ready on ${s.port}")
    while (true) {
        val w = readlnOrNull()?.trim()?.split(' ') ?: break
        when (w[0]) {
            "theme" -> change { it.copy(theme = Theme("#" + w[1], "#" + w[2])) }
            "sound" -> change { it.copy(sound = Sound(w[1], if (w[1] == "app") 6 else 14, 30)) }
            "say" -> tell(Notice(w.drop(1).joinToString(" "))); "nothing" -> change { it.copy(play = null) }
            "drop" -> open.forEach { it.close(1001, null) }; "forget" -> { known.clear(); tell(Denied) }
            "goal" -> { swap("g1") { g -> g.copy(sides = g.sides.mapIndexed { i, x -> if (i == 0) x.copy(score = "${x.score.toInt() + 1}") else x }) }; tell(GameNews("goal", games[0], 0, "Hale, 66'")) }
            "final" -> { swap("g1") { it.copy(state = "post", clock = "Final", done = 1f) }; tell(GameNews("final", games[0], 0)) }
            "multi" -> change { it.copy(panes = games.take(3).mapIndexed { i, g -> pane(g, i == 0) }) }
            "off" -> { on = false; open.forEach { it.close(1001, null) } }; "on" -> on = true
        }
    }
    Thread.currentThread().join()
}
