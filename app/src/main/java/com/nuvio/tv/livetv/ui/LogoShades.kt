package com.nuvio.tv.livetv.ui

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import coil3.BitmapImage
import coil3.Image
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Which channel logos are nearly black or nearly white all over, looked at once per logo on a tiny
 * copy, away from the screen's thread. Those need an edge where the row behind them is the same.
 */
internal object LogoShades {
    enum class Shade { DARK, LIGHT, MIXED }

    private const val SIDE = 24
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val asked = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    /** Only the ones that aren't [Shade.MIXED]. */
    private val known = mutableStateMapOf<String, Shade>()

    fun of(url: String): Shade = known[url] ?: Shade.MIXED

    fun look(url: String, image: Image) {
        val bitmap = (image as? BitmapImage)?.bitmap ?: return
        if (!asked.add(url)) return
        scope.launch {
            val shade = runCatching { shadeOf(tinyPixels(bitmap)) }.getOrDefault(Shade.MIXED)
            if (shade != Shade.MIXED) known[url] = shade
        }
    }

    /** The shade of a picture, looked at right away (off the screen's thread). */
    suspend fun find(image: Image): Shade = kotlinx.coroutines.withContext(Dispatchers.Default) {
        val bitmap = (image as? BitmapImage)?.bitmap ?: return@withContext Shade.MIXED
        runCatching { shadeOf(tinyPixels(bitmap)) }.getOrDefault(Shade.MIXED)
    }

    private fun tinyPixels(bitmap: Bitmap): IntArray {
        // Pictures kept in graphics memory can't be read directly: a plain copy first.
        val hardware = android.os.Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE
        val plain = if (hardware) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        val tiny = Bitmap.createScaledBitmap(plain, SIDE, SIDE, true)
        return IntArray(SIDE * SIDE).also { tiny.getPixels(it, 0, SIDE, 0, 0, SIDE, SIDE) }
    }

    /** From its solid pixels: nearly all very dark, nearly all very light, or neither. */
    fun shadeOf(pixels: IntArray): Shade {
        var solid = 0; var dark = 0; var light = 0
        pixels.forEach { p ->
            if (p ushr 24 < 100) return@forEach
            solid++
            val top = maxOf(p shr 16 and 0xFF, p shr 8 and 0xFF, p and 0xFF)
            val low = minOf(p shr 16 and 0xFF, p shr 8 and 0xFF, p and 0xFF)
            if (top < 72) dark++ else if (low > 215) light++
        }
        return when {
            solid == 0 -> Shade.MIXED
            dark >= solid * 0.85f -> Shade.DARK
            light >= solid * 0.85f -> Shade.LIGHT
            else -> Shade.MIXED
        }
    }
}

/**
 * A thin outline around the picture's own shape when it is about as dark, or as light, as [on]: the
 * picture itself in one color, a little to each side, under the real one.
 */
internal fun Modifier.logoEdge(url: String, on: Color, picture: () -> Painter?): Modifier = drawBehind {
    val light = on.luminance() > 0.5f
    if (LogoShades.of(url) != (if (light) LogoShades.Shade.LIGHT else LogoShades.Shade.DARK)) return@drawBehind
    val painter = picture() ?: return@drawBehind
    val own = painter.intrinsicSize
    if (!own.isSpecified || own.width <= 0f || own.height <= 0f) return@drawBehind
    val fit = minOf(size.width / own.width, size.height / own.height)
    val shown = Size(own.width * fit, own.height * fit)
    val left = (size.width - shown.width) / 2f
    val top = (size.height - shown.height) / 2f
    val tint = ColorFilter.tint(if (light) Color.Black.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.5f))
    val by = 0.75.dp.toPx()
    fun side(x: Float, y: Float) = translate(left + x, top + y) { with(painter) { draw(shown, colorFilter = tint) } }
    side(-by, 0f); side(by, 0f); side(0f, -by); side(0f, by)
}
