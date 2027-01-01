package com.nuvio.tv.ui.screens.search

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.music.bitchord.data.YtMusicRepository
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.SearchHistoryDataStore
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogExtra
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.link.RemoteTyping
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.ondemand.OnDemandViewModel
import com.nuvio.tv.livetv.ondemand.VodItem
import com.nuvio.tv.livetv.ondemand.VodKind
import com.nuvio.tv.livetv.ui.LiveTvUiState
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsController
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsState
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtKind
import com.nuvio.tv.youtube.YtPlayable
import com.nuvio.tv.youtube.YtUiState
import dagger.hilt.internal.GeneratedComponentManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Stands in for the app: the page asks it for the Live TV settings. */
class SearchTestApp : Application(), GeneratedComponentManager<Any> {
    val made = HashMap<Class<*>, Any>()
    override fun generatedComponent(): Any {
        val faces = arrayOf<Class<*>>(
            com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint::class.java, com.nuvio.tv.core.curio.CurioStoreEntryPoint::class.java,
            dagger.hilt.internal.GeneratedComponent::class.java
        )
        return java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, faces) { _, m, _ -> made[m.returnType] ?: error(m.name) }
    }
}

/** The Search page with a remote. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = SearchTestApp::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class SearchScreenTest {
    private val clock = BroadcastFrameClock()
    private var nanos = 0L
    private lateinit var activity: ComponentActivity
    private lateinit var scope: CoroutineScope
    private lateinit var vm: SearchViewModel
    private val opened = mutableListOf<String>()
    private var onTop by mutableStateOf(false)
    private val canvas = Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
    private val recents = MutableStateFlow(listOf("arrival", "severance"))
    private val videos = MutableStateFlow(YtUiState(loading = false))

    private val names = listOf("Heat", "Heatwave", "The Heat", "In the Heat of the Night", "Body Heat", "Red Heat", "Dead Heat", "White Heat", "Heat Lightning", "City Heat")
    private fun title(id: String, name: String, type: ContentType) = MetaPreview(
        id = id, type = type, name = name, poster = "https://pictures.test/$id", posterShape = PosterShape.POSTER, background = null, logo = null, description = null,
        releaseInfo = "1995", imdbRating = null, genres = emptyList()
    )

    private val addon = Addon(
        id = "addon", name = "Addon", version = "1", description = null, logo = null, baseUrl = "https://example.test",
        catalogs = listOf(ContentType.MOVIE, ContentType.SERIES).flatMap { t ->
            listOf(
                CatalogDescriptor(type = t, id = "search", name = "Search", extra = listOf(CatalogExtra(name = "search", isRequired = true))),
                CatalogDescriptor(type = t, id = "top", name = "Popular", extra = listOf(CatalogExtra(name = "genre", options = listOf("Action", "Drama", "Comedy")), CatalogExtra(name = "skip")))
            )
        },
        types = listOf(ContentType.MOVIE, ContentType.SERIES), resources = emptyList()
    )
    private val addons = object : AddonRepository {
        override fun getInstalledAddons(): Flow<List<Addon>> = flowOf(listOf(addon))
        override suspend fun fetchAddon(baseUrl: String): NetworkResult<Addon> = error("unused")
        override suspend fun addAddon(url: String) = error("unused")
        override suspend fun removeAddon(url: String) = error("unused")
        override suspend fun setAddonOrder(urls: List<String>) = error("unused")
        override suspend fun setAddonEnabled(url: String, enabled: Boolean) = error("unused")
    }
    private val catalogs = object : CatalogRepository {
        override fun getCatalog(
            addonBaseUrl: String, addonId: String, addonName: String, catalogId: String, catalogName: String, type: String, skip: Int, skipStep: Int,
            extraArgs: Map<String, String>, supportsSkip: Boolean, posterScreen: com.nuvio.tv.core.poster.CustomPosterScreen, forceRefresh: Boolean
        ): Flow<NetworkResult<CatalogRow>> = flow {
            val kind = if (type == "movie") ContentType.MOVIE else ContentType.SERIES
            val q = extraArgs["search"]
            val items = when {
                q != null -> names.filter { it.contains(q, true) }.mapIndexed { i, n -> title("$type-$i", n, kind) }.let { if (type == "movie") it else it.take(4) }
                skip > 0 -> emptyList()
                else -> (1..30).map { title("d-$type-$it", "${extraArgs["genre"] ?: "Popular"} $it", kind) }
            }
            emit(NetworkResult.Loading)
            emit(NetworkResult.Success(CatalogRow(addonId, addonName, addonBaseUrl, catalogId, catalogName, kind, items = items, hasMore = false)))
        }
    }

    private class Owner : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }

    private fun open(discover: DiscoverLocation = DiscoverLocation.IN_SEARCH, settings: LiveTvSettings = LiveTvSettings()) {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
        val prefs = mockk<LiveTvPreferences>(relaxed = true) { every { this@mockk.settings } returns flowOf(settings); every { sportsSettingsJson } returns flowOf(null) }
        (activity.application as SearchTestApp).made[LiveTvPreferences::class.java] = prefs
        val layout = mockk<LayoutPreferenceDataStore> {
            every { discoverLocation } returns flowOf(discover)
            every { posterCardWidthDp } returns flowOf(126)
            every { posterLabelsEnabled } returns flowOf(true)
            every { catalogAddonNameEnabled } returns flowOf(true)
            every { posterCardHeightDp } returns flowOf(189)
            every { posterCardCornerRadiusDp } returns flowOf(12)
            every { catalogTypeSuffixEnabled } returns flowOf(true)
            every { hideUnreleasedContent } returns flowOf(false)
        }
        val history = mockk<SearchHistoryDataStore>(relaxed = true)
        every { history.recentSearches } returns recents
        coEvery { history.removeRecentSearch(any()) } answers { recents.value = recents.value - firstArg<String>() }
        coEvery { history.clearRecentSearches() } answers { recents.value = emptyList() }
        vm = SearchViewModel(
            addons, catalogs, mockk(relaxed = true) { every { getCachedMeta(any(), any()) } returns null }, mockk(relaxed = true) { coEvery { getSelectedCatalogKey() } returns null }, layout, history,
            mockk(relaxed = true) { every { observeWatchedMovieIds() } returns flowOf(emptySet()) }, mockk { every { fullyWatchedSeriesIds } returns MutableStateFlow(emptySet()) },
            mockk<PosterOptionsController>(relaxed = true) { every { state } returns MutableStateFlow(PosterOptionsState()) }, mockk { every { searchAddons } returns flowOf(emptyList()) }, activity.applicationContext
        )
        val channels = listOf("US: Heat TV HD", "Miami Heat 24/7").mapIndexed { i, n -> LiveChannel("c$i", "p", "Playlist", n, null, null, null, "g", "Sports", 100 + i, "http://x.test/$i") }
        val owner = Owner()
        fun <T : ViewModel> put(type: Class<T>, it: T) = ViewModelStore::class.java.methods.first { m -> m.name == "put" }.invoke(owner.viewModelStore, "androidx.lifecycle.ViewModelProvider.DefaultKey:" + type.canonicalName, it)
        put(LiveTvViewModel::class.java, mockk(relaxed = true) {
            every { uiState } returns MutableStateFlow(LiveTvUiState(allVisibleChannels = channels))
            every { programs } returns MutableStateFlow(emptyMap<String, List<EpgProgram>>())
            every { this@mockk.settings } returns MutableStateFlow(settings)
            every { now } returns MutableStateFlow(1_000L)
            every { playlistNames } returns MutableStateFlow(emptyMap())
            coEvery { searchUpcomingGuide(any(), any(), any(), any()) } returns emptyMap()
            coEvery { channelPoster(any(), any()) } returns null
        })
        put(OnDemandViewModel::class.java, mockk(relaxed = true) {
            coEvery { searchEverywhere(any()) } answers { if (firstArg<String>().startsWith("hea")) (1..3).map { VodItem("p", VodKind.MOVIE, "$it", "Heat $it", null, "c", "mkv", null, 1995, null, 0L) } else emptyList() }
            coEvery { posterFor(any()) } returns null
        })
        val clips = (1..8).map { YtItem(YtKind.VIDEO, "v$it", "Heat review $it", "Channel $it", thumbnail = "https://pictures.test/v$it", badge = "12:0$it", isLive = false, channelId = null, percentWatched = 0, source = mockk(relaxed = true)) }
        put(YouTubeViewModel::class.java, mockk(relaxed = true) {
            every { state } returns videos
            every { resolving } returns MutableStateFlow(null)
            every { error } returns MutableStateFlow(null)
            every { searchForPane(any()) } answers { videos.value = YtUiState(loading = false, grid = if (firstArg<String>().startsWith("hea")) clips else emptyList(), subTitle = "Search") }
            every { activate(any(), any(), any()) } answers { thirdArg<(YtPlayable) -> Unit>().invoke(mockk(relaxed = true)) }
        })
        mockkObject(YtMusicRepository)
        coEvery { YtMusicRepository.search(any(), any()) } returns Result.success(emptyList())
        coil3.SingletonImageLoader.setUnsafe(
            coil3.ImageLoader.Builder(activity).components {
                add(coil3.intercept.Interceptor {
                    val hue = (it.request.data.toString().hashCode() and 0xFF) * 1.4f
                    coil3.request.SuccessResult(coil3.ColorImage(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.45f, 0.5f)), 200, 300), it.request, coil3.decode.DataSource.MEMORY)
                })
            }.build()
        )
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(parent = recomposer) {
            NuvioTheme(appTheme = AppTheme.WHITE) {
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    // As in the app: the page is gone while another is on top of it, and comes back with what it saved.
                    val pages = rememberSaveableStateHolder()
                    if (!onTop) pages.SaveableStateProvider("search") {
                        SearchScreen(vm, onNavigateToDetail = { id, _, _ -> opened += id; onTop = true }, onPlayVideo = { opened += "video"; onTop = true })
                    }
                }
            }
        }
        idle(80)
    }

    private fun idle(frames: Int = 40) = repeat(frames) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        Thread.sleep(2)
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        nanos += 20_000_000L
        clock.sendFrame(nanos)
        view().draw(canvas)
    }

    private fun view(): View = activity.window.decorView

    private fun press(vararg codes: Int) = codes.forEach {
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, it))
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, it))
        idle(24)
    }

    private fun root(v: View): RootForTest? = v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }
    private fun all(n: SemanticsNode): Sequence<SemanticsNode> = sequence { yield(n); n.children.forEach { yieldAll(all(it)) } }
    private fun nodes() = all(root(view())!!.semanticsOwner.unmergedRootSemanticsNode)
    private fun words(n: SemanticsNode) = all(n).firstNotNullOfOrNull {
        it.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()?.takeIf(String::isNotBlank) ?: it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text?.takeIf(String::isNotBlank)
    }

    /** What the highlight is on, by its first words. */
    private fun at(): String? = nodes().lastOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }?.let { words(it) }
    private fun shows(text: String) = nodes().any { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true }

    /** Pictures of the page, only when a folder for them is given. */
    private fun shot(name: String) {
        val dir = System.getenv("ROAD_SHOTS") ?: return
        val v = view()
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(dir, "search-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val ok = KeyEvent.KEYCODE_DPAD_CENTER
    private val down = KeyEvent.KEYCODE_DPAD_DOWN
    private val up = KeyEvent.KEYCODE_DPAD_UP
    private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val left = KeyEvent.KEYCODE_DPAD_LEFT
    private val back = KeyEvent.KEYCODE_BACK

    @After fun close() {
        if (::scope.isInitialized) scope.cancel()
        unmockkAll()
    }

    @Test fun `it opens on the keyboard next to posters to browse`() {
        open()
        shot("open")
        assertEquals("g", at())
        assertTrue(vm.uiState.value.discoverResults.isNotEmpty())
        press(right, right, right, right, right)
        assertEquals("l", at())
        press(right)
        assertEquals("Popular 1", at())
        shot("discover")
        press(right, down)
        val there = at()
        press(left, left)
        assertEquals("l", at())
        press(right)
        assertEquals("the posters keep their place", there, at().let { if (it == there) it else { press(right); at() } })
    }

    @Test fun `typing finds everything, and the results take the page`() {
        open()
        press(up, ok)
        assertEquals("a", vm.uiState.value.query)
        press(up, right, ok)
        assertEquals("", vm.uiState.value.query)
        press(down, down)
        listOf("h", "e", "a", "t").forEach { RemoteTyping.page!!.type(vm.uiState.value.query + it) }
        idle(100)
        shot("typed")
        assertEquals("heat", vm.uiState.value.submittedQuery)
        press(right, right, right, right)
        assertEquals("Heat", at())
        shot("results")
        press(down)
        assertEquals("Heat", at())
        press(up, up)
        shot("bar")
        assertNotNull(at())
        press(down, back)
        assertTrue("back goes to the keyboard first: ${at()}", (at()?.length ?: 0) <= 6)
        assertEquals("heat", vm.uiState.value.query)
        press(back)
        assertEquals("", vm.uiState.value.query)
    }

    @Test fun `another letter leaves the results standing until the next ones are here`() {
        open()
        RemoteTyping.page!!.type("hea")
        idle(120)
        val pills = listOf("Movies", "OneTube", "Live TV").filter { shows(it) }
        assertTrue("$pills", "OneTube" in pills && pills.size > 1)
        RemoteTyping.page!!.type("heat")
        repeat(120) { frame ->
            idle(1)
            pills.forEach { assertTrue("$it went away at $frame", shows(it)) }
        }
    }

    @Test fun `without speech recognition the microphone key opens the keyboard of the TV`() {
        open()
        press(up, up, right, right, right)
        press(ok)
        assertTrue(nodes().any { it.config.getOrNull(SemanticsProperties.EditableText) != null })
    }

    @Test fun `one kind on its own`() {
        open()
        RemoteTyping.page!!.type("heat")
        RemoteTyping.page!!.done()
        idle(160)
        assertEquals("Heat", at())
        press(up)
        press(right, right)
        shot("pills")
        press(ok)
        shot("one-kind")
        press(down)
        assertNotNull(at())
        shot("one-kind-in")
    }

    @Test fun `coming back lands on the title it was left from`() {
        open()
        RemoteTyping.page!!.type("heat")
        RemoteTyping.page!!.done()
        idle(160)
        press(right, right)
        val left = at()
        press(ok)
        assertEquals(1, opened.size)
        assertTrue(onTop)
        idle(20)
        onTop = false
        idle(100)
        assertEquals(left, at())
        shot("returned")
    }

    @Test fun `coming back to the posters`() {
        open()
        press(right, right, right, right, right, right, down, right)
        val left = at()
        press(ok)
        assertEquals(1, opened.size)
        onTop = false
        idle(100)
        assertEquals(left, at())
    }

    @Test fun `earlier searches, one by one and all at once`() {
        open()
        press(down, down, down, down, down)
        shot("recents")
        assertEquals("Clear", at().let { if (it == "arrival") { press(up); at() } else it })
        press(down)
        assertEquals("arrival", at())
        press(right, ok)
        assertEquals(listOf("severance"), recents.value)
        assertEquals("severance", at())
        press(ok)
        idle(100)
        assertEquals("severance", vm.uiState.value.query)
    }

    @Test fun `nothing found, and no posters to browse`() {
        open(DiscoverLocation.OFF)
        shot("no-discover")
        assertTrue(vm.uiState.value.discoverResults.isEmpty())
        press(right, right, right, right, right, right)
        assertEquals("the keyboard keeps the highlight", "l", at())
        RemoteTyping.page!!.type("zzzz")
        idle(140)
        shot("nothing")
        assertFalse(shows("On Demand"))
        assertEquals("l", at())
    }

    @Test fun `only movies and shows when the rest is switched off`() {
        open(settings = LiveTvSettings(searchEverything = false))
        RemoteTyping.page!!.type("heat")
        idle(140)
        shot("titles-only")
        assertTrue("the filters have names", shows("All"))
        assertFalse(shows("OneTube"))
        assertFalse(shows("US: Heat TV HD"))
    }

    @Test fun `a real keyboard writes from the posters`() {
        open()
        press(right, right, right, right, right, right)
        press(KeyEvent.KEYCODE_H, KeyEvent.KEYCODE_E)
        assertEquals("he", vm.uiState.value.query)
        press(KeyEvent.KEYCODE_DEL)
        assertEquals("h", vm.uiState.value.query)
        assertEquals("l", at())
    }
}
