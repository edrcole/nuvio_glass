package com.nuvio.tv.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.ui.components.splashReducedMotionOn
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * The weather next to the clock. It moves for a few seconds and then rests, and holds still while
 * [still] says something is playing. While the TV sleeps or another app is in front there are no
 * frames to draw, so it waits by itself.
 */
@Composable
internal fun WeatherIcon(sky: Sky, still: Boolean, modifier: Modifier = Modifier) {
    val calm = splashReducedMotionOn(LocalContext.current)
    val hold by rememberUpdatedState(still)
    var time by remember(sky) { mutableFloatStateOf(0f) }
    var stop by remember(sky) { mutableFloatStateOf(0f) }
    LaunchedEffect(sky, calm) {
        if (calm) return@LaunchedEffect
        while (true) {
            snapshotFlow { hold }.first { !it }
            stop = SkyMotion.MOVES
            time = 0f
            var last = withFrameNanos { it }
            while (time < stop + SkyMotion.LONGEST) {
                // Half of the frames is plenty for something this small.
                delay(24)
                val now = withFrameNanos { it }
                time += ((now - last) / 1e9f).coerceIn(0f, 0.1f)
                last = now
                if (hold && time < stop) stop = time
            }
            stop = 0f
            time = 0f
            delay(SkyMotion.RESTS_MS)
        }
    }
    val ink = NuvioTheme.colors.TextPrimary
    val art = remember { SkyArt() }
    // Only the sun behind a cloud needs a layer of its own, to be cut out along the cloud's edge.
    val layer = if (sky == Sky.PARTLY_CLOUDY) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier
    Canvas(modifier.then(layer)) { with(art) { draw(sky, ink, time, stop) } }
}

internal object SkyMotion {
    /** Seconds of movement, then a rest. Each part finishes its own turn first, so nothing stops halfway. */
    const val MOVES = 7f
    const val LONGEST = 9f
    const val RESTS_MS = 7_000L

    /**
     * How far a part is in its turn at [time], 0..1. It begins [wait] seconds in, takes [turn] seconds,
     * and starts no new turn after [stop]. 0 is also how it looks at rest.
     */
    fun phase(time: Float, stop: Float, turn: Float, wait: Float = 0f): Float {
        val t = time - wait
        if (t <= 0f || wait >= stop) return 0f
        val done = floor(t / turn)
        return if (done * turn >= stop - wait) 0f else t / turn - done
    }

    /** From side to side and back, -1..1. */
    fun sway(phase: Float): Float = sin(phase * 2 * PI).toFloat()

    /** Something falling out of the cloud: how far down it is, -1..1, and how visible. It leaves at the bottom and comes back at the top. */
    fun fall(phase: Float): Pair<Float, Float> =
        if (phase < 0.45f) (phase / 0.45f).let { it to 1f - it } else ((phase - 0.45f) / 0.55f).let { it - 1f to it }

    /** The lightning's two flashes: how visible the bolt is, and how filled. */
    fun flash(phase: Float): Pair<Float, Float> = when {
        phase < 0.72f || phase >= 0.94f -> 1f to 0f
        phase < 0.76f -> 0.15f to 0f
        phase < 0.80f -> 1f to 1f
        phase < 0.85f -> 0.35f to 0f
        else -> 1f to (0.94f - phase) / 0.09f
    }
}

/** The nine skies, drawn on a square of 24 by 24. */
private class SkyArt {
    private fun path(data: String): Path = PathParser().parsePathString(data).toPath()
    private val cloud = path("M7 16.5a4 4 0 0 1 -0.3 -8a5.6 5.6 0 0 1 10.8 1.2a3.5 3.5 0 0 1 -0.2 6.8z")
    private val lowCloud by lazy { path("M6.5 19.5a4 4 0 0 1 -0.3 -8a5.6 5.6 0 0 1 10.8 1.2a3.5 3.5 0 0 1 -0.2 6.8z") }
    private val farCloud by lazy { path("M11.5 6.6a4.5 4.5 0 0 1 8.3 2.3a2.9 2.9 0 0 1 0.9 4.6") }
    private val sunCloud by lazy { path("M6.2 20a3.7 3.7 0 0 1 -0.3 -7.4a5.2 5.2 0 0 1 10 1.1a3.2 3.2 0 0 1 -0.2 6.3z") }
    private val moon by lazy { path("M19.5 14.3A8 8 0 1 1 9.7 4.5a6.3 6.3 0 0 0 9.8 9.8z") }
    private val star by lazy { path("M16.8 2.8l0.75 1.85l1.85 0.75l-1.85 0.75l-0.75 1.85l-0.75 -1.85l-1.85 -0.75l1.85 -0.75z") }
    private val bolt by lazy { path("M13 12.3l-3.2 4.7h4.2L11 22") }
    private val line = Stroke(WIDTH, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun DrawScope.draw(sky: Sky, ink: Color, time: Float, stop: Float) = scale(size.minDimension / 24f, Offset.Zero) {
        fun at(turn: Float, wait: Float = 0f) = SkyMotion.phase(time, stop, turn, wait)
        when (sky) {
            Sky.CLEAR -> sun(Offset(12f, 12f), 4.3f, 7.4f, 9.8f, at(9f))
            Sky.CLEAR_NIGHT -> {
                rotate(-3.5f * (1f - cos(at(8f) * 2 * PI).toFloat()), Offset(12f, 12f)) { drawPath(moon, GOLD, style = line) }
                fun twinkle(phase: Float) = 1f - 0.4f * (1f - cos(phase * 2 * PI).toFloat())
                drawPath(star, ink, alpha = twinkle(at(3.6f)), style = Fill)
                drawCircle(ink, 0.95f, Offset(20.6f, 10f), alpha = twinkle(at(3.6f, 1.5f)))
            }
            Sky.PARTLY_CLOUDY -> {
                sun(Offset(15.5f, 8.5f), 3.5f, 5.8f, 7.4f, at(9f))
                translate(left = 0.9f * SkyMotion.sway(at(7f)), top = 0f) {
                    drawPath(sunCloud, Color.Black, style = Fill, blendMode = BlendMode.Clear)
                    drawPath(sunCloud, Color.Black, style = Stroke(WIDTH + 2.1f, join = StrokeJoin.Round), blendMode = BlendMode.Clear)
                    drawPath(sunCloud, ink, style = line)
                }
            }
            Sky.CLOUDY -> {
                translate(left = -0.9f * SkyMotion.sway(at(9f)), top = 0f) { drawPath(farCloud, ink, alpha = 0.6f, style = line) }
                translate(left = 0.9f * SkyMotion.sway(at(7f)), top = 0f) { drawPath(lowCloud, ink, style = line) }
            }
            Sky.FOG -> {
                val one = 0.9f * SkyMotion.sway(at(6f))
                val two = -0.9f * SkyMotion.sway(at(7.5f))
                stroke(ink, 5f + one, 7f, 16f + one, 7f)
                stroke(ink, 4f + two, 12f, 20f + two, 12f)
                stroke(ink, 8f + one, 17f, 19f + one, 17f)
            }
            Sky.DRIZZLE -> { overhead(ink); drops(1.4f) { at(1.9f, it) } }
            Sky.RAIN -> { overhead(ink); drops(3.4f) { at(1f, it) } }
            Sky.SNOW -> {
                overhead(ink)
                FLAKES.forEachIndexed { i, (x, y) ->
                    val phase = at(4.2f, SNOW_WAITS[i])
                    val (down, seen) = SkyMotion.fall(phase)
                    drawCircle(ink, 1.15f, Offset(x + 0.6f * SkyMotion.sway(phase), y + 3f * down), alpha = seen)
                }
            }
            Sky.STORM -> {
                overhead(ink)
                val (seen, filled) = SkyMotion.flash(at(5f))
                if (filled > 0f) drawPath(bolt, FLASH, alpha = filled, style = Fill)
                drawPath(bolt, GOLD, alpha = seen, style = line)
            }
        }
    }

    private fun DrawScope.overhead(ink: Color) = translate(left = 0f, top = -2.6f) { drawPath(cloud, ink, style = line) }

    private fun DrawScope.sun(middle: Offset, radius: Float, from: Float, to: Float, turn: Float) {
        drawCircle(GOLD, radius, middle, style = line)
        // An eighth of the way round looks the same as where it began.
        rotate(45f * turn, middle) {
            repeat(8) { i ->
                val way = Offset(cos(i * PI / 4).toFloat(), sin(i * PI / 4).toFloat())
                drawLine(GOLD, middle + way * from, middle + way * to, WIDTH, StrokeCap.Round)
            }
        }
    }

    private inline fun DrawScope.drops(length: Float, phase: (wait: Float) -> Float) = DROPS.forEachIndexed { i, x ->
        val (down, seen) = SkyMotion.fall(phase(DROP_WAITS[i]))
        val top = Offset(x - 0.9f * down, 17.6f + i % 2 + 3f * down)
        drawLine(WATER, top, top + Offset(-0.28f * length, length), WIDTH, StrokeCap.Round, alpha = seen)
    }

    private fun DrawScope.stroke(color: Color, x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(color, Offset(x1, y1), Offset(x2, y2), WIDTH, StrokeCap.Round)

    private companion object {
        const val WIDTH = 1.9f
        val GOLD = Color(0xFFFFCF5C)
        val WATER = Color(0xFF7CC4FF)
        val FLASH = Color(0xFFFFE9AD)
        val DROPS = floatArrayOf(8.4f, 12.4f, 16.4f)
        val DROP_WAITS = floatArrayOf(0f, 0.33f, 0.7f)
        val FLAKES = listOf(8f to 18.2f, 12f to 20.2f, 16f to 18.2f)
        val SNOW_WAITS = floatArrayOf(0f, 1.4f, 2.6f)
    }
}
