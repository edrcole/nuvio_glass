package com.nuvio.tv.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class MusicEqualizerTest {

    // ---- the sound itself ----

    private fun processor(curve: MusicEqCurve) = MusicEqAudioProcessor().apply {
        setCurve(curve)
        configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        flush()
    }

    private fun MusicEqAudioProcessor.play(samples: ShortArray): ShortArray {
        val input = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
        samples.forEach(input::putShort)
        input.flip()
        queueInput(input)
        val out = output.order(ByteOrder.nativeOrder())
        return ShortArray(out.remaining() / 2) { out.short }
    }

    /** A tone on the left only; the right stays silent. */
    private fun tone(hz: Double, frames: Int, level: Double = 0.1, from: Int = 0) = ShortArray(frames * 2) { i ->
        if (i % 2 == 0) (sin(2 * PI * hz * (from + i / 2) / 48_000) * level * 32767).toInt().toShort() else 0
    }

    private fun ShortArray.leftDb(skipFrames: Int): Double {
        val left = filterIndexed { i, _ -> i % 2 == 0 }.drop(skipFrames)
        return 20 * log10(sqrt(left.sumOf { (it / 32768.0) * (it / 32768.0) } / left.size))
    }

    @Test
    fun flatLeavesEverySampleAlone() {
        val samples = ShortArray(4_000) { (it * 7919 % 65_536 - 32_768).toShort() }
        assertArrayEquals(samples, processor(MusicEqCurve.FLAT).play(samples))
    }

    @Test
    fun aSliderChangesItsOwnPitchByWhatItSaysAndKeepsChannelsApart() {
        val bands = MusicEqBands.FLAT.toMutableList().also { it[5] = 6 }
        val curve = MusicEqCurve(MusicEqBands.filters(bands), 0.0)
        val at1k = processor(curve).play(tone(1_000.0, 48_000))
        assertEquals(6.0, at1k.leftDb(4_800) - tone(1_000.0, 48_000).leftDb(4_800), 0.1)
        assertTrue(at1k.filterIndexed { i, _ -> i % 2 == 1 }.all { it.toInt() == 0 })
        val at62 = processor(curve).play(tone(62.0, 48_000))
        assertEquals(0.0, at62.leftDb(4_800) - tone(62.0, 48_000).leftDb(4_800), 0.2)
    }

    @Test
    fun changingWhileItPlaysTakesEffectWithoutAClick() {
        val processor = processor(MusicEqCurve.FLAT)
        val before = processor.play(tone(200.0, 4_800, 0.3))
        processor.setCurve(MusicEqCurve(MusicEqBands.filters(List(10) { 6 }), -12.0))
        val after = processor.play(tone(200.0, 9_600, 0.3, from = 4_800))
        val left = (before + after).filterIndexed { i, _ -> i % 2 == 0 }.map { it.toInt() }
        // The steepest step a 200 Hz tone at this level takes by itself is about 257.
        val steepest = left.zipWithNext { a, b -> abs(b - a) }.max()
        assertTrue("jump of $steepest", steepest < 420)
        assertTrue(abs(after.leftDb(4_800) - before.leftDb(0)) > 1.0)
    }

    @Test
    fun automaticTrimLeavesRoomForTheLoudestBoost() {
        val sound = MusicEqSound(bands = listOf(12, 12, 9, 0, 0, 0, 0, 0, 6, 12))
        assertTrue(sound.preampDb < -11.0)
        listOf(31.0, 62.0, 125.0, 1_000.0, 16_000.0).forEach { hz ->
            assertTrue(sound.response.gainDbAt(hz) + sound.preampDb <= 0.05)
        }
        assertEquals(0.0, MusicEqSound(bands = List(10) { -3 }).preampDb, 0.0)
        assertEquals(-6.0, sound.copy(trimDb = -6).preampDb, 0.0)
    }

    // ---- corrections ----

    @Test
    fun readsAutoEqFiles() {
        val filters = MusicEqParser.parse(
            """
            Preamp: -6.3 dB
            Filter 1: ON LSC Fc 105 Hz Gain 6.5 dB Q 0.70
            Filter 2: OFF PK Fc 125 Hz Gain -2.7 dB Q 0.55
            Filter 3: ON PK Fc 8445 Hz Gain 3.3 dB Q 1.61
            Filter 4: ON LPQ Fc 50 Hz Gain 0.0 dB Q 0.70
            """.trimIndent()
        )!!
        assertEquals(
            listOf(
                MusicEqFilter(MusicEqFilterType.LOW_SHELF, 105.0, 6.5, 0.7),
                MusicEqFilter(MusicEqFilterType.PEAK, 8445.0, 3.3, 1.61)
            ),
            filters
        )
        assertNull(MusicEqParser.parse("Preamp: -3.0 dB"))
        assertNull("a file that only names another", MusicEqParser.parse("iir-autoeq.txt"))
    }

    @Test
    fun readsSpinoramaFiles() {
        val filters = MusicEqParser.parse(
            """
            EQ for Bose TV Speaker Soundbar computed from ErinsAudioCorner data
            Preference Score 1.35 with EQ 4.41

            Preamp: -4.1 dB

            Filter  1: ON LS Fc    58 Hz Gain +2.85 dB Q 1.22
            Filter  2: ON PK Fc   138 Hz Gain -2.75 dB Q 1.11
            """.trimIndent()
        )!!
        assertEquals(MusicEqFilter(MusicEqFilterType.LOW_SHELF, 58.0, 2.85, 1.22), filters[0])
        assertEquals(MusicEqFilter(MusicEqFilterType.PEAK, 138.0, -2.75, 1.11), filters[1])
    }

    @Test
    fun findsModelsAndTheirAddresses() {
        val headphones = MusicEqParser.parseHeadphones(
            """
            # Index
            - [Sennheiser HD 600](./oratory1990/over-ear/Sennheiser%20HD%20600) by oratory1990
            - [1MORE Aero (ANC Off)](./HypetheSonics/GRAS%20RA0045%20in-ear/1MORE%20Aero%20(ANC%20Off)) by HypetheSonics on GRAS RA0045
            """.trimIndent()
        )
        val models = headphones + MusicEqParser.parseSpeakers("Bose TV Speaker Soundbar\r\nSonos Five\n\n")
        assertEquals(listOf("Sennheiser HD 600"), MusicEqParser.search(models, "hd600", 10).map { it.name })
        assertEquals(listOf("Bose TV Speaker Soundbar"), MusicEqParser.search(models, "soundbar bose", 10).map { it.name })
        assertTrue(MusicEqParser.search(models, " - ", 10).isEmpty())
        assertEquals(
            "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/oratory1990/over-ear/Sennheiser%20HD%20600/Sennheiser%20HD%20600%20ParametricEQ.txt",
            MusicEqCatalog.address(headphones[0]).toString()
        )
        assertEquals(
            "https://raw.githubusercontent.com/spinorama-org/spinorama/HEAD/datas/eq/Bose%20TV%20Speaker%20Soundbar/iir-autoeq.txt",
            MusicEqCatalog.address(models[2]).toString()
        )
    }

    // ---- tuning by ear ----

    /** Picks whichever side has more (or less) in [band], the way someone who wants that would. */
    private fun tune(seed: Int, wantsMore: Boolean, band: Int): List<Int> {
        var tuning = MusicEarTuning(MusicEqBands.FLAT, seed)
        while (!tuning.finished) {
            val round = tuning.round!!
            tuning = tuning.choose(
                when {
                    round.a[band] == round.b[band] -> MusicEarChoice.SAME
                    (round.a[band] > round.b[band]) == wantsMore -> MusicEarChoice.A
                    else -> MusicEarChoice.B
                }
            )
        }
        return tuning.result
    }

    @Test
    fun tuningFollowsWhatThePersonPrefersWhicheverLetterItHas() {
        listOf(0, 1, -1, 0x5555, 123_456).forEach { seed ->
            assertEquals(6, tune(seed, wantsMore = true, band = 0)[0])
            assertEquals(-6, tune(seed, wantsMore = false, band = 9)[9])
            assertEquals(0, tune(seed, wantsMore = true, band = 0)[9])
        }
    }

    @Test
    fun hearingNoDifferenceChangesNothingAndGoingBackUndoesARound() {
        var tuning = MusicEarTuning(listOf(1, 2, 3, 0, 0, 0, 0, 0, 0, -4), 7)
        repeat(8) { tuning = tuning.choose(MusicEarChoice.SAME) }
        assertTrue(tuning.finished)
        assertEquals(tuning.base, tuning.result)
        assertNull(tuning.round)
        val started = MusicEarTuning(MusicEqBands.FLAT, 7)
        assertEquals(started, started.choose(MusicEarChoice.A).back())
        assertEquals(started, started.back())
    }

    @Test
    fun comparedSoundsAreEquallyLoudAndNeverTooLoud() {
        val state = MusicEqState(enabled = true, setup = MusicEqSetup.SOUNDBAR)
        val tuning = MusicEarTuning(state.sound.bands, 3)
        val round = tuning.round!!
        val a = MusicEqualizer.curveFor(state, MusicEqListening.EAR_A, tuning)
        val b = MusicEqualizer.curveFor(state, MusicEqListening.EAR_B, tuning)
        fun response(bands: List<Int>) = MusicEqResponse(MusicEqBands.filters(bands))
        assertEquals(response(round.a).loudnessDb + a.preampDb, response(round.b).loudnessDb + b.preampDb, 0.001)
        assertTrue(response(round.a).peakDb + a.preampDb <= 0.001)
        assertTrue(response(round.b).peakDb + b.preampDb <= 0.001)

        val original = MusicEqualizer.curveFor(state, MusicEqListening.ORIGINAL, null)
        assertTrue(original.filters.isEmpty())
        assertEquals(state.sound.response.loudnessDb + state.sound.preampDb, original.preampDb, 0.001)
        assertTrue(MusicEqualizer.curveFor(state.copy(enabled = false), MusicEqListening.SOUND, null).isFlat)
    }

    // ---- what is kept ----

    @Test
    fun savedStateComesBackTheSame() {
        val correction = MusicEqCorrection("Sonos Five", "Speaker", "Filter 1: ON PK Fc 100 Hz Gain -3 dB Q 1")
        val sound = MusicEqSound("Mine", listOf(1, -2, 3, 0, 0, 0, 0, 0, 12, -12), -6, correction)
        val state = MusicEqState(true, MusicEqSetup.SOUNDBAR_SUB, mapOf(MusicEqSetup.SOUNDBAR_SUB to sound), listOf(MusicEqSaved("a1", "Näme \"x\"", sound)))
        assertEquals(state, MusicEqCodec.decode(MusicEqCodec.encode(state)))
        assertNull(MusicEqCodec.decode("not json"))
        val odd = MusicEqCodec.decode("""{"enabled":true,"setup":"GONE","sounds":{"TV":{"bands":[99,"x"],"trim":40}},"saved":[{}]}""")!!
        assertEquals(MusicEqSetup.NONE, odd.setup)
        assertEquals(12, odd.sounds.getValue(MusicEqSetup.TV).bands[0])
        assertEquals(0, odd.sounds.getValue(MusicEqSetup.TV).trimDb)
        assertTrue(odd.saved.isEmpty())
    }

    @Test
    fun theOldSevenSlidersLandOnTheTen() {
        assertEquals(listOf(0, 2, 5, 4, 2, 0, 0, 0, 4, 2), MusicEqBands.fromSeven(listOf(5, 4, 2, 0, 0, 0, 4)))
        assertEquals(MusicEqBands.FLAT, MusicEqBands.fromSeven(listOf(1)))
    }

    // ---- the phone ----

    private fun ask(text: String): JSONObject = MusicEqualizerPhone.handle(RuntimeEnvironment.getApplication(), MusicEqualizer, JSONObject(text))

    @Test
    fun thePhoneChangesTheSameSettingsAndOddRequestsDoNothing() {
        MusicEqualizerSettings.state.value.saved.forEach { MusicEqualizerSettings.deleteSaved(it.id) }
        ask("""{"op":"setup","id":"SOUNDBAR"}""")
        assertEquals(MusicEqSetup.SOUNDBAR, MusicEqualizerSettings.state.value.setup)
        val state = ask("""{"op":"band","index":0,"db":40}""").getJSONObject("state")
        assertEquals(12, state.getJSONArray("bands").getJSONObject(0).getInt("db"))
        assertTrue(state.getBoolean("enabled"))
        assertEquals(61, state.getJSONArray("curve").length())

        // Each setup keeps its own sound.
        ask("""{"op":"setup","id":"TV"}""")
        assertEquals(MusicEqSetup.TV.startBands, MusicEqualizerSettings.state.value.sound.bands)
        ask("""{"op":"setup","id":"SOUNDBAR"}""")
        assertEquals(12, MusicEqualizerSettings.state.value.sound.bands[0])

        val before = MusicEqualizerSettings.state.value
        listOf("""{"op":"band","index":99,"db":3}""", """{"op":"band"}""", """{"op":"setup","id":"NONE"}""", """{"op":"trim","value":"x"}""",
            """{"op":"useSaved","id":"zz"}""", """{"op":"nonsense"}""", "{}").forEach { ask(it) }
        assertEquals(before, MusicEqualizerSettings.state.value)

        ask("""{"op":"save","name":"  Movie   night  "}""")
        ask("""{"op":"save","name":"movie night"}""")
        assertEquals(listOf("movie night"), MusicEqualizerSettings.state.value.saved.map { it.name })
        ask("""{"op":"startAgain"}""")
        assertEquals(MusicEqSetup.SOUNDBAR.startBands, MusicEqualizerSettings.state.value.sound.bands)
        ask("""{"op":"deleteSaved","id":"${MusicEqualizerSettings.state.value.saved.single().id}"}""")
        assertTrue(MusicEqualizerSettings.state.value.saved.isEmpty())
    }

    @Test
    fun thePhoneCanTuneByEar() {
        ask("""{"op":"setup","id":"SPEAKERS"}""")
        val first = ask("""{"op":"earStart"}""").getJSONObject("state").getJSONObject("ear")
        assertEquals(1, first.getInt("number"))
        ask("""{"op":"listen","to":"EAR_B"}""")
        assertEquals(MusicEqListening.EAR_B, MusicEqualizer.listening.value)
        repeat(8) { ask("""{"op":"choose","pick":"A"}""") }
        val tuned = MusicEqualizer.tuning.value!!
        assertTrue(tuned.finished)
        val end = ask("""{"op":"earEnd","keep":true}""").getJSONObject("state")
        assertFalse(end.has("ear"))
        assertEquals(tuned.result, MusicEqualizerSettings.state.value.sound.bands)
        assertNotNull(MusicEqualizerSettings.state.value.saved.firstOrNull { it.name.startsWith("Tuned by ear") })
        assertEquals(MusicEqListening.SOUND, MusicEqualizer.listening.value)
    }

    // ---- movies and shows ----

    @Test
    fun moviesAndMusicKeepTheirOwnSound() {
        val app = RuntimeEnvironment.getApplication()
        MusicEqualizerSettings.setEnabled(false)
        MusicEqualizerSettings.setBand(3, 0)
        MusicEqualizerSettings.setEnabled(false)
        val music = MusicEqualizerSettings.state.value
        MusicEqualizerPhone.handle(app, VideoEqualizer, JSONObject("""{"op":"band","index":3,"db":5}"""))
        assertEquals(5, VideoEqualizerSettings.state.value.sound.bands[3])
        assertTrue(VideoEqualizer.output.value.changesSound)
        assertEquals(music, MusicEqualizerSettings.state.value)
        assertTrue(!MusicEqualizer.output.value.changesSound)

        // Songs' presets are not offered for movies, and don't work when asked for either.
        MusicEqualizerPhone.handle(app, VideoEqualizer, JSONObject("""{"op":"preset","id":"ROCK"}"""))
        assertEquals(5, VideoEqualizerSettings.state.value.sound.bands[3])
        MusicEqualizerPhone.handle(app, VideoEqualizer, JSONObject("""{"op":"preset","id":"LATE"}"""))
        assertEquals(MusicEqPreset.LATE.bands, VideoEqualizerSettings.state.value.sound.bands)

        VideoEqualizerSettings.setEnabled(false)
        assertEquals(EqualizerOutput(), VideoEqualizer.output.value)
        // Comparing with the original needs the sound decoded, even while nothing is changed.
        VideoEqualizer.compareWithOriginal(true)
        assertTrue(VideoEqualizer.output.value.changesSound)
        VideoEqualizer.stopComparing()
        assertTrue(!VideoEqualizer.output.value.changesSound)
    }

    @Test
    fun oneTubeAndLiveTvAreLeftAlone() {
        assertTrue(VideoEqualizer.appliesTo("movie", "tt0111161", false))
        assertTrue(VideoEqualizer.appliesTo("series", "tt0903747", false))
        assertTrue(VideoEqualizer.appliesTo("cloud", null, false))
        assertTrue(!VideoEqualizer.appliesTo("YouTube", "x", false))
        assertTrue(!VideoEqualizer.appliesTo("channel", "x", false))
        assertTrue(!VideoEqualizer.appliesTo("live", "x", false))
        assertTrue(!VideoEqualizer.appliesTo("tv", "x", true))
    }

    @Test
    fun onlyThePlayerThatIsPlayingCanSayItStopped() {
        val old = Any()
        val new = Any()
        var resumed = 0
        VideoEqualizer.setPlaying(old, EqualizerPlaying("First", true)) {}
        VideoEqualizer.setPlaying(new, EqualizerPlaying("Second", false)) { resumed++ }
        VideoEqualizer.stopped(old)
        assertEquals("Second", VideoEqualizer.playingNow()?.title)
        VideoEqualizer.resume()
        assertEquals(1, resumed)
        VideoEqualizer.stopped(new)
        assertEquals(null, VideoEqualizer.playingNow())
    }

    @Test
    fun mpvGetsTheVolumeFirstAndThenEveryFilter() {
        val curve = MusicEqCurve(
            listOf(
                MusicEqFilter(MusicEqFilterType.LOW_SHELF, 105.0, 4.0, 0.7),
                MusicEqFilter(MusicEqFilterType.PEAK, 1_000.0, -2.5, 1.41),
                MusicEqFilter(MusicEqFilterType.HIGH_SHELF, 10_000.0, 1.0, 0.7)
            ),
            -4.5
        )
        assertEquals(
            "volume=-4.500dB,lowshelf=f=105.000:t=q:w=0.700:g=4.000,equalizer=f=1000.000:t=q:w=1.410:g=-2.500," +
                "highshelf=f=10000.000:t=q:w=0.700:g=1.000",
            com.nuvio.tv.ui.screens.player.mpvEqualizerGraph(curve)
        )
    }
}
