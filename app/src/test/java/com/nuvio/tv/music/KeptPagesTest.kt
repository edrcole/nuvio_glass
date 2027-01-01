package com.nuvio.tv.music

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class KeptPagesTest {
    private val clock = BroadcastFrameClock()
    private var nanos = 0L
    private lateinit var activity: ComponentActivity
    private lateinit var scope: CoroutineScope
    private lateinit var list: LazyListState
    private val canvas = Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
    private val back = StageReturn()
    private var pages by mutableStateOf(listOf("LIBRARY"))
    private var focused = ""
    private var opened = ""

    @After fun close() { if (::scope.isInitialized) scope.cancel() }

    private fun idle(frames: Int = 40) = repeat(frames) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        nanos += 20_000_000L
        clock.sendFrame(nanos)
        activity.window.decorView.draw(canvas)
    }

    private fun press(code: Int) {
        val view = activity.window.decorView
        view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        idle()
    }

    private fun show() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(parent = recomposer) {
            NuvioTheme {
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalStageReturn provides back) {
                        KeptPages(pages) {
                            list = rememberLazyListState()
                            LazyColumn(Modifier.fillMaxSize(), list) {
                                stageGridItems(pages.last(), (0 until 80).toList()) { _, n ->
                                    StageCard(title = "Card $n", subtitle = "", artUrl = null, onFocus = { focused = "Card $n" }, onClick = { opened = "Card $n" })
                                }
                            }
                        }
                    }
                }
            }
        }
        idle(60)
        activity.window.decorView.requestFocus(android.view.View.FOCUS_DOWN)
        idle()
    }

    @Test fun `back from a playlist lands on its card, where the list was`() {
        show()
        repeat(6) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        val card = focused
        val row = list.firstVisibleItemIndex
        assertTrue("scrolled to $row on $card", row > 2)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(card, opened)
        back.leaving()
        pages = listOf("LIBRARY", "playlist"); idle()
        assertEquals(0, list.firstVisibleItemIndex)
        focused = ""
        pages = listOf("LIBRARY"); idle()
        assertEquals(row, list.firstVisibleItemIndex)
        assertTrue(back.goBack()); idle()
        assertEquals(card, focused)
        assertEquals(row, list.firstVisibleItemIndex)
        // Only once: the next page that closes was not opened from this card.
        assertFalse(back.goBack())
    }

    @Test fun `a page opened some other way does not send the remote to an old card`() {
        var now = 0L
        val place = StageReturn { now }
        place.pressed("a")
        now = 60_000L
        place.leaving()
        place.offer("a", androidx.compose.ui.focus.FocusRequester())
        assertFalse(place.goBack())
    }
}
