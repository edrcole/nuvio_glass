package com.nuvio.tv.livetv.studio

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.livetv.data.ChannelPlan
import com.nuvio.tv.livetv.data.ChannelSlot
import com.nuvio.tv.livetv.data.CustomChannelDef
import com.nuvio.tv.livetv.data.CustomChannelEntry
import com.nuvio.tv.livetv.data.CustomChannels
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.player.LivePlaybackState
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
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

/** Channel Builder with a remote. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class ChannelStudioScreenTest {
    private val clock = BroadcastFrameClock()
    private var nanos = 0L
    private lateinit var activity: ComponentActivity
    private lateinit var scope: CoroutineScope
    private val canvas = Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
    private var closed = false

    private fun show(id: String, name: String) = (1..3).flatMap { s ->
        (1..6).map { CustomChannelEntry("series", id, name, "$id:$s:$it", s, it, "Episode name $it", 22 * 60_000L) }
    }
    private val office = show("tt0386676", "The Office")
    private val film = CustomChannelEntry("movie", "tt0113277", "Heat", "tt0113277", null, null, "Heat", 170 * 60_000L)
    private val all = (0..6).toSet()
    private val full = CustomChannelDef(
        "c", "Comedy Classics", "", 1_772_300_000_000L, true, "",
        office + show("tt0083399", "Cheers") + show("tt0098904", "Seinfeld") + film,
        plan = ChannelPlan(slots = listOf(
            ChannelSlot("a", "series:tt0083399", 420, all, 2), ChannelSlot("b", "series:tt0386676", 1200, all, 4), ChannelSlot("m", ChannelSlot.MOVIES, 1320, emptySet())
        ))
    )
    private val vm = mockk<ChannelStudioViewModel>(relaxed = true)

    private fun open(def: CustomChannelDef = full) {
        every { vm.settings } returns MutableStateFlow(LiveTvSettings())
        every { vm.hasTv } returns MutableStateFlow(false)
        every { vm.sourceAddons } returns MutableStateFlow(listOf("Add-on A", "Add-on B"))
        every { vm.catalogTitles } returns MutableStateFlow(emptyList())
        every { vm.playback } returns MutableStateFlow(LivePlaybackState())
        every { vm.releases(any()) } returns emptyFlow()
        coEvery { vm.title(any(), any()) } answers { full.entries.filter { it.parentId == secondArg() }.let { StudioTitle("${firstArg<String>()}:${secondArg<String>()}", it.first().parentTitle, null, it) } }
        val asked = slot<CustomChannelDef>()
        val on = slot<Int>()
        coEvery { vm.day(capture(asked), capture(on)) } answers {
            val zone = ZoneId.systemDefault()
            val date = LocalDate.of(2026, 3, 2).plusDays(on.captured.toLong())
            val (from, to) = date.atStartOfDay(zone).toInstant().toEpochMilli() to date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            StudioDay(from, to, if (asked.captured.entries.isEmpty()) emptyList() else CustomChannels.scheduleFor(asked.captured).showsBetween(from, to))
        }
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
        if (System.getenv("STUDIO_SHOTS") == null) coil3.SingletonImageLoader.setUnsafe(
            coil3.ImageLoader.Builder(activity).components { add(coil3.intercept.Interceptor { coil3.request.ErrorResult(null, it.request, java.io.IOException()) }) }.build()
        )
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        s = opened(def, def)
        activity.setContent(parent = recomposer) {
            NuvioTheme(appTheme = AppTheme.WHITE) { ChannelStudio(def, def, vm, community = mockk(relaxed = true), s = s, onClose = { closed = true }) }
        }
        idle(60)
    }
    private lateinit var s: ChannelStudioState

    private fun idle(frames: Int = 40) = repeat(frames) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        Thread.sleep(1)
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        nanos += 20_000_000L
        clock.sendFrame(nanos)
        // Lists only fill in when the window is laid out, which nothing does here by itself.
        view().draw(canvas)
    }

    private fun view(): View = (ShadowDialog.getLatestDialog()?.takeIf { it.isShowing } ?: ShadowDialog.getShownDialogs().lastOrNull { it.isShowing })?.window?.decorView ?: activity.window.decorView

    private fun press(vararg codes: Int) = codes.forEach {
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, it))
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, it))
        idle()
    }

    /** Pictures of the pages, only when a folder for them is given. */
    private fun shot(name: String) {
        val dir = System.getenv("STUDIO_SHOTS") ?: return
        val v = view()
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val ok = KeyEvent.KEYCODE_DPAD_CENTER
    private val down = KeyEvent.KEYCODE_DPAD_DOWN
    private val up = KeyEvent.KEYCODE_DPAD_UP
    private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val left = KeyEvent.KEYCODE_DPAD_LEFT

    @After fun close() { if (::scope.isInitialized) scope.cancel() }

    @Test fun `time slots, from the days to the cards and into one`() {
        open()
        assertEquals("sl-a", s.focused)
        shot("slots")
        press(right)
        assertEquals("sl-b", s.focused)
        assertEquals("series:tt0386676", s.artKey())
        press(right, right)
        assertEquals("newslot", s.focused)
        press(up)
        assertEquals("day-${s.day}", s.focused)
        shot("day")
        press(up)
        assertEquals("tab-SLOTS", s.focused)
        press(down, down)
        assertTrue(s.focused!!.startsWith("sl-"))
        val slot = s.focused
        press(ok)
        assertEquals("x-at", s.focused)
        shot("editor")
        press(KeyEvent.KEYCODE_BACK)
        assertEquals(slot, s.focused)
        press(KeyEvent.KEYCODE_BACK)
        assertTrue(closed)
    }

    @Test fun `every tab can be reached and shows its page`() {
        open()
        press(up, up, right)
        assertEquals(StudioTab.TITLES, s.tab)
        press(down)
        assertEquals("find", s.focused)
        press(down)
        assertTrue(s.focused!!.startsWith("t-"))
        idle(20)
        shot("titles")
        press(up, up)
        assertEquals("tab-TITLES", s.focused)
        press(right, down)
        assertEquals("p-${ChannelStudioState.WHOLE_CHANNEL}", s.focused)
        press(ok, down, down)
        assertEquals("r-lang", s.focused)
        shot("sources")
        press(left, up)
        assertEquals("tab-SOURCES", s.focused)
        press(right, down, down)
        assertEquals("pv-0", s.focused)
        shot("preview")
        press(up, up, right, right, right)
        assertEquals("save", s.focused)
        shot("header")
    }

    @Test fun `all seasons go off and on together`() {
        open()
        s.openEpisodes(StudioTitle("series:tt0386676", "The Office", null, office))
        idle()
        assertEquals("s-1", s.focused)
        press(up)
        assertEquals("s-all", s.focused)
        shot("episodes")
        press(ok)
        assertTrue(s.def.entries.none { it.titleKey == "series:tt0386676" })
        press(down, ok)
        assertEquals(6, s.def.entries.count { it.titleKey == "series:tt0386676" })
        press(up, ok)
        assertEquals(18, s.def.entries.count { it.titleKey == "series:tt0386676" })
    }

    @Test fun `a channel without time slots`() {
        open(full.copy(plan = ChannelPlan()))
        assertEquals("newslot", s.focused)
        shot("no-slots")
        press(ok)
        assertEquals("x-what", s.focused)
        press(ok)
        assertTrue(s.focused!!.startsWith("w-"))
        shot("what-plays")
    }
}
