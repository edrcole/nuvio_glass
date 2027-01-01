package com.nuvio.tv.ui.screens.library

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nuvio.tv.myfiles.FileKind
import com.nuvio.tv.myfiles.FilePlace
import com.nuvio.tv.myfiles.FileScan
import com.nuvio.tv.myfiles.FileTitle
import com.nuvio.tv.myfiles.HomeVideos
import com.nuvio.tv.myfiles.MyFile
import com.nuvio.tv.myfiles.MyFiles
import com.nuvio.tv.myfiles.MyFilesState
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
class MyFilesScreenTest {
    private val clock = BroadcastFrameClock()
    private var nanos = 0L
    private lateinit var activity: ComponentActivity
    private lateinit var scope: CoroutineScope
    private val canvas = Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
    private val page = MyFilesPage()
    private var look = com.nuvio.tv.ui.theme.ButtonLook()
    private val opened = mutableListOf<String>()
    private val played = mutableListOf<Triple<String, Boolean, Boolean>>()
    private var state by mutableStateOf(MyFilesState())

    private fun open(content: @Composable () -> Unit) {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(parent = recomposer) { NuvioTheme { androidx.compose.runtime.CompositionLocalProvider(com.nuvio.tv.ui.theme.LocalButtonLook provides look) { content() } } }
        idle(60)
    }

    private fun library(s: MyFilesState) {
        state = s
        MyFiles.start(org.robolectric.RuntimeEnvironment.getApplication())
        open {
            Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                LazyVerticalGrid(GridCells.Adaptive(126.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(48.dp, 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    libraryMyFiles(state, page, ownTitles(state.files), HomeVideos.byFolder(state.files, state.places), mapOf("tt1" to 0.4f), 12.dp,
                        onOpenTitle = { opened += it.title.name }, onPlay = ::play)
                }
                androidx.activity.compose.BackHandler(page.folder != null) { page.up() }
                MyFilesWindows(state, page, ::play)
            }
        }
    }
    /** On a TV the remote comes from the Library's tabs; here the page is given it. */
    private fun takeRemote() { activity.window.decorView.requestFocus(View.FOCUS_DOWN); idle() }
    private fun play(f: MyFile, over: Boolean, all: Boolean) { played += Triple(f.name, over, all) }

    private fun idle(frames: Int = 40) = repeat(frames) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        nanos += 20_000_000L
        clock.sendFrame(nanos)
        view().draw(canvas)
    }
    private fun view(): View = (ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window ?: activity.window).decorView
    private fun press(vararg codes: Int) = codes.forEach {
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, it))
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, it))
        idle()
    }
    private fun shot(name: String) {
        val dir = System.getenv("AUDIO_SHOTS") ?: return
        File(dir).mkdirs()
        val b = Bitmap.createBitmap(view().width, view().height, Bitmap.Config.ARGB_8888)
        view().draw(Canvas(b))
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER
    private val down = KeyEvent.KEYCODE_DPAD_DOWN
    private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val back = KeyEvent.KEYCODE_BACK

    @After fun close() { if (::scope.isInitialized) scope.cancel() }

    private fun film(n: Int, name: String, file: String) = MyFile("a", "Movies/$file", 6_000_000_000, 0, title = FileTitle(name, 2010 + n, false, "tt$n", n, null), looked = true)
    private val full = MyFilesState(
        places = listOf(FilePlace("a", "Videos", "Family Drive", FileKind.BOTH, drive = "1A2B-3C4D")),
        files = listOf(film(1, "The Long Night", "Long.Night.2011.2160p.mkv"), film(2, "Arrival Point", "Arrival.Point.2012.1080p.mkv")) +
            (1..3).map { MyFile("a", "TV/Harbor/S01E0$it.mkv", 900_000_000, 0, title = FileTitle("Harbor", 2020, true, "tt9", 9, null, 1, it), looked = true) } +
            (1..5).map { MyFile("a", "Trip/VID_2026080${it}_101010.mp4", 90_000_000, 0, home = true, looked = true) } +
            MyFile("a", "film_final_v2.mkv", 90_000_000, 0, looked = true)
    )

    @Test fun `nothing added yet offers a folder, and Back closes the windows one by one`() {
        library(MyFilesState())
        takeRemote()
        shot("files-empty")
        press(ok)
        assertTrue(page.windows.last() is FileWindow.Where)
        shot("files-where")
        press(back)
        assertTrue(page.windows.isEmpty())
    }

    @Test fun `titles, home videos and folders`() {
        library(full)
        takeRemote()
        press(down, ok)
        shot("files-all")
        assertEquals(1, opened.size)
        press(KeyEvent.KEYCODE_DPAD_UP)
        page.kind = MyFilesKind.HOME; idle()
        shot("files-home")
        page.kind = MyFilesKind.UNMATCHED; idle()
        shot("files-unmatched")
        page.kind = MyFilesKind.FOLDERS; idle()
        shot("files-folders")
        press(down, ok)
        assertEquals("a" to "", page.folder)
        press(ok)
        assertEquals("a" to "Movies", page.folder)
        shot("files-folder")
        press(back)
        assertEquals("a" to "", page.folder)
        // The remote is on the folder that was left, so OK goes in again.
        press(ok)
        assertEquals("a" to "Movies", page.folder)
        press(back, back)
        assertEquals(null, page.folder)
    }

    /** Without the filled highlight only the ring says where the remote is, so every row needs one. */
    @Test fun `the row with the remote stands out without the filled highlight`() {
        look = com.nuvio.tv.ui.theme.ButtonLook(fullHighlight = false)
        library(full)
        page.open(FileWindow.Video(full.files.first { it.home })); idle()
        fun picture() = Bitmap.createBitmap(view().width, view().height, Bitmap.Config.ARGB_8888).also { view().draw(Canvas(it)) }
        val before = picture()
        shot("files-ring")
        press(down)
        assertTrue("moving the remote changed nothing on screen", !before.sameAs(picture()))
        assertEquals("all", page.windows.last().at)
    }

    @Test fun `scanning, a drive that is away, and the windows of a video`() {
        library(full.copy(away = setOf("a"), scan = FileScan("Videos", 4, 11)))
        shot("files-away")
        state = full
        page.open(FileWindow.Video(full.files.first { it.home })); idle()
        shot("files-video")
        press(ok)
        assertEquals(1, played.size)
        page.close(); idle()
        // The longest texts of these windows, on the narrow and on the wide side: whole, not cut off.
        page.open(FileWindow.Holds(null, "", full.places[0])); idle()
        shot("files-holds")
        page.close(); idle()
        page.open(FileWindow.One("a")); idle()
        shot("files-one")
        page.close(); idle()
        state = full.copy(files = full.files + MyFile("a", "Movies/The.Extremely.Long.Journey.Of.The.Lighthouse.Keepers.Extended.Edition.2160p.HDR.mkv", 6_000_000_000, 0, title = FileTitle("The Extremely Long Journey of the Lighthouse Keepers", 2019, false, "tt77", 77, null), looked = true),
            places = full.places + FilePlace("b", "Movies and shows from the old living room computer", "Family Drive", FileKind.BOTH, drive = "1A2B-3C4D"))
        idle(); shot("files-long")
        page.kind = MyFilesKind.FOLDERS; idle(); shot("files-long-folders")
    }
}
