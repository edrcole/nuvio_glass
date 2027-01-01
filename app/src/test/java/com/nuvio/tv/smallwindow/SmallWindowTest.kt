package com.nuvio.tv.smallwindow

import android.app.Application
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.ui.geometry.Rect
import com.nuvio.tv.youtube.YtPlayable
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Where the small window goes, and what the remote does with it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SmallWindowTest {
    private val video = WindowPlay.Video(YtPlayable("http://localhost/v", "A video", null, "abc"), 0, 0, null)
    private val passed = mutableListOf<Int>()
    private val did = mutableListOf<String>()

    @Before fun start() {
        SmallWindow.reset()
        SmallWindow.actions = object : WindowActions {
            override fun togglePause() { did += "pause" }
            override fun step(direction: Int) { did += "step$direction" }
            override fun fullScreen() { did += "full" }
            override fun close() { did += "close"; SmallWindow.end() }
        }
    }

    @After fun stop() = SmallWindow.reset()

    private fun send(action: Int, code: Int, atMs: Long = 0, repeat: Int = 0): Boolean =
        SmallWindow.onKey(KeyEvent(1_000, 1_000 + atMs, action, code, repeat)) { passed += it.action }

    private fun press(code: Int) { send(KeyEvent.ACTION_DOWN, code); send(KeyEvent.ACTION_UP, code, 60) }

    private fun holdBack() {
        assertTrue(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        assertTrue(send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 700))
    }

    @Test fun `nothing changes for the remote while there is no window`() {
        assertFalse(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        assertFalse(send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 900))
        assertFalse(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
    }

    @Test fun `a short Back still reaches the page`() {
        SmallWindow.open(video)
        assertTrue(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        assertTrue(passed.isEmpty())
        assertTrue(send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 120))
        assertEquals(listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP), passed)
        assertFalse(SmallWindow.focused)
        // And it isn't taken for a held one later.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900))
        assertFalse(SmallWindow.focused)
    }

    @Test fun `holding Back goes to the window, with or without key repeats`() {
        SmallWindow.open(video)
        holdBack()
        assertTrue(SmallWindow.focused)
        press(KeyEvent.KEYCODE_BACK)
        assertFalse(SmallWindow.focused)
        assertTrue(SmallWindow.open)
        // By the clock alone, before it is let go.
        send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        assertTrue(SmallWindow.focused)
        assertTrue(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 650, 5))
        assertTrue(send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 800))
        assertTrue(SmallWindow.focused)
        assertTrue(passed.isEmpty())
    }

    @Test fun `the buttons, and the channels`() {
        SmallWindow.open(video); holdBack()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        press(KeyEvent.KEYCODE_DPAD_UP); press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(WindowButton.PLAY, SmallWindow.button)
        press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_CENTER)
        repeat(5) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertEquals(WindowButton.CLOSE, SmallWindow.button)
        assertTrue(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        assertFalse(SmallWindow.open)
        // The release of the press that closed it doesn't reach the page either.
        assertTrue(send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 80))
        assertEquals(listOf("pause", "step1", "step-1", "full", "close"), did)
        assertFalse(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
    }

    @Test fun `volume keys are left alone`() {
        SmallWindow.open(video); holdBack()
        assertFalse(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP))
    }

    @Test fun `moving it, resizing it, and remembering both`() {
        val context = RuntimeEnvironment.getApplication()
        SmallWindow.load(context)
        SmallWindow.open(video); holdBack()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(SmallWindow.moving)
        press(KeyEvent.KEYCODE_DPAD_LEFT); press(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(WindowCorner(left = true, top = true), SmallWindow.corner)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(WindowSize.LARGE, SmallWindow.size)
        press(KeyEvent.KEYCODE_BACK)
        assertFalse(SmallWindow.moving)
        assertTrue(SmallWindow.focused)
        assertTrue(did.isEmpty())
        SmallWindow.reset(); SmallWindow.load(context)
        assertEquals(WindowCorner(left = true, top = true), SmallWindow.corner)
        assertEquals(WindowSize.LARGE, SmallWindow.size)
    }

    @Test fun `holding Back in a full-screen player`() {
        SmallWindow.shrink = { did += "shrink"; SmallWindow.shrink = null; SmallWindow.open(video) }
        send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 550, 3)
        assertTrue(SmallWindow.open)
        // Still held: it must not go on to the page, or straight into the new window.
        assertTrue(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 1_400, 9))
        assertTrue(send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 1_500))
        assertEquals(listOf("shrink"), did)
        assertFalse(SmallWindow.focused)
        assertTrue(passed.isEmpty())
    }

    @Test fun `it can't be reached behind a trailer or on its way to full screen`() {
        SmallWindow.open(video)
        assertTrue(SmallWindow.quietsPreviews)
        SmallWindow.covers++
        assertFalse(SmallWindow.quietsPreviews)
        assertFalse(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        SmallWindow.covers--
        SmallWindow.growing = true
        assertFalse(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
    }

    @Test fun `ending an older window leaves the new one`() {
        SmallWindow.open(video)
        val other = WindowPlay.Video(video.video, 5, 10, null)
        SmallWindow.open(other)
        SmallWindow.end(video)
        assertTrue(SmallWindow.play === other)
        SmallWindow.end(other)
        assertNull(SmallWindow.play)
    }

    @Test fun `its place on each page`() {
        assertEquals(Rect(1338f, 172f, 1850f, 460f), windowRect(WindowPage.HOME, restingCorner(WindowPage.HOME), WindowSize.MEDIUM))
        assertEquals(Rect(1338f, 744f, 1850f, 1032f), windowRect(WindowPage.OTHER, restingCorner(WindowPage.OTHER), WindowSize.MEDIUM))
        assertEquals(180f, windowRect(WindowPage.SETTINGS, WindowCorner(left = true, top = false), WindowSize.SMALL).left)
        for (page in WindowPage.entries) for (size in WindowSize.entries) for (l in listOf(true, false)) for (t in listOf(true, false)) {
            val r = windowRect(page, WindowCorner(l, t), size)
            assertTrue(r.left >= 0 && r.top >= 0 && r.right <= 1920 && r.bottom <= 1080)
        }
    }

    @Test fun `it steps aside for the highlight`() {
        val low = WindowCorner(left = false, top = false)
        val right = windowRect(WindowPage.OTHER, low, WindowSize.MEDIUM)
        val left = windowRect(WindowPage.OTHER, low.copy(left = true), WindowSize.MEDIUM)
        assertEquals(right, windowPlace(WindowPage.OTHER, low, WindowSize.MEDIUM, null))
        assertEquals(right, windowPlace(WindowPage.OTHER, low, WindowSize.MEDIUM, Rect(100f, 100f, 300f, 400f)))
        assertEquals(left, windowPlace(WindowPage.OTHER, low, WindowSize.MEDIUM, Rect(1400f, 700f, 1700f, 1000f)))
        // A row over the whole width, or a page that is one big highlight: it stays put.
        assertEquals(right, windowPlace(WindowPage.OTHER, low, WindowSize.MEDIUM, Rect(60f, 800f, 1860f, 900f)))
        assertEquals(right, windowPlace(WindowPage.OTHER, low, WindowSize.MEDIUM, Rect(0f, 0f, 1920f, 1080f)))
    }

    @Test fun `channels go round`() {
        assertEquals(0, nextChannel(2, 1, 3))
        assertEquals(2, nextChannel(0, -1, 3))
        assertEquals(0, nextChannel(-1, 1, 3))
    }
}
