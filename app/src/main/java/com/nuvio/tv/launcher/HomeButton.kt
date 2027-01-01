package com.nuvio.tv.launcher

import android.app.Activity
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TvKind { ANDROID_TV, GOOGLE_TV, FIRE_TV }

enum class HomeButtonStatus { READY, NEEDS_SETUP, STOPPED }

enum class HomeTest { OFF, WAITING, WORKED, FAILED }

/** Making the remote's Home button open this app, and finding out whether it does. */
object HomeButton {
    private val _status = MutableStateFlow(HomeButtonStatus.NEEDS_SETUP)
    val status: StateFlow<HomeButtonStatus> = _status.asStateFlow()

    private val _test = MutableStateFlow(HomeTest.OFF)
    val test: StateFlow<HomeTest> = _test.asStateFlow()

    /** Raised each time Home was pressed, so the app goes to its own Home page. */
    private val _pressed = MutableStateFlow(0)
    val pressed: StateFlow<Int> = _pressed.asStateFlow()

    /** When the TV's settings were opened from here. A Fire TV shows them in its own Home, which has to stay up then. */
    @Volatile internal var settingsAskedAt = -1_000_000L
        private set
    internal fun openingSettings() { settingsAskedAt = SystemClock.uptimeMillis() }

    internal const val EXTRA_HOME = "com.nuvio.tv.launcher.HOME"

    fun kind(context: Context): TvKind {
        val pm = context.packageManager
        return when {
            pm.hasSystemFeature("amazon.hardware.fire_tv") || Build.MANUFACTURER.equals("Amazon", ignoreCase = true) -> TvKind.FIRE_TV
            pm.hasSystemFeature("com.google.android.feature.AMATI_EXPERIENCE") ||
                homeActivities(context).any { it.activityInfo.packageName == "com.google.android.apps.tv.launcherx" } -> TvKind.GOOGLE_TV
            else -> TvKind.ANDROID_TV
        }
    }

    private fun homeIntent() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

    /** Every other app that can be the Home screen. */
    internal fun homeActivities(context: Context): List<ResolveInfo> =
        context.packageManager.queryIntentActivities(homeIntent(), 0)
            .filter { it.activityInfo.packageName != context.packageName }

    fun isDefaultHome(context: Context): Boolean =
        context.packageManager.resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == context.packageName

    fun canNoticeHome(context: Context): Boolean {
        val listed = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return isServiceListed(listed, context.packageName, HomeButtonService::class.java.name)
    }

    internal fun isServiceListed(listed: String?, packageName: String, service: String): Boolean =
        listed.orEmpty().split(':').any { entry ->
            val name = entry.substringAfter('/', "")
            entry.substringBefore('/') == packageName && (if (name.startsWith('.')) packageName + name else name) == service
        }

    private fun mayKeep(context: Context) =
        context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private fun list(context: Context, on: Boolean) = runCatching {
        val resolver = context.contentResolver
        val now = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val next = listWith(now, context.packageName, HomeButtonService::class.java.name, on)
        Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next)
        if (on) Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
    }

    /** The list with this service in or out of it. Other apps' services stay as they are. */
    internal fun listWith(listed: String?, packageName: String, service: String, on: Boolean): String {
        val others = listed.orEmpty().split(':').filter { it.isNotEmpty() && !isServiceListed(it, packageName, service) }
        return (if (on) others + "$packageName/$service" else others).joinToString(":")
    }

    private var kept = false

    /** Some TVs switch the Home button service off when the app is updated. Where the setup allowed it, it goes on again. */
    fun keepOn(context: Context) {
        kept = true
        if (LauncherSettings.state.value.useAsHome && mayKeep(context) && !canNoticeHome(context)) list(context, true)
    }

    /** Reads how things stand now. Called when the app comes back to the front and after each setup step. */
    fun refresh(context: Context) {
        // Once each time the app is started, so switching it off in the TV's settings isn't undone right away.
        if (!kept) keepOn(context)
        val wanted = LauncherSettings.state.value.useAsHome
        val ready = wanted && (isDefaultHome(context) || canNoticeHome(context) || HomeWatchService.allowed(context))
        HomeWatchService.follow(context)
        if (ready && !LauncherSettings.state.value.homeWorkedBefore) LauncherSettings.update { it.copy(homeWorkedBefore = true) }
        _status.value = homeStatus(ready, LauncherSettings.state.value.homeWorkedBefore)
    }

    internal fun homeStatus(ready: Boolean, workedBefore: Boolean): HomeButtonStatus = when {
        ready -> HomeButtonStatus.READY
        workedBefore -> HomeButtonStatus.STOPPED
        else -> HomeButtonStatus.NEEDS_SETUP
    }

    /** Offers this app as a Home screen. Until this is on, the TV never lists it or asks about it. */
    fun turnOn(context: Context) {
        LauncherSettings.update { it.copy(useAsHome = true) }
        setListed(context, true)
        keepOn(context)
        refresh(context)
    }

    /** The TV's own Home answers the Home button again. It was never switched off, so nothing else has to change. */
    fun turnOff(context: Context) {
        LauncherSettings.update { it.copy(useAsHome = false, homeWorkedBefore = false) }
        setListed(context, false)
        HomeButtonService.stop()
        if (mayKeep(context) && canNoticeHome(context)) list(context, false)
        refresh(context)
    }

    private fun setListed(context: Context, on: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context, HomeEntryActivity::class.java),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }

    /** Opens whatever this TV has for choosing a Home app. False when it has nothing. */
    fun openPicker(activity: Activity): Boolean {
        val resolved = activity.packageManager.resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
        // Nothing is chosen yet: opening Home makes the TV ask.
        if (resolved?.packageName == "android") return start(activity, homeIntent())
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = activity.getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME) &&
                runCatching {
                    @Suppress("DEPRECATION")
                    activity.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), ROLE_REQUEST)
                }.isSuccess
            ) return true
        }
        return start(activity, Intent(Settings.ACTION_HOME_SETTINGS))
    }

    fun openAccessibility(context: Context): Boolean = start(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    /** Android 15 and later block this one too for an app from a downloaded file. */
    val overAppsHelps: Boolean get() = Build.VERSION.SDK_INT < 35

    fun openOverApps(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null))) ||
            start(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))

    fun openAppInfo(context: Context): Boolean = start(
        context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    )

    private fun start(context: Context, intent: Intent): Boolean = runCatching {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.isSuccess

    fun startTest() { _test.value = HomeTest.WAITING }
    fun endTest() { _test.value = HomeTest.OFF }

    /** Back in the app without the Home button having opened it. */
    fun testCameBackAnotherWay() { _test.compareAndSet(HomeTest.WAITING, HomeTest.FAILED) }

    /** Brings the app to the front because Home was pressed. */
    internal fun open(context: Context): Boolean {
        val intent = openIntent(context) ?: return false
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    internal fun openIntent(context: Context): Intent? {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(context.packageName)
            ?: pm.getLaunchIntentForPackage(context.packageName) ?: return null
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        return intent.putExtra(EXTRA_HOME, true)
    }

    /** The app is in front again because of the Home button. A running test only wants to know that it worked. */
    fun arrived() {
        if (_test.value == HomeTest.WAITING) _test.value = HomeTest.WORKED
        else if (_test.value == HomeTest.OFF) _pressed.value++
    }

    /** Back to Home from inside the app, the way the Home button does it. */
    fun goHome() { _pressed.value++ }

    private const val ROLE_REQUEST = 7311
}

/**
 * What the TV starts when this app is its Home screen. It only passes on to the app itself, so the
 * app is never open twice (once as Home and once from its icon).
 */
class HomeEntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HomeButton.open(this)
        finish()
    }
}

/**
 * Stops the app from being opened over and over when it can't stay open (it crashed, or the TV
 * insists on its own Home). After a few in a row the TV's Home is left alone for a while.
 */
internal class RedirectGuard(private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private val times = ArrayDeque<Long>()
    private var pausedUntil = 0L

    fun allow(): Boolean {
        val now = clock()
        if (now < pausedUntil) return false
        while (times.isNotEmpty() && now - times.first() > WINDOW_MS) times.removeFirst()
        times.addLast(now)
        if (times.size <= MOST) return true
        times.clear()
        pausedUntil = now + PAUSE_MS
        return false
    }

    companion object {
        const val WINDOW_MS = 12_000L
        const val MOST = 4
        const val PAUSE_MS = 60_000L
    }
}
