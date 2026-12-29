package com.nuvio.tv.livetv.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import com.nuvio.tv.livetv.ui.drawGuideBackdrop
import com.nuvio.tv.livetv.ui.drawThemeGlow
import com.nuvio.tv.livetv.ui.liveCorner
import com.nuvio.tv.livetv.ui.rememberDelayedTrue
import com.nuvio.tv.livetv.ui.resolveBackdrop
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.SectionScales
import com.nuvio.tv.livetv.data.ChannelPin
import com.nuvio.tv.livetv.data.CustomChannelEntry
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.ui.KeepScreenAwake
import com.nuvio.tv.livetv.ui.LiveDialog
import com.nuvio.tv.livetv.ui.LivePlayerSurface
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.LiveTextField
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.livetv.ui.LiveVideoElsewhere
import com.nuvio.tv.livetv.ui.PauseLiveTvInBackground
import com.nuvio.tv.livetv.ui.focusedSecondaryTextColor
import com.nuvio.tv.livetv.ui.focusedTextColor
import com.nuvio.tv.livetv.ui.formatClock
import com.nuvio.tv.livetv.ui.guideSurface
import com.nuvio.tv.livetv.ui.guideSurfaceVariant
import com.nuvio.tv.ui.scale.LocalSectionScales
import com.nuvio.tv.ui.scale.SectionScaleHost
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.uiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The card open over the page while something to watch is picked. */
internal enum class WatchCard { CHOOSE, CHANNELS, TITLES, EPISODES, SOURCES }

/** A movie or an episode in the small player, and which release of it (null: the best that works). */
internal data class WatchTitle(val entry: CustomChannelEntry, val pin: ChannelPin?)

/** The video beside the page: Live TV or a title, while the channel is built. */
@Stable
internal class StudioWatch {
    var on by mutableStateOf(false)
    var card by mutableStateOf<WatchCard?>(null)

    /** What plays: one of these, never both. */
    var live by mutableStateOf<LiveChannel?>(null)
        private set
    var title by mutableStateOf<WatchTitle?>(null)
        private set
    /** Which source "Play best" is on; the next one is tried when one fails. */
    var attempt by mutableIntStateOf(0)

    /** The channels Channel up and down go through, and how one is started. */
    private var list: List<LiveChannel> = emptyList()
    private var tune: (LiveChannel) -> Unit = {}

    var group by mutableStateOf<String?>(null)
    var channelQuery by mutableStateOf("")
    /** The channel list is still being put together: the highlight waits for it. */
    var loading by mutableStateOf(false)
    var query by mutableStateOf("")
    var kind by mutableStateOf("All")
    var results by mutableStateOf<List<MetaPreview>>(emptyList())
    var searched by mutableStateOf("")
    /** The title being looked at, and the episode or movie whose sources are listed. */
    var picked by mutableStateOf<StudioTitle?>(null)
    var season by mutableIntStateOf(1)
    var entry by mutableStateOf<CustomChannelEntry?>(null)

    /** Where the picture sits on the page. */
    var place by mutableStateOf<Rect?>(null)
    /** How far down the page the picture starts, so that it stays there on every page. */
    var top by mutableIntStateOf(0)

    fun watch(channel: LiveChannel, among: List<LiveChannel>, tune: (LiveChannel) -> Unit) {
        list = among
        this.tune = tune
        title = null
        live = channel
        on = true
        card = null
        tune(channel)
    }

    /** What Live TV was already playing carries on here, untouched. */
    fun carryOn(channel: LiveChannel, among: List<LiveChannel>, tune: (LiveChannel) -> Unit) {
        list = among
        this.tune = tune
        live = channel
        on = true
    }

    fun watch(entry: CustomChannelEntry, pin: ChannelPin?) {
        live = null
        attempt = 0
        title = WatchTitle(entry, pin)
        on = true
        card = null
    }

    /** Channel up or down. False when no channel is on. */
    fun step(by: Int): Boolean {
        val now = live ?: return false
        if (list.isEmpty()) return true
        val at = list.indexOfFirst { it.key == now.key }
        val next = list[Math.floorMod((if (at < 0) 0 else at) + by, list.size)]
        live = next
        tune(next)
        return true
    }

    fun close() {
        on = false
        live = null
        title = null
        place = null
    }

    /** One step back inside the cards: the card to show next, or null to close them. */
    fun cardBefore(hasTv: Boolean): WatchCard? = when (card) {
        WatchCard.SOURCES -> if (picked?.isMovie == false) WatchCard.EPISODES else WatchCard.TITLES
        WatchCard.EPISODES -> WatchCard.TITLES
        WatchCard.TITLES, WatchCard.CHANNELS -> WatchCard.CHOOSE.takeIf { hasTv || on }
        else -> null
    }
}

internal fun ChannelStudioState.openWatch(hasTv: Boolean) {
    if (hasTv || watch.on) showWatchCard(WatchCard.CHOOSE) else showWatchCard(WatchCard.TITLES)
}

internal fun ChannelStudioState.showWatchCard(card: WatchCard?) {
    watch.card = card
    focusOn(watchFocus())
}

/** What gets the highlight first on the open card. */
internal fun ChannelStudioState.watchFocus(): String = when (watch.card) {
    null -> "watch"
    WatchCard.CHOOSE -> if (watch.title != null) "wt-mv" else "wt-tv"
    WatchCard.CHANNELS -> watch.live?.let { "c-${it.key}" } ?: "cg-${watch.group.orEmpty()}"
    WatchCard.TITLES -> watch.picked?.let { "wm-${it.key}" } ?: "wk-${watch.kind}"
    WatchCard.EPISODES -> watch.entry?.let { "we-${it.videoId}" } ?: "ws-${watch.season}"
    WatchCard.SOURCES -> "wr-none"
}

@Composable
private fun CustomChannelEntry.placeName(): String =
    if (season != null) listOf("S$season E$episode", title).filter { it.isNotBlank() }.joinToString(", ") else uiText("Movie")

/** Keeps the player going while the video is open, starts what was picked, and puts things back afterwards. */
@Composable
internal fun StudioWatchHost(s: ChannelStudioState, vm: ChannelStudioViewModel) {
    val w = s.watch
    val state by vm.playback.collectAsState()
    val alone = remember { !vm.player.inUse }
    // Outside Live TV nothing else pauses the video when the app is left.
    if (alone) PauseLiveTvInBackground(vm.player)
    else CarryOn(s, vm, hiltViewModel())
    KeepScreenAwake(w.on && (state.isPlaying || state.isBuffering) && !state.userPaused)
    LaunchedEffect(w.title, w.attempt) { w.title?.let { vm.play(it, w.attempt) } }
    // The best source did not work: the next one, a few times.
    LaunchedEffect(state.error) {
        val now = w.title ?: return@LaunchedEffect
        if (state.error == null || now.pin != null || w.attempt >= 3) return@LaunchedEffect
        delay(400)
        w.attempt++
    }
    if (w.on) DisposableEffect(Unit) {
        vm.player.attach()
        LiveVideoElsewhere.on = true
        onDispose {
            LiveVideoElsewhere.on = false
            vm.player.detach()
        }
    }
    val onLive = rememberUpdatedState(w.live != null)
    DisposableEffect(Unit) { onDispose { vm.leaveVideo(onLive.value, alone) } }
}

/** Opened from Live TV with something on: it keeps playing, now beside the page. */
@Composable
private fun CarryOn(s: ChannelStudioState, vm: ChannelStudioViewModel, live: LiveTvViewModel) {
    LaunchedEffect(Unit) {
        val state = vm.playback.value
        val playing = vm.player.playingChannel ?: return@LaunchedEffect
        if (state.channelKey == null || s.watch.on) return@LaunchedEffect
        s.watch.carryOn(live.channelByKey(state.channelKey) ?: playing, live.uiState.value.channels) { live.preview(it) }
    }
}

/** Sized and placed over the room left for the picture on the page. */
private fun Modifier.overPicture(w: StudioWatch): Modifier = layout { measurable, constraints ->
    val at = w.place ?: Rect.Zero
    val picture = measurable.measure(Constraints.fixed(at.width.roundToInt(), at.height.roundToInt()))
    layout(constraints.maxWidth, constraints.maxHeight) { picture.place(at.left.roundToInt(), at.top.roundToInt()) }
}

/** The picture itself, over the room left for it on the page. [glowHeight]: how far down the page's glow reaches. */
@Composable
internal fun StudioVideo(s: ChannelStudioState, vm: ChannelStudioViewModel, settings: LiveTvSettings, glowHeight: Float) {
    val w = s.watch
    if (!w.on || w.place == null) return
    val state by vm.playback.collectAsState()
    LivePlayerSurface(
        player = vm.player.player.takeIf { state.channelKey != null },
        subtitleAppearance = settings.subtitleAppearance,
        useSurfaceView = true,
        modifier = Modifier.overPicture(w),
        onAttached = { vm.player.onSurfaceAttached() }
    )
    PictureCorners(w, settings.guideBackdrop, glowHeight)
    // Only while there is no picture to look at.
    val failed = state.error != null && (w.title == null || w.title?.pin != null || w.attempt >= 3)
    val starting = rememberDelayedTrue(!failed && (state.isBuffering || state.channelKey == null), 1_200)
    if (failed || starting) Box(Modifier.overPicture(w).padding(14.dp), contentAlignment = Alignment.Center) {
        LiveText(if (failed) state.error.orEmpty() else uiText("Starting\u2026"), color = Color.White, size = 13.sp, maxLines = 3)
    }
}

/**
 * Rounded corners for the picture. A video layer can't be cut to a shape on most TVs, so its corners are
 * painted over with exactly what is behind them, as the guide does for its own preview.
 */
@Composable
private fun PictureCorners(w: StudioWatch, backdropKey: String, glowHeight: Float) {
    val backdrop = resolveBackdrop(backdropKey)
    val page = NuvioTheme.colors.Background
    val accent = NuvioTheme.colors.Secondary
    val glowTop = NuvioTheme.colors.BackgroundElevated
    val corner = with(LocalDensity.current) { liveCorner().toPx() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = constraints.maxWidth.toFloat()
        val high = constraints.maxHeight.toFloat()
        Canvas(Modifier.overPicture(w).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val at = w.place ?: return@Canvas
            translate(-at.left.roundToInt().toFloat(), -at.top.roundToInt().toFloat()) {
                drawRect(page, size = Size(wide, high))
                drawGuideBackdrop(backdrop, wide, high)
                drawThemeGlow(accent, glowTop, wide, glowHeight, backdrop)
            }
            drawRoundRect(Color.Black, cornerRadius = CornerRadius(corner, corner), blendMode = BlendMode.Clear)
        }
    }
}

/** Channel up and down change the channel in the small player, wherever the highlight is. */
internal fun Modifier.watchKeys(s: ChannelStudioState): Modifier = onPreviewKeyEvent { e ->
    val by = when (e.nativeKeyEvent.keyCode) {
        android.view.KeyEvent.KEYCODE_CHANNEL_UP -> 1
        android.view.KeyEvent.KEYCODE_CHANNEL_DOWN -> -1
        else -> 0
    }
    if (by == 0 || s.watch.live == null) false else {
        if (e.type == KeyEventType.KeyDown) s.watch.step(by)
        true
    }
}

/** The room for the picture at the top right, with the day under it. */
@Composable
internal fun WatchSide(s: ChannelStudioState, vm: ChannelStudioViewModel, use24h: Boolean) {
    val w = s.watch
    Column(Modifier.width(WATCH_WIDTH).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Only to look at: the highlight stays with the channel being built.
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(liveCorner())).background(Color.Black)
                .onGloballyPositioned { w.place = it.boundsInRoot() }
        )
        StudioPanel(Modifier.fillMaxWidth().weight(1f)) {
            val def = s.working()
            val plan by produceState<StudioDay?>(null, def, s.day) { value = vm.day(def, s.day) }
            val slot = (s.slot?.id ?: s.focused?.takeIf { it.startsWith("sl-") }?.removePrefix("sl-"))
                .takeIf { s.tab == StudioTab.SLOTS && s.screen == StudioScreen.MAIN }
            DaySummary(s, vm, plan, def.plan.slots.firstOrNull { it.id == slot }, use24h)
        }
    }
}

internal val WATCH_WIDTH = 282.dp

// ==================================================================== the cards

@Composable
internal fun StudioWatchCards(s: ChannelStudioState, vm: ChannelStudioViewModel, actions: StudioActions, settings: LiveTvSettings) {
    val w = s.watch
    val card = w.card ?: return
    val hasTv by vm.hasTv.collectAsState()
    val back = { s.showWatchCard(w.cardBefore(hasTv)) }
    val factor = LocalSectionScales.current[SectionScales.LIVE_TV]?.uiFactor ?: 1f
    val small = card == WatchCard.CHOOSE
    LiveDialog(onDismiss = back, width = if (small) 460.dp * factor else (880.dp * factor).coerceAtMost(900.dp), pad = if (small) 14.dp else 18.dp) {
        SectionScaleHost(SectionScales.LIVE_TV) {
            if (small) ChooseCard(s, vm) else Box(Modifier.fillMaxWidth().height((410.dp).coerceAtMost(460.dp / factor))) {
                when (card) {
                    WatchCard.CHANNELS -> ChannelsCard(s, hiltViewModel(), settings)
                    WatchCard.TITLES -> TitlesCard(s, vm, actions)
                    WatchCard.EPISODES -> EpisodesCard(s)
                    else -> SourcesCard(s, vm)
                }
            }
        }
    }
}

@Composable
private fun ChooseCard(s: ChannelStudioState, vm: ChannelStudioViewModel) {
    val w = s.watch
    val hasTv by vm.hasTv.collectAsState()
    val state by vm.playback.collectAsState()
    Column {
        StudioHeading(uiText("Watch while you build"), Modifier.padding(top = 2.dp))
        StudioHint(uiText("It plays in a small window beside your channel"), Modifier.padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasTv) BigChoice(s, "wt-tv", Icons.Default.LiveTv, uiText("Live TV"), uiText("Your channels and guide"), Modifier.weight(1f)) {
                s.showWatchCard(WatchCard.CHANNELS)
            }
            BigChoice(s, "wt-mv", Icons.Default.Movie, uiText("Movies & series"), uiText("From your catalogs"), Modifier.weight(1f)) {
                s.showWatchCard(WatchCard.TITLES)
            }
        }
        if (w.on) Column(Modifier.padding(top = 8.dp)) {
            if (w.title != null) StudioRow(s, "wt-pl", uiText(if (state.userPaused) "Play" else "Pause"), lead = {
                StudioIcon(if (state.userPaused) Icons.Default.PlayArrow else Icons.Default.Pause, focusedTextColor(it))
            }) { vm.player.setPaused(!state.userPaused) }
            StudioRow(s, "wt-x", uiText("Close the video"), lead = { StudioIcon(Icons.Default.Close, focusedTextColor(it)) }) {
                w.close()
                vm.player.stop()
                s.showWatchCard(null)
            }
        }
    }
}

@Composable
private fun BigChoice(
    s: ChannelStudioState, id: String, icon: ImageVector, name: String, sub: String, modifier: Modifier, onClick: () -> Unit
) = StudioItem(s, id, modifier, idle = guideSurface(), edge = true, onClick = onClick) { focused, text ->
    Column(Modifier.padding(16.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        StudioIcon(icon, text, 30.dp)
        LiveText(name, Modifier.padding(top = 8.dp), color = text, size = 15.sp, weight = FontWeight.SemiBold)
        LiveText(sub, color = focusedSecondaryTextColor(focused), size = 12.sp)
    }
}

private const val SPAN_MS = 2 * 60 * 60_000L
private const val HALF_HOUR = 30 * 60_000L

/** Groups on the left, their channels with the next two hours on the right, and a search over all of them. */
@Composable
private fun ChannelsCard(s: ChannelStudioState, live: LiveTvViewModel, settings: LiveTvSettings) {
    val w = s.watch
    val ui by live.uiState.collectAsState()
    val now by live.now.collectAsState()
    val from = now / HALF_HOUR * HALF_HOUR
    val groups = ui.groups.filter { it.id != ChannelGroup.SEARCH }
    val group = groups.firstOrNull { it.id == w.group } ?: groups.firstOrNull { it.id == ui.selectedGroupId } ?: groups.firstOrNull()
    val query = w.channelQuery.trim()
    val finding = query.length > 1
    val channels by produceState<List<LiveChannel>?>(null, group?.id, finding, query, ui.listReady) {
        value = null
        val id = group?.id ?: return@produceState
        value = if (!finding) withContext(Dispatchers.Default) { live.channelsInGroup(id) } else {
            delay(350)
            val all = ui.allVisibleChannels
            val named = withContext(Dispatchers.Default) {
                all.filter { it.name.contains(query, ignoreCase = true) || it.number.toString().startsWith(query) }.take(MAX_FOUND)
            }
            value = named
            val shows = live.searchUpcomingGuide(query, all.map { it.key }, now, SPAN_MS).keys
            val have = named.mapTo(HashSet()) { it.key }
            named + all.filter { it.key in shows && it.key !in have }.take(MAX_FOUND)
        }
    }
    LaunchedEffect(group?.id) { if (w.group == null) w.group = group?.id }
    LaunchedEffect(channels == null) { w.loading = channels == null }
    DisposableEffect(Unit) { onDispose { w.loading = false } }
    val openGroup = remember { FocusRequester() }
    val sourceNames by live.playlistNames.collectAsState()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            StudioHeading(uiText("Channels"), Modifier.weight(1f))
            Box(Modifier.width(300.dp).downTo(s) { channels?.firstOrNull()?.let { "c-${it.key}" } ?: "cg-${group?.id}" }.studioFocus(s, "cq")) {
                LiveTextField(value = w.channelQuery, onValueChange = { w.channelQuery = it }, hint = uiText("Search channels and shows"))
            }
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Headings are rows of their own, so the list can find the wanted group.
            val lines = remember(groups, sourceNames) {
                buildList<Pair<String, ChannelGroup?>> {
                    var section: String? = null
                    groups.forEach { g ->
                        if (g.section != section) {
                            section = g.section
                            section?.let { add((sourceNames[it] ?: "") to null) }
                        }
                        add("" to g)
                    }
                }
            }
            StudioList(
                s, lines.mapIndexed { i, (_, g) -> g?.let { "cg-${it.id}" } ?: "h-$i" },
                Modifier.width(210.dp).fillMaxHeight().entersOn(openGroup)
            ) {
                items(lines.size, key = { i -> lines[i].second?.let { "cg-${it.id}" } ?: "h-$i" }) { i ->
                    val g = lines[i].second
                    if (g == null) StudioHint(lines[i].first, Modifier.padding(start = 10.dp, top = 8.dp, bottom = 3.dp), maxLines = 1)
                    else StudioRow(
                        s, "cg-${g.id}", g.title, value = g.count.takeIf { !g.locked && it > 0 }?.toString(),
                        modifier = if (g.id == group?.id) Modifier.focusRequester(openGroup) else Modifier,
                        selected = !finding && g.id == group?.id,
                        onFocus = { w.group = g.id; w.channelQuery = "" },
                        lead = if (g.locked) { f -> StudioIcon(Icons.Default.Lock, focusedSecondaryTextColor(f), 15.dp) } else null
                    ) { channels?.firstOrNull()?.let { s.focusOn("c-${it.key}") } }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    val found = channels
                    StudioHint(
                        when {
                            !finding -> group?.title.orEmpty()
                            found == null -> uiText("Searching\u2026")
                            else -> if (found.size == 1) uiText("%1\$d result", found.size) else uiText("%1\$d results", found.size)
                        },
                        Modifier.width(CHANNEL_WIDTH).padding(start = 8.dp), maxLines = 1
                    )
                    repeat(4) { i -> StudioHint(formatClock(from + i * HALF_HOUR, settings.use24HourClock), Modifier.weight(1f), maxLines = 1) }
                }
                val shown = channels
                when {
                    shown == null -> StudioHint(uiText("Loading\u2026"), Modifier.padding(10.dp))
                    shown.isEmpty() -> StudioHint(
                        when {
                            finding -> uiText("Nothing found for \u201C%1\$s\u201D. Check the spelling or try fewer words.", query)
                            group?.locked == true -> uiText("This group is locked. Open it in Live TV with your PIN first.")
                            else -> uiText("No channels in this group.")
                        },
                        Modifier.padding(10.dp)
                    )
                    else -> androidx.compose.runtime.key(group?.id, finding) {
                        StudioList(s, remember(shown) { shown.map { "c-${it.key}" } }, Modifier.fillMaxSize()) {
                            items(shown.size, key = { "c-${shown[it].key}" }) { i ->
                                ChannelLine(s, live, shown[i], from, now, settings) { w.watch(shown[i], shown) { live.preview(it, group?.id) }; s.focusOn("watch") }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val MAX_FOUND = 200
private val CHANNEL_WIDTH = 190.dp

@Composable
private fun ChannelLine(
    s: ChannelStudioState, live: LiveTvViewModel, channel: LiveChannel, from: Long, now: Long, settings: LiveTvSettings, onClick: () -> Unit
) {
    // Only the channels on screen ask for their listings, once the list has stopped moving.
    LaunchedEffect(channel.key, from) { delay(250); live.requestSearchChannels(listOf(channel.key)) }
    val listings = live.programs.collectAsState()
    val shows by remember(channel.key, from) {
        derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) {
            listings.value[channel.key].orEmpty().filter { it.stopMs > from && it.startMs < from + SPAN_MS }
        }
    }
    val playing = s.watch.live?.key == channel.key
    StudioItem(s, "c-${channel.key}", Modifier.fillMaxWidth(), idle = if (playing) guideSurfaceVariant() else Color.Transparent, onClick = onClick) { focused, text ->
        Row(Modifier.fillMaxWidth().height(40.dp).padding(start = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.width(CHANNEL_WIDTH - 8.dp).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (settings.showChannelNumbers) LiveText(
                    "${channel.number}", Modifier.widthIn(min = 34.dp).padding(end = 6.dp), color = focusedSecondaryTextColor(focused), size = 12.sp
                )
                LiveText(channel.name, Modifier.weight(1f), color = text, size = 14.sp, marquee = focused)
            }
            ShowBoxes(shows, from, now, focused, Modifier.weight(1f).fillMaxHeight().padding(vertical = 4.dp))
        }
    }
}

/** The shows of the next two hours, each as wide as it is long. */
@Composable
private fun ShowBoxes(shows: List<EpgProgram>, from: Long, now: Long, focused: Boolean, modifier: Modifier) {
    val color = focusedTextColor(focused)
    val shape = RoundedCornerShape(8.dp)
    Layout(
        content = {
            shows.forEach { show ->
                val on = now in show.startMs until show.stopMs
                Box(
                    Modifier.clip(shape).background(color.copy(alpha = if (on) 0.16f else 0.07f)).padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) { LiveText(show.title, color = color.copy(alpha = if (on) 1f else 0.75f), size = 12.sp) }
            }
        },
        modifier = modifier
    ) { measurables, constraints ->
        val wide = constraints.maxWidth
        val gap = 3.dp.roundToPx()
        fun at(ms: Long) = ((ms - from).coerceIn(0L, SPAN_MS).toFloat() / SPAN_MS * wide).roundToInt()
        val placed = measurables.mapIndexed { i, m ->
            val x = at(shows[i].startMs)
            m.measure(Constraints.fixed((at(shows[i].stopMs) - x - gap).coerceAtLeast(1), constraints.maxHeight)) to x
        }
        layout(wide, constraints.maxHeight) { placed.forEach { (p, x) -> p.place(x, 0) } }
    }
}

@Composable
private fun TitlesCard(s: ChannelStudioState, vm: ChannelStudioViewModel, actions: StudioActions) {
    val w = s.watch
    val catalog by vm.catalogTitles.collectAsState()
    val query = w.query.trim()
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        if (query.length < 2) { searching = false; return@LaunchedEffect }
        if (w.searched == query) return@LaunchedEffect
        searching = true
        delay(450)
        w.results = emptyList()
        vm.search(query).collect { w.results = it }
        w.searched = query
        searching = false
    }
    val shown = (if (query.length < 2) catalog.take(120) else w.results)
        .filter { w.kind == "All" || (w.kind == "Series") == it.isShow }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StudioHeading(uiText("Movies & series"), Modifier.weight(1f))
            StudioChoices(s, "wk", listOf("All", "Series", "Movies"), w.kind) { w.kind = it }
            Box(Modifier.width(280.dp).downTo(s) { shown.firstOrNull()?.let { "wm-${it.studioKey()}" } ?: "wk-${w.kind}" }.studioFocus(s, "wq")) {
                LiveTextField(value = w.query, onValueChange = { w.query = it }, hint = uiText("Search"))
            }
        }
        if (shown.isEmpty()) StudioHint(
            when {
                query.length < 2 -> uiText("Your catalogs are still loading. You can search meanwhile.")
                searching -> uiText("Searching\u2026")
                else -> uiText("Nothing found for \u201C%1\$s\u201D. Check the spelling or try fewer words.", query)
            },
            Modifier.padding(10.dp)
        ) else StudioGrid(s, shown.map { "wm-${it.studioKey()}" }, columns = 6) { i ->
            val item = shown[i]
            val key = item.studioKey()
            StudioTile(
                s, "wm-$key", item.name,
                if (s.loadingKey == key) uiText("Loading\u2026")
                else listOfNotNull(if (item.isShow) uiText("Series") else uiText("Movie"), item.releaseInfo?.takeIf { it.isNotBlank() }).joinToString(", "),
                item.poster
            ) {
                actions.open(key, item.name) { title ->
                    val first = title.entries.firstOrNull() ?: return@open
                    w.picked = title
                    if (title.isMovie) {
                        w.entry = first
                        s.showWatchCard(WatchCard.SOURCES)
                    } else {
                        w.entry = null
                        w.season = title.entries.firstOrNull { (it.season ?: 0) > 0 }?.season ?: first.season ?: 0
                        s.showWatchCard(WatchCard.EPISODES)
                    }
                }
            }
        }
    }
}

/** A title's poster beside what there is to pick. */
@Composable
private fun PosterCard(title: StudioTitle, sub: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        StudioPoster(title.poster, title.name, Modifier.width(190.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            StudioHeading(title.name)
            StudioHint(sub, Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp), maxLines = 1)
            content()
        }
    }
}

@Composable
private fun EpisodesCard(s: ChannelStudioState) {
    val w = s.watch
    val title = w.picked ?: return
    val seasons = remember(title) { title.entries.groupBy { it.season ?: 0 }.toSortedMap() }
    val open = remember { FocusRequester() }
    PosterCard(title, uiText("Pick an episode")) {
        LazyRow(Modifier.fillMaxWidth().padding(bottom = 6.dp).entersOn(open), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(seasons.keys.toList(), key = { it }) { season ->
                val on = season == w.season
                StudioButton(
                    s, "ws-$season", if (season == 0) uiText("Specials") else uiText("Season %1\$d", season), if (on) Modifier.focusRequester(open) else Modifier,
                    idle = if (on) slotColor() else guideSurface(), idleText = if (on) Color.White else NuvioTheme.colors.TextSecondary,
                    onFocus = { w.season = season }, onClick = { w.season = season }
                )
            }
        }
        val videos = seasons[w.season].orEmpty()
        androidx.compose.runtime.key(w.season) {
            StudioList(s, videos.map { "we-${it.videoId}" }, Modifier.fillMaxWidth().weight(1f)) {
                items(videos, key = { it.videoId }) { video ->
                    StudioRow(
                        s, "we-${video.videoId}", if (video.title.isBlank()) uiText("Episode %1\$d", video.episode) else video.title, value = studioLengthText(video.durationMs),
                        lead = { LiveText("E${video.episode}", Modifier.widthIn(min = 34.dp), color = focusedSecondaryTextColor(it), size = 13.sp) }
                    ) {
                        w.entry = video
                        s.showWatchCard(WatchCard.SOURCES)
                    }
                }
            }
        }
    }
}

@Composable
private fun SourcesCard(s: ChannelStudioState, vm: ChannelStudioViewModel) {
    val w = s.watch
    val title = w.picked ?: return
    val entry = w.entry ?: return
    PosterCard(title, uiText("%1\$s, %2\$s. Pick a source to play in the small player.", entry.placeName(), studioLengthText(entry.durationMs))) {
        ReleaseList(s, vm, StudioPick(title.key, title.name, entry), "wr", onPlay = { pin ->
            w.watch(entry, pin)
            s.focusOn("watch")
        }) {}
    }
}
