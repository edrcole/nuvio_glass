package com.nuvio.tv.franchise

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
import org.json.JSONArray
import org.json.JSONObject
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

/** A shared road map's own page, with a remote. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class SharedRoadScreenTest {
    private val clock = BroadcastFrameClock()
    private var nanos = 0L
    private lateinit var activity: ComponentActivity
    private lateinit var scope: CoroutineScope
    private lateinit var vm: RoadBuilderViewModel
    private val canvas = Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
    private val share = mockk<RoadShareService>(relaxed = true)
    private val id = "%016x".format(7)

    private fun road(several: Boolean = false): SharedRoad {
        val ids = listOf("tt2293640" to "Minions", "tt5113040" to "Minions: The Rise of Gru", "tt1323594" to "Despicable Me", "tt1690953" to "Despicable Me 2", "tt3469046" to "Despicable Me 3", "tt7510222" to "Despicable Me 4")
        val nodes = JSONArray(ids.mapIndexed { i, (imdb, title) ->
            JSONObject().put("key", "n$i").put("type", "movie").put("imdb", imdb).put("title", title).put("year", 2010 + i).put("group", if (i < 2) "Antes de Gru" else "La familia")
        })
        return RoadShareJson.road(
            JSONObject().put("id", id).put("name", "Gru y los Minions").put("by", "Fox").put("accent", "#e8a51a").put("emblem", "star").put("count", 6).put("at", 1).put("lang", "es").put("adds", 9).put("likes", 4)
                .put("pack", JSONObject().put("id", "x").put("name", "Gru y los Minions").put("theme", JSONObject().put("accent", "#e8a51a").put("emblem", "star")).put("nodes", nodes)
                    .put("routes", JSONObject().put("order", JSONObject().put("name", "Watch order").put("keys", JSONArray(ids.indices.map { "n$it" }))).apply {
                        if (several) put("release", JSONObject().put("name", "Release order").put("keys", JSONArray(ids.indices.reversed().map { "n$it" })).put("chapters", JSONObject().put("n5", "La familia")))
                    }))
                .put("words", JSONObject().put("Antes de Gru", "Before Gru").put("La familia", "The family"))
        )!!
    }

    private fun open(several: Boolean = false) {
        val repository = mockk<FranchiseRepository>(relaxed = true) {
            every { state } returns MutableStateFlow(FranchiseState(emptyList(), FranchiseChoices(), WatchedSnapshot(), emptyMap(), emptySet(), null))
            every { mine } returns flowOf(emptyList())
            every { addedRoads } returns flowOf(emptyList())
            every { makerName } returns flowOf("Me")
            coEvery { images(any()) } returns null
            every { story } returns RoadStory(bundledPacks)
            every { synced } returns MutableStateFlow(true)
            every { names } returns MutableStateFlow(RoadNames())
            coEvery { withCast(any()) } answers { firstArg() }
        }
        every { share.canShare } returns true
        every { share.signedIn } returns MutableStateFlow(true)
        every { share.isSignedIn } returns true
        coEvery { share.get(any()) } returns road(several)
        coEvery { share.likes() } returns (emptySet<String>() to emptySet())
        coEvery { share.like(any(), any()) } returns 5
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
        if (System.getenv("ROAD_SHOTS") == null) coil3.SingletonImageLoader.setUnsafe(
            coil3.ImageLoader.Builder(activity).components { add(coil3.intercept.Interceptor { coil3.request.ErrorResult(null, it.request, java.io.IOException()) }) }.build()
        )
        vm = RoadBuilderViewModel(activity.applicationContext, repository, share, mockk(relaxed = true))
        vm.openShared(id)
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(parent = recomposer) {
            NuvioTheme(appTheme = AppTheme.WHITE) { RoadBuilderScreen({}, {}, {}, {}, {}, {}, vm) }
        }
        idle(80)
    }

    @Test fun `orders are set up, added, arranged and removed with the remote`() {
        open()
        val movies = listOf("tt0903624", "tt1170358", "tt2310332", "tt0120737", "tt0167261", "tt0167260").mapIndexed { i, id ->
            RoadItem.Stop(id, 100 + i, false, "Film ${i + 1}", if (i < 3) 2012 + i else 1998 + i)
        } + RoadItem.Stop("tt9999999", 999, false, "Nobody knows", 2020)
        vm.startEmpty()
        idle(80)
        assertEquals("su:RELEASE", vm.focused)
        shot("order-pick")
        press(ok)
        assertEquals("q", vm.focused)
        movies.forEach(vm::toggle)
        idle()
        assertEquals("Film 4", vm.draft.stops.first().title)
        press(KeyEvent.KEYCODE_BACK)
        assertEquals("t:add", vm.focused)
        shot("order-release")
        press(up)
        assertEquals("or:0", vm.focused)
        press(right)
        assertEquals("t:order", vm.focused)
        shot("order-add-help")
        press(ok)
        assertEquals("no:STORY", vm.focused)
        shot("order-add")
        press(ok)
        assertEquals("or:1", vm.focused)
        assertEquals(OrderKind.STORY, vm.order.kind)
        assertEquals(listOf("Film 1", "Nobody knows"), vm.draft.stops.let { listOf(it.first().title, it.last().title) })
        assertEquals(1, vm.lost.size)
        shot("order-story")
        press(ok)
        assertEquals("og:first", vm.focused)
        press(KeyEvent.KEYCODE_BACK)
        assertEquals("or:1", vm.focused)
        // The first title, picked up: it is theirs to arrange from then on.
        press(down, down, ok)
        assertEquals("o:move", vm.focused)
        press(ok)
        assertEquals(false, vm.order.auto)
        press(KeyEvent.KEYCODE_BACK)
        assertEquals(true, vm.order.auto)
        shot("order-title")
        press(KeyEvent.KEYCODE_BACK)
        vm.openOrders()
        idle()
        press(ok)
        assertEquals("so:0", vm.focused)
        press(ok, right, ok)
        assertEquals(2, vm.picked.size)
        shot("order-picks")
        press(up)
        assertEquals("so:done", vm.focused)
        press(ok)
        assertEquals(OrderKind.SHORT, vm.order.kind)
        assertEquals("or:2", vm.focused)
        vm.openOrders()
        idle()
        assertEquals("no:OWN", vm.focused)
        press(ok)
        vm.renameOrder("First time watching it")
        vm.orderNameDone()
        idle()
        assertEquals("or:3", vm.focused)
        shot("order-four")
        press(ok, down, down, ok)
        assertEquals("og:no", vm.focused)
        shot("order-remove")
        press(down, ok)
        assertEquals(3, vm.draft.orders.size)
        assertEquals("or:2", vm.focused)
        vm.preview()
        idle(120)
        shot("order-road")
    }

    @Test fun `a shared road map shows each of its orders`() {
        open(several = true)
        shot("road-orders")
        press(down)
        assertEquals("oo:0", vm.focused)
        press(right, ok)
        assertEquals(1, vm.shownOrder)
        shot("road-orders-second")
        press(down)
        assertTrue(vm.focused!!.startsWith("x:"))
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
        val dir = System.getenv("ROAD_SHOTS") ?: return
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

    @Test fun `it is read in the viewer's language, liked, and its titles can be reached`() {
        open()
        assertEquals("add", vm.focused)
        assertEquals("Before Gru", vm.roadShown!!.pack.nodes.first().group)
        shot("road")
        press(right, right, right)
        assertEquals("like", vm.focused)
        press(ok)
        assertEquals(true, vm.roadLiked)
        assertEquals(5, vm.roadLikes)
        coVerify(exactly = 1) { share.like(id, true) }
        press(right)
        assertEquals("orig", vm.focused)
        press(ok)
        assertEquals("Antes de Gru", vm.roadShown!!.pack.nodes.first().group)
        assertEquals("orig", vm.focused)
        press(down)
        assertTrue(vm.focused!!.startsWith("x:"))
        shot("road-original")
    }

    @Test fun `reporting asks why first`() {
        open()
        press(right, right, right, right, right)
        assertEquals("ask-report", vm.focused)
        press(ok)
        assertEquals(RoadAsk.REPORT, vm.ask)
        assertEquals("report:0", vm.focused)
        shot("road-report")
        press(KeyEvent.KEYCODE_BACK)
        assertEquals(RoadAsk.NONE, vm.ask)
        assertEquals("ask-report", vm.focused)
    }
}
