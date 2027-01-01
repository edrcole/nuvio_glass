package com.nuvio.one.wear.link

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.nuvio.one.link.Challenge
import com.nuvio.one.link.Denied
import com.nuvio.one.link.HELLO_PATH
import com.nuvio.one.link.Hello
import com.nuvio.one.link.LINK_PORT
import com.nuvio.one.link.LINK_VERSION
import com.nuvio.one.link.LoginRemote
import com.nuvio.one.link.Msg
import com.nuvio.one.link.Open
import com.nuvio.one.link.PairNo
import com.nuvio.one.link.PairOk
import com.nuvio.one.link.PairStart
import com.nuvio.one.link.PairingRemote
import com.nuvio.one.link.SOCKET_PATH
import com.nuvio.one.link.State
import com.nuvio.one.link.Wire
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.Inet4Address
import java.util.concurrent.TimeUnit

data class FoundTv(val id: String, val name: String, val address: String)

sealed interface PairStep {
    data class TypeCode(val tvName: String, val left: Int? = null) : PairStep
    data class Done(val tv: PairedTv) : PairStep
    /** [wrongCode]: three wrong ones. Otherwise the TV didn't answer or said no. */
    data class Failed(val wrongCode: Boolean) : PairStep
}

/** Straight to the TV over the home Wi-Fi. */
class WifiTransport(context: Context, private val store: Store) : Transport {
    override val via = Via.WIFI
    private val net = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val base = OkHttpClient.Builder().connectTimeout(4, TimeUnit.SECONDS).pingInterval(10, TimeUnit.SECONDS).build()
    @Volatile private var live: WebSocket? = null
    /** How every address here begins, "192.168.1.", once the watch was on the Wi-Fi. Saves most of the typing. */
    @Volatile var beginning = ""; private set

    override fun send(m: Msg) { live?.send(Wire.write(m)) }

    override suspend fun run(open: () -> Unit, take: (Msg) -> Unit): End {
        val tv = store.tv ?: return End.TV_OFF
        return onWifi { n ->
            val first = session(n, tv.address, tv, open, take)
            if (first != null) return@onWifi first
            // Routers hand out new addresses: look for the same TV before giving up.
            val moved = sweep(n).firstOrNull { it.id == tv.id } ?: return@onWifi End.TV_OFF
            store.tv = tv.copy(address = moved.address, name = moved.name)
            session(n, moved.address, tv, open, take) ?: End.TV_OFF
        } ?: End.TV_OFF
    }

    /** Null when nothing answered at that address, or another TV did. */
    private suspend fun session(n: Network, address: String, tv: PairedTv, open: () -> Unit, take: (Msg) -> Unit): End? = socket(n, address) { ws, box ->
        val login = LoginRemote(store.deviceId, tv.key)
        ws.send(Wire.write(login.start()))
        when (val m = withTimeoutOrNull(ANSWER_MS) { box.receiveCatching().getOrNull() }) {
            is Challenge -> ws.send(Wire.write(login.answer(m) ?: return@socket End.REFUSED))
            is Denied -> return@socket End.REFUSED
            else -> return@socket null
        }
        ws.send(Wire.write(Open(LINK_VERSION)))
        val s = withTimeoutOrNull(ANSWER_MS) { box.receiveCatching().getOrNull() }
        if (s is Denied) return@socket End.REFUSED
        if (s !is State) return@socket null
        live = ws
        try {
            open(); take(s)
            for (m in box) if (m is Denied) return@socket End.REFUSED else take(m)
        } finally { live = null }
        End.LOST
    }

    /** Every TV with Nuvio One open on this network. Empty when there is none, null without Wi-Fi. */
    suspend fun find(): List<FoundTv>? = onWifi { sweep(it) }

    /** What answers at an address typed by hand: "192.168.1.20", with or without a port. */
    suspend fun look(typed: String): FoundTv? = onWifi { n -> hello(client(n), if (':' in typed) typed else "$typed:$LINK_PORT") }

    /** Connects for the first time. [step] says what to show; each code typed goes into [codes]. */
    suspend fun pair(at: FoundTv, codes: Channel<String>, step: (PairStep) -> Unit) {
        val end = onWifi { n ->
            socket(n, at.address) { ws, box ->
                val r = PairingRemote(store.deviceId, store.deviceName, "watch")
                ws.send(Wire.write(r.start()))
                val s = withTimeoutOrNull(ANSWER_MS) { box.receiveCatching().getOrNull() } as? PairStart ?: return@socket PairStep.Failed(false)
                if (!r.started(s)) return@socket PairStep.Failed(false)
                step(PairStep.TypeCode(s.name))
                while (true) {
                    // The TV closing the question ends the wait for a code too.
                    val code = coroutineScope {
                        val typed = async { codes.receive() }
                        val shut = async { box.receiveCatching(); typed.cancel() }
                        try { typed.await() } catch (e: CancellationException) { if (shut.isCancelled) throw e else null } finally { shut.cancel(); typed.cancel() }
                    } ?: return@socket PairStep.Failed(false)
                    ws.send(Wire.write(r.code(code)!!))
                    when (val m = withTimeoutOrNull(ANSWER_MS) { box.receiveCatching().getOrNull() }) {
                        is PairOk -> return@socket r.done(m)?.let { PairStep.Done(PairedTv(s.id, s.name, at.address, it)) } ?: PairStep.Failed(false)
                        is PairNo -> if (m.left > 0) step(PairStep.TypeCode(s.name, m.left)) else return@socket PairStep.Failed(true)
                        else -> return@socket PairStep.Failed(false)
                    }
                }
                @Suppress("UNREACHABLE_CODE") null
            }
        }
        step(end ?: PairStep.Failed(false))
    }

    private fun client(n: Network) = base.newBuilder().socketFactory(n.socketFactory).build()

    private suspend fun <T : Any> socket(n: Network, address: String, use: suspend (WebSocket, Channel<Msg>) -> T?): T? {
        val request = runCatching { Request.Builder().url("http://$address$SOCKET_PATH").build() }.getOrNull() ?: return null
        val up = CompletableDeferred<Boolean>()
        val box = Channel<Msg>(Channel.UNLIMITED)
        val ws = client(n).newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { up.complete(true) }
            override fun onMessage(webSocket: WebSocket, text: String) { Wire.read(text)?.let(box::trySend) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); box.close() }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { up.complete(false); box.close() }
        })
        return try { if (up.await()) use(ws, box) else null } finally { if (!ws.close(1000, null)) ws.cancel() }
    }

    /** Asks every address on the home network. Slower than being told, but announcements don't get through on every router. */
    private suspend fun sweep(n: Network): List<FoundTv> = coroutineScope {
        val own = net.getLinkProperties(n)?.linkAddresses?.map { it.address }?.filterIsInstance<Inet4Address>()?.firstOrNull { it.isSiteLocalAddress }?.hostAddress ?: return@coroutineScope emptyList()
        val quick = client(n).newBuilder().connectTimeout(900, TimeUnit.MILLISECONDS).callTimeout(2, TimeUnit.SECONDS).build()
        val gate = Semaphore(48)
        val start = own.substringBeforeLast('.'); beginning = "$start."
        (1..254).map { i -> async { gate.withPermit { "$start.$i".takeIf { it != own }?.let { hello(quick, "$it:$LINK_PORT") } } } }.awaitAll().filterNotNull().distinctBy { it.id }
    }

    private suspend fun hello(c: OkHttpClient, address: String): FoundTv? = withContext(Dispatchers.IO) {
        try {
            val r = Request.Builder().url("http://$address$HELLO_PATH").build()
            runInterruptible { c.newCall(r).execute().use { a -> if (a.isSuccessful) a.body.source().run { request(4096); buffer.readUtf8() } else null } }
                ?.let(Wire::readHello)?.let { h: Hello -> FoundTv(h.id, h.name.ifBlank { address }, address) }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
    }

    /**
     * Watches keep Wi-Fi off while the phone is near, so it has to be asked for, and it stays on only while this runs.
     * Null when there is no Wi-Fi.
     */
    private suspend fun <T : Any> onWifi(use: suspend (Network) -> T?): T? {
        val got = CompletableDeferred<Network>()
        val ask = object : ConnectivityManager.NetworkCallback() { override fun onAvailable(network: Network) { got.complete(network) } }
        val want = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        val asked = runCatching { net.requestNetwork(want, ask) }.isSuccess
        try {
            val n = withTimeoutOrNull(if (asked) WIFI_MS else 0) { got.await() } ?: net.activeNetwork?.takeIf { a ->
                net.getNetworkCapabilities(a)?.let { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) } == true
            } ?: return null
            return use(n)
        } finally { if (asked) runCatching { net.unregisterNetworkCallback(ask) } }
    }

    private companion object { const val WIFI_MS = 12_000L; const val ANSWER_MS = 6_000L }
}
