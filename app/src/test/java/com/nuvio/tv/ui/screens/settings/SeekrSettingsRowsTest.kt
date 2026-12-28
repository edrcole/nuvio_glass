package com.nuvio.tv.ui.screens.settings

import android.app.Application
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.livetv.thumbs.SeekrSettings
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
import org.robolectric.shadows.ShadowDialog

/** The Seekr rows with a remote: turning it on without a key asks for one, and the key can be cleared. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class SeekrSettingsRowsTest {
    private val clock = BroadcastFrameClock()
    private var nanos = 0L
    private val start = FocusRequester()
    private lateinit var activity: ComponentActivity
    private lateinit var scope: CoroutineScope

    private fun open(enabled: Boolean, key: String) {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
        SeekrSettings.save(activity) { SeekrSettings.Values(enabled, key) }
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(parent = recomposer) {
            NuvioTheme(appTheme = AppTheme.WHITE) { Column { Box(Modifier.size(20.dp).focusRequester(start).focusable()); SeekrSettingsRows(thumbnailsOn = true) } }
        }
        idle()
        start.requestFocus()
        idle()
    }

    private fun idle() = repeat(30) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        nanos += 20_000_000L
        clock.sendFrame(nanos)
    }

    private fun press(code: Int) {
        val dialog = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
        val target: View = dialog?.window?.decorView ?: activity.window.decorView
        target.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        target.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        idle()
    }

    private fun dialogOpen() = ShadowDialog.getLatestDialog()?.isShowing == true

    @After fun close() { if (::scope.isInitialized) scope.cancel() }

    @Test
    fun `turning it on without a key asks for one, and Cancel leaves nothing saved`() {
        open(enabled = false, key = "")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(SeekrSettings.values.value.enabled)
        assertTrue(dialogOpen())
        // Enter from Phone, Save, Cancel.
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertFalse(dialogOpen())
        assertEquals("", SeekrSettings.values.value.apiKey)
        assertFalse(SeekrSettings.values.value.ready)
    }

    @Test
    fun `a saved key can be cleared`() {
        open(enabled = false, key = "made-up-key-1")
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(dialogOpen())
        // Enter from Phone, Save, Clear.
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertFalse(dialogOpen())
        assertEquals("", SeekrSettings.values.value.apiKey)
    }

    @Test
    fun `saving with nothing typed stays open`() {
        open(enabled = false, key = "")
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(dialogOpen())
        assertEquals("", SeekrSettings.values.value.apiKey)
    }
}
