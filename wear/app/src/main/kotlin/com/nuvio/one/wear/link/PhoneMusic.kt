package com.nuvio.one.wear.link

import android.os.SystemClock
import com.nuvio.one.link.Art
import com.nuvio.one.link.Close
import com.nuvio.one.link.Do
import com.nuvio.one.link.Key
import com.nuvio.one.link.LINK_VERSION
import com.nuvio.one.link.Msg
import com.nuvio.one.link.Open
import com.nuvio.one.link.Picture
import com.nuvio.one.link.Ping
import com.nuvio.one.link.Song
import com.nuvio.one.link.State
import com.nuvio.one.link.Volume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The music the phone itself plays. It uses the same messages as a TV, on a path of its own. */
const val MUSIC_PATH = "/nuvio/music"
/** Pictures with this in front of their id come from the phone. */
const val PHONE_ART = "phone:"

/** What plays on the phone. [at]: elapsedRealtime when it arrived. */
data class OnPhone(val state: State, val at: Long)

class PhoneMusic(private val scope: CoroutineScope, private val phone: suspend (Msg) -> Boolean, private val clock: () -> Long = SystemClock::elapsedRealtime,
                 /** Everything the phone says about what it plays, and null when it is gone. */
                 private val told: (State?) -> Unit = {}) {
    private val _now = MutableStateFlow<OnPhone?>(null)
    /** Null while nothing is loaded in Music on the phone, or the phone is away. */
    val now: StateFlow<OnPhone?> = _now
    val pictures = Pictures { id, px -> scope.launch { phone(Art(id, px)) }; true }
    private var users = 0
    private var job: Job? = null
    private var heard = 0L
    private var calm = false

    /** The phone tells what changes for as long as it keeps hearing from the watch. */
    fun hold() {
        if (users++ == 0) ask()
    }
    /** While the screen is dimmed. The phone still tells when the song changes, so there is little to ask. */
    fun calm(on: Boolean) { if (calm != on) { calm = on; if (users > 0) ask() } }
    private fun ask() {
        job?.cancel()
        heard = clock()
        job = scope.launch {
            while (isActive) {
                // Asleep, the watch hears nothing for long stretches without the phone being gone.
                if (!phone(if (_now.value == null) Open(LINK_VERSION) else Ping) || !calm && clock() - heard > LOST_MS) if (_now.value != null) { _now.value = null; told(null) }
                delay(if (calm) CALM_MS else if (_now.value == null) 5_000 else ASK_MS)
            }
        }
    }
    fun release() { if (--users == 0) { job?.cancel(); job = null; scope.launch { phone(Close) } } }

    fun take(m: Msg) {
        heard = clock()
        when (m) {
            is State -> { _now.value = m.takeIf { it.play != null }?.let { OnPhone(it, clock()) }; told(m) }
            is Picture -> pictures.got(m)
            else -> Unit
        }
    }

    /** Shown at once; what the phone says next is what counts. */
    private fun guess(m: Msg, f: (State) -> State) {
        _now.value?.let { n -> val t = clock(); _now.value = OnPhone(f(n.state.copy(play = n.state.play?.let { it.copy(pos = it.positionAt(n.at, t)) })), t) }
        scope.launch { phone(m) }
    }
    fun playPause() = guess(Key("pp")) { s -> s.copy(play = s.play?.let { it.copy(paused = !it.paused) }) }
    fun skip(step: Int) { scope.launch { phone(Song(step)) } }
    fun shuffle() = guess(Do("", "shuffle")) { s -> s.copy(play = s.play?.let { it.copy(shuffle = !it.shuffle) }) }
    /** Only the phone can open this app while it is closed. */
    fun openHere() { scope.launch { phone(Do("", "open")) } }
    fun volume(step: Int) = guess(Volume(step = step)) { s -> s.copy(sound = s.sound.copy(level = (s.sound.level + step).coerceIn(0, s.sound.max), muted = false)) }

    companion object { const val ASK_MS = 15_000L; const val CALM_MS = 120_000L; private const val LOST_MS = 40_000L }
}
