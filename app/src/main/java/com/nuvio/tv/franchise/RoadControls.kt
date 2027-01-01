package com.nuvio.tv.franchise

import androidx.compose.foundation.focusGroup
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.Icons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.InterFamily

/*
 * The pieces the road map pages and the builder are put together from. Everything the remote can
 * land on has a code, so a page can say where the highlight belongs after something changed.
 */

internal class RoadSpots(private val onFocus: (String?) -> Unit) {
    private val requesters = HashMap<String, FocusRequester>()
    var current by mutableStateOf<String?>(null)
        private set
    private var holder: Any? = null

    fun of(code: String): FocusRequester = requesters.getOrPut(code) { FocusRequester() }

    /** [owner] is the element itself: one that goes away must not take the highlight from another with its code. */
    fun changed(code: String, on: Boolean, owner: Any) {
        if (on) {
            current = code
            holder = owner
            onFocus(code)
        } else if (holder === owner) {
            current = null
            holder = null
        }
    }
}

internal val LocalRoadSpots = staticCompositionLocalOf<RoadSpots> { error("No RoadSpots") }

/** False for the part of a page the highlight can't go to right now, such as what is behind a card. */
internal val LocalRoadReach = compositionLocalOf { true }

/** Something the remote can land on and press. */
@Composable
internal fun RoadSpot(
    code: String, modifier: Modifier = Modifier, enabled: Boolean = true, label: String? = null, selected: Boolean? = null, onFocus: () -> Unit = {}, onOk: () -> Unit = {},
    content: @Composable BoxScope.(focused: Boolean) -> Unit
) {
    val spots = LocalRoadSpots.current
    val reach = LocalRoadReach.current && enabled
    val owner = remember(code) { Any() }
    DisposableEffect(owner) { onDispose { spots.changed(code, false, owner) } }
    Box(
        modifier.focusRequester(remember(code) { spots.of(code) })
            .onFocusChanged {
                spots.changed(code, it.isFocused, owner)
                if (it.isFocused) onFocus()
            }
            .focusProperties { canFocus = reach }
            .semantics {
                if (label != null) contentDescription = label
                if (selected != null) this.selected = selected
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled, onClick = onOk)
    ) { content(spots.current == code) }
}

@Composable
internal fun RoadPress(code: String, text: String, fill: Color? = null, enabled: Boolean = true, pressed: Boolean = false, modifier: Modifier = Modifier, onOk: () -> Unit) =
    RoadSpot(code, modifier, enabled, label = text, selected = pressed.takeIf { it }, onOk = onOk) { RoadButton(text, it, fill = if (pressed) RoadColors.Text else fill, enabled = enabled) }

/** One choice on the right side: its name, and what it is set to. */
@Composable
internal fun RoadOption(code: String, text: String, value: String? = null, bad: Boolean = false, modifier: Modifier = Modifier, onOk: () -> Unit) {
    val shape = RoundedCornerShape(8.u)
    RoadSpot(code, modifier.fillMaxWidth(), label = listOfNotNull(text, value).joinToString(", "), onOk = onOk) { on ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.u).focusRing(on, 8f, gap = 2f).background(RoadColors.Ink3, shape).border(1.u, RoadColors.LineStrong, shape).padding(horizontal = 20.u, vertical = 8.u),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.u)
        ) {
            BodyText(text, 19, Modifier.weight(1f), color = if (bad) RoadBad else RoadColors.Text, bold = true, maxLines = 2)
            if (value != null) BodyText(value, 16, color = RoadColors.Soft)
        }
    }
}

internal val RoadBad = Color(0xFFFF8A80)
internal val RoadWait = Color(0xFFF4B13E)

@Composable
internal fun RoadLabel(text: String, modifier: Modifier = Modifier) = DisplayText(text, 17, modifier, color = RoadColors.Muted, spacing = .2f)

/** A line of text to fill in. OK opens the keyboard; Back or Done closes it, and [onBack] can leave with the same press. */
@Composable
internal fun RoadField(
    code: String, value: String, placeholder: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, typeNow: Boolean = false, words: Boolean = true, onBack: () -> Unit = {}, onDone: () -> Unit = {}
) {
    val spots = LocalRoadSpots.current
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var typing by remember { mutableStateOf(false) }
    val on = spots.current == code
    val shape = RoundedCornerShape(8.u)
    fun finish() {
        if (!typing) return
        typing = false
        keyboard?.hide()
        runCatching { spots.of(code).requestFocus() }
    }
    LaunchedEffect(typing) {
        if (!typing) return@LaunchedEffect
        repeat(20) {
            withFrameNanos { }
            if (runCatching { field.requestFocus() }.isSuccess) {
                keyboard?.show()
                return@LaunchedEffect
            }
        }
        typing = false
    }
    // Opened to be typed in: the keyboard comes up as soon as the highlight is here.
    var opened by remember { mutableStateOf(!typeNow) }
    LaunchedEffect(on) { if (on && !opened) { opened = true; typing = true } }
    BackHandler(typing) { finish(); onBack() }
    RoadSpot(code, modifier.fillMaxWidth(), label = value.ifEmpty { placeholder }, onOk = { typing = true }) {
        Box(
            Modifier.fillMaxWidth().height(60.u).focusRing(on || typing, 8f, gap = 2f).background(RoadColors.Ink, shape).border(1.u, RoadColors.LineStrong, shape).padding(horizontal = 20.u),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) BodyText(placeholder, 21)
            BasicTextField(
                value, onChange, Modifier.fillMaxWidth().focusProperties { canFocus = typing }.focusRequester(field)
                    .onFocusChanged { if (!it.isFocused && typing) { typing = false; keyboard?.hide() } }
                    .onPreviewKeyEvent { e ->
                        if (e.key == Key.DirectionUp || e.key == Key.DirectionDown) {
                            if (e.type == KeyEventType.KeyDown) finish()
                            true
                        } else false
                    },
                singleLine = true, cursorBrush = SolidColor(RoadColors.Text),
                textStyle = TextStyle(color = RoadColors.Text, fontFamily = InterFamily, fontWeight = FontWeight.SemiBold, fontSize = 21.t),
                keyboardOptions = KeyboardOptions(capitalization = if (words) KeyboardCapitalization.Words else KeyboardCapitalization.None, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { finish(); onDone() })
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
/** Keeps the highlight [margin] away from the edges, moving no more than it has to. */
@Composable
internal fun RoadScroll(margin: Int, content: @Composable () -> Unit) {
    val lead = with(LocalDensity.current) { margin.u.toPx() }
    val spec = remember(lead) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val m = minOf(lead, (containerSize - size) / 2).coerceAtLeast(0f)
                return if (offset < m) offset - m else if (offset + size > containerSize - m) offset + size - containerSize + m else 0f
            }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

internal const val CARD_W = 172f
internal const val CARD_H = 258f

/** A road map's poster, to press. */
@Composable
internal fun RoadCard(
    code: String, name: String, accent: Int, emblem: String, line: String, logo: String? = null, share: Float = 0f, by: String? = null, tag: Pair<String, Color>? = null, packId: String = "", made: Boolean = false,
    counts: (@Composable () -> Unit)? = null, onOk: () -> Unit
) = RoadSpot(code, label = listOfNotNull(name, tag?.first, by, line).joinToString(", "), onOk = onOk) { on ->
    Box(Modifier.size(CARD_W.u, CARD_H.u).graphicsLayer { val s = if (on) 1.04f else 1f; scaleX = s; scaleY = s }.focusRing(on, 6f)) {
        // The same poster as everywhere else, drawn a little smaller so a row holds more.
        val density = LocalDensity.current
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(6.u)).background(RoadColors.Ink3)) {
            CompositionLocalProvider(LocalDensity provides Density(density.density * CARD_W / COVER_W, density.fontScale)) { RoadCover(name, accent, emblem, line, logo, share, by, tag, packId, made, counts = counts) }
        }
    }
}

@Composable
internal fun GlyphBox(emblem: String, accent: Color, size: Int, icon: Float) =
    Box(Modifier.size(size.u).background(accent.copy(alpha = .18f), RoundedCornerShape(8.u)), contentAlignment = Alignment.Center) { Emblem(emblem, icon, SolidColor(accent)) }

/** "All seasons", "Seasons 1–3", "Season 2, episodes 1–9"; null for a movie. */
@Composable
internal fun partOf(s: RoadItem.Stop): String? {
    if (!s.tv) return null
    val first = s.seasons.firstOrNull() ?: return stringResource(R.string.road_all_seasons)
    val from = s.episodeFrom
    val specials = stringResource(R.string.episodes_specials)
    return when {
        first == 0 && from != null -> specials + ", " + (s.episodeTo?.let { episodesText(from, it) } ?: stringResource(R.string.road_from_episode, from))
        s.seasons == listOf(0) -> specials
        0 in s.seasons -> s.seasons.filter { it > 0 }.let { l -> if (l.size == 1) stringResource(R.string.road_season_n, l[0]) else stringResource(R.string.road_seasons_n, l.ranges()) } + " + " + specials
        from != null && s.episodeTo == null -> stringResource(R.string.road_season_part, first, stringResource(R.string.road_from_episode, from))
        from != null -> stringResource(R.string.road_season_part, first, episodesText(from, s.episodeTo!!))
        s.seasons.size == 1 -> stringResource(R.string.road_season_n, first)
        else -> stringResource(R.string.road_seasons_n, s.seasons.ranges())
    }
}

@Composable
internal fun episodesText(from: Int, to: Int) = if (from == to) stringResource(R.string.road_episode_n, from) else stringResource(R.string.road_episodes_n, from, to)

@Composable
internal fun metaOf(s: RoadItem.Stop) = listOfNotNull(s.year.toString(), partOf(s)).joinToString(" · ")

@Composable
internal fun titlesText(n: Int) = pluralStringResource(R.plurals.franchise_titles, n, n)

@Composable
internal fun StopPoster(s: RoadItem.Stop, repo: FranchiseRepository, modifier: Modifier) {
    val node = remember(s) { s.node() }
    Box(modifier.background(RoadColors.Ink3)) { RoadImage(artOf(node, "poster"), Modifier.fillMaxSize(), fallback = { repo.images(node)?.posterUrl }) }
}

/** An order's name: its own, or what the app calls it. */
@Composable
internal fun orderName(kind: OrderKind, own: String = ""): String = when (kind) {
    OrderKind.RELEASE -> stringResource(R.string.road_order_release)
    OrderKind.STORY -> stringResource(R.string.road_order_story)
    OrderKind.SHORT -> stringResource(R.string.road_order_short)
    OrderKind.OWN -> if (own.isBlank()) stringResource(R.string.road_order_own) else if (own == OrderKind.OWN.title) stringResource(R.string.road_order_default) else own
}

/** A route's name. The app's own road maps say theirs; the others have one of the orders everybody can use. */
@Composable
internal fun routeName(pack: FranchisePack, r: FranchiseRoute): String = if (pack.origin == RoadOrigin.APP) r.name else orderName(OrderKind.of(r.id), r.name)

@Composable
internal fun OrderTab(code: String, text: String, shown: Boolean, marked: Boolean = false, auto: Boolean = false, enabled: Boolean = true, onFocus: () -> Unit = {}, onOk: () -> Unit) =
    RoadSpot(code, enabled = enabled, label = text, selected = shown, onFocus = onFocus, onOk = onOk) { on ->
        val ink = if (shown) RoadColors.Ink else if (enabled) RoadColors.Text else RoadColors.Muted
        Row(
            Modifier.height(44.u).focusRing(on, 22f, gap = 2f).background(if (shown) RoadColors.Text else RoadColors.Ink3, CircleShape)
                .border(if (marked) 2.u else 1.u, if (marked || shown) RoadColors.Text else RoadColors.LineStrong, CircleShape).padding(horizontal = 18.u),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.u)
        ) {
            if (auto) androidx.tv.material3.Icon(Icons.Default.Autorenew, null, Modifier.size(18.u), tint = ink)
            BodyText(text, 17, color = ink, bold = true)
        }
    }

/** Every order of a road map to look at; nothing when there is only one. */
@Composable
internal fun OrderTabs(names: List<String>, shown: Int, modifier: Modifier = Modifier, onShow: (Int) -> Unit) {
    if (names.size > 1) Row(modifier.focusGroup(), Arrangement.spacedBy(12.u)) { names.forEachIndexed { i, n -> OrderTab("oo:$i", n, i == shown) { onShow(i) } } }
}
