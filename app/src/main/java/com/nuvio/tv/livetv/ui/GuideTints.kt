package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.LiveLook
import com.nuvio.tv.ui.screens.settings.HexColorDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** The guide's own colors (Look, Guide colors). Null: that part follows the background as usual. */
internal class GuideTints(colors: Map<String, String>) {
    val background: Color? = colors["bg"]?.let { guideTint("bg", it) }
    val now: Color? = colors["now"]?.let { guideTint("now", it) }
    val next: Color? = colors["next"]?.let { guideTint("next", it) }
    val past: Color? = colors["past"]?.let { guideTint("past", it) }
    val channel: Color? = colors["channel"]?.let { guideTint("channel", it) }
    /** Search, the side buttons and the group above the channels. Transparent: no box. */
    val buttons: Color? = colors["buttons"]?.let { guideTint("buttons", it) }
    val bar: Color? = colors["bar"]?.let { guideTint("bar", it) }
    val text: Color? = colors["text"]?.let { guideTint("text", it) }
    val name: Color? = colors["name"]?.let { guideTint("name", it) }
    /** Around whatever is highlighted, with any highlight style. */
    val border: Color? = colors["border"]?.let { guideTint("border", it) }
    /** Around the channel that is playing. */
    val playing: Color? = colors["playing"]?.let { guideTint("playing", it) }

    /** A show's text on [box]: the picked color, or dark on a light box so it can still be read. */
    fun textOn(box: Color?): Color? = text ?: readable(box)
    /** The progress bar on what is on now, dark on a light box. */
    fun barOnNow(): Color? = bar ?: readable(now)
    fun textOnButton(): Color? = readable(buttons)
    fun nameOnChannel(): Color? = name ?: readable(channel)

    private fun readable(box: Color?): Color? = if (box != null && box.alpha > 0f && box.luminance() > 0.4f) Color(0xFF111114) else null

    companion object { val NONE = GuideTints(emptyMap()) }
}

@Composable
internal fun guideTints(look: LiveLook): GuideTints =
    if (!LocalLiveStage.current || look.guideColors.isEmpty()) GuideTints.NONE else remember(look.guideColors) { GuideTints(look.guideColors) }

/** How light and how strong the ready colors are on each part: dark behind text, bright for text. */
private val TINT_TONES = mapOf(
    "bg" to (0.17f to 0.03f), "now" to (0.42f to 0.085f), "next" to (0.29f to 0.05f), "past" to (0.21f to 0.03f),
    "channel" to (0.27f to 0.045f), "buttons" to (0.29f to 0.05f), "bar" to (0.76f to 0.14f), "text" to (0.88f to 0.075f), "name" to (0.88f to 0.075f),
    "border" to (0.80f to 0.14f), "playing" to (0.80f to 0.14f)
)
private val TINT_HUES = mapOf(
    "blue" to 240f, "cyan" to 205f, "green" to 150f, "lime" to 120f, "yellow" to 90f, "orange" to 55f, "red" to 25f, "pink" to 350f, "purple" to 300f
)

/** [value] ("blue" or "#1B2A41") as it shows on [part]. */
internal fun guideTint(part: String, value: String): Color? {
    if (value.startsWith("#")) return value.drop(1).toIntOrNull(16)?.let { Color(it or 0xFF000000.toInt()) }
    if (value == LiveLook.CLEAR) return Color.Transparent
    val (light, strong) = TINT_TONES[part] ?: return null
    if (value == "gray") return oklch(light, 0f, 0f)
    return TINT_HUES[value]?.let { oklch(light, strong, it) }
}

/** A color by even lightness, strength and hue, so every hue looks equally bright. */
internal fun oklch(l: Float, c: Float, hue: Float): Color {
    val h = Math.toRadians(hue.toDouble())
    val a = c * cos(h)
    val b = c * sin(h)
    val x = (l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
    val y = (l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
    val z = (l - 0.0894841775 * a - 1.2914855480 * b).pow(3)
    fun out(v: Double): Float = (if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1 / 2.4) - 0.055).toFloat().coerceIn(0f, 1f)
    return Color(
        out(4.0767416621 * x - 3.3077115913 * y + 0.2309699292 * z),
        out(-1.2684380046 * x + 2.6097574011 * y - 0.3413193965 * z),
        out(-0.0041960863 * x - 0.7034186147 * y + 1.7076147010 * z)
    )
}

private fun partLabel(part: String): Int = when (part) {
    "bg" -> R.string.iptv_look_background
    "now" -> R.string.iptv_tint_now
    "next" -> R.string.iptv_tint_next
    "past" -> R.string.iptv_tint_past
    "channel" -> R.string.iptv_look_column
    "buttons" -> R.string.iptv_tint_buttons
    "bar" -> R.string.iptv_gg_progress
    "text" -> R.string.iptv_tint_text
    "border" -> R.string.iptv_tint_border
    "playing" -> R.string.iptv_tint_playing
    else -> R.string.iptv_tint_name
}

/** What the guide colors are right now, for the row that opens them. */
internal fun guideColorsLabel(look: LiveLook): Int = when {
    look.guideColors.isEmpty() -> R.string.iptv_settings_backdrop_match_theme
    else -> when (LiveLook.GUIDE_SETS.entries.firstOrNull { it.value == look.guideColors }?.key) {
        "ocean" -> R.string.iptv_tint_ocean
        "forest" -> R.string.iptv_tint_forest
        "ember" -> R.string.iptv_tint_ember
        "plum" -> R.string.iptv_tint_plum
        else -> R.string.iptv_tint_mine
    }
}

/** Every part of the guide with its colors, down the right side: the guide beside it changes as you pick. */
@Composable
internal fun GuideColorsDialog(look: LiveLook, onChange: ((LiveLook) -> LiveLook) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val back = remember { FocusRequester() }
    /** The part whose own color is being mixed. */
    var mixing by remember { mutableStateOf<String?>(null) }
    var from by remember { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    LiveDialog(onDismiss = { if (mixing != null) mixing = null else onDismiss() }, side = true, sideWidth = 354.dp) { // Covers the settings card it opens from.
        val part = mixing
        if (part != null) OwnColorPage(part, look, onChange, onReset = { onChange { it.withGuideColor(part, null) }; mixing = null })
        else Column(Modifier.verticalScroll(scroll)) {
            val quiet = NuvioTheme.colors.TextSecondary
            LiveText(stringResource(R.string.iptv_tint_title), size = 18.sp, weight = FontWeight.Bold)
            LiveText(stringResource(R.string.iptv_tint_note), size = 11.sp, color = quiet, maxLines = 3)
            TintHeading(R.string.iptv_tint_sets)
            Tiles(listOf<String?>(null) + LiveLook.GUIDE_SETS.keys) { set, modifier ->
                val colors = set?.let(LiveLook.GUIDE_SETS::getValue).orEmpty()
                TintTile(set ?: "none", look.guideColors == colors, if (set == null) modifier.focusRequester(first) else modifier, { onChange { it.copy(guideColors = colors) } }) { focused ->
                    if (set == null) NoTint(focused)
                    else Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf("channel", "now", "next", "bar").forEach { p ->
                            Box(Modifier.size(width = 6.dp, height = 18.dp).clip(RoundedCornerShape(2.dp)).background(guideTint(p, colors.getValue(p)) ?: Color.Transparent))
                        }
                    }
                }
            }
            LiveLook.GUIDE_PARTS.forEach { p ->
                TintHeading(partLabel(p))
                val now = look.guideColors[p]
                val own = now?.takeIf { it.startsWith("#") }
                Tiles(listOfNotNull(LiveLook.CLEAR.takeIf { p == "buttons" }).let { listOf<String?>(null) + it } + LiveLook.GUIDE_COLORS + OWN) { name, modifier ->
                    val picked = if (name == OWN) own != null else now == name
                    TintTile(name ?: "none", picked, if (name == OWN && from == p) modifier.focusRequester(back) else modifier, {
                        if (name == OWN) { from = p; mixing = p } else onChange { it.withGuideColor(p, name) }
                    }) { focused ->
                        when {
                            // Two different "nothing"s here, so both are written out.
                            p == "buttons" && name == null -> TileWord(R.string.iptv_tint_buttons_usual, focused)
                            name == LiveLook.CLEAR -> TileWord(R.string.iptv_tint_buttons_none, focused)
                            name == null -> NoTint(focused)
                            name == OWN && own == null -> Box(Modifier.size(18.dp).clip(CircleShape).background(Brush.sweepGradient(RAINBOW)))
                            else -> Box(
                                Modifier.size(18.dp).clip(CircleShape).background(guideTint(p, if (name == OWN) own.orEmpty() else name) ?: Color.Transparent)
                                    .border(1.dp, (if (focused) focusedTextColor(true) else Color.White).copy(alpha = 0.4f), CircleShape)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            BoxedRow(Modifier.fillMaxWidth(), onClick = { onChange { it.copy(guideColors = emptyMap()) } }) { focused ->
                LiveText(stringResource(R.string.iptv_tint_reset_all), size = 13.sp, weight = FontWeight.Medium, color = gearText(focused), maxLines = 2)
            }
        }
        LaunchedEffect(mixing) {
            if (mixing != null) return@LaunchedEffect
            repeat(10) { delay(50); if ((if (from == null) first else back).take()) return@LaunchedEffect }
        }
    }
}

/** Your own color for one part: three bars moved with Left and Right, or typed in. */
@Composable
private fun OwnColorPage(part: String, look: LiveLook, onChange: ((LiveLook) -> LiveLook) -> Unit, onReset: () -> Unit) {
    val first = remember { FocusRequester() }
    // Kept as moved, not worked out again from the color: black or gray would forget the hue.
    var mix by remember {
        val now = look.guideColors[part]?.takeIf { it != LiveLook.CLEAR }?.let { guideTint(part, it) }
        mutableStateOf(now?.let(::hslOf) ?: floatArrayOf(210f, 0.4f, START_LIGHT[part] ?: 0.3f))
    }
    var typing by remember { mutableStateOf(false) }
    fun use(next: FloatArray) {
        mix = if (part == "bg") darkEnough(next) else next
        val code = hexOf(Color.hsl(mix[0], mix[1], mix[2]))
        onChange { it.withGuideColor(part, code) }
    }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        LiveText(stringResource(partLabel(part)), size = 18.sp, weight = FontWeight.Bold)
        LiveText(stringResource(if (part == "bg") R.string.iptv_tint_own_note_bg else R.string.iptv_tint_own_note), size = 11.sp, color = NuvioTheme.colors.TextSecondary, maxLines = 4)
        Spacer(Modifier.height(8.dp))
        MixBar(stringResource(R.string.iptv_look_color), mix[0] / 360f, RAINBOW, Modifier.focusRequester(first)) { by ->
            use(floatArrayOf((mix[0] + by * 10f + 360f) % 360f, mix[1], mix[2]))
        }
        MixBar(stringResource(R.string.iptv_tint_strength), mix[1], listOf(Color.hsl(mix[0], 0f, 0.5f), Color.hsl(mix[0], 1f, 0.5f))) { by ->
            use(floatArrayOf(mix[0], (mix[1] + by * 0.05f).coerceIn(0f, 1f), mix[2]))
        }
        MixBar(stringResource(R.string.iptv_tint_brightness), mix[2], listOf(Color.Black, Color.hsl(mix[0], mix[1], 0.5f), Color.White)) { by ->
            use(floatArrayOf(mix[0], mix[1], (mix[2] + by * 0.03f).coerceIn(0f, 1f)))
        }
        BoxedRow(Modifier.fillMaxWidth(), onClick = { typing = true }) { focused ->
            LiveText(stringResource(R.string.iptv_tint_type), size = 13.sp, weight = FontWeight.Medium, color = gearText(focused), modifier = Modifier.weight(1f), maxLines = 2)
            LiveText(hexOf(Color.hsl(mix[0], mix[1], mix[2])), size = 12.sp, color = gearText(focused, dim = true))
        }
        BoxedRow(Modifier.fillMaxWidth(), onClick = onReset) { focused ->
            LiveText(stringResource(R.string.iptv_tint_reset), size = 13.sp, weight = FontWeight.Medium, color = gearText(focused), maxLines = 2)
        }
    }
    if (typing) HexColorDialog(
        Color.hsl(mix[0], mix[1], mix[2]).toArgb(),
        onConfirm = { c ->
            typing = false
            use(hslOf(Color(c or 0xFF000000.toInt())))
        },
        onDismiss = { typing = false }
    )
    LaunchedEffect(Unit) { repeat(10) { delay(50); if (first.take()) return@LaunchedEffect } }
}

@Composable
private fun MixBar(title: String, at: Float, colors: List<Color>, modifier: Modifier = Modifier, onStep: (Int) -> Unit) = BoxedRow(
    modifier.fillMaxWidth().onKeyEvent { e ->
        val by = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> return@onKeyEvent false }
        if (e.type == KeyEventType.KeyDown) onStep(by)
        true
    },
    onClick = {}
) { focused ->
    Column(Modifier.weight(1f)) {
        LiveText(title, size = 13.sp, weight = FontWeight.Medium, color = gearText(focused))
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier.fillMaxWidth().height(16.dp).drawBehind {
                val h = 9.dp.toPx()
                val top = (size.height - h) / 2f
                drawRoundRect(Brush.horizontalGradient(colors), Offset(0f, top), Size(size.width, h), CornerRadius(h / 2f))
                val w = 6.dp.toPx()
                val x = (size.width - w) * at.coerceIn(0f, 1f)
                val edge = 1.5.dp.toPx()
                drawRoundRect(Color.Black.copy(alpha = 0.7f), Offset(x - edge, 0f), Size(w + edge * 2, size.height), CornerRadius(w))
                drawRoundRect(Color.White, Offset(x, edge), Size(w, size.height - edge * 2), CornerRadius(w))
            }
        )
    }
}

private const val OWN = "own"
private val RAINBOW = (0..360 step 60).map { Color.hsl(it % 360f, 0.8f, 0.55f) }
private val START_LIGHT = mapOf("bg" to 0.08f, "now" to 0.3f, "next" to 0.18f, "past" to 0.11f, "channel" to 0.17f, "buttons" to 0.18f, "bar" to 0.6f, "text" to 0.86f, "name" to 0.86f)

/** The same color, no brighter than white text can still be read on: the info panel sits right on the background. */
internal fun darkEnough(mix: FloatArray): FloatArray {
    var light = mix[2]
    while (light > 0f && Color.hsl(mix[0], mix[1], light).luminance() > 0.14f) light -= 0.01f
    return floatArrayOf(mix[0], mix[1], light.coerceAtLeast(0f))
}

internal fun hexOf(color: Color): String = "#%06X".format(java.util.Locale.ROOT, color.toArgb() and 0xFFFFFF)

internal fun hslOf(color: Color): FloatArray {
    val high = maxOf(color.red, color.green, color.blue)
    val low = minOf(color.red, color.green, color.blue)
    val d = high - low
    val l = (high + low) / 2f
    if (d < 0.0001f) return floatArrayOf(210f, 0f, l)
    val h = when (high) {
        color.red -> ((color.green - color.blue) / d).mod(6f)
        color.green -> (color.blue - color.red) / d + 2f
        else -> (color.red - color.green) / d + 4f
    } * 60f
    return floatArrayOf(h % 360f, (d / (1f - kotlin.math.abs(2f * l - 1f))).coerceIn(0f, 1f), l)
}

@Composable
private fun TintHeading(title: Int) = LiveText(
    stringResource(title), size = 12.sp, weight = FontWeight.Bold, color = NuvioTheme.colors.TextSecondary,
    modifier = Modifier.padding(top = 12.dp, bottom = 5.dp)
)

@Composable
private fun NoTint(focused: Boolean) =
    Icon(Icons.Default.Close, contentDescription = null, tint = focusedTextColor(focused), modifier = Modifier.size(15.dp))

@Composable
private fun TileWord(word: Int, focused: Boolean) =
    LiveText(stringResource(word), size = 11.sp, weight = FontWeight.SemiBold, color = focusedTextColor(focused), maxLines = 1)

@Composable
private fun Tiles(all: List<String?>, tile: @Composable (String?, Modifier) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    all.chunked(6).forEach { line ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            line.forEach { tile(it, Modifier.weight(1f)) }
            repeat(6 - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TintTile(name: String, picked: Boolean, modifier: Modifier, onClick: () -> Unit, content: @Composable (Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val palette = stagePalette()
    val cell = liveCellColors(focused, if (picked) palette.onNow else palette.cell)
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.height(34.dp).clip(shape).background(cell.background)
            .border(2.dp, if (focused && !picked) cell.border else if (picked) NuvioTheme.colors.Secondary else Color.White.copy(alpha = 0.08f), shape)
            .semantics { contentDescription = name }
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content(focused) }
}
