package com.nuvio.tv.livetv.studio

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.domain.model.DebridStreamLanguage
import com.nuvio.tv.domain.model.SectionScales
import com.nuvio.tv.livetv.community.Community
import com.nuvio.tv.livetv.community.CommunityStart
import com.nuvio.tv.livetv.community.CommunityViewModel
import com.nuvio.tv.livetv.community.PillFill
import com.nuvio.tv.livetv.community.ShareChannelWindow
import com.nuvio.tv.livetv.community.pillRing
import com.nuvio.tv.livetv.community.ringColor
import com.nuvio.tv.livetv.data.ChannelPin
import com.nuvio.tv.livetv.data.ChannelSources
import com.nuvio.tv.livetv.data.CustomChannelDef
import com.nuvio.tv.livetv.record.LiveTvNotice
import com.nuvio.tv.livetv.ui.LiveDialog
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.TextInputDialog
import com.nuvio.tv.ui.scale.LocalSectionScales
import com.nuvio.tv.ui.scale.SectionScaleHost
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.uiText
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The advanced setup of a custom 24/7 channel, full screen: set times, titles and episodes,
 * sources, and a preview of each day. It opens with [initial], which may already differ from the
 * [saved] channel (null for a new one).
 */
@Composable
fun ChannelStudio(initial: CustomChannelDef, saved: CustomChannelDef?, onClose: () -> Unit) =
    ChannelStudio(initial, saved, hiltViewModel(), onClose = onClose)

@Composable
internal fun ChannelStudio(
    initial: CustomChannelDef, saved: CustomChannelDef?, vm: ChannelStudioViewModel,
    /** Off when the community itself opened this. */
    browse: Boolean = true,
    community: CommunityViewModel = hiltViewModel(),
    s: ChannelStudioState = remember(initial.id) { opened(initial, saved) }, onClose: () -> Unit
) {
    val settings by vm.settings.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val actions = remember(s, vm) { StudioActions(s, vm, scope, community, context, onClose) }

    Dialog(
        onDismissRequest = { if (!s.back()) onClose() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false
        )
    ) {
        com.nuvio.tv.livetv.ui.LiveLookHost(settings) {
            Box(Modifier.fillMaxSize().watchKeys(s).background(Color.Black)) {
                // A window of its own starts over at the screen's density: Live TV's sizes go on again here.
                SectionScaleHost(SectionScales.LIVE_TV) {
                    StudioArt(s)
                    Column(Modifier.fillMaxSize().padding(start = 38.dp, end = 38.dp, top = 23.dp, bottom = 20.dp)) {
                        when (s.screen) {
                            StudioScreen.MAIN -> MainPage(s, vm, actions, settings.use24HourClock, browse)
                            StudioScreen.SEARCH -> BesideVideo(s, vm, settings.use24HourClock) { SearchPage(s, vm, actions) }
                            StudioScreen.EPISODES -> BesideVideo(s, vm, settings.use24HourClock) { EpisodesPage(s, actions) }
                        }
                    }
                    StudioVideo(s, vm, settings)
                    s.notice?.let { StudioNotice(it, Modifier.align(Alignment.BottomCenter)) }
                }
            }
            StudioWatchHost(s, vm)
            StudioWatchCards(s, vm, actions, settings)
            s.menu?.let { TitleMenu(s, it, settings.use24HourClock) }
            s.pick?.let { ReleaseDialog(s, vm, it) }
            s.audioLanguagePicker?.let { AudioLanguageDialog(s, it) }
            if (s.askToSave) SaveDialog(s, actions, onClose)
            if (s.renaming) TextInputDialog(
                title = uiText("Channel name"), initial = s.def.name, hint = uiText("Channel name"), confirmLabel = uiText("OK"),
                onDismiss = { s.renaming = false; s.focusOn("name") },
                onConfirm = { s.rename(it); s.renaming = false; s.focusOn("name") }
            )
            s.sharing?.let { ShareChannelWindow(it, saved = true, vm = community, onClose = onClose) }
        }
    }

    if (s.community) Community(
        CommunityStart(), onClose = { s.community = false; s.focusOn("community") }, onLeave = onClose, unsaved = { s.changed && s.def.entries.isNotEmpty() }, vm = community
    )

    LaunchedEffect(s.want, s.watch.loading) {
        val wanted = s.want ?: return@LaunchedEffect
        if (s.watch.loading) return@LaunchedEffect
        delay(600)
        if (s.want == wanted) {
            val fallback = s.fallback()
            s.want = if (wanted == fallback) null else fallback
        }
    }
    LaunchedEffect(s.notice) {
        if (s.notice != null) { delay(2_800); s.notice = null }
    }
}

/** The page as it opens: on the day's first time slot. */
internal fun opened(initial: CustomChannelDef, saved: CustomChannelDef?) = ChannelStudioState(initial, saved).apply {
    val first = initial.plan.slots.filter { day in it.days }.minByOrNull { it.atMinute }
    focusOn(first?.let { "sl-${it.id}" } ?: "newslot")
}

/** What the page does that takes time. */
internal class StudioActions(
    private val s: ChannelStudioState,
    private val vm: ChannelStudioViewModel,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val community: CommunityViewModel,
    private val context: android.content.Context,
    private val onClose: () -> Unit
) {
    fun save() {
        if (s.saving) return
        if (s.def.entries.isEmpty()) { s.notice = "Add a show or movie first"; return }
        s.saving = true
        scope.launch {
            val saved = vm.save(s.def, s.isNew)
            s.saving = false
            if (saved) {
                if (community.asksAfterSave(s.def, s.isNew)) { s.sharing = s.def; return@launch }
                LiveTvNotice.show(uiText(context, "%1\$s saved", s.def.name))
                onClose()
            } else {
                s.notice = "The channel could not be saved. Try again."
            }
        }
    }

    /** Loads a title's details, then hands it to [then] unless something else was picked meanwhile. */
    fun open(key: String, name: String, then: (StudioTitle) -> Unit) {
        s.titles[key]?.let { then(it); return }
        if (s.loadingKey == key) return
        s.loadingKey = key
        scope.launch {
            val title = vm.title(key.substringBefore(':'), key.substringAfter(':'))
            if (title != null) { s.titles[title.key] = title; s.titles[key] = title }
            if (s.loadingKey != key) return@launch
            s.loadingKey = null
            val known = title ?: s.titleOf(key).takeIf { it.entries.isNotEmpty() }
            if (known != null) then(known) else s.notice = uiText(context, "Couldn't load %1\$s. Try again.", name)
        }
    }

    /** Fills in a title's poster and episodes quietly. */
    suspend fun load(key: String) {
        if (key in s.titles) return
        vm.title(key.substringBefore(':'), key.substringAfter(':'))?.let { s.titles[key] = it }
    }
}

/** The picture at the top of the page. It fades into the black under it, and stays clear of a video. */
@Composable
private fun StudioArt(s: ChannelStudioState) {
    val bright = s.screen == StudioScreen.MAIN && s.tab == StudioTab.SLOTS && s.slot == null
    val shine by animateFloatAsState(if (bright) 1f else .24f, tween(300), label = "art")
    val beside = s.watch.on
    Box(Modifier.padding(end = if (beside) WATCH_WIDTH + 50.dp else 0.dp).fillMaxWidth().height(345.dp)) {
        Crossfade(s.pictureOf(s.artKey()), Modifier.fillMaxSize(), tween(500), label = "picture") { url ->
            if (url != null) AsyncImage(url, null, Modifier.fillMaxSize().graphicsLayer { alpha = shine }, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -.56f))
        }
        Box(Modifier.fillMaxWidth().height(346.dp).drawBehind {
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = .72f), .26f to Color.Transparent))
            drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = .88f), .42f to Color.Black.copy(alpha = .5f), .7f to Color.Transparent))
            if (beside) drawRect(Brush.horizontalGradient(.8f to Color.Transparent, 1f to Color.Black))
            drawRect(Brush.verticalGradient(.45f to Color.Transparent, .97f to Color.Black, 1f to Color.Black))
        })
    }
}

@Composable
private fun ColumnScope.MainPage(s: ChannelStudioState, vm: ChannelStudioViewModel, actions: StudioActions, use24h: Boolean, browse: Boolean) {
    val free = s.slot == null
    Row(
        Modifier.fillMaxWidth().padding(bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioItem(s, "name", Modifier.weight(1f, fill = false).widthIn(max = 220.dp).offset(x = (-8).dp), enabled = free, onClick = { s.renaming = true }) { _, text ->
            Row(
                Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiveText(s.def.name, Modifier.weight(1f, fill = false), color = text, size = 21.sp, weight = FontWeight.SemiBold)
                StudioIcon(Icons.Default.Edit, text, 14.dp)
            }
        }
        val picked = remember { FocusRequester() }
        Row(Modifier.downTo(s, s::firstOfTab).entersOn(picked), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            StudioTab.entries.forEach { tab ->
                val on = s.tab == tab
                StudioButton(
                    s, "tab-$tab", uiText(tab.label), if (on) Modifier.focusRequester(picked) else Modifier,
                    on = on, bare = true, enabled = free, onFocus = { s.tab = tab }, onClick = { s.tab = tab }
                )
            }
        }
        }
        val hasTv by vm.hasTv.collectAsState()
        if (browse) SideButton(s, "community", stringResource(R.string.community_browse), Icons.Default.People) { s.community = true }
        SideButton(s, "watch", uiText("Watch while you build"), Icons.Default.Tv) { s.openWatch(hasTv) }
        StudioButton(s, "save", uiText(if (s.saving) "Saving" else "Save"), enabled = free, onClick = actions::save)
    }
    Row(
        Modifier.weight(1f).fillMaxWidth().onPlaced { s.watch.top = it.positionInParent().y.roundToInt() },
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(Modifier.weight(1f).fillMaxHeight().padding(top = if (s.tab == StudioTab.SLOTS && free) 0.dp else 6.dp)) {
            when (s.tab) {
                StudioTab.SLOTS -> SlotsTab(s, vm, actions, use24h)
                StudioTab.TITLES -> TitlesTab(s, vm, actions, use24h)
                StudioTab.SOURCES -> SourcesTab(s, vm, actions)
                StudioTab.PREVIEW -> PreviewTab(s, vm, use24h)
            }
        }
        if (s.watch.on) WatchSide(s, vm, use24h)
    }
}

/** An icon that opens up to show its name while it is highlighted, like the buttons beside the guide. */
@Composable
private fun SideButton(s: ChannelStudioState, id: String, label: String, icon: ImageVector, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.studioFocus(s, id).height(32.dp).pillRing(focused, ringColor()).background(PillFill, CircleShape).border(1.dp, Color.White.copy(alpha = .17f), CircleShape)
            .onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        StudioIcon(icon, Color(0xFFE4E6E9), 16.dp)
        if (focused) LiveText(label, color = Color(0xFFE4E6E9), size = 13.sp, weight = FontWeight.SemiBold)
    }
}

/** A page of the builder, with the video kept where it is on the others. */
@Composable
private fun ColumnScope.BesideVideo(s: ChannelStudioState, vm: ChannelStudioViewModel, use24h: Boolean, page: @Composable ColumnScope.() -> Unit) {
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), content = page)
        if (s.watch.on) Box(Modifier.padding(top = with(LocalDensity.current) { s.watch.top.toDp() })) { WatchSide(s, vm, use24h) }
    }
}

@Composable
internal fun StudioNotice(text: String, modifier: Modifier) {
    Box(
        modifier.padding(bottom = 24.dp).clip(StudioButtonShape).background(NuvioTheme.colors.TextPrimary)
            .padding(horizontal = 18.dp, vertical = 9.dp)
    ) { LiveText(uiText(text), color = Color.Black, size = 14.sp, weight = FontWeight.SemiBold) }
}

/** A small window over the page, in Live TV's sizes. */
@Composable
internal fun StudioDialog(title: String, sub: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val factor = LocalSectionScales.current[SectionScales.LIVE_TV]?.uiFactor ?: 1f
    LiveDialog(onDismiss = onDismiss, width = 460.dp * factor, pad = 14.dp) {
        SectionScaleHost(SectionScales.LIVE_TV) {
            Column {
                StudioHeading(title, Modifier.padding(top = 2.dp))
                if (sub.isNotBlank()) StudioHint(sub, Modifier.padding(start = 10.dp, end = 10.dp, top = 2.dp))
                Spacer(Modifier.height(8.dp))
                content()
            }
        }
    }
}

@Composable
internal fun channelStudioAudioLanguageLabel(code: String?): String {
    val normalized = DirectDebridStreamFilter.normalizedLanguageCode(code)
        ?: return stringResource(R.string.channel_studio_audio_original)
    return DebridStreamLanguage.entries.firstOrNull { it.code == normalized }?.label ?: normalized
}

@Composable
private fun AudioLanguageDialog(s: ChannelStudioState, key: String) {
    val whole = key == ChannelStudioState.WHOLE_CHANNEL
    val options = ArrayList<Pair<String?, String>>()
    if (!whole) options += null to stringResource(R.string.channel_studio_audio_use_channel)
    options += "" to stringResource(R.string.channel_studio_audio_original)
    DebridStreamLanguage.entries.forEach {
        if (it != DebridStreamLanguage.MULTI && it != DebridStreamLanguage.UNKNOWN) options += it.code to it.label
    }
    val current = if (whole) s.def.sources.audioLanguage.ifBlank { "" } else s.def.sources.titleAudioLanguage(key)
    val selectedIndex = options.indexOfFirst { (value, _) ->
        when (value) {
            null -> current == null
            "" -> current == "" || current == ChannelSources.AUDIO_ORIGINAL
            else -> current == value
        }
    }.coerceAtLeast(0)
    val ids = options.mapIndexed { i, (value, _) -> "audio-$i-${value ?: "channel"}" }
    val opener = remember { s.focused }
    fun close() {
        s.audioLanguagePicker = null
        opener?.let(s::focusOn) ?: s.focusOn(if (whole) "r-lang" else "src-lang")
    }
    StudioDialog(
        stringResource(R.string.channel_studio_audio_language),
        if (whole) s.def.name else studioTitleName(s, key),
        ::close
    ) {
        StudioHint(
            stringResource(if (whole) R.string.channel_studio_audio_help else R.string.channel_studio_audio_title_help),
            Modifier.padding(start = 10.dp, end = 10.dp, bottom = 6.dp)
        )
        StudioList(s, ids, Modifier.heightIn(max = 330.dp)) {
            items(options.size, key = { ids[it] }) { i ->
                val (value, label) = options[i]
                StudioRow(s, ids[i], label, lead = { StudioTick(i == selectedIndex, it, round = true) }) {
                    s.def = s.def.copy(
                        sources = if (whole) s.def.sources.withAudioLanguage(value)
                        else s.def.sources.withTitleAudioLanguage(key, value)
                    )
                    close()
                }
            }
        }
    }
    LaunchedEffect(Unit) { s.focusOn(ids[selectedIndex]) }
}

@Composable
private fun SaveDialog(s: ChannelStudioState, actions: StudioActions, onClose: () -> Unit) {
    fun stay() { s.askToSave = false }
    StudioDialog(uiText(if (s.isNew) "Save this channel?" else "Save your changes?"), s.def.name, ::stay) {
        StudioRow(s, "ask-save", uiText("Save")) { stay(); actions.save() }
        StudioRow(s, "ask-drop", uiText("Close without saving")) { stay(); onClose() }
        StudioRow(s, "ask-stay", uiText("Keep editing")) { stay() }
    }
    LaunchedEffect(Unit) { s.focusOn("ask-save") }
}

/** What can be done with a title: from the channel's own titles, or one just found. */
@Composable
private fun TitleMenu(s: ChannelStudioState, title: StudioTitle, use24h: Boolean) {
    val key = title.key
    val here = key in s.def.titleKeys
    val slots = s.def.plan.slots.filter { it.what == key }
    val anyTime = s.def.playsAnyTime(key)
    val picked = s.def.entries.count { it.titleKey == key }
    val seasons = title.entries.mapNotNull { it.season }.distinct().size
    val opener = remember { s.focused }
    val context = LocalContext.current
    val slotLineList = ArrayList<String>()
    slots.forEach { slot -> slotLineList.add("${minuteText(slot.atMinute, use24h)}, ${daysDisplay(slot.days)}") }
    val titleSub = if (title.isMovie) uiText("Movie, %1\$s", studioLengthText(title.entries.sumOf { it.durationMs }))
        else if (seasons == 1) uiText("Show, %1\$d season", seasons)
        else uiText("Show, %1\$d seasons", seasons)
    fun close() { s.menu = null; opener?.let(s::focusOn) }
    StudioDialog(
        title.name,
        titleSub,
        ::close
    ) {
        StudioRow(
            s, "m-slot", uiText(if (slots.isEmpty()) "Put in a time slot" else "Add another time slot"),
            sub = if (slots.isEmpty()) uiText("Pick the time and days it plays")
            else uiText("Plays at %1\$s", slotLineList.joinToString("; ")),
            opens = true, lead = { StudioIcon(Icons.Default.Add, com.nuvio.tv.livetv.ui.focusedTextColor(it)) }
        ) { s.newSlot(title) }
        StudioRow(
            s, "m-any", uiText("Play any time"), uiText("Mixed in whenever no time slot is on"),
            lead = { StudioTick(anyTime, it) }
        ) {
            if (here) s.def = s.def.withAnyTime(key, !anyTime)
            else {
                s.def = s.def.withTitle(title, slotOnly = false)
                s.titles[key] = title
                s.notice = uiText(context, "%1\$s added", title.name)
                close()
            }
        }
        if (!title.isMovie) StudioRow(
            s, "m-eps", uiText("Choose episodes"),
            value = if (here) uiText("%1\$d of %2\$d", picked, title.entries.size) else uiText("All %1\$d", title.entries.size), opens = true
        ) {
            if (!here) s.def = s.def.withTitle(title, slotOnly = false)
            s.focused = opener
            s.openEpisodes(title)
        }
        if (here) {
            StudioRow(s, "m-src", uiText("Source"), value = s.def.sources.pins[key]?.label ?: uiText("Follows the channel"), opens = true) {
                s.menu = null
                s.focused = opener
                s.pick = StudioPick(key, title.name, s.def.entries.first { it.titleKey == key })
            }
            if (s.def.titleKeys.size > 1) StudioRow(s, "m-rm", uiText("Remove from this channel")) { s.removeTitle(key) }
        }
    }
    LaunchedEffect(Unit) { s.focusOn("m-slot") }
}

@Composable
private fun ReleaseDialog(s: ChannelStudioState, vm: ChannelStudioViewModel, pick: StudioPick) {
    val opener = remember { s.focused }
    fun close() { s.pick = null; opener?.let(s::focusOn) }
    StudioDialog(pick.heading, uiText("If this isn't there, the channel's rule decides."), ::close) {
        Box(Modifier.heightIn(max = 330.dp)) { ReleaseList(s, vm, pick, "k", onPicked = ::close) }
    }
    LaunchedEffect(Unit) { s.focusOn("k-none") }
}

/** The kinds of release found for a title, one of which can be picked. */
@Composable
internal fun ReleaseList(
    s: ChannelStudioState, vm: ChannelStudioViewModel, pick: StudioPick, prefix: String,
    /** Plays the picked release (null: the best one) instead of keeping it for the channel. */
    onPlay: ((ChannelPin?) -> Unit)? = null,
    onPicked: () -> Unit
) {
    val video = pick.sample.videoId
    val found = s.releases[video]
    val searching = remember(video) { androidx.compose.runtime.mutableStateOf(found == null) }
    LaunchedEffect(video) {
        if (s.releases[video] != null) return@LaunchedEffect
        // Moving down the list of titles passes over many: only one that is stayed on is looked up.
        delay(500)
        runCatching { vm.releases(pick.sample).collect { s.releases[video] = it } }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        searching.value = false
    }
    val current = if (onPlay != null) null else s.def.sources.pins[pick.pinKey]
    val shown = found.orEmpty().let { list ->
        if (current == null || list.any { it.pin.label == current.label }) list else listOf(StudioRelease(current, 0L)) + list
    }
    val addons = shown.map { it.pin.addon }.distinct()
    var chosen by remember(video) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val only = chosen?.takeIf { it in addons }
    val pickedAddon = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth()) {
    if (addons.size > 1) LazyRow(
        Modifier.fillMaxWidth().entersOn(pickedAddon), contentPadding = PaddingValues(6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(listOf<String?>(null) + addons, key = { it ?: "" }) { addon ->
            val on = addon == only
            StudioButton(
                s, "$prefix-addon-${addon.orEmpty()}", addon ?: uiText("All"), if (on) Modifier.focusRequester(pickedAddon) else Modifier,
                on = on, onClick = { chosen = addon }
            )
        }
    }
    LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item("none") {
            if (onPlay != null) StudioRow(s, "$prefix-none", uiText("Play best"), uiText("Picks the best source that works"), lead = {
                StudioIcon(Icons.Default.PlayArrow, com.nuvio.tv.livetv.ui.focusedTextColor(it))
            }) { onPlay(null) }
            else StudioRow(s, "$prefix-none", uiText("Follow the channel"), uiText("Uses the channel's own rule"), lead = { StudioTick(current == null, it, round = true) }) {
                s.def = s.def.copy(sources = s.def.sources.copy(pins = s.def.sources.pins - pick.pinKey))
                onPicked()
            }
        }
        items(shown.filter { only == null || it.pin.addon == only }, key = { it.pin.label }) { release ->
            StudioRow(
                s, "$prefix-${release.pin.label}", release.pin.label,
                sub = listOf(release.pin.addon.takeIf { only == null }.orEmpty(), release.detail)
                    .filter { it.isNotBlank() }.joinToString(", ").ifBlank { null },
                value = release.bytes.takeIf { it > 0 }?.let(::sizeText),
                tags = release.pin.traits,
                lead = if (onPlay != null) null else { f -> StudioTick(current?.label == release.pin.label, f, round = true) }
            ) {
                if (onPlay != null) { onPlay(release.pin); return@StudioRow }
                s.def = s.def.copy(sources = s.def.sources.copy(pins = s.def.sources.pins + (pick.pinKey to release.pin)))
                onPicked()
            }
        }
        if (searching.value || shown.isEmpty()) item("status") {
            StudioHint(
                uiText(if (searching.value) "Looking for sources\u2026" else "No sources found for this right now."),
                Modifier.padding(10.dp)
            )
        }
    }
    }
}

private fun sizeText(bytes: Long): String =
    if (bytes >= 1_000_000_000L) String.format(java.util.Locale.getDefault(), "%.1f GB", bytes / 1e9) else "${bytes / 1_000_000L} MB"
