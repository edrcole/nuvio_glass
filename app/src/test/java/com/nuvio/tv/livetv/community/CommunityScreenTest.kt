package com.nuvio.tv.livetv.community

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.franchise.ShareStatus
import com.nuvio.tv.franchise.SharedCard
import com.nuvio.tv.livetv.data.ChannelShare
import com.nuvio.tv.livetv.data.CustomChannelDef
import com.nuvio.tv.livetv.data.CustomChannelEntry
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.studio.StudioTitle
import com.nuvio.tv.livetv.studio.StudioTitleLoader
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** The community pages with a remote. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class CommunityScreenTest {
    private val clock = BroadcastFrameClock()
    private var nanos = 0L
    private lateinit var activity: ComponentActivity
    private lateinit var scope: CoroutineScope
    private val signedIn = MutableStateFlow(true)
    private val service = mockk<CommunityService>(relaxed = true)
    private val repository = mockk<LiveTvRepository>(relaxed = true)
    private val loader = mockk<StudioTitleLoader>(relaxed = true)
    private lateinit var vm: CommunityViewModel
    private var closed = false
    private val canvas = Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))

    private fun id(n: Int) = "%016x".format(n)
    private val ids = listOf("tt0903747", "tt0108778", "tt0386676", "tt0944947")
    private fun card(n: Int, pics: Int = 4) = ChannelCard(
        id(n), "Channel $n", "Maker", 1200 + n, 40 + n, n.toLong(), n % 2 == 0, 3, 1, 240, ids.take(pics).map { it to "Title" },
        if (n % 3 == 0) null else MainTime("Friends", 1200, (0..4).toSet())
    )
    private val cards = (1..9).map { card(it, (it - 1) % 4 + 1) }
    private val pack = ChannelPack(
        "Channel 1", true, "",
        listOf(PackTitle(true, ids[1], "Friends", 22, mapOf(2 to listOf(1..24), 3 to listOf(1..25))), PackTitle(true, ids[2], "The Office", 22, mapOf(1 to listOf(1..6))), PackTitle(false, "tt0111161", "A movie", 142, emptyMap())),
        listOf(PackSlot(0, 1200, (0..4).toSet(), 2, false, false), PackSlot(PackSlot.ANY_MOVIE, 1200, setOf(5, 6), 1, false, false)), emptySet()
    )
    private val mine = CustomChannelDef("mine", "Mine", "", 0L, true, "", listOf(CustomChannelEntry("movie", "tt0111161", "A movie", "tt0111161", null, null, "A movie", 60_000L)))
    private val maps = (1..10).map { SharedCard(id(100 + it), "Road map number $it", "Maker", 0xFF3E7BFF.toInt(), "star", 12, 30, it.toLong(), likes = 5, logo = "tt0145487", lang = if (it == 4) "es" else "en") }

    /** Null: the service has no list to search in yet. */
    private var finder: RoadFinder? = null
    private val searchable = RoadFinder(maps.mapIndexed { i, c ->
        RoadEntry(c.copy(count = i + 2), setOf(RoadGenre.DRAMA, if (i % 3 == 0) RoadGenre.SPORTS else RoadGenre.SCIFI), if (i == 1) RoadKind.SHOWS else RoadKind.MOVIES, listOf("Rocky", "Movie $i", "Rocky II"))
    })

    private fun open(start: CommunityStart = CommunityStart(), body: (@Composable () -> Unit)? = null) {
        every { service.canShare } returns true
        every { service.signedIn } returns signedIn
        every { service.isSignedIn } answers { signedIn.value }
        every { service.account } returns "me"
        coEvery { service.channels(any(), any(), any(), any()) } returns Listing(cards, listOf(cards[3].copy(why = 1), cards[4].copy(why = 0)), loading = false, langs = mapOf("en" to 7, "es" to 2))
        coEvery { service.maps(any(), any(), any()) } returns Listing(maps, listOf(maps[2].copy(why = 2)), loading = false, langs = mapOf("en" to 9, "es" to 1))
        coEvery { service.finder() } answers { finder }
        coEvery { service.channel(any()) } answers { cards.first { it.id == firstArg() } to pack }
        coEvery { service.me() } returns CommunityMe(1, listOf(OwnShare(id(9), "Mine", ShareStatus.LIVE, true, null, 5, 6, false)), emptyList(), setOf(id(2)))
        coEvery { service.like(any(), any(), any()) } returns 77
        coEvery { service.send(any(), any()) } returns ChannelShare(id(50), "me", "x")
        coEvery { repository.customChannels() } returns listOf(mine.copy(share = ChannelShare(id(9), "me", "")), mine.copy(id = "other", name = "Not shared yet"))
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
        vm = CommunityViewModel(
            activity.applicationContext, service, repository,
            mockk(relaxed = true) { every { makerName } returns flowOf("Me"); every { emblem(any()) } returns ""; every { names } returns kotlinx.coroutines.flow.MutableStateFlow(com.nuvio.tv.franchise.RoadNames()) },
            loader, mockk(relaxed = true) { every { settings } returns flowOf(LiveTvSettings()) }
        )
        // No pictures from the internet, except when someone wants to look at the pages.
        if (System.getenv("COMMUNITY_SHOTS") == null) coil3.SingletonImageLoader.setUnsafe(
            coil3.ImageLoader.Builder(activity).components { add(coil3.intercept.Interceptor { coil3.request.ErrorResult(null, it.request, java.io.IOException()) }) }.build()
        )
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(parent = recomposer) {
            NuvioTheme(appTheme = AppTheme.WHITE) { body?.invoke() ?: Community(start, onClose = { closed = true }, vm = vm) }
        }
        idle(60)
    }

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
        val dir = System.getenv("COMMUNITY_SHOTS") ?: return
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

    @Test fun `the remote reaches everything on the first page`() {
        open()
        assertEquals("tab-CHANNELS", vm.s.focused)
        shot("channels")
        press(right, right)
        assertEquals("tab-MINE", vm.s.focused)
        assertEquals(CommunityTab.CHANNELS, vm.tab)
        press(right)
        assertEquals("lang", vm.s.focused)
        press(right)
        assertEquals("sort", vm.s.focused)
        press(right)
        assertEquals("refresh", vm.s.focused)
        press(down)
        assertEquals("spot", vm.s.focused)
        val at = vm.spotAt
        press(right)
        assertEquals(1 - at, vm.spotAt)
        press(down)
        assertEquals("c-${id(1)}", vm.s.focused)
        press(down, down)
        assertEquals("c-${id(7)}", vm.s.focused)
        shot("channels-down")
        press(up, up, up, up)
        assertEquals("tab-CHANNELS", vm.s.focused)
    }

    @Test fun `holding OK likes a channel and a short press opens it`() {
        open()
        press(down, down)
        fun ok(action: Int, repeat: Int) = view().dispatchKeyEvent(KeyEvent(0, 0, action, ok, repeat))
        ok(KeyEvent.ACTION_DOWN, 0); idle(10)
        for (i in 1..8) { ok(KeyEvent.ACTION_DOWN, i); idle(4) }
        ok(KeyEvent.ACTION_UP, 0); idle(18)
        shot("heart")
        assertTrue(vm.isLiked(id(1)))
        assertNull(vm.card)
        coVerify(exactly = 1) { service.like(id(1), false, true) }
        idle(80)
        press(ok)
        assertEquals(id(1), vm.card?.id)
        assertEquals("add", vm.s.focused)
        assertEquals(77, vm.shown.items[0].likes)
    }

    @Test fun `a channel's page, its days and going back`() {
        open()
        press(down, down, ok)
        vm.day = 0
        idle()
        shot("channel")
        press(down)
        assertEquals("like", vm.s.focused)
        press(ok)
        shot("channel-liked")
        press(right)
        assertTrue(vm.s.focused!!.startsWith("t-") || vm.s.focused!!.startsWith("day-"))
        press(KeyEvent.KEYCODE_BACK)
        assertNull(vm.card)
        assertEquals("c-${id(1)}", vm.s.focused)
        assertFalse(closed)
        press(KeyEvent.KEYCODE_BACK)
        assertTrue(closed)
    }

    @Test fun `adding a channel saves it with the episodes found here`() {
        coEvery { loader.title("series", ids[1]) } returns StudioTitle("series:${ids[1]}", "Friends", "p", listOf(CustomChannelEntry("series", ids[1], "Friends", "v", 2, 3, "E", 1L)))
        coEvery { loader.title(any(), not(ids[1])) } returns null
        coEvery { repository.createCustomChannel(any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns mine.copy(id = "new", name = "Channel 1", from = id(1))
        open()
        press(down, down, ok, ok)
        assertEquals("add-ok", vm.s.focused)
        shot("add")
        // A window ignores OK for its first moments.
        idle(15)
        press(ok)
        idle(60)
        shot("added")
        assertNull(vm.window)
        assertEquals("watch", vm.s.focused)
        assertTrue(vm.s.notice.orEmpty().contains("2"))
        coVerify { service.count(id(1), true) }
        shot("added")
    }

    @Test fun `road maps have the same page`() {
        open(CommunityStart(maps = true))
        assertEquals("tab-MAPS", vm.s.focused)
        press(down, down)
        assertEquals("r-${id(101)}", vm.s.focused)
        shot("maps")
    }

    @Test fun `one language can be picked, and what isn't in it goes`() {
        open(CommunityStart(maps = true))
        coEvery { service.maps(any(), any(), "es") } returns Listing(maps.filter { it.lang == "es" }, listOf(maps[2]), loading = false, langs = mapOf("en" to 9, "es" to 1))
        press(right, right)
        assertEquals("lang", vm.s.focused)
        press(ok)
        assertEquals("l-", vm.s.focused)
        shot("languages")
        idle(15)
        press(down, down, ok)
        assertEquals("es", vm.only)
        assertNull(vm.window)
        assertEquals("lang", vm.s.focused)
        assertEquals(listOf(id(104)), vm.shownMaps.items.map { it.id })
        shot("only-spanish")
        press(right, ok)
        assertFalse(vm.top)
        press(KeyEvent.KEYCODE_BACK)
        assertTrue(closed)
    }

    @Test fun `road maps are searched by what is on them`() {
        finder = searchable
        open(CommunityStart(maps = true))
        shot("search-off")
        press(right, right)
        assertEquals("search", vm.s.focused)
        press(ok)
        assertEquals("field", vm.s.focused)
        assertTrue(vm.looking && vm.shownMaps.spot.isEmpty())
        vm.lookFor("rocky")
        idle()
        assertEquals("field", vm.s.focused)
        assertEquals(10, vm.shownMaps.items.size)
        shot("search-title")
        vm.lookFor("movie 7")
        idle()
        assertEquals(listOf(id(108)), vm.shownMaps.items.map { it.id })
        press(down)
        assertEquals("r-${id(108)}", vm.s.focused)
        press(up)
        assertEquals("field", vm.s.focused)
        press(right)
        assertEquals("filters", vm.s.focused)
        press(left)
        assertEquals("field", vm.s.focused)
        vm.lookFor("zzz")
        idle()
        shot("search-none")
        press(KeyEvent.KEYCODE_BACK)
        assertEquals("search", vm.s.focused)
        assertEquals("", vm.query)
        assertFalse(closed)
        press(down)
        assertEquals("spot", vm.s.focused)
        press(KeyEvent.KEYCODE_BACK)
        assertTrue(closed)
    }

    @Test fun `filters are picked beside the page and taken off above it`() {
        finder = searchable
        open(CommunityStart(maps = true))
        press(right, right, right)
        assertEquals("filters", vm.s.focused)
        press(ok)
        assertEquals("p-DRAMA", vm.s.focused)
        shot("filters")
        idle(15)
        press(right, right)
        assertEquals("p-SPORTS", vm.s.focused)
        press(ok)
        assertEquals(setOf(RoadGenre.SPORTS), vm.filters.genres)
        // Nothing to show with it: OK leaves it off.
        press(down)
        assertEquals("p-SHOWS", vm.s.focused)
        press(ok)
        assertTrue(vm.filters.kinds.isEmpty())
        press(left, ok)
        shot("filters-on")
        // The lengths take two lines.
        repeat(5) { press(down) }
        assertEquals("p-go", vm.s.focused)
        press(ok)
        assertNull(vm.window)
        assertEquals("filters", vm.s.focused)
        assertEquals(4, vm.shownMaps.items.size)
        shot("filtered")
        press(down)
        assertEquals("x-0", vm.s.focused)
        press(down)
        assertTrue(vm.s.focused!!.startsWith("r-"))
        press(up)
        assertEquals("x-0", vm.s.focused)
        press(ok)
        assertEquals(1, vm.filters.picked.size)
        assertEquals("filters", vm.s.focused)
        press(right, ok)
        assertEquals(RoadSort.NEWEST, vm.sort)
        vm.lookFor("zzz")
        idle()
        press(left, down, down)
        assertEquals("none-clear", vm.s.focused)
        shot("filtered-none")
        press(ok)
        assertTrue(vm.filters.picked.isEmpty())
        assertEquals("filters", vm.s.focused)
    }

    @Test fun `liking one that was found counts there too`() {
        finder = searchable
        open(CommunityStart(maps = true))
        vm.like(id(103), true, id(103))
        idle()
        assertEquals(77, vm.shownMaps.items.first { it.id == id(103) }.likes)
    }

    @Test fun `the service without languages still works`() {
        open()
        coEvery { service.channels(any(), any(), any(), any()) } returns Listing(cards, emptyList(), loading = false)
        vm.refresh()
        idle()
        assertTrue(vm.languages.isEmpty())
        press(down)
        assertEquals("c-${id(1)}", vm.s.focused)
        press(up)
        assertEquals("tab-CHANNELS", vm.s.focused)
    }

    @Test fun `chapters are read in the viewer's language`() {
        val o = org.json.JSONObject("""{"id":"${id(1)}","name":"Gru","by":"Fox","accent":"#e8a51a","emblem":"star","count":2,"at":1,"lang":"es",
            "pack":{"id":"x","name":"Gru","theme":{"accent":"#e8a51a","emblem":"star"},"nodes":[{"key":"n1","type":"movie","imdb":"tt2293640","title":"Minions","year":2015,"group":"Antes"},{"key":"n2","type":"movie","imdb":"tt1323594","title":"Despicable Me","year":2010,"group":"La familia"}],"routes":{"order":{"name":"Watch order","keys":["n1","n2"]}}},
            "words":{"Antes":"Before","La familia":"The family"}}""")
        val road = com.nuvio.tv.franchise.RoadShareJson.road(o)!!
        assertEquals("es", road.card.lang)
        assertEquals(listOf("Before", "The family"), road.translated().pack.nodes.map { it.group })
        assertTrue(road.translated().packJson.contains("The family"))
        assertEquals(listOf("Antes", "La familia"), road.pack.nodes.map { it.group })
        assertTrue(com.nuvio.tv.franchise.RoadShareJson.road(o.put("words", false))!!.noWords)
    }

    @Test fun `your own channels can be looked after`() {
        open()
        press(right, right, ok, down)
        assertEquals("y-mine", vm.s.focused)
        shot("mine")
        press(ok)
        assertEquals("own-first", vm.s.focused)
        shot("own")
        press(down, ok)
        assertEquals("stop-no", vm.s.focused)
        idle(15)
        press(ok)
        assertNull(vm.window)
        assertEquals("y-mine", vm.s.focused)
    }

    @Test fun `channels with a title start on the first of them`() {
        open(CommunityStart(with = ids[0], title = "A show"))
        assertEquals("spot", vm.s.focused)
        shot("with")
    }

    @Test fun `no answer leaves a way to try again`() {
        open()
        coEvery { service.maps(any(), any(), any()) } throws java.io.IOException()
        press(right, ok, down)
        assertEquals("retry", vm.s.focused)
        shot("failed")
    }

    @Test fun `sharing asks, sends and says so`() {
        var done = false
        open { ShareChannelWindow(mine.copy(id = "fresh", entries = mine.entries + CustomChannelEntry("series", "kitsu:1", "Odd one", "v", 1, 1, "E", 1L)), saved = true, vm = vm) { done = true } }
        shot("share")
        press(ok)
        coVerify { service.send(any(), "Me") }
        coVerify { repository.linkCustomChannel("fresh", ChannelShare(id(50), "me", "x")) }
        shot("sent")
        press(ok)
        assertTrue(done)
    }

    @Test fun `sharing without being signed in offers that first`() {
        signedIn.value = false
        open { ShareChannelWindow(mine, saved = false, vm = vm) {} }
        shot("share-signin")
        signedIn.value = true
        idle()
        press(ok)
        coVerify { service.send(any(), any()) }
    }
}
