package com.nuvio.tv.smallwindow

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.YtPlayable
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The window drawn over a page; pictures only when SMALL_WINDOW_SHOTS names a folder. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class SmallWindowScreenTest {
    private val clock = BroadcastFrameClock()
    private var nanos = 0L
    private lateinit var activity: ComponentActivity
    private lateinit var scope: CoroutineScope
    private val canvas = Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
    private var page by mutableStateOf(WindowPage.HOME)
    private var highlight by mutableStateOf<Rect?>(null)
    private var info by mutableStateOf(WindowInfo("World News", "Evening Headlines", live = true, canStep = true))
    private var hint by mutableStateOf(true)
    private val third = FocusRequester()

    private fun idle(frames: Int = 40) = repeat(frames) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        Thread.sleep(1)
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        nanos += 20_000_000L
        clock.sendFrame(nanos)
        activity.window.decorView.draw(canvas)
    }

    private fun shot(name: String) {
        val dir = System.getenv("SMALL_WINDOW_SHOTS") ?: return
        val v = activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun press(code: Int, heldMs: Long = 60) {
        SmallWindow.onKey(KeyEvent(1_000, 1_000, KeyEvent.ACTION_DOWN, code, 0)) {}
        SmallWindow.onKey(KeyEvent(1_000, 1_000 + heldMs, KeyEvent.ACTION_UP, code, 0)) {}
        idle(25)
    }

    @After fun close() { if (::scope.isInitialized) scope.cancel(); SmallWindow.reset() }

    @Test fun `the window on a page`() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        SmallWindow.reset()
        SmallWindow.open(WindowPlay.Video(YtPlayable("", "t", null, "v"), 0, 0, null))
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(parent = recomposer) {
            NuvioTheme {
                Box(Modifier.fillMaxSize().background(Color(0xFF223044))) {
                    Row(Modifier.align(Alignment.BottomStart).padding(30.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(8) { i ->
                            Box((if (i == 2) Modifier.focusRequester(third) else Modifier).size(96.dp, 144.dp).focusable().background(Color(0xFF50607A)))
                        }
                    }
                    SmallWindowView(info, page, highlight, hint, square = false, progress = { 0.34f }) {
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFFB0562A), Color(0xFF2A4FB0)))))
                    }
                }
            }
        }
        idle(60)
        shot("home")

        // What the page highlights can be found, so the window can step out of its way.
        third.requestFocus(); idle(10)
        val on = highlightedRect(activity.window.decorView)
        assertNotNull(on)
        assertEquals(Rect(492f, 732f, 684f, 1020f), on)

        press(KeyEvent.KEYCODE_BACK, 700)
        shot("buttons")
        press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        shot("move")
        press(KeyEvent.KEYCODE_BACK); press(KeyEvent.KEYCODE_BACK)

        hint = false
        page = WindowPage.OTHER
        info = WindowInfo("A Weekend in the High Country", "Long Way Up", paused = true)
        idle(30)
        shot("video-paused")
        highlight = Rect(1400f, 740f, 1600f, 1000f)
        idle(30)
        shot("stepped-aside")
        SmallWindow.growing = true
        idle(30)
        shot("full")
    }
}
