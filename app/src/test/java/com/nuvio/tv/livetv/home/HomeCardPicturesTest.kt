package com.nuvio.tv.livetv.home

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.ui.components.ContinueWatchingCard
import com.nuvio.tv.ui.components.HomeCardChoice
import com.nuvio.tv.ui.components.HomeCardChoices
import com.nuvio.tv.ui.components.HomeCardSizes
import com.nuvio.tv.ui.screens.home.ContinueWatchingItem
import com.nuvio.tv.ui.screens.home.NextUpInfo
import com.nuvio.tv.ui.theme.NuvioTheme
import java.io.File
import java.time.Duration
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Live TV and Upcoming cards on Home, in every style and at the smallest and the usual size. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class HomeCardPicturesTest {
    private val sizes = HomeCardSizes(DpSize(209.dp, 118.dp), DpSize(265.dp, 106.dp), DpSize(114.dp, 171.dp), 12.dp, 126)
    private val now = 1_800_000_000_000L
    private fun entry(n: Int, name: String, title: String?) = LiveTvViewModel.HomeRowEntry(
        LiveChannel("k$n", "s", "s", name, null, null, null, "g", "g", 200 + n, ""),
        title?.let { EpgProgram(now - 1_800_000, now + 2_280_000, it) }, title?.let { EpgProgram(now + 2_280_000, now + 5_880_000, "Later on") }
    )
    private fun upcoming(n: Int, name: String, days: Long) = ContinueWatchingItem.NextUp(
        NextUpInfo("tt$n", "series", name, null, null, null, "tt$n:3:4", 3, 4, "The one after", null, null, LocalDate.now().plusDays(days).toString(), false, null, 0L, sortTimestamp = 0L)
    )

    @Test fun `every style at the usual and the smallest size`() {
        listOf(126, 88).forEach { size -> ContinueWatchingCardStyle.entries.forEach { draw(it, size) } }
    }

    private fun draw(style: ContinueWatchingCardStyle, size: Int) {
        val card = sizes.of(HomeCardChoice(style, size), HomeCardChoices())
        val clock = BroadcastFrameClock()
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        val scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        val live = mutableMapOf<Int, Int>()
        activity.setContent(parent = recomposer) {
            NuvioTheme(appTheme = AppTheme.WHITE) {
                Column(Modifier.padding(30.dp), Arrangement.spacedBy(20.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(entry(1, "Metro Sports", "City Cup: Harbor vs. Northside"), entry(2, "Halo News 24", "News"), entry(3, "No guide", null)).forEachIndexed { i, e ->
                            HomeCard(Modifier.onSizeChanged { live[i] = it.height }, entry = e, now = now, playing = i == 1, card = card, showNext = i == 0, use24h = false, onClick = {})
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(upcoming(1, "Severance", 0), upcoming(2, "The Last of Us and a long name", 1), upcoming(3, "Reacher", 4)).forEach {
                            ContinueWatchingCard(it, {}, {}, cardWidth = card.width, imageHeight = card.height, cardStyle = card.style, isUpcomingCard = true)
                        }
                    }
                }
            }
        }
        var nanos = 0L
        val blank = Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
        repeat(40) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            nanos += 20_000_000L
            clock.sendFrame(nanos)
            activity.window.decorView.draw(blank)
        }
        // Cards of one row are equally tall, whatever is known about the channel.
        assertEquals(3, live.size)
        assertEquals(1, live.values.toSet().size)
        assertTrue(live.values.first() >= card.height.value * 2 - 1)
        System.getenv("ROAD_SHOTS")?.let { dir ->
            val view: View = activity.window.decorView
            val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(picture).apply { drawColor(0xFF0D0D0D.toInt()) })
            File(dir, "home-${style.name.lowercase()}-$size.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        scope.cancel()
    }
}
