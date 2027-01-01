package com.nuvio.one.wear

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.speech.RecognizerIntent
import android.widget.FrameLayout
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.LayoutElementBuilders.Layout
import androidx.wear.tiles.renderer.TileRenderer
import androidx.wear.watchface.complications.data.ComplicationType
import com.nuvio.one.link.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Needs a watch or emulator already connected to the pretend TV. */
@OptIn(ExperimentalTestApi::class)
class WatchTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val tools = InstrumentationRegistry.getInstrumentation()

    private fun connected() = ui.waitUntil(15_000) { tvLink.now.value.via != null && tvLink.now.value.tv != null }
    private fun volume() = tvLink.now.value.tv!!.sound.level

    @Test fun theCrownWorksOnEveryScreen() {
        connected(); ui.runOnUiThread { tvLink.send(Stop) }; ui.waitUntil(5_000) { tvLink.now.value.tv?.play == null }
        val keys = mutableListOf<String>(); tvLink.sent = { if (it is Key) keys += it.k }
        ui.runOnUiThread { tools.callActivityOnNewIntent(ui.activity, Intent().putExtra(MainActivity.GO, "remote")) }
        ui.waitUntilAtLeastOneExists(hasContentDescription("Up"), 5_000)
        ui.onRoot().performRotaryScrollInput { rotateToScrollVertically(200f) }; ui.waitForIdle()
        assertEquals("down", keys.last()); assertTrue("${keys.size} steps", keys.size in 2..4); keys.clear()
        ui.onRoot().performRotaryScrollInput { rotateToScrollVertically(-200f) }; ui.waitForIdle(); assertEquals("up", keys.last())
        keys.clear(); ui.onNodeWithContentDescription("Up").performTouchInput { down(center) }; ui.mainClock.advanceTimeBy(1_300); Thread.sleep(1_300)
        ui.onNodeWithContentDescription("Up").performTouchInput { up() }; ui.waitForIdle(); assertTrue("held: $keys", keys.size >= 3); tvLink.sent = null

        ui.runOnUiThread { tvLink.play("m1") }; ui.waitUntil(5_000) { tvLink.now.value.tv?.play?.id == "m1" && tvLink.now.value.tv?.play?.loading == false }
        ui.onRoot().performTouchInput { down(centerRight - androidx.compose.ui.geometry.Offset(40f, 0f)); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(-45f, 0f)) }; up() }
        ui.waitUntilAtLeastOneExists(hasContentDescription("Pause"), 5_000); ui.waitForIdle()
        val before = volume(); ui.onRoot().performRotaryScrollInput { rotateToScrollVertically(-70f) }; ui.waitForIdle(); assertEquals(before + 1, volume())
        ui.onNodeWithContentDescription("More").performClick(); ui.waitUntilAtLeastOneExists(hasText("Subtitles"), 5_000); ui.waitForIdle()
        repeat(4) { ui.onRoot().performRotaryScrollInput { rotateToScrollVertically(300f) }; ui.waitForIdle() }
        ui.onNodeWithText("Settings").assertExists()
    }

    @Test fun whatWasSaidIsSearchedAndStarts() {
        connected()
        val heard = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf("corner")))
        tools.addMonitor(IntentFilter(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), heard, true)
        ui.runOnUiThread { tools.callActivityOnNewIntent(ui.activity, Intent().putExtra(MainActivity.GO, "voice")) }
        ui.waitUntilAtLeastOneExists(hasText("Corner Table"), 10_000); ui.onNodeWithText("Corner Table").performClick()
        ui.waitUntil(5_000) { tvLink.now.value.tv?.play?.id == "s2" }
    }

    @Test fun theTileDraws() {
        connected(); ui.runOnUiThread { tvLink.play("m1") }; ui.waitUntil(5_000) { store.last?.play?.id == "m1" }
        val c = tools.targetContext; val m = c.resources.displayMetrics
        val d = DeviceParameters.Builder().setScreenWidthDp((m.widthPixels / m.density).toInt()).setScreenHeightDp((m.heightPixels / m.density).toInt()).setScreenDensity(m.density).build()
        val box = FrameLayout(c)
        TileRenderer(c, c.mainExecutor) { }.inflateAsync(Layout.fromLayoutElement(TileLook(c).layout(d)), tileResources(), box).get(java.util.concurrent.TimeUnit.SECONDS.toMillis(10), java.util.concurrent.TimeUnit.MILLISECONDS)
        // On screen, because a drawing made off it leaves the corners square.
        ui.runOnUiThread { box.setBackgroundColor(-0x1000000); ui.activity.setContentView(box) }
        tools.waitForIdleSync(); Thread.sleep(1_500)
        File(c.getExternalFilesDir(null), "tile.png").outputStream().use { tools.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals(1, box.childCount)
    }

    @Test fun theWatchFaceShortcutHasEveryKind() {
        val s = TvComplication(); ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java).apply { isAccessible = true }.invoke(s, tools.targetContext)
        for (t in listOf(ComplicationType.LONG_TEXT, ComplicationType.SHORT_TEXT, ComplicationType.MONOCHROMATIC_IMAGE)) assertEquals(t, s.getPreviewData(t)?.type)
    }
}
