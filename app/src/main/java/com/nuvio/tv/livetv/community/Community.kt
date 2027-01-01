package com.nuvio.tv.livetv.community

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.SectionScales
import com.nuvio.tv.franchise.RoadCover
import com.nuvio.tv.franchise.RoadLanguage
import com.nuvio.tv.franchise.RoadLogo
import com.nuvio.tv.franchise.ShareStatus
import com.nuvio.tv.franchise.SharedCard
import com.nuvio.tv.franchise.roadCoverWidth
import com.nuvio.tv.livetv.data.CustomChannelDef
import com.nuvio.tv.livetv.studio.ChannelStudio
import com.nuvio.tv.livetv.studio.StudioButton
import com.nuvio.tv.livetv.studio.StudioIcon
import com.nuvio.tv.livetv.studio.StudioList
import com.nuvio.tv.livetv.studio.StudioNotice
import com.nuvio.tv.livetv.studio.StudioRow
import com.nuvio.tv.livetv.studio.downTo
import com.nuvio.tv.livetv.studio.entersOn
import com.nuvio.tv.livetv.ui.LiveFocusRow
import com.nuvio.tv.livetv.ui.LiveLookHost
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.focusedSecondaryTextColor
import com.nuvio.tv.livetv.ui.focusedTextColor
import com.nuvio.tv.livetv.ui.guideSurfaceVariant
import com.nuvio.tv.ui.scale.SectionScaleHost
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

/**
 * Channels and road maps other people made, and your own shared channels, full screen.
 * [onLeave] closes whatever this was opened from too, when something opens elsewhere in the app.
 */
@Composable
fun Community(
    start: CommunityStart,
    onClose: () -> Unit,
    onLeave: () -> Unit = onClose,
    /** The page this was opened from brings it back by itself after something else was opened. */
    resumes: Boolean = false,
    /** Something behind this page would be lost by leaving it. */
    unsaved: () -> Boolean = { false },
    onRoad: ((String) -> Unit)? = null,
    vm: CommunityViewModel = hiltViewModel()
) {
    val settings by vm.settings.collectAsState()
    val signedIn by vm.signedIn.collectAsState()
    val saveFirst = stringResource(R.string.community_save_first)
    var editing by remember { mutableStateOf<CustomChannelDef?>(null) }
    var sharing by remember { mutableStateOf<CustomChannelDef?>(null) }
    var signing by remember { mutableStateOf(false) }
    val s = vm.s
    val close = { vm.end(); onClose() }
    LaunchedEffect(start) { vm.begin(start) }
    LaunchedEffect(signedIn) { if (signedIn) vm.loadMe() }

    fun leave(link: CommunityLink) {
        if (unsaved()) { s.notice = saveFirst; return }
        CommunityLinks.open(link)
        if (!resumes || link is CommunityLink.Watch) { vm.end(); onLeave() }
    }
    val actions = remember(vm, start) {
        CommunityActions(
            road = { id -> onRoad?.invoke(id) ?: leave(CommunityLink.Road(id)) },
            watch = { leave(CommunityLink.Watch(it.id)) },
            edit = { editing = it }, share = { sharing = it }, signIn = { signing = true }
        )
    }

    Dialog(
        onDismissRequest = { if (!vm.back()) close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false)
    ) {
        LiveLookHost(settings) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                SectionScaleHost(SectionScales.LIVE_TV) {
                    if (vm.card != null) Column(Modifier.fillMaxSize().padding(start = 42.dp, end = 42.dp, top = 26.dp, bottom = 18.dp)) { ChannelPage(vm, actions, settings.use24HourClock) }
                    else BrowsePage(vm, actions)
                    s.notice?.let { StudioNotice(it, Modifier.align(Alignment.BottomCenter)) }
                }
            }
            CommunityWindows(vm, actions, settings.use24HourClock)
        }
    }
    if (signing) SignInPage(vm) { signing = false }
    sharing?.let { def -> ShareChannelWindow(def, saved = false, vm = vm) { sharing = null; vm.changed(); vm.s.focusOn("y-${def.id}") } }
    editing?.let { def ->
        ChannelStudio(def, def, hiltViewModel(key = "community"), browse = false) {
            editing = null
            vm.changed()
            vm.s.focused?.let(vm.s::focusOn)
        }
    }

    LaunchedEffect(s, s.want) {
        val wanted = s.want ?: return@LaunchedEffect
        delay(700)
        if (s.want == wanted) {
            val fallback = vm.fallback()
            s.want = if (wanted == fallback) null else fallback
        }
    }
    LaunchedEffect(s, s.notice) { if (s.notice != null) { delay(3_200); s.notice = null } }
}

internal class CommunityActions(
    val road: (String) -> Unit, val watch: (CustomChannelDef) -> Unit, val edit: (CustomChannelDef) -> Unit,
    val share: (CustomChannelDef) -> Unit, val signIn: () -> Unit
)

/** Where the highlight goes when the wanted item is not there. */
internal fun CommunityViewModel.fallback(): String = when {
    window == CommunityWindow.Filters -> "p-go"
    window != null -> "close"
    card != null -> "report"
    start.with != null -> shown.items.firstOrNull()?.let { "c-${it.id}" } ?: "retry"
    looking && searching -> "field"
    tab == CommunityTab.MINE && s.focused?.startsWith("y-") == true -> yours.firstOrNull()?.let { "y-${it.key}" } ?: "tab-$tab"
    else -> "tab-$tab"
}

/** Where Down from the header goes. */
private fun CommunityViewModel.firstItem(): String = when (tab) {
    CommunityTab.CHANNELS -> if (shown.spot.isNotEmpty()) "spot" else shown.items.firstOrNull()?.let { "c-${it.id}" }
    CommunityTab.MAPS -> if (looking) foundFirst() else if (shownMaps.spot.isNotEmpty()) "spot" else shownMaps.items.firstOrNull()?.let { "r-${it.id}" }
    CommunityTab.MINE -> yours.firstOrNull()?.let { "y-${it.key}" }
} ?: "retry"

/** What is under the header while something is looked for: the filters that are on, the first one found, or the way out of nothing. */
internal fun CommunityViewModel.foundFirst(): String? = if (filters.picked.isNotEmpty()) "x-0" else foundCard()
private fun CommunityViewModel.foundCard(): String = shownMaps.items.firstOrNull()?.let { "r-${it.id}" } ?: if (filters.picked.isNotEmpty()) "none-clear" else "field"

// ------------------------------------------------------------------ the first page

private val SIDE = 38.dp
private val HERO = 343.dp
/** The picture runs on behind the first lines under it. */
private val HERO_ART = 371.dp
private val HEADER = 86.dp

@Composable
private fun BrowsePage(vm: CommunityViewModel, actions: CommunityActions) {
    val with = vm.start.with
    var holding by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
    val lists = with != null || vm.tab != CommunityTab.MINE
    // Something else is looked for: from the top again. Coming back to the page isn't.
    val asked = Triple(vm.query, vm.filters, vm.sort)
    var answered by remember { mutableStateOf(asked) }
    LaunchedEffect(asked) { if (answered != asked) { answered = asked; state.scrollToItem(0) } }
    Box(Modifier.fillMaxSize()) {
        when {
            !lists -> Box(Modifier.fillMaxSize().padding(start = SIDE, end = SIDE, top = HEADER)) { YourChannels(vm) }
            with == null && vm.tab == CommunityTab.MAPS -> Listed(vm, vm.shownMaps, 7, state, R.string.community_maps, R.string.community_empty_maps, { "r-${it.id}" }, { MapSpot(vm, it) }, { ChosenButton(R.string.community_see_map, it) }, actions, { holding = it }, vm.search?.takeIf { vm.looking }) { c, w ->
                Column {
                    MapCard(vm, c, w, actions) { holding = it }
                    if (vm.query.isNotBlank()) WhyFound(vm.search?.hit(c.id))
                }
            }
            else -> Listed(vm, vm.shown, 3, state, R.string.community_channels, R.string.community_empty_channels, { "c-${it.id}" }, { ChannelSpot(vm, it) }, { ChosenButton(R.string.community_see_channel, it) }, actions, { holding = it }) { c, _ ->
                ChannelTile(vm, c) { holding = it }
            }
        }
        Header(vm, solid = { !lists || vm.looking || state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0 })
        if (lists) Hints(vm, holding, Modifier.align(Alignment.BottomCenter))
    }
}

/** Over the picture, and black once there is something else behind it. */
@Composable
private fun Header(vm: CommunityViewModel, solid: () -> Boolean) {
    val s = vm.s
    val dark by animateFloatAsState(if (solid()) 1f else .6f, tween(300), label = "header")
    Row(
        Modifier.fillMaxWidth().height(HEADER).drawBehind {
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = dark), .72f to Color.Black.copy(alpha = if (dark > .6f) dark else .4f), 1f to Color.Transparent))
        }.padding(start = SIDE, end = SIDE, top = 23.dp, bottom = 31.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        if (vm.start.with != null) { LiveText(stringResource(R.string.community_with, vm.start.title), size = 21.sp, weight = FontWeight.SemiBold); return@Row }
        if (vm.looking && vm.searching) {
            SearchField(s, vm.query, vm::lookFor, Modifier.weight(1f), { vm.firstItem() }, "filters")
            FindButtons(vm)
            return@Row
        }
        LiveText(stringResource(R.string.community_title), Modifier.padding(end = 7.dp), size = 21.sp, weight = FontWeight.SemiBold)
        val picked = remember { FocusRequester() }
        Row(Modifier.downTo(s) { vm.firstItem() }.entersOn(picked), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            listOf(
                Triple(CommunityTab.CHANNELS, R.string.community_channels, Icons.Default.LiveTv), Triple(CommunityTab.MAPS, R.string.community_maps, Icons.Default.Route),
                Triple(CommunityTab.MINE, R.string.community_mine, Icons.Default.Person)
            ).forEach { (tab, label, icon) ->
                val on = vm.tab == tab
                // They switch on OK, so what is to their right can be reached.
                Pill(s, "tab-$tab", stringResource(label), icon, if (on) Modifier.focusRequester(picked) else Modifier, on = on) { vm.pickTab(tab) }
            }
        }
        Spacer(Modifier.weight(1f))
        if (vm.tab == CommunityTab.MINE) return@Row
        val down = Modifier.downTo(s) { vm.firstItem() }
        if (vm.languages.isNotEmpty()) Pill(s, "lang", vm.only?.let(RoadLanguage::ownName) ?: stringResource(R.string.community_all_languages), Icons.Default.Language, down, box = true) { vm.openWindow(CommunityWindow.Language) }
        val found = vm.tab == CommunityTab.MAPS && vm.search != null
        if (found) {
            Pill(s, "search", stringResource(R.string.community_search), Icons.Default.Search, down, box = true, onClick = vm::openSearch)
            FindButtons(vm)
        }
        // One button for both orders: OK changes to the other one.
        else Pill(s, "sort", stringResource(if (vm.top) R.string.community_popular else R.string.community_newest), Icons.Default.SwapVert, down, box = true) { vm.sortBy(!vm.top) }
        val turn = if (vm.refreshing) rememberInfiniteTransition(label = "refresh").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "turn").value else 0f
        Pill(s, "refresh", stringResource(R.string.community_refresh), Icons.Default.Refresh, down, box = true, bare = true, turn = turn, onClick = vm::refresh)
    }
}

/** The filters, and one button for every order: OK changes to the next one. */
@Composable
private fun FindButtons(vm: CommunityViewModel) {
    val down = Modifier.downTo(vm.s) { vm.firstItem() }
    Pill(vm.s, "filters", stringResource(R.string.community_filters), Icons.Default.Tune, down, box = true, badge = vm.filters.picked.size) { vm.openWindow(CommunityWindow.Filters) }
    Pill(vm.s, "sort", stringResource(vm.sort.label()), Icons.Default.SwapVert, down, box = true, onClick = vm::nextSort)
}

/** The keys that do something with what is highlighted. The Hold OK one fills up while OK is held. */
@Composable
private fun Hints(vm: CommunityViewModel, holding: Boolean, modifier: Modifier) {
    val at = vm.s.focused.orEmpty()
    val id = when {
        at == "spot" -> if (vm.tab == CommunityTab.MAPS) vm.shownMaps.spot.at(vm.spotAt)?.id else vm.shown.spot.at(vm.spotAt)?.id
        at.startsWith("c-") || at.startsWith("r-") -> at.drop(2)
        else -> null
    }
    Row(
        modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, .55f to Color.Black)).padding(start = SIDE, end = SIDE, top = 22.dp, bottom = 11.dp).height(20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        if (at != "retry") KeyHint(stringResource(R.string.community_hint_ok), stringResource(if (at == "refresh") R.string.community_refresh else R.string.community_open))
        if (id != null && vm.canShare && !vm.isMine(id)) {
            val liked = vm.isLiked(id)
            val fill by animateFloatAsState(if (holding) 1f else 0f, tween(if (holding) 480 else 150, easing = LinearEasing), label = "hold")
            KeyHint(stringResource(R.string.community_hint_hold), stringResource(if (liked) R.string.community_unlike else R.string.community_like), { fill }) {
                StudioIcon(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (liked) HeartRed else NuvioTheme.colors.TextPrimary, 14.dp)
            }
        }
    }
}

@Composable
private fun KeyHint(key: String, does: String, fill: () -> Float = { 0f }, icon: @Composable () -> Unit = {}) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    Box(
        Modifier.clip(RoundedCornerShape(5.dp)).background(NuvioTheme.colors.TextPrimary.copy(alpha = .16f))
            .drawBehind { drawRect(Color(0xFFFF2F57), size = Size(size.width * fill(), size.height)) }.padding(horizontal = 7.dp, vertical = 2.dp)
    ) { LiveText(key, size = 11.sp, weight = FontWeight.Bold) }
    icon()
    LiveText(does, color = NuvioTheme.colors.TextSecondary, size = 12.sp)
}

private fun <T> List<T>.at(i: Int): T? = if (isEmpty()) null else this[i.mod(size)]

/** This week's spotlight across the top, and everything else in rows of [columns] under it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun <T : Any> Listed(
    vm: CommunityViewModel, l: Listing<T>, columns: Int, state: LazyListState, title: Int, empty: Int, idOf: (T) -> String, spot: @Composable (T) -> Unit,
    button: @Composable (focused: Boolean) -> Unit, actions: CommunityActions, onHolding: (Boolean) -> Unit,
    /** What was looked for, when these are what it found. */ search: RoadSearch? = null, tile: @Composable (T, Dp) -> Unit
) {
    val s = vm.s
    val spots = l.spot
    if (l.items.isEmpty() && spots.isEmpty() && search == null) {
        if (l.loading) Bones(columns)
        else if (l.failed) Nothing(stringResource(R.string.community_failed), stringResource(R.string.community_failed_line)) { StudioButton(s, "retry", stringResource(R.string.community_retry)) { vm.load() } }
        else Nothing(stringResource(R.string.community_empty), stringResource(if (vm.only != null) R.string.community_lang_none else empty)) {
            if (vm.tab == CommunityTab.CHANNELS && vm.start.with == null) StudioButton(s, "retry", stringResource(R.string.community_go_mine)) { vm.pickTab(CommunityTab.MINE); s.focusOn(vm.yours.firstOrNull()?.let { "y-${it.key}" } ?: "tab-${CommunityTab.MINE}") }
        }
        return
    }
    val rows = remember(l.items, columns) { l.items.chunked(columns) }
    // The spotlight (or the room for the header) and the heading come before the rows.
    fun placeOf(id: String?): Int = if (id == "spot" || id?.startsWith("x-") == true) 0 else rows.indexOfFirst { r -> r.any { idOf(it) == id } }.let { if (it < 0) -1 else it + 2 }
    LaunchedEffect(s.want, l.items, spots) {
        if (s.want == "first") s.focusOn(if (spots.isNotEmpty()) "spot" else idOf(l.items.first()))
        val index = placeOf(s.want)
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index }) state.scrollToItem(index)
    }
    // They take turns, and stand still while the spotlight is highlighted.
    if (spots.size > 1 && s.focused != "spot") LaunchedEffect(vm.tab) { while (true) { delay(7_000); vm.turn(1, spots.size) } }
    val density = LocalDensity.current
    val gap = if (columns > 3) 13.dp else 14.dp
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cell = (maxWidth - SIDE * 2 - gap * (columns - 1)) / columns
        // A highlighted card always sits just under the header, and the spotlight at the very top.
        val still = remember(density) { underHeader(with(density) { (HEADER + 29.dp).toPx() }, with(density) { HERO.toPx() }) }
        CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides still) {
            LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(bottom = 62.dp)) {
                item("spot") {
                    if (spots.isEmpty()) Spacer(Modifier.height(HEADER))
                    else Spotlight(vm, spots, l.items.firstOrNull()?.let(idOf), spot, button, onHolding) { if (it is ChannelCard) vm.openChannel(it) else if (it is SharedCard) actions.road(it.id) }
                }
                item("heading") {
                    if (search != null) Box(Modifier.padding(start = SIDE, end = SIDE, bottom = 13.dp).downTo(s) { vm.foundCard() }) { FoundHeading(vm, search) }
                    else Row(Modifier.padding(start = SIDE, end = SIDE, bottom = 13.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LiveText(stringResource(title), size = 15.sp, weight = FontWeight.SemiBold)
                        if (vm.languages.isNotEmpty()) LiveText(
                            vm.only?.let { stringResource(R.string.community_lang_only, RoadLanguage.ownName(it)) } ?: stringResource(R.string.community_lang_first, RoadLanguage.ownName(RoadLanguage.current)),
                            color = NuvioTheme.colors.TextSecondary, size = 11.sp
                        )
                    }
                }
                itemsIndexed(rows, key = { _, r -> idOf(r.first()) }) { i, row ->
                    if (i == (rows.size - 2).coerceAtLeast(0)) LaunchedEffect(l.items.size) { vm.loadMore() }
                    Row(
                        Modifier.padding(start = SIDE, end = SIDE, bottom = gap).then(if (i > 0) Modifier else Modifier.upTo(s) { if (spots.isNotEmpty()) "spot" else if (search?.filters?.picked?.isNotEmpty() == true) "x-0" else if (search != null) "field" else "tab-${vm.tab}" }),
                        horizontalArrangement = Arrangement.spacedBy(gap)
                    ) { row.forEach { Box(Modifier.width(cell)) { tile(it, cell) } } }
                }
                if (rows.isEmpty()) item("none") {
                    if (search != null) NoneFound(vm, search)
                    else if (l.loading) Row(Modifier.padding(horizontal = SIDE), horizontalArrangement = Arrangement.spacedBy(gap)) { BoneRow(columns, cell) }
                    else LiveText(stringResource(if (vm.only != null) R.string.community_lang_none else empty), Modifier.padding(horizontal = SIDE, vertical = 10.dp), color = NuvioTheme.colors.TextSecondary, size = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun dimming(): Float = rememberInfiniteTransition(label = "loading").animateFloat(.55f, .28f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "dim").value

@Composable
private fun BoneRow(columns: Int, cell: Dp) {
    val dim = dimming()
    repeat(columns) { Box(Modifier.size(cell, if (columns > 3) cell * 1.5f else 170.dp).graphicsLayer { alpha = dim }.clip(RoundedCornerShape(if (columns > 3) 5.dp else 11.dp)).background(Color(0xFF232327))) }
}

@Composable
private fun Bones(columns: Int) = BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = SIDE).padding(top = HERO + 30.dp)) {
    val gap = 13.dp
    val cell = (maxWidth - gap * (columns - 1)) / columns
    Row(horizontalArrangement = Arrangement.spacedBy(gap)) { BoneRow(columns, cell) }
}

@Composable
private fun Nothing(title: String, line: String, button: @Composable () -> Unit) = Column(
    Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
) {
    LiveText(title, size = 18.sp, weight = FontWeight.SemiBold)
    LiveText(line, Modifier.padding(top = 5.dp, bottom = 14.dp).widthIn(max = 450.dp), color = NuvioTheme.colors.TextSecondary, size = 14.sp, maxLines = 3, align = TextAlign.Center)
    button()
}

// ------------------------------------------------------------------ the spotlight

/** One thing at a time, as large as the page. Left and Right go through them. */
@Composable
private fun <T : Any> Spotlight(vm: CommunityViewModel, spots: List<T>, first: String?, spot: @Composable (T) -> Unit, button: @Composable (Boolean) -> Unit, onHolding: (Boolean) -> Unit, open: (T) -> Unit) {
    val s = vm.s
    PictureItem(
        s, "spot", Modifier.fillMaxWidth().height(HERO).downTo(s) { first ?: "spot" }.upTo(s) { if (vm.start.with != null) "spot" else "tab-${vm.tab}" }, null,
        onClick = { spots.at(vm.spotAt)?.let(open) },
        onHold = if (vm.canShare) ({ spots.at(vm.spotAt)?.let { if (it is ChannelCard) vm.like(it.id, false, "spot") else if (it is SharedCard) vm.like(it.id, true, "spot") } }) else null,
        onHolding = onHolding, onSide = if (spots.size > 1) ({ by -> vm.turn(by, spots.size) }) else null
    ) { focused ->
        Crossfade(vm.spotAt.mod(spots.size), Modifier.fillMaxSize(), tween(450), label = "spotlight") { at -> spots.at(at)?.let { spot(it) } }
        Box(Modifier.align(Alignment.BottomStart).padding(start = SIDE, bottom = 18.dp)) { button(focused) }
        if (spots.size > 1) Row(Modifier.align(Alignment.BottomEnd).padding(end = SIDE, bottom = 30.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            spots.indices.forEach { i ->
                val on = i == vm.spotAt.mod(spots.size)
                Box(Modifier.size(if (on) 18.dp else 6.dp, 6.dp).clip(CircleShape).background(Color.White.copy(alpha = if (on) 1f else .4f)))
            }
        }
    }
}

/** What OK does on the spotlight. The highlight shows here, as the whole picture is one item. */
@Composable
private fun ChosenButton(label: Int, focused: Boolean) = Box(
    Modifier.height(30.dp).pillRing(focused, ringColor()).background(if (focused) Color.White else PillFill, CircleShape).padding(horizontal = 14.dp), contentAlignment = Alignment.Center
) { LiveText(stringResource(label), color = if (focused) Color.Black else Color.White, size = 13.sp, weight = FontWeight.SemiBold) }

@Composable
private fun Spot(vm: CommunityViewModel, id: String, name: String, logo: String?, by: String, likes: Int, adds: Int, what: String, lang: String?, art: String?) {
    val place = remember { HeartPlace() }
    Box(Modifier.fillMaxSize().onGloballyPositioned { place.card = it }) {
        if (art != null) coil3.compose.AsyncImage(
            art, null, Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(HERO_ART), contentScale = ContentScale.Crop, alignment = androidx.compose.ui.BiasAlignment(0f, -.56f)
        )
        Box(
            Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(HERO_ART + 1.dp).drawBehind {
                drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = .86f), .38f to Color.Black.copy(alpha = .5f), .66f to Color.Transparent))
                drawRect(Brush.verticalGradient(.6f to Color.Transparent, .97f to Color.Black, 1f to Color.Black))
            }
        )
        Column(Modifier.align(Alignment.BottomStart).padding(start = SIDE, bottom = 61.dp).width(450.dp)) {
            LiveText(stringResource(R.string.community_spot_this_week), Modifier.padding(bottom = 8.dp), color = Color.White, size = 12.sp, weight = FontWeight.SemiBold)
            if (logo != null) {
                var there by remember(logo) { mutableStateOf(true) }
                if (there) coil3.compose.AsyncImage(logo, null, Modifier.padding(bottom = 10.dp).widthIn(max = 280.dp).height(60.dp), contentScale = ContentScale.Fit, alignment = Alignment.BottomStart, onError = { there = false })
            }
            LiveText(name, Modifier.padding(bottom = 7.dp), color = Color.White, size = 30.sp, weight = FontWeight.Bold, maxLines = 2, lineHeight = 32.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                LiveText(by, color = Color.White, size = 12.5.sp, weight = FontWeight.SemiBold)
                Counts(likes, adds, vm.isLiked(id), Color.White, place, 12.5.sp)
                LiveText(what, color = Color.White, size = 12.5.sp, weight = FontWeight.Medium)
                if (lang != null && lang != RoadLanguage.current) LiveText(RoadLanguage.ownName(lang), color = Color.White, size = 12.5.sp, weight = FontWeight.Medium)
            }
        }
        HeartBeat(vm, "spot", place)
    }
}

@Composable
private fun byLine(vm: CommunityViewModel, id: String, by: String): String =
    if (vm.isMine(id)) stringResource(R.string.community_by_you) else stringResource(R.string.community_by, by)

@Composable
private fun ChannelSpot(vm: CommunityViewModel, card: ChannelCard) {
    val c = remember(card, vm.names) { vm.names.of(card) }
    Spot(vm, c.id, c.name, null, byLine(vm, c.id, c.by), c.likes, c.adds, makeupWords(c.shows, c.movies), c.lang, c.pics.firstOrNull()?.let { artOf(it.first, "background") })
}

@Composable
private fun MapSpot(vm: CommunityViewModel, c: SharedCard) = Spot(
    vm, c.id, vm.nameOf(c), RoadLogo.url(c.logo), byLine(vm, c.id, c.by), c.likes, c.adds, pluralStringResource(R.plurals.community_titles, c.count, c.count), c.lang,
    c.logo?.takeIf(ChannelPack::isImdb)?.let { artOf(it, "background") }
)

// ------------------------------------------------------------------ cards

@Composable
private fun ChannelTile(vm: CommunityViewModel, card: ChannelCard, onHolding: (Boolean) -> Unit) {
    val c = remember(card, vm.names) { vm.names.of(card) }
    val place = remember { HeartPlace() }
    val shape = RoundedCornerShape(11.dp)
    PictureItem(
        vm.s, "c-${c.id}", Modifier.fillMaxWidth(), shape, onClick = { vm.openChannel(card) }, onHold = if (vm.canShare) ({ vm.like(c.id, false, c.id) }) else null, onHolding = onHolding
    ) { focused ->
        Box(Modifier.fillMaxWidth().background(Color(0xFF151517)).onGloballyPositioned { place.card = it }) {
            Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 10.dp)) {
                FourPictures(c.pics, Modifier.fillMaxWidth())
                LiveText(c.name, Modifier.padding(top = 7.dp), color = Color.White, size = 14.sp, weight = FontWeight.SemiBold, marquee = focused)
                LiveText(makeupWords(c.shows, c.movies), Modifier.padding(top = 1.dp), color = CardSoft, size = 11.sp)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val by = if (vm.copyOf(c.id) != null && !vm.isMine(c.id)) stringResource(R.string.community_by_added, c.by) else byLine(vm, c.id, c.by)
                    LiveText(by, Modifier.weight(1f), color = CardText, size = 11.sp, weight = FontWeight.Medium)
                    Counts(c.likes, c.adds, vm.isLiked(c.id), CardText, place, 11.sp)
                }
            }
            LanguageTag(c.lang, RoundedCornerShape(bottomStart = 6.dp), Modifier.align(Alignment.TopEnd))
            HeartBeat(vm, c.id, place)
        }
    }
}

private val CardSoft = Color(0xFFA9ADB3)
private val CardText = Color(0xFFDFE1E4)

/** Only on what isn't in the viewer's own language. */
@Composable
private fun LanguageTag(lang: String?, shape: RoundedCornerShape, modifier: Modifier) {
    if (lang == null || lang == RoadLanguage.current) return
    Box(modifier.background(Color.Black.copy(alpha = .76f), shape).padding(horizontal = 6.dp, vertical = 2.dp)) { LiveText(RoadLanguage.ownName(lang), color = Color.White, size = 9.sp, weight = FontWeight.SemiBold) }
}

/** The same poster as under Pick a road. */
@Composable
private fun MapCard(vm: CommunityViewModel, c: SharedCard, width: Dp, actions: CommunityActions, onHolding: (Boolean) -> Unit) {
    val place = remember { HeartPlace() }
    val foreign = c.lang != null && c.lang != RoadLanguage.current
    val liked = vm.isLiked(c.id)
    PictureItem(
        vm.s, "r-${c.id}", Modifier.size(width, width * 1.5f), RoundedCornerShape(5.dp), onClick = { actions.road(c.id) },
        onHold = if (vm.canShare) ({ vm.like(c.id, true, c.id) }) else null, onHolding = onHolding, grows = true
    ) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { place.card = it }) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density * (width / roadCoverWidth), 1f)) {
                RoadCover(
                    remember(c, vm.names) { vm.nameOf(c) }, c.accent, vm.emblem(c.emblem), countWords(c.likes, c.adds), RoadLogo.url(c.logo)?.takeIf { RoadLogo.has(c.logo!!) }, by = byLine(vm, c.id, c.by),
                    packId = RoadLogo.packId(c.logo), made = true, lower = foreign,
                    counts = { Counts(c.likes, c.adds, liked, CardText, place, 12.sp) }
                )
            }
            LanguageTag(c.lang, RoundedCornerShape(bottomStart = 5.dp), Modifier.align(Alignment.TopEnd))
            HeartBeat(vm, c.id, place)
        }
    }
}

@Composable
internal fun ChannelCardFace(c: ChannelCard, sub: String, use24h: Boolean, focused: Boolean, counts: @Composable () -> Unit = {}) = Column(Modifier.fillMaxWidth().padding(8.dp)) {
    FourPictures(c.pics, Modifier.fillMaxWidth())
    LiveText(c.name, Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp), color = focusedTextColor(focused), size = 17.sp, weight = FontWeight.SemiBold, marquee = focused)
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LiveText(sub, Modifier.weight(1f), color = focusedSecondaryTextColor(focused), size = 12.sp)
        counts()
    }
    LiveText(mainWords(c, use24h), Modifier.padding(start = 2.dp, end = 2.dp, top = 4.dp), color = focusedTextColor(focused), size = 12.sp, marquee = focused)
}

// ------------------------------------------------------------------ your channels

@Composable
private fun YourChannels(vm: CommunityViewModel) {
    val s = vm.s
    val yours = vm.yours
    if (yours.isEmpty()) { Nothing(stringResource(R.string.community_mine_empty), stringResource(R.string.community_mine_empty_line)) {}; return }
    StudioList(s, yours.map { "y-${it.key}" }, Modifier.fillMaxSize()) {
        items(yours, key = { it.key }) { o ->
            val pack = remember(o.def) { o.def?.let { ChannelPack.of(it).first } }
            val counts = o.own?.takeIf { it.live }?.let { countWords(it.likes, it.adds) }
            val movies = o.def?.entries.orEmpty().filter { it.parentType == "movie" }.distinctBy { it.parentId }.size
            val sub = listOfNotNull(
                if (o.own?.status == ShareStatus.DENIED) stringResource(R.string.community_denied_line, o.own.reason.orEmpty()) else null,
                if (o.def == null) stringResource(R.string.community_not_here) else makeupWords(o.def.titleKeys.size - movies, movies),
                counts, if (o.own?.spot == true) stringResource(R.string.community_spot_this_week) else null
            ).let { if (o.own?.status == ShareStatus.DENIED) it.take(1) else it }.joinToString(", ")
            StudioRow(
                s, "y-${o.key}", o.name, sub, value = if (vm.canShare) stateWords(o, vm) else null, opens = true,
                lead = { pack?.titles?.firstOrNull().let { t -> if (t != null) ChannelPicture(t.imdb, t.title, Modifier.size(28.dp, 42.dp), corner = 4.dp, named = false) else Box(Modifier.size(28.dp, 42.dp).clip(RoundedCornerShape(4.dp)).background(guideSurfaceVariant())) } }
            ) { vm.openWindow(CommunityWindow.Own(o.key)) }
        }
    }
}

@Composable
private fun stateWords(o: OwnChannel, vm: CommunityViewModel): String = stringResource(
    when {
        o.unknown -> if (vm.signedIn.collectAsState().value) R.string.community_unknown else R.string.community_unknown_signin
        else -> when (o.own?.status) {
            null -> R.string.community_not_shared
            ShareStatus.LIVE -> R.string.community_shared
            ShareStatus.WAITING -> R.string.community_waiting
            ShareStatus.DENIED -> R.string.community_denied
        }
    }
)

// ------------------------------------------------------------------ the ways in

/** "Browse Community channels" under the quick add card of a title, when any shared channel has it. */
@Composable
fun CommunityWithLine(imdb: String?, movie: Boolean, onOpen: () -> Unit, vm: CommunityViewModel = hiltViewModel()) {
    if (!ChannelPack.isImdb(imdb)) return
    val found by produceState<Pair<Int, Boolean>?>(null, imdb) { value = vm.countWith(imdb!!) }
    val (n, more) = found?.takeIf { it.first > 0 } ?: return
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(com.nuvio.tv.livetv.ui.GuideGlassEdge))
        Spacer(Modifier.height(6.dp))
        LiveFocusRow(Modifier.fillMaxWidth(), onClick = onOpen) { focused ->
            LiveText(stringResource(R.string.community_browse_channels), Modifier.weight(1f), color = focusedTextColor(focused), size = 16.sp)
            LiveText(pluralStringResource(if (movie) R.plurals.community_with_movie else R.plurals.community_with_show, n, numberText(n) + if (more) "+" else ""), color = focusedSecondaryTextColor(focused), size = 13.sp)
            StudioIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, focusedSecondaryTextColor(focused))
        }
    }
}
