package com.nuvio.tv.launcher

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import com.nuvio.tv.R
import com.nuvio.tv.core.AppForeground

/**
 * Home on a Fire TV. Its Home button never reaches an app and always opens the TV's own Home first. Some Fire TVs tell
 * apps that it was pressed, others refuse to (Fire OS 7.7), and then the TV's Home showing up is the only sign. From
 * then on the screen is covered until this app is in front, and an alarm opens it: the TV holds back anything else an
 * app opens for 5 seconds after Home.
 */
internal class FireHome(
    private val handler: Handler, private val doors: Doors, private val clock: () -> Long = SystemClock::uptimeMillis,
    /** How long the cover stays once the app is there. */ private val drawnMs: Long = DRAWN_MS
) {
    /** What it does to the TV, apart so the order of things can be tested. */
    interface Doors {
        /** One of the app's own pages has the screen. */ val inFront: Boolean
        /** Counts up each time one of them gets it. */ val arrivals: Int
        /** When the app last lost the screen. */ val leftAt: Long
        /** When the TV's settings were opened from inside the app. */ val settingsAskedAt: Long
        /** False while the app was opened too often in a row. */ fun allow(): Boolean
        fun cover()
        fun uncover()
        fun open()
        fun forget()
    }

    var covered = false
        private set
    private var since = 0L
    private var seen = 0
    private var arrivedAt = 0L
    private var openedAgain = false
    private var settingsUntil = Long.MIN_VALUE
    private var pressedAt = NEVER
    /** This TV does tell about presses, so its Home without one means something else. */
    private var tells = false
    private var panelAt = NEVER
    /** The TV's Home is up for its Settings, which are a part of it on newer Fire TVs. It stays until Home is pressed or the app is back. */
    private var leftAlone = false
    private var leftWith = 0

    private val open = Runnable { seen = doors.arrivals; doors.open(); handler.post(watch) }
    /** The TV's own Settings opens its Home first. Only a Home that stays is one to replace. */
    private val replace = Runnable { if (!doors.inFront) start() }
    private val watch: Runnable = object : Runnable {
        override fun run() {
            val now = clock()
            if (doors.arrivals != seen && arrivedAt == 0L) arrivedAt = now
            when {
                now - since > LONGEST_MS -> stop()
                // A moment longer, so that its page is drawn by then.
                arrivedAt != 0L && doors.inFront && now - arrivedAt >= drawnMs -> stop()
                // The TV's Home came on top after all.
                arrivedAt != 0L && !doors.inFront && !openedAgain && now - arrivedAt > ON_TOP_MS -> { openedAgain = true; arrivedAt = 0L; open.run() }
                else -> handler.postDelayed(this, LOOK_MS)
            }
        }
    }

    /** Only what happened and when, to find out why Home did something else. */
    private fun note(what: String) { android.util.Log.i("NuvioHome", "$what covered=$covered inFront=${doors.inFront} after=${clock() - pressedAt}ms") }

    /** The TV said that Home was pressed. */
    fun pressed() {
        note("pressed")
        tells = true
        handler.removeCallbacks(replace)
        pressedAt = clock()
        panelAt = NEVER
        leftAlone = false
        start()
    }

    /** The TV's own Home is on screen: without a press seen, or later than this app on a slow TV. */
    fun homeShown() {
        note("tv home shown")
        if (covered || doors.inFront) return
        if (leftAlone && doors.arrivals == leftWith) return
        leftAlone = forSettings()
        leftWith = doors.arrivals
        if (leftAlone) {
            panelAt = NEVER
            handler.removeCallbacks(replace)
            return
        }
        if (clock() < settingsUntil) return
        handler.removeCallbacks(replace)
        // Covered at once, but opened only when no Settings follow.
        if (tells) handler.postDelayed(replace, SETTLE_MS) else start(SETTLE_MS)
    }

    /** Nobody pressed Home, and it came from this app or from the panel that holding Home opens: somebody went to Settings. */
    private fun forSettings(): Boolean {
        val now = clock()
        return now - doors.settingsAskedAt < SOON_MS || now - panelAt < PANEL_MS ||
            tells && now - pressedAt > SOON_MS && now - doors.leftAt < SOON_MS
    }

    /** [panel]: the one with shortcuts, which holding Home opens over any app. */
    fun settingsShown(panel: Boolean = false) {
        if (panel) panelAt = clock()
        settingsUntil = clock() + SETTINGS_MS
        handler.removeCallbacks(replace)
        if (covered) stop()
    }

    private fun start(wait: Long = AFTER_HOME_MS) {
        if (covered) return
        if (!doors.allow()) return note("held back, opened too often")
        covered = true
        since = clock()
        arrivedAt = 0L
        openedAgain = false
        doors.cover()
        // The TV starts its own Home right after telling; this app has to be the later one.
        handler.postDelayed(open, wait)
    }

    fun stop() {
        listOf(open, replace, watch).forEach(handler::removeCallbacks)
        if (!covered) return
        note("done, arrived=${arrivedAt != 0L} again=$openedAgain")
        covered = false
        doors.forget()
        doors.uncover()
    }

    companion object {
        /** Sent by the TV's own Home on some Fire TVs, where the other sign is kept from apps. */
        private const val TOLD_BY_HOME = "com.amazon.tv.launcher.HOME_PRESSED"

        /** Both ways a Fire TV may say that Home was pressed. */
        @Suppress("DEPRECATION")
        fun signs() = IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS).apply { addAction(TOLD_BY_HOME) }
        fun isPress(intent: Intent) = intent.action == TOLD_BY_HOME || intent.getStringExtra("reason") == "homekey"

        const val SETTINGS = "com.amazon.tv.settings.v2"
        /** Its panel with shortcuts, one of them to all settings. */
        const val PANEL = "com.amazon.tv.settings.v2.hud.HudActivity"
        private const val NEVER = -1_000_000L
        const val SOON_MS = 5_000L
        const val PANEL_MS = 30_000L
        const val AFTER_HOME_MS = 150L
        const val SETTLE_MS = 700L
        const val SETTINGS_MS = 3_000L
        const val LOOK_MS = 50L
        const val DRAWN_MS = 200L
        /** Other TVs fade from one app to the next, with their own Home still visible until that ends. */
        const val FADED_MS = 600L
        const val ON_TOP_MS = 2_500L
        /** Longer than the TV's hold and a slow start together. The cover never stays past it. */
        const val LONGEST_MS = 9_000L
    }
}

internal class FireHomeDoors(
    private val service: Context, private val layer: Int = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    /** A Fire TV holds back everything else after Home. Other TVs let an app that may display over others open at once. */
    private val byAlarm: Boolean = true, private val mayOpen: () -> Boolean
) : FireHome.Doors {
    private var view: View? = null
    private val windows get() = service.getSystemService(WindowManager::class.java)
    private val alarms get() = service.getSystemService(AlarmManager::class.java)
    private var waiting: PendingIntent? = null

    override val inFront get() = AppForeground.isResumed
    override val arrivals get() = AppForeground.arrivals
    override val leftAt get() = AppForeground.leftAt
    override val settingsAskedAt get() = HomeButton.settingsAskedAt
    override fun allow() = mayOpen()

    override fun cover() {
        val page = FrameLayout(service).apply {
            setBackgroundColor(Color.BLACK)
            val side = (96 * resources.displayMetrics.density).toInt()
            addView(ImageView(context).apply { setImageResource(R.drawable.app_logo_mark) }, FrameLayout.LayoutParams(side, side, Gravity.CENTER))
        }
        val how = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, layer,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE
        )
        if (runCatching { windows.addView(page, how) }.isSuccess) view = page
    }

    override fun uncover() {
        view?.let { runCatching { windows.removeView(it) } }
        view = null
    }

    override fun open() {
        if (!byAlarm) { HomeButton.open(service); return }
        val intent = HomeButton.openIntent(service) ?: return
        val set = runCatching {
            val alarms = checkNotNull(alarms)
            val opens = PendingIntent.getActivity(service, REQUEST, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            waiting = opens
            val now = SystemClock.elapsedRealtime()
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) alarms.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, now, opens)
            else alarms.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, now, opens)
        }.isSuccess
        if (!set) HomeButton.open(service)
    }

    override fun forget() {
        waiting?.let { runCatching { alarms?.cancel(it) } }
        waiting = null
    }

    companion object {
        private const val REQUEST = 7312

        /** Where the cover goes without the accessibility service. */
        @Suppress("DEPRECATION")
        val overApps: Int
            get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
    }
}
