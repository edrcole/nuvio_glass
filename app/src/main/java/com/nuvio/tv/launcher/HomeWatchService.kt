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
 * Opens the app when Home is pressed on a Fire TV that refuses [HomeButtonService]. The TV tells every running app
 * that Home was pressed, so this only has to stay running and listen; it asks the TV nothing and sees no screen.
 * The phone's setup allows it by letting the app draw over others, which the cover needs.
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
        fire = FireHome(Handler(Looper.getMainLooper()), FireHomeDoors(this, FireHomeDoors.overApps) { guard.allow() })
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
        /** Later ones take the other service, and stop apps from hearing about Home. */
        private const val NEWEST = 30

        /** The phone's setup allowed it, on a TV that has a use for it. */
        fun allowed(context: Context): Boolean =
            Build.VERSION.SDK_INT <= NEWEST && HomeButton.kind(context) == TvKind.FIRE_TV && Settings.canDrawOverlays(context)

        private fun wanted(context: Context): Boolean =
            LauncherSettings.state.value.useAsHome && !HomeButton.canNoticeHome(context) && allowed(context)

        /** Starts or stops it, so that it runs exactly while it is needed. */
        fun follow(context: Context) {
            if (Build.VERSION.SDK_INT > NEWEST || HomeButton.kind(context) != TvKind.FIRE_TV) return
            val app = context.applicationContext
            listen(app)
            val intent = Intent(app, HomeWatchService::class.java)
            runCatching { if (wanted(app)) ContextCompat.startForegroundService(app, intent) else app.stopService(intent) }
        }

        private var listening = false

        /** The phone allows it while this app is open, so the change is heard here. */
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
