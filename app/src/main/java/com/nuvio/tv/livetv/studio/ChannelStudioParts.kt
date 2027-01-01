package com.nuvio.tv.livetv.studio

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import com.nuvio.tv.livetv.community.ChannelPack
import com.nuvio.tv.livetv.community.PillFill
import com.nuvio.tv.livetv.community.artOf
import com.nuvio.tv.livetv.community.pillRing
import com.nuvio.tv.livetv.community.ringColor
import com.nuvio.tv.livetv.data.ChannelSlot
import com.nuvio.tv.livetv.ui.GuideGlassEdge
import com.nuvio.tv.livetv.ui.LiveFocusRow
import com.nuvio.tv.livetv.ui.LivePosterImage
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.LocalLiveSolidHighlight
import com.nuvio.tv.livetv.ui.focusedSecondaryTextColor
import com.nuvio.tv.livetv.ui.focusedTextColor
import com.nuvio.tv.livetv.ui.formatClock
import com.nuvio.tv.livetv.ui.guideSurfaceVariant
import com.nuvio.tv.livetv.ui.liveCellColors
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.uiText
import java.time.LocalDate
import java.time.ZoneId

/** Lets the page put the highlight on this item by [id], and remembers when it has it. */
@Composable
internal fun Modifier.studioFocus(s: StudioFocus, id: String, onFocus: (() -> Unit)? = null): Modifier {
    val requester = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    if (s.want == id) LaunchedEffect(id) {
        repeat(20) {
            // It may have had it all along, from before [s] was looking.
            if (has) { s.focused = id; s.want = null; return@LaunchedEffect }
            runCatching { requester.requestFocus() }
            withFrameNanos { }
        }
    }
    return this.focusRequester(requester).onFocusChanged {
        has = it.hasFocus
        // While the page is moving the highlight itself, whatever it passes over isn't a choice.
        if (it.hasFocus && (s.want == null || s.want == id)) {
            s.want = null
            s.focused = id
            onFocus?.invoke()
        }
    }
}

/** A group the highlight always enters on its picked item, wherever it comes from. */
internal fun Modifier.entersOn(picked: FocusRequester): Modifier = this
    .focusProperties { onEnter = { runCatching { picked.requestFocus() } } }
    .focusGroup()

/** Down goes to item [id], also where something else is closer. */
internal fun Modifier.downTo(s: StudioFocus, id: () -> String): Modifier = onPreviewKeyEvent { e ->
    val down = e.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
    if (down && e.type == KeyEventType.KeyDown) s.focusOn(id())
    down
}

/** The theme color as a resting fill, dimmed until white text reads well on it. */
@Composable
internal fun slotColor(): Color {
    val base = NuvioTheme.colors.Background
    val accent = NuvioTheme.colors.Secondary
    return remember(base, accent) {
        var share = 0.42f
        var color = lerp(base.copy(alpha = 1f), accent, share)
        while (share > 0.1f && 1.05f / (color.luminance() + 0.05f) < 5.6f) {
            share -= 0.03f
            color = lerp(base.copy(alpha = 1f), accent, share)
        }
        color
    }
}

/** Black or white, whichever reads on the theme color. */
@Composable
internal fun onAccent(): Color = if (NuvioTheme.colors.Secondary.luminance() > 0.179f) Color.Black else Color.White

/** Every button in the builder. */
internal val StudioButtonShape: Shape = RoundedCornerShape(14.dp)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun StudioItem(
    s: StudioFocus,
    id: String,
    modifier: Modifier = Modifier,
    idle: Color = Color.Transparent,
    idleText: Color = NuvioTheme.colors.TextPrimary,
    edge: Boolean = false,
    shape: Shape = StudioButtonShape,
    enabled: Boolean = true,
    onFocus: (() -> Unit)? = null,
    onClick: () -> Unit,
    content: @Composable BoxScope.(focused: Boolean, text: Color) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val colors = liveCellColors(focused, idle, idleText)
    Box(
        modifier = modifier
            .studioFocus(s, id, onFocus)
            .clip(shape)
            .background(colors.background)
            .then(
                if (focused) Modifier.border(2.dp, colors.border, shape)
                else if (edge) Modifier.border(1.dp, GuideGlassEdge, shape) else Modifier
            )
            .onFocusChanged { focused = it.isFocused }
            .focusProperties { canFocus = enabled }
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content(focused, colors.text) }
}

/** The round buttons. The picked one ([on]) is white, and the highlight is a ring around either. */
@Composable
internal fun StudioButton(
    s: StudioFocus,
    id: String,
    label: String,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    /** Only its label until it is picked or highlighted. */
    bare: Boolean = false,
    /** For a row of them in little room. */
    compact: Boolean = false,
    enabled: Boolean = true,
    onFocus: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier.studioFocus(s, id, onFocus).pillRing(focused, ringColor())
            .background(if (on) Color.White else if (bare && !focused) Color.Transparent else PillFill, CircleShape)
            .then(if (on || bare) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = .17f), CircleShape))
            .onFocusChanged { focused = it.isFocused }
            .focusProperties { canFocus = enabled }
            .semantics { if (on) selected = true }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = if (compact) 4.dp else 13.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) { LiveText(label, color = if (on) Color(0xFF0A0A0A) else Color(0xFFE4E6E9), size = if (compact) 12.sp else 13.sp, weight = FontWeight.SemiBold) }
}

/** A few choices side by side, the picked one filled in. */
@Composable
internal fun StudioChoices(s: StudioFocus, prefix: String, options: List<String>, picked: String, onPick: (String) -> Unit) {
    Row(
        Modifier.background(PillFill, CircleShape).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { option -> StudioButton(s, "$prefix-$option", uiText(option), on = option == picked, bare = true) { onPick(option) } }
    }
}

/**
 * One line of a list: [title], [sub] under it and [value] at the end. With [adjust], OK opens the value for
 * changing: Left and Right then change it until OK or Back. Otherwise Left and Right move on as anywhere else.
 */
@Composable
internal fun StudioRow(
    s: StudioFocus,
    id: String,
    title: String,
    sub: String? = null,
    value: String? = null,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    opens: Boolean = false,
    adjust: ((Int) -> Unit)? = null,
    onHold: (() -> Unit)? = null,
    onFocus: (() -> Unit)? = null,
    lead: (@Composable (focused: Boolean) -> Unit)? = null,
    /** Shown as small labels in place of [title]. */
    tags: List<String> = emptyList(),
    onClick: () -> Unit = {}
) {
    val changing = s.changing == id
    LiveFocusRow(
        modifier = modifier.fillMaxWidth().studioFocus(s, id, onFocus).then(
            if (adjust == null) Modifier else Modifier.onFocusChanged { if (!it.hasFocus && s.changing == id) s.changing = null }.onPreviewKeyEvent { e ->
                val step = when (e.nativeKeyEvent.keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> -1
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                    else -> 0
                }
                if (changing && step != 0 && e.type == KeyEventType.KeyDown) adjust(step)
                changing && step != 0
            }
        ),
        selected = selected, onClick = { if (adjust != null) s.changing = if (changing) null else id else onClick() }, onLongClick = onHold,
        horizontalPadding = 10.dp, verticalPadding = 7.dp
    ) { focused ->
        lead?.invoke(focused)
        Column(Modifier.weight(1f)) {
            if (tags.isEmpty()) LiveText(title, color = focusedTextColor(focused), size = 14.sp)
            else Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { tags.forEach { StudioTag(it, focused) } }
            val line = if (changing) uiText("Left or Right to change, OK when done") else sub
            if (line != null) LiveText(line, color = focusedSecondaryTextColor(focused), size = 12.sp)
        }
        if (value != null || opens) Row(verticalAlignment = Alignment.CenterVertically) {
            val tint = focusedSecondaryTextColor(focused)
            if (changing) StudioIcon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, tint)
            if (value != null) LiveText(value, color = tint, size = 14.sp)
            if (opens || changing) StudioIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tint)
        }
    }
}

@Composable
private fun StudioTag(text: String, focused: Boolean) {
    val color = focusedTextColor(focused)
    val shape = RoundedCornerShape(4.dp)
    LiveText(
        text, Modifier.border(1.dp, color.copy(alpha = 0.35f), shape).padding(horizontal = 6.dp, vertical = 1.dp),
        color = color, size = 12.sp, weight = FontWeight.SemiBold
    )
}

@Composable
internal fun StudioIcon(icon: ImageVector, tint: Color, size: Dp = 18.dp) =
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size))

/** A checkbox ([on] null: some of it), or a round one for a single choice. */
@Composable
internal fun StudioTick(on: Boolean?, focused: Boolean, round: Boolean = false) {
    val shape = if (round) CircleShape else RoundedCornerShape(5.dp)
    val solid = focused && LocalLiveSolidHighlight.current
    val fill = if (solid) com.nuvio.tv.livetv.ui.onHighlight else NuvioTheme.colors.Secondary
    val mark = if (solid) (com.nuvio.tv.livetv.ui.LocalLiveHighlight.current?.fill ?: NuvioTheme.colors.Secondary) else onAccent()
    Box(
        Modifier.size(18.dp).clip(shape)
            .background(if (on != false) fill else Color.Transparent)
            .border(1.5.dp, if (on != false) fill else focusedSecondaryTextColor(focused), shape),
        contentAlignment = Alignment.Center
    ) {
        if (on == true) StudioIcon(Icons.Default.Check, mark, 13.dp)
        if (on == null) StudioIcon(Icons.Default.Remove, mark, 13.dp)
    }
}

/** Which picture stands for a title ([ChannelSlot.MOVIES]: one of the channel's movies). */
internal fun ChannelStudioState.faceOf(what: String): String? =
    if (what == ChannelSlot.MOVIES) def.titleKeys.firstOrNull { it.startsWith("movie:") } else what.ifBlank { null }

/** The wide picture or the logo of a title: the one its details came with, or the usual one for its id. */
internal fun ChannelStudioState.pictureOf(key: String?, logo: Boolean = false): String? {
    if (key == null) return null
    val known = titles[key]
    return (if (logo) known?.logo else known?.background)?.ifBlank { null }
        ?: key.substringAfter(':').takeIf(ChannelPack::isImdb)?.let { artOf(it, if (logo) "logo" else "background") }
}

/** What the page's picture shows: the slot or title that is highlighted or open, else something on that day. */
internal fun ChannelStudioState.artKey(): String? {
    val at = focused.orEmpty()
    fun slotOf(id: String) = def.plan.slots.firstOrNull { it.id == id }
    val now = when {
        menu != null -> menu?.key
        screen == StudioScreen.EPISODES -> episodesOf?.key
        slot != null -> slot?.let { faceOf(it.what) }
        tab == StudioTab.SOURCES && sourceKey in def.titleKeys -> sourceKey
        tab == StudioTab.PREVIEW && at.startsWith("pv-") -> previewed
        at.startsWith("sl-") -> slotOf(at.removePrefix("sl-"))?.let { faceOf(it.what) }
        at.startsWith("t-") -> at.removePrefix("t-")
        else -> null
    }
    return now ?: def.plan.slots.filter { day in it.days }.maxByOrNull { it.atMinute }?.let { faceOf(it.what) } ?: def.titleKeys.firstOrNull()
}

/** A list that brings the item the page wants highlighted on screen. [ids] are its rows in order. */
@Composable
internal fun StudioList(s: StudioFocus, ids: List<String>, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    val state = rememberLazyListState((ids.indexOf(s.want) - 2).coerceAtLeast(0))
    LaunchedEffect(s.want, ids) {
        val index = ids.indexOf(s.want)
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            state.scrollToItem((index - 2).coerceAtLeast(0))
        }
    }
    LazyColumn(modifier, state, verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
}

@Composable
internal fun StudioPanel(modifier: Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.clip(shape).background(Color(0xDB101012)).border(1.dp, Color.White.copy(alpha = .12f), shape).padding(12.dp), content = content)
}

@Composable
internal fun StudioHint(text: String, modifier: Modifier = Modifier, maxLines: Int = 3) =
    LiveText(text, modifier, color = NuvioTheme.colors.TextSecondary, size = 12.sp, maxLines = maxLines)

@Composable
internal fun StudioHeading(text: String, modifier: Modifier = Modifier) =
    LiveText(text, modifier.padding(horizontal = 10.dp), size = 17.sp, weight = FontWeight.SemiBold)

/** A title's poster, with its name in its place until the picture is there. */
@Composable
internal fun StudioPoster(url: String?, name: String, modifier: Modifier = Modifier, named: Boolean = true) {
    Box(modifier.aspectRatio(2f / 3f).clip(RoundedCornerShape(5.dp)).background(guideSurfaceVariant()), contentAlignment = Alignment.Center) {
        val label: @Composable () -> Unit = {
            if (named) LiveText(name, Modifier.padding(8.dp), size = 14.sp, weight = FontWeight.SemiBold, maxLines = 4)
        }
        if (url.isNullOrBlank()) label() else LivePosterImage(url, Modifier.fillMaxSize(), fallback = label)
    }
}

/** A poster with its name under it. Only the poster shows the highlight. */
@Composable
internal fun StudioTile(
    s: StudioFocus, id: String, name: String, sub: String, poster: String?, onClick: () -> Unit
) = StudioPicture(s, id, Modifier.fillMaxWidth(), name, sub, onClick) { focused ->
    StudioPoster(poster, name, Modifier.fillMaxWidth().pillRing(focused, ringColor(), 5.dp))
}

@Composable
internal fun StudioPicture(
    s: StudioFocus, id: String, modifier: Modifier, name: String, sub: String, onClick: () -> Unit, picture: @Composable (focused: Boolean) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier.studioFocus(s, id).onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        picture(focused)
        LiveText(name, Modifier.padding(top = 7.dp), color = Color.White, size = 13.5.sp, weight = FontWeight.SemiBold, marquee = focused)
        LiveText(sub, color = Color(0xFFA9ADB3), size = 11.sp)
    }
}

@Composable
internal fun daysDisplay(days: Set<Int>): String = when (days) {
    emptySet<Int>() -> uiText("No days")
    (0..6).toSet() -> uiText("Every day")
    (0..4).toSet() -> uiText("Weekdays")
    setOf(5, 6) -> uiText("Weekends")
    else -> {
        val names = ArrayList<String>()
        days.sorted().forEach { day -> names.add(uiText(DAY_SHORT[day])) }
        names.joinToString(", ")
    }
}

@Composable
internal fun studioLengthText(ms: Long): String {
    val minutes = ms / 60_000L
    val hours = minutes / 60
    return when {
        hours == 0L -> uiText("%1\$dm", minutes)
        minutes % 60 == 0L -> uiText("%1\$dh", hours)
        else -> uiText("%1\$dh %2\$dm", hours, minutes % 60)
    }
}

@Composable
internal fun studioTitleName(s: ChannelStudioState, what: String): String =
    if (what == ChannelSlot.MOVIES) uiText("Movie night") else s.nameOf(what)

/** A time of day written the way the guide's clock setting asks. */
internal fun minuteText(minute: Int, use24h: Boolean): String = formatClock(
    // A day without a clock change in any time zone still in use.
    LocalDate.of(2025, 1, 15).atTime(minute / 60 % 24, minute % 60).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
    use24h
)
