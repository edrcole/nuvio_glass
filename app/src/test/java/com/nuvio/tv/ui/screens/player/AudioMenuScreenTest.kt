package com.nuvio.tv.ui.screens.player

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
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.Stream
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

/** The player's audio menu, with a remote: its own tracks, another source, and lining the two up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class AudioMenuScreenTest {
    private val clock = BroadcastFrameClock()
    private var nanos = 0L
    private lateinit var activity: ComponentActivity
    private lateinit var scope: CoroutineScope
    private val canvas = Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))

    private val own = listOf(TrackInfo(0, "English", "en", codec = "TrueHD Atmos", channelCount = 8), TrackInfo(1, "English commentary", "en", codec = "AC-3", channelCount = 2))
    private val french = TrackInfo(2, "French", "fr", codec = "AC-3", channelCount = 6, isExternalAudio = true)
    private val choices = AudioSourceChoices(
        listOf(
            choice("a", listOf("French", "English"), "1080p Blu-ray, 5.1, 11 GB, Example add-on", true),
            choice("b", listOf("French"), "1080p WEB, Stereo, 4 GB, Example add-on", false),
            choice("c", listOf("Spanish"), "720p WEB, 2 GB, Example add-on", false),
            choice("d", emptyList(), "1080p WEB, 5 GB, Example add-on", false)
        ), 4
    )

    private var tracks by mutableStateOf(own)
    private var selected by mutableStateOf(0)
    private var listOpen by mutableStateOf(false)
    private var picking by mutableStateOf<String?>(null)
    private var failed by mutableStateOf<String?>(null)
    private var sync by mutableStateOf(AudioAutoSync.IDLE)
    private var delayMs by mutableStateOf(0)
    private var warning by mutableStateOf<String?>(null)
    private var classic by mutableStateOf(false)
    private var offered by mutableStateOf(choices)
    private var loading by mutableStateOf(false)
    private var reloads = 0
    private var wanted = emptyList<String>()
    private var closed = false

    private fun choice(key: String, languages: List<String>, detail: String, same: Boolean) = AudioSourceChoice(
        Stream(key, null, null, "https://example.com/$key.mkv", null, null, null, null, null, "Example add-on", null), key, languages, detail, same
    )

    private fun open() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
        val context = android.os.Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(parent = recomposer) {
            NuvioTheme(appTheme = AppTheme.WHITE) {
                Box(Modifier.fillMaxSize().background(Color(0xFF2A3A4A))) {
                    androidx.activity.compose.BackHandler { if (listOpen) listOpen = false else closed = true }
                    AudioSelectionOverlay(
                        visible = true, tracks = tracks, selectedIndex = selected, audioDelayMs = delayMs,
                        audioAmplificationDb = 0, isAmplificationAvailable = true, centerMixLevelDb = 0, isCenterMixAvailable = false,
                        nightMode = com.nuvio.tv.data.local.NightMode.OFF, isNightModeAvailable = true, persistAmplification = false,
                        onTrackSelected = { selected = it }, onAudioDelayChange = { delayMs = it }, onAmplificationChange = {},
                        onCenterMixLevelChange = {}, onNightModeChange = {}, onPersistAmplificationChange = {}, onDismiss = { closed = true },
                        fullScreen = classic, audioLengthWarning = warning,
                        externalAudioSourceName = "1080p Blu-ray, 5.1, 11 GB, Example add-on",
                        onChooseExternalAudioSource = { listOpen = true },
                        sources = if (listOpen) AudioSourcePage(offered, loading, picking, failed, { choice, _ -> picking = choice.key }, { reloads++ }, wanted) else null,
                        autoSync = sync, onAutoSync = { sync = AudioAutoSync.RUNNING }
                    )
                }
            }
        }
        idle(80)
    }

    private fun idle(frames: Int = 40) = repeat(frames) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        Thread.sleep(1)
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        nanos += 20_000_000L
        clock.sendFrame(nanos)
        view().draw(canvas)
    }

    private fun view(): View = activity.window.decorView

    private fun press(vararg codes: Int) = codes.forEach {
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, it))
        view().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, it))
        idle()
    }

    /** Pictures of the menu, only when a folder for them is given. */
    private fun shot(name: String) {
        val dir = System.getenv("AUDIO_SHOTS") ?: return
        val b = Bitmap.createBitmap(view().width, view().height, Bitmap.Config.ARGB_8888)
        view().draw(Canvas(b))
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val ok = KeyEvent.KEYCODE_DPAD_CENTER
    private val down = KeyEvent.KEYCODE_DPAD_DOWN
    private val up = KeyEvent.KEYCODE_DPAD_UP
    private val left = KeyEvent.KEYCODE_DPAD_LEFT
    private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val back = KeyEvent.KEYCODE_BACK

    /** The new player is up with the picked source's sound, as the app does it. */
    private fun soundArrives() {
        tracks = own + french
        selected = 2
        picking = null
        listOpen = false
        idle(60)
    }

    @After fun close() { if (::scope.isInitialized) scope.cancel() }

    @Test fun `another source is picked by language, and its sound lined up`() {
        open()
        shot("menu")
        press(down, down, ok)
        assertTrue(listOpen)
        shot("sources")
        // Up past the filters to the languages, along to French, and back down to the first French one.
        press(up, up, right, ok, down, down)
        shot("sources-french")
        press(down, ok)
        assertEquals("b", picking)
        shot("sources-getting")
        press(up, ok)
        assertEquals("only one at a time", "b", picking)
        soundArrives()
        warning = "This source is 4:10 shorter than your video, so the sound may drift. A source marked Same version fits better."
        idle()
        shot("chosen")
        // From the chosen track: the row to change it, then automatic sync.
        press(down, down, ok)
        assertEquals(AudioAutoSync.RUNNING, sync)
        shot("sync-running")
        delayMs = 350
        sync = AudioAutoSync.MATCHED
        idle()
        shot("sync-matched")
        press(back)
        assertTrue(closed)
    }

    @Test fun `the remote keeps its place while sources arrive and when one fails`() {
        offered = AudioSourceChoices()
        open()
        press(down, down, ok)
        assertTrue(listOpen)
        // Not looking yet, then looking: nothing says there are none, and OK does nothing.
        press(ok)
        loading = true
        idle(80)
        shot("sources-looking")
        press(ok)
        assertEquals(0, reloads)
        offered = AudioSourceChoices(choices.list.drop(1))
        idle()
        press(down)
        // More arrive above it: still on the same one.
        offered = choices
        loading = false
        idle()
        press(ok)
        assertEquals("c", picking)
        picking = null
        failed = "c"
        idle()
        shot("sources-kept")
        press(up, ok)
        assertEquals("b", picking)
        // Its row goes away with a reload that finds nothing: there is a row to try again with.
        picking = null
        offered = AudioSourceChoices()
        idle(100)
        shot("sources-none")
        press(ok)
        assertEquals(1, reloads)
    }

    @Test fun `a long list is short at first, opens on the viewer's language, and left goes to its top`() {
        wanted = listOf("German", "English")
        offered = AudioSourceChoices(
            listOf(AudioSourceChoice(choices.list[1].stream, "fr", listOf("French"), "5.1, 8 GB, 1080p Blu-ray, Example add-on", true, "5.1")) +
                (1..12).map { n -> AudioSourceChoice(choices.list[0].stream, "e$n", listOf("English"), "5.1, $n GB, 1080p Blu-ray, Example add-on", true, "5.1") } +
                AudioSourceChoice(choices.list[0].stream, "atmos", listOf("English"), "Atmos, 60 GB, 4K Blu-ray, Example add-on", false, "Atmos", true)
        )
        open()
        press(down, down, ok)
        shot("sources-long")
        // Three with the same sound, the lossless one, then the row that shows the rest.
        press(ok)
        assertEquals("e1", picking)
        picking = null
        press(down, down, down, ok)
        assertEquals("atmos", picking)
        picking = null
        press(down, ok)
        idle()
        repeat(12) { press(down) }
        shot("sources-every")
        press(ok)
        assertEquals("atmos", picking)
        picking = null
        // To the top: the chosen language has the remote, and All is one to the left of French.
        press(left)
        shot("sources-top")
        press(left, left, ok, down, down, ok)
        assertEquals("fr", picking)
    }

    @Test fun `filters that leave nothing can be cleared`() {
        offered = AudioSourceChoices(listOf(
            AudioSourceChoice(choices.list[0].stream, "a", listOf("French"), "Atmos, 9 GB", false, "Atmos"),
            AudioSourceChoice(choices.list[1].stream, "b", listOf("French"), "5.1, 30 GB", false, "5.1", true)
        ))
        open()
        press(down, down, ok)
        // One language, so only the filters: Atmos, then Lossless.
        press(left, ok, right, right, ok)
        shot("sources-no-match")
        press(down, ok)
        idle()
        press(ok)
        assertEquals("a", picking)
    }

    @Test fun `the separate sound is known by its mark after the player joined the two`() {
        assertTrue(ExternalAudioTrackTagging.isTagged("1:nuvio-ext-audio:2"))
        assertTrue(ExternalAudioTrackTagging.isTagged("nuvio-ext-audio:2"))
        assertFalse(ExternalAudioTrackTagging.isTagged("0:2"))
        assertEquals("2", ExternalAudioTrackTagging.untag("1:nuvio-ext-audio:2"))
    }

    @Test fun `back from the list returns to the row that opened it`() {
        open()
        press(down, down, ok)
        assertTrue(listOpen)
        failed = "a"
        idle()
        shot("sources-failed")
        press(back)
        assertFalse(listOpen)
        assertFalse(closed)
        press(ok)
        assertTrue(listOpen)
    }

    @Test fun `automatic sync is only there for another source's sound`() {
        tracks = own + french
        selected = 0
        open()
        press(down, down, down, down, ok)
        assertEquals(AudioAutoSync.IDLE, sync)
    }

    @Test fun `the classic menu has it too`() {
        classic = true
        open()
        shot("classic")
        press(down, down, ok)
        assertTrue(listOpen)
        shot("classic-sources")
        press(ok)
        assertEquals("a", picking)
        soundArrives()
        shot("classic-chosen")
    }
}
