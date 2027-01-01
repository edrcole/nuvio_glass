package com.nuvio.tv.smallwindow

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.youtube.YtPlayable

/** What the small window plays. A new one each time it is opened. */
internal sealed class WindowPlay {
    /** The channel that is already playing. [channels] are the ones Up and Down go through, from [index]. */
    class Live(val channels: List<LiveChannel>, val index: Int, val reversed: Boolean) : WindowPlay()

    class Video(val video: YtPlayable, val positionMs: Long, val durationMs: Long, val channel: String?) : WindowPlay()
}

internal enum class WindowSize(val width: Int, val height: Int) { SMALL(400, 225), MEDIUM(512, 288), LARGE(640, 360) }

internal data class WindowCorner(val left: Boolean, val top: Boolean)

internal enum class WindowButton { PLAY, FULL, MOVE, CLOSE }

/** What the window on screen can be told to do. */
internal interface WindowActions {
    fun togglePause()
    /** 1 for the next channel, -1 for the one before. */
    fun step(direction: Int)
    fun fullScreen()
    fun close()
}

/**
 * The small window: a channel or a OneTube video that keeps playing in a corner while you use the
 * rest of the app. Main thread only.
 */
internal object SmallWindow {
    var play by mutableStateOf<WindowPlay?>(null)
        private set

    /** The remote controls the window, not the page. */
    var focused by mutableStateOf(false)
        private set
    var moving by mutableStateOf(false)
        private set
    var button by mutableStateOf(WindowButton.PLAY)
        private set

    /** On its way to full screen. */
    var growing by mutableStateOf(false)

    /** Where it was moved to; until then each page has its own place for it. */
    var corner by mutableStateOf<WindowCorner?>(null)
        private set
    var size by mutableStateOf(WindowSize.MEDIUM)
        private set

    /** Something else shows video in front of it for now (a trailer, a Short): it waits, paused. */
    var covers by mutableIntStateOf(0)

    /** Moves on with each press that goes to the page, so the window can step out of the way. */
    var pageKeys by mutableIntStateOf(0)
        private set

    /** The title of the video in the window while it plays. */
    @Volatile var playing: String? = null

    val open: Boolean get() = play != null

    /** Previews and trailers that start by themselves stay off while the window plays. */
    val quietsPreviews: Boolean get() = open && covers == 0

    var actions: WindowActions? = null
    private var prefs: android.content.SharedPreferences? = null

    fun load(context: Context) {
        if (prefs != null) return
        val saved = context.applicationContext.getSharedPreferences("small_window", Context.MODE_PRIVATE)
        prefs = saved
        size = WindowSize.entries.firstOrNull { it.name == saved.getString("size", null) } ?: WindowSize.MEDIUM
        corner = saved.getString("corner", null)?.takeIf { it.length == 2 }?.let { WindowCorner(it[0] == 'l', it[1] == 't') }
    }

    fun open(what: WindowPlay) {
        leave()
        growing = false
        play = what
    }

    /** The next video in the same window. */
    fun replace(what: WindowPlay) { if (play != null) play = what }

    /** Takes the window away. Stopping what it played is up to the caller. */
    fun end(only: WindowPlay? = play) {
        if (play !== only) return
        leave()
        growing = false
        play = null
    }

    fun focus() {
        if (!open || growing || covers > 0) return
        button = WindowButton.PLAY
        moving = false
        focused = true
    }

    fun leave() {
        focused = false
        moving = false
    }

    // ------------------------------------------------------------------ the remote

    /** Set by a full-screen player that can go into the window. */
    var shrink: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private var backDown: KeyEvent? = null
    private val timer = Runnable { heldBack() }

    /** Pressed here: their release (and repeats) stay here too, even if the window closed meanwhile. */
    private val held = HashSet<Int>()

    private fun holdAction(): (() -> Unit)? = when {
        open -> if (growing || covers > 0) null else ::focus
        else -> shrink
    }

    /**
     * Sees every remote key first. True: it was for the window. A short press of Back is handed on
     * through [pass] once it's let go, as holding it means something else here.
     */
    fun onKey(event: KeyEvent, pass: (KeyEvent) -> Unit): Boolean {
        val code = event.keyCode
        val down = event.action == KeyEvent.ACTION_DOWN
        val fresh = down && event.repeatCount == 0
        if (code in held) {
            if (!fresh) {
                if (event.action == KeyEvent.ACTION_UP) held -= code
                return true
            }
            held -= code
        }
        if (code == KeyEvent.KEYCODE_BACK) return onBack(event, down, fresh, pass)
        if (!focused) {
            if (open && event.action == KeyEvent.ACTION_UP) pageKeys++
            return false
        }
        if (!down || code !in KEYS) return false
        held += code
        press(code)
        return true
    }

    private fun onBack(event: KeyEvent, down: Boolean, fresh: Boolean, pass: (KeyEvent) -> Unit): Boolean {
        if (fresh) {
            if (focused) {
                held += KeyEvent.KEYCODE_BACK
                if (moving) moving = false else leave()
                return true
            }
            if (holdAction() == null) return false
            backDown = KeyEvent(event)
            main.removeCallbacks(timer)
            main.postDelayed(timer, HOLD_MS)
            return true
        }
        val first = backDown ?: return false
        val long = event.eventTime - first.eventTime >= HOLD_MS
        if (down) {
            if (long) heldBack()
            return true
        }
        if (long) {
            heldBack()
            held -= KeyEvent.KEYCODE_BACK
            return true
        }
        backDown = null
        main.removeCallbacks(timer)
        pass(first)
        pass(event)
        if (open) pageKeys++
        return true
    }

    private fun heldBack() {
        if (backDown == null) return
        backDown = null
        main.removeCallbacks(timer)
        held += KeyEvent.KEYCODE_BACK
        holdAction()?.invoke()
    }

    private fun press(code: Int) {
        val sideways = when (code) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> 0 }
        val upwards = when (code) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> 1
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> -1
            else -> 0
        }
        val ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        when {
            code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY || code == KeyEvent.KEYCODE_MEDIA_PAUSE -> actions?.togglePause()
            code == KeyEvent.KEYCODE_MEDIA_STOP -> actions?.close()
            moving && sideways != 0 -> move { it.copy(left = sideways < 0) }
            moving && upwards != 0 -> move { it.copy(top = upwards > 0) }
            moving && ok -> {
                size = WindowSize.entries[(size.ordinal + 1) % WindowSize.entries.size]
                prefs?.edit()?.putString("size", size.name)?.apply()
            }
            sideways != 0 -> button = WindowButton.entries[(button.ordinal + sideways).coerceIn(0, WindowButton.entries.lastIndex)]
            upwards != 0 -> actions?.step(upwards)
            ok -> when (button) {
                WindowButton.PLAY -> actions?.togglePause()
                WindowButton.FULL -> actions?.fullScreen()
                WindowButton.MOVE -> moving = true
                WindowButton.CLOSE -> actions?.close()
            }
        }
    }

    /** Where it is now, when it was never moved: each page has its own place. */
    var restingCorner = WindowCorner(left = false, top = false)

    private fun move(change: (WindowCorner) -> WindowCorner) {
        val to = change(corner ?: restingCorner)
        corner = to
        prefs?.edit()?.putString("corner", (if (to.left) "l" else "r") + (if (to.top) "t" else "b"))?.apply()
    }

    /** For tests: as if the app had just started. */
    internal fun reset() {
        end(); shrink = null; actions = null; covers = 0; held.clear(); backDown = null
        main.removeCallbacks(timer); corner = null; size = WindowSize.MEDIUM; prefs = null
        restingCorner = WindowCorner(left = false, top = false)
    }

    private const val HOLD_MS = 500L

    private val KEYS = setOf(
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP,
        KeyEvent.KEYCODE_MENU
    )
}

/** While [shrink] is given, holding Back in this full-screen player puts it in the small window. */
@Composable
internal fun HoldBackForSmallWindow(shrink: (() -> Unit)?) {
    val latest = rememberUpdatedState(shrink)
    val can = shrink != null
    DisposableEffect(can) {
        val action: () -> Unit = { latest.value?.invoke() }
        if (can) SmallWindow.shrink = action
        onDispose { if (SmallWindow.shrink === action) SmallWindow.shrink = null }
    }
}

/** Hides and pauses the small window while [on]: something in front plays video the user asked for. */
@Composable
internal fun CoverSmallWindow(on: Boolean) {
    DisposableEffect(on) {
        if (on) { SmallWindow.leave(); SmallWindow.covers++ }
        onDispose { if (on) SmallWindow.covers-- }
    }
}
