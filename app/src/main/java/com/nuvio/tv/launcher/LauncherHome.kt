package com.nuvio.tv.launcher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.imageLoader
import coil3.request.ImageRequest
import com.nuvio.tv.R
import com.nuvio.tv.livetv.home.LiveTvHomeRowViewModel
import com.nuvio.tv.livetv.home.LocalLiveTvHomeActions
import com.nuvio.tv.livetv.home.rememberLiveTvHomeRowPosition
import com.nuvio.tv.ui.screens.home.HeroCarouselRow
import com.nuvio.tv.ui.screens.home.HeroPreview
import com.nuvio.tv.ui.screens.home.MODERN_CONTINUE_WATCHING_ROW_KEY
import com.nuvio.tv.ui.screens.home.MODERN_ON_DEMAND_ROW_KEY
import com.nuvio.tv.ui.screens.home.MODERN_YOUTUBE_ROW_KEY
import com.nuvio.tv.ui.screens.home.ModernHomePresentationState
import com.nuvio.tv.ui.screens.home.buildCarouselRowLookups
import com.nuvio.tv.ui.util.asStable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/** The rows that count as Continue Watching, which lead Home until the viewer moves them. */
private val LEADING_ROWS = setOf(MODERN_CONTINUE_WATCHING_ROW_KEY, "upcoming_section", MODERN_ON_DEMAND_ROW_KEY, MODERN_YOUTUBE_ROW_KEY)

/** Everything the Modern layout needs to draw the new Home. Null there means the older look. */
@Stable
internal class LauncherHome(
    val state: LauncherHomeState,
    val banner: LauncherBannerViewModel,
    val live: LiveTvHomeRowViewModel
) {
    var presentation by mutableStateOf(ModernHomePresentationState())
    var titles by mutableStateOf<List<BannerTitle>>(emptyList())
    var liveTitle by mutableStateOf("")
    var liveOpensGuide by mutableStateOf(false)
    var use24h by mutableStateOf(false)
    var look by mutableStateOf(LiveRowLook.LOGOS)
    /** Where the rows and the banner start from the left; further in while the menu's icons stay there. */
    var rowStart by mutableStateOf(40.dp)
    /** Up past the first row or the banner opens the menu; not when it is at the side. */
    var menuOnTop by mutableStateOf(true)
    /** Every row there is, the hidden ones too, by key. */
    internal var known: List<String> = emptyList()
    /** How tall each row turned out, so a row that needs no scrolling can be recognised. */
    val rowHeights = HashMap<String, Int>()

    val title: BannerTitle? get() = titles.getOrNull(if (titles.isEmpty()) 0 else Math.floorMod(state.bannerIndex, titles.size))

    /** Moves a row one place up or down among the ones on screen, and remembers it. */
    fun moveRow(key: String, by: Int) {
        val shown = presentation.rows.list.mapTo(HashSet()) { it.key }
        LauncherSettings.update { now ->
            val order = movedPast(arrangeRows(known, now.rowOrder), shown, key, by)
            // A row that isn't on Home right now (its add-on is off, say) keeps its place in the order.
            now.copy(rowOrder = order + now.rowOrder.filter { it !in order })
        }
    }
}

@Composable
internal fun rememberLauncherHome(source: ModernHomePresentationState): LauncherHome? {
    val choices by LauncherSettings.state.collectAsState()
    if (!choices.newHome || !LocalLiveTvHomeActions.current.onHome) return null
    val state = remember { LauncherHomeState() }
    val live: LiveTvHomeRowViewModel = hiltViewModel()
    val banner: LauncherBannerViewModel = hiltViewModel()
    val home = remember(state, live, banner) { LauncherHome(state, banner, live) }
    val context = LocalContext.current

    val prefs = remember {
        dagger.hilt.android.EntryPointAccessors.fromApplication(
            context.applicationContext, com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint::class.java
        ).liveTvPreferences()
    }
    val settings by prefs.settings.collectAsStateWithLifecycle(initialValue = null)
    val user by prefs.userState.collectAsStateWithLifecycle(initialValue = null)
    val titles by banner.titles.collectAsStateWithLifecycle()
    val every by live.homeRow.collectAsStateWithLifecycle()
    val entries = com.nuvio.tv.kids.kidsChannels(every)
    val kids by com.nuvio.tv.kids.KidsProfiles.active.collectAsState()
    val liveAllowed = rememberLiveTvHomeRowPosition() != null
    val hasChannels = entries.isNotEmpty()

    // The channels take a moment after the app opens. Their row keeps its place if it was there last
    // time, so nothing moves under the highlight when they arrive.
    LaunchedEffect(hasChannels, kids.on) {
        // What a kids profile has says nothing about the others.
        if (kids.on) return@LaunchedEffect
        if (hasChannels) LauncherSettings.update { if (it.hadChannels) it else it.copy(hadChannels = true) }
        else {
            delay(NO_CHANNELS_MS)
            LauncherSettings.update { if (it.hadChannels) it.copy(hadChannels = false) else it }
        }
    }
    val showLive = (liveAllowed && hasChannels) || (!kids.on && choices.hadChannels && (liveAllowed || settings == null))
    val liveName = stringResource(R.string.launcher_live_row)
    val appsName = stringResource(R.string.launcher_apps)
    home.titles = if (kids.on) titles.filter { it.forKids } else titles
    val groupName = entries.firstOrNull()?.channel
    home.liveTitle = settings?.homeRowTitle?.takeIf { it.isNotBlank() } ?: when (val from = settings?.homeRowSource.orEmpty()) {
        "", "favorites" -> liveName
        "recent" -> stringResource(R.string.iptv_settings_recently_watched)
        else -> user?.customGroups?.firstOrNull { it.id == from }?.name ?: user?.groupNames?.get(from)
            ?: groupName?.takeIf { it.groupId == from }?.group ?: liveName
    }
    home.liveOpensGuide = settings?.homeRowOpensGuide == true
    home.use24h = settings?.use24HourClock == true
    home.look = choices.liveLook
    home.menuOnTop = !choices.sideMenu
    home.rowStart = if (choices.sideMenu && !choices.collapseBar) SIDE_MENU_ROW_START else 40.dp

    // Without this app as the TV's Home screen, the rows come as the rest of the app has them.
    val order = if (choices.arrangesRows) choices.rowOrder else emptyList()
    val hidden = if (choices.arrangesRows) choices.hiddenRows else emptySet()
    // Other apps on this TV are outside what a parent chose.
    val showApps = choices.showApps && !kids.on
    val build = {
        arrange(source, order, hidden, showLive, showApps, liveName, appsName)
    }
    val first = remember(home) { build().also { home.presentation = it.shown; home.known = it.known.map { row -> row.first } } }
    LaunchedEffect(source, showLive, showApps, order, hidden, liveName, appsName) {
        val next = withContext(Dispatchers.Default) { build() }
        home.known = next.known.map { it.first }
        if (next.shown.rows.list != home.presentation.rows.list || next.shown.kidsRules != home.presentation.kidsRules) home.presentation = next.shown
        // For Settings, which lists the rows by name. Only once they have settled.
        delay(ROWS_SETTLED_MS)
        LauncherSettings.update { if (it.knownRows == next.known) it else it.copy(knownRows = next.known) }
    }
    if (home.presentation.rows.list.isEmpty() && first.shown.kidsRules == source.kidsRules) home.presentation = first.shown
    return home
}

private class Arranged(val shown: ModernHomePresentationState, val known: List<Pair<String, String>>)

private fun arrange(
    source: ModernHomePresentationState, order: List<String>, hidden: Set<String>,
    live: Boolean, apps: Boolean, liveName: String, appsName: String
): Arranged {
    val byKey = LinkedHashMap<String, HeroCarouselRow>()
    source.rows.list.forEach { byKey.putIfAbsent(it.key, it) }
    val keys = arrangeRows(defaultRowOrder(byKey.keys.toList(), LEADING_ROWS, live, apps), order)
    if (live) byKey[LAUNCHER_LIVE_ROW_KEY] = launcherRow(LAUNCHER_LIVE_ROW_KEY, liveName)
    if (apps) byKey[LAUNCHER_APPS_ROW_KEY] = launcherRow(LAUNCHER_APPS_ROW_KEY, appsName)
    val all = keys.mapNotNull(byKey::get)
    // Home never ends up empty because its last shown row has gone away.
    val rows = all.filter { it.key !in hidden }.ifEmpty { all }
    return Arranged(
        ModernHomePresentationState(rows = rows.asStable(), lookups = buildCarouselRowLookups(rows), kidsRules = source.kidsRules),
        all.map { it.key to it.title }
    )
}

private fun launcherRow(key: String, title: String) =
    HeroCarouselRow(key = key, title = title, globalRowIndex = -1, items = emptyList<com.nuvio.tv.ui.screens.home.ModernCarouselItem>().asStable())

/** Whether the banner has the top of the page. Otherwise it belongs to the title the viewer is on. */
@Composable
internal fun rememberBannerShowing(home: LauncherHome, activeRowKey: State<String?>, trailerPlaying: State<Boolean>): State<Boolean> =
    remember(home, activeRowKey, trailerPlaying) {
        derivedStateOf {
            home.title != null && (
                home.state.awayFromRows || home.state.wantsBanner ||
                    ((home.state.bannerShown || activeRowKey.value?.let(::isLauncherRowKey) == true) && !trailerPlaying.value)
                )
        }
    }

/** Turns the banner, and gives it the page back once the viewer has stayed put for a while. */
@Composable
internal fun RunBanner(home: LauncherHome, showing: State<Boolean>, holdForTrailer: State<Boolean>, menuOpen: State<Boolean>) {
    val state = home.state
    val choices by LauncherSettings.state.collectAsState()
    val seconds = choices.bannerSeconds * 1000L
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val count = home.titles.size

    // Moving in the rows hands the top of the page to the title you are on.
    LaunchedEffect(state.moves, holdForTrailer.value, seconds) {
        if (state.moves == 0 || holdForTrailer.value) return@LaunchedEffect
        delay(seconds)
        state.bannerShown = true
    }
    val waiting = state.bannerFocused || state.barFocused || state.musicFocused || menuOpen.value
    LaunchedEffect(showing.value, waiting, state.bannerIndex, state.moves, seconds, count, lifecycle) {
        if (!showing.value || waiting || count < 2) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(seconds)
            state.turn(1, count)
        }
    }
    // The words and picture of the next one are ready before it is shown.
    val at = if (count == 0) 0 else Math.floorMod(state.bannerIndex, count)
    val here = home.titles.getOrNull(at)?.key
    val next = home.titles.getOrNull(if (count == 0) 0 else (at + 1) % count)
    val latestNext by rememberUpdatedState(next)
    LaunchedEffect(here, next?.key) {
        home.banner.prepare(home.titles.getOrNull(at))
        delay(1_500)
        home.banner.prepare(latestNext)
        latestNext?.backdrop?.let { context.imageLoader.enqueue(ImageRequest.Builder(context).data(it).build()) }
    }
}

/** The banner's title in the shape the Modern layout draws at the top of Home. */
internal fun BannerTitle.asHero(): HeroPreview = HeroPreview(
    title = name, logo = logo, description = overview, contentTypeText = null,
    yearText = year?.toString(), imdbText = null, genres = genres.asStable(),
    poster = null, backdrop = backdrop, imageUrl = backdrop
)

/** The channel or app that had the highlight, to come back to after opening it. */
internal object LauncherRowMemory {
    private val last = HashMap<String, String>()
    fun remember(row: String, item: String) { last[row] = item }
    fun of(row: String): String? = last[row]
    fun clear() = last.clear()
    fun clear(row: String) { last.remove(row) }
}

private const val NO_CHANNELS_MS = 45_000L
private const val ROWS_SETTLED_MS = 2_500L
