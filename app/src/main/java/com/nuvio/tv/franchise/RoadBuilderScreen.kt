package com.nuvio.tv.franchise

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R

/** Posters to a row, each [CARD_W] wide. */
private const val ACROSS = 7

/** Road maps: yours, the community's and the app's, and the builder to make them with. */
@Composable
fun RoadBuilderScreen(
    onLeave: () -> Unit,
    onManage: () -> Unit,
    onOpenFranchise: (String) -> Unit,
    onSignIn: () -> Unit,
    onOpenTitle: (FranchiseStop) -> Unit,
    onContinue: (FranchiseStop) -> Unit,
    viewModel: RoadBuilderViewModel = hiltViewModel()
) {
    val vm = viewModel
    BackHandler { if (!vm.back()) onLeave() }
    LaunchedEffect(Unit) { com.nuvio.tv.livetv.community.CommunityLinks.takeRoad()?.let(vm::openAlone) }
    // It gives way to a road map opened from it, and is back once that one is left.
    if (vm.browsing && (vm.screen == RoadScreen.Hub || vm.screen == RoadScreen.Start)) com.nuvio.tv.livetv.community.Community(
        com.nuvio.tv.livetv.community.CommunityStart(maps = true), onClose = { vm.browsing = false; vm.focusOn("comm") }, resumes = true, onRoad = vm::openShared
    )
    LifecycleResumeEffect(Unit) { vm.resumed(); onPauseOrDispose { } }
    val signedIn by vm.signedIn.collectAsStateWithLifecycle(false)
    LaunchedEffect(signedIn) { vm.resumed() }

    (vm.screen as? RoadScreen.Preview)?.let { p ->
        FranchisePreview(p.pack, vm.repository, onOpenTitle, onContinue)
        return
    }
    val spots = remember { RoadSpots { code -> vm.focused = code } }
    RoadStage {
        val state by vm.repository.state.collectAsStateWithLifecycle()
        val mine by vm.mine.collectAsStateWithLifecycle()
        val added by vm.added.collectAsStateWithLifecycle()
        val s = state ?: return@RoadStage
        val my = mine ?: return@RoadStage
        val kept = added ?: return@RoadStage
        val root = remember { FocusRequester() }
        LaunchedEffect(Unit) { if (vm.want == null) vm.focusOn(vm.focused ?: "") }
        LaunchedEffect(vm.want) {
            val code = vm.want ?: return@LaunchedEffect
            var tries = 0
            while (spots.current != code && tries++ < 30) {
                withFrameNanos { }
                if (code.isNotEmpty()) runCatching { spots.of(code).requestFocus() }
            }
            // It isn't there anymore: anywhere on the page is better than nowhere.
            if (spots.current == null) runCatching { root.requestFocus() }
            vm.focusDone(code)
        }
        CompositionLocalProvider(LocalRoadSpots provides spots) {
            Box(Modifier.fillMaxSize().focusRequester(root).focusGroup()) {
                CompositionLocalProvider(LocalRoadReach provides (vm.card == null)) {
                    when (val at = vm.screen) {
                        RoadScreen.Hub -> Hub(vm, s, my, kept, onManage, onOpenFranchise)
                        RoadScreen.All -> AllShared(vm)
                        RoadScreen.Start -> Start(vm, s)
                        is RoadScreen.Mine -> vm.mineBy(at.id, my)?.let { MinePage(vm, it) } ?: LaunchedEffect(Unit) { vm.back() }
                        is RoadScreen.Shared -> SharedPage(vm, kept.any { it.id == at.id }, at.id)
                        RoadScreen.Builder -> RoadBuilder(vm)
                        is RoadScreen.Preview -> Unit
                    }
                }
                vm.card?.let { c -> vm.mineBy(c.mapId, my)?.let { ShareQuestion(vm, c, it, onSignIn) } }
                vm.toast?.let {
                    Box(
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 40.u).background(RoadColors.Text, RoundedCornerShape(6.u)).padding(horizontal = 22.u, vertical = 14.u)
                            .semantics { liveRegion = LiveRegionMode.Polite }
                    ) { BodyText(it, 18, color = RoadColors.Ink, bold = true) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ the first page

@Composable
private fun Header(eyebrow: String, title: String, side: Int = 58, buttons: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(start = side.u, end = side.u, bottom = if (side == 0) 4.u else 26.u), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(16.u)
) {
    Column(Modifier.weight(1f)) {
        DisplayText(eyebrow, 18, color = RoadColors.Muted, spacing = .18f)
        Spacer(Modifier.height(6.u))
        DisplayText(title, 64, line = 1f)
    }
    buttons()
}

/** A page of posters, [ACROSS] to a row, that opens on the one last highlighted. [codes] is every item's key, in order. */
@Composable
private fun PosterPage(vm: RoadBuilderViewModel, codes: List<String>, content: LazyGridScope.() -> Unit) = RoadScroll(110) {
    LazyVerticalGrid(
        GridCells.Fixed(ACROSS), Modifier.fillMaxSize(), rememberLazyGridState(remember { codes.indexOf(vm.want).coerceAtLeast(0) }),
        PaddingValues(start = 58.u, end = 58.u, top = 46.u, bottom = 60.u), verticalArrangement = Arrangement.spacedBy(22.u), horizontalArrangement = Arrangement.spacedBy(20.u), content = content
    )
}

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) = item(key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun Heading(title: String, sub: String? = null, top: Int = 14) = Column(Modifier.padding(top = top.u)) {
    BodyText(title, 21, color = RoadColors.Text, bold = true)
    if (sub != null) BodyText(sub, 16)
}

@Composable
private fun Hub(vm: RoadBuilderViewModel, s: FranchiseState, my: List<RoadMap>, kept: List<AddedRoad>, onManage: () -> Unit, onOpenFranchise: (String) -> Unit) {
    val covers = remember(s) { s.own.associate { it.id to s.cover(it) } }
    val theirs = remember(covers, kept) { kept.mapNotNull { x -> covers[AddedRoad.packId(x.id)]?.let { x to it } } }
    val top = vm.top
    // One row of them, its last place kept for "See all".
    val some = remember(top.cards, kept) { top.cards.filter { c -> kept.none { it.id == c.id } }.take(ACROSS - 1) }
    val app = remember(s) { s.packs.filter { it.origin == RoadOrigin.APP }.map(s::cover) }
    val yours = my.isNotEmpty() || theirs.isNotEmpty()
    val codes = listOf("head") + (if (yours) listOf("h:yours") + my.map { "m:${it.id}" } + theirs.map { "c:${it.first.id}" } else emptyList()) +
        (if (some.isNotEmpty()) listOf("h:community") + some.map { "c:${it.id}" } else emptyList()) + "all" + "h:app" + app.map { "p:${it.pack.id}" }
    PosterPage(vm, codes) {
        wide("head") {
            Header(stringResource(R.string.franchise_row_title), stringResource(R.string.road_hub_title), 0) {
                RoadPress("manage", stringResource(R.string.road_hub_manage)) { onManage() }
                RoadPress("comm", stringResource(R.string.road_browse_community)) { vm.browsing = true }
                RoadPress("build", stringResource(R.string.road_build), fill = RoadRed) { vm.openStart() }
            }
        }
        if (yours) {
            wide("h:yours") { Heading(stringResource(R.string.road_yours), top = 0) }
            items(my, key = { "m:${it.id}" }) { x ->
                val c = covers[x.id]
                RoadCard(
                    "m:${x.id}", x.name, x.accent, vm.repository.emblem(x.emblem), c?.let { progressLine(it) } ?: titlesText(x.stops.size), RoadLogo.url(RoadLogo.ofRoad(x)), c?.share ?: 0f,
                    tag = x.share?.let { tagOf(it.status) }, packId = RoadLogo.packId(RoadLogo.ofRoad(x)), made = true
                ) { vm.openMine(x.id) }
            }
            items(theirs, key = { "c:${it.first.id}" }) { (x, c) ->
                RoadCard("c:${x.id}", c.pack.name, c.pack.accent, vm.repository.emblem(c.pack.emblem), progressLine(c), RoadLogo.url(RoadLogo.ofRoad(c.pack)), c.share, stringResource(R.string.road_by, x.by), packId = RoadLogo.packId(RoadLogo.ofRoad(c.pack)), made = true) { vm.openShared(x.id) }
            }
        }
        if (some.isNotEmpty()) {
            wide("h:community") { Heading(stringResource(R.string.road_community), stringResource(R.string.road_community_sub), if (yours) 14 else 0) }
            items(some, key = { "c:${it.id}" }) { SharedPoster(vm, it) }
            item("all") {
                val label = stringResource(R.string.road_see_all)
                RoadSpot("all", label = label, onOk = { vm.openAll() }) { on ->
                    Box(Modifier.size(CARD_W.u, CARD_H.u).focusRing(on, 6f).background(RoadColors.Ink2, RoundedCornerShape(6.u)).border(2.u, RoadColors.LineStrong, RoundedCornerShape(6.u)), contentAlignment = Alignment.Center) {
                        DisplayText(label, 24, spacing = .04f)
                    }
                }
            }
        } else wide("all") {
            Column(Modifier.padding(top = if (yours) 14.u else 0.u)) {
                BodyText(stringResource(R.string.road_community), 21, color = RoadColors.Text, bold = true)
                BodyText(stringResource(if (top.loading) R.string.road_loading else if (top.failed) R.string.road_community_failed else if (top.cards.isEmpty()) R.string.road_community_empty else R.string.road_community_sub), 16)
                if (top.failed || top.cards.isNotEmpty()) Spacer(Modifier.height(14.u))
                if (top.failed) RoadPress("retry", stringResource(R.string.road_retry)) { vm.loadCommunity(true) }
                else if (top.cards.isNotEmpty()) RoadPress("all", stringResource(R.string.road_see_all)) { vm.openAll() }
            }
        }
        wide("h:app") { Heading(stringResource(R.string.road_all_franchises)) }
        items(app, key = { "p:${it.pack.id}" }) { c ->
            RoadCard("p:${c.pack.id}", c.pack.name, c.pack.accent, vm.repository.emblem(c.pack.emblem), progressLine(c), vm.repository.logo(c.pack.id), c.share, packId = c.pack.id) { onOpenFranchise(c.pack.id) }
        }
    }
}

internal val RoadRed = Color(0xFFE62429)

@Composable
private fun tagOf(s: ShareStatus): Pair<String, Color> = when (s) {
    ShareStatus.WAITING -> stringResource(R.string.road_tag_waiting) to RoadWait
    ShareStatus.LIVE -> stringResource(R.string.road_tag_shared) to RoadColors.Doom
    ShareStatus.DENIED -> stringResource(R.string.road_tag_denied) to RoadBad
}

@Composable
private fun SharedPoster(vm: RoadBuilderViewModel, c: SharedCard) =
    RoadCard("c:${c.id}", c.name, c.accent, vm.repository.emblem(c.emblem), stringResource(R.string.road_n_added, c.adds), RoadLogo.url(c.logo)?.takeIf { RoadLogo.has(c.logo!!) }, by = stringResource(R.string.road_by, c.by), packId = RoadLogo.packId(c.logo), made = true) { vm.openShared(c.id) }

@Composable
private fun AllShared(vm: RoadBuilderViewModel) = RoadScroll(110) {
    val c = if (vm.topSort) vm.top else vm.newest
    Column(Modifier.fillMaxSize().padding(top = 46.u)) {
        Header(stringResource(R.string.franchise_row_title), stringResource(R.string.road_community)) {
            RoadPress("sort:new", stringResource(R.string.road_newest), pressed = !vm.topSort) { vm.sortBy(false) }
            RoadPress("sort:top", stringResource(R.string.road_most_added), pressed = vm.topSort) { vm.sortBy(true) }
        }
        if (c.cards.isEmpty()) Column(Modifier.padding(horizontal = 58.u)) {
            BodyText(stringResource(if (c.loading) R.string.road_loading else if (c.failed) R.string.road_community_failed else R.string.road_community_empty), 18)
            Spacer(Modifier.height(16.u))
            if (c.failed) RoadPress("retry", stringResource(R.string.road_retry)) { vm.loadCommunity(vm.topSort) }
        } else LazyVerticalGrid(
            GridCells.Fixed(ACROSS), Modifier.fillMaxSize(), rememberLazyGridState(remember { c.cards.indexOfFirst { "c:${it.id}" == vm.want }.coerceAtLeast(0) / ACROSS * ACROSS }),
            PaddingValues(start = 58.u, end = 58.u, top = 14.u, bottom = 60.u), verticalArrangement = Arrangement.spacedBy(22.u), horizontalArrangement = Arrangement.spacedBy(20.u)
        ) {
            items(c.cards, key = { it.id }) { x ->
                if (x.id == c.cards[(c.cards.size - ACROSS * 2).coerceAtLeast(0)].id) LaunchedEffect(c.cards.size) { vm.loadMore() }
                SharedPoster(vm, x)
            }
        }
    }
}

@Composable
private fun Start(vm: RoadBuilderViewModel, s: FranchiseState) {
    val packs = remember(s.packs) { s.packs.filter { it.origin == RoadOrigin.APP } }
    PosterPage(vm, listOf("head", "empty", "h:copy") + packs.map { "copy:${it.id}" }) {
        wide("head") { Header(stringResource(R.string.road_build), stringResource(R.string.road_start_title), 0) }
        wide("empty") {
            Row(horizontalArrangement = Arrangement.spacedBy(16.u)) {
                RoadPress("empty", stringResource(R.string.road_start_empty), fill = RoadRed) { vm.startEmpty() }
                RoadPress("comm", stringResource(R.string.road_browse_community)) { vm.browsing = true }
            }
        }
        wide("h:copy") { Heading(stringResource(R.string.road_start_copy)) }
        items(packs, key = { "copy:${it.id}" }) { p ->
            val name = stringResource(R.string.road_copy_name, p.shortName)
            val route = s.route(p)
            RoadCard("copy:${p.id}", p.name, p.accent, vm.repository.emblem(p.emblem), titlesText(p.nodesOf(route).size), vm.repository.logo(p.id), packId = p.id) { vm.copyOf(p, route, name) }
        }
    }
}

// ------------------------------------------------------------------ one road map

@Composable
private fun MinePage(vm: RoadBuilderViewModel, m: RoadMap) {
    val share = m.share
    val state = when (share?.status) {
        null -> null
        ShareStatus.WAITING -> stringResource(if (share.live) R.string.road_state_waiting_live else R.string.road_state_waiting)
        ShareStatus.LIVE -> stringResource(R.string.road_state_live, share.adds)
        ShareStatus.DENIED -> stringResource(if (share.live) R.string.road_state_denied_live else R.string.road_state_denied, share.reason.orEmpty())
    }
    OnePage(vm, m.name, m.accent, m.emblem, m.items, listOf(stringResource(R.string.road_by_you), titlesText(m.stops.size)), state) {
        when (vm.ask) {
            RoadAsk.DELETE -> {
                BodyText(stringResource(R.string.road_delete_ask, m.name), 20, color = RoadColors.Text, bold = true, maxLines = 2)
                if (share != null) BodyText(stringResource(R.string.road_delete_shared), 17, maxLines = 3)
                RoadOption("ask-back", stringResource(R.string.road_cancel)) { vm.back() }
                RoadOption("del", stringResource(R.string.road_delete), bad = true) { vm.delete(m) }
            }
            RoadAsk.STOP -> {
                BodyText(stringResource(R.string.road_stop_ask), 20, color = RoadColors.Text, bold = true)
                BodyText(stringResource(R.string.road_stop_line), 17, maxLines = 3)
                RoadOption("ask-back", stringResource(R.string.road_cancel)) { vm.back() }
                RoadOption("unshare", stringResource(R.string.road_stop_sharing), bad = true) { vm.stopSharing(m) }
            }
            else -> {
                RoadOption("road", stringResource(R.string.road_open)) { m.pack()?.let(vm::openRoad) }
                RoadOption("edit", stringResource(R.string.road_edit)) { vm.edit(m) }
                if (vm.canShare) {
                    if (share == null || share.status == ShareStatus.DENIED) RoadOption("ask-share", stringResource(R.string.road_share)) { vm.openShare(m.id) }
                    if (share != null) RoadOption("ask-stop", stringResource(R.string.road_stop_sharing)) { vm.askFor(RoadAsk.STOP) }
                }
                RoadOption("ask-delete", stringResource(R.string.road_delete), bad = true) { vm.askFor(RoadAsk.DELETE) }
            }
        }
    }
}

@Composable
private fun SharedPage(vm: RoadBuilderViewModel, has: Boolean, id: String) {
    val r = vm.road?.takeIf { it.card.id == id }
    if (r == null) {
        Column(Modifier.fillMaxSize().padding(58.u), verticalArrangement = Arrangement.spacedBy(16.u, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
            BodyText(stringResource(if (vm.roadFailed) R.string.road_community_failed else R.string.road_loading), 20)
            if (vm.roadFailed) {
                RoadPress("retry", stringResource(R.string.road_retry)) { vm.loadShared(id) }
                LaunchedEffect(Unit) { vm.focusOn("retry") }
            }
        }
        return
    }
    val map = remember(r) { RoadMap.of(r.pack, r.pack.id, r.pack.name) }
    OnePage(
        vm, map.name, map.accent, map.emblem, map.items,
        listOf(stringResource(R.string.road_by, r.card.by), titlesText(map.stops.size), stringResource(R.string.road_n_added, r.card.adds)), null
    ) {
        if (vm.ask == RoadAsk.REPORT) {
            BodyText(stringResource(R.string.road_report_ask), 20, color = RoadColors.Text, bold = true)
            listOf(R.string.road_report_0, R.string.road_report_1, R.string.road_report_2).forEachIndexed { i, t -> RoadOption("report:$i", stringResource(t)) { vm.report(i) } }
            RoadOption("ask-back", stringResource(R.string.road_cancel)) { vm.back() }
        } else {
            if (!has) RoadOption("add", stringResource(R.string.road_add)) { vm.addShared() }
            RoadOption("road", stringResource(if (has) R.string.road_open else R.string.road_see_whole)) { vm.openRoad(r.pack) }
            RoadOption("own", stringResource(R.string.road_own_version)) { vm.copyOf(r.pack, r.pack.routes.first(), "") }
            if (has) RoadOption("unadd", stringResource(R.string.road_unadd)) { vm.removeShared() }
            if (vm.canReport) RoadOption("ask-report", stringResource(R.string.road_report)) { vm.askFor(RoadAsk.REPORT) }
        }
    }
}

@Composable
private fun OnePage(
    vm: RoadBuilderViewModel, name: String, accent: Int, emblem: String, items: List<RoadItem>, facts: List<String>, state: String?, options: @Composable ColumnScope.() -> Unit
) = Box(Modifier.fillMaxSize()) {
    val first = remember(items) { items.firstNotNullOfOrNull { it as? RoadItem.Stop }?.node() }
    if (first != null) RoadImage(artOf(first, "background"), Modifier.fillMaxSize().graphicsLayer { alpha = .5f }, fallback = { vm.repository.images(first)?.backdropUrl })
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(.2f to RoadColors.Ink, .6f to RoadColors.Ink.copy(alpha = .75f), 1f to RoadColors.Ink.copy(alpha = .55f))))
    Column(Modifier.offset(58.u, 0.u).width(560.u).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
        GlyphBox(vm.repository.emblem(emblem), Color(accent), 84, 58f)
        Spacer(Modifier.height(18.u))
        DisplayText(name, if (name.length > 18) 56 else 72, line = .98f, maxLines = 3)
        Spacer(Modifier.height(10.u))
        BodyText(facts.joinToString(" · "), 19, maxLines = 2)
        if (state != null) BodyText(state, 17, Modifier.padding(top = 12.u), color = RoadColors.Text, maxLines = 4)
        Spacer(Modifier.height(24.u))
        Column(Modifier.width(420.u), verticalArrangement = Arrangement.spacedBy(10.u), content = options)
    }
    RoadScroll(110) {
        val rows = remember(items) { var n = 0; items.map { it to if (it is RoadItem.Stop) ++n else 0 } }
        LazyColumn(Modifier.offset(700.u, 0.u).width(700.u).fillMaxHeight(), contentPadding = PaddingValues(horizontal = 18.u, vertical = 60.u), verticalArrangement = Arrangement.spacedBy(8.u)) {
            itemsIndexed(rows) { _, (x, n) ->
                when (x) {
                    is RoadItem.Chapter -> DisplayText(x.title, 26, Modifier.padding(top = 16.u, bottom = 4.u))
                    is RoadItem.Stop -> RoadSpot("x:$n", label = x.title) { on -> StopRow(vm, x, n, on, RoadColors.Ink2.copy(alpha = .85f)) }
                }
            }
        }
    }
}

@Composable
internal fun StopRow(vm: RoadBuilderViewModel, x: RoadItem.Stop, n: Int, on: Boolean, fill: Color, line: Color = RoadColors.Line, hint: String? = null) {
    val shape = RoundedCornerShape(8.u)
    Row(
        Modifier.fillMaxWidth().height(84.u).focusRing(on, 8f, gap = 2f).background(fill, shape).border(1.u, line, shape).padding(start = 14.u, end = 20.u),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.u)
    ) {
        DisplayText("$n", 22, Modifier.width(34.u), color = RoadColors.Muted, align = TextAlign.Center)
        StopPoster(x, vm.repository, Modifier.size(45.u, 67.u).clip(RoundedCornerShape(4.u)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.u)) {
            DisplayText(x.title, 25, spacing = .02f)
            BodyText(metaOf(x), 16)
        }
        if (hint != null) BodyText(hint, 16, color = RoadColors.Text)
    }
}

// ------------------------------------------------------------------ sharing

@Composable
private fun ShareQuestion(vm: RoadBuilderViewModel, c: ShareCard, m: RoadMap, onSignIn: () -> Unit) = Box(Modifier.fillMaxSize().background(Color(0xD9020506)), contentAlignment = Alignment.Center) {
    val shape = RoundedCornerShape(16.u)
    val spots = LocalRoadSpots.current
    val maker by vm.maker.collectAsStateWithLifecycle()
    val again = m.share != null && m.share.status != ShareStatus.DENIED
    Row(Modifier.width(820.u).background(RoadColors.Ink2, shape).border(1.u, RoadColors.LineStrong, shape).padding(34.u), horizontalArrangement = Arrangement.spacedBy(34.u), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(COVER_W.u, COVER_H.u).clip(RoundedCornerShape(6.u))) { RoadCover(m.name, m.accent, vm.repository.emblem(m.emblem), titlesText(m.stops.size), RoadLogo.url(RoadLogo.ofRoad(m)), packId = RoadLogo.packId(RoadLogo.ofRoad(m)), made = true) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.u)) {
            @Composable fun Say(title: Int, line: Int) {
                DisplayText(stringResource(title), 44, line = 1f, maxLines = 3)
                BodyText(stringResource(line), 18, color = RoadColors.Soft, maxLines = 5)
            }
            when (c.view) {
                ShareView.SIGN_IN -> {
                    Say(R.string.road_signin_title, R.string.road_signin_line)
                    Row(Modifier.padding(top = 6.u), Arrangement.spacedBy(16.u)) {
                        RoadPress("sh:signin", stringResource(R.string.road_signin), fill = RoadRed, onOk = onSignIn)
                        RoadPress("sh:no", stringResource(R.string.road_not_now)) { vm.closeShare() }
                    }
                }
                ShareView.NAME -> {
                    Say(R.string.road_maker_title, R.string.road_maker_line)
                    var name by remember { mutableStateOf(maker) }
                    RoadField("me", name, stringResource(R.string.road_anonymous), { name = it.replace('\n', ' ').take(RoadShareJson.MAX_BY); vm.setMaker(name) }, onDone = { vm.back() })
                    RoadOption("sh:back", stringResource(R.string.road_done)) { vm.back() }
                }
                ShareView.SENT -> {
                    Say(R.string.road_sent, R.string.road_sent_line)
                    RoadPress("sh:no", stringResource(R.string.road_done), fill = RoadRed) { vm.closeShare() }
                }
                ShareView.ASK, ShareView.SENDING -> {
                    val busy = c.view == ShareView.SENDING
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.u)) {
                        Tick(15f, RoadColors.Doom, 2.6f)
                        BodyText(stringResource(R.string.road_saved_here), 17, color = RoadColors.Doom, bold = true)
                    }
                    if (again) Say(R.string.road_update_ask, R.string.road_update_line) else Say(R.string.road_share_ask, R.string.road_share_line)
                    c.error?.let { BodyText(it, 17, color = RoadBad, maxLines = 3) }
                    RoadOption("sh:name", stringResource(R.string.road_shown_as), maker.ifBlank { stringResource(R.string.road_anonymous) }, modifier = Modifier.focusProperties { down = spots.of("sh:yes") }) { if (!busy) vm.openMakerName() }
                    Row(Modifier.padding(top = 6.u), Arrangement.spacedBy(16.u)) {
                        RoadPress("sh:yes", stringResource(if (busy) R.string.road_sending else if (again) R.string.road_update_yes else R.string.road_share_yes), fill = RoadRed) { if (!busy) vm.send() }
                        RoadPress("sh:no", stringResource(R.string.road_not_now)) { vm.closeShare() }
                    }
                }
            }
        }
    }
}
