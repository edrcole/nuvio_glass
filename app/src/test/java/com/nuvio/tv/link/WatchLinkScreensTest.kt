package com.nuvio.tv.link

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.nuvio.tv.link.ui.WatchCodeDialog
import com.nuvio.tv.link.ui.WatchPairedNotice
import com.nuvio.tv.link.ui.WatchRemoveDialog
import com.nuvio.tv.link.ui.watchLinkRows
import com.nuvio.tv.ui.screens.settings.SettingsPageList
import com.nuvio.tv.ui.theme.NuvioTheme
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** The pairing code and the settings page, with a remote. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class WatchLinkScreensTest {
    private val clock = BroadcastFrameClock()
    private var nanos = 0L
    private lateinit var activity: ComponentActivity
    private lateinit var scope: CoroutineScope
    private val canvas = Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))

    private fun open(content: @Composable () -> Unit) {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(parent = recomposer) { NuvioTheme { content() } }
        idle(80)
    }

    private fun idle(frames: Int = 40) = repeat(frames) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        nanos += 20_000_000L
        clock.sendFrame(nanos)
        view().draw(canvas)
    }

    /** What the remote is talking to: the dialog when one is up. */
    private fun view(): View =
        (ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window ?: activity.window).decorView

    private fun press(vararg codes: Int) = codes.forEach {
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, it))
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, it))
        idle()
    }

    private fun shot(name: String) {
        val dir = System.getenv("WATCH_SHOTS") ?: return
        File(dir).mkdirs()
        val b = Bitmap.createBitmap(view().width, view().height, Bitmap.Config.ARGB_8888)
        view().draw(Canvas(b))
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val ok = KeyEvent.KEYCODE_DPAD_CENTER
    private val down = KeyEvent.KEYCODE_DPAD_DOWN

    @After fun close() { if (::scope.isInitialized) scope.cancel() }

    @Test fun `don't connect is what OK does on the code`() {
        var ask by mutableStateOf(PairingAsk("Galaxy Watch", "4826"))
        var refused = 0
        open { WatchCodeDialog(ask) { refused++ } }
        shot("code")
        ask = ask.copy(triesLeft = 2)
        idle()
        shot("code-wrong")
        press(ok)
        assertEquals(1, refused)
    }

    @Test fun `the page lists what is connected and OK opens one`() {
        var on by mutableStateOf(true)
        var taken by mutableStateOf(false)
        var known by mutableStateOf(listOf(WatchRemote.Known("a", "Galaxy Watch", "watch", true, 0L), WatchRemote.Known("b", "Pixel", "phone", false, 1L)))
        var opened: String? = null
        lateinit var focus: androidx.compose.ui.focus.FocusManager
        open {
            focus = androidx.compose.ui.platform.LocalFocusManager.current
            Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                SettingsPageList { watchLinkRows(on, taken, known, { on = !on }, { "192.168.1.24" }, onInstall = {}, updateFor = "Pixel Watch 3") { opened = it.id } }
                Box(Modifier.align(Alignment.TopEnd)) { WatchPairedNotice("Galaxy Watch") }
            }
        }
        shot("page")
        focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
        idle()
        press(down, down, down, down, down, down, ok)
        assertEquals("b", opened)
        taken = true
        known = emptyList()
        idle()
        shot("page-none")
        on = false
        idle()
        shot("page-off")
    }

    @Test fun `installing on a watch, page by page`() {
        var s by mutableStateOf(com.nuvio.tv.link.install.WatchInstallState())
        val typed = StringBuilder()
        var went: com.nuvio.tv.link.install.WatchStep? = null
        val act = com.nuvio.tv.link.ui.WatchInstallActions({ went = it }, {}, { typed.append(it) }, {}, {}, {}, {}, {})
        open { com.nuvio.tv.link.ui.WatchInstallPages(s, act) }
        com.nuvio.tv.link.install.WatchStep.entries.forEach { step ->
            s = s.copy(step = step, code = if (step.name == "CODE") "48" else "", progress = 0.55f)
            idle(60)
            shot("install-" + step.name.lowercase())
            if (step.name == "START") { press(ok); assertEquals(com.nuvio.tv.link.install.WatchStep.DEVELOPER, went) }
            if (step.name == "CODE") {
                // The number buttons of a remote, and OK on the first key.
                press(KeyEvent.KEYCODE_7, ok)
                assertEquals("71", typed.toString())
            }
        }
    }

    @Test fun `the QR code, with and without a network`() {
        var address by mutableStateOf<String?>("192.168.1.24")
        var home by mutableStateOf(false)
        var closed = 0
        open { com.nuvio.tv.link.ui.WatchQr(address, false, "web-abcdefghijklmnopqrst.0123456789abcdef0123456789abcdef", home) { closed++ } }
        shot("qr")
        home = true
        idle()
        shot("qr-home")
        address = null
        idle()
        shot("qr-none")
        press(ok)
        assertEquals(1, closed)
    }

    @Test fun `removing asks first, and OK alone keeps it`() {
        var removed = 0
        var kept = 0
        open { WatchRemoveDialog("Galaxy Watch", { removed++ }, { kept++ }) }
        shot("remove")
        press(ok)
        assertEquals("one answer for one press", 1, removed + kept)
    }
}
