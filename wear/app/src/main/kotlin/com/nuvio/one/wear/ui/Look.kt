package com.nuvio.one.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.one.link.Theme

data class Look(val accent: Color, val onAccent: Color)
val LocalLook = compositionLocalOf { Look(DefaultAccent, DefaultOn) }
/** Sizes are written for a large watch, 228 across, and shrink with the screen. */
val LocalScale = compositionLocalOf { 1f }
val Int.s: Dp @Composable get() = (this * LocalScale.current).dp

val DefaultAccent = Color(0xFFF5F5F5)
val DefaultOn = Color(0xFF111111)
val Muted = Color(0xFFB9BDC1)
val Button = Color(0xFF25272B)
val Warn = Color(0xFFFFC45C)
val OnWarn = Color(0xFF1D1300)

fun hex(s: String): Color? = s.removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }

/** The TV's colors. A color too dark to see on black is lightened, and text on it stays readable. */
fun Theme.look(): Look {
    var a = hex(accent) ?: return Look(DefaultAccent, DefaultOn)
    var tries = 0
    while (contrast(a, Color.Black) < 3f && tries++ < 12) a = Color(a.red + (1 - a.red) * .15f, a.green + (1 - a.green) * .15f, a.blue + (1 - a.blue) * .15f)
    val asked = hex(onAccent)
    val on = if (asked != null && contrast(asked, a) >= 3f) asked else if (contrast(Color.White, a) >= contrast(DefaultOn, a)) Color.White else DefaultOn
    return Look(a, on)
}
fun contrast(a: Color, b: Color): Float { val x = a.luminance() + .05f; val y = b.luminance() + .05f; return if (x > y) x / y else y / x }

private fun icon(d: String, width: Float = 1.9f, fill: Boolean = false): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(PathParser().parsePathString(d).toNodes(), fill = if (fill) SolidColor(Color.White) else null, stroke = SolidColor(Color.White),
            strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()

object Ic {
    val up = icon("M5 15l7-7 7 7"); val down = icon("M5 9l7 7 7-7"); val left = icon("M15 5l-7 7 7 7"); val right = icon("M9 5l7 7-7 7")
    val back = icon("M19 12H5M11 5l-7 7 7 7"); val home = icon("M4 11l8-7 8 7v9h-5.5v-6h-5v6H4z")
    val music = icon("M9 18V5.5l11-2V16M9 18a2.8 2.8 0 1 1-5.600 0a2.8 2.8 0 0 1 5.600 0zM20 16a2.8 2.8 0 1 1-5.600 0a2.8 2.8 0 0 1 5.600 0z")
    val play = icon("M7 4.5v15l12-7.5z", fill = true); val pause = icon("M8 5v14M16 5v14", 3.4f)
    val rew = icon("M4 12a8 8 0 1 0 2.6-5.9M4 4v4.5h4.5"); val ff = icon("M20 12a8 8 0 1 1-2.6-5.9M20 4v4.5h-4.5")
    val next = icon("M6 5v14l9-7zM18.5 5v14", fill = true); val prev = icon("M18 5v14l-9-7zM5.5 5v14", fill = true)
    val sound = icon("M4 9.5v5h3.5L12 18.5v-13L7.5 9.5zM15.5 9.5a4 4 0 0 1 0 5M18 7a7.500 7.500 0 0 1 0 10"); val mute = icon("M4 9.5v5h3.5L12 18.5v-13L7.5 9.5zM16 9.5l5 5M21 9.5l-5 5")
    val minus = icon("M5 12h14"); val plus = icon("M5 12h14M12 5v14")
    val remote = icon("M8 3h8a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1zM12 6.5a2 2 0 1 0 0 4 2 2 0 0 0 0-4zM10.5 14.5v.1M13.5 14.5v.1M10.5 17.5v.1M13.5 17.5v.1")
    val tv = icon("M3 5h18v12H3zM8 21h8"); val phone = icon("M7 2.5h10v19H7zM11 18.5h2"); val guide = icon("M3 5h18v14H3zM3 10h18M9 10v9M9 14.5h12")
    val find = icon("M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13zM15.4 15.4L20.5 20.5"); val mic = icon("M12 3.5a3 3 0 0 0-3 3V12a3 3 0 0 0 6 0V6.5a3 3 0 0 0-3-3zM5.5 11.5a6.5 6.5 0 0 0 13 0M12 18v3")
    val more = icon("M6 12v.1M12 12v.1M18 12v.1", 3.4f); val sub = icon("M3 5h18v14H3zM7 14.5h5M15 14.5h2M7 11h2M12 11h5"); val audio = icon("M4 10v4M8 7v10M12 4v16M16 8v8M20 10.5v3")
    val stop = icon("M6 6h12v12H6z", fill = true); val warn = icon("M12 4l9 16H3zM12 10v4M12 17.2v.1"); val check = icon("M5 12.5l4.5 4.5L19 7.5")
    val shuffle = icon("M3 7h4l10 10h4M18 14l3 3-3 3M3 17h4l3-3M14 10l3-3h4M18 4l3 3-3 3")
    val erase = icon("M8 5h13v14H8l-6-7zM11.5 9.5l5 5M16.5 9.5l-5 5"); val wifi = icon("M3 9.500a13 13 0 0 1 18 0M6.200 13a8.500 8.500 0 0 1 11.600 0M9.300 16.400a4 4 0 0 1 5.400 0M12 19.500v.1")
    val bell = icon("M6 16V11a6 6 0 0 1 12 0v5l1.500 2h-15zM10 21h4"); val eye = icon("M2 12s3.500-6.500 10-6.500S22 12 22 12s-3.500 6.500-10 6.500S2 12 2 12m10-3a3 3 0 1 0 0 6 3 3 0 0 0 0-6"); val swap = icon("M4 8h14l-4-4M20 16H6l4 4")
    val ball = icon("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M12 8l4 3-1.500 4.500h-5L8 11zM12 3v5M16 11l4.500-1M14.500 15.500l2.500 4M9.500 15.500l-2.500 4M8 11L3.500 10"); val x = icon("M6 6l12 12M18 6L6 18")
    val table = icon("M4 5h16v14H4zM4 10h16M10 10v9"); val ear = icon("M4 15v-3a8 8 0 0 1 16 0v3M4 14h3v6H5a1 1 0 0 1-1-1zM20 14h-3v6h2a1 1 0 0 0 1-1z"); val grid = icon("M4 5h7v6H4zM13 5h7v6h-7zM4 13h7v6H4zM13 13h7v6h-7z")
    val tune = icon("M4 7h9M19 7h1M4 17h1M11 17h9M16 9.500a2.500 2.500 0 1 0 0-5 2.500 2.500 0 0 0 0 5zM8 19.500a2.500 2.500 0 1 0 0-5 2.500 2.500 0 0 0 0 5z"); val palette = icon("M12 3a9 9 0 1 0 0 18c1.500 0 2-1 1.500-2.200-.6-1.500.3-2.800 2-2.800H18a3 3 0 0 0 3-3c0-5.500-4-10-9-10zM7.500 11v.1M11 7.500v.1M15.500 8.500v.1")
}
