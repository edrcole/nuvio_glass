package com.nuvio.tv.launcher

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nuvio.tv.R
import com.nuvio.tv.core.AppForeground

/**
 * Opens the app when Home is pressed on a TV that refuses [HomeButtonService], as Google TV does for an app that was
 * installed from a downloaded file. The TV tells every running app that Home was pressed, so this only has to stay
 * running and listen; it asks the TV nothing and sees no screen. It needs to be allowed to display over other apps,
 * for the cover and for opening the app from the background: the phone's setup does that on a Fire TV, the person
 * does it in the TV's own settings elsewhere.
 */
class HomeWatchService : Service() {
    private val guard = RedirectGuard()
    private var fire: FireHome? = null

    private val homePressed = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (FireHome.isPress(intent) && LauncherSettings.state.value.useAsHome) fire?.pressed()
        }
    }

    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val choices = LauncherSettings.state.value
            if (choices.useAsHome && choices.openOnBoot && !AppForeground.isShowing) HomeButton.open(this@HomeWatchService)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION, notification())
        val onFire = HomeButton.kind(this) == TvKind.FIRE_TV
        fire = FireHome(Handler(Looper.getMainLooper()), FireHomeDoors(this, FireHomeDoors.overApps, byAlarm = onFire) { guard.allow() },
            drawnMs = if (onFire) FireHome.DRAWN_MS else FireHome.FADED_MS)
        ContextCompat.registerReceiver(this, homePressed, FireHome.signs(), ContextCompat.RECEIVER_EXPORTED)
        // Only Android itself can send this one.
        ContextCompat.registerReceiver(this, screenOn, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android expects this after every start that asked for it, also when it already runs.
        startForeground(NOTIFICATION, notification())
        if (!wanted(this)) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(homePressed) }
        runCatching { unregisterReceiver(screenOn) }
        fire?.stop()
        fire = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.launcher_service_label), NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) }
            )
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.app_logo_mark)
            .setContentTitle(getString(R.string.launcher_service_label))
            .setContentText(getString(R.string.launcher_service_summary))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL = "home_button"
        private const val NOTIFICATION = 7313
        /** Later Fire TVs take the other service, and stop apps from hearing about Home. */
        private const val NEWEST_FIRE = 30

        private fun hears(context: Context) = Build.VERSION.SDK_INT <= NEWEST_FIRE || HomeButton.kind(context) != TvKind.FIRE_TV

        /** The person or the phone's setup allowed it, on a TV that has a use for it. */
        fun allowed(context: Context): Boolean = hears(context) && Settings.canDrawOverlays(context)

        /** The Home button setup goes on behind the TV's settings. A TV stops an app there that has nothing running like this. */
        @Volatile private var stays = false

        fun stayUp(context: Context, on: Boolean) {
            stays = on
            val app = context.applicationContext
            val intent = Intent(app, HomeWatchService::class.java)
            runCatching { if (on || wanted(app)) ContextCompat.startForegroundService(app, intent) else app.stopService(intent) }
        }

        private fun wanted(context: Context): Boolean = stays ||
            LauncherSettings.state.value.useAsHome && !HomeButton.canNoticeHome(context) && !HomeButton.isDefaultHome(context) && allowed(context)

        /** Starts or stops it, so that it runs exactly while it is needed. */
        fun follow(context: Context) {
            if (!hears(context)) return
            val app = context.applicationContext
            listen(app)
            val intent = Intent(app, HomeWatchService::class.java)
            runCatching { if (wanted(app)) ContextCompat.startForegroundService(app, intent) else app.stopService(intent) }
        }

        private var listening = false

        /** It can be allowed while this app is open, so the change is heard here. */
        private fun listen(app: Context) {
            if (listening) return
            listening = true
            runCatching {
                app.getSystemService(AppOpsManager::class.java).startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, app.packageName) { _, _ ->
                    Handler(Looper.getMainLooper()).post { HomeButton.refresh(app) }
                }
            }
        }
    }
}
