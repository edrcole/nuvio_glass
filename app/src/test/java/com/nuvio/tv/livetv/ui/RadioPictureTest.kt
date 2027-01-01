package com.nuvio.tv.livetv.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.player.RadioNow
import com.nuvio.tv.livetv.player.RadioSong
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class RadioPictureTest {
    private val channel = LiveChannel("k", "s", "List", "Harbor Radio", null, null, null, "g", "Radio", 7, "http://127.0.0.1/r")

    private fun draw(name: String, now: RadioNow, program: EpgProgram?, find: suspend (RadioSong) -> String?): Bitmap {
        val clock = BroadcastFrameClock()
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        val scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(parent = recomposer) {
            NuvioTheme {
                Box(Modifier.fillMaxSize()) {
                    RadioCard(now, channel, program, false, Modifier.fillMaxSize(), find)
                    RadioCard(now, channel, program, false, Modifier.offset(640.dp, 10.dp).size(300.dp, 169.dp), find)
                }
            }
        }
        val view = activity.window.decorView
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        var nanos = 0L
        repeat(60) {
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            nanos += 20_000_000L
            clock.sendFrame(nanos)
            view.draw(Canvas(b))
        }
        System.getenv("AUDIO_SHOTS")?.let { d -> File(d).mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        scope.cancel()
        return b
    }

    @Test fun `a song with its cover, and a station without one`() {
        val art = File.createTempFile("cover", ".png").apply {
            val c = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(0xFFE0703A.toInt()); Canvas(b).drawCircle(150f, 150f, 80f, android.graphics.Paint().apply { color = 0xFFFFE0A0.toInt() }) }
            outputStream().use { c.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val song = draw("radio-song", RadioNow(true, RadioSong("Low Tide, Late Sun", "Marlow & the Keys")), null) { art.toURI().toString() }
        val none = draw("radio-none", RadioNow(true), EpgProgram(1_760_000_400_000, 1_760_011_200_000, "The Evening Show")) { error("nothing to look for") }
        art.delete()
        assertTrue(!song.sameAs(none))
    }
}
