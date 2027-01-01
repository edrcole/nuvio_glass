package com.nuvio.tv.kids

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.ui.theme.NuvioTheme
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The parent's page, its lists and the pages a child can meet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class KidsPicturesTest {
    private val rules = KidsRules(
        on = true, live = (1..12).map { "k$it" }.toSet(), tube = List(3) { KidsTubeChannel("UC$it", "Channel $it") }, roads = mapOf("a" to KidsRoad("A", emptySet()))
    )
    private fun channel(n: Int, name: String, group: String) = LiveChannel("k$n", "s", "s", name, null, null, null, group, group, n, "")

    @Test fun setup() = draw("kids-setup") { KidsStage { KidsMain("Mia", rules, HomeLayout.MODERN, KidsSetupPage.MAIN, "1234 5678 9012", {}, {}, {}, {}, {}) } }

    @Test fun off() = draw("kids-setup-off") { KidsStage { KidsMain("Mia", KidsRules(), HomeLayout.MODERN, KidsSetupPage.MAIN, null, {}, {}, {}, {}, {}) } }

    @Test fun live() = draw("kids-live") {
        val groups = listOf(
            KidsGroup("Kids", listOf("Cartoon Corner", "Tiny Tales", "Puzzle Park", "Junior Science").mapIndexed { i, n -> channel(i + 1, n, "Kids") }),
            KidsGroup("News", List(4) { channel(20 + it, "News $it", "News") }), KidsGroup("Movies", List(9) { channel(40 + it, "Movies $it", "Movies") })
        )
        KidsStage { KidsLive("Mia", "Alex", groups, false, setOf("k1", "k2"), {}, {}) }
    }

    @Test fun roads() = draw("kids-roads") {
        KidsStage {
            KidsList("Road maps for Mia", "Approving one allows every title in it, whatever its rating. Titles added to it later are not included.", false, {}) { _ ->
                items(listOf("Toy Workshop" to "5 titles · up to PG", "Space Rangers" to "11 titles · up to PG-13 · 2 titles without a rating")) { (n, t) -> KidsPick(n, t, n[0] == 'T') {} }
            }
        }
    }

    private val moment = KidsMoment(30 * 1440L * 60_000 + 17 * 3_600_000L, "2026-12-30", 17 * 3600, 3)
    private val time = KidsTime(limit = true, hours = true)

    @Test fun time() = draw("kids-time") {
        KidsStage { KidsTimesPage("Mia", time, KidsDay("2026-12-30", mapOf("a" to 4500), mapOf("x" to KidsAdded("x", 30))), moment, KidsOn("Boat Film", "Den TV"), true, {}, {}, {}) }
    }

    @Test fun timeOff() = draw("kids-time-off") { KidsStage { KidsTimesPage("Mia", KidsTime(), KidsDay("2026-12-30"), moment, null, false, {}, {}, {}) } }

    @Test fun timeUp() = draw("kids-time-up") { KidsTimeUpPage(time, KidsDay("2026-12-30", mapOf("a" to 7200)), moment, true, {}, {}) }

    @Test fun closed() = draw("kids-time-closed") { KidsTimeUpPage(time, KidsDay("2026-12-30"), moment.copy(second = 21 * 3600), false, {}, {}) }

    @Test fun add() = draw("kids-time-add", dialog = true) { KidsAddDialog(2) {} }

    @Test fun ask() = draw("kids-ask") { KidsAskBox("Ask a parent", "Night Harbor is rated PG-13.", null, {}, {}, {}) }

    @Test fun pin() = draw("kids-pin", dialog = true) { KidsPinPad("Leave the kids profile", "Enter the parent PIN", other = "Use the recovery code" to {}, onDismiss = {}) {} }

    private fun draw(name: String, dialog: Boolean = false, content: @Composable () -> Unit) {
        val clock = BroadcastFrameClock()
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        val scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(parent = recomposer) { NuvioTheme(appTheme = AppTheme.WHITE) { content() } }
        fun view(): View = (if (dialog) org.robolectric.shadows.ShadowDialog.getLatestDialog()?.window?.decorView else null) ?: activity.window.decorView
        var nanos = 0L
        val blank = Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
        repeat(40) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            nanos += 20_000_000L
            clock.sendFrame(nanos)
            view().draw(blank)
        }
        val v = view()
        assertTrue(v.width > 0 && v.height > 0)
        System.getenv("ROAD_SHOTS")?.let { dir ->
            val picture = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(picture))
            File(dir, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        scope.cancel()
    }
}
