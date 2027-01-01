package com.nuvio.tv.franchise

import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import kotlinx.coroutines.launch
import java.text.NumberFormat

private val sideEase = CubicBezierEasing(.16f, 1f, .3f, 1f)

/** The builder: the road's lines on the left, and what can be done with the highlighted one on the right. */
@Composable
internal fun RoadBuilder(vm: RoadBuilderViewModel) {
    val d = vm.draft
    val accent = Color(d.accent)
    val wide = vm.side == RoadSide.ADD || vm.side == RoadSide.LOOK || vm.side == RoadSide.ICONS || vm.side == RoadSide.LOGOS || vm.side == RoadSide.CAST || vm.side == RoadSide.PICKS
    val out by animateFloatAsState(if (wide) 1f else 0f, tween(380, easing = sideEase), label = "side")
    val spots = LocalRoadSpots.current
    val okDown = remember { booleanArrayOf(false) }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
        val down = e.type == KeyEventType.KeyDown
        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
        val at = spots.current.orEmpty()
        when {
            vm.held != null -> when {
                e.key == Key.DirectionUp -> { if (down) vm.moveHeld(-1); true }
                e.key == Key.DirectionDown -> { if (down) vm.moveHeld(1); true }
                // Only a press that starts here puts it down, not the end of the one that picked it up.
                ok -> { if (down) okDown[0] = true else if (okDown[0]) { okDown[0] = false; vm.putDown() }; true }
                e.key == Key.DirectionLeft || e.key == Key.DirectionRight -> true
                else -> false
            }
            !vm.inSide && at.startsWith("i:") && e.key == Key.DirectionRight -> { if (down) vm.enterSide(); true }
            vm.inSide && vm.side == RoadSide.NONE && e.key == Key.DirectionLeft -> { if (down) vm.back(); true }
            else -> false
        }
    }) {
        CompositionLocalProvider(LocalRoadReach provides (LocalRoadReach.current && !vm.inSide)) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - .75f * out; translationX = -120.u.toPx() * out }) {
                Head(vm, d, accent)
                Lines(vm, d, accent)
            }
        }
        val left = 930f - 600f * out
        Box(Modifier.offset(left.u, 0.u).width((PAGE_W - left).u).fillMaxHeight().background(RoadColors.Ink2)) {
            Box(Modifier.width(1.u).fillMaxHeight().background(RoadColors.Line))
            CompositionLocalProvider(LocalRoadReach provides (LocalRoadReach.current && vm.inSide)) {
                // As wide as it will be from the first frame. Growing along with the slide, its pictures
                // would load for boxes a few pixels wide and stay blurry.
                val inside = PAGE_W - if (wide) 330f else 930f
                Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(inside.u).fillMaxHeight().padding(start = 34.u, end = 58.u, top = if (wide) 46.u else 142.u)) {
                    when (vm.side) {
                        RoadSide.ADD -> AddTitles(vm, d, accent)
                        RoadSide.LOOK -> Look(vm, d, accent)
                        RoadSide.ICONS -> MoreIcons(vm, d, accent)
                        RoadSide.LOGOS -> Logos(vm, d, accent)
                        RoadSide.CAST -> Cast(vm, d, accent)
                        RoadSide.CHAPTER_NAME -> ChapterName(vm)
                        RoadSide.SEASONS -> Seasons(vm, accent)
                        RoadSide.SPLIT -> Split(vm, accent)
                        RoadSide.SETUP -> PickOrder(vm, "su", listOf(OrderKind.RELEASE, OrderKind.STORY, OrderKind.OWN), R.string.road_order_pick, R.string.road_order_pick_line) { vm.setup(it) }
                        RoadSide.ORDERS -> PickOrder(vm, "no", vm.ordersLeft, R.string.road_order_add, R.string.road_order_add_line) { vm.addOrder(it) }
                        RoadSide.PICKS -> Picks(vm, accent)
                        RoadSide.ORDER_NAME -> {
                            Column {
                                Title(stringResource(R.string.road_order_name), stringResource(R.string.road_order_name_line))
                                RoadField("on", vm.order.name, stringResource(R.string.road_order_name), vm::renameOrder, typeNow = true, onBack = { vm.back() }, onDone = { vm.orderNameDone() })
                            }
                        }
                        RoadSide.ORDER_REMOVE -> Column {
                            Title(stringResource(R.string.road_order_remove_ask, orderName(vm.order.kind, vm.order.name)), stringResource(R.string.road_order_remove_ask_line))
                            RoadOption("og:no", stringResource(R.string.road_cancel)) { vm.back() }
                            Spacer(Modifier.height(10.u))
                            RoadOption("og:del", stringResource(R.string.road_order_remove), bad = true) { vm.removeOrder() }
                        }
                        RoadSide.NONE -> About(vm, d)
                    }
                }
            }
        }
        CompositionLocalProvider(LocalRoadReach provides (LocalRoadReach.current && !vm.inSide)) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - out }) { HeadTools(vm, d) }
        }
    }
}

@Composable
private fun Head(vm: RoadBuilderViewModel, d: RoadMap, accent: Color) = Row(
    Modifier.offset(58.u, 34.u).width(838.u).height(84.u), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.u)
) {
    GlyphBox(vm.repository.emblem(d.emblem), accent, 76, 52f)
    Column(Modifier.weight(1f)) {
        DisplayText(d.name.ifBlank { stringResource(R.string.road_no_name) }, 46, color = if (d.name.isBlank()) RoadColors.Muted else RoadColors.Text, line = 1f)
        BodyText(titlesText(d.stops.size) + " · " + pluralStringResource(R.plurals.road_chapters, d.chapters, d.chapters), 17)
    }
}

/** Drawn over the side panel, which fills this corner; gone while the panel is wide. */
@Composable
private fun HeadTools(vm: RoadBuilderViewModel, d: RoadMap) = Row(
    Modifier.offset(930.u, 34.u).width(452.u).height(84.u), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.u, Alignment.End)
) {
    val any = d.size > 0
    Tool("t:pv", R.string.road_preview, vm, any) { vm.preview() }
    Tool("t:save", if (vm.saving) R.string.road_saving else R.string.road_save, vm, any, RoadRed) { vm.save() }
}

@Composable
private fun Tool(code: String, text: Int, vm: RoadBuilderViewModel, enabled: Boolean = true, fill: Color? = null, onOk: () -> Unit) {
    val label = stringResource(text)
    RoadSpot(code, enabled = enabled, label = label, onFocus = { vm.onRow(code) }, onOk = onOk) { RoadButton(label, it, fill = fill, enabled = enabled) }
}

@Composable
private fun Lines(vm: RoadBuilderViewModel, d: RoadMap, accent: Color) {
    val list = rememberLazyListState(remember { d.items.indexOfFirst { RoadBuilderViewModel.code(it.uid) == vm.want }.let { if (it < 2) 0 else it } })
    val spots = LocalRoadSpots.current
    val margin = with(LocalDensity.current) { 110.u.toPx() }
    // A line that is about to be highlighted, or is being moved, comes into view first.
    val target = vm.held?.let { h -> d.items.indexOfFirst { it.uid == h } } ?: vm.want?.let { w -> d.items.indexOfFirst { RoadBuilderViewModel.code(it.uid) == w } } ?: -1
    LaunchedEffect(target) {
        if (target < 0) return@LaunchedEffect
        val info = list.layoutInfo
        val at = info.visibleItemsInfo.firstOrNull { it.key == d.items.getOrNull(target)?.uid }
        if (at == null || at.index != target + 1) {
            if (info.visibleItemsInfo.none { it.index == target + 1 }) list.scrollToItem(target + 1, -(info.viewportSize.height / 2))
            else info.visibleItemsInfo.first { it.index == target + 1 }.let { v -> list.animateScrollBy(offBy(v.offset, v.size, info.viewportEndOffset, margin)) }
        } else list.animateScrollBy(offBy(at.offset, at.size, info.viewportEndOffset, margin))
    }
    RoadScroll(110) {
        LazyColumn(Modifier.offset(42.u, 134.u).width(858.u).height((PAGE_H - 134f).u), list, PaddingValues(start = 16.u, end = 16.u, top = 12.u, bottom = 90.u), verticalArrangement = Arrangement.spacedBy(8.u)) {
            item("tools") {
                // Long names, and all four of them, may not fit side by side.
                Row(Modifier.fillMaxWidth().padding(bottom = 10.u).horizontalScroll(rememberScrollState(), enabled = false).padding(4.u).focusGroup(), Arrangement.spacedBy(12.u)) {
                    if (vm.side != RoadSide.SETUP) {
                        d.orders.forEachIndexed { i, o ->
                            val code = RoadBuilderViewModel.ORDER + i
                            OrderTab(code, orderName(o.kind, o.name), i == d.open, vm.inSide && vm.row == code, o.auto, onFocus = { vm.onRow(code) }) { vm.openOrder(i) }
                        }
                        if (vm.ordersLeft.isNotEmpty()) OrderTab(RoadBuilderViewModel.NEW_ORDER, "+ " + stringResource(R.string.road_order_add), false, enabled = d.size > 0, onFocus = { vm.onRow(RoadBuilderViewModel.NEW_ORDER) }) { vm.openOrders() }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 12.u), Arrangement.spacedBy(14.u)) {
                    Tool(RoadBuilderViewModel.ADD, R.string.road_add_titles, vm) { vm.openAdd() }
                    Tool("t:look", R.string.road_look, vm) { vm.openLook() }
                    Tool(RoadBuilderViewModel.CAST, R.string.road_cast, vm, vm.hasCast) { vm.openCast() }
                    Tool("t:sort", if (vm.order.kind == OrderKind.STORY) R.string.road_sort_story else R.string.road_sort, vm, d.stops.size > 1 && !vm.order.auto) { vm.sort() }
                }
            }
            if (d.items.isEmpty()) item("empty") {
                val shape = RoundedCornerShape(10.u)
                Column(Modifier.fillMaxWidth().border(2.u, RoadColors.LineStrong, shape).padding(horizontal = 40.u, vertical = 70.u), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.u)) {
                    DisplayText(stringResource(R.string.road_empty), 34)
                    BodyText(stringResource(R.string.road_empty_line), 18)
                }
            }
            val numbers = run { var stop = 0; var chapter = 0; d.items.map { if (it is RoadItem.Stop) ++stop else ++chapter } }
            itemsIndexed(d.items, key = { _, x -> x.uid }) { i, x ->
                val code = RoadBuilderViewModel.code(x.uid)
                val held = vm.held == x.uid
                val marked = vm.inSide && vm.row == code
                val fill = if (held) lerp(RoadColors.Ink2, accent, .22f) else if (marked) RoadColors.Ink3 else RoadColors.Ink2
                val line = if (held || marked) accent else RoadColors.Line
                val label = if (x is RoadItem.Stop) x.title else (x as RoadItem.Chapter).title.ifEmpty { stringResource(R.string.road_no_name) }
                RoadSpot(code, Modifier.animateItem().then(if (i == 0) Modifier.focusProperties { up = spots.of(RoadBuilderViewModel.ADD) } else Modifier), label = label, onFocus = { vm.onRow(code) }, onOk = { vm.enterSide() }) { on ->
                    if (x is RoadItem.Stop) StopRow(vm, x, numbers[i], on, if (on && !held) RoadColors.Ink3 else fill, line, if (held) stringResource(R.string.road_hold_hint) else if (x.uid in vm.lost) stringResource(R.string.road_order_lost) else null)
                    else {
                        val shape = RoundedCornerShape(8.u)
                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.u).height(72.u).focusRing(on, 8f, gap = 2f).background(if (held) fill else if (on || marked) RoadColors.Ink3 else Color.Transparent, shape)
                                .border(1.u, if (held || marked) accent else Color.Transparent, shape).padding(horizontal = 20.u),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                DisplayText(stringResource(R.string.road_chapter_n, numbers[i]), 16, color = lerp(accent, Color.White, .25f), spacing = .2f)
                                DisplayText(label, 29, color = if ((x as RoadItem.Chapter).title.isEmpty()) RoadColors.Muted else RoadColors.Text)
                            }
                            if (held) BodyText(stringResource(R.string.road_hold_hint), 16, color = RoadColors.Text)
                        }
                    }
                }
            }
        }
    }
}

private fun offBy(offset: Int, size: Int, end: Int, margin: Float): Float =
    if (offset < margin) offset - margin else if (offset + size > end - margin) offset + size - end + margin else 0f

// ------------------------------------------------------------------ the right side

@Composable
private fun Title(title: String, line: String? = null, warn: Boolean = false) {
    DisplayText(title, 38, line = 1f, maxLines = 3)
    if (line != null) BodyText(line, 17, Modifier.padding(top = 8.u), color = if (warn) RoadWait else RoadColors.Muted, maxLines = 6)
    Spacer(Modifier.height(18.u))
}

@Composable
private fun About(vm: RoadBuilderViewModel, d: RoadMap) = Column(Modifier.fillMaxSize()) {
    vm.held?.let { uid ->
        val x = d.items.firstOrNull { it.uid == uid }
        Title(stringResource(R.string.road_moving), (x as? RoadItem.Stop)?.title ?: (x as? RoadItem.Chapter)?.title)
        listOf(R.string.road_moving_updown, R.string.road_moving_ok, R.string.road_moving_back).forEach { BodyText(stringResource(it), 18, Modifier.padding(bottom = 12.u), color = RoadColors.Soft) }
        return@Column
    }
    val synced by vm.repository.synced.collectAsStateWithLifecycle()
    when (val x = vm.item) {
        null -> when (vm.row) {
            "t:look" -> {
                Title(stringResource(R.string.road_look), stringResource(R.string.road_help_look))
                Box(Modifier.size(COVER_W.u, COVER_H.u).clip(RoundedCornerShape(6.u))) { DraftCover(vm, d) }
            }
            RoadBuilderViewModel.CAST -> Title(stringResource(R.string.franchise_introducing), stringResource(R.string.road_help_cast))
            "t:sort" -> if (vm.order.kind == OrderKind.STORY) Title(stringResource(R.string.road_sort_story), stringResource(R.string.road_help_sort_story)) else Title(stringResource(R.string.road_sort), stringResource(R.string.road_help_sort))
            RoadBuilderViewModel.NEW_ORDER -> Title(stringResource(R.string.road_order_add), stringResource(R.string.road_order_add_help))
            "t:pv" -> Title(stringResource(R.string.road_preview), stringResource(R.string.road_help_preview))
            "t:save" -> Title(stringResource(R.string.road_save), stringResource(if (synced) R.string.road_help_save_account else if (vm.canShare) R.string.road_help_save else R.string.road_help_save_only))
            else -> vm.orderRow?.let { AboutOrder(vm, d, it) } ?: Title(stringResource(R.string.road_add_titles), stringResource(R.string.road_help_add))
        }
        is RoadItem.Chapter -> {
            Title(x.title.ifEmpty { stringResource(R.string.road_chapter) }, stringResource(R.string.road_help_chapter))
            Column(verticalArrangement = Arrangement.spacedBy(10.u)) {
                RoadOption("o:rename", stringResource(R.string.road_rename)) { vm.openChapterName() }
                RoadOption("o:move", stringResource(R.string.road_move)) { vm.pickUp() }
                RoadOption("o:rm", stringResource(R.string.road_remove_chapter), stringResource(R.string.road_titles_stay), bad = true) { vm.remove() }
            }
        }
        is RoadItem.Stop -> {
            Row(horizontalArrangement = Arrangement.spacedBy(18.u)) {
                Column(Modifier.weight(1f)) {
                    DisplayText(x.title, if (x.title.length > 24) 30 else 38, line = 1f, maxLines = 4)
                    BodyText(metaOf(x), 17, Modifier.padding(top = 8.u), maxLines = 2)
                }
                StopPoster(x, vm.repository, Modifier.size(92.u, 138.u).clip(RoundedCornerShape(6.u)))
            }
            Spacer(Modifier.height(18.u))
            val all = vm.seasons.orEmpty()
            val season = RoadEdit.oneSeason(x, all)
            Column(verticalArrangement = Arrangement.spacedBy(10.u)) {
                if (vm.order.kind != OrderKind.RELEASE) RoadOption("o:move", stringResource(R.string.road_move)) { vm.pickUp() }
                if (all.size > 1 && x.episodeFrom == null) RoadOption("o:seasons", stringResource(R.string.road_seasons), when {
                    x.seasons.isEmpty() -> stringResource(R.string.road_all)
                    0 in x.seasons -> listOf(x.seasons.filter { it > 0 }.ranges(), stringResource(R.string.episodes_specials)).filter { it.isNotEmpty() }.joinToString(" + ")
                    else -> x.seasons.ranges()
                }) { vm.openSeasons() }
                if ((if (x.seasons.isEmpty()) all.size else x.seasons.size) > 1 && all.isNotEmpty()) RoadOption("o:each", stringResource(R.string.road_each)) { vm.perSeason() }
                if (season != null && RoadEdit.episodes(x, season).let { it.last > it.first }) RoadOption("o:split", stringResource(R.string.road_split)) { vm.openSplit() }
                if (RoadEdit.joinable(d.items, x) != null) RoadOption("o:join", stringResource(R.string.road_join)) { vm.join() }
                RoadOption("o:chap", stringResource(R.string.road_chapter_here)) { vm.startChapter() }
                if (d.orders.size > 1) {
                    RoadOption("o:rm", stringResource(R.string.road_order_remove_here)) { vm.remove() }
                    RoadOption("o:rmall", stringResource(R.string.road_order_remove_all), bad = true) { vm.removeEverywhere() }
                } else RoadOption("o:rm", stringResource(R.string.road_remove), bad = true) { vm.remove() }
                if (x.tv && vm.seasonsFailed) BodyText(stringResource(R.string.road_seasons_failed), 15, maxLines = 3)
            }
        }
    }
}

/** What an order is, and what can be done with it while it is open. */
@Composable
private fun AboutOrder(vm: RoadBuilderViewModel, d: RoadMap, at: Int) {
    val o = d.all()[at]
    val open = at == d.open
    val about = if (!open) R.string.road_order_help_other else when (o.kind) {
        OrderKind.RELEASE -> R.string.road_order_help_release
        OrderKind.STORY -> if (o.auto) R.string.road_order_help_story else R.string.road_order_help_story_hand
        OrderKind.SHORT -> R.string.road_order_help_short
        OrderKind.OWN -> R.string.road_order_help_own
    }
    Title(orderName(o.kind, o.name), listOfNotNull(titlesText(o.stops.size) + ".", if (at == 0) stringResource(R.string.road_order_opens_first) else null, stringResource(about)).joinToString(" "))
    if (!open) return
    val lost = vm.lost.size
    if (lost > 0) BodyText(pluralStringResource(R.plurals.road_order_lost_line, lost, lost), 17, Modifier.padding(bottom = 18.u), color = RoadWait, maxLines = 6)
    Column(verticalArrangement = Arrangement.spacedBy(10.u)) {
        if (o.kind == OrderKind.OWN) RoadOption("og:name", stringResource(R.string.road_rename)) { vm.openOrderName() }
        if (o.kind == OrderKind.SHORT) RoadOption("og:tick", stringResource(R.string.road_order_change)) { vm.openPicks() }
        if (at > 0) RoadOption("og:first", stringResource(R.string.road_order_open_first)) { vm.openFirst() }
        if (d.orders.size > 1) RoadOption("og:remove", stringResource(R.string.road_order_remove), bad = true) { vm.askRemoveOrder() }
    }
}

@Composable
private fun PickOrder(vm: RoadBuilderViewModel, code: String, kinds: List<OrderKind>, title: Int, line: Int, onPick: (OrderKind) -> Unit) = Column {
    Title(stringResource(title), stringResource(line))
    Column(verticalArrangement = Arrangement.spacedBy(10.u)) {
        kinds.forEach { k ->
            val name = orderName(k)
            val about = stringResource(
                when (k) {
                    OrderKind.RELEASE -> R.string.road_order_about_release
                    OrderKind.STORY -> R.string.road_order_about_story
                    OrderKind.SHORT -> R.string.road_order_about_short
                    OrderKind.OWN -> R.string.road_order_about_own
                }
            )
            RoadSpot("$code:$k", Modifier.fillMaxWidth(), label = "$name, $about", onOk = { onPick(k) }) { on ->
                val shape = RoundedCornerShape(8.u)
                Column(Modifier.fillMaxWidth().focusRing(on, 8f, gap = 2f).background(RoadColors.Ink3, shape).border(1.u, RoadColors.LineStrong, shape).padding(horizontal = 20.u, vertical = 14.u), Arrangement.spacedBy(4.u)) {
                    BodyText(name, 19, color = RoadColors.Text, bold = true)
                    BodyText(about, 16, maxLines = 2)
                }
            }
        }
    }
}

/** Every title of the road, to tick the essential ones. */
@Composable
private fun Picks(vm: RoadBuilderViewModel, accent: Color) = Column(Modifier.fillMaxSize()) {
    val spots = LocalRoadSpots.current
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(30.u), Alignment.Top) {
        Column(Modifier.weight(1f)) { Title(stringResource(R.string.road_order_ticks), stringResource(R.string.road_order_ticks_line, vm.picked.size, vm.pool.size)) }
        RoadPress("so:done", stringResource(R.string.road_order_use), fill = RoadRed, enabled = vm.picked.isNotEmpty(), modifier = Modifier.focusProperties { down = spots.of("so:0") }) { vm.picksDone() }
    }
    RoadScroll(80) {
        LazyVerticalGrid(
            GridCells.Fixed(6), Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(start = 8.u, end = 8.u, top = 12.u, bottom = 60.u),
            verticalArrangement = Arrangement.spacedBy(18.u), horizontalArrangement = Arrangement.spacedBy(20.u)
        ) {
            itemsIndexed(vm.pool, key = { _, x -> x.uid }) { i, x ->
                val lit = x.uid in vm.picked
                val part = metaOf(x)
                RoadSpot("so:$i", Modifier.focusProperties { if (i < 6 && vm.picked.isNotEmpty()) up = spots.of("so:done") }, label = "${x.title}, $part", selected = lit, onOk = { vm.pick(x) }) { f ->
                    Column(Modifier.fillMaxWidth()) {
                        Box(Modifier.fillMaxWidth().height(222.u).focusRing(f, 6f).clip(RoundedCornerShape(6.u)).background(RoadColors.Ink3)) {
                            StopPoster(x, vm.repository, Modifier.fillMaxSize())
                            if (lit) Box(Modifier.align(Alignment.TopEnd).padding(8.u).size(32.u).background(accent, CircleShape), contentAlignment = Alignment.Center) { Tick(17f, RoadColors.on(accent), 2.8f) }
                        }
                        BodyText(x.title, 15, Modifier.padding(top = 8.u), color = RoadColors.Text, bold = true)
                        BodyText(part, 14)
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.DraftCover(vm: RoadBuilderViewModel, d: RoadMap, emblem: String = vm.repository.emblem(d.emblem)) = RoadLogo.ofRoad(d).let { logo ->
    RoadCover(d.name.ifBlank { stringResource(R.string.road_no_name) }, d.accent, emblem, titlesText(d.stops.size), RoadLogo.url(logo), packId = RoadLogo.packId(logo), made = true)
}

@Composable
private fun ChapterName(vm: RoadBuilderViewModel) = Column {
    val x = vm.item as? RoadItem.Chapter ?: return@Column
    Title(stringResource(R.string.road_chapter_name), stringResource(R.string.road_chapter_name_line))
    RoadField("chn", x.title, stringResource(R.string.road_chapter_name), vm::renameChapter, typeNow = x.title.isEmpty(), onBack = { vm.back() }, onDone = { vm.back() })
}

/** A square with a number on it: a season, or an episode. */
@Composable
private fun Number(code: String, n: Int, lit: Boolean, accent: Color, label: String, text: String = "$n", onFocus: () -> Unit = {}, onOk: () -> Unit) = RoadSpot(code, Modifier.fillMaxWidth(), label = label, selected = lit, onFocus = onFocus, onOk = onOk) { on ->
    val shape = RoundedCornerShape(6.u)
    Box(Modifier.fillMaxWidth().height(52.u).focusRing(on, 6f, gap = 1f).background(if (lit) accent else RoadColors.Ink3, shape).border(1.u, if (lit) accent else RoadColors.LineStrong, shape), contentAlignment = Alignment.Center) {
        DisplayText(text, 22, color = if (lit) RoadColors.on(accent) else RoadColors.Text)
    }
}

@Composable
private fun Seasons(vm: RoadBuilderViewModel, accent: Color) = Column {
    val x = vm.item as? RoadItem.Stop ?: return@Column
    Title(stringResource(R.string.road_seasons), stringResource(R.string.road_seasons_ask, x.title))
    RoadScroll(60) {
        LazyVerticalGrid(GridCells.Fixed(6), Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(top = 8.u, bottom = 40.u, start = 6.u, end = 6.u), verticalArrangement = Arrangement.spacedBy(10.u), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            val all = vm.seasons.orEmpty()
            val chosen = RoadEdit.chosen(x, all)
            items(all, key = { it.number }, span = { GridItemSpan(if (it.number == 0) 3 else 1) }) { s ->
                val name = if (s.number == 0) stringResource(R.string.episodes_specials) else stringResource(R.string.road_season_n, s.number)
                Number("s:${s.number}", s.number, s.number in chosen, accent, name, if (s.number == 0) name else "${s.number}") { vm.toggleSeason(s.number) }
            }
            item("done", { GridItemSpan(maxLineSpan) }) { RoadOption("side-back", stringResource(R.string.road_done), modifier = Modifier.padding(top = 8.u)) { vm.back() } }
        }
    }
}

@Composable
private fun Split(vm: RoadBuilderViewModel, accent: Color) = Column {
    val x = vm.item as? RoadItem.Stop ?: return@Column
    val season = RoadEdit.oneSeason(x, vm.seasons.orEmpty()) ?: return@Column
    val r = RoadEdit.episodes(x, season)
    Title(if (season.number == 0) stringResource(R.string.episodes_specials) else stringResource(R.string.road_split_title, season.number), stringResource(R.string.road_split_line))
    listOf(R.string.road_first_part to episodesText(r.first, vm.cut), R.string.road_second_part to episodesText(vm.cut + 1, r.last)).forEachIndexed { i, (t, part) ->
        Box(Modifier.fillMaxWidth().padding(bottom = 8.u).background(if (i == 0) lerp(RoadColors.Ink3, accent, .26f) else RoadColors.Ink3, RoundedCornerShape(6.u)).padding(horizontal = 16.u, vertical = 12.u)) {
            BodyText(stringResource(t, part), 17, color = RoadColors.Text)
        }
    }
    RoadScroll(60) {
        LazyVerticalGrid(
            GridCells.Fixed(6), Modifier.fillMaxWidth().weight(1f), rememberLazyGridState(remember { ((vm.cut - r.first) / 6 * 6 - 12).coerceAtLeast(0) }), PaddingValues(top = 8.u, bottom = 40.u, start = 6.u, end = 6.u),
            verticalArrangement = Arrangement.spacedBy(10.u), horizontalArrangement = Arrangement.spacedBy(10.u)
        ) {
            items((r.first until r.last).toList(), key = { it }) { e -> Number("sp:$e", e, e <= vm.cut, accent, stringResource(R.string.road_episode_n, e), onFocus = { vm.cutAt(e) }) { vm.split(e) } }
        }
    }
}

@Composable
private fun AddTitles(vm: RoadBuilderViewModel, d: RoadMap, accent: Color) = Column(Modifier.fillMaxSize()) {
    Title(stringResource(R.string.road_add_titles), listOfNotNull(stringResource(R.string.road_add_line), if (d.orders.size > 1) stringResource(R.string.road_order_add_where) else null).joinToString(" "))
    RoadField("q", vm.query, stringResource(R.string.road_search), { vm.search(it.replace('\n', ' ').take(80)) }, words = false)
    val r = vm.results
    fun has(s: RoadItem.Stop) = d.items.any { it is RoadItem.Stop && it.isSame(s) }
    if (vm.searchFailed) {
        BodyText(stringResource(R.string.road_search_failed), 18, Modifier.padding(top = 24.u, bottom = 14.u), maxLines = 2)
        RoadPress("retry", stringResource(R.string.road_retry)) { vm.search(vm.query) }
    } else if (r == null) BodyText(stringResource(R.string.road_loading), 18, Modifier.padding(top = 24.u))
    else if (r.titles.isEmpty() && r.collections.isEmpty() && !vm.searching) BodyText(stringResource(R.string.road_no_results, vm.query), 18, Modifier.padding(top = 24.u), maxLines = 3)
    else RoadScroll(80) {
        LazyVerticalGrid(
            GridCells.Fixed(6), Modifier.fillMaxWidth().weight(1f).graphicsLayer { alpha = if (vm.searching) .6f else 1f }, contentPadding = PaddingValues(start = 8.u, end = 8.u, top = 20.u, bottom = 60.u),
            verticalArrangement = Arrangement.spacedBy(18.u), horizontalArrangement = Arrangement.spacedBy(20.u)
        ) {
            if (r.collections.isNotEmpty()) {
                item("c-label", { GridItemSpan(maxLineSpan) }) { RoadLabel(stringResource(R.string.road_collections)) }
                items(r.collections, key = { "col:${it.id}" }, span = { GridItemSpan(2) }) { c ->
                    val on = c.movies.all(::has)
                    val sub = if (on) stringResource(R.string.road_is_added) else titlesText(c.movies.size)
                    val shape = RoundedCornerShape(8.u)
                    RoadSpot("col:${c.id}", Modifier.fillMaxWidth(), label = "${c.name}, $sub", onOk = { vm.toggleAll(c) }) { f ->
                        Column(Modifier.fillMaxWidth().height(78.u).focusRing(f, 8f, gap = 2f).background(RoadColors.Ink3, shape).border(1.u, if (on) accent else RoadColors.LineStrong, shape).padding(horizontal = 18.u), Arrangement.Center) {
                            BodyText(c.name, 18, color = RoadColors.Text, bold = true, slides = f)
                            BodyText(sub, 16, color = if (on) RoadColors.Text else RoadColors.Muted)
                        }
                    }
                }
            }
            if (r.titles.isNotEmpty()) item("t-label", { GridItemSpan(maxLineSpan) }) { RoadLabel(stringResource(if (vm.query.isBlank()) R.string.road_popular else R.string.road_results)) }
            items(r.titles, key = { "a:${it.stop.tv}:${it.stop.tmdb}" }) { t ->
                val on = has(t.stop)
                RoadSpot("a:${t.stop.tv}:${t.stop.tmdb}", label = "${t.stop.title}, ${t.stop.year}", selected = on, onOk = { vm.toggle(t.stop) }) { f ->
                    Column(Modifier.fillMaxWidth()) {
                        Box(Modifier.fillMaxWidth().height(222.u).focusRing(f, 6f).clip(RoundedCornerShape(6.u)).background(RoadColors.Ink3)) {
                            RoadImage(t.poster, Modifier.fillMaxSize())
                            if (on) Box(Modifier.align(Alignment.TopEnd).padding(8.u).size(32.u).background(accent, CircleShape), contentAlignment = Alignment.Center) { Tick(17f, RoadColors.on(accent), 2.8f) }
                        }
                        BodyText(t.stop.title, 15, Modifier.padding(top = 8.u), color = RoadColors.Text, bold = true, slides = f)
                        BodyText(listOfNotNull(t.stop.year.toString(), if (t.stop.tv) stringResource(R.string.franchise_series) else null).joinToString(" · "), 14)
                    }
                }
            }
        }
    }
}

@Composable
private fun Look(vm: RoadBuilderViewModel, d: RoadMap, accent: Color) = Row(Modifier.fillMaxSize(), Arrangement.spacedBy(44.u)) {
    Column(Modifier.weight(1f)) {
        Title(stringResource(R.string.road_look), stringResource(if (vm.needName && d.name.isBlank()) R.string.road_need_name else R.string.road_look_line), vm.needName && d.name.isBlank())
        RoadField("name", d.name, stringResource(R.string.road_name_hint), vm::rename, typeNow = vm.needName, onDone = { vm.nameDone() })
        RoadLabel(stringResource(R.string.road_color), Modifier.padding(top = 14.u, bottom = 8.u))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.u)) {
            RoadBuilderViewModel.COLORS.forEachIndexed { i, c -> Swatch("k:$i", stringResource(RoadBuilderViewModel.COLOR_NAMES[i]), Color(c), d.accent == c, Color(c), Modifier.weight(1f), height = 46) { vm.color(c) } }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.u), Arrangement.spacedBy(16.u), Alignment.CenterVertically) {
            RoadLabel(stringResource(R.string.road_logo), Modifier.weight(1f))
            BodyText(
                if (d.stops.isEmpty()) stringResource(R.string.road_logo_first) else when (val l = RoadLogo.ofRoad(d)) {
                    RoadLogo.NAME -> stringResource(R.string.road_logo_name)
                    else -> logoName(vm, d, l).let { if (d.logo == null) stringResource(R.string.road_logo_auto_now, it) else it }
                }, 17, Modifier.widthIn(max = 360.u), color = RoadColors.Soft
            )
            RoadPress(RoadBuilderViewModel.LOGO, stringResource(R.string.road_logo_choose), enabled = d.stops.isNotEmpty()) { vm.openLogos() }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.u, bottom = 8.u), Arrangement.spacedBy(16.u), Alignment.CenterVertically) {
            RoadLabel(stringResource(R.string.road_icon), Modifier.weight(1f))
            // One picked from the rest of them isn't below, so it stands here.
            if (d.emblem !in RoadBuilderViewModel.ICONS) Icon(vm, d, d.emblem, accent, Modifier.width(57.u))
            RoadPress(RoadBuilderViewModel.MORE, stringResource(R.string.road_more_icons)) { vm.openIcons() }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.u)) {
            RoadBuilderViewModel.ICONS.chunked(12).forEach { line ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(9.u)) { line.forEach { e -> Icon(vm, d, e, accent, Modifier.weight(1f)) } }
            }
        }
    }
    Column(Modifier.width(COVER_W.u)) {
        RoadLabel(stringResource(R.string.road_on_home), Modifier.padding(bottom = 10.u))
        Box(Modifier.size(COVER_W.u, COVER_H.u).clip(RoundedCornerShape(6.u))) { DraftCover(vm, d) }
    }
}

@Composable
private fun Icon(vm: RoadBuilderViewModel, d: RoadMap, e: String, accent: Color, modifier: Modifier) =
    Swatch("e:$e", RoadIcon(e, "", emptySet()).name, RoadColors.Ink3, d.emblem == e, accent, modifier, { Emblem(vm.repository.emblem(e), 34f, SolidColor(RoadColors.Text)) }, 52) { vm.icon(e) }

@Composable
private fun logoName(vm: RoadBuilderViewModel, d: RoadMap, logo: String): String =
    RoadLogo.packId(logo).ifEmpty { null }?.let(vm::packName) ?: d.stops.firstOrNull { it.imdb == logo }?.title.orEmpty()

/** What can stand in the name's place: automatic, the franchise's own logo, every title's, or the name after all. */
@Composable
private fun Logos(vm: RoadBuilderViewModel, d: RoadMap, accent: Color) = Row(Modifier.fillMaxSize(), Arrangement.spacedBy(44.u)) {
    val spots = LocalRoadSpots.current
    val titles = d.stops.filter { it.imdb != null }.distinctBy { it.imdb }.filter { RoadLogo.has(it.imdb!!) }
    val auto = RoadLogo.of(null, d.stops.mapNotNull { it.imdb }.distinct())
    val own = vm.ownLogo?.takeIf { o -> RoadLogo.has(o) && titles.none { it.imdb == o } }
    val current = RoadBuilderViewModel.logoCode(d.logo)
    // One that turns out not to exist leaves the page, and may take the highlight with it.
    LaunchedEffect(titles.size) { if (vm.want == null && spots.current == null) vm.focusOn(RoadBuilderViewModel.logoCode(if (auto.isEmpty()) RoadLogo.NAME else null)) }
    Column(Modifier.weight(1f).fillMaxHeight()) {
        Title(stringResource(R.string.road_logo_choose), stringResource(R.string.road_logo_line))
        RoadScroll(90) {
            LazyVerticalGrid(
                GridCells.Fixed(3), Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(start = 8.u, end = 8.u, top = 10.u, bottom = 60.u),
                verticalArrangement = Arrangement.spacedBy(18.u), horizontalArrangement = Arrangement.spacedBy(18.u)
            ) {
                if (auto.isNotEmpty()) item("auto") { LogoTile(vm, d, null, auto, stringResource(R.string.road_logo_auto), stringResource(R.string.road_logo_auto_line), current, accent) }
                if (own != null) item("own") { LogoTile(vm, d, own, own, logoName(vm, d, own), stringResource(R.string.road_logo_own), current, accent) }
                items(titles, key = { it.imdb!! }) { LogoTile(vm, d, it.imdb, it.imdb!!, it.title, it.year.toString(), current, accent) }
                item("name") { LogoTile(vm, d, RoadLogo.NAME, RoadLogo.NAME, stringResource(R.string.road_logo_name), stringResource(R.string.road_logo_none), current, accent) }
            }
        }
    }
    Column(Modifier.width(COVER_W.u)) {
        val at = spots.current?.takeIf { it.startsWith("l:") } ?: current
        RoadLabel(stringResource(if (at == current) R.string.road_your_poster else R.string.road_with_logo), Modifier.padding(bottom = 10.u))
        Box(Modifier.size(COVER_W.u, COVER_H.u).clip(RoundedCornerShape(6.u))) { DraftCover(vm, d.copy(logo = RoadBuilderViewModel.logoOf(at))) }
    }
}

@Composable
private fun LogoTile(vm: RoadBuilderViewModel, d: RoadMap, choice: String?, logo: String, title: String, line: String, current: String, accent: Color) {
    val code = RoadBuilderViewModel.logoCode(choice)
    val chosen = code == current
    val url = RoadLogo.url(logo)
    RoadSpot(code, Modifier.fillMaxWidth(), label = "$title, $line", selected = chosen, onOk = { vm.pickLogo(choice) }) { on ->
        val shape = RoundedCornerShape(8.u)
        Column(
            Modifier.fillMaxWidth().focusRing(on, 8f, gap = 1f).background(RoadColors.Ink3, shape).then(if (chosen && !on) Modifier.border(3.u, accent, shape) else Modifier).padding(bottom = 10.u),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.fillMaxWidth().padding(3.u).height(112.u).background(RoadColors.Ink, RoundedCornerShape(topStart = 6.u, topEnd = 6.u)).padding(horizontal = 20.u, vertical = 14.u), contentAlignment = Alignment.Center) {
                if (url == null) DisplayText(d.name.ifBlank { stringResource(R.string.road_no_name) }, 24, line = 1f, align = TextAlign.Center, maxLines = 3)
                else RoadImage(url, Modifier.fillMaxSize(), scale = ContentScale.Fit, onGone = { RoadLogo.markGone(url) })
            }
            BodyText(title, 17, Modifier.padding(start = 12.u, end = 12.u, top = 8.u), color = RoadColors.Text, bold = true, slides = on)
            BodyText(line, 15, Modifier.padding(horizontal = 12.u))
        }
    }
}

/** Who each chapter introduces, to look over and change. */
@Composable
private fun Cast(vm: RoadBuilderViewModel, d: RoadMap, accent: Color) = Column(Modifier.fillMaxSize()) {
    val off = d.cast.off
    val intros = vm.intros
    val spots = LocalRoadSpots.current
    val faces by vm.repository.faces.collectAsStateWithLifecycle()
    LaunchedEffect(intros) { vm.wantFaces() }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(30.u), Alignment.Top) {
        Column(Modifier.weight(1f)) { Title(stringResource(R.string.franchise_introducing), stringResource(R.string.road_cast_line, RoadCasting.MAX)) }
        RoadPress("ca:ok", stringResource(if (vm.castSaving) R.string.road_cast_ok_save else R.string.road_cast_ok), fill = RoadRed, modifier = Modifier.focusProperties { down = spots.of("ca:off") }) { vm.castOk() }
    }
    RoadScroll(110) {
        LazyVerticalGrid(
            GridCells.Fixed(8), Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(start = 8.u, end = 8.u, top = 6.u, bottom = 60.u),
            verticalArrangement = Arrangement.spacedBy(14.u), horizontalArrangement = Arrangement.spacedBy(10.u)
        ) {
            item("off", { GridItemSpan(maxLineSpan) }) {
                Box { RoadOption("ca:off", stringResource(R.string.road_cast_show), stringResource(if (off) R.string.road_off else R.string.road_on), modifier = Modifier.width(420.u)) { vm.toggleCast() } }
            }
            intros.forEachIndexed { i, c ->
                if (c.faces.isEmpty()) return@forEachIndexed
                item("h:$i", { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.padding(top = 10.u).graphicsLayer { alpha = if (off) .3f else 1f }, Arrangement.spacedBy(14.u), Alignment.Bottom) {
                        DisplayText(c.title.ifEmpty { stringResource(if (intros.size > 1) R.string.road_cast_before else R.string.road_cast_road) }, 26)
                        BodyText(stringResource(R.string.road_cast_count, c.chosen, RoadCasting.MAX), 16)
                    }
                }
                items(c.faces, key = { "w:${it.key}" }) { f ->
                    val path = f.who.image ?: faces[FranchiseRepository.faceKey(f.who.actor)]?.ifEmpty { null }
                    RoadSpot("w:${f.key}", Modifier.fillMaxWidth(), enabled = !off, label = "${f.who.name}, ${f.node.title}", selected = f.on, onOk = { vm.toggleFace(c, f) }) { on ->
                        CastFace(f, path, on, off, accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun CastFace(f: RoadFace, path: String?, on: Boolean, off: Boolean, accent: Color) {
    val shape = RoundedCornerShape(8.u)
    Column(
        Modifier.fillMaxWidth().focusRing(on, 8f, gap = 0f).background(if (on) RoadColors.Ink3 else Color.Transparent, shape).graphicsLayer { alpha = if (off) .3f else 1f }.padding(start = 4.u, end = 4.u, top = 10.u, bottom = 8.u),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(88.u), contentAlignment = Alignment.Center) {
            Box(Modifier.size(88.u).background(if (f.on) accent else Color.White.copy(alpha = .14f), CircleShape))
            Box(Modifier.size(82.u).clip(CircleShape).background(RoadColors.Ink3), contentAlignment = Alignment.Center) {
                DisplayText(f.who.name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }, 26, color = Color(0xFF7B7B76))
                if (path != null) RoadImage(tmdbImage(path, "w185"), Modifier.fillMaxSize().graphicsLayer { alpha = if (f.on) 1f else .55f }, grey = !f.on, alignment = BiasAlignment(0f, -.6f))
            }
            if (f.on) Box(Modifier.align(Alignment.TopEnd).size(26.u).background(accent, CircleShape), contentAlignment = Alignment.Center) { Tick(14f, RoadColors.on(accent), 2.4f) }
        }
        BodyText(f.who.name, 15, Modifier.padding(top = 5.u), color = if (f.on) RoadColors.Text else RoadColors.Muted, bold = true, align = TextAlign.Center)
        BodyText(f.node.title, 14, align = TextAlign.Center)
    }
}

/** The whole collection: search it, or look through a group. The poster on the right wears the highlighted icon. */
@Composable
private fun MoreIcons(vm: RoadBuilderViewModel, d: RoadMap, accent: Color) = Row(Modifier.fillMaxSize(), Arrangement.spacedBy(44.u)) {
    val spots = LocalRoadSpots.current
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    val list = vm.iconList
    val searching = vm.iconQuery.isNotBlank()
    val at = spots.current?.takeIf { it.startsWith("x:") && !vm.iconsFailed }?.drop(2) ?: d.emblem
    LaunchedEffect(list) { grid.scrollToItem(0) }
    // A long way down, Back first goes to the top.
    BackHandler(spots.current?.startsWith("x:") == true && grid.canScrollBackward) {
        scope.launch { grid.scrollToItem(0) }
        vm.focusOn(if (searching) "iq" else RoadBuilderViewModel.groupCode(vm.iconGroup))
    }
    Column(Modifier.weight(1f).fillMaxHeight()) {
        DisplayText(stringResource(R.string.road_more_icons), 38, line = 1f)
        Spacer(Modifier.height(14.u))
        val count = vm.iconLibrary?.icons?.size
        RoadField(
            "iq", vm.iconQuery, if (count == null) stringResource(R.string.road_icons_search) else stringResource(R.string.road_icons_search_n, NumberFormat.getIntegerInstance().format(count)),
            { vm.searchIcons(it.replace('\n', ' ').take(40)) }, words = false
        )
        Spacer(Modifier.height(16.u))
        val groups = RoadIconGroup.entries.map { it to stringResource(it.label) }.chunked(6)
        val wide = groups[0].indices.map { i -> groups.maxOf { it[i].second.length } + 5f }
        groups.forEach { line ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.u), Arrangement.spacedBy(10.u)) {
                line.forEachIndexed { i, (g, label) ->
                    val chosen = !searching && vm.iconGroup == g
                    RoadSpot(RoadBuilderViewModel.groupCode(g), Modifier.weight(wide[i]), label = label, selected = chosen, onOk = { vm.showIcons(g) }) { on ->
                        val shape = RoundedCornerShape(6.u)
                        Box(
                            Modifier.fillMaxWidth().height(44.u).focusRing(on, 6f, gap = 2f).background(if (chosen) RoadColors.Text else RoadColors.Ink3, shape).border(1.u, if (chosen) RoadColors.Text else RoadColors.LineStrong, shape),
                            contentAlignment = Alignment.Center
                        ) { BodyText(label, 16, color = if (chosen) RoadColors.Ink else RoadColors.Text, bold = true) }
                    }
                }
            }
        }
        when {
            vm.iconsFailed -> Column(Modifier.padding(top = 24.u), Arrangement.spacedBy(14.u)) {
                DisplayText(stringResource(R.string.road_icons_failed), 30)
                BodyText(stringResource(R.string.road_icons_failed_line, RoadBuilderViewModel.ICONS.size), 18, maxLines = 3)
                RoadPress("retry", stringResource(R.string.road_retry)) { vm.loadIcons() }
                LaunchedEffect(Unit) { vm.focusOn("retry") }
            }
            vm.iconLibrary == null -> BodyText(stringResource(R.string.road_loading), 18, Modifier.padding(top = 24.u))
            list.isEmpty() && searching -> BodyText(stringResource(R.string.road_icons_none, vm.iconQuery), 18, Modifier.padding(top = 24.u), maxLines = 3)
            else -> {
                val seen = remember { intArrayOf(0, 0) }
                RoadScroll(90) {
                    LazyVerticalGrid(
                        GridCells.Fixed(8), Modifier.fillMaxWidth().weight(1f), grid, PaddingValues(start = 8.u, end = 8.u, top = 12.u, bottom = 60.u),
                        verticalArrangement = Arrangement.spacedBy(14.u), horizontalArrangement = Arrangement.spacedBy(14.u)
                    ) {
                        items(list, key = { it.id }) { x ->
                            Swatch("x:${x.id}", stringResource(R.string.road_icon_by, x.name, x.by), RoadColors.Ink3, d.emblem == x.id, accent, Modifier, {
                                Emblem(iconUrl(vm, x.id), 52f, SolidColor(RoadColors.Text)) { ok ->
                                    // The ones that come with the app always load, so they say nothing about the service.
                                    if (x.id !in RoadBuilderViewModel.ICONS && ++seen[if (ok) 0 else 1] == 8 && seen[0] == 0) vm.iconsUnreachable()
                                }
                            }, 84) { vm.pickIcon(x.id) }
                        }
                    }
                }
            }
        }
    }
    Column(Modifier.width(COVER_W.u)) {
        RoadLabel(stringResource(if (at == d.emblem) R.string.road_your_icon else R.string.road_with_icon), Modifier.padding(bottom = 10.u))
        Box(Modifier.size(COVER_W.u, COVER_H.u).clip(RoundedCornerShape(6.u))) {
            DraftCover(vm, d, iconUrl(vm, at))
        }
        val x = vm.iconLibrary?.get(at) ?: RoadIcon(at, "", emptySet())
        BodyText(x.name.replaceFirstChar { it.uppercase() }, 19, Modifier.padding(top = 18.u), color = RoadColors.Text, bold = true, maxLines = 2)
        if (x.by.isNotEmpty()) BodyText(stringResource(R.string.road_by, x.by), 16)
    }
}

/** Looking through them saves nothing on this TV: only an icon that comes with the app or is on a road map is here already. */
private fun iconUrl(vm: RoadBuilderViewModel, id: String) = if (id in RoadBuilderViewModel.ICONS) vm.repository.emblem(id) else vm.icons.url(id) ?: DEFAULT_EMBLEM_URL

@Composable
private fun Swatch(code: String, label: String, fill: Color, chosen: Boolean, ring: Color, modifier: Modifier, icon: @Composable () -> Unit = {}, height: Int = 60, onOk: () -> Unit) = RoadSpot(code, modifier, label = label, selected = chosen, onOk = onOk) { on ->
    val shape = RoundedCornerShape(8.u)
    Box(
        Modifier.fillMaxWidth().height(height.u).focusRing(on, 8f, gap = 1f).then(if (chosen && !on) Modifier.border(3.u, ring, shape).padding(6.u) else Modifier).background(fill, RoundedCornerShape(if (chosen && !on) 4.u else 8.u)),
        contentAlignment = Alignment.Center
    ) { icon() }
}
