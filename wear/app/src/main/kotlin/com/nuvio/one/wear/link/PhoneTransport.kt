package com.nuvio.one.wear.link

import android.content.Context
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import com.nuvio.one.link.Close
import com.nuvio.one.link.LINK_VERSION
import com.nuvio.one.link.Msg
import com.nuvio.one.link.Open
import com.nuvio.one.link.PHONE_CAPABILITY
import com.nuvio.one.link.PhoneStatus
import com.nuvio.one.link.Ping
import com.nuvio.one.link.State
import com.nuvio.one.link.WEAR_PATH
import com.nuvio.one.link.WhoAmI
import com.nuvio.one.link.Wire
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** Through Nuvio One on the phone, which passes the same messages on to the TV. */
class PhoneTransport(context: Context, private val store: Store) : Transport {
    override val via = Via.PHONE
    private val app = context.applicationContext
    private val messages by lazy { Wearable.getMessageClient(app) }
    @Volatile private var node: String? = null

    override suspend fun run(open: () -> Unit, take: (Msg) -> Unit): End {
        val id = findPhone() ?: return End.NO_PHONE
        val box = Channel<Msg>(Channel.UNLIMITED)
        val ear = MessageClient.OnMessageReceivedListener { e ->
            if (e.sourceNodeId == id && e.path == WEAR_PATH) Wire.read(e.data.decodeToString())?.let(box::trySend)
        }
        node = id
        try {
            messages.addListener(ear).await()
            send(WhoAmI(store.deviceId, store.deviceName)); send(Open(LINK_VERSION))
            var opened = false
            var quiet = 0
            while (true) {
                val m = withTimeoutOrNull(if (opened) PING_MS else FIRST_MS) { box.receive() }
                if (m == null) {
                    if (!opened) return End.NO_PHONE
                    if (++quiet > 1) return End.LOST
                    send(Ping); continue
                }
                quiet = 0
                if (m is PhoneStatus) {
                    if (!m.setUp) return End.NOT_SET_UP
                    if (!m.tvOn) return End.TV_OFF
                    continue
                }
                if (!opened && m is State) { opened = true; open() }
                take(m)
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { return End.NO_PHONE } finally {
            send(Close); node = null
            runCatching { messages.removeListener(ear) }
        }
    }

    private suspend fun findPhone(): String? = try {
        withTimeoutOrNull(FIND_MS) {
            val n = Wearable.getCapabilityClient(app).getCapability(PHONE_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes
            (n.firstOrNull { it.isNearby } ?: n.firstOrNull())?.id
        }
    } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

    /** The phone this watch is paired with, and whether Nuvio One on it answers. Null when there is none nearby. */
    suspend fun phone(): Pair<String, Boolean>? = try {
        withTimeoutOrNull(FIND_MS * 2) {
            val withApp = Wearable.getCapabilityClient(app).getCapability(PHONE_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes
            (withApp.firstOrNull { it.isNearby } ?: withApp.firstOrNull())?.let { it.displayName to true }
                ?: Wearable.getNodeClient(app).connectedNodes.await().let { all -> all.firstOrNull { it.isNearby } ?: all.firstOrNull() }?.let { it.displayName to false }
        }
    } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

    /** To the phone app itself, about games. It doesn't need a TV. */
    suspend fun sports(m: Msg): Boolean = toPhone(com.nuvio.one.link.SPORTS_PATH, m)

    /** To the phone app itself, about the music it plays. */
    suspend fun music(m: Msg): Boolean = toPhone(MUSIC_PATH, m)

    private suspend fun toPhone(path: String, m: Msg): Boolean = try {
        val n = findPhone()
        if (n == null) false else { messages.sendMessage(n, path, Wire.write(m).encodeToByteArray()).await(); true }
    } catch (e: CancellationException) { throw e } catch (e: Exception) { false }

    override fun send(m: Msg) { node?.let { n -> runCatching { messages.sendMessage(n, WEAR_PATH, Wire.write(m).encodeToByteArray()) } } }

    private companion object { const val FIND_MS = 2_500L; const val FIRST_MS = 4_000L; const val PING_MS = 15_000L }
}
