package com.nuvio.tv.ui.screens.search

import android.content.Context
import android.view.KeyEvent
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PLACEHOLDER_IMAGE_URL
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.livetv.ondemand.OnDemandSearchResults
import com.nuvio.tv.livetv.ondemand.OnDemandSearchRow
import com.nuvio.tv.livetv.ondemand.rememberOnDemandSearchResults
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge
import com.nuvio.tv.livetv.ui.LiveTvSearchPreview
import com.nuvio.tv.livetv.ui.LiveTvSearchResults
import com.nuvio.tv.livetv.ui.LiveTvSearchRow
import com.nuvio.tv.livetv.ui.rememberLiveTvSearchResults
import com.nuvio.tv.livetv.ui.rememberSearchScope
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.ui.components.CatalogRowSection
import com.nuvio.tv.ui.components.ErrorState
import com.nuvio.tv.ui.components.PosterCardDefaults
import com.nuvio.tv.ui.components.PosterCardStyle
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsHost
import com.nuvio.tv.ui.screens.home.HeroBackdropState
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.ImeTeardownKeyBypass
import com.nuvio.tv.ui.util.dpadRepeatThrottle
import com.nuvio.tv.ui.util.imeTeardownKeyBypass
import com.nuvio.tv.ui.util.recompositionHighlighter
import com.nuvio.tv.youtube.YtPlayable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Room at the start of the results for the ring around the first card. */
internal val PANE_EDGE = 10.dp
private val MARGIN = 36.dp
private val TOP = 26.dp
/** How far everything moves when the keyboard makes way for the results. */
private val SLIDE = 232.dp
private const val ALL = "all"
private const val LIVE = "live"
private const val ON_DEMAND = "ondemand"
private const val VIDEOS = "onetube"
private const val SONGS = "music"
private const val DISCOVER = "discover"
private const val ROW_IS_LONG = 15

private fun waitingRow(id: String) = CatalogRow(
    addonId = "__skeleton", addonName = "", addonBaseUrl = "", catalogId = "skeleton_$id", catalogName = "", type = ContentType.MOVIE, isLoading = true,
    items = (0 until 8).map { i ->
        MetaPreview(
            id = "__placeholder_skeleton_${id}_$i", type = ContentType.MOVIE, name = " ", poster = PLACEHOLDER_IMAGE_URL, posterShape = PosterShape.POSTER,
            background = null, logo = null, description = null, releaseInfo = " ", imdbRating = null, genres = emptyList()
        )
    }
)

/** What one search found in the add-ons, the channels and On Demand. They change together. */
private class SearchPage(val groups: List<SearchGroup>, val live: LiveTvSearchResults, val onDemand: OnDemandSearchResults)

/** The longest the page waits for all of them. */
private const val TOGETHER_MS = 1_500L

/** Skipped for as long as it is given the same [content]. */
@Composable
private fun Kept(content: @Composable () -> Unit) = content()

/**
 * Search and Discover on one page: a keyboard next to posters to browse, which make way for the results as you type. Moving to
 * the posters slides the keyboard away.
 */
@Composable
fun SearchScreen(
    viewModel: SearchViewModel = hiltViewModel(),
    onNavigateToDetail: (String, String, String) -> Unit,
    onOpenLiveTv: () -> Unit = {},
    // Live TV fork: your provider's On Demand titles (the On Demand row).
    onOpenOnDemand: (itemId: String, itemType: String, addonBaseUrl: String?, onDemandUid: String) -> Unit = { _, _, _, _ -> },
    onPlayOnDemand: (url: String, title: String, type: String, poster: String?, contentId: String, contentName: String, season: Int?, episode: Int?, episodeName: String?) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onPlayVideo: (YtPlayable) -> Unit = {},
    onOpenMusic: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val watchedMovieIds by viewModel.watchedMovieIds.collectAsState()
    val watchedSeriesIds by viewModel.watchedSeriesIds.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val systemKeyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var editing by remember { mutableStateOf(false) }

    // A keyboard left open would follow the viewer to the next page and sit over the video.
    fun hideSystemKeyboard() {
        // Only the text box is let go: without a highlight at all Android gives it to the first thing on the page, and the way back is lost.
        if (editing) focusManager.clearFocus(force = true)
        systemKeyboard?.hide()
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    val spot = remember { SearchKeySpot() }
    val bar = remember { FocusRequester() }
    val pane = remember { FocusRequester() }
    val gridFirst = remember { FocusRequester() }
    val liveFirst = remember { FocusRequester() }
    val onDemandFirst = remember { FocusRequester() }
    val videosFirst = remember { FocusRequester() }
    val songsFirst = remember { FocusRequester() }
    val mediaBack = remember { FocusRequester() }
    val rowFirst = remember { mutableMapOf<String, FocusRequester>() }
    val rowSelf = remember { mutableMapOf<String, FocusRequester>() }
    val rowAt = remember { mutableMapOf<String, Int>() }
    val rowScroll = remember { mutableMapOf<String, LazyListState>() }

    /** The results have the whole width, with the keyboard out of the way. */
    var away by rememberSaveable { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf(ALL) }
    /** The part of the page the highlight was in, and its card there. */
    var place by rememberSaveable { mutableStateOf("") }
    var card by rememberSaveable { mutableIntStateOf(0) }
    var discoverCard by rememberSaveable { mutableIntStateOf(0) }
    /** This page was left for another from its results, and is back. */
    val returning = remember { away }
    var restoring by remember { mutableStateOf(returning) }
    var hasFocus by remember { mutableStateOf(false) }
    /** Nothing in these results has had the highlight yet. */
    var fresh by remember { mutableStateOf(!returning) }
    /** A search that goes to its results by itself as soon as there are some. */
    var going by remember { mutableStateOf<String?>(null) }
    var goingSawSearch by remember { mutableStateOf(false) }

    val query = uiState.query.trim()
    val submitted = uiState.submittedQuery.trim()
    val typed = query.length >= MIN_SEARCH_QUERY_LENGTH
    val searchScope = rememberSearchScope()
    val asked = if (typed) submitted else ""
    val liveNow = rememberLiveTvSearchResults(query = asked, onOpened = { hideSystemKeyboard(); onOpenLiveTv() }, enabled = searchScope.live)
    val onDemandNow = rememberOnDemandSearchResults(query = asked, enabled = searchScope.onDemand)
    val videos = rememberVideoResults(asked, searchScope.oneTube)
    val songs = rememberSongResults(asked, searchScope.music)
    // Sorted away from the screen, for the search the rows came from: the ones still up don't change places when the next begins.
    val rowsFor = uiState.catalogQuery.ifBlank { submitted }
    val merged by produceState(remember { uiState.catalogRows to mergeSearchRows(uiState.catalogRows, rowsFor) }, uiState.catalogRows, rowsFor) {
        val rows = uiState.catalogRows
        if (value.first !== rows) value = rows to withContext(Dispatchers.Default) { mergeSearchRows(rows, rowsFor, value.second) }
    }
    val found = SearchPage(if (!searchScope.catalog || !typed) emptyList() else merged.second, liveNow, onDemandNow)
    // While typing, the page before stays until everything for the new one is here. One change then, and nothing is pushed up or down after it.
    val together = (!searchScope.catalog || (uiState.catalogQuery.trim() == asked && merged.first === uiState.catalogRows)) && !liveNow.searching && !onDemandNow.searching
    var waited by remember(asked) { mutableStateOf(false) }
    LaunchedEffect(asked) { delay(TOGETHER_MS); waited = true }
    val holding = typed && fresh && !together && !waited
    val before = remember { arrayOf(SearchPage(emptyList(), LiveTvSearchResults(emptyList(), false, {}, { null }), OnDemandSearchResults(emptyList(), null))) }
    if (!holding) before[0] = found
    val page = before[0]
    val groups = page.groups
    val live = page.live
    val onDemand = page.onDemand
    val discovering = shouldShowDiscoverInSearch(uiState.discoverLocation, query, submitted)
    LaunchedEffect(uiState.discoverLocation) { viewModel.ensureDiscoverLoaded() }

    // The kinds with results, in the order set in Live TV settings (Search & Streams).
    val sections = if (!typed) emptyList() else buildList {
        searchScope.order.forEach { s ->
            when (s) {
                LIVE -> if (live.hits.isNotEmpty()) add(LIVE)
                ON_DEMAND -> if (onDemand.items.isNotEmpty()) add(ON_DEMAND)
                else -> groups.forEach { add(it.type) }
            }
        }
        if (videos.items.isNotEmpty()) add(VIDEOS)
        if (songs.items.isNotEmpty()) add(SONGS)
    }
    val showing = kind.takeIf { it in sections } ?: ALL
    val lookingForTitles = typed && (holding || query != submitted || (searchScope.catalog && (uiState.isSearching || merged.first !== uiState.catalogRows)))
    val looking = lookingForTitles || (typed && (onDemandNow.searching || videos.loading || songs.loading))

    fun ask(r: FocusRequester?): Boolean = r != null && runCatching { r.requestFocus() }.getOrDefault(false)
    fun firstOf(section: String): FocusRequester? = when (section) {
        LIVE -> liveFirst
        ON_DEMAND -> onDemandFirst
        VIDEOS -> videosFirst
        SONGS -> songsFirst
        else -> if (showing == ALL) rowFirst[section] else gridFirst
    }
    fun toKeyboard() { spot.focus() }
    fun toResults(): Boolean {
        if (typed) viewModel.onEvent(SearchEvent.RememberSearchFromTextInput)
        if (!fresh && ask(pane)) return true
        return when {
            discovering -> (uiState.discoverResults.isNotEmpty() && ask(gridFirst)) || ask(bar)
            else -> sections.firstOrNull()?.let { ask(firstOf(if (showing == ALL) it else showing)) } == true || (sections.isNotEmpty() && ask(bar))
        }
    }
    fun searched(q: String) {
        going = q.trim().takeIf { it.length >= MIN_SEARCH_QUERY_LENGTH }
        goingSawSearch = viewModel.uiState.value.submittedQuery.trim() == going
        viewModel.onEvent(SearchEvent.SubmitSearch)
    }
    fun write(q: String) {
        if (q == viewModel.uiState.value.query) return
        going = null
        fresh = true
        kind = ALL
        if (q.isEmpty()) viewModel.onEvent(SearchEvent.ClearQuery) else viewModel.onEvent(SearchEvent.QueryChanged(q))
    }
    fun search(q: String) { write(q); searched(q) }
    fun stopEditing() {
        editing = false
        systemKeyboard?.hide()
        scope.launch { repeat(2) { withFrameNanos { } }; spot.focus("box") }
    }

    // ---- voice
    val voice = rememberVoiceSearch(onKeyboard = { editing = true }, onHeard = ::search)

    // ---- coming and going
    LaunchedEffect(going, uiState.isSearching, submitted, sections, holding) {
        val q = going ?: return@LaunchedEffect
        if (holding) return@LaunchedEffect
        if (submitted != q) return@LaunchedEffect
        if (uiState.isSearching) { goingSawSearch = true; if (sections.isEmpty()) return@LaunchedEffect }
        if (sections.isEmpty()) return@LaunchedEffect
        // Quick answers can be here before the page was ever drawn searching. A moment longer then, in case
        // what is on screen is still from the search before.
        delay(if (goingSawSearch) 120 else 450)
        editing = false
        repeat(10) {
            if (toResults()) { going = null; return@LaunchedEffect }
            delay(60)
        }
    }
    // A programme sent from the TV guide ("Find & stream in Nuvio").
    LaunchedEffect(Unit) {
        LiveTvSearchBridge.pending.collect { title ->
            if (title == null) return@collect
            LiveTvSearchBridge.consume()
            search(title)
        }
    }
    // Back to "everything" once this search is closed for good, not while a page it opened is on top.
    remember(lifecycleOwner) {
        lifecycleOwner.lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_DESTROY) LiveTvSearchBridge.origin.value = LiveTvSearchBridge.HOME
        })
        true
    }
    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos { } }
        if (!returning) { toKeyboard(); return@LaunchedEffect }
        // The card it was left from, once it is there again.
        for (attempt in 0 until 30) {
            if (!restoring) return@LaunchedEffect
            val there = when (place) {
                VIDEOS, SONGS -> ask(mediaBack)
                LIVE -> ask(liveFirst)
                ON_DEMAND -> ask(onDemandFirst)
                else -> false
            }
            if (there) { restoring = false; return@LaunchedEffect }
            delay(60)
        }
        restoring = false
        if (!hasFocus && !toResults()) toKeyboard()
    }
    val latestHasFocus by rememberUpdatedState(hasFocus)
    val latestAway by rememberUpdatedState(away)
    DisposableEffect(lifecycleOwner) {
        var paused = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) { paused = true; systemKeyboard?.hide() }
            else if (event == Lifecycle.Event.ON_RESUME && paused) scope.launch {
                repeat(3) { withFrameNanos { } }
                if (!latestHasFocus && !(latestAway && ask(pane))) toKeyboard()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // The TV's own keyboard shows the suggestions too. It drops them as the text changes, so they are sent each time.
    LaunchedEffect(editing, uiState.query, uiState.suggestions) {
        if (!editing) return@LaunchedEffect
        val names = uiState.suggestions.mapIndexed { i, name -> CompletionInfo(i.toLong(), i, name) }.toTypedArray()
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.displayCompletions(view, names)
    }
    // The phone writes here as it would in any search box.
    val phone = remember {
        object : com.nuvio.tv.link.RemoteTyping.Page {
            override var text = ""
            var write: (String) -> Unit = {}
            var done: () -> Unit = {}
            override fun type(text: String) = write(text)
            override fun done() = done.invoke()
        }
    }
    phone.text = uiState.query
    phone.write = { write(it.take(MAX_QUERY)); if (away) toKeyboard() }
    // Its last letters and its search button can arrive together, before the page is drawn again.
    phone.done = { searched(viewModel.uiState.value.query) }
    DisposableEffect(phone) {
        com.nuvio.tv.link.RemoteTyping.page = phone
        onDispose { if (com.nuvio.tv.link.RemoteTyping.page === phone) com.nuvio.tv.link.RemoteTyping.page = null }
    }

    BackHandler(enabled = voice.listening || editing || away || uiState.query.isNotEmpty()) {
        when {
            voice.listening -> voice.cancel()
            editing -> stopEditing()
            away -> { going = null; toKeyboard() }
            else -> { write(""); spot.focus(if (spot.last.startsWith("line:")) "box" else spot.last) }
        }
    }

    // ---- the page
    fun open(type: String, item: MetaPreview, base: String) {
        HeroBackdropState.update(viewModel.getCachedBackdrop(item.id, type) ?: item.backdropUrl)
        hideSystemKeyboard()
        onNavigateToDetail(item.id, type, base)
    }
    fun leaveFromRow(key: String) {
        viewModel.savedFocusRowKey = key
        viewModel.savedFocusItemIndex = rowAt[key] ?: 0
        viewModel.savedRowScrollPositions = rowScroll.mapValues { it.value.firstVisibleItemIndex to it.value.firstVisibleItemScrollOffset }
        viewModel.hasSavedSearchFocus = true
    }
    fun landed(where: String, at: Int) {
        // While a page is coming back its first card may get the highlight on the way to the right one.
        if (restoring && (where != place || (where != DISCOVER && at != card))) return
        restoring = false
        fresh = false
        going = null
        place = where
        card = at
    }
    val rowStyle = remember(uiState.posterCardCornerRadiusDp) {
        PosterCardStyle(
            cornerRadius = uiState.posterCardCornerRadiusDp.dp, focusedBorderWidth = PosterCardDefaults.Style.focusedBorderWidth, focusedScale = PosterCardDefaults.Style.focusedScale
        )
    }
    val gridStyle = remember(uiState.posterCardWidthDp, uiState.posterCardCornerRadiusDp) {
        rowStyle.copy(width = uiState.posterCardWidthDp.dp, height = (uiState.posterCardWidthDp * 1.5f).roundToInt().dp)
    }
    val resolving = videos.viewModel?.resolving?.collectAsState()?.value
    val videoError = videos.viewModel?.error?.collectAsState()?.value
    LaunchedEffect(videoError) {
        if (videoError != null) {
            Toast.makeText(context, videoError, Toast.LENGTH_LONG).show()
            videos.viewModel?.clearError()
        }
    }
    val columnState = rememberLazyListState()
    LaunchedEffect(submitted) {
        if (returning && restoring) return@LaunchedEffect
        rowAt.clear()
        viewModel.savedRowScrollPositions = emptyMap()
        rowScroll.values.forEach { it.requestScrollToItem(0) }
        columnState.requestScrollToItem(0)
    }
    // A list stays with the card it was on, wherever that ends up. Until somebody has been in the results their start is what matters.
    DisposableEffect(groups, live.hits, onDemand.items, videos.items, songs.items) {
        if (fresh && !(returning && restoring)) {
            rowScroll.values.forEach { it.requestScrollToItem(0) }
            columnState.requestScrollToItem(0)
        }
        onDispose { }
    }

    @Composable
    fun Media(section: String, grid: Boolean) {
        val video = section == VIDEOS
        val cards = if (video) remember(videos.items, resolving) {
            videos.items.map { MediaCard(it.videoId.orEmpty(), it.title, listOfNotNull(it.author, it.badge).joinToString(" · "), it.thumbnail, it.videoId == resolving) }
        } else remember(songs.items) { songs.items.map { MediaCard(it.videoId, it.title, it.artist, it.thumbnailUrl) } }
        MediaResults(
            title = sectionName(section), cards = if (grid) cards else cards.take(20), width = if (video) 176.dp else 112.dp, height = if (video) 99.dp else 112.dp, grid = grid,
            first = if (video) videosFirst else songsFirst, back = mediaBack, backTo = if (place == section) card else -1,
            onFocused = { i -> landed(section, i); if (video) videos.items.getOrNull(i)?.let { videos.viewModel?.prefetch(it) } },
            onOpen = { i ->
                viewModel.onEvent(SearchEvent.RememberSearchFromTextInput)
                if (video) videos.items.getOrNull(i)?.let { v -> videos.viewModel?.activate(v, videos.items) { hideSystemKeyboard(); onPlayVideo(it) } }
                else {
                    MusicPlayer.init(context)
                    MusicPlayer.playQueue(songs.items, i)
                    hideSystemKeyboard()
                    onOpenMusic()
                }
            }
        )
    }

    @Composable
    fun Titles(group: SearchGroup) {
        val key = group.type
        val saved = viewModel.savedRowScrollPositions[key]
        val back = restoring && viewModel.hasSavedSearchFocus && key == viewModel.savedFocusRowKey
        CatalogRowSection(
            catalogRow = remember(group) {
                CatalogRow(
                    addonId = "__search", addonName = "", addonBaseUrl = "", catalogId = key, catalogName = "", type = group.sources.first().type,
                    rawType = group.sources.first().rawType, items = group.items, isLoading = false, hasMore = false
                )
            }.copy(catalogName = titleKindName(key)),
            posterCardStyle = rowStyle,
            showSeeAll = group.items.size >= ROW_IS_LONG,
            onSeeAll = { kind = key; fresh = true; scope.launch { repeat(3) { withFrameNanos { } }; if (!ask(gridFirst)) ask(bar) } },
            showPosterLabels = uiState.posterLabelsEnabled,
            showAddonName = false,
            showCatalogTypeSuffix = false,
            rowFocusRequester = rowSelf.getOrPut(key) { FocusRequester() },
            entryFocusRequester = rowFirst.getOrPut(key) { FocusRequester() },
            listState = rowScroll.getOrPut(key) { LazyListState(saved?.first ?: 0, saved?.second ?: 0) },
            restorerFocusedIndex = if (back) viewModel.savedFocusItemIndex else rowAt[key] ?: -1,
            focusedItemIndex = if (back) viewModel.savedFocusItemIndex else -1,
            focusResetToken = submitted,
            isItemWatched = { if (it.apiType.equals("movie", true)) it.id in watchedMovieIds else it.id in watchedSeriesIds },
            onItemFocused = { i ->
                if (back) viewModel.hasSavedSearchFocus = false
                rowAt[key] = i
                landed(key, i)
                group.items.getOrNull(i)?.let { viewModel.prefetchMetaOnFocus(it.id, it.rawType) }
            },
            onItemClick = { id, type, _ -> group.items.firstOrNull { it.id == id }?.let { leaveFromRow(key); open(type, it, group.addonOf[id].orEmpty()) } },
            onItemLongPress = { item, _ -> leaveFromRow(key); viewModel.posterOptions.show(item, group.addonOf[item.id].orEmpty()) }
        )
    }

    fun LazyListScope.section(section: String) = item(key = "section_$section") {
        Box(Modifier.nextToKeyboard(::toKeyboard).onFocusChanged { if (it.hasFocus && (section == LIVE || section == ON_DEMAND)) landed(section, 0) }) {
            when (section) {
                LIVE -> LiveTvSearchRow(live, entryFocusRequester = liveFirst, posterCardStyle = rowStyle)
                ON_DEMAND -> OnDemandSearchRow(
                    results = onDemand, entryFocusRequester = onDemandFirst, upFocusRequester = null, posterCardStyle = rowStyle,
                    onOpenDetail = { id, type, base, uid -> hideSystemKeyboard(); onOpenOnDemand(id, type, base, uid) },
                    onPlay = { url, title, type, poster, id, name, season, episode, episodeName ->
                        hideSystemKeyboard()
                        onPlayOnDemand(url, title, type, poster, id, name, season, episode, episodeName)
                    }
                )
                VIDEOS, SONGS -> Media(section, grid = false)
                else -> groups.firstOrNull { it.type == section }?.let { Titles(it) }
            }
        }
    }

    /** The rows were made for the full page: here they start a little further in than the pane does. */
    @Composable
    fun Rows(which: List<String>, waiting: Int) = LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .layout { m, c ->
                val shift = (48.dp - PANE_EDGE).roundToPx()
                val p = m.measure(c.copy(minWidth = c.maxWidth + shift, maxWidth = c.maxWidth + shift))
                layout(c.maxWidth, p.height) { p.placeRelative(-shift, 0) }
            }
            .recompositionHighlighter()
            .dpadRepeatThrottle(),
        state = columnState,
        contentPadding = PaddingValues(top = 4.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        // The titles' place is kept above the videos and songs, which can be here first.
        val media = setOf(VIDEOS, SONGS)
        which.filter { it !in media }.forEach { section(it) }
        if (which.size != 1 || which.first() in setOf("movie", "series")) items(waiting, key = { "waiting_$it" }) { i ->
            CatalogRowSection(remember(i) { waitingRow("$i") }, onItemClick = { _, _, _ -> }, posterCardStyle = rowStyle, showAddonName = false, showSeeAll = false)
        }
        which.filter { it in media }.forEach { section(it) }
    }

    // Existing results stay while more catalogs answer, so letters typed on a remote don't make the page flicker.
    val waiting = if (searchScope.catalog && groups.isEmpty() && (lookingForTitles || (looking && sections.isEmpty()))) 2 else 0
    val shown = if (showing == ALL) sections else listOf(showing)
    // Typing changes this page with every letter; the results are only drawn again when they are different themselves.
    val rows = remember(
        shown, waiting, groups, live.hits, live.previewKey, live.playlistNames, live.use24h, onDemand.items, videos.items, videos.viewModel, songs.items, resolving, submitted,
        rowStyle, uiState.posterLabelsEnabled, watchedMovieIds, watchedSeriesIds
    ) { @Composable { Rows(shown, waiting) } }

    val imeTeardown = remember { ImeTeardownKeyBypass() }
    val slide by animateFloatAsState(if (away) 1f else 0f, tween(280, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)), label = "searchSlide")
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .imeTeardownKeyBypass(imeTeardown)
            .onFocusChanged { hasFocus = it.hasFocus }
            .onPreviewKeyEvent { e ->
                // A real keyboard writes from anywhere on the page.
                val key = e.nativeKeyEvent
                if (editing || key.isCtrlPressed || key.isAltPressed || key.isMetaPressed) return@onPreviewKeyEvent false
                val letter = letterOf(key.unicodeChar)
                val delete = key.keyCode == KeyEvent.KEYCODE_DEL && uiState.query.isNotEmpty()
                if (letter == null && !delete) return@onPreviewKeyEvent false
                if (key.action == KeyEvent.ACTION_DOWN) {
                    write(if (delete) uiState.query.dropLast(1) else typeInto(uiState.query, letter.orEmpty()))
                    if (away) toKeyboard()
                }
                true
            }
            .background(NuvioTheme.colors.Background)
            .clipToBounds()
    ) {
        // A channel picked in the results plays behind them.
        LiveTvSearchPreview(liveNow, Modifier.matchParentSize())
        val paneWidth = maxWidth - MARGIN * 2 + PANE_EDGE

        SearchKeyboard(
            query = uiState.query,
            lines = if (query.isEmpty()) uiState.recentSearches else if (typed) uiState.suggestions else emptyList(),
            recent = query.isEmpty(),
            spot = spot,
            editing = editing,
            onEditing = { editing = it },
            onFieldFocus = imeTeardown::onTextFieldFocusChanged,
            onQuery = ::write,
            onClear = { write("") },
            onSubmit = { searched(uiState.query); stopEditing() },
            onVoice = voice::start,
            onPick = ::search,
            onForget = { viewModel.onEvent(SearchEvent.RemoveRecentSearch(it)) },
            onForgetAll = { viewModel.onEvent(SearchEvent.ClearRecentSearches) },
            onward = { toResults() },
            modifier = Modifier
                .offset { IntOffset((MARGIN - SLIDE * slide).roundToPx(), 0) }
                .graphicsLayer { alpha = 1f - slide }
                .padding(top = TOP)
                .fillMaxHeight()
                .onFocusChanged { if (it.hasFocus) away = false }
        )

        Column(
            Modifier
                .offset { IntOffset((MARGIN + SLIDE - PANE_EDGE - SLIDE * slide).roundToPx(), 0) }
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .width(paneWidth)
                .fillMaxHeight()
                .padding(top = TOP)
                .onFocusChanged { if (it.hasFocus) away = true }
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .focusRequester(bar)
                    .nextToKeyboard(::toKeyboard)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = PANE_EDGE),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (away) SearchPill(uiState.query.ifBlank { stringResource(R.string.nav_search) }, Modifier.widthIn(max = 220.dp).padding(end = 6.dp), before = Icons.Default.Keyboard) { toKeyboard() }
                if (discovering) DiscoverFilters(uiState) { fresh = true; discoverCard = 0; viewModel.onEvent(it) }
                else if (sections.isNotEmpty()) (listOf(ALL) + sections).forEach { s ->
                    SearchPill(sectionName(s), selected = s == showing) { if (s != showing) { kind = s; fresh = true } }
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = 8.dp)
                    .clipToBounds()
                    // A group of its own, outside the one that remembers its card: that one has its own rule for leaving.
                    .nextToKeyboard(::toKeyboard)
                    .focusRequester(pane)
                    .focusRestorer()
                    .focusGroup()
            ) {
                val onlyTitles = groups.firstOrNull { it.type == showing }
                when {
                    discovering -> DiscoverPosters(
                        uiState = uiState, posterCardStyle = gridStyle, watchedMovieIds = watchedMovieIds, watchedSeriesIds = watchedSeriesIds,
                        firstItemFocusRequester = gridFirst, focusedItemIndex = discoverCard, shouldRestoreFocusedItem = restoring && place == DISCOVER,
                        onRestoreFocusedItemHandled = { restoring = false },
                        onItemFocused = { i ->
                            landed(DISCOVER, i)
                            discoverCard = i
                            uiState.discoverResults.getOrNull(i)?.let { viewModel.prefetchMetaOnFocus(it.id, it.rawType) }
                        },
                        onLoadMore = { viewModel.onEvent(SearchEvent.LoadNextDiscoverResults) },
                        onOpen = { item, base -> open(item.apiType, item, base) },
                        onItemLongPress = { item, base -> viewModel.posterOptions.show(item, base) }
                    )
                    !typed -> SearchMessage(
                        stringResource(R.string.search_anything_title),
                        stringResource(if (searchScope.oneTube || searchScope.music || searchScope.live) R.string.search_anything_text else R.string.search_anything_titles)
                    )
                    showing == VIDEOS || showing == SONGS -> Media(showing, grid = true)
                    onlyTitles != null -> DiscoverGrid(
                        items = onlyTitles.items, posterCardStyle = gridStyle, watchedMovieIds = watchedMovieIds, watchedSeriesIds = watchedSeriesIds,
                        firstItemFocusRequester = gridFirst, focusedItemIndex = card, shouldRestoreFocusedItem = restoring && place == showing,
                        onRestoreFocusedItemHandled = { restoring = false },
                        onItemFocused = { i ->
                            landed(showing, i)
                            onlyTitles.items.getOrNull(i)?.let { viewModel.prefetchMetaOnFocus(it.id, it.rawType) }
                        },
                        pendingCount = 0, canLoadMore = onlyTitles.canLoadMore, isLoadingMore = onlyTitles.loading,
                        onLoadMore = {
                            onlyTitles.sources.filter { it.hasMore && !it.isLoading }
                                .forEach { viewModel.onEvent(SearchEvent.LoadMoreCatalog(it.catalogId, it.addonId, it.apiType)) }
                        },
                        onItemClick = { _, item -> open(item.apiType, item, onlyTitles.addonOf[item.id].orEmpty()) },
                        onItemLongPress = { item -> viewModel.posterOptions.show(item, onlyTitles.addonOf[item.id].orEmpty()) },
                        filterKey = "$submitted|$showing"
                    )
                    sections.isNotEmpty() -> Kept(rows)
                    looking -> if (searchScope.catalog) Kept(rows) else SearchMessage(stringResource(R.string.search_looking), "")
                    searchScope.catalog && uiState.error != null -> ErrorState(
                        message = uiState.error ?: stringResource(R.string.search_error_failed), onRetry = { viewModel.onEvent(SearchEvent.Retry) }
                    )
                    else -> SearchMessage(
                        stringResource(R.string.search_nothing_title, uiState.query.trim()),
                        stringResource(if (uiState.discoverLocation == DiscoverLocation.OFF) R.string.search_nothing_text else R.string.search_nothing_text_discover)
                    )
                }
            }
        }
        if (voice.listening) Listening { voice.level }
    }

    val posterOptionsState by viewModel.posterOptions.state.collectAsState()
    PosterOptionsHost(
        calendarBell = true,
        state = posterOptionsState,
        controller = viewModel.posterOptions,
        onNavigateToDetail = { id, type, base ->
            val item = groups.flatMap { it.items }.firstOrNull { it.id == id } ?: uiState.discoverResults.firstOrNull { it.id == id }
            HeroBackdropState.update(item?.backdropUrl)
            hideSystemKeyboard()
            onNavigateToDetail(id, type, base)
        }
    )
}

@Composable
private fun sectionName(section: String): String = when (section) {
    ALL -> stringResource(R.string.library_type_all)
    LIVE -> stringResource(R.string.iptv_settings_live_tv)
    ON_DEMAND -> stringResource(R.string.iptv_settings_on_demand)
    VIDEOS -> "OneTube"
    SONGS -> stringResource(R.string.music_nav_label)
    else -> titleKindName(section)
}
