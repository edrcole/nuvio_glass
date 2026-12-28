package com.nuvio.tv.music

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.nuvio.tv.core.audio.EqualizerOwner
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.util.readAppLogoBytes
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.UUID

internal data class MusicEqPhoneState(val url: String? = null, val connected: Boolean = false, val error: String? = null)

/**
 * The equalizer on a phone: a page on the local network that shows and changes the same settings as
 * the TV. It only runs while the equalizer page is open on the TV, and only the address in the QR
 * code opens it.
 */
internal object MusicEqualizerPhone {
    private const val IDLE_MS = 30 * 60 * 1000L
    private const val MAX_BODY_BYTES = 8 * 1024L

    private val _state = MutableStateFlow(MusicEqPhoneState())
    val state: StateFlow<MusicEqPhoneState> = _state.asStateFlow()

    private var server: PageServer? = null
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val timeout = Runnable { stop() }

    @Synchronized
    fun start(context: Context, equalizer: EqualizerEngine) {
        if (server != null) return
        val app = context.applicationContext
        val token = UUID.randomUUID().toString().replace("-", "").take(16)
        val candidate = PageServer(app, token, equalizer)
        runCatching {
            val ip = DeviceIpAddress.get(app)
            if (ip.isNullOrBlank()) {
                _state.value = MusicEqPhoneState(error = "Connect the TV to Wi-Fi or Ethernet first.")
                return
            }
            candidate.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
            server = candidate
            _state.value = MusicEqPhoneState(url = "http://$ip:${candidate.listeningPort}/eq/$token/")
            stayAwake()
        }.onFailure {
            runCatching { candidate.stop() }
            _state.value = MusicEqPhoneState(error = "The phone page couldn't start. Try again.")
        }
    }

    @Synchronized
    fun stop() {
        handler.removeCallbacks(timeout)
        server?.let { running -> runCatching { running.stop() } }
        server = null
        _state.value = MusicEqPhoneState()
    }

    private fun stayAwake() {
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, IDLE_MS)
    }

    @Synchronized
    private fun seen(from: PageServer) {
        if (from !== server) return
        stayAwake()
        if (!_state.value.connected) _state.value = _state.value.copy(connected = true)
    }

    /** Does what the phone asked and returns what to tell it. Unknown or odd requests change nothing. */
    internal fun handle(context: Context, equalizer: EqualizerEngine, request: JSONObject): JSONObject {
        val settings = equalizer.settings
        val answer = JSONObject()
        val id = request.optString("id")
        when (request.optString("op")) {
            "enabled" -> settings.setEnabled(request.optBoolean("on"))
            "setup" -> MusicEqSetup.choices.firstOrNull { it.name == id }?.let(settings::chooseSetup)
            "startAgain" -> settings.startAgain()
            "band" -> if (request.has("db")) settings.setBand(request.optInt("index", -1), request.optInt("db"))
            "trim" -> request.optString("value").let { value ->
                if (value == "auto") settings.setTrim(null)
                else value.toIntOrNull()?.let { settings.setTrim(it) }
            }
            "preset" -> MusicEqPreset.of(settings.owner).firstOrNull { it.name == id }?.let(settings::usePreset)
            "original" -> equalizer.compareWithOriginal(request.optBoolean("on"))
            "earStart" -> equalizer.startTuning()
            "listen" -> MusicEqListening.entries.firstOrNull { it.name == request.optString("to") }?.let(equalizer::listenTo)
            "choose" -> MusicEarChoice.entries.firstOrNull { it.name == request.optString("pick") }?.let(equalizer::choose)
            "earBack" -> equalizer.previousRound()
            "earEnd" -> equalizer.finishTuning(keep = request.optBoolean("keep"))
            "save" -> settings.save(request.optString("name"))
            "useSaved" -> settings.useSaved(id)
            "deleteSaved" -> settings.deleteSaved(id)
            "removeModel" -> settings.setCorrection(null)
            "search" -> {
                val found = runBlocking { MusicEqCatalog.search(context, request.optString("q").take(80)) }
                answer.put("missing", found.headphonesMissing)
                answer.put("models", JSONArray().also { list ->
                    found.models.forEach { list.put(JSONObject().put("key", it.key).put("name", it.name).put("detail", it.detail)) }
                })
                return answer
            }
            "model" -> {
                val correction = runBlocking {
                    MusicEqCatalog.find(request.optString("key"))?.let { MusicEqCatalog.correction(it).getOrNull() }
                }
                if (correction != null) settings.setCorrection(correction)
                else answer.put("error", "The correction couldn't be downloaded. Try again, or pick another result.")
            }
        }
        return answer.put("state", describe(equalizer))
    }

    /** Everything the page shows. */
    internal fun describe(equalizer: EqualizerEngine): JSONObject {
        val state = equalizer.settings.state.value
        val listening = equalizer.listening.value
        val tuning = equalizer.tuning.value
        val owner = equalizer.settings.owner
        val sound = state.sound
        fun <T> list(items: Iterable<T>, item: (T) -> Any) = JSONArray().also { all -> items.forEach { all.put(item(it)) } }
        fun choice(id: String, label: String, on: Boolean) = JSONObject().put("id", id).put("label", label).put("on", on)
        val playing = equalizer.playingNow()?.takeIf { it.isPlaying }?.title
        return JSONObject()
            .put("video", owner == EqualizerOwner.PLAYBACK)
            .put("enabled", state.enabled)
            .put("playing", playing.orEmpty())
            .put("listening", listening.name)
            .put("setups", list(MusicEqSetup.choices) { choice(it.name, it.label, it == state.setup) })
            .put("bands", list(MusicEqBands.frequenciesHz.indices) { index ->
                JSONObject()
                    .put("hz", MusicEqBands.frequenciesHz[index])
                    .put("label", MusicEqBands.label(index))
                    .put("meaning", MusicEqBands.meaning(index))
                    .put("db", sound.bands[index])
            })
            .put("curve", list(sound.response.line(61)) { Math.round(it * 100) / 100.0 })
            .put("trim", sound.trimDb?.toString() ?: "auto")
            .put("trims", list(MusicEqTrims) { JSONObject().put("value", it?.toString() ?: "auto").put("label", trimLabel(it, null)) })
            .put("presets", list(MusicEqPreset.of(owner)) { choice(it.name, it.label, it.bands == sound.bands) })
            .put("saved", list(state.saved) {
                JSONObject().put("id", it.id).put("name", it.name).put("on", it.sound.sameSoundAs(sound))
            })
            .also { json ->
                sound.correction?.let { json.put("model", JSONObject().put("name", it.name).put("detail", it.detail)) }
                tuning?.let { ear ->
                    val round = ear.round
                    json.put("ear", JSONObject().put("finished", round == null).also {
                        if (round != null) it.put("number", round.number).put("total", round.total).put("topic", round.topic)
                    })
                }
            }
    }

    private class PageServer(private val app: Context, private val token: String, private val equalizer: EqualizerEngine) : NanoHTTPD(0) {
        override fun serve(session: IHTTPSession): Response {
            val prefix = "/eq/$token/"
            if (!session.uri.startsWith(prefix)) return text(Response.Status.FORBIDDEN, "This link is no longer valid. Show the code on the TV again.")
            seen(this)
            return runCatching {
                when (session.uri.removePrefix(prefix)) {
                    "" -> page(app.assets.open("equalizer/phone.html").use { it.readBytes() }, "text/html; charset=utf-8")
                    "logo.png" -> app.readAppLogoBytes()?.let { page(it, "image/png") } ?: text(Response.Status.NOT_FOUND, "")
                    "api" -> if (session.method == Method.POST) {
                        val length = session.headers["content-length"]?.toLongOrNull() ?: 0L
                        if (length > MAX_BODY_BYTES) return text(Response.Status.BAD_REQUEST, "Too long.")
                        val files = HashMap<String, String>()
                        session.parseBody(files)
                        json(handle(app, equalizer, JSONObject(files["postData"].orEmpty())))
                    } else {
                        json(handle(app, equalizer, JSONObject()))
                    }
                    else -> text(Response.Status.NOT_FOUND, "Not found.")
                }
            }.getOrElse { text(Response.Status.INTERNAL_ERROR, "That didn't work.") }
        }

        private fun json(body: JSONObject) = page(body.toString().toByteArray(), "application/json; charset=utf-8")

        private fun page(bytes: ByteArray, type: String): Response =
            newFixedLengthResponse(Response.Status.OK, type, ByteArrayInputStream(bytes), bytes.size.toLong()).guarded()

        private fun text(status: Response.IStatus, body: String): Response =
            newFixedLengthResponse(status, "text/plain; charset=utf-8", body).guarded()

        private fun Response.guarded() = apply {
            addHeader("Cache-Control", "no-store")
            addHeader("X-Content-Type-Options", "nosniff")
            addHeader("Referrer-Policy", "no-referrer")
        }
    }
}

/** The volume trims on offer; null is automatic. */
internal val MusicEqTrims: List<Int?> = listOf(null, 0, -3, -6, -9, -12)

/** [automaticDb] adds what automatic comes to at the moment. */
internal fun trimLabel(trimDb: Int?, automaticDb: Double?): String = when {
    trimDb == null && automaticDb != null && automaticDb <= -0.5 -> "Automatic (${Math.round(automaticDb)} dB)"
    trimDb == null -> "Automatic"
    trimDb == 0 -> "None"
    else -> "$trimDb dB"
}

/** Whether both sound alike, whatever they are called. */
internal fun MusicEqSound.sameSoundAs(other: MusicEqSound): Boolean =
    bands == other.bands && trimDb == other.trimDb && correction == other.correction
