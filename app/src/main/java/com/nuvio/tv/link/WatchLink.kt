package com.nuvio.tv.link

import com.nuvio.one.link.*
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The remotes this TV knows. Their keys stay on this TV: not in sync, backups, the backup file or reports. */
internal interface KnownRemotes {
    val tvId: String
    fun all(): List<KnownRemote>
    fun save(remote: KnownRemote)
    fun remove(id: String)
}

/** Who wants to connect, and the code it has to enter. */
data class PairingAsk(val name: String, val code: String, val triesLeft: Int = TvDoor.TRIES)

/** A connected remote, for whoever answers it. */
internal class LinkedRemote(val remote: KnownRemote, private val line: LinkServer.Line) {
    fun send(m: Msg) = line.send(Wire.write(m))
    internal fun send(text: String) = line.send(text)
    internal fun close(last: Msg? = null) {
        last?.let(::send)
        line.close()
    }
}

/**
 * The TV's side of the watch connection: finding, connecting with a code, and passing messages on.
 * What the messages do in the app is up to [answer].
 */
internal class WatchLink(
    private val known: KnownRemotes,
    private val tvName: () -> String,
    private val answer: (LinkedRemote, Msg) -> Unit,
    private val changed: () -> Unit = {},
    port: Int = LINK_PORT,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val makeCode: () -> String = Keys::code,
    /** The name of a remote that just entered the right code. */
    private val paired: (String) -> Unit = {},
    page: (String) -> LinkServer.Page? = { null },
    /** What only the page in a browser sends, which the watch and phone don't know. */
    private val fromWeb: (LinkedRemote, String) -> Unit = { _, _ -> }
) {
    enum class Status { OFF, ON, PORT_TAKEN }

    private val _status = MutableStateFlow(Status.OFF)
    val status: StateFlow<Status> = _status.asStateFlow()
    private val _ask = MutableStateFlow<PairingAsk?>(null)
    /** Set while a code has to be on the screen. */
    val ask: StateFlow<PairingAsk?> = _ask.asStateFlow()

    private val linked = CopyOnWriteArraySet<LinkedRemote>()
    val remotes: List<LinkedRemote> get() = linked.toList()

    private val asking = Any()
    private var asker: Caller? = null
    private var quietUntil = Long.MIN_VALUE
    private var refusals = 0

    private val server = LinkServer(port, HELLO_PATH, SOCKET_PATH, {
        Wire.writeHello(Hello("nuvio-one", LINK_VERSION, known.tvId, tvName()))
    }, page) { Caller(it) }
    internal val port: Int get() = server.address

    fun start() {
        _status.value = if (server.start()) Status.ON else Status.PORT_TAKEN
        LinkLog.status = _status.value.name
    }

    fun stop() {
        server.stop()
        _status.value = Status.OFF
        LinkLog.status = Status.OFF.name
    }

    /** Back, or "Don't connect". */
    fun refuse() { synchronized(asking) { asker }?.refused() }

    fun remove(id: String) {
        known.remove(id)
        linked.filter { it.remote.id == id }.forEach { it.close(Denied) }
        changed()
    }

    @Volatile private var expected: String? = null
    @Volatile private var expectedUntil = 0L

    /** A code for a watch this TV just put the app on. It hands the code over itself, so none has to be shown. */
    fun expect(): String = Keys.code().also { expectedUntil = now() + EXPECT_MS; expected = it }

    private fun expectedNow(): String? = expected?.takeIf { now() < expectedUntil }

    /** A key in a QR code on this TV's screen. It lets one browser in, which then keeps it. */
    private class Offer(val id: String, val key: String, val until: Long)
    @Volatile private var offer: Offer? = null
    private val _webJoined = MutableStateFlow(0)
    /** Goes up each time a browser connects. */
    val webJoined: StateFlow<Int> = _webJoined.asStateFlow()

    /** What goes in the QR code. */
    fun offer(): String = Offer("web-" + Keys.nonce().take(20), Keys.nonce(), now() + OFFER_MS).also { offer = it }.let { it.id + "." + it.key }

    /** The code is off the screen. Whoever just scanned it still gets in. */
    fun offerShown(end: String) {
        val o = offer?.takeIf { end.startsWith(it.id + ".") } ?: return
        offer = Offer(o.id, o.key, minOf(o.until, now() + OFFER_LEFT_MS))
    }

    private fun offered(id: String, agent: String): KnownRemote? =
        offer?.takeIf { it.id == id && now() < it.until }?.let { KnownRemote(it.id, browserName(agent), WEB, it.key) }

    /** Lets it in once: two that scanned the same code can't both have it. */
    private fun claim(r: KnownRemote): Boolean = synchronized(asking) {
        if (known.all().any { it.id == r.id }) return true
        if (offer?.id != r.id) return false
        offer = null
        known.save(r)
        true
    }

    fun tell(m: Msg) = linked.forEach { it.send(m) }

    private inner class Caller(private val line: LinkServer.Line) : LinkServer.Listener {
        private var me: LinkedRemote? = null
        private val door = TvDoor(known.tvId, tvName(), { id -> known.all().firstOrNull { it.id == id } ?: offered(id, line.agent) }, ::showCode, known::save, { expectedNow() ?: makeCode() })

        @Synchronized
        override fun message(text: String) {
            val m = Wire.read(text) ?: run {
                me?.takeIf { it.remote.kind == WEB || it.remote.kind == PHONE }?.let { fromWeb(it, text) }
                return
            }
            me?.let { return answer(it, m) }
            if (m is Pair && !mayAsk()) {
                LinkLog.note("asked for a code too soon after the last one", line.from)
                line.send(Wire.write(Denied))
                line.close()
                return
            }
            val reply = door.take(m)
            when (reply) {
                is PairStart -> LinkLog.note("${r(m)}a code is on the TV", line.from)
                is PairNo -> LinkLog.note("wrong code, ${reply.left} tries left", line.from)
                is Denied -> LinkLog.note("refused, this TV doesn't know it", line.from)
                else -> Unit
            }
            reply?.let { line.send(Wire.write(it)) }
            if (reply is PairNo && reply.left > 0) _ask.value = _ask.value?.copy(triesLeft = reply.left)
            if (door.finished) {
                letGo(refused = true)
                line.close()
            } else door.remote?.let { r ->
                val scanned = reply !is PairOk && known.all().none { it.id == r.id }
                if (scanned && !claim(r)) {
                    line.send(Wire.write(Denied))
                    line.close()
                    return
                }
                letGo(refused = false)
                // The same watch again: its old line is dead or about to be.
                linked.filter { it.remote.id == r.id }.forEach { it.close(); linked -= it }
                LinkLog.note("connected (${r.kind}${if (reply is PairOk) ", with a code" else if (scanned) ", with the QR code" else ""})", line.from)
                me = LinkedRemote(r, line).also { linked += it }
                changed()
                if (reply is PairOk) expected = null
                if (reply is PairOk || scanned) paired(r.name)
                if (r.kind == WEB) _webJoined.value++
            }
        }

        override fun closed() {
            synchronized(this) { door.gone() }
            letGo(refused = true)
            me?.let { LinkLog.note("left (${it.remote.kind})", line.from); linked -= it; changed() }
        }

        private fun r(m: Msg) = (m as? Pair)?.let { "${it.kind}: " }.orEmpty()

        fun refused() {
            LinkLog.note("closed on the TV, or Don't connect", line.from)
            letGo(refused = true)
            line.send(Wire.write(Denied))
            line.close()
        }

        /** One code on the screen at a time, and not again and again. */
        private fun mayAsk(): Boolean = synchronized(asking) {
            if (asker != null && asker !== this || now() < quietUntil) return false
            asker = this
            true
        }

        private fun letGo(refused: Boolean) = synchronized(asking) {
            if (asker !== this) return@synchronized
            asker = null
            _ask.value = null
            refusals = if (refused) refusals + 1 else 0
            quietUntil = if (!refused) Long.MIN_VALUE else now() + if (refusals % 3 == 0) LONG_QUIET_MS else SHORT_QUIET_MS
        }

        private fun showCode(name: String, code: String?) {
            _ask.value = code?.takeIf { it != expectedNow() }?.let { PairingAsk(name, it) }
        }
    }

    companion object {
        /** The kind of a remote that is a page in a browser. */
        const val WEB = "web"
        /** The phone app, which sets up the Home button the way the page does. */
        const val PHONE = "phone"
        private const val OFFER_MS = 1_800_000L
        private const val OFFER_LEFT_MS = 60_000L

        internal fun browserName(agent: String): String = when {
            "iPhone" in agent -> "iPhone"
            "iPad" in agent -> "iPad"
            "Android" in agent -> if ("Mobile" in agent) "Android phone" else "Android tablet"
            else -> "Browser"
        }

        private const val SHORT_QUIET_MS = 3_000L
        private const val LONG_QUIET_MS = 300_000L
        private const val EXPECT_MS = 60_000L
    }
}
