package com.nuvio.tv.launcher

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.nuvio.tv.core.AppForeground

/**
 * Opens the app when Home is pressed, for TVs that don't let another app be their Home screen.
 * It sees the remote's Home button and when the TV's own Home opens. It can't read any screen: that
 * ability isn't asked for in its setup file.
 */
class HomeButtonService : AccessibilityService() {
    private val guard = RedirectGuard()
    private var homeScreens = emptyMap<String, Set<String>>()
    private var fire: FireHome? = null

    /** The TV closes open panels when Home is pressed, and says why. */
    private val homePressed = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (FireHome.isPress(intent) && LauncherSettings.state.value.useAsHome) fire?.pressed()
        }
    }

    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val choices = LauncherSettings.state.value
            if (choices.useAsHome && choices.openOnBoot && !AppForeground.isShowing) HomeButton.open(this@HomeButtonService)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        running = this
        homeScreens = HomeButton.homeActivities(this).groupBy({ it.activityInfo.packageName }) { it.activityInfo }
            .mapValues { (_, screens) -> screens.flatMap { listOfNotNull(it.name, it.targetActivity) }.toSet() }
        if (fire == null && HomeButton.kind(this) == TvKind.FIRE_TV) {
            fire = FireHome(Handler(Looper.getMainLooper()), FireHomeDoors(this) { guard.allow() })
            ContextCompat.registerReceiver(this, homePressed, FireHome.signs(), ContextCompat.RECEIVER_EXPORTED)
        }
        // Only the TV's Home apps are listened to, and on a Fire TV its Settings; nothing arrives from any other app.
        val heard = homeScreens.keys + if (fire != null) setOf(FireHome.SETTINGS) else emptySet()
        serviceInfo = serviceInfo?.apply { packageNames = heard.toTypedArray().ifEmpty { arrayOf(packageName) } }
        ContextCompat.registerReceiver(this, screenOn, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED)
        HomeButton.refresh(this)
        val choices = LauncherSettings.state.value
        // Started with the TV, not switched on by hand just now.
        if (choices.useAsHome && choices.openOnBoot && !AppForeground.isShowing &&
            SystemClock.elapsedRealtime() < JUST_STARTED_MS
        ) HomeButton.open(this)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        // The TV's own Home is under the cover; nothing there may be opened by accident.
        if (fire?.covered == true && event.keyCode in COVERED_KEYS) return true
        if (event.keyCode != KeyEvent.KEYCODE_HOME || !LauncherSettings.state.value.useAsHome) return false
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) HomeButton.open(this)
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!LauncherSettings.state.value.useAsHome) return
        if (event.packageName?.toString() == FireHome.SETTINGS) { fire?.settingsShown(event.className?.toString() == FireHome.PANEL); return }
        // The TV's Home app also draws panels (quick settings, inputs); those stay as they are.
        val screens = homeScreens[event.packageName?.toString()] ?: return
        if (event.className?.toString() !in screens) return
        val fire = fire
        if (fire != null) fire.homeShown() else if (guard.allow()) HomeButton.open(this)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (running === this) running = null
        runCatching { unregisterReceiver(screenOn) }
        fire?.let { it.stop(); runCatching { unregisterReceiver(homePressed) } }
        fire = null
        super.onDestroy()
    }

    companion object {
        private val COVERED_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU
        )
        private const val JUST_STARTED_MS = 3 * 60_000L
        @Volatile private var running: HomeButtonService? = null

        /** Switches the permission off again. */
        fun stop() {
            running?.disableSelf()
        }
    }
}

/** Opens the app when the TV has started, where the TV allows that. */
class LauncherBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        HomeButton.keepOn(context)
        HomeWatchService.follow(context)
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) {
            // The TV may tidy up after the update a while later, and switch it off then.
            val app = context.applicationContext
            Handler(Looper.getMainLooper()).postDelayed({ HomeButton.keepOn(app) }, AFTER_UPDATE_MS)
            return
        }
        val choices = LauncherSettings.state.value
        if (choices.useAsHome && choices.openOnBoot && !AppForeground.isShowing) HomeButton.open(context)
    }

    private companion object { const val AFTER_UPDATE_MS = 60_000L }
}
