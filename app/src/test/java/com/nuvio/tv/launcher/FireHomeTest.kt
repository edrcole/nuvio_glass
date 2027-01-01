package com.nuvio.tv.launcher

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class FireHomeTest {
    private class Tv : FireHome.Doors {
        val did = mutableListOf<String>()
        var may = true
        override var inFront = false
        override var arrivals = 0
        override var leftAt = -100_000L
        override var settingsAskedAt = -100_000L
        override fun allow() = may
        fun leave() { inFront = false; leftAt = android.os.SystemClock.uptimeMillis() }
        override fun cover() { did += "cover" }
        override fun uncover() { did += "uncover" }
        override fun open() { did += "open" }
        override fun forget() { did += "forget" }
        fun arrive() { inFront = true; arrivals++ }
    }

    private val tv = Tv()
    private val home = FireHome(Handler(Looper.getMainLooper()), tv)
    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    @Test fun coversAtOnceAndLiftsWhenTheAppIsThere() {
        home.pressed()
        assertEquals(listOf("cover"), tv.did)
        pass(200)
        assertEquals(listOf("cover", "open"), tv.did)
        // The press shows up again as the TV's own Home, and a second press comes while it is busy.
        home.homeShown(); home.pressed(); pass(1_000)
        assertEquals(listOf("cover", "open"), tv.did)
        tv.arrive(); pass(100)
        assertTrue(home.covered)
        pass(300)
        assertFalse(home.covered)
        assertEquals(listOf("cover", "open", "forget", "uncover"), tv.did)
        // On a slow TV the sign that its Home opened comes after the app did.
        home.homeShown(); pass(2_000)
        assertEquals(4, tv.did.size)
    }

    @Test fun pressedInsideTheAppItWaitsForItToComeBack() {
        tv.inFront = true
        home.pressed(); pass(500)
        assertTrue(home.covered)
        tv.inFront = false; pass(500)
        tv.arrive(); pass(400)
        assertFalse(home.covered)
    }

    @Test fun neverStaysWhenTheAppDoesNotCome() {
        home.pressed(); pass(FireHome.LONGEST_MS + 200)
        assertFalse(home.covered)
        assertEquals(listOf("cover", "open", "forget", "uncover"), tv.did)
    }

    @Test fun opensOnceMoreWhenTheTvsHomeCameOnTop() {
        home.pressed(); pass(300)
        tv.arrive(); pass(60)
        tv.inFront = false; pass(3_000)
        assertEquals(2, tv.did.count { it == "open" })
        tv.arrive(); pass(400)
        assertFalse(home.covered)
    }

    @Test fun theTvsSettingsAreLeftAlone() {
        home.homeShown(); pass(300); home.settingsShown(); pass(2_000)
        home.homeShown(); pass(900)
        assertEquals("never opened over them", listOf("cover", "forget", "uncover"), tv.did)
        tv.did.clear()
        pass(1_000); home.homeShown(); pass(900)
        assertEquals(listOf("cover", "open"), tv.did)
    }

    /** As seen on a Fire TV with Fire OS 7.7, which refuses to tell apps about the Home button. */
    @Test fun aTvThatNeverTellsIsReplacedWhenItsHomeShows() {
        tv.arrive(); pass(60_000)
        tv.leave(); pass(600); home.homeShown()
        assertEquals("covered at once", listOf("cover"), tv.did)
        pass(600); home.homeShown(); pass(300)
        assertEquals(listOf("cover", "open"), tv.did)
        tv.arrive(); pass(400)
        assertFalse(home.covered)
        // Settings opened from inside the app still stay.
        tv.did.clear(); pass(20_000)
        tv.settingsAskedAt = android.os.SystemClock.uptimeMillis(); tv.leave()
        home.homeShown(); pass(5_000)
        assertEquals(emptyList<String>(), tv.did)
    }

    @Test fun bothSignsOfAPressAreKnown() {
        @Suppress("DEPRECATION") val closes = Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
        assertFalse(FireHome.isPress(closes))
        assertTrue(FireHome.isPress(closes.putExtra("reason", "homekey")))
        assertTrue(FireHome.isPress(Intent("com.amazon.tv.launcher.HOME_PRESSED")))
        assertTrue(FireHome.signs().hasAction("com.amazon.tv.launcher.HOME_PRESSED"))
    }

    /** Settings are a tab of the TV's own Home there, as seen on a Fire TV with Fire OS 7.7. */
    @Test fun settingsInsideTheTvsHomeStayOpen() {
        home.pressed(); pass(300); tv.arrive(); pass(400)
        tv.did.clear()
        // A moment after Home, so only the app's own button tells the two apart.
        tv.settingsAskedAt = android.os.SystemClock.uptimeMillis(); tv.leave()
        home.homeShown(); pass(20_000)
        // Into one of its pages and back.
        home.settingsShown(); pass(8_000); home.homeShown(); pass(2_000)
        assertEquals(emptyList<String>(), tv.did)
        home.pressed(); pass(300)
        assertEquals(listOf("cover", "open"), tv.did)
        tv.arrive(); pass(10_000); tv.did.clear()
        // Another app that closes later still ends in this one.
        tv.leave(); pass(60_000); home.homeShown(); pass(900)
        assertEquals(listOf("cover", "open"), tv.did)
    }

    @Test fun theCoverOutlastsTheTvsOwnFade() {
        val other = FireHome(Handler(Looper.getMainLooper()), tv, drawnMs = FireHome.FADED_MS)
        other.pressed(); pass(200); tv.arrive(); pass(550)
        assertTrue(other.covered)
        pass(200)
        assertFalse(other.covered)
    }

    @Test fun settingsFromThePanelOverAnotherAppStayOpen() {
        home.settingsShown(panel = true); pass(6_000)
        home.homeShown(); pass(5_000)
        assertEquals(emptyList<String>(), tv.did)
        home.pressed(); pass(300)
        assertEquals(listOf("cover", "open"), tv.did)
    }

    @Test fun nothingAfterTooManyInARow() {
        tv.may = false
        home.pressed(); pass(1_000)
        assertEquals(emptyList<String>(), tv.did)
    }

    @Test fun theHelperRunsOnlyWhileItIsNeeded() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).setSystemFeature("amazon.hardware.fire_tv", true)
        LauncherSettings.init(app)
        val before = LauncherSettings.state.value
        try {
            LauncherSettings.update { it.copy(useAsHome = true) }
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
            HomeWatchService.follow(app)
            assertNull(shadowOf(app).nextStartedService)
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
            HomeWatchService.follow(app)
            assertEquals(HomeWatchService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
            // The usual service is on: this one has nothing to do.
            android.provider.Settings.Secure.putString(app.contentResolver, "enabled_accessibility_services", app.packageName + "/" + HomeButtonService::class.java.name)
            HomeWatchService.follow(app)
            assertNull(shadowOf(app).nextStartedService)
        } finally {
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
            LauncherSettings.update { before }
        }
    }

    @Test @Config(sdk = [34]) fun otherTvsUseItOnNewerAndroidToo() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        LauncherSettings.init(app)
        val before = LauncherSettings.state.value
        try {
            LauncherSettings.update { it.copy(useAsHome = true) }
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
            HomeWatchService.follow(app)
            assertEquals(HomeWatchService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
            HomeButton.refresh(app)
            assertEquals(HomeButtonStatus.READY, HomeButton.status.value)
            // A newer Fire TV doesn't tell apps about Home.
            shadowOf(app.packageManager).setSystemFeature("amazon.hardware.fire_tv", true)
            assertFalse(HomeWatchService.allowed(app))
        } finally {
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
            LauncherSettings.update { before }
        }
    }

    @Test fun theListKeepsOtherAppsServices() {
        val service = HomeButtonService::class.java.name
        assertEquals("a.b/$service", HomeButton.listWith(null, "a.b", service, true))
        assertEquals("x/.Y:a.b/$service", HomeButton.listWith("x/.Y", "a.b", service, true))
        assertEquals("x/.Y:a.b/$service", HomeButton.listWith("a.b/$service:x/.Y", "a.b", service, true))
        assertEquals("x/.Y", HomeButton.listWith("x/.Y:a.b/$service", "a.b", service, false))
    }

    @Test fun anUpdateDoesNotLeaveTheHomeButtonOff() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        LauncherSettings.init(app)
        val before = LauncherSettings.state.value
        try {
            LauncherSettings.update { it.copy(useAsHome = true) }
            LauncherBootReceiver().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
            assertFalse(HomeButton.canNoticeHome(app))
            shadowOf(app).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS)
            LauncherBootReceiver().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
            assertTrue(HomeButton.canNoticeHome(app))
            HomeButton.turnOff(app)
            assertFalse(HomeButton.canNoticeHome(app))
        } finally { LauncherSettings.update { before } }
    }

    @Test fun withoutAnAlarmTheAppOpensDirectly() {
        val service = Robolectric.buildService(HomeWatchService::class.java).create().get()
        FireHomeDoors(service, byAlarm = false) { true }.open()
        val opened = shadowOf(service).nextStartedActivity
        assertEquals(service.packageName, opened?.component?.packageName)
        assertTrue(opened.getBooleanExtra(HomeButton.EXTRA_HOME, false))
        assertNull(shadowOf(service.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextScheduledAlarm)
    }

    @Test fun theHelperHearsHomeAndCoversTheScreen() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        LauncherSettings.init(app)
        val before = LauncherSettings.state.value
        LauncherSettings.update { it.copy(useAsHome = true) }
        val service = Robolectric.buildService(HomeWatchService::class.java).create()
        try {
            val windows = shadowOf(service.get().getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager) as org.robolectric.shadows.ShadowWindowManagerImpl
            @Suppress("DEPRECATION") val home = Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
            app.sendBroadcast(Intent(home).putExtra("reason", "recentapps")); pass(50)
            assertEquals(0, windows.views.size)
            app.sendBroadcast(Intent(home).putExtra("reason", "homekey")); pass(50)
            assertEquals(1, windows.views.size)
            service.destroy()
            assertEquals(0, windows.views.size)
        } finally { LauncherSettings.update { before } }
    }

    @Test fun theAlarmOpensTheAppAndIsForgottenAfter() {
        val service = Robolectric.buildService(HomeButtonService::class.java).create().get()
        shadowOf(service.packageManager).addOrUpdateActivity(android.content.pm.ActivityInfo().apply { packageName = service.packageName; name = "x.Main" })
        shadowOf(service.packageManager).addIntentFilterForActivity(
            android.content.ComponentName(service.packageName, "x.Main"),
            android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER); addCategory(Intent.CATEGORY_DEFAULT) }
        )
        val doors = FireHomeDoors(service) { true }
        val alarms = shadowOf(service.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
        doors.cover(); doors.open()
        val sent = shadowOf(alarms.peekNextScheduledAlarm()!!.operation).savedIntent
        assertTrue(sent.getBooleanExtra(HomeButton.EXTRA_HOME, false))
        doors.forget(); doors.uncover()
        assertNull(alarms.peekNextScheduledAlarm())
    }
}
