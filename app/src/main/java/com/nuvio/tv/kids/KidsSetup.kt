package com.nuvio.tv.kids

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.livetv.ui.TextInputDialog

internal enum class KidsSetupPage { MAIN, TIME, LIVE, TUBE, ROADS, TITLES }

/** The parent's page for one kids profile, over whatever is open. */
@Composable
internal fun KidsSetup(profile: UserProfile, fromName: String, onClose: () -> Unit, viewModel: KidsSetupViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsState()
    val rules = all[profile.id] ?: KidsRules()
    val layout by remember(profile.id) { viewModel.layout(profile.id) }.collectAsState(HomeLayout.MODERN)
    var page by remember { mutableStateOf(KidsSetupPage.MAIN) }
    var last by remember { mutableStateOf(KidsSetupPage.MAIN) }
    var newPin by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf<String?>(null) }
    // The channels, videos and road maps to pick from are the ones of the profile in use.
    val own = viewModel.from == profile.id
    DisposableEffect(Unit) { onDispose { viewModel.forgetHome(profile.id) } }
    fun leave(to: KidsSetupPage) {
        if (to == KidsSetupPage.MAIN) {
            if (page == KidsSetupPage.LIVE && !own) viewModel.giveChannels(profile.id)
            last = page
        }
        page = to
    }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler { if (page == KidsSetupPage.MAIN) onClose() else leave(KidsSetupPage.MAIN) }
        KidsStage {
            when (page) {
                KidsSetupPage.MAIN -> KidsMain(
                    profile.name, rules, layout, last, code,
                    onSwitch = { if (rules.on) viewModel.change(profile.id) { it.copy(on = false) } else newPin = true },
                    onPin = { newPin = true }, onOpen = { leave(it) },
                    onLayout = { viewModel.setLayout(profile.id, it) }, onChange = { how -> viewModel.change(profile.id, how) }
                )
                KidsSetupPage.TIME -> KidsTimes(profile.id, profile.name, rules.time, { leave(KidsSetupPage.MAIN) }) { how -> viewModel.change(profile.id) { it.copy(time = how(it.time)) } }
                KidsSetupPage.LIVE -> {
                    val groups by viewModel.groups.collectAsState()
                    KidsLive(profile.name, fromName, if (own) null else groups, own, rules.live, { leave(KidsSetupPage.MAIN) }) { live -> viewModel.change(profile.id) { it.copy(live = live) } }
                }
                KidsSetupPage.TUBE -> {
                    val tube by viewModel.tube.collectAsState()
                    LaunchedEffect(Unit) { viewModel.openTube() }
                    KidsTube(profile.name, tube, rules.tube, viewModel::searchTube, { leave(KidsSetupPage.MAIN) }) { c ->
                        viewModel.change(profile.id) { r -> r.copy(tube = if (r.tube.any { it.id == c.id }) r.tube.filterNot { it.id == c.id } else r.tube + c) }
                    }
                }
                KidsSetupPage.ROADS -> {
                    val packs by viewModel.packs.collectAsState()
                    val found by viewModel.roadRatings.collectAsState()
                    KidsList(stringResource(R.string.kids_roads_for, profile.name), stringResource(if (own) R.string.kids_live_own else R.string.kids_roads_note), packs == null && !own, { leave(KidsSetupPage.MAIN) }) { first ->
                        items(if (own) emptyList() else packs.orEmpty(), key = { it.id }) { p ->
                            LaunchedEffect(p.id) { viewModel.wantRating(p) }
                            val titles = pluralStringResource(R.plurals.franchise_titles, p.nodes.size, p.nodes.size)
                            val r = found[p.id]
                            KidsPick(
                                p.name,
                                listOfNotNull(
                                    titles, r?.highest?.let { stringResource(R.string.kids_roads_highest, it) },
                                    r?.unknown?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.kids_roads_unrated, it, it) }
                                ).joinToString(" · "),
                                p.id in rules.roads, if (p === packs?.firstOrNull()) Modifier.focusRequester(first) else Modifier
                            ) { viewModel.flipRoad(profile.id, p) }
                        }
                    }
                }
                KidsSetupPage.TITLES -> KidsList(stringResource(R.string.kids_titles), stringResource(R.string.kids_titles_note), false, { leave(KidsSetupPage.MAIN) }) { first ->
                    val names = rules.titles.keys.sorted()
                    items(names, key = { it }) { n ->
                        KidsPick(n, null, true, if (n == names.first()) Modifier.focusRequester(first) else Modifier) { viewModel.change(profile.id) { it.copy(titles = it.titles - n) } }
                    }
                }
            }
        }
        if (newPin) KidsNewPinDialog({ newPin = false }) { pin -> newPin = false; code = viewModel.setPin(profile.id, pin) }
    }
}

/** 960 dp wide, whatever the TV or the interface size. */
@Composable
internal fun KidsStage(content: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0D0D0F))) {
    CompositionLocalProvider(LocalDensity provides Density(constraints.maxWidth / 960f, 1f), content = content)
}

@Composable
internal fun KidsHeading(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = KidsLook.Text, fontSize = 25.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)

@Composable
internal fun KidsNote(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = KidsLook.Soft, fontSize = 13.sp, lineHeight = 18.sp)

@Composable
internal fun KidsCard(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().background(KidsLook.Card, RoundedCornerShape(16.dp)).padding(6.dp)) {
        if (title != null) Text(title, Modifier.padding(start = 14.dp, top = 8.dp, bottom = 4.dp), color = KidsLook.Soft, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        content()
    }

@Composable
internal fun KidsSwitch(on: Boolean) = Box(Modifier.size(34.dp, 20.dp).background(if (on) KidsLook.On else Color(0xFF45454D), CircleShape).padding(3.dp)) {
    Box(Modifier.align(if (on) Alignment.CenterEnd else Alignment.CenterStart).size(14.dp).background(Color.White, CircleShape))
}

@Composable
private fun Mark(state: Boolean?) = Box(
    Modifier.size(22.dp).background(if (state == true) KidsLook.On else if (state == null) Color(0xFF5A5A63) else Color.Transparent, RoundedCornerShape(6.dp))
        .border(2.dp, if (state == true) KidsLook.On else if (state == null) Color(0xFF5A5A63) else Color(0xFF777777), RoundedCornerShape(6.dp)), Alignment.Center
) { if (state != false) Text(if (state == true) "✓" else "–", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }

@Composable
internal fun KidsPick(text: String, note: String?, on: Boolean?, modifier: Modifier = Modifier, start: (@Composable () -> Unit)? = null, onClick: () -> Unit) =
    KidsRow(text, note, modifier.semantics { selected = on == true }, start = start, end = { Mark(on) }, onClick = onClick)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KidsMain(
    name: String, rules: KidsRules, layout: HomeLayout, last: KidsSetupPage, code: String?, onSwitch: () -> Unit, onPin: () -> Unit, onOpen: (KidsSetupPage) -> Unit,
    onLayout: (HomeLayout) -> Unit, onChange: ((KidsRules) -> KidsRules) -> Unit
) {
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { repeat(2) { withFrameNanos { } }; runCatching { start.requestFocus() } }
    fun Modifier.at(p: KidsSetupPage) = if (p == last) focusRequester(start) else this
    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp).padding(top = 28.dp)) {
        KidsHeading(stringResource(R.string.kids_setup_title, name))
        KidsNote(stringResource(R.string.kids_setup_note), Modifier.padding(top = 6.dp, bottom = 14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                KidsCard(null) {
                    KidsRow(stringResource(R.string.kids_switch), stringResource(R.string.kids_switch_note), Modifier.at(KidsSetupPage.MAIN), end = { KidsSwitch(rules.on) }, onClick = onSwitch)
                    if (rules.on) KidsRow(stringResource(R.string.kids_pin), stringResource(R.string.kids_pin_note), value = stringResource(R.string.kids_pin_change), onClick = onPin)
                    if (rules.on) KidsRow(stringResource(R.string.kids_time_row), stringResource(R.string.kids_time_row_note), Modifier.at(KidsSetupPage.TIME)) { onOpen(KidsSetupPage.TIME) }
                    if (code != null) Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text(code, color = KidsLook.Badge, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        KidsNote(stringResource(R.string.kids_recovery_note))
                    }
                }
                if (rules.on) KidsCard(stringResource(R.string.kids_more)) {
                    KidsRow(stringResource(R.string.kids_live), stringResource(R.string.kids_live_note), Modifier.at(KidsSetupPage.LIVE), pluralStringResource(R.plurals.kids_channels, rules.live.size, rules.live.size)) { onOpen(KidsSetupPage.LIVE) }
                    KidsRow("OneTube", stringResource(R.string.kids_tube_note), Modifier.at(KidsSetupPage.TUBE), pluralStringResource(R.plurals.kids_channels, rules.tube.size, rules.tube.size)) { onOpen(KidsSetupPage.TUBE) }
                    KidsRow(stringResource(R.string.kids_roads), stringResource(R.string.kids_roads_line), Modifier.at(KidsSetupPage.ROADS), pluralStringResource(R.plurals.kids_road_count, rules.roads.size, rules.roads.size)) { onOpen(KidsSetupPage.ROADS) }
                }
            }
            Box(Modifier.weight(1f)) {
                if (rules.on) Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
                    KidsCard(stringResource(R.string.kids_titles_head)) {
                        val starts = listOf(R.string.kids_age_little to KidsAges.LITTLE, R.string.kids_age_kids to KidsAges.KIDS, R.string.kids_age_teens to KidsAges.TEENS)
                        val chips = Modifier.padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 10.dp)
                        KidsNote(stringResource(R.string.kids_age_start), Modifier.padding(horizontal = 14.dp))
                        FlowRow(chips, Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                            starts.forEach { (t, set) -> KidsButton(stringResource(t), on = rules.ratings == set) { onChange { it.copy(ratings = set) } } }
                        }
                        listOf(R.string.kids_movies to KidsAges.MOVIES, R.string.kids_shows to KidsAges.SHOWS).forEach { (t, list) ->
                            KidsNote(stringResource(t), Modifier.padding(horizontal = 14.dp))
                            FlowRow(chips, Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                                list.forEach { x -> KidsButton(x, on = x in rules.ratings) { onChange { r -> r.copy(ratings = if (x in r.ratings) r.ratings - x else r.ratings + x) } } }
                            }
                        }
                        KidsRow(
                            stringResource(R.string.kids_layout), stringResource(R.string.kids_layout_note),
                            value = stringResource(when (layout) { HomeLayout.CLASSIC -> R.string.layout_classic; HomeLayout.GRID -> R.string.layout_grid; HomeLayout.MODERN -> R.string.layout_modern })
                        ) { onLayout(when (layout) { HomeLayout.MODERN -> HomeLayout.CLASSIC; HomeLayout.CLASSIC -> HomeLayout.GRID; HomeLayout.GRID -> HomeLayout.MODERN }) }
                        KidsRow(stringResource(R.string.kids_unrated), stringResource(R.string.kids_unrated_note), end = { KidsSwitch(rules.hideUnrated) }) { onChange { it.copy(hideUnrated = !it.hideUnrated) } }
                        KidsRow(stringResource(R.string.kids_titles), stringResource(R.string.kids_titles_line), Modifier.at(KidsSetupPage.TITLES), "${rules.titles.size}") { if (rules.titles.isNotEmpty()) onOpen(KidsSetupPage.TITLES) }
                    }
                    KidsNote(stringResource(R.string.kids_stays_off), Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp))
                }
            }
        }
    }
}

@Composable
internal fun KidsLive(name: String, fromName: String, groups: List<KidsGroup>?, own: Boolean, live: Set<String>, onDone: () -> Unit, onChange: (Set<String>) -> Unit) {
    var group by remember { mutableStateOf<String?>(null) }
    var find by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val done = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    LaunchedEffect(groups == null) { repeat(3) { withFrameNanos { } }; runCatching { (if (groups == null) done else first).requestFocus() } }
    val everything = stringResource(R.string.kids_live_results)
    val shown = remember(groups, group, query) {
        if (query.isNotBlank()) KidsGroup(everything, groups.orEmpty().flatMap { it.channels }.filter { it.name.contains(query.trim(), true) }.distinctBy { it.key })
        else groups?.firstOrNull { it.name == group } ?: groups?.firstOrNull()
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp).padding(top = 28.dp)) {
        Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            KidsHeading(stringResource(R.string.kids_live_for, name), Modifier.weight(1f))
            KidsNote(stringResource(R.string.kids_live_from, fromName))
            if (groups != null) KidsButton(if (query.isBlank()) stringResource(R.string.kids_live_search) else query) { find = true }
            KidsButton(stringResource(R.string.kids_done), Modifier.focusRequester(done), onClick = onDone)
        }
        if (groups == null || shown == null) return KidsNote(stringResource(if (own) R.string.kids_live_own else R.string.kids_live_none))
        Row(Modifier.weight(1f).padding(bottom = 24.dp), Arrangement.spacedBy(18.dp)) {
            val column = Modifier.fillMaxHeight().background(KidsLook.Card, RoundedCornerShape(16.dp))
            if (query.isBlank()) LazyColumn(column.width(250.dp), contentPadding = PaddingValues(6.dp)) {
                items(groups, key = { it.name }) { g ->
                    val n = remember(g, live) { g.channels.count { it.key in live } }
                    KidsRow(
                        g.name.ifBlank { stringResource(R.string.kids_live_other) }, stringResource(R.string.kids_live_count, n, g.channels.size),
                        if (g === groups.first()) Modifier.focusRequester(first) else Modifier, marked = g === shown, onFocus = { group = g.name }
                    ) { group = g.name }
                }
            }
            val n = remember(shown, live) { shown.channels.count { it.key in live } }
            LazyColumn(column.weight(1f), contentPadding = PaddingValues(6.dp)) {
                item(key = "all") {
                    KidsPick(
                        stringResource(R.string.kids_live_all, shown.name.ifBlank { stringResource(R.string.kids_live_other) }), stringResource(R.string.kids_live_all_note),
                        if (n == 0) false else if (n == shown.channels.size) true else null
                    ) { shown.channels.mapTo(HashSet()) { it.key }.let { keys -> onChange(if (n == keys.size && n > 0) live - keys else live + keys) } }
                }
                items(shown.channels, key = { it.key }) { c ->
                    KidsPick(c.name, null, c.key in live, start = {
                        AsyncImage(c.logo, null, Modifier.size(58.dp, 34.dp).background(Color(0xFF222226), RoundedCornerShape(6.dp)).padding(3.dp), contentScale = ContentScale.Fit)
                    }) { onChange(if (c.key in live) live - c.key else live + c.key) }
                }
            }
        }
    }
    if (find) TextInputDialog(stringResource(R.string.kids_live_search), query, "", stringResource(R.string.kids_done), onDismiss = { find = false }, onConfirm = { query = it; find = false })
}

@Composable
private fun KidsTube(name: String, state: KidsTubeState, picked: List<KidsTubeChannel>, onSearch: (String) -> Unit, onDone: () -> Unit, onFlip: (KidsTubeChannel) -> Unit) {
    var find by remember { mutableStateOf(false) }
    // The picked ones first, as they were when the page opened, so a line doesn't move while it is pressed.
    val before = remember { picked }
    val list = state.found ?: (before + state.following.filter { f -> before.none { it.id == f.id } })
    KidsList(
        stringResource(R.string.kids_tube_for, name),
        stringResource(if (state.failed) R.string.kids_tube_failed else if (state.found == null && list.isEmpty() && !state.busy) R.string.kids_tube_empty else R.string.kids_tube_about, name),
        state.busy, onDone, top = {
            if (state.found != null) KidsButton(stringResource(R.string.kids_tube_followed)) { onSearch("") }
            KidsButton(stringResource(R.string.kids_tube_search)) { find = true }
        }
    ) { first ->
        items(list, key = { it.id }) { c ->
            KidsPick(c.name, null, picked.any { it.id == c.id }, if (c === list.first()) Modifier.focusRequester(first) else Modifier, start = {
                AsyncImage(c.image, null, Modifier.size(36.dp).clip(CircleShape).background(KidsLook.Raised), contentScale = ContentScale.Crop)
            }) { onFlip(c) }
        }
    }
    if (find) TextInputDialog(stringResource(R.string.kids_tube_search), "", "", stringResource(R.string.kids_tube_go), onDismiss = { find = false }, onConfirm = { find = false; onSearch(it) })
}

@Composable
internal fun KidsList(
    title: String, note: String, busy: Boolean, onDone: () -> Unit, top: @Composable () -> Unit = {}, rows: androidx.compose.foundation.lazy.LazyListScope.(first: FocusRequester) -> Unit
) = Column(Modifier.fillMaxSize().padding(horizontal = 48.dp).padding(top = 28.dp)) {
    val first = remember { FocusRequester() }
    val done = remember { FocusRequester() }
    LaunchedEffect(busy) {
        repeat(3) { withFrameNanos { } }
        val landed = !busy && runCatching { first.requestFocus() }.isSuccess
        if (!landed) runCatching { done.requestFocus() }
    }
    Row(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        KidsHeading(title, Modifier.weight(1f))
        top()
        KidsButton(stringResource(R.string.kids_done), Modifier.focusRequester(done), onClick = onDone)
    }
    KidsNote(note, Modifier.padding(bottom = 12.dp))
    if (busy) Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { com.nuvio.tv.ui.components.LoadingIndicator() }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().background(KidsLook.Card, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)), contentPadding = PaddingValues(start = 6.dp, top = 6.dp, end = 6.dp, bottom = 30.dp)) { rows(first) }
}
