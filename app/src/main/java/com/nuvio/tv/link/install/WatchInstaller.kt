package com.nuvio.tv.link.install

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.link.WatchRemote
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

internal enum class WatchKind { PIXEL, GALAXY, OTHER }

internal enum class WatchStep { START, DEVELOPER, WIRELESS, SEARCHING, NOT_FOUND, CODE, ADDRESS, INSTALLING, FAILED, DONE }

internal enum class WatchFailure {
    /** The watch app isn't on the download page. */ NO_FILE,
    /** Couldn't be downloaded. */ DOWNLOAD,
    /** Its Wireless debugging is off, or it left the Wi-Fi. */ UNREACHABLE,
    /** Another build of the app is on it, which Android won't replace. */ OTHER_BUILD,
    /** Not a watch, or one with an older Wear OS. */ NOT_SUPPORTED,
    /** Anything else Android said. */ REFUSED
}

internal data class WatchInstallState(
    val step: WatchStep = WatchStep.START,
    val kind: WatchKind = WatchKind.PIXEL,
    val code: String = "",
    val wrongCode: Boolean = false,
    val address: String = "",
    val progress: Float = 0f,
    val updating: Boolean = false,
    val failure: WatchFailure? = null,
    /** The app on the watch has connected to this TV by itself. */
    val linked: Boolean = false
)

/** A watch this TV put the app on. */
internal data class InstalledWatch(val service: String, val name: String, val version: String)

/** Puts the watch app on a Wear OS watch over the home network, with the watch's own Wireless debugging. */
@Singleton
class WatchInstaller @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
    private val remote: WatchRemote
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs by lazy { context.getSharedPreferences("watch_install", Context.MODE_PRIVATE) }
    private var job: Job? = null
    /** Where the watch waits for its code, and where it is afterwards. */
    private var pairing: Pair<String, Int>? = null
    private var host: String? = null
    private var updateOf: InstalledWatch? = null

    private val _state = MutableStateFlow(WatchInstallState())
    internal val state: StateFlow<WatchInstallState> = _state.asStateFlow()
    private val _update = MutableStateFlow<InstalledWatch?>(null)
    /** A watch this TV put an older version on. */
    internal val update: StateFlow<InstalledWatch?> = _update.asStateFlow()

    internal val available: Boolean get() = watchTls != null

    internal fun open() { stop(); updateOf = null; _state.value = WatchInstallState(kind = _state.value.kind) }
    internal fun stop() { job?.cancel(); job = null }
    internal fun pick(kind: WatchKind) = _state.update { it.copy(kind = kind) }

    internal fun go(step: WatchStep) {
        stop()
        _state.update { it.copy(step = step, code = "", wrongCode = false, failure = null) }
        if (step == WatchStep.SEARCHING) job = scope.launch { search() }
    }

    private suspend fun search() {
        val found = withTimeoutOrNull(SEARCH_MS) { services(context, PAIRING).first() }
        if (found == null) return go(WatchStep.NOT_FOUND)
        pairing = found.host to found.port
        _state.update { it.copy(step = WatchStep.CODE) }
    }

    internal fun digit(d: Char) {
        val s = _state.value
        if (s.step != WatchStep.CODE || job?.isActive == true) return
        val code = (if (s.wrongCode) "" else s.code) + d
        _state.update { it.copy(code = code, wrongCode = false) }
        if (code.length == CODE_LENGTH) job = scope.launch { pair(code) }
    }

    internal fun erase() = _state.update {
        when {
            it.step == WatchStep.ADDRESS -> it.copy(address = it.address.dropLast(1))
            job?.isActive == true -> it
            else -> it.copy(code = if (it.wrongCode) "" else it.code.dropLast(1), wrongCode = false)
        }
    }

    internal fun type(c: Char) = _state.update { if (it.address.length < 21) it.copy(address = it.address + c) else it }

    /** The address typed by hand, when it is one. */
    internal fun useAddress(): Boolean {
        pairing = parseAddress(_state.value.address) ?: return false
        go(WatchStep.CODE)
        return true
    }

    private suspend fun pair(code: String) {
        val (at, port) = pairing ?: return go(WatchStep.SEARCHING)
        try {
            socket(at, port) { WatchPairing.pair(it, code, identity(), watchTls!!, "NuvioOne@TV") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: WrongWatchCode) {
            // A watch shows a new code, at a new place, after a wrong one.
            _state.update { it.copy(wrongCode = true) }
            scope.launch { withTimeoutOrNull(4_000) { services(context, PAIRING).firstOrNull { it.host == at } }?.let { pairing = it.host to it.port } }
            return
        } catch (e: Exception) {
            return go(WatchStep.NOT_FOUND)
        }
        host = at
        put()
    }

    internal fun again() { stop(); job = scope.launch { put() } }

    internal fun startUpdate(watch: InstalledWatch) {
        stop()
        updateOf = watch
        host = null
        job = scope.launch { put() }
    }

    private suspend fun put() {
        val updating = updateOf
        _state.update { it.copy(step = WatchStep.INSTALLING, progress = 0f, updating = updating != null, failure = null) }
        val file = File(context.cacheDir, "nuvio-one-watch.apk")
        try {
            val release = newest() ?: return fail(WatchFailure.NO_FILE)
            try { download(release, file) } catch (e: IOException) { return fail(WatchFailure.DOWNLOAD) }
            val app = context.packageManager.getPackageArchiveInfo(file.path, 0)?.packageName
            if (app != APP_ID && app != "$APP_ID.debug") return fail(WatchFailure.NO_FILE)
            val watch = reach(updating) ?: return fail(WatchFailure.UNREACHABLE)
            val said = socket(watch.host, watch.port) { raw ->
                WatchAdb.open(raw, identity(), watchTls!!).use { adb ->
                    val facts = adb.shell("getprop ro.build.version.sdk; getprop ro.build.characteristics; getprop ro.product.model").trim().lines()
                    if ((facts.getOrNull(0)?.trim()?.toIntOrNull() ?: 0) < MIN_SDK || facts.getOrNull(1)?.contains("watch") != true) return@use null
                    val said = adb.install(file) { p -> _state.update { it.copy(progress = DOWNLOAD_PART + p * (SENT_PART - DOWNLOAD_PART)) } }
                    if (said.startsWith("Success")) {
                        keep(InstalledWatch(watch.name, facts.getOrNull(2)?.trim().orEmpty().ifBlank { "Watch" }, release.version))
                        if (updating == null) introduce(adb, app)
                    }
                    said
                }
            }
            when {
                said == null -> fail(WatchFailure.NOT_SUPPORTED)
                said.startsWith("Success") -> finish(updating != null)
                "UPDATE_INCOMPATIBLE" in said || "VERSION_DOWNGRADE" in said -> fail(WatchFailure.OTHER_BUILD)
                else -> fail(WatchFailure.REFUSED)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: WatchNotPaired) {
            // Taken off the watch's list since: only a new code helps.
            updateOf = null
            go(WatchStep.WIRELESS)
        } catch (e: Exception) {
            fail(WatchFailure.UNREACHABLE)
        } finally {
            file.delete()
        }
    }

    /** Opens the app on the watch with this TV's address and a code only the two of them know. */
    private suspend fun introduce(adb: WatchAdb, app: String) {
        val at = remote.address() ?: return
        remote.setOn(true)
        val code = remote.expect()
        runCatching { adb.shell("am start -n $app/$ACTIVITY --es tv '$at:${com.nuvio.one.link.LINK_PORT}' --es tv_code $code") }
    }

    private suspend fun finish(updated: Boolean) {
        _state.update { it.copy(progress = 1f) }
        val linked = updated || withTimeoutOrNull(LINK_MS) { remote.expectedLinked.first { it } } == true
        _state.update { it.copy(step = WatchStep.DONE, linked = linked) }
        if (updated) _update.value = null
    }

    private fun fail(why: WatchFailure) = _state.update { it.copy(step = WatchStep.FAILED, failure = why) }

    /** The watch's Wireless debugging: announced, or looked for when the router keeps announcements to itself. */
    private suspend fun reach(updating: InstalledWatch?): Service? {
        val announced = withTimeoutOrNull(ANNOUNCED_MS) {
            services(context, CONNECT).first { if (updating != null) it.name == updating.service else it.host == host }
        }
        if (announced != null) return announced
        val at = host ?: return null
        val port = findPort(at) ?: return null
        return Service("$at watch", at, port)
    }

    private suspend fun findPort(at: String): Int? = coroutineScope {
        val gate = Semaphore(64)
        val hit = kotlinx.coroutines.CompletableDeferred<Int?>()
        val all = launch(Dispatchers.IO) {
            coroutineScope {
                for (port in PORTS) launch { gate.withPermit { if (runInterruptible { WatchAdb.answers(at, port, 400) }) hit.complete(port) } }
            }
            hit.complete(null)
        }
        withTimeoutOrNull(SCAN_MS) { hit.await() }.also { all.cancel() }
    }

    /** Whether a watch this TV set up can have a newer version. */
    internal fun checkUpdate() {
        val kept = kept()
        if (kept.isEmpty() || watchTls == null) return
        scope.launch {
            val newest = runCatching { newest() }.getOrNull() ?: return@launch
            _update.value = kept.firstOrNull { isNewer(newest.version, it.version) }
        }
    }

    internal class Release(val version: String, val url: String)

    private suspend fun newest(): Release? = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/$REPO/releases?per_page=15"
        runCatching { http.newCall(Request.Builder().url(url).build()).execute().use { r -> if (r.isSuccessful) newest(r.body?.string().orEmpty()) else null } }.getOrNull()
    }

    private suspend fun download(release: Release, file: File) = runInterruptible(Dispatchers.IO) {
        http.newCall(Request.Builder().url(release.url).build()).execute().use { r ->
            val body = r.body
            if (!r.isSuccessful || body == null) throw IOException("HTTP ${r.code}")
            val total = body.contentLength()
            var got = 0L
            body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (Thread.interrupted()) throw InterruptedException()
                        out.write(buf, 0, n)
                        got += n
                        if (total > 0) _state.update { it.copy(progress = DOWNLOAD_PART * got / total) }
                    }
                }
            }
            if (total > 0 && got != total) throw IOException("Cut short")
        }
    }

    private suspend fun identity(): AdbIdentity = withContext(Dispatchers.IO) { AdbIdentity.load(File(context.noBackupFilesDir, "watch_adb_key")) }

    /** Reading can't be interrupted, only cut off. */
    private suspend fun <T> socket(host: String, port: Int, block: suspend (Socket) -> T): T = coroutineScope {
        val s = Socket()
        val guard = launch(Dispatchers.IO, kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { runCatching { s.close() } } }
        try {
            withContext(Dispatchers.IO) { s.connect(InetSocketAddress(host, port), 5_000); block(s) }
        } finally { guard.cancel() }
    }

    private fun kept(): List<InstalledWatch> = runCatching {
        val a = JSONArray(prefs.getString("watches", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { InstalledWatch(it.getString("service"), it.getString("name"), it.getString("version")) }
    }.getOrDefault(emptyList())

    private fun keep(w: InstalledWatch) {
        val out = JSONArray()
        (kept().filter { it.service != w.service } + w).takeLast(6).forEach { out.put(JSONObject().put("service", it.service).put("name", it.name).put("version", it.version)) }
        prefs.edit().putString("watches", out.toString()).apply()
    }

    internal data class Service(val name: String, val host: String, val port: Int)

    companion object {
        private val REPO = if (BuildConfig.GITHUB_OWNER.isBlank() || BuildConfig.GITHUB_REPO.isBlank()) "zoga2o3-ops/Nuvio-One" else BuildConfig.GITHUB_OWNER + "/" + BuildConfig.GITHUB_REPO
        private const val APP_ID = "app.onetube.mobile"
        private const val ACTIVITY = "com.nuvio.one.wear.MainActivity"
        internal const val PAIRING = "_adb-tls-pairing._tcp."
        internal const val CONNECT = "_adb-tls-connect._tcp."
        internal const val CODE_LENGTH = 6
        /** Wear OS 3. */
        private const val MIN_SDK = 30
        private const val SEARCH_MS = 45_000L
        private const val ANNOUNCED_MS = 9_000L
        private const val SCAN_MS = 60_000L
        private const val LINK_MS = 20_000L
        private const val DOWNLOAD_PART = 0.4f
        private const val SENT_PART = 0.9f
        /** Where Android takes the port of Wireless debugging from. */
        internal val PORTS = 30_000..61_000
        private val FILE = Regex("""Nuvio-One-Watch-(\d+(?:\.\d+)*)\.apk""")

        /** The newest watch app among the releases, which also hold the TV app's files. */
        internal fun newest(releases: String): Release? {
            val list = runCatching { JSONArray(releases) }.getOrNull() ?: return null
            return (0 until list.length()).asSequence().map { list.getJSONObject(it) }.filter { !it.optBoolean("draft") }
                .flatMap { r -> r.optJSONArray("assets")?.let { a -> (0 until a.length()).map(a::getJSONObject) }.orEmpty() }
                .mapNotNull { a -> FILE.matchEntire(a.optString("name"))?.let { Release(it.groupValues[1], a.optString("browser_download_url")) } }
                .filter { it.url.startsWith("https://") }
                .reduceOrNull { best, r -> if (isNewer(r.version, best.version)) r else best }
        }

        internal fun isNewer(version: String, than: String): Boolean {
            val a = version.split('.').map { it.toIntOrNull() ?: 0 }
            val b = than.split('.').map { it.toIntOrNull() ?: 0 }
            return (0 until maxOf(a.size, b.size)).firstNotNullOfOrNull { i -> (a.getOrElse(i) { 0 } compareTo b.getOrElse(i) { 0 }).takeIf { it != 0 } }?.let { it > 0 } ?: false
        }

        /** "192.168.1.42:37615", on a home network only. */
        internal fun parseAddress(text: String): Pair<String, Int>? {
            val m = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3}):(\d{1,5})""").matchEntire(text.trim()) ?: return null
            val n = m.groupValues.drop(1).map(String::toInt)
            if (n.take(4).any { it > 255 } || n[4] !in 1..65535) return null
            val home = n[0] == 10 || n[0] == 192 && n[1] == 168 || n[0] == 172 && n[1] in 16..31
            return if (home) n.take(4).joinToString(".") to n[4] else null
        }

        /** What announces itself as [type] on the home network. */
        @Suppress("DEPRECATION")
        internal fun services(context: Context, type: String): Flow<Service> = callbackFlow {
            val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
            if (nsd == null) { awaitClose(); return@callbackFlow }
            // Older Android looks up one at a time.
            val waiting = ArrayDeque<NsdServiceInfo>()
            var busy = false
            fun next() {
                val info = synchronized(waiting) { if (busy) return; waiting.removeFirstOrNull()?.also { busy = true } } ?: return
                val listener = object : NsdManager.ResolveListener {
                    fun done() { synchronized(waiting) { busy = false }; next() }
                    override fun onResolveFailed(info: NsdServiceInfo, error: Int) = done()
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        (info.host as? Inet4Address)?.hostAddress?.let { trySend(Service(info.serviceName, it, info.port)) }
                        done()
                    }
                }
                runCatching { nsd.resolveService(info, listener) }.onFailure { listener.done() }
            }
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(type: String) = Unit
                override fun onDiscoveryStopped(type: String) = Unit
                override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
                override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
                override fun onServiceLost(info: NsdServiceInfo) = Unit
                override fun onServiceFound(info: NsdServiceInfo) { synchronized(waiting) { waiting.addLast(info) }; next() }
            }
            val started = runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess
            awaitClose { if (started) runCatching { nsd.stopServiceDiscovery(listener) } }
        }
    }
}
