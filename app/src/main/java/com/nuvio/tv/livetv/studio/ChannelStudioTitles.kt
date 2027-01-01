package com.nuvio.tv.livetv.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.community.PillFill
import com.nuvio.tv.livetv.community.pillRing
import com.nuvio.tv.livetv.community.ringColor
import com.nuvio.tv.livetv.community.upTo
import com.nuvio.tv.livetv.data.ChannelSources
import com.nuvio.tv.livetv.data.CustomChannelDef
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.LiveTextField
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.uiText
import kotlinx.coroutines.delay

@Composable
internal fun StudioGrid(s: ChannelStudioState, ids: List<String>, columns: Int = if (s.watch.on) 4 else COLUMNS, tile: @Composable (Int) -> Unit) {
    val state = rememberLazyGridState((ids.indexOf(s.want) - columns).coerceAtLeast(0) / columns * columns)
    LaunchedEffect(s.want, ids) {
        val index = ids.indexOf(s.want)
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index }) state.scrollToItem(index / columns * columns)
    }
    LazyVerticalGrid(
        GridCells.Fixed(columns), Modifier.fillMaxSize(), state, PaddingValues(7.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp), verticalArrangement = Arrangement.spacedBy(14.dp)
    ) { items(ids.size, key = { ids[it] }) { tile(it) } }
}

private const val COLUMNS = 7

@Composable
internal fun TitlesTab(s: ChannelStudioState, vm: ChannelStudioViewModel, actions: StudioActions, use24h: Boolean) {
    val catalog by vm.catalogTitles.collectAsState()
    val posters = remember(catalog) { catalog.associate { it.studioKey() to it.poster } }
    val def = s.def
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp).upTo(s) { "tab-${s.tab}" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            var focused by remember { mutableStateOf(false) }
            Row(
                Modifier.weight(1f).studioFocus(s, "find").pillRing(focused, ringColor()).background(PillFill, CircleShape).border(1.dp, Color.White.copy(alpha = .17f), CircleShape)
                    .onFocusChanged { focused = it.isFocused }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { s.openSearch(forSlot = false) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                StudioIcon(Icons.Default.Search, Color(0xFFE4E6E9))
                LiveText(uiText("Search for a show or movie to add"), color = NuvioTheme.colors.TextSecondary, size = 14.sp)
            }
            StudioHint(uiText("Any time order"), maxLines = 1)
            StudioChoices(s, "order", listOf("Shuffle", "In order"), if (def.shuffle) "Shuffle" else "In order") {
                s.def = s.def.copy(shuffle = it == "Shuffle")
            }
        }
        val keys = def.titleKeys
        StudioGrid(s, keys.map { "t-$it" }) { i ->
            val key = keys[i]
            LaunchedEffect(key) { actions.load(key) }
            val titleName = studioTitleName(s, key)
            StudioTile(s, "t-$key", titleName, def.statusOf(key, use24h), s.titles[key]?.poster ?: posters[key]) {
                actions.open(key, titleName) { s.menu = it }
            }
        }
    }
}

@Composable
private fun CustomChannelDef.statusOf(key: String, use24h: Boolean): String {
    val slots = plan.slots.filter { it.what == key }
    return when {
        slots.isNotEmpty() -> "${minuteText(slots[0].atMinute, use24h)}, ${daysDisplay(slots[0].days)}" +
            if (slots.size > 1) " +${slots.size - 1}" else ""
        playsAnyTime(key) -> uiText("Any time")
        else -> uiText("Not scheduled yet")
    }
}

@Composable
internal fun SearchPage(s: ChannelStudioState, vm: ChannelStudioViewModel, actions: StudioActions) {
    val catalog by vm.catalogTitles.collectAsState()
    val query = s.query.trim()
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        if (query.length < 2) { searching = false; return@LaunchedEffect }
        if (s.searched == query) return@LaunchedEffect
        searching = true
        delay(450)
        s.results = emptyList()
        vm.search(query).collect { s.results = it }
        s.searched = query
        searching = false
    }
    val shown = (if (query.length < 2) catalog.take(120) else s.results)
        .filter { s.kind == "All" || (s.kind == "Shows") == it.isShow }
    val here = s.def.titleKeys.toSet()

    LiveText(
        if (s.searchingForSlot) uiText("What plays in this time slot") else uiText("Add to %1\$s", s.def.name),
        Modifier.padding(bottom = 10.dp), size = 22.sp, weight = FontWeight.SemiBold
    )
    Box(Modifier.downTo(s) { "kind-${s.kind}" }.studioFocus(s, "query")) {
        LiveTextField(value = s.query, onValueChange = { s.query = it }, hint = uiText("Search for a show or movie"))
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).focusGroup(),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StudioChoices(s, "kind", listOf("All", "Shows", "Movies"), s.kind) { s.kind = it }
        StudioHint(
            when {
                query.length < 2 -> uiText("From your catalogs")
                searching && shown.isEmpty() -> uiText("Searching\u2026")
                shown.isEmpty() -> uiText("Nothing found for \u201C%1\$s\u201D. Check the spelling or try fewer words.", query)
                else -> if (shown.size == 1) uiText("%1\$d result", shown.size) else uiText("%1\$d results", shown.size)
            }
        )
    }
    StudioGrid(s, shown.map { "sr-${it.studioKey()}" }) { i ->
        val item = shown[i]
        val key = item.studioKey()
        StudioTile(
            s, "sr-$key", item.name,
            when {
                s.loadingKey == key -> uiText("Loading\u2026")
                key in here -> uiText("On this channel")
                else -> listOfNotNull(if (item.isShow) uiText("Show") else uiText("Movie"), item.releaseInfo?.takeIf { it.isNotBlank() }).joinToString(", ")
            },
            item.poster
        ) {
            actions.open(key, item.name) { title ->
                if (s.searchingForSlot) s.slotPlays(title.key, title) else s.menu = title
            }
        }
    }
}

@Composable
internal fun ColumnScope.EpisodesPage(s: ChannelStudioState, actions: StudioActions) {
    val title = s.episodesOf ?: return
    val key = title.key
    val def = s.def
    val seasons = remember(title) { title.entries.groupBy { it.season ?: 0 }.toSortedMap() }
    val mine = def.entries.filter { it.titleKey == key }
    // A value, not a function: the lists below are only drawn again when a value they use changes.
    val picked: Set<String> = remember(title, mine) {
        title.entries.filter { video -> mine.any { sameVideo(it, video) } }.mapTo(HashSet()) { it.videoId }
    }
    val openSeason = remember { FocusRequester() }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).focusGroup(),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StudioPoster(title.poster, title.name, Modifier.width(28.dp), named = false)
        Column(Modifier.weight(1f)) {
            LiveText(title.name, size = 22.sp, weight = FontWeight.SemiBold)
            StudioHint(uiText("%1\$d of %2\$d episodes picked", mine.size, title.entries.size), maxLines = 1)
        }
        StudioButton(s, "src", uiText("Source")) {
            s.pick = StudioPick(key, title.name, mine.firstOrNull() ?: title.entries.first())
        }
        if (def.titleKeys.size > 1) StudioButton(s, "rm", uiText("Remove show")) { s.removeTitle(key) }
        StudioButton(s, "done", uiText("Done")) { s.back() }
    }
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        StudioPanel(Modifier.width(if (s.watch.on) 210.dp else 250.dp).fillMaxHeight()) {
            StudioList(s, listOf("s-all") + seasons.keys.map { "s-$it" }, Modifier.fillMaxSize().entersOn(openSeason)) {
                item("s-all") {
                    val all = picked.size >= title.entries.size
                    StudioRow(
                        s, "s-all", stringResource(R.string.studio_all_seasons), value = stringResource(if (all) R.string.studio_deselect_all else R.string.studio_select_all),
                        lead = { StudioTick(if (all) true else if (picked.isNotEmpty()) null else false, it) }
                    ) { s.def = s.def.withVideos(title, title.entries, on = !all) }
                }
                items(seasons.keys.toList(), key = { it }) { season ->
                    val videos = seasons.getValue(season)
                    val count = videos.count { it.videoId in picked }
                    val all = count == videos.size
                    StudioRow(
                        s, "s-$season", uiText("Season %1\$d", season), value = if (all) uiText("All") else if (count == 0) uiText("None") else "$count",
                        modifier = if (s.season == season) Modifier.focusRequester(openSeason) else Modifier,
                        selected = s.season == season, onFocus = { s.season = season },
                        lead = { StudioTick(if (all) true else if (count > 0) null else false, it) }
                    ) { s.def = s.def.withVideos(title, videos, on = !all) }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            val videos = seasons[s.season].orEmpty()
            // One list per season, so each starts at its top.
            androidx.compose.runtime.key(s.season) {
                StudioList(s, videos.map { "e-${it.videoId}" }, Modifier.fillMaxWidth().weight(1f)) {
                    items(videos, key = { it.videoId }) { video ->
                        val on = video.videoId in picked
                        val pinKey = ChannelSources.episodeKey(key, video.season, video.episode)
                        StudioRow(
                            s, "e-${video.videoId}", if (video.title.isBlank()) uiText("Episode %1\$d", video.episode) else video.title,
                            sub = def.sources.pins[pinKey]?.label, value = studioLengthText(video.durationMs),
                            onHold = { s.pick = StudioPick(pinKey, "${title.name}, S${video.season} E${video.episode}", video) },
                            lead = { focused ->
                                StudioTick(on, focused)
                                LiveText(
                                    "E${video.episode}", Modifier.padding(start = 10.dp).widthIn(min = 30.dp),
                                    color = com.nuvio.tv.livetv.ui.focusedSecondaryTextColor(focused), size = 13.sp
                                )
                            }
                        ) { s.def = s.def.withVideos(title, listOf(video), on = !on) }
                    }
                }
            }
            StudioHint(uiText("OK picks an episode. Hold OK to choose its source."), Modifier.padding(start = 10.dp, top = 8.dp), maxLines = 1)
        }
    }
}

@Composable
internal fun SourcesTab(s: ChannelStudioState, vm: ChannelStudioViewModel, actions: StudioActions) {
    val def = s.def
    val catalog by vm.catalogTitles.collectAsState()
    val posters = remember(catalog) { catalog.associate { it.studioKey() to it.poster } }
    val keys = listOf(ChannelStudioState.WHOLE_CHANNEL) + def.titleKeys
    val open = s.sourceKey.takeIf { it in keys } ?: ChannelStudioState.WHOLE_CHANNEL
    val openRow = remember { FocusRequester() }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        StudioList(s, keys.map { "p-$it" }, Modifier.width(if (s.watch.on) 210.dp else 320.dp).fillMaxHeight().entersOn(openRow)) {
            items(keys, key = { it }) { key ->
                val whole = key == ChannelStudioState.WHOLE_CHANNEL
                if (!whole) LaunchedEffect(key) { actions.load(key) }
                val first = {
                    s.sourceKey = key
                    s.focusOn(if (whole) "r-auto" else "src-none")
                }
                StudioRow(
                    s, "p-$key", if (whole) uiText("Whole channel") else studioTitleName(s, key),
                    if (whole) uiText(if (def.sources.own) "My rules" else "Automatic") else (def.sources.pins[key]?.label ?: uiText("Follows the channel")),
                    modifier = (if (open == key) Modifier.focusRequester(openRow) else Modifier).then(if (whole) Modifier.upTo(s) { "tab-${s.tab}" } else Modifier),
                    selected = open == key, onFocus = { s.sourceKey = key },
                    lead = if (whole) null else { _ ->
                        StudioPoster(s.titles[key]?.poster ?: posters[key], "", Modifier.width(24.dp), named = false)
                    },
                    onClick = first
                )
            }
        }
        StudioPanel(Modifier.weight(1f).fillMaxHeight()) {
            if (open == ChannelStudioState.WHOLE_CHANNEL) ChannelRules(s, vm) else {
                val show = open.startsWith("series:")
                StudioHeading(studioTitleName(s, open))
                StudioHint(
                    uiText(if (show) "Every episode looks for this kind of release first. If it's missing, the channel's rule decides."
                    else "If this isn't there, the channel's rule decides."),
                    Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp)
                )
                val audioOverride = def.sources.titleAudioLanguage(open)
                val audioValue = when (audioOverride) {
                    null -> stringResource(R.string.channel_studio_audio_use_channel)
                    ChannelSources.AUDIO_ORIGINAL -> stringResource(R.string.channel_studio_audio_original)
                    else -> channelStudioAudioLanguageLabel(audioOverride)
                }
                StudioRow(
                    s, "src-lang", stringResource(R.string.channel_studio_audio_language),
                    sub = stringResource(R.string.channel_studio_audio_title_help),
                    value = audioValue, opens = true
                ) { s.audioLanguagePicker = open }
                StudioHint(stringResource(R.string.studio_release), Modifier.padding(start = 10.dp, top = 8.dp, bottom = 3.dp))
                androidx.compose.runtime.key(open) {
                    ReleaseList(s, vm, StudioPick(open, studioTitleName(s, open), def.entries.first { it.titleKey == open }), "src") {}
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ChannelRules(s: ChannelStudioState, vm: ChannelStudioViewModel) {
    val installed by vm.sourceAddons.collectAsState()
    val rules = s.def.sources
    val other = ChannelSources.EVERYTHING_ELSE
    // Add-ons installed since the order was made come in before "everything else".
    val order = remember(rules.order, installed) {
        val saved = rules.order.filter { it == other || it in installed }
        val added = installed.filter { it !in saved }
        if (other in saved) saved.flatMap { if (it == other) added + it else listOf(it) } else saved + added + other
    }
    fun set(change: ChannelSources.() -> ChannelSources) { s.def = s.def.copy(sources = s.def.sources.change()) }
    StudioHeading(uiText("Where videos come from"), Modifier.padding(bottom = 6.dp))
    val ids = listOf("r-auto", "r-own", "r-lang") +
        (if (rules.own) listOf("lab") + order.map { "ao-$it" } + listOf("lab2", "r-q", "r-s", "r-n") else emptyList())
    StudioList(s, ids, Modifier.fillMaxWidth().weight(1f)) {
        item("r-auto") {
            StudioRow(s, "r-auto", uiText("Automatic"), uiText("Finds the best working source"), lead = { StudioTick(!rules.own, it, round = true) }) {
                set { copy(own = false) }
            }
        }
        item("r-own") {
            StudioRow(s, "r-own", uiText("My rules"), uiText("Only sources you allow"), lead = { StudioTick(rules.own, it, round = true) }) {
                set { copy(own = true, order = order) }
            }
        }
        item("r-lang") {
            StudioRow(
                s, "r-lang", stringResource(R.string.channel_studio_audio_language),
                sub = stringResource(R.string.channel_studio_audio_help),
                value = channelStudioAudioLanguageLabel(rules.audioLanguage),
                opens = true
            ) { s.audioLanguagePicker = ChannelStudioState.WHOLE_CHANNEL }
        }
        if (rules.own) {
            item("lab") { StudioHint(uiText("Add-ons, first to last. Hold OK to move one up."), Modifier.padding(start = 10.dp, top = 8.dp, bottom = 3.dp)) }
            items(order, key = { "ao-$it" }) { name ->
                val on = name !in rules.off
                val place = order.filter { it !in rules.off }.indexOf(name) + 1
                StudioRow(
                    s, "ao-$name", if (name == other) uiText("Everything else") else name,
                    if (name == other) uiText("Plugins, and add-ons you install later") else null,
                    value = if (on) "$place" else uiText("Off"), lead = { StudioTick(on, it) },
                    onHold = {
                        val at = order.indexOf(name)
                        if (at > 0) {
                            set { copy(order = order.toMutableList().apply { add(at - 1, removeAt(at)) }) }
                            s.focusOn("ao-$name")
                        }
                    }
                ) { set { copy(order = order, off = if (on) off + name else off - name) } }
            }
            item("lab2") { StudioHint(uiText("Limits"), Modifier.padding(start = 10.dp, top = 8.dp, bottom = 3.dp)) }
            item("r-q") {
                val steps = listOf(720, 1080, 0)
                StudioRow(s, "r-q", uiText("Best quality"), value = if (rules.maxHeight == 0) "4K" else "${rules.maxHeight}p") {
                    set { copy(maxHeight = steps[(steps.indexOf(maxHeight) + 1) % steps.size]) }
                }
            }
            item("r-s") {
                val steps = listOf(0, 2, 5, 10)
                StudioRow(s, "r-s", uiText("Largest file"), value = if (rules.maxGb == 0) uiText("No limit") else "${rules.maxGb} GB") {
                    set { copy(maxGb = steps[(steps.indexOf(maxGb) + 1) % steps.size]) }
                }
            }
            item("r-n") {
                StudioRow(s, "r-n", uiText("If nothing fits"), value = uiText(if (rules.skipWhenNone) "Skip to the next show" else "Pick automatically")) {
                    set { copy(skipWhenNone = !skipWhenNone) }
                }
            }
        }
    }
}
