package com.nuvio.tv.link.home

import android.content.Context
import android.os.Build
import com.nuvio.tv.link.install.AdbIdentity
import com.nuvio.tv.link.install.WatchAdb
import com.nuvio.tv.link.install.WatchInstaller
import com.nuvio.tv.link.install.WatchNotPaired
import com.nuvio.tv.link.install.WatchPairing
import com.nuvio.tv.link.install.WrongWatchCode
import com.nuvio.tv.link.install.watchTls
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The Home button setup a phone does over Wi-Fi, done by the TV on itself when its page in a browser asks. */
internal object OwnHomeSetup {
    private const val SELF = "127.0.0.1"
    private const val CODE_MS = 5 * 60_000L
    private const val ANNOUNCED_MS = 6_000L

    /**
     * [step] gets the names the page knows: wait, allow, code, wrong, work, and one for how it ended. [codes] are the
     * six digits typed there. [staying] is told while the person is in the TV's settings for them and the app has to go on.
     */
    suspend fun run(context: Context, undo: Boolean, codes: ReceiveChannel<String>, staying: (Boolean) -> Unit, step: (String) -> Unit) {
        step("wait")
        fun work(shell: (String) -> String) = if (undo) HomeSetup.undo(shell) else HomeSetup.run(shell, context.packageName)
        var busy = false
        // Once the TV has shown its question or let this in, another way makes no sense.
        var reached = false
        val end = try {
            val key = withContext(Dispatchers.IO) { AdbKey.load(File(context.noBackupFilesDir, "own_adb.key")) }
            // This TV itself. Nothing leaves it.
            TvAdb.use(SELF, key, asking = { reached = true; step("allow") }) { adb ->
                reached = true
                step("work")
                work(adb::shell)
            }
        } catch (e: IOException) {
            busy = e is TvBusy
            if (reached || Build.VERSION.SDK_INT < 30 || watchTls == null) null
            else try { wireless(context, codes, staying, step, ::work) } catch (e: IOException) { null } finally { staying(false) }
        }
        step(
            when (end) {
                HomeSetup.End.DONE -> "done"
                HomeSetup.End.DONE_SLOWER -> "slower"
                HomeSetup.End.UNDONE -> "undone"
                HomeSetup.End.NO_APP -> "old"
                HomeSetup.End.NOT_CHOSEN -> "off"
                HomeSetup.End.NOT_KEPT -> "kept"
                null -> if (busy) "busy" else "fail"
            }
        )
    }

    /** Wireless debugging, which wants a code the first time. Null when it is off or nobody typed one. */
    private suspend fun wireless(
        context: Context, codes: ReceiveChannel<String>, staying: (Boolean) -> Unit, step: (String) -> Unit, work: ((String) -> String) -> HomeSetup.End
    ): HomeSetup.End? {
        val tls = watchTls ?: return null
        val me = withContext(Dispatchers.IO) { AdbIdentity.load(File(context.noBackupFilesDir, "own_adb_wireless.key")) }
        suspend fun setUp(): HomeSetup.End? {
            val port = announced(context, WatchInstaller.CONNECT) ?: open().firstOrNull { p -> runInterruptible(Dispatchers.IO) { WatchAdb.answers(SELF, p, 400) } } ?: return null
            return here(port) { raw -> WatchAdb.open(raw, me, tls).use { adb -> step("work"); work(adb::shell) } }
        }
        try { return setUp() } catch (e: WatchNotPaired) { /* Asks for the code below. */ }
        while (codes.tryReceive().isSuccess) Unit
        staying(true)
        step("code")
        while (true) {
            val code = withTimeoutOrNull(CODE_MS) { codes.receive() } ?: return null
            step("work")
            if (pair(context, code, me)) return setUp()
            step("wrong")
        }
    }

    /** False when the code didn't match, or the TV no longer shows one. */
    private suspend fun pair(context: Context, code: String, me: AdbIdentity): Boolean {
        val ports = announced(context, WatchInstaller.PAIRING)?.let(::listOf) ?: open()
        for (port in ports) try {
            here(port) { WatchPairing.pair(it, code, me, watchTls!!, "NuvioOne@TV") }
            return true
        } catch (e: WrongWatchCode) {
            return false
        } catch (e: IOException) { /* Something else of the TV's, or the code just went away. */ }
        return false
    }

    private suspend fun <T> here(port: Int, block: (Socket) -> T): T = runInterruptible(Dispatchers.IO) {
        Socket().use { s -> s.connect(InetSocketAddress(SELF, port), 3_000); block(s) }
    }

    /** The port this very TV announces [type] at. Other TVs in the house do so too. */
    private suspend fun announced(context: Context, type: String): Int? {
        val mine = withContext(Dispatchers.IO) {
            runCatching { NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.mapNotNull { it.hostAddress }.toSet() }.getOrDefault(emptySet())
        }
        return withTimeoutOrNull(ANNOUNCED_MS) { WatchInstaller.services(context, type).first { it.host in mine }.port }
    }

    /** What listens on this TV where Wireless debugging may be, for a network that keeps announcements to itself. */
    private suspend fun open(): List<Int> {
        val found = ConcurrentLinkedQueue<Int>()
        val gate = Semaphore(64)
        coroutineScope {
            for (port in WatchInstaller.PORTS) launch(Dispatchers.IO) {
                gate.withPermit { if (runCatching { Socket().use { it.connect(InetSocketAddress(SELF, port), 300) } }.isSuccess) found += port }
            }
        }
        return found.sorted()
    }
}
