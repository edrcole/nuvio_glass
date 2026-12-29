package com.nuvio.tv.music

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.tv.core.audio.EqualizerOwner
import com.nuvio.tv.core.audio.SevenBandEqualizerSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** What the sound comes out of. Each one keeps its own sound. */
internal enum class MusicEqSetup(val label: String, val detail: String, val startBands: List<Int>) {
    NONE("Not chosen", "", MusicEqBands.FLAT),
    TV("TV speakers", "Clearer voices, and none of the deep bass small speakers only rattle on", listOf(-8, -4, 2, 2, 0, 0, 2, 2, 1, 0)),
    SOUNDBAR("Soundbar", "A little more punch and air", listOf(-3, 1, 3, 1, -1, 0, 1, 2, 2, 1)),
    SOUNDBAR_SUB("Soundbar with a subwoofer", "Deep bass that stays out of the way of voices", listOf(3, 3, 1, -2, -1, 0, 1, 1, 1, 1)),
    SPEAKERS("Speakers or headphones", "Close to the original, with a gentle lift at both ends", listOf(2, 2, 1, 0, 0, 0, 0, 1, 1, 1));

    companion object {
        val choices = entries - NONE
        fun of(name: String?): MusicEqSetup = entries.firstOrNull { it.name == name } ?: NONE
    }
}

internal enum class MusicEqPreset(val label: String, val bands: List<Int>, private val only: EqualizerOwner? = null) {
    FLAT("Flat", MusicEqBands.FLAT),
    BASS("More bass", listOf(4, 5, 4, 2, 0, 0, 0, 0, 0, 0)),
    LESS_BASS("Less bass", listOf(-6, -5, -3, -1, 0, 0, 0, 0, 0, 0)),
    VOCAL("Voices", listOf(-3, -2, -1, 0, 1, 3, 3, 2, 0, 0)),
    CINEMA("Cinema", listOf(4, 4, 2, 0, -1, 0, 1, 2, 2, 1), EqualizerOwner.PLAYBACK),
    LATE("Late at night", listOf(-8, -6, -3, 0, 1, 2, 3, 1, 0, 0), EqualizerOwner.PLAYBACK),
    TREBLE("Brighter", listOf(0, 0, 0, 0, 0, 0, 1, 2, 4, 4)),
    WARM("Warmer", listOf(1, 2, 3, 2, 1, 0, -1, -2, -2, -2)),
    ROCK("Rock", listOf(3, 4, 3, 1, -1, 0, 2, 3, 3, 2), EqualizerOwner.MUSIC),
    DANCE("Dance", listOf(5, 5, 3, 0, -1, 0, 1, 2, 3, 2), EqualizerOwner.MUSIC),
    ACOUSTIC("Acoustic", listOf(1, 2, 2, 1, 1, 0, 1, 2, 2, 1), EqualizerOwner.MUSIC);

    companion object {
        fun of(owner: EqualizerOwner) = entries.filter { it.only == null || it.only == owner }
    }
}

/** The ready-made correction of one headphone or speaker. [text] is its file, kept for offline use. */
internal data class MusicEqCorrection(val name: String, val detail: String, val text: String) {
    val filters: List<MusicEqFilter> by lazy { MusicEqParser.parse(text).orEmpty() }
}

internal data class MusicEqSound(
    val label: String = "Flat",
    val bands: List<Int> = MusicEqBands.FLAT,
    /** Null lets the app turn the volume down just enough for the boosts; otherwise 0 to -12 dB. */
    val trimDb: Int? = null,
    val correction: MusicEqCorrection? = null
) {
    private val filters: List<MusicEqFilter> get() = MusicEqBands.filters(bands) + correction?.filters.orEmpty()

    val response: MusicEqResponse by lazy { MusicEqResponse(filters) }

    /** The volume change actually used, in dB. */
    val preampDb: Double get() = trimDb?.toDouble() ?: -response.peakDb

    fun curve(preamp: Double = preampDb) = MusicEqCurve(filters, preamp)
}

internal data class MusicEqSaved(val id: String, val name: String, val sound: MusicEqSound)

internal data class MusicEqState(
    val enabled: Boolean = false,
    val setup: MusicEqSetup = MusicEqSetup.NONE,
    val sounds: Map<MusicEqSetup, MusicEqSound> = emptyMap(),
    val saved: List<MusicEqSaved> = emptyList()
) {
    val sound: MusicEqSound get() = sounds[setup] ?: startingSound(setup)

    /** One line for the places that only name the sound. */
    val summary: String
        get() = if (!enabled) "Off" else listOfNotNull(
            setup.label.takeIf { setup != MusicEqSetup.NONE },
            sound.label,
            sound.correction?.name
        ).distinct().joinToString(" · ")

    fun withSound(next: MusicEqSound) = copy(sounds = sounds + (setup to next))

    companion object {
        const val MAX_SAVED = 20
        const val MAX_NAME = 40
        const val MIN_TRIM = -12

        fun startingSound(setup: MusicEqSetup) = MusicEqSound(
            label = if (setup == MusicEqSetup.NONE) "Flat" else "Starting sound",
            bands = setup.startBands
        )
    }
}

/** The saved form. Anything unreadable falls back to its default instead of failing. */
internal object MusicEqCodec {
    fun encode(state: MusicEqState): String = JSONObject()
        .put("enabled", state.enabled)
        .put("setup", state.setup.name)
        .put("sounds", JSONObject().also { all -> state.sounds.forEach { (setup, sound) -> all.put(setup.name, encode(sound)) } })
        .put("saved", JSONArray().also { all ->
            state.saved.forEach { all.put(JSONObject().put("id", it.id).put("name", it.name).put("sound", encode(it.sound))) }
        })
        .toString()

    fun decode(text: String): MusicEqState? = runCatching {
        val json = JSONObject(text)
        val sounds = json.optJSONObject("sounds") ?: JSONObject()
        val saved = json.optJSONArray("saved") ?: JSONArray()
        MusicEqState(
            enabled = json.optBoolean("enabled"),
            setup = MusicEqSetup.of(json.optString("setup")),
            sounds = MusicEqSetup.entries.mapNotNull { setup ->
                sounds.optJSONObject(setup.name)?.let { setup to sound(it) }
            }.toMap(),
            saved = (0 until saved.length()).mapNotNull { index ->
                val item = saved.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id").ifEmpty { return@mapNotNull null }
                MusicEqSaved(id, item.optString("name"), sound(item.optJSONObject("sound") ?: return@mapNotNull null))
            }.take(MusicEqState.MAX_SAVED)
        )
    }.getOrNull()

    private fun encode(sound: MusicEqSound): JSONObject = JSONObject()
        .put("label", sound.label)
        .put("bands", JSONArray(sound.bands))
        .also { json ->
            sound.trimDb?.let { json.put("trim", it) }
            sound.correction?.let {
                json.put("correction", JSONObject().put("name", it.name).put("detail", it.detail).put("text", it.text))
            }
        }

    private fun sound(json: JSONObject): MusicEqSound {
        val bands = json.optJSONArray("bands") ?: JSONArray()
        return MusicEqSound(
            label = json.optString("label", "Custom"),
            bands = MusicEqBands.clean(List(bands.length()) { bands.optInt(it) }),
            trimDb = if (json.has("trim")) json.optInt("trim").coerceIn(MusicEqState.MIN_TRIM, 0) else null,
            correction = json.optJSONObject("correction")?.let {
                MusicEqCorrection(it.optString("name"), it.optString("detail"), it.optString("text"))
            }?.takeIf { it.filters.isNotEmpty() }
        )
    }
}

/** The equalizer for music. */
internal object MusicEqualizerSettings : EqualizerSettings(EqualizerOwner.MUSIC, "nuvio_music_equalizer", { MusicEqualizer })

/** The equalizer for movies and shows. It has its own switch and its own sounds. */
internal object VideoEqualizerSettings : EqualizerSettings(EqualizerOwner.PLAYBACK, "nuvio_video_equalizer", { VideoEqualizer })

/**
 * An equalizer as the person set it. It belongs to this TV and what is plugged into it, so it is
 * neither synced nor tied to an account. Every change is heard at once, whether it comes from the
 * remote or from the phone page.
 */
internal abstract class EqualizerSettings(
    val owner: EqualizerOwner,
    private val storeName: String,
    private val engine: () -> EqualizerEngine
) {
    private var prefs: SharedPreferences? = null
    private val _state = MutableStateFlow(MusicEqState())
    val state: StateFlow<MusicEqState> = _state.asStateFlow()

    /** The first run carries over the sound of the seven-band equalizer this one replaced. */
    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        SevenBandEqualizerSettings.init(context)
        val store = context.applicationContext.getSharedPreferences(storeName, Context.MODE_PRIVATE)
        prefs = store
        _state.value = store.getString(KEY, null)?.let(MusicEqCodec::decode) ?: carriedOver()
    }

    private fun carriedOver(): MusicEqState {
        val old = SevenBandEqualizerSettings.current(owner)
        if (old.gainsDb.all { it == 0 }) return MusicEqState()
        return MusicEqState(enabled = old.isEnabled)
            .withSound(MusicEqSound(old.preset.label, MusicEqBands.fromSeven(old.gainsDb)))
    }

    @Synchronized
    private fun change(edit: (MusicEqState) -> MusicEqState) {
        val next = edit(_state.value)
        if (next == _state.value) return
        _state.value = next
        prefs?.edit()?.putString(KEY, MusicEqCodec.encode(next))?.apply()
        engine().stopComparing()
    }

    /** Touching the sound turns the equalizer on, so an adjustment is never silent. */
    private fun changeSound(edit: (MusicEqSound) -> MusicEqSound) =
        change { it.withSound(edit(it.sound)).copy(enabled = true) }

    fun setEnabled(on: Boolean) = change { it.copy(enabled = on) }

    fun chooseSetup(setup: MusicEqSetup) = change { it.copy(setup = setup, enabled = true) }

    fun startAgain() = change { it.withSound(MusicEqState.startingSound(it.setup)) }

    fun setBand(index: Int, gainDb: Int) {
        if (index !in 0 until MusicEqBands.COUNT) return
        changeSound { sound ->
            val bands = MusicEqBands.clean(sound.bands.toMutableList().also { it[index] = gainDb })
            if (bands == sound.bands) sound
            else sound.copy(label = if (bands == MusicEqBands.FLAT) "Flat" else "Custom", bands = bands)
        }
    }

    fun setTrim(db: Int?) = changeSound { it.copy(trimDb = db?.coerceIn(MusicEqState.MIN_TRIM, 0)) }

    fun setCorrection(correction: MusicEqCorrection?) = changeSound { it.copy(correction = correction) }

    fun usePreset(preset: MusicEqPreset) = changeSound { it.copy(label = preset.label, bands = preset.bands) }

    /** Keeps the outcome of tuning by ear, and saves it under that name as well. */
    fun useTuned(bands: List<Int>) = change { now ->
        val sound = now.sound.copy(label = "Tuned by ear", bands = MusicEqBands.clean(bands))
        val name = if (now.setup == MusicEqSetup.NONE) "Tuned by ear" else "Tuned by ear · ${now.setup.label}"
        now.withSound(sound).copy(enabled = true, saved = savedWith(now.saved, name, sound))
    }

    fun useSaved(id: String) {
        val saved = _state.value.saved.firstOrNull { it.id == id } ?: return
        changeSound { saved.sound.copy(label = saved.name) }
    }

    /** Saves the current sound. Without a [name] it gets one from what it plays on. The same name is replaced. */
    fun save(name: String? = null): String {
        var used = ""
        change { now ->
            val base = now.setup.label.takeIf { now.setup != MusicEqSetup.NONE } ?: "My sound"
            used = name?.replace(Regex("\\s+"), " ")?.trim()?.take(MusicEqState.MAX_NAME)?.trim()?.ifEmpty { null }
                ?: generateSequence(1) { it + 1 }.map { "$base $it" }.first { candidate -> now.saved.none { it.name == candidate } }
            now.withSound(now.sound.copy(label = used)).copy(saved = savedWith(now.saved, used, now.sound.copy(label = used)))
        }
        return used
    }

    fun deleteSaved(id: String) = change { now -> now.copy(saved = now.saved.filterNot { it.id == id }) }

    private fun savedWith(saved: List<MusicEqSaved>, name: String, sound: MusicEqSound): List<MusicEqSaved> {
        val same = saved.firstOrNull { it.name.equals(name, ignoreCase = true) }
        val item = MusicEqSaved(same?.id ?: java.util.UUID.randomUUID().toString().take(8), name, sound)
        return (listOf(item) + saved.filterNot { it.id == item.id }).take(MusicEqState.MAX_SAVED)
    }

    private companion object {
        const val KEY = "state"
    }
}

/** One choice between two sounds. */
internal data class MusicEarRound(val number: Int, val total: Int, val topic: String, val a: List<Int>, val b: List<Int>)

internal enum class MusicEarChoice { A, B, SAME }

/**
 * Tuning by ear. Every round plays the same music two ways that differ in one respect only: more or
 * less of the bass, the voices, the brightness or the warmth. What the person prefers moves the
 * sound that way, and the second time around the steps are half as big. Which of the two is A is
 * mixed up, so always picking the same letter leads nowhere.
 */
internal data class MusicEarTuning(
    val base: List<Int>,
    val seed: Int,
    val choices: List<MusicEarChoice> = emptyList()
) {
    private data class Step(val topic: String, val shape: List<Double>, val sizeDb: Double)

    val total: Int get() = STEPS.size
    val finished: Boolean get() = choices.size >= STEPS.size

    /** The sound the choices so far add up to. */
    val result: List<Int> get() = rounded(offsets(choices.size))

    val round: MusicEarRound?
        get() {
            if (finished) return null
            val index = choices.size
            val offsets = offsets(index)
            val more = rounded(moved(offsets, STEPS[index], 1))
            val less = rounded(moved(offsets, STEPS[index], -1))
            val moreIsA = moreIsA(index)
            return MusicEarRound(
                number = index + 1,
                total = STEPS.size,
                topic = STEPS[index].topic,
                a = if (moreIsA) more else less,
                b = if (moreIsA) less else more
            )
        }

    fun choose(choice: MusicEarChoice) = if (finished) this else copy(choices = choices + choice)

    fun back() = copy(choices = choices.dropLast(1))

    private fun moreIsA(index: Int): Boolean = ((seed ushr (index % 31)) and 1) == 1

    private fun offsets(rounds: Int): List<Double> {
        var offsets = List(MusicEqBands.COUNT) { 0.0 }
        for (index in 0 until rounds) {
            val direction = when (choices[index]) {
                MusicEarChoice.SAME -> 0
                MusicEarChoice.A -> if (moreIsA(index)) 1 else -1
                MusicEarChoice.B -> if (moreIsA(index)) -1 else 1
            }
            offsets = moved(offsets, STEPS[index], direction)
        }
        return offsets
    }

    private fun moved(offsets: List<Double>, step: Step, direction: Int): List<Double> =
        offsets.mapIndexed { band, value -> value + direction * step.sizeDb * step.shape[band] }

    private fun rounded(offsets: List<Double>): List<Int> =
        MusicEqBands.clean(offsets.mapIndexed { band, value -> (base.getOrElse(band) { 0 } + value).roundToInt() })

    companion object {
        private val BASS = listOf(1.0, 1.0, 0.7, 0.2, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
        private val VOICES = listOf(0.0, 0.0, 0.0, 0.0, 0.3, 1.0, 1.0, 0.4, 0.0, 0.0)
        private val BRIGHT = listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.2, 0.7, 1.0, 1.0)
        private val WARMTH = listOf(0.0, 0.0, 0.5, 1.0, 0.7, 0.0, 0.0, 0.0, 0.0, 0.0)

        private val STEPS = listOf(
            Step("the bass", BASS, 4.0),
            Step("the brightness", BRIGHT, 4.0),
            Step("the voices", VOICES, 3.0),
            Step("the warmth", WARMTH, 3.0),
            Step("the bass, in a smaller step", BASS, 2.0),
            Step("the brightness, in a smaller step", BRIGHT, 2.0),
            Step("the voices, in a smaller step", VOICES, 2.0),
            Step("the warmth, in a smaller step", WARMTH, 2.0)
        )
    }
}
