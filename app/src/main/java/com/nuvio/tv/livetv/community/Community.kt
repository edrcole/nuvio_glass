package com.nuvio.tv.livetv.community

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.SectionScales
import com.nuvio.tv.franchise.Emblem
import com.nuvio.tv.franchise.ShareStatus
import com.nuvio.tv.franchise.SharedCard
import com.nuvio.tv.livetv.data.CustomChannelDef
import com.nuvio.tv.livetv.studio.ChannelStudio
import com.nuvio.tv.livetv.studio.StudioButton
import com.nuvio.tv.livetv.studio.StudioHint
import com.nuvio.tv.livetv.studio.StudioIcon
import com.nuvio.tv.livetv.studio.StudioItem
import com.nuvio.tv.livetv.studio.StudioList
import com.nuvio.tv.livetv.studio.StudioNotice
import com.nuvio.tv.livetv.studio.StudioRow
import com.nuvio.tv.livetv.studio.downTo
import com.nuvio.tv.livetv.studio.entersOn
import com.nuvio.tv.livetv.ui.LiveFocusRow
import com.nuvio.tv.livetv.ui.LiveLookHost
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.ThemeGlow
import com.nuvio.tv.livetv.ui.focusedSecondaryTextColor
import com.nuvio.tv.livetv.ui.focusedTextColor
import com.nuvio.tv.livetv.ui.guideBackdrop
import com.nuvio.tv.livetv.ui.guideSurface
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
            Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).guideBackdrop(settings.guideBackdrop)) {
                ThemeGlow(settings.guideBackdrop, Modifier.fillMaxWidth().height(260.dp))
                SectionScaleHost(SectionScales.LIVE_TV) {
                    Column(Modifier.fillMaxSize().padding(start = 42.dp, end = 42.dp, top = 26.dp, bottom = 18.dp)) {
                        if (vm.card != null) ChannelPage(vm, actions, settings.use24HourClock) else BrowsePage(vm, actions, settings.use24HourClock)
                    }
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
    window != null -> "close"
    card != null -> "report"
    start.with != null -> shown.items.firstOrNull()?.let { "c-${it.id}" } ?: "retry"
    tab == CommunityTab.MINE && s.focused?.startsWith("y-") == true -> yours.firstOrNull()?.let { "y-${it.key}" } ?: "tab-$tab"
    else -> "tab-$tab"
}

/** Where Down from the header goes. */
private fun CommunityViewModel.firstItem(): String = when (tab) {
    CommunityTab.CHANNELS -> if (shown.spot.isNotEmpty()) "spot" else shown.items.firstOrNull()?.let { "c-${it.id}" }
    CommunityTab.MAPS -> if (shownMaps.spot.isNotEmpty()) "spot" else shownMaps.items.firstOrNull()?.let { "r-${it.id}" }
    CommunityTab.MINE -> yours.firstOrNull()?.let { "y-${it.key}" }
} ?: "retry"

// ------------------------------------------------------------------ the first page

@Composable
private fun ColumnScope.BrowsePage(vm: CommunityViewModel, actions: CommunityActions, use24h: Boolean) {
    val s = vm.s
    val with = vm.start.with
    var holding by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).height(42.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (with != null) LiveText(stringResource(R.string.community_with, vm.start.title), size = 22.sp, weight = FontWeight.SemiBold)
        else {
            LiveText(stringResource(R.string.community_title), size = 22.sp, weight = FontWeight.SemiBold)
            Tabs(vm)
            Spacer(Modifier.weight(1f))
            val listed = if (vm.tab == CommunityTab.MAPS) vm.shownMaps.items.isNotEmpty() else vm.shown.items.isNotEmpty()
            if (vm.tab != CommunityTab.MINE && listed) {
                val picked = remember { FocusRequester() }
                Row(
                    Modifier.clip(RoundedCornerShape(17.dp)).background(guideSurface()).padding(2.dp).downTo(s) { vm.firstItem() }.entersOn(picked),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf(true to R.string.community_popular, false to R.string.community_newest).forEach { (top, label) ->
                        val on = vm.top == top
                        StudioButton(
                            s, "sort-$top", stringResource(label), if (on) Modifier.focusRequester(picked) else Modifier, idle = if (on) guideSurfaceVariant() else Color.Transparent,
                            idleText = if (on) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary, edge = on
                        ) { vm.sortBy(top) }
                    }
                }
                val label = stringResource(R.string.community_refresh)
                StudioItem(s, "refresh", Modifier.size(36.dp).downTo(s) { vm.firstItem() }.semantics { contentDescription = label }, idle = guideSurfaceVariant(), edge = true, onClick = vm::refresh) { _, text ->
                    val turn = if (vm.refreshing) rememberInfiniteTransition(label = "refresh").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "turn").value else 0f
                    Box(Modifier.graphicsLayer { rotationZ = turn }) { StudioIcon(Icons.Default.Refresh, text, 17.dp) }
                }
            }
        }
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        when {
            with == null && vm.tab == CommunityTab.MINE -> YourChannels(vm)
            with == null && vm.tab == CommunityTab.MAPS -> Listed(vm, vm.shownMaps, 7, R.string.community_empty_maps, { "r-${it.id}" }, { MapSpot(vm, it) }, actions, onHolding = { holding = it }) { MapCard(vm, it, actions) { h -> holding = h } }
            else -> Listed(vm, vm.shown, 3, R.string.community_empty_channels, { "c-${it.id}" }, { ChannelSpot(vm, it) }, actions, onHolding = { holding = it }) { ChannelTile(vm, it, use24h) { h -> holding = h } }
        }
    }
    if (with != null || vm.tab != CommunityTab.MINE) Hints(vm, holding)
}

@Composable
private fun Tabs(vm: CommunityViewModel) {
    val s = vm.s
    val picked = remember { FocusRequester() }
    Row(Modifier.downTo(s) { vm.firstItem() }.entersOn(picked), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(
            Triple(CommunityTab.CHANNELS, R.string.community_channels, Icons.Default.LiveTv), Triple(CommunityTab.MAPS, R.string.community_maps, Icons.Default.Route),
            Triple(CommunityTab.MINE, R.string.community_mine, Icons.Default.Person)
        ).forEach { (tab, label, icon) ->
            val on = vm.tab == tab
            // They switch on OK, so what is to their right can be reached.
            StudioItem(
                s, "tab-$tab", if (on) Modifier.focusRequester(picked) else Modifier, idle = if (on) guideSurfaceVariant() else Color.Transparent,
                idleText = if (on) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary, edge = on, onClick = { vm.pickTab(tab) }
            ) { _, text -> IconLabel(icon, stringResource(label), text) }
        }
    }
}

@Composable
private fun IconLabel(icon: ImageVector, label: String, color: Color) = Row(
    Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
) {
    StudioIcon(icon, color, 16.dp)
    LiveText(label, color = color, size = 14.sp, weight = FontWeight.SemiBold)
}

/** The keys that do something with what is highlighted. The Hold OK one fills up while OK is held. */
@Composable
private fun Hints(vm: CommunityViewModel, holding: Boolean) {
    val at = vm.s.focused.orEmpty()
    val id = when {
        at == "spot" -> if (vm.tab == CommunityTab.MAPS) vm.shownMaps.spot.at(vm.spotAt)?.id else vm.shown.spot.at(vm.spotAt)?.id
        at.startsWith("c-") || at.startsWith("r-") -> at.drop(2)
        else -> null
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).height(22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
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

/** A list with this week's spotlight above it, or why there is none. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun <T : Any> Listed(
    vm: CommunityViewModel, l: Listing<T>, columns: Int, empty: Int, idOf: (T) -> String, spot: @Composable (T) -> Unit, actions: CommunityActions, onHolding: (Boolean) -> Unit,
    tile: @Composable (T) -> Unit
) {
    val s = vm.s
    if (l.items.isEmpty()) {
        if (l.loading) Bones(columns)
        else if (l.failed) Nothing(stringResource(R.string.community_failed), stringResource(R.string.community_failed_line)) { StudioButton(s, "retry", stringResource(R.string.community_retry)) { vm.load() } }
        else Nothing(stringResource(R.string.community_empty), stringResource(empty)) {
            if (vm.tab == CommunityTab.CHANNELS && vm.start.with == null) StudioButton(s, "retry", stringResource(R.string.community_go_mine)) { vm.pickTab(CommunityTab.MINE); s.focusOn(vm.yours.firstOrNull()?.let { "y-${it.key}" } ?: "tab-${CommunityTab.MINE}") }
        }
        return
    }
    val spots = l.spot
    val ids = remember(l.items, spots) { (if (spots.isEmpty()) emptyList() else listOf("spot")) + l.items.map(idOf) }
    LaunchedEffect(s.want, ids) { if (s.want == "first") s.focusOn(ids.first()) }
    val state = rememberLazyGridState((ids.indexOf(s.want)).coerceAtLeast(0))
    LaunchedEffect(s.want, ids) {
        val index = ids.indexOf(s.want)
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index }) state.scrollToItem(index)
    }
    // They take turns, and stand still while the spotlight is highlighted.
    if (spots.size > 1 && s.focused != "spot") LaunchedEffect(vm.tab) { while (true) { delay(7_000); vm.turn(1, spots.size) } }
    val gap = if (columns > 3) 9.dp else 11.dp
    // The highlighted card is brought clear of the faded edges.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val clear = remember(density) { clearOfEdges(with(density) { 16.dp.toPx() }, with(density) { 48.dp.toPx() }) }
    CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides clear) { LazyVerticalGrid(
        GridCells.Fixed(columns), Modifier.fillMaxSize().softEdges({ state.canScrollBackward }, { state.canScrollForward }), state, PaddingValues(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        if (spots.isNotEmpty()) item("spot", span = { GridItemSpan(maxLineSpan) }) {
            PictureItem(
                // It is as wide as the list, so Down would land in the middle.
                s, "spot", Modifier.fillMaxWidth().height(163.dp).downTo(s) { idOf(l.items.first()) }, RoundedCornerShape(14.dp),
                onClick = { spots.at(vm.spotAt)?.let { if (it is ChannelCard) vm.openChannel(it) else if (it is SharedCard) actions.road(it.id) } },
                onHold = if (vm.canShare) ({ spots.at(vm.spotAt)?.let { if (it is ChannelCard) vm.like(it.id, false, "spot") else if (it is SharedCard) vm.like(it.id, true, "spot") } }) else null,
                onHolding = onHolding, onSide = if (spots.size > 1) ({ by -> vm.turn(by, spots.size) }) else null
            ) {
                Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0D)))
                Crossfade(vm.spotAt.mod(spots.size), Modifier.fillMaxSize(), tween(450), label = "spotlight") { at -> spots.at(at)?.let { spot(it) } }
                if (spots.size > 1) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    spots.indices.forEach { i ->
                        val on = i == vm.spotAt.mod(spots.size)
                        Box(Modifier.size(if (on) 17.dp else 6.dp, 6.dp).clip(CircleShape).background(Color.White.copy(alpha = if (on) 1f else .38f)))
                    }
                }
            }
        }
        itemsIndexed(l.items, key = { _, it -> idOf(it) }) { i, it ->
            if (i == l.items.size - columns * 2 || i == 0 && l.items.size <= columns * 2) LaunchedEffect(l.items.size) { vm.loadMore() }
            tile(it)
        }
    } }
}

@Composable
private fun Bones(columns: Int) {
    val dim by rememberInfiniteTransition(label = "loading").animateFloat(.55f, .28f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "dim")
    val color = guideSurfaceVariant()
    Column(Modifier.fillMaxSize().graphicsLayer { alpha = dim }, verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Box(Modifier.fillMaxWidth().height(163.dp).clip(RoundedCornerShape(14.dp)).background(color))
        Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) { repeat(columns) { Box(Modifier.weight(1f).height(177.dp).clip(RoundedCornerShape(13.dp)).background(color)) } }
    }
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

@Composable
private fun Spot(vm: CommunityViewModel, id: String, name: String, by: String, likes: Int, adds: Int, why: Int?, line: String, art: String?, side: @Composable RowScope.() -> Unit) {
    val place = remember { HeartPlace() }
    Box(Modifier.fillMaxSize().onGloballyPositioned { place.card = it }) {
        if (art != null) coil3.compose.AsyncImage(art, null, Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(.66f), contentScale = ContentScale.Crop, alignment = androidx.compose.ui.BiasAlignment(0f, -.6f))
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0xFF0B0B0D), .34f to Color(0xFF0B0B0D), .62f to Color(0xB80B0B0D), 1f to Color(0x990B0B0D))))
        Row(Modifier.fillMaxSize().padding(horizontal = 22.dp).padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LiveText(name, color = Color.White, size = 26.sp, weight = FontWeight.Bold, maxLines = 2, lineHeight = 28.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    LiveText(by, color = Color.White, size = 14.sp, weight = FontWeight.SemiBold)
                    Counts(likes, adds, vm.isLiked(id), Color.White, place, 14.sp)
                }
                val reason = when (why) { 0 -> R.string.community_spot_new; 1 -> R.string.community_spot_find; else -> R.string.community_spot_top }
                LiveText(stringResource(reason) + " " + line, color = Color(0xFFD4D4D9), size = 13.sp)
            }
            side()
        }
        HeartBeat(vm, "spot", place)
    }
}

@Composable
private fun byLine(vm: CommunityViewModel, id: String, by: String): String =
    if (vm.isMine(id)) stringResource(R.string.community_by_you) else stringResource(R.string.community_by, by)

@Composable
private fun ChannelSpot(vm: CommunityViewModel, c: ChannelCard) =
    Spot(vm, c.id, c.name, byLine(vm, c.id, c.by), c.likes, c.adds, c.why, makeupWords(c.shows, c.movies), c.pics.firstOrNull()?.let { artOf(it.first, "background") }) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { c.pics.forEach { (id, name) -> ChannelPicture(id, name, Modifier.size(82.dp, 123.dp)) } }
    }

@Composable
private fun MapSpot(vm: CommunityViewModel, c: SharedCard) =
    Spot(vm, c.id, c.name, byLine(vm, c.id, c.by), c.likes, c.adds, c.why, pluralStringResource(R.plurals.community_titles, c.count, c.count), c.logo?.takeIf(ChannelPack::isImdb)?.let { artOf(it, "background") }) {
        Box(Modifier.width(150.dp), contentAlignment = Alignment.Center) { Emblem(vm.emblem(c.emblem), 150f, androidx.compose.ui.graphics.SolidColor(Color(c.accent))) }
    }

// ------------------------------------------------------------------ cards

@Composable
private fun ChannelTile(vm: CommunityViewModel, c: ChannelCard, use24h: Boolean, onHolding: (Boolean) -> Unit) {
    val place = remember { HeartPlace() }
    val open = { vm.openChannel(c) }
    StudioItem(
        vm.s, "c-${c.id}", Modifier.fillMaxWidth().holdsToLike(open, if (vm.canShare) ({ vm.like(c.id, false, c.id) }) else null, onHolding), idle = guideSurface(), shape = RoundedCornerShape(13.dp), onClick = open
    ) { focused, _ ->
        Box(Modifier.fillMaxWidth().onGloballyPositioned { place.card = it }) {
            val by = if (vm.copyOf(c.id) != null && !vm.isMine(c.id)) stringResource(R.string.community_by_added, c.by) else byLine(vm, c.id, c.by)
            ChannelCardFace(c, by, use24h, focused) { Counts(c.likes, c.adds, vm.isLiked(c.id), focusedSecondaryTextColor(focused), place, plainHeart = focused && com.nuvio.tv.livetv.ui.LocalLiveSolidHighlight.current) }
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

/** A road map in its own color, as on its own page. */
@Composable
private fun MapCard(vm: CommunityViewModel, c: SharedCard, actions: CommunityActions, onHolding: (Boolean) -> Unit) {
    val place = remember { HeartPlace() }
    val accent = Color(c.accent)
    val ink = Color(0xFF0C0C0E)
    PictureItem(
        vm.s, "r-${c.id}", Modifier.fillMaxWidth().height(169.dp), RoundedCornerShape(10.dp), onClick = { actions.road(c.id) },
        onHold = if (vm.canShare) ({ vm.like(c.id, true, c.id) }) else null, onHolding = onHolding
    ) { focused ->
        Box(
            Modifier.fillMaxSize().onGloballyPositioned { place.card = it }.drawBehind {
                drawRect(Brush.radialGradient(listOf(lerp(ink, accent, if (focused) .62f else .46f), lerp(ink, accent, if (focused) .24f else .15f)), Offset(size.width / 2, size.height * .18f), size.height * .8f))
            }
        ) {
            Column(Modifier.fillMaxSize().padding(start = 6.dp, end = 6.dp, top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Emblem(vm.emblem(c.emblem), 63f, androidx.compose.ui.graphics.SolidColor(lerp(Color.White, accent, .3f)))
                Box(Modifier.fillMaxWidth().height(36.dp).padding(top = 2.dp), contentAlignment = Alignment.Center) {
                    LiveText(c.name, color = Color.White, size = 13.sp, weight = FontWeight.SemiBold, maxLines = 2, align = TextAlign.Center, lineHeight = 15.sp)
                }
                LiveText(byLine(vm, c.id, c.by), Modifier.padding(top = 2.dp, bottom = 3.dp), color = Color.White.copy(alpha = .86f), size = 11.sp)
                Counts(c.likes, c.adds, vm.isLiked(c.id), Color.White.copy(alpha = .86f), place, 11.sp)
            }
            Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 5.dp).height(14.dp)) {
                val (w, h) = size.width / 188f to size.height / 40f
                val road = Path().apply { moveTo(0f, 22 * h); cubicTo(30 * w, 14 * h, 48 * w, 30 * h, 78 * w, 26 * h); cubicTo(108 * w, 22 * h, 112 * w, 10 * h, 134 * w, 13 * h); cubicTo(156 * w, 16 * h, 166 * w, 36 * h, 188 * w, 30 * h) }
                drawPath(road, accent.copy(alpha = .75f), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.5.dp.toPx(), 3.dp.toPx()))))
            }
            HeartBeat(vm, c.id, place)
        }
    }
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
