package com.nuvio.tv.livetv.community

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.studio.DAY_MINUTES
import com.nuvio.tv.livetv.studio.StudioFocus
import com.nuvio.tv.livetv.studio.StudioIcon
import com.nuvio.tv.livetv.studio.lengthText
import com.nuvio.tv.livetv.studio.minuteText
import com.nuvio.tv.livetv.studio.studioFocus
import com.nuvio.tv.livetv.ui.LivePosterImage
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.guideSurfaceVariant
import com.nuvio.tv.livetv.ui.liveCellColors
import com.nuvio.tv.livetv.ui.okTapOrHold
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal val HeartRed = Color(0xFFFF5A76)

internal fun numberText(n: Int): String = NumberFormat.getIntegerInstance().format(n)

/** Usual artwork for a title, the same source the add-ons' posters come from. */
internal fun artOf(imdb: String, kind: String) = "https://images.metahub.space/$kind/medium/$imdb/img"

// ------------------------------------------------------------------ words

@Composable
internal fun dayWords(days: Set<Int>): String = when (days) {
    (0..6).toSet() -> stringResource(R.string.community_every_day)
    (0..4).toSet() -> stringResource(R.string.community_weekdays)
    setOf(5, 6) -> stringResource(R.string.community_weekends)
    else -> days.sorted().joinToString(", ") { dayName(it) }
}

internal fun dayName(day: Int): String = DayOfWeek.of(day + 1).getDisplayName(TextStyle.SHORT, Locale.getDefault())

/** "5 shows, 2 movies" */
@Composable
internal fun makeupWords(shows: Int, movies: Int): String = listOfNotNull(
    shows.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.community_shows, it, it) },
    movies.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.community_movies, it, it) }
).joinToString(", ")

@Composable
internal fun mainWords(c: ChannelCard, use24h: Boolean): String {
    val m = c.main ?: return stringResource(if (c.shuffle) R.string.community_shuffled_day else R.string.community_ordered_day)
    return stringResource(R.string.community_when_title, dayWords(m.days), minuteText(m.atMinute, use24h), m.title.ifBlank { stringResource(R.string.community_a_movie) })
}

@Composable
internal fun countWords(likes: Int, adds: Int): String = stringResource(
    R.string.community_counts, pluralStringResource(R.plurals.community_likes, likes, numberText(likes)), pluralStringResource(R.plurals.community_downloads, adds, numberText(adds))
)

@Composable
internal fun titleWords(t: PackTitle): String {
    if (!t.show) return stringResource(R.string.community_movie) + ", " + lengthText(t.minutes * 60_000L)
    val s = t.seasons.keys.sorted()
    val seasons = when {
        s.size == 1 -> stringResource(R.string.community_season, s[0])
        s.last() - s.first() == s.size - 1 -> stringResource(R.string.community_seasons_to, s.first(), s.last())
        else -> stringResource(R.string.community_seasons, s.joinToString(", "))
    }
    return seasons + ", " + pluralStringResource(R.plurals.community_episodes, t.videos, t.videos)
}

// ------------------------------------------------------------------ a day of a channel

/** A stretch of a day: a set time playing title [title], or what plays in between (null). */
internal data class DayPart(val from: Int, val until: Int, val title: Int?)

/** One day from start to finish, about: set times run for their videos' usual length. */
internal fun dayParts(pack: ChannelPack, day: Int): List<DayPart> {
    val movies = pack.titles.filter { !it.show }
    fun minutes(s: PackSlot) = s.episodes * (pack.titles.getOrNull(s.title)?.minutes ?: if (movies.isEmpty()) 110 else movies.sumOf { it.minutes } / movies.size)
    val out = ArrayList<DayPart>()
    var t = 0
    for (s in pack.slots.filter { day in it.days }.sortedBy { it.atMinute }) {
        val from = maxOf(s.atMinute, t)
        if (from >= DAY_MINUTES) break
        if (from - t > SHORT_GAP) out += DayPart(t, from, null)
        t = from + minutes(s)
        out += DayPart(from, minOf(t, DAY_MINUTES), s.title)
    }
    if (DAY_MINUTES - t > SHORT_GAP || out.isEmpty()) out += DayPart(minOf(t, DAY_MINUTES - 1), DAY_MINUTES, null)
    // More than fits side by side: only the set times, as many as there is room for.
    return if (out.size <= MAX_PARTS) out else out.filter { it.title != null }.take(MAX_PARTS)
}

private const val SHORT_GAP = 15
private const val MAX_PARTS = 6

/** Widths follow length loosely, so a half-hour show can still be read. */
internal fun DayPart.weight(): Float = sqrt((until - from).coerceAtLeast(40).toFloat())

// ------------------------------------------------------------------ pictures

/**
 * A channel's first titles side by side: posters, or wide pictures when there are fewer than four,
 * always as high as four posters would be.
 */
@Composable
internal fun FourPictures(pics: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    val shown = pics.take(4)
    val spans = when (shown.size) { 1 -> listOf(4); 2 -> listOf(2, 2); 3 -> listOf(2, 1, 1); else -> List(shown.size) { 1 } }
    val gap = with(LocalDensity.current) { 4.dp.roundToPx() }
    Layout(content = { shown.forEachIndexed { i, (id, name) -> ChannelPicture(id, name, wide = spans[i] > 1) } }, modifier = modifier) { measurables, c ->
        val one = (c.maxWidth - gap * 3) / 4
        val height = (one * 1.5f).roundToInt()
        val placed = measurables.mapIndexed { i, m -> m.measure(Constraints.fixed(one * spans[i] + gap * (spans[i] - 1), height)) }
        layout(c.maxWidth, height) { var x = 0; placed.forEach { it.place(x, 0); x += it.width + gap } }
    }
}

/** A title's poster or backdrop, with its name in its place until the picture is there. */
@Composable
internal fun ChannelPicture(imdb: String, name: String, modifier: Modifier = Modifier, wide: Boolean = false, corner: Dp = 6.dp, named: Boolean = true) {
    Box(modifier.clip(RoundedCornerShape(corner)).background(guideSurfaceVariant()), contentAlignment = Alignment.Center) {
        val label: @Composable () -> Unit = { if (named) LiveText(name, size = 11.sp, weight = FontWeight.SemiBold, maxLines = 4) }
        if (wide) {
            var loaded by remember(imdb) { mutableStateOf(false) }
            if (!loaded) label()
            coil3.compose.AsyncImage(artOf(imdb, "background"), null, Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop, onSuccess = { loaded = true })
        } else LivePosterImage(artOf(imdb, "poster"), Modifier.matchParentSize(), fallback = label)
    }
}

// ------------------------------------------------------------------ counts and the heart

/** Where the little heart is on its card, so the big one can come out of it and go back in. */
@Stable
internal class HeartPlace {
    var card: LayoutCoordinates? = null
    var icon: LayoutCoordinates? = null
    var out by mutableStateOf(false)
}

@Composable
internal fun Counts(likes: Int, adds: Int, liked: Boolean, color: Color, place: HeartPlace?, size: TextUnit = 12.sp, plainHeart: Boolean = false) {
    val icon = with(LocalDensity.current) { size.toDp() } * 1.15f
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.onGloballyPositioned { place?.icon = it }.graphicsLayer { alpha = if (place?.out == true) 0f else 1f }) {
                StudioIcon(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (liked && !plainHeart) HeartRed else color, icon)
            }
            LiveText(numberText(likes), color = color, size = size, weight = FontWeight.Medium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            StudioIcon(Icons.Default.Download, color, icon)
            LiveText(numberText(adds), color = color, size = size, weight = FontWeight.Medium)
        }
    }
}

/** When, how far from the icon to the middle, and how big. */
private val beats = listOf(
    Triple(0f, 0f, 0f), Triple(.26f, 1f, 1f), Triple(.35f, 1f, 1.24f), Triple(.43f, 1f, 1.04f), Triple(.52f, 1f, 1.34f), Triple(.66f, 1f, 1f), Triple(.72f, 1f, 1f), Triple(1f, 0f, 0f)
)

/** The little heart grows into the middle of the card, beats twice like a real one, and goes back into its icon. */
@Composable
internal fun BoxScope.HeartBeat(vm: CommunityViewModel, id: String, place: HeartPlace, inRow: Boolean = false) {
    var played by remember { mutableIntStateOf(vm.beat) }
    val at = remember { Animatable(1f) }
    val beat = if (vm.beatOn == id) vm.beat else 0
    LaunchedEffect(beat) {
        if (beat <= played) return@LaunchedEffect
        played = beat
        try {
            at.snapTo(0f)
            place.out = true
            at.animateTo(1f, tween(1300, easing = LinearEasing))
        } finally {
            place.out = false
        }
    }
    if (!place.out) return
    val card = place.card?.takeIf { it.isAttached } ?: return
    // A card without its own little heart: it grows and goes where it is.
    val icon = place.icon?.takeIf { it.isAttached }
    val from = icon?.let { card.localPositionOf(it, Offset(it.size.width / 2f, it.size.height / 2f)) } ?: Offset(card.size.width / 2f, card.size.height / 2f)
    val to = if (inRow) from else Offset(card.size.width / 2f, card.size.height / 2f)
    val px = if (inRow && icon != null) icon.size.height * 1.9f else minOf(card.size.width, card.size.height) * .5f
    val size = with(LocalDensity.current) { px.toDp() }
    androidx.tv.material3.Icon(
        Icons.Default.Favorite, contentDescription = null, tint = Color(0xFFFF2F57),
        modifier = Modifier.align(Alignment.TopStart).size(size).graphicsLayer {
            val t = at.value
            val next = beats.indexOfFirst { it.first >= t }.coerceAtLeast(1)
            val (a, b) = beats[next - 1] to beats[next]
            val part = FastOutSlowInEasing.transform(((t - a.first) / (b.first - a.first)).coerceIn(0f, 1f))
            val small = (icon?.size?.width ?: 0) / px
            fun big(v: Float) = if (v == 0f) small else v
            val way = a.second + (b.second - a.second) * part
            val scale = big(a.third) + (big(b.third) - big(a.third)) * part
            scaleX = scale
            scaleY = scale
            translationX = from.x + (to.x - from.x) * way - px / 2
            translationY = from.y + (to.y - from.y) * way - px / 2
        }
    )
}

// ------------------------------------------------------------------ items

/** A picture that can be opened, and liked by holding OK. Its look is its own: the highlight is a ring around it. */
@Composable
internal fun PictureItem(
    s: StudioFocus, id: String, modifier: Modifier, /** Null: it shows the highlight itself. */ corner: RoundedCornerShape?, onClick: () -> Unit, onHold: (() -> Unit)?, onHolding: (Boolean) -> Unit = {},
    onSide: ((Int) -> Unit)? = null, grows: Boolean = false, content: @Composable BoxScope.(focused: Boolean) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val ring = ringColor()
    Box(
        modifier.studioFocus(s, id).then(
            if (onSide == null) Modifier else Modifier.onPreviewKeyEvent { e ->
                val by = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
                if (by != 0 && e.type == KeyEventType.KeyDown) onSide(by)
                by != 0
            }
        ).holdsToLike(onClick, onHold, onHolding)
            .graphicsLayer { if (grows && focused) { scaleX = 1.04f; scaleY = 1.04f } }
            .then(if (corner == null) Modifier else Modifier.drawBehind { if (focused) ringAround(corner, ring) }.clip(corner))
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) { content(focused) }
}

private fun DrawScope.ringAround(corner: RoundedCornerShape, color: Color) {
    val gap = 4.dp.toPx()
    drawRoundRect(color, Offset(-gap, -gap), Size(size.width + 2 * gap, size.height + 2 * gap), CornerRadius(corner.topStart.toPx(size, this) + gap), Stroke(2.5.dp.toPx()))
}

/** OK opens; holding it likes. [onHolding] tells the hint at the bottom to fill up meanwhile. */
internal fun Modifier.holdsToLike(onClick: () -> Unit, onHold: (() -> Unit)?, onHolding: (Boolean) -> Unit): Modifier = if (onHold == null) this else this
    .onPreviewKeyEvent { e ->
        if (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter) {
            if (e.type == KeyEventType.KeyUp) onHolding(false) else if (e.nativeKeyEvent.repeatCount == 0) onHolding(true)
        }
        false
    }
    .okTapOrHold(onClick, onHold)

/** Keeps a highlighted card [top] below the edge, clear of the header. One at least [whole] high goes to the very top. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun underHeader(top: Float, whole: Float) = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = if (size >= whole - 2f) offset else offset - top
}

/** Up goes to item [id], also where something else is closer. */
internal fun Modifier.upTo(s: StudioFocus, id: () -> String): Modifier = onPreviewKeyEvent { e ->
    val up = e.key == Key.DirectionUp
    if (up && e.type == KeyEventType.KeyDown) s.focusOn(id())
    up
}

internal val PillFill = Color(0xD118181B)

/** The theme's highlight as a ring that stands clear of what it is around. */
@Composable
internal fun ringColor(): Color = liveCellColors(true, Color.Transparent).let { if (it.border.alpha > 0f) it.border else it.background }

internal fun Modifier.pillRing(on: Boolean, color: Color, corner: Dp? = null): Modifier = if (!on) this else drawBehind {
    val gap = 3.5.dp.toPx()
    val r = CornerRadius((corner?.toPx() ?: (size.height / 2)) + gap)
    val area = Size(size.width + 2 * gap, size.height + 2 * gap)
    // Black between the two, so it also shows around something white or over a bright picture.
    drawRoundRect(Color.Black, Offset(-gap, -gap), area, r)
    drawRoundRect(color, Offset(-gap, -gap), area, r, Stroke(2.5.dp.toPx()))
}

/** The round buttons in the header. [bare] ones show only their icon. */
@Composable
internal fun Pill(
    s: StudioFocus, id: String, label: String, icon: ImageVector, modifier: Modifier = Modifier, on: Boolean = false, box: Boolean = false, bare: Boolean = false, turn: Float = 0f, badge: Int = 0, onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val color = if (on) Color(0xFF0A0A0A) else Color(0xFFE4E6E9)
    Row(
        modifier.studioFocus(s, id).height(32.dp).pillRing(focused, ringColor())
            .background(if (on) Color.White else if (box || focused) PillFill else Color.Transparent, CircleShape)
            .then(if (box) Modifier.border(1.dp, Color.White.copy(alpha = .17f), CircleShape) else Modifier)
            .onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label; if (on) selected = true }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = if (bare) 8.dp else 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.graphicsLayer { rotationZ = turn }) { StudioIcon(icon, color, if (bare) 16.dp else 14.dp) }
        if (!bare) LiveText(label, color = color, size = 13.sp, weight = FontWeight.SemiBold)
        if (badge > 0) Box(Modifier.size(17.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) { LiveText(numberText(badge), color = Color(0xFF0A0A0A), size = 10.sp, weight = FontWeight.Bold) }
    }
}
