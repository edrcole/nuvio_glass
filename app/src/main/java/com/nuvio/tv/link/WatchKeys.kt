package com.nuvio.tv.link

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import kotlinx.coroutines.delay

/** Presses from the watch, taking the path a press on the TV's own remote takes. */
internal object WatchKeys {
    fun codeOf(k: String): Int? = when (k) {
        "up" -> KeyEvent.KEYCODE_DPAD_UP
        "down" -> KeyEvent.KEYCODE_DPAD_DOWN
        "left" -> KeyEvent.KEYCODE_DPAD_LEFT
        "right" -> KeyEvent.KEYCODE_DPAD_RIGHT
        "ok" -> KeyEvent.KEYCODE_DPAD_CENTER
        "back" -> KeyEvent.KEYCODE_BACK
        "pp" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        "rew" -> KeyEvent.KEYCODE_MEDIA_REWIND
        "ff" -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
        "guide" -> KeyEvent.KEYCODE_GUIDE
        else -> null
    }

    /** Whether something on screen took it. Main thread. */
    suspend fun press(activity: Activity, code: Int, hold: Boolean): Boolean {
        val at = SystemClock.uptimeMillis()
        fun send(action: Int, repeat: Int = 0) = dispatch(
            activity,
            KeyEvent(
                at, SystemClock.uptimeMillis(), action, code, repeat, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                if (repeat == 1) KeyEvent.FLAG_LONG_PRESS else 0, InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD
            )
        )
        var used = send(KeyEvent.ACTION_DOWN)
        try {
            if (hold) {
                delay(450)
                // As a held button on a real remote: it repeats until it is let go.
                for (i in 1..12) {
                    used = send(KeyEvent.ACTION_DOWN, i) || used
                    delay(50)
                }
            }
        } finally {
            used = send(KeyEvent.ACTION_UP) || used
        }
        return used
    }

    /** To the window in front: a pop-up has one of its own, which the page behind it never hears about. */
    private fun dispatch(activity: Activity, event: KeyEvent): Boolean {
        val page = activity.window.decorView
        val front = front(activity)
        return if (front === page) activity.dispatchKeyEvent(event) else front.dispatchKeyEvent(event)
    }

    fun front(activity: Activity): View = windows().lastOrNull { it.hasWindowFocus() && it.isShown } ?: activity.window.decorView

    private fun windows(): List<View> = runCatching {
        if (Build.VERSION.SDK_INT >= 29) return@runCatching android.view.inspector.WindowInspector.getGlobalWindowViews()
        val type = Class.forName("android.view.WindowManagerGlobal")
        val all = type.getMethod("getInstance").invoke(null)
        val names = type.getMethod("getViewRootNames").invoke(all) as Array<*>
        val get = type.getMethod("getRootView", String::class.java)
        names.mapNotNull { get.invoke(all, it) as? View }
    }.getOrDefault(emptyList())
}
