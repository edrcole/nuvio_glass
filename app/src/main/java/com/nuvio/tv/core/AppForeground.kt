package com.nuvio.tv.core

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Whether any of the app's activities is started. Background work that only matters while the
 * user can see it (the Trakt progress ticker) checks this instead of running around the clock.
 */
object AppForeground : Application.ActivityLifecycleCallbacks {
    @Volatile var isForeground = true
        private set

    @Volatile private var started = 0

    /** One of the app's activities is on screen now; false in a process that was only woken in the background. */
    val isShowing: Boolean get() = started > 0

    @Volatile private var resumed = 0

    /** One of the app's activities has the screen. Unlike [isShowing] this ends at once when something covers it. */
    val isResumed: Boolean get() = resumed > 0

    /** When the last of them lost it, in uptime milliseconds. */
    @Volatile var leftAt = 0L
        private set

    /** Counts up each time one of them gets the screen. */
    @Volatile var arrivals = 0
        private set

    override fun onActivityStarted(activity: Activity) {
        synchronized(this) {
            started += 1
            isForeground = true
        }
    }

    override fun onActivityStopped(activity: Activity) {
        synchronized(this) {
            started = (started - 1).coerceAtLeast(0)
            if (started == 0 && !activity.isChangingConfigurations) isForeground = false
        }
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) {
        synchronized(this) { resumed += 1; arrivals += 1 }
    }

    override fun onActivityPaused(activity: Activity) {
        synchronized(this) {
            resumed = (resumed - 1).coerceAtLeast(0)
            if (resumed == 0) leftAt = android.os.SystemClock.uptimeMillis()
        }
    }

    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
