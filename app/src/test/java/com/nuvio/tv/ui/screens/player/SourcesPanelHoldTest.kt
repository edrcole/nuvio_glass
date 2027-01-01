package com.nuvio.tv.ui.screens.player

import android.app.Application
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import com.nuvio.tv.data.local.BadStreamLinks
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.screens.stream.StreamsList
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

/** Holding OK on a source in the player asks first; it used to hide the source on the spot. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class SourcesPanelHoldTest {
    private val sources = listOf("a", "b", "c").map { link(it) }
    private var state by mutableStateOf(PlayerUiState(sourceAllStreams = sources, sourceFilteredStreams = sources))
    private val played = mutableListOf<String?>()
    private val clock = BroadcastFrameClock()
    private var nanos = 0L
    private lateinit var activity: ComponentActivity
    private lateinit var scope: CoroutineScope

    private fun hide(marked: Stream) {
        BadStreamLinks.mark(marked)
        state = state.copy(sourceFilteredStreams = state.sourceFilteredStreams.filterNot(BadStreamLinks::isBad))
    }

    /** The player's Sources panel, or the stream page's list. */
    private fun open(page: Boolean = false) {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
        BadStreamLinks.init(activity)
        BadStreamLinks.unmark(sources)
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        val first = FocusRequester()
        activity.setContent(parent = recomposer) {
            NuvioTheme(appTheme = AppTheme.WHITE) {
                if (page) StreamsList(
                    streams = state.sourceFilteredStreams,
                    sharedStream = null,
                    partySource = null,
                    onSharedStreamSelected = {},
                    onStreamSelected = { played += it.name },
                    onMarkNotWorking = ::hide,
                    firstStreamFocusRequestId = 1
                ) else StreamSourcesSidePanel(
                    uiState = state,
                    currentFilename = null,
                    streamsFocusRequester = first,
                    onClose = {},
                    onReload = {},
                    onAddonFilterSelected = {},
                    onStreamSelected = { played += it.name },
                    onMarkNotWorking = ::hide
                )
            }
        }
        settle()
    }

    @After
    fun close() { if (::scope.isInitialized) scope.cancel() }

    @Test
    fun thePageAsksToo() {
        open(page = true)
        hideTheMiddleOne()
    }

    @Test
    fun thePagePlaysOnTheNextPressAfterLeavingTheMenu() {
        open(page = true)
        leaveTheMenuAndPlay()
    }

    @Test
    fun hidingTheLastOneGoesToTheOneBefore() {
        open()
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        hold()
        // Play, use for audio, not working.
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("b"), played)
    }

    @Test
    fun holdingAsksAndHidesNothing() {
        open()
        hold()
        assertTrue(menuOpen())
        assertEquals(3, state.sourceFilteredStreams.size)
        assertTrue(played.isEmpty())
    }

    @Test
    fun theNextPressAfterLeavingTheMenuPlays() {
        open()
        leaveTheMenuAndPlay()
    }

    private fun leaveTheMenuAndPlay() {
        hold()
        ShadowDialog.getLatestDialog().onBackPressed()
        settle()
        assertFalse(menuOpen())
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("a"), played)
    }

    @Test
    fun notWorkingHidesThatOneAndTheNextTakesTheFocus() {
        open()
        hideTheMiddleOne()
    }

    private fun hideTheMiddleOne() {
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        hold()
        // Play, use for audio, not working.
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertFalse(menuOpen())
        assertEquals(listOf("a", "c"), state.sourceFilteredStreams.map { it.name })
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("c"), played)
    }

    @Test
    fun broughtBackLinksAreGoodAgain() {
        BadStreamLinks.init(org.robolectric.RuntimeEnvironment.getApplication())
        BadStreamLinks.mark(sources[1])
        assertTrue(BadStreamLinks.isBad(sources[1]))
        BadStreamLinks.unmark(listOf(sources[1]))
        assertFalse(BadStreamLinks.isBad(sources[1]))
    }

    private fun menuOpen() = ShadowDialog.getLatestDialog()?.isShowing == true

    private fun window(): View = if (menuOpen()) ShadowDialog.getLatestDialog().window!!.decorView else activity.window.decorView

    private fun key(action: Int, code: Int, repeat: Int = 0) {
        val now = android.os.SystemClock.uptimeMillis()
        val flags = if (repeat > 0) KeyEvent.FLAG_LONG_PRESS else 0
        window().dispatchKeyEvent(KeyEvent(now, now, action, code, repeat, 0, 0, 0, flags))
    }

    private fun press(code: Int) {
        key(KeyEvent.ACTION_DOWN, code)
        key(KeyEvent.ACTION_UP, code)
        settle()
    }

    /** As a remote sends it: the menu opens under the finger, so it gets the rest of the press. */
    private fun hold() {
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, repeat = 1)
        settle()
        if (menuOpen()) key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, repeat = 2)
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        settle()
    }

    private fun settle() = repeat(20) {
        nanos += 40_000_000L
        clock.sendFrame(nanos)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
    }

    private fun link(name: String) = Stream(
        name = name, title = null, description = null, url = "https://example.com/$name.mkv", ytId = null, infoHash = null,
        fileIdx = null, externalUrl = null, behaviorHints = null, addonName = "Playlist", addonLogo = null, debridCacheStatus = null
    )
}
