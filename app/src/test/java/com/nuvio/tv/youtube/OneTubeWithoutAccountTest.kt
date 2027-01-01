package com.nuvio.tv.youtube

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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class OneTubeWithoutAccountTest {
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
        val dir = System.getenv("ONETUBE_SHOTS") ?: return
        File(dir).mkdirs()
        val b = Bitmap.createBitmap(view().width, view().height, Bitmap.Config.ARGB_8888)
        view().draw(Canvas(b))
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val ok = KeyEvent.KEYCODE_DPAD_CENTER
    private val down = KeyEvent.KEYCODE_DPAD_DOWN

    @After fun close() { if (::scope.isInitialized) scope.cancel() }

    private val app get() = org.robolectric.RuntimeEnvironment.getApplication()
    private fun watch(id: String) = YouTubeProgress.record(app, YouTubeProgress.ID_PREFIX + id, 60_000L, 600_000L, "Video $id", "Channel", null)

    @Test fun `the code is asked for by itself, and OK goes on without an account`() {
        var account by mutableStateOf(YouTubeAccountState(checked = true))
        val asked = mutableListOf<Boolean>()
        var without = 0
        open {
            Box(Modifier.fillMaxSize().background(OtBg)) {
                SignInPage(account, requestInitialFocus = true, upFocusRequester = null, onCode = { asked += it }) { without++ }
            }
        }
        assertEquals(listOf(true), asked)
        shot("signin-waiting")
        account = account.copy(code = "ABC-DEF-GHI")
        idle()
        shot("signin")
        press(ok)
        assertEquals(1, without)
        // A code that has run out offers another one.
        account = account.copy(code = null, error = "expired")
        idle()
        shot("signin-expired")
        press(KeyEvent.KEYCODE_DPAD_RIGHT, ok)
        assertEquals(listOf(true, true), asked)
    }

    @Test fun `each profile keeps its own list, starting with what the TV had`() {
        YouTubeProgress.setProfile(app, 1, emptyList())
        app.getSharedPreferences("youtube_progress_profiles", 0).edit().clear().commit()
        watch("old")
        YouTubeProgress.setProfile(app, 2, listOf(1, 2))
        assertEquals(listOf("old"), YouTubeProgress.history(app).map { it.videoId })
        watch("second")
        YouTubeProgress.setProfile(app, 1, listOf(1, 2))
        assertEquals(listOf("old"), YouTubeProgress.history(app).map { it.videoId })
        // Someone added later starts empty, and a deleted profile leaves nothing behind.
        YouTubeProgress.setProfile(app, 3, listOf(1, 2, 3))
        assertTrue(YouTubeProgress.history(app).isEmpty())
        YouTubeProgress.removeProfile(app, 2)
        YouTubeProgress.setProfile(app, 2, listOf(1, 2, 3))
        assertTrue(YouTubeProgress.history(app).isEmpty())
        YouTubeProgress.setProfile(app, 1, listOf(1, 2, 3))
        YouTubeProgress.clear(app)
        assertTrue(YouTubeProgress.history(app).isEmpty())
    }

    @Test fun `the list stops growing by dropping the oldest`() {
        val saved = (1..5).associate { "v$it" to it.toLong() }
        assertEquals(listOf("v1", "v2"), YouTubeProgress.oldest(saved, 3))
        assertTrue(YouTubeProgress.oldest(saved, 5).isEmpty())
    }

    @Test fun `suggestions take turns between the videos they come from`() {
        assertEquals(listOf("a1", "b1", "a2", "a3"), interleave(listOf(listOf("a1", "a2", "a3"), listOf("b1"), emptyList())))
        assertTrue(interleave(emptyList<List<String>>()).isEmpty())
    }
}
