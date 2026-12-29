package com.nuvio.tv.ui.screens.player

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import com.nuvio.tv.core.player.AnimeShaderSupport
import com.nuvio.tv.data.local.AnimeSharpenLevel
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.nio.ByteBuffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How a set of Anime 4K shaders does on this device, from the time one 1080p frame takes. */
internal enum class AnimeShaderVerdict {
    GOOD, TIGHT, SLOW;

    companion object {
        /** A 24 fps video leaves 41.7 ms for a frame, and playing it takes a part of that itself. */
        fun of(frameMs: Float): AnimeShaderVerdict = when {
            frameMs <= 22f -> GOOD
            frameMs <= 34f -> TIGHT
            else -> SLOW
        }
    }
}

/** What the speed test measured: the milliseconds of a frame, by [key]. */
internal data class AnimeShaderSpeedResults(val frameMs: Map<String, Float>) {
    fun verdict(config: AnimeShaderConfig): AnimeShaderVerdict? = frameMs[key(config)]?.let(AnimeShaderVerdict::of)

    /** The most this device runs well, or null when even the lightest is too much. */
    val best: AnimeShaderConfig?
        get() = MOST_FIRST.firstOrNull { verdict(it) == AnimeShaderVerdict.GOOD }

    companion object {
        /** Stands for a set that holds another one already found too slow, so it wasn't run. */
        const val NOT_WORTH_RUNNING = 999f

        private val LEVELS = AnimeSharpenLevel.entries

        /** Lightest first, so what is too slow rules out what adds to it. */
        val ALL: List<AnimeShaderConfig> =
            LEVELS.map { AnimeShaderConfig(upscale = false, sharpen = it) } +
                AnimeShaderConfig(upscale = true, sharpen = null) +
                LEVELS.map { AnimeShaderConfig(upscale = true, sharpen = it) }

        private val MOST_FIRST = ALL.reversed()

        fun key(config: AnimeShaderConfig) = "${if (config.upscale) "up" else "same"}-${config.sharpen?.name ?: "NONE"}"

        fun configOf(key: String): AnimeShaderConfig? = (ALL + AnimeShaderConfig.OFF).firstOrNull { key(it) == key }

        /** Whether [config] does everything [part] does and more. */
        private fun holds(config: AnimeShaderConfig, part: AnimeShaderConfig): Boolean =
            config != part && (config.upscale || !part.upscale) &&
                (part.sharpen == null || (config.sharpen != null && config.sharpen >= part.sharpen))

        /** Runs [measure] on every set that isn't already ruled out. A set that can't run (null) counts as too slow. */
        fun collect(measure: (AnimeShaderConfig) -> Float?): AnimeShaderSpeedResults {
            val found = LinkedHashMap<AnimeShaderConfig, Float>()
            for (config in ALL) {
                val ruledOut = found.any { (part, ms) -> AnimeShaderVerdict.of(ms) == AnimeShaderVerdict.SLOW && holds(config, part) }
                found[config] = if (ruledOut) NOT_WORTH_RUNNING else measure(config) ?: NOT_WORTH_RUNNING
            }
            return AnimeShaderSpeedResults(found.mapKeys { key(it.key) })
        }
    }
}

/**
 * Times the Anime 4K shaders on this device, on the same code that runs them in a video, and keeps the outcome. Also
 * keeps which shaders turned out too slow in a real video, so the next one doesn't start with the same stutter.
 */
@OptIn(UnstableApi::class)
internal object AnimeShaderSpeed {
    data class State(
        val running: Boolean = false,
        val results: AnimeShaderSpeedResults? = null,
        val failed: Boolean = false,
        /** What the last test set the shaders to: the best this device runs well, or all off when nothing does. */
        val applied: AnimeShaderConfig? = null,
        /** Goes up when what was learned from playback changes. */
        val learned: Int = 0
    )

    private const val TAG = "AnimeShaderSpeed"
    private const val PREFS = "anime_shader_speed"
    private const val DEVICE = "device"
    private const val MEASURED = "ms:"
    private const val LEARNED = "slow:"
    private const val TEST_VERSION = 1
    private const val WIDTH = 1920
    private const val HEIGHT = 1080
    private const val WARM_UP_FRAMES = 2
    private const val MIN_FRAMES = 3
    private const val MAX_FRAMES = 24
    private const val TIME_FOR_ONE_MS = 1_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** A new graphics driver can change the speed, so results belong to the one they were measured on. */
    private fun device(): String = AnimeShaderSupport.probe().let { "$TEST_VERSION|${it.renderer}|${it.glVersion}" }

    /** Reads the saved results. Not on the main thread. */
    @Synchronized
    fun load(context: Context): AnimeShaderSpeedResults? {
        _state.value.results?.let { return it }
        val saved = prefs(context)
        if (saved.getString(DEVICE, null) != device()) return null
        val times = saved.all.mapNotNull { (name, value) ->
            if (name.startsWith(MEASURED) && value is Float) name.removePrefix(MEASURED) to value else null
        }.toMap()
        if (times.isEmpty()) return null
        return AnimeShaderSpeedResults(times).also { found -> _state.update { it.copy(results = found) } }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface SettingsEntryPoint {
        fun playerSettingsDataStore(): PlayerSettingsDataStore
    }

    /** Sets the shaders to [best]. The sharpen level stays as it was when sharpening is off. */
    private suspend fun use(context: Context, best: AnimeShaderConfig) {
        val settings = EntryPointAccessors.fromApplication(context, SettingsEntryPoint::class.java).playerSettingsDataStore()
        best.sharpen?.let { settings.setMpvAnimeSharpenLevel(it) }
        settings.setMpvAnimeLineSharpenEnabled(best.sharpen != null)
        settings.setMpvAnimeUpscalerEnabled(best.upscale)
    }

    /**
     * Runs the test in the background, then sets the shaders to the best this device runs well. It takes a few
     * seconds. Does nothing while one is running.
     */
    fun start(context: Context) {
        val app = context.applicationContext
        synchronized(this) {
            if (_state.value.running) return
            _state.update { it.copy(running = true, failed = false, applied = null) }
        }
        scope.launch {
            val results = runCatching { measureAll(app) }
                .onFailure { Log.w(TAG, "the test failed: ${it.javaClass.simpleName} ${it.message}") }
                .getOrNull()
            var applied: AnimeShaderConfig? = null
            if (results != null) {
                val edit = prefs(app).edit().clear().putString(DEVICE, device())
                results.frameMs.forEach { (key, ms) -> edit.putFloat(MEASURED + key, ms) }
                edit.apply()
                val best = results.best ?: AnimeShaderConfig.OFF
                applied = runCatching { use(app, best) }.map { best }
                    .onFailure { Log.w(TAG, "could not set the best: ${it.javaClass.simpleName}") }.getOrNull()
                Log.i(TAG, "ms for a 1080p frame: " + results.frameMs.entries.joinToString { "${it.key}=${it.value}" })
            }
            _state.update {
                it.copy(
                    running = false, results = results ?: it.results, failed = results == null,
                    applied = applied, learned = it.learned + 1
                )
            }
        }
    }

    /** What [chosen] was brought down to in an earlier video, or null when it never was. */
    fun learned(context: Context, chosen: AnimeShaderConfig): AnimeShaderConfig? =
        prefs(context).getString(LEARNED + AnimeShaderSpeedResults.key(chosen), null)?.let(AnimeShaderSpeedResults::configOf)

    fun learn(context: Context, chosen: AnimeShaderConfig, reduced: AnimeShaderConfig) {
        // Something else was wrong when the test says there is plenty of room, like a busy box: only for this video then.
        if (_state.value.results?.verdict(chosen) == AnimeShaderVerdict.GOOD) return
        prefs(context).edit().putString(LEARNED + AnimeShaderSpeedResults.key(chosen), AnimeShaderSpeedResults.key(reduced)).apply()
        _state.update { it.copy(learned = it.learned + 1) }
    }

    /** The shaders get another try: their settings were changed. */
    fun forgetLearned(context: Context) {
        val saved = prefs(context)
        val names = saved.all.keys.filter { it.startsWith(LEARNED) }
        if (names.isEmpty()) return
        saved.edit().apply { names.forEach(::remove) }.apply()
        _state.update { it.copy(learned = it.learned + 1) }
    }

    private fun measureAll(context: Context): AnimeShaderSpeedResults? {
        if (AnimeShaderSupport.probe().level == AnimeShaderSupport.Level.UNSUPPORTED) return null
        return withGl {
            val input = noiseTexture()
            try {
                AnimeShaderSpeedResults.collect { config ->
                    runCatching { measure(context, config, input) }
                        .onFailure { Log.w(TAG, "$config could not run: ${it.javaClass.simpleName} ${it.message}") }
                        .getOrNull()
                }
            } finally {
                GlUtil.deleteTexture(input)
            }
        }
    }

    /** The middle time of a frame in milliseconds, or null when the GPU refused the shaders. */
    private fun measure(context: Context, config: AnimeShaderConfig, input: Int): Float? {
        var refused = false
        val effect = AnimeShaderFiles.exoVideoEffects(context, config) { if (it == null) refused = true }.firstOrNull()
        val program = (effect as? AnimeShaderEffect)?.toGlShaderProgram(context, false) as? BaseGlShaderProgram ?: return null
        var texture = 0
        var frame = 0
        try {
            val size = program.configure(WIDTH, HEIGHT)
            if (refused) return null
            texture = GlUtil.createTexture(size.width, size.height, false)
            frame = GlUtil.createFboForTexture(texture)
            val pixel = ByteBuffer.allocateDirect(4)
            fun draw() {
                GlUtil.focusFramebufferUsingCurrentContext(frame, size.width, size.height)
                program.drawFrame(input, 0L)
                // Reading a pixel back is what makes the GPU really finish; drawing alone only queues the work.
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame)
                pixel.position(0)
                GLES20.glReadPixels(size.width / 2, size.height / 2, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixel)
            }
            repeat(WARM_UP_FRAMES) { draw() }
            val times = ArrayList<Float>()
            val until = SystemClock.elapsedRealtime() + TIME_FOR_ONE_MS
            while (times.size < MIN_FRAMES || (times.size < MAX_FRAMES && SystemClock.elapsedRealtime() < until)) {
                val from = System.nanoTime()
                draw()
                times += (System.nanoTime() - from) / 1_000_000f
            }
            return times.sorted()[times.size / 2]
        } finally {
            if (frame != 0) GlUtil.deleteFbo(frame)
            if (texture != 0) GlUtil.deleteTexture(texture)
            program.release()
        }
    }

    /** A picture full of detail, filled a strip at a time to stay light on memory. */
    private fun noiseTexture(): Int {
        val texture = GlUtil.createTexture(WIDTH, HEIGHT, false)
        val rows = 60
        val bytes = ByteArray(WIDTH * rows * 4)
        val random = java.util.Random(7)
        val strip = ByteBuffer.allocateDirect(bytes.size)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        for (y in 0 until HEIGHT step rows) {
            random.nextBytes(bytes)
            strip.clear()
            strip.put(bytes)
            strip.position(0)
            GLES20.glTexSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, y, WIDTH, rows, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, strip)
        }
        GlUtil.checkGlError()
        return texture
    }

    /** Runs [block] on a graphics context of its own, off screen. */
    private fun <T> withGl(block: () -> T): T? {
        // Not terminated afterwards: a player's own context may share the display.
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, version, 0, version, 1)) return null
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val wanted = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE
        )
        if (!EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, count, 0) || count[0] == 0) return null
        var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        var gl: EGLContext = EGL14.EGL_NO_CONTEXT
        try {
            surface = EGL14.eglCreatePbufferSurface(
                display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0
            )
            gl = EGL14.eglCreateContext(
                display, configs[0], EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0
            )
            if (surface == EGL14.EGL_NO_SURFACE || gl == EGL14.EGL_NO_CONTEXT) return null
            if (!EGL14.eglMakeCurrent(display, surface, surface, gl)) return null
            return block()
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (gl != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, gl)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        }
    }
}
