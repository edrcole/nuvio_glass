package com.nuvio.tv.music

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.nuvio.tv.youtube.YouTubeProgress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.math.min

/** What is heard in place of the saved sound for the moment. */
internal enum class MusicEqListening { SOUND, ORIGINAL, EAR_A, EAR_B, EAR_RESULT }

/** What a player is asked to do. [changesSound]: the sound has to be decoded here, it can't be changed on its way to a receiver. */
internal data class EqualizerOutput(val curve: MusicEqCurve = MusicEqCurve.FLAT, val changesSound: Boolean = false)

/** What can be heard through an equalizer right now. */
internal data class EqualizerPlaying(val title: String, val isPlaying: Boolean)

/** The equalizer for music. */
@OptIn(UnstableApi::class)
internal object MusicEqualizer : EqualizerEngine(MusicEqualizerSettings) {
    val audioProcessor = MusicEqAudioProcessor()

    val changesSound: Boolean get() = output.value.changesSound

    /** Told when [changesSound] flips, so the player can switch how it sends the sound. */
    @Volatile
    var onRequirementChanged: (() -> Unit)? = null

    override val playing: Flow<EqualizerPlaying?> = MusicPlayer.state.map { nowPlaying(it) }

    override fun playingNow(): EqualizerPlaying? = nowPlaying(MusicPlayer.state.value)

    private fun nowPlaying(state: MusicPlayer.State): EqualizerPlaying? =
        state.song?.let { EqualizerPlaying("${it.title} · ${it.artist}", state.isPlaying) }

    override fun resume() = MusicPlayer.toggle()

    override fun onOutput(before: EqualizerOutput, now: EqualizerOutput) {
        audioProcessor.setCurve(now.curve)
        if (before.changesSound != now.changesSound) {
            onRequirementChanged?.let { notify -> Handler(Looper.getMainLooper()).post { notify() } }
        }
    }
}

/** The equalizer for movies and shows. The video player follows [output] and says what is playing. */
internal object VideoEqualizer : EqualizerEngine(VideoEqualizerSettings) {
    private class Source(val owner: Any, val now: EqualizerPlaying, val resume: () -> Unit)

    private val source = MutableStateFlow<Source?>(null)

    override val playing: Flow<EqualizerPlaying?> = source.map { it?.now }

    override fun playingNow(): EqualizerPlaying? = source.value?.now

    override fun resume() {
        source.value?.resume?.invoke()
    }

    fun prepare(context: Context) {
        settings.init(context)
        apply()
    }

    fun setPlaying(owner: Any, now: EqualizerPlaying, resume: () -> Unit) {
        source.value = Source(owner, now, resume)
    }

    /** Only the player that is playing can say it stopped; the next one may already have started. */
    fun stopped(owner: Any) = source.update { if (it?.owner === owner) null else it }

    /** Movies and shows only: OneTube and live TV keep their sound as it is. */
    fun appliesTo(contentType: String?, contentId: String?, isLive: Boolean): Boolean =
        !isLive && contentType?.trim()?.lowercase() !in setOf("youtube", "channel", "live") &&
            contentId?.let(YouTubeProgress::isYouTubeId) != true
}

/**
 * Turns [settings] into what a player does, and runs the comparisons: against the original, and A
 * against B while tuning by ear. Sounds that are compared play equally loud, because the louder of
 * two always seems the better one.
 */
internal abstract class EqualizerEngine(val settings: EqualizerSettings) {
    private val _output = MutableStateFlow(EqualizerOutput())
    val output: StateFlow<EqualizerOutput> = _output.asStateFlow()

    private val _listening = MutableStateFlow(MusicEqListening.SOUND)
    val listening: StateFlow<MusicEqListening> = _listening.asStateFlow()

    private val _tuning = MutableStateFlow<MusicEarTuning?>(null)
    val tuning: StateFlow<MusicEarTuning?> = _tuning.asStateFlow()

    /** Null while there is nothing to hear a change on. */
    abstract val playing: Flow<EqualizerPlaying?>

    abstract fun playingNow(): EqualizerPlaying?

    abstract fun resume()

    protected open fun onOutput(before: EqualizerOutput, now: EqualizerOutput) = Unit

    @Synchronized
    fun apply() {
        val curve = curveFor(settings.state.value, _listening.value, _tuning.value)
        val needed = _listening.value != MusicEqListening.SOUND || _tuning.value != null || !curve.isFlat
        val before = _output.value
        val now = EqualizerOutput(curve, needed)
        _output.value = now
        onOutput(before, now)
    }

    /** Plays the original, as loud as the sound it is compared with. */
    @Synchronized
    fun compareWithOriginal(on: Boolean) {
        if (_tuning.value != null) return
        _listening.value = if (on) MusicEqListening.ORIGINAL else MusicEqListening.SOUND
        apply()
    }

    @Synchronized
    fun startTuning(seed: Int = kotlin.random.Random.nextInt()) {
        _tuning.value = MusicEarTuning(settings.state.value.sound.bands, seed)
        _listening.value = MusicEqListening.EAR_A
        apply()
    }

    @Synchronized
    fun listenTo(which: MusicEqListening) {
        val tuning = _tuning.value ?: return
        val possible = if (tuning.finished) which == MusicEqListening.EAR_RESULT || which == MusicEqListening.ORIGINAL
        else which == MusicEqListening.EAR_A || which == MusicEqListening.EAR_B
        if (!possible) return
        _listening.value = which
        apply()
    }

    @Synchronized
    fun choose(choice: MusicEarChoice) {
        val next = _tuning.value?.choose(choice) ?: return
        _tuning.value = next
        _listening.value = if (next.finished) MusicEqListening.EAR_RESULT else MusicEqListening.EAR_A
        apply()
    }

    @Synchronized
    fun previousRound() {
        val now = _tuning.value ?: return
        _tuning.value = now.back()
        _listening.value = MusicEqListening.EAR_A
        apply()
    }

    /** Ends the tuning. With [keep] its outcome becomes the sound. */
    fun finishTuning(keep: Boolean) {
        val tuning = _tuning.value ?: return
        // Not under this object's lock: the settings take their own first and then call back here.
        if (keep && tuning.finished) settings.useTuned(tuning.result)
        stopComparing()
    }

    /** Back to the saved sound: after any change to it, and when the equalizer page closes. */
    @Synchronized
    fun stopComparing() {
        _tuning.value = null
        _listening.value = MusicEqListening.SOUND
        apply()
    }

    fun curveFor(state: MusicEqState, listening: MusicEqListening, tuning: MusicEarTuning?): MusicEqCurve {
        val sound = state.sound
        if (tuning == null) {
            if (listening == MusicEqListening.ORIGINAL && state.enabled) {
                // The original can only be turned down to match, never up.
                return MusicEqCurve.FLAT.withPreamp(min(0.0, sound.preampDb + sound.response.loudnessDb))
            }
            return if (state.enabled) sound.curve() else MusicEqCurve.FLAT
        }
        val round = tuning.round
        val pair = if (round != null) listOf(round.a, round.b) else listOf(tuning.result, tuning.base)
        val sounds = pair.map { sound.copy(bands = it) }
        // As loud as both can be without going over full scale.
        val level = sounds.minOf { it.response.loudnessDb - it.response.peakDb }
        val chosen = if (listening == MusicEqListening.EAR_B || listening == MusicEqListening.ORIGINAL) sounds[1] else sounds[0]
        return chosen.curve(level - chosen.response.loudnessDb)
    }
}
