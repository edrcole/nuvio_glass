package com.nuvio.tv.launcher

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.ui.screens.settings.OrderItem
import com.nuvio.tv.ui.screens.settings.OrderList
import com.nuvio.tv.ui.theme.NuvioTheme
import java.io.File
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

/** The new Home's own pieces, with a remote. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class LauncherScreenTest {
    private val clock = BroadcastFrameClock()
    private var nanos = 0L
    private lateinit var activity: ComponentActivity
    private lateinit var scope: CoroutineScope
    private val canvas = Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
    private val title = BannerTitle(
        "k", "tt1", "movie", BannerSource.TRENDING, "The Long Way Home", year = 2024, runtimeMinutes = 118,
        genres = listOf("Drama", "Mystery"), overview = "A lighthouse keeper follows a signal nobody else can hear."
    )

    private fun open(theme: AppTheme = AppTheme.WHITE, body: @Composable () -> Unit) {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(parent = recomposer) { NuvioTheme(appTheme = theme) { body() } }
        idle(60)
    }

    private fun idle(frames: Int = 40) = repeat(frames) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        Thread.sleep(1)
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        nanos += 20_000_000L
        clock.sendFrame(nanos)
        view().draw(canvas)
    }

    private fun view(): View = ShadowDialog.getShownDialogs().lastOrNull { it.isShowing }?.window?.decorView ?: activity.window.decorView

    private fun press(vararg codes: Int) = codes.forEach {
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, it))
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, it))
        idle(20)
    }

    private fun hold(code: Int) {
        view().dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0)); idle(5)
        view().dispatchKeyEvent(KeyEvent.changeFlags(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 1), KeyEvent.FLAG_LONG_PRESS)); idle(5)
        view().dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 2)); idle(5)
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)); idle(20)
    }

    /** Pictures, only when a folder for them is given. */
    private fun shot(name: String) {
        val dir = System.getenv("LAUNCHER_SHOTS") ?: return
        val v = view()
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @After fun close() { if (::scope.isInitialized) scope.cancel() }

    @Test fun `the banner and the bar are reached from each other`() {
        val state = LauncherHomeState()
        var clicked = ""
        var played = false
        val menu = listOf("home" to Icons.Default.Home, "search" to Icons.Default.Search, "live" to Icons.Default.LiveTv).map { (route, icon) ->
            LauncherMenuItem(route, route.replaceFirstChar(Char::uppercase), route == "live", { Icon(icon, null, Modifier.fillMaxSize()) }) { clicked = route }
        }
        var down = 0
        open {
            CompositionLocalProvider(LocalLauncherMenu provides menu) {
                Box(Modifier.fillMaxSize().background(Color(0xFF223044))) {
                    LauncherBannerBlock(state, title, 5, { played = true }, {}, { down++ }, Modifier.align(Alignment.CenterStart).padding(start = 40.dp))
                    LauncherBannerDots(5, 1, Modifier.align(Alignment.BottomEnd).padding(40.dp))
                    LauncherTopBar(state, "home", false, { if (state.cameFromBanner) state.openBanner() else down++ })
                }
            }
        }
        state.openBanner(); idle()
        assertTrue(state.bannerFocused)
        shot("banner")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(played)
        press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(state.barFocused)
        assertFalse(state.bannerFocused)
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
        shot("bar")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("live", clicked)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue(state.bannerFocused)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(1, down)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertTrue(state.barFocused)
    }

    @Test fun `the profile is at the far right of the bar`() {
        val state = LauncherHomeState()
        var picked = ""
        val menu = listOf("home", "search", PROFILE_ITEM).map { r ->
            LauncherMenuItem(r, if (r == PROFILE_ITEM) "Alex" else r, false, {
                if (r == PROFILE_ITEM) Box(Modifier.fillMaxSize().background(Color(0xFF1E88E5), androidx.compose.foundation.shape.CircleShape))
                else Icon(Icons.Default.Home, null, Modifier.fillMaxSize())
            }) { picked = r }
        }
        open {
            CompositionLocalProvider(LocalLauncherMenu provides menu) {
                Box(Modifier.fillMaxSize().background(Color(0xFF223044))) { LauncherTopBar(state, "home", false, {}) }
            }
        }
        state.openBar(); idle()
        shot("profile-corner")
        repeat(8) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        idle()
        assertTrue(state.barFocused)
        shot("profile-corner-open")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(PROFILE_ITEM, picked)
    }

    @Test fun `the song strip is between the banner and the bar`() {
        val state = LauncherHomeState()
        val song = com.music.bitchord.data.model.Song("v1", "Paper Lanterns on the Water at Night", "The Quiet Ferry", null)
        var now by mutableStateOf<com.music.bitchord.data.model.Song?>(song)
        var playing by mutableStateOf(true)
        var next = 0
        var opened = 0
        var rows = 0
        val leave = { if (state.cameFromBanner) state.openBanner() else rows++; Unit }
        val menu = List(11) { LauncherMenuItem(if (it == 0) "home" else "page$it", if (it == 0) "Home" else "Page $it", false, { Icon(Icons.Default.Home, null, Modifier.fillMaxSize()) }) {} }
        open {
            CompositionLocalProvider(LocalLauncherMenu provides menu) {
                Box(Modifier.fillMaxSize().background(Color(0xFF223044))) {
                    LauncherBannerBlock(state, title, 5, {}, {}, { rows++ }, Modifier.align(Alignment.CenterStart).padding(start = 40.dp))
                    LauncherTopBar(state, "home", false, leave)
                    LauncherSongStrip(
                        state, now, playing, 200_000L, { 60_000L }, {}, { playing = !playing }, { next++ }, { opened++ }, leave,
                        Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = SONG_END)
                    )
                }
            }
        }
        state.openBanner(); idle()
        shot("song")
        press(KeyEvent.KEYCODE_DPAD_UP); idle()
        assertTrue(state.musicFocused)
        shot("song-open")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertFalse(playing)
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(1, next)
        assertEquals(1, opened)
        assertTrue("the end of the strip keeps the highlight", state.musicFocused)
        shot("song-paused")
        press(KeyEvent.KEYCODE_DPAD_DOWN); idle()
        assertTrue(state.bannerFocused)
        press(KeyEvent.KEYCODE_DPAD_UP); idle()
        press(KeyEvent.KEYCODE_DPAD_UP); idle()
        assertTrue(state.barFocused)
        shot("song-bar")
        press(KeyEvent.KEYCODE_DPAD_DOWN); idle()
        assertTrue("down from the bar goes back to the banner", state.bannerFocused)
        // The music ends while its buttons have the highlight.
        press(KeyEvent.KEYCODE_DPAD_UP); idle()
        assertTrue(state.musicFocused)
        now = null; idle()
        assertTrue(state.bannerFocused)
        assertFalse(state.musicShown)
        press(KeyEvent.KEYCODE_DPAD_UP); idle()
        assertTrue(state.barFocused)
    }

    private fun themed(theme: AppTheme) {
        val state = LauncherHomeState()
        var shown by mutableStateOf(1f)
        var picked = ""
        var closed = 0
        val menu = listOf("home" to Icons.Default.Home, "search" to Icons.Default.Search, "live" to Icons.Default.LiveTv).map { (route, icon) ->
            LauncherMenuItem(route, route.replaceFirstChar(Char::uppercase), route == "live", { Icon(icon, null, Modifier.fillMaxSize()) }) {}
        }
        val focus = menu.associate { it.route to androidx.compose.ui.focus.FocusRequester() }
        open(theme) {
            CompositionLocalProvider(LocalLauncherMenu provides menu) {
                Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                    LauncherBannerBlock(state, title, 5, {}, {}, {}, Modifier.align(Alignment.CenterStart).padding(start = 40.dp))
                    LauncherBannerDots(12, 6, Modifier.align(Alignment.BottomEnd).padding(40.dp))
                    MovingRowHint(Modifier.align(Alignment.BottomCenter).padding(22.dp))
                    if (shown > 0f) LauncherSectionMenu({ shown }, "live", focus, false, { picked = it.route }, { closed++ }, {})
                }
            }
        }
        focus.getValue("live").requestFocus(); idle()
        shot("section-${theme.name.lowercase()}")
        press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("search", picked)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(1, closed)
        shown = 0f; idle()
        state.openBanner(); idle()
        shot("banner-${theme.name.lowercase()}")
    }

    @Test fun `the menu outside Home follows the White theme`() = themed(AppTheme.WHITE)
    @Test fun `the menu outside Home follows the Custom theme`() = themed(AppTheme.CUSTOM)
    @Test fun `the menu outside Home follows the Ocean theme`() = themed(AppTheme.OCEAN)
    @Test fun `the menu outside Home follows the Crimson theme`() = themed(AppTheme.CRIMSON)

    /** A made-up picture: warm on the right, teal at the bottom. */
    private fun picture(): Bitmap = Bitmap.createBitmap(256, 144, Bitmap.Config.ARGB_8888).also { b ->
        for (y in 0 until 144) for (x in 0 until 256) b.setPixel(x, y, android.graphics.Color.rgb(90 + x / 2, 60 + y / 2, 200 - x / 2))
    }

    private val icons = listOf("home", "discover", "search", "library", "live", "sports", "onetube", "music", "curio", "demand", "calendar", "recordings", "apps", "settings")

    @Test fun `the buttons are drawn over the picture`() {
        val state = LauncherHomeState()
        var played = false
        val menu = icons.map { LauncherMenuItem(it, it.replaceFirstChar(Char::uppercase), it == "live", { Icon(Icons.Default.Home, null, Modifier.fillMaxSize()) }) {} }
        val big = androidx.compose.ui.graphics.painter.BitmapPainter(picture().asImageBitmap())
        run {
            open(AppTheme.OCEAN) {
                CompositionLocalProvider(LocalLauncherMenu provides menu) {
                    Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                        androidx.compose.foundation.Image(big, null, Modifier.align(Alignment.TopEnd).size(750.dp, 422.dp))
                        LauncherBannerBlock(state, title.copy(reason = "Because you liked Heat"), 5, { played = true }, {}, {}, Modifier.align(Alignment.CenterStart).padding(start = 40.dp))
                        LauncherTopBar(state, "home", false, {})
                    }
                }
            }
            state.openBanner(); idle(60)
            shot("pill-banner")
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            assertTrue(played)
            press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
            assertTrue(state.barFocused)
            shot("pill-bar")
        }
    }

    @Test fun `the button transparency slider changes the buttons as it moves and Back undoes it`() {
        LauncherSettings.update { it.copy(buttonTransparency = 50) }
        val rows = androidx.compose.ui.focus.FocusRequester()
        try {
            open(AppTheme.OCEAN) {
                val host = androidx.compose.runtime.remember {
                    com.nuvio.tv.ui.screens.settings.SettingsHostState().also { it.zone = com.nuvio.tv.ui.screens.settings.SettingsZone.ROWS }
                }
                CompositionLocalProvider(com.nuvio.tv.ui.screens.settings.LocalSettingsHost provides host) {
                    Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                        Box(Modifier.padding(start = 240.dp, top = 60.dp).width(400.dp).focusRequester(rows).focusGroup()) { com.nuvio.tv.ui.screens.settings.ButtonSettingsCard() }
                        if (host.panes.isEmpty()) com.nuvio.tv.ui.screens.settings.SettingsExplain(
                            host, "Launcher", "", Modifier.padding(start = 664.dp, top = 25.dp).width(268.dp)
                        )
                        com.nuvio.tv.ui.screens.settings.SettingsPanes(host, 0.5.dp)
                    }
                }
            }
            rows.requestFocus(); idle(60)
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            shot("clear-row")
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            shot("clear-50")
            press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
            org.junit.Assert.assertEquals(80, LauncherSettings.state.value.buttonTransparency)
            shot("clear-80")
            press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
            org.junit.Assert.assertEquals(100, LauncherSettings.state.value.buttonTransparency)
            shot("clear-100")
            press(KeyEvent.KEYCODE_BACK)
            org.junit.Assert.assertEquals(50, LauncherSettings.state.value.buttonTransparency)
        } finally { LauncherSettings.update { it.copy(buttonTransparency = 50) } }
    }

    @Test fun `buttons look the same on the other pages`() {
        try {
            val big = androidx.compose.ui.graphics.painter.BitmapPainter(picture().asImageBitmap())
            val first = androidx.compose.ui.focus.FocusRequester()
            open(AppTheme.CRIMSON) {
                Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                    androidx.compose.foundation.Image(big, null, Modifier.align(Alignment.TopEnd).size(840.dp, 330.dp))
                    Column(Modifier.padding(40.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            com.nuvio.tv.ui.screens.detail.PlayButton("Play", onClick = {}, focusRequester = first)
                            com.nuvio.tv.ui.screens.detail.RatingActionButton(8.5, {})
                            com.nuvio.tv.ui.screens.detail.RatingActionButton(null, {})
                        }
                        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            com.nuvio.tv.ui.screens.settings.PaneButton({}) { androidx.tv.material3.Text("Refresh") }
                            com.nuvio.tv.livetv.sports.SportsAction("Watch") {}
                            com.nuvio.tv.livetv.sports.SportsAction("Following", selected = true) {}
                        }
                    }
                }
            }
            first.requestFocus(); idle()
            shot("pages-play")
            press(KeyEvent.KEYCODE_DPAD_DOWN); shot("pages-second")
            LauncherSettings.update { it.copy(buttonTransparency = 90, buttonBorder = true, fullHighlight = false) }; idle()
            shot("pages-outlined")
        } finally { LauncherSettings.update { it.copy(buttonTransparency = 50, buttonBorder = false, fullHighlight = true) } }
    }

    @Test fun `clear buttons with a border`() {
        LauncherSettings.update { it.copy(buttonTransparency = 90, buttonBorder = true) }
        try {
            val state = LauncherHomeState()
            val big = androidx.compose.ui.graphics.painter.BitmapPainter(picture().asImageBitmap())
            open(AppTheme.CRIMSON) {
                Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                    Box(Modifier.fillMaxWidth().height(330.dp)) {
                        androidx.compose.foundation.Image(big, null, Modifier.align(Alignment.TopEnd).size(840.dp, 330.dp))
                        LauncherBannerBlock(state, title, 5, {}, {}, {}, Modifier.align(Alignment.CenterStart).padding(start = 40.dp))
                    }
                    LiveLookPreview(LiveRowLook.SLIM, Modifier.fillMaxWidth().height(100.dp))
                    ButtonsPreview(Modifier.size(268.dp, 110.dp))
                }
            }
            state.openBanner(); idle()
            shot("outlined")
            LauncherSettings.update { it.copy(fullHighlight = false) }; idle()
            shot("outlined-ring")
        } finally { LauncherSettings.update { it.copy(buttonTransparency = 50, buttonBorder = false, fullHighlight = true) } }
    }

    @Test fun `without the full highlight there is only the ring`() {
        LauncherSettings.update { it.copy(fullHighlight = false) }
        try {
            val state = LauncherHomeState()
            val menu = icons.map { LauncherMenuItem(it, it.replaceFirstChar(Char::uppercase), false, { Icon(Icons.Default.Home, null, Modifier.fillMaxSize()) }) {} }
            open(AppTheme.OCEAN) {
                CompositionLocalProvider(LocalLauncherMenu provides menu) {
                    Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                        LauncherBannerBlock(state, title, 5, {}, {}, {}, Modifier.align(Alignment.CenterStart).padding(start = 40.dp))
                        LauncherTopBar(state, "home", false, {})
                    }
                }
            }
            state.openBanner(); idle()
            shot("ring-banner")
            press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT)
            assertTrue(state.barFocused)
            shot("ring-bar")
        } finally { LauncherSettings.update { it.copy(fullHighlight = true) } }
    }

    @Test fun `the menu at the side opens with Left and closes with Right`() {
        LauncherSettings.update { it.copy(sideMenu = true, collapseBar = true) }
        try {
            val state = LauncherHomeState()
            var picked = ""
            var closed = 0
            val menu = icons.map { r -> LauncherMenuItem(r, r.replaceFirstChar(Char::uppercase), false, { Icon(Icons.Default.LiveTv, null, Modifier.fillMaxSize()) }) { picked = r } }
            open {
                CompositionLocalProvider(LocalLauncherMenu provides menu) {
                    Box(Modifier.fillMaxSize().background(Color(0xFF334455))) {
                        LauncherBannerBlock(state, title, 5, {}, {}, {}, Modifier.align(Alignment.CenterStart).padding(start = 40.dp))
                        LauncherTopBar(state, "home", false, { closed++; state.openBanner() })
                    }
                }
            }
            state.openBanner(); idle()
            shot("side-rest")
            press(KeyEvent.KEYCODE_DPAD_UP)
            assertFalse("Up doesn't open a menu that is at the side", state.barFocused)
            press(KeyEvent.KEYCODE_DPAD_LEFT)
            assertTrue(state.barFocused)
            press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT)
            assertTrue("it stays in the menu", state.barFocused)
            press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
            shot("side-open")
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals("live", picked)
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertEquals(1, closed)
            assertTrue(state.bannerFocused)
            LauncherSettings.update { it.copy(collapseBar = false) }; idle()
            shot("side-stays")
        } finally { LauncherSettings.update { it.copy(sideMenu = false, collapseBar = false) } }
    }

    @Test fun `the layout cards are drawn`() {
        open {
            androidx.compose.foundation.layout.Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                com.nuvio.tv.ui.components.NuvioOneLayoutPreview(Modifier.size(210.dp, 120.dp))
                com.nuvio.tv.ui.components.ModernLayoutPreview(Modifier.size(210.dp, 120.dp))
            }
        }
        shot("layouts")
    }

    @Test fun `every look of the Live TV row is drawn`() {
        open {
            Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiveRowLook.entries.forEach { LiveLookPreview(it, Modifier.fillMaxWidth().height(118.dp)) }
            }
        }
        shot("looks")
    }

    @Test fun `the song leaves Home after the music has been quiet for a while`() {
        val minute = 60_000L
        val clock = { android.os.SystemClock.elapsedRealtime() }
        var playing by mutableStateOf(true)
        var focused by mutableStateOf(false)
        var minutes by mutableStateOf(2)
        var quiet = 0L
        var left = false
        open { left = songLeaves(playing, focused, minutes) { quiet } }
        fun pass(ms: Long) { org.robolectric.shadows.ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS); idle(3) }
        pass(3 * minute)
        assertFalse("it stays while a song plays", left)
        quiet = clock(); playing = false; idle(3)
        pass(minute)
        assertFalse(left)
        focused = true; idle(3); pass(3 * minute)
        assertFalse("it stays while its buttons are in use", left)
        focused = false; idle(3); pass(minute)
        assertFalse("the time starts again after using it", left)
        pass(minute + 1_000L)
        assertTrue(left)
        minutes = 0; idle(3); pass(20 * minute)
        assertFalse("always means always", left)
        minutes = 5; idle(10)
        assertTrue(left)
        quiet = 0L; playing = true; idle(10)
        assertFalse("playing brings it back", left)
    }

    @Test fun `every weather is drawn and only moves while nothing plays`() {
        var still by mutableStateOf(false)
        open {
            Column(Modifier.fillMaxSize().background(Color(0xFF223044)).padding(40.dp), verticalArrangement = Arrangement.spacedBy(30.dp)) {
                listOf(84.dp, 17.dp).forEach { size ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Sky.entries.forEach { WeatherIcon(it, still, Modifier.size(size)) } }
                }
            }
        }
        fun drawn(): IntArray {
            val v = view()
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
            return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        }
        idle(5)
        val first = drawn()
        idle(60); shot("weather-moving")
        assertFalse("it moves", first.contentEquals(drawn()))
        still = true
        idle(700); shot("weather-still")
        val rest = drawn()
        idle(120)
        assertTrue("it holds still while something plays", rest.contentEquals(drawn()))
    }

    @Test fun `a part of the weather finishes its turn before it rests`() {
        assertEquals(0f, SkyMotion.phase(0.2f, 7f, 1f, wait = 0.33f), 0f)
        assertEquals(0.5f, SkyMotion.phase(6.5f, 7f, 1f), 0.001f)
        assertEquals(0.5f, SkyMotion.phase(7.05f, 7f, 4.7f), 0.001f)
        assertEquals(0f, SkyMotion.phase(9.5f, 7f, 4.7f), 0f)
        assertEquals(0f, SkyMotion.phase(3f, 0f, 1f), 0f)
    }

    @Test fun `the Home button test says how it went`() {
        var test by mutableStateOf(HomeTest.WAITING)
        var set = false
        open { HomeButtonTest(TvKind.GOOGLE_TV, test, {}, { set = true }, {}) }
        shot("test-ask")
        test = HomeTest.FAILED; idle()
        shot("test-no")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(set)
        test = HomeTest.WORKED; idle()
        shot("test-yes")
    }

    @Test fun `OK switches an item and holding it moves it`() {
        var items by mutableStateOf(listOf(OrderItem("a", "First", true), OrderItem("b", "Second", true), OrderItem("c", "Third", false)))
        open {
            Box(Modifier.size(420.dp, 400.dp)) {
                OrderList(
                    items, null,
                    onToggle = { item -> items = items.map { if (it.key == item.key) it.copy(on = !it.on) else it } },
                    onMove = { item, by -> items = moved(items, items.indexOfFirst { it.key == item.key }, by) },
                    canMove = { it.on }
                )
            }
        }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertFalse(items[0].on)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(items[0].on)
        hold(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue("holding doesn't switch it", items[0].on)
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
        shot("order")
        assertEquals("bca", items.joinToString("") { it.key })
        press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("bac", items.joinToString("") { it.key })
        assertTrue(items[1].on)
        // Put down: the arrows move the highlight again.
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("bac", items.joinToString("") { it.key })
        assertTrue(items[2].on)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        hold(KeyEvent.KEYCODE_DPAD_CENTER)
        press(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals("one that is off stays put", "bac", items.joinToString("") { it.key })
    }
}
