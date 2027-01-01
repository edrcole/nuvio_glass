package com.nuvio.one.wear.link

import android.os.SystemClock
import android.util.Base64
import android.util.LruCache
import com.nuvio.one.link.Art
import com.nuvio.one.link.Choice
import com.nuvio.one.link.Find
import com.nuvio.one.link.Found
import com.nuvio.one.link.Grant
import com.nuvio.one.link.Key
import com.nuvio.one.link.Msg
import com.nuvio.one.link.Notice
import com.nuvio.one.link.Picks
import com.nuvio.one.link.Picture
import com.nuvio.one.link.Play
import com.nuvio.one.link.Playing
import com.nuvio.one.link.State
import com.nuvio.one.link.Track
import com.nuvio.one.link.Volume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class Status { CONNECTING, ON, /** Let go of on the watch, until it is asked to connect again. */ LET_GO, NO_TV, PHONE_AWAY, TV_OFF, REFUSED }

data class Now(
    val status: Status = Status.CONNECTING, val via: Via? = null, val tv: State? = null,
    /** elapsedRealtime when [tv] arrived, to keep the position moving between messages. */
    val at: Long = 0,
    val picks: Picks = Picks(), val found: Found? = null
)

/** Where the position is right now. */
fun Playing.positionAt(sent: Long, now: Long): Long {
    val p = if (paused || loading) pos else pos + ((now - sent).coerceAtLeast(0) * speed).toLong()
    return if (length > 0) p.coerceIn(0, length) else p.coerceAtLeast(0)
}

/** The one connection to the TV: the phone when it is near, Wi-Fi when it isn't. */
class TvLink(
    private val scope: CoroutineScope, private val store: Keeper, private val phone: Transport, private val wifi: Transport,
    private val clock: () -> Long = SystemClock::elapsedRealtime, private val changed: () -> Unit = {},
    /** Games, which come this way when the phone isn't near. */ private val sports: () -> SportsHub? = { null }, keep: java.io.File? = null
) {
    /** The part of [Store] this needs, so it can be tested without a watch. */
    interface Keeper { var tv: PairedTv?; var last: State?
        /** False once a TV was picked on the watch itself: the phone may be connected to another one. */ var phoneFirst: Boolean
        /** True after Disconnect or Remove: nothing connects by itself. */ var letGo: Boolean }

    private val _now = MutableStateFlow(Now(tv = store.last, at = clock()))
    val now: StateFlow<Now> = _now
    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val notices: SharedFlow<String> = _notices

    private var users = 0
    private var job: Job? = null
    @Volatile private var line: Transport? = null
    private var pause: CompletableWait = CompletableWait()

    /** Connected only while a screen, or a press on the tile, needs it. Call on the main thread. */
    fun hold() { if (users++ == 0) { job?.cancel(); job = scope.launch { keep() } } }
    fun release() { if (--users == 0) { job?.cancel(); job = null; line = null; _now.update { it.copy(status = Status.CONNECTING, via = null) } } }
    /** Another TV was picked: let go of the one that is connected. */
    fun restart() { job?.cancel(); line = null; _now.update { Now() }; if (users > 0) job = scope.launch { keep() } }
    /** Stays away from the TV until [connect]. The TV itself is kept. */
    fun letGo() { store.letGo = true; val tv = _now.value.tv?.copy(play = null); restart(); _now.update { Now(Status.LET_GO, tv = tv) }; store.last = tv; changed() }
    /** Forgets the TV as well, and doesn't take it back from the phone by itself. */
    fun remove() { store.letGo = true; store.tv = null; store.phoneFirst = true; store.last = null; restart(); _now.update { Now(Status.LET_GO) }; changed() }
    fun connect() { store.letGo = false; val tv = _now.value.tv; restart(); _now.update { it.copy(tv = tv, at = clock()) } }
    /** Try again now instead of after the wait. */
    fun retry() { if (store.letGo) return connect(); _now.update { it.copy(status = Status.CONNECTING) }; pause.wake() }

    private suspend fun keep() {
        if (store.letGo) { _now.update { it.copy(status = Status.LET_GO, via = null) }; return }
        var wait = FIRST_WAIT
        while (true) {
            var worked = false
            fun go(t: Transport): suspend () -> End = { t.run({ line = t; worked = true; _now.update { it.copy(status = Status.ON, via = t.via) } }, ::take) }
            var viaPhone = End.NO_PHONE; var viaWifi = End.TV_OFF; var lost: Transport? = null
            for (t in if (store.phoneFirst || store.tv == null) listOf(phone, wifi) else listOf(wifi, phone)) {
                if (t === wifi && store.tv == null) continue
                val end = go(t)(); line = null
                if (end == End.LOST) { lost = t; break }
                if (t === wifi) viaWifi = end else viaPhone = end
            }
            if (worked || lost != null) { wait = FIRST_WAIT; _now.update { it.copy(status = Status.CONNECTING, via = null) } }
            if (lost != null) { if (lost === wifi) delay(300); continue }
            _now.update { it.copy(status = reason(viaPhone, viaWifi, store.tv != null, store.last != null), via = null) }
            pause = CompletableWait(); pause.sleep(wait); wait = (wait * 2).coerceAtMost(LAST_WAIT)
        }
    }

    private fun take(m: Msg) {
        when (m) {
            is State -> { _now.update { it.copy(tv = m, at = clock()) }; remember(m) }
            is Picks -> _now.update { it.copy(picks = m) }
            is Found -> _now.update { it.copy(found = m) }
            is Picture -> pictures.got(m)
            is Notice -> _notices.tryEmit(m.text)
            is Grant -> news(m)
            else -> sports()?.take(m)
        }
    }

    /** Also from [PhoneNews], with the app closed. */
    fun news(m: Msg) {
        if (store.letGo) return
        if (m is Grant && m.key.isNotBlank() && m.address.isNotBlank() && (store.phoneFirst || store.tv?.id == m.tvId)) store.tv = PairedTv(m.tvId, m.name, m.address, m.key)
        if (m is State) { _now.update { it.copy(tv = m, at = clock()) }; remember(m) }
    }
    private fun remember(s: State) {
        // Lists of tracks aren't needed later, and the position alone isn't worth waking the tile for.
        val short = s.copy(play = s.play?.copy(audio = emptyList(), subtitles = emptyList(), pos = 0))
        val old = store.last?.let { it.copy(play = it.play?.copy(pos = 0)) }
        if (old != short) { store.last = short; changed() }
    }

    fun send(m: Msg): Boolean { val l = line ?: return false; l.send(m); sent?.invoke(m); return true }
    /** For tests: everything that was sent. */
    internal var sent: ((Msg) -> Unit)? = null

    /** Shows the change at once; the TV's own answer replaces it. */
    private fun guess(m: Msg, f: (State) -> State) { if (send(m)) _now.update { n -> n.tv?.let { n.copy(tv = f(it), at = clock()) } ?: n } }
    private fun State.played(at: Long, f: (Playing) -> Playing) = copy(play = play?.let { f(it.copy(pos = it.positionAt(at, clock()))) })

    fun key(k: String, hold: Boolean = false) = when (k) {
        "pp" -> { val at = _now.value.at; guess(Key(k, hold)) { s -> s.played(at) { it.copy(paused = !it.paused) } } }
        "rew", "ff" -> { val at = _now.value.at; val d = if (k == "ff") 10_000 else -10_000
            guess(Key(k, hold)) { s -> s.played(at) { if (it.kind == "live") it else it.copy(pos = (it.pos + d).coerceIn(0, it.length.coerceAtLeast(0))) } } }
        else -> { send(Key(k, hold)); Unit }
    }
    fun volume(step: Int) { val at = _now.value.at; guess(Volume(step = step)) { s -> s.played(at) { it }.copy(sound = s.sound.copy(level = (s.sound.level + step * stepOf(s)).coerceIn(0, s.sound.max), muted = false)) } }
    fun mute() { val at = _now.value.at; guess(Volume(mute = true)) { s -> s.played(at) { it }.copy(sound = s.sound.copy(muted = !s.sound.muted)) } }
    fun full() { val at = _now.value.at; guess(Volume(full = true)) { s -> s.played(at) { it }.copy(sound = s.sound.copy(level = s.sound.max, muted = false)) } }
    private fun stepOf(s: State) = (s.sound.max / 30).coerceAtLeast(1)
    fun play(id: String) = send(Play(id))
    fun find(q: String) { _now.update { it.copy(found = null) }; send(Find(q)) }
    fun clearFound() = _now.update { it.copy(found = null) }
    fun track(kind: String, c: Choice) {
        val at = _now.value.at
        guess(Track(kind, c.id)) { s -> s.played(at) { p -> val pick = { l: List<Choice> -> l.map { it.copy(on = it.id == c.id) } }; if (kind == "audio") p.copy(audio = pick(p.audio)) else p.copy(subtitles = pick(p.subtitles)) } }
    }

    val pictures = Pictures(keep) { id, px -> if (id.startsWith("crest:")) sports()?.crest(id, px) == true else send(Art(id, px)) }

    /** For the tile: connects if needed, sends one press, and waits for the TV's answer. */
    suspend fun once(m: Msg): Boolean {
        hold()
        try {
            return withTimeoutOrNull(6_000) {
                now.first { it.status != Status.CONNECTING }
                if (now.value.status != Status.ON) return@withTimeoutOrNull false
                val before = now.value.at
                if (m is Key) key(m.k, m.hold) else send(m)
                val mine = now.value.at
                withTimeoutOrNull(1_500) { now.first { it.at != mine && it.at != before } }
                true
            } ?: false
        } finally { release() }
    }

    companion object {
        const val FIRST_WAIT = 2_000L; const val LAST_WAIT = 20_000L
        /** What to say when neither way worked. */
        fun reason(phone: End, wifi: End, paired: Boolean, seen: Boolean): Status = when {
            paired && wifi == End.REFUSED -> Status.REFUSED
            phone == End.TV_OFF -> Status.TV_OFF
            paired -> Status.TV_OFF
            phone == End.NOT_SET_UP || !seen -> Status.NO_TV
            else -> Status.PHONE_AWAY
        }
    }
}

/** A sleep that can be cut short. */
class CompletableWait { private val c = kotlinx.coroutines.CompletableDeferred<Unit>(); suspend fun sleep(ms: Long) { withTimeoutOrNull(ms) { c.await() } }; fun wake() { c.complete(Unit) } }

/** Pictures come from the TV by id, so the watch never needs the internet or an address. */
/** Team crests are kept in [keep] for the tile and the watch face. */
class Pictures(private val keep: java.io.File? = null, private val ask: (String, Int) -> Boolean) {
    private val kept = object : LruCache<String, ByteArray>(3 * 1024 * 1024) { override fun sizeOf(key: String, value: ByteArray) = value.size.coerceAtLeast(64) }
    private val asked = mutableMapOf<String, Long>()
    private val _news = MutableStateFlow(0)
    /** Changes whenever a picture arrives. */
    val news: StateFlow<Int> = _news
    private fun key(id: String, px: Int) = "$px $id"

    private fun saved(id: String) = keep?.takeIf { id.startsWith("crest:") }?.resolve(id.filter { it.isLetterOrDigit() } + id.hashCode().toUInt().toString(16))
    /** What is on the watch already. Asks for nothing. */
    fun here(id: String, px: Int): ByteArray? {
        val k = key(id, px); kept.get(k)?.let { return it }
        return saved(id)?.let { f -> runCatching { f.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() }?.also { kept.put(k, it) } }
    }
    /** Null while it is on its way; empty when the TV has none. */
    fun get(id: String, px: Int): ByteArray? {
        here(id, px)?.let { return it }
        val k = key(id, px)
        val t = System.nanoTime() / 1_000_000
        synchronized(asked) { if (asked[k]?.let { t - it < 8_000 } == true) return null; if (ask(id, px)) asked[k] = t }
        return null
    }
    fun got(p: Picture) {
        val k = key(p.id, p.px)
        val bytes = runCatching { Base64.decode(p.jpeg, Base64.DEFAULT) }.getOrDefault(ByteArray(0))
        kept.put(k, bytes)
        if (bytes.isNotEmpty()) saved(p.id)?.let { f -> runCatching { f.parentFile?.mkdirs(); f.writeBytes(bytes); f.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(120)?.forEach { it.delete() } } }
        synchronized(asked) { asked.remove(k) }
        _news.update { it + 1 }
    }
}
