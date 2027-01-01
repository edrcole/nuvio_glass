package com.nuvio.tv.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicLibrary
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Longer than the titles' wait: these two ask another service, so they only ask once typing has paused. */
private const val PAUSE_MS = 600L
private const val MOST_SONGS = 30

/** OneTube videos for [query], and the view model that opens them. */
internal class VideoResults(val items: List<YtItem>, val loading: Boolean, val viewModel: YouTubeViewModel?)

@Composable
internal fun rememberVideoResults(query: String, enabled: Boolean): VideoResults {
    // Nothing of OneTube is started for somebody who has it switched off, or before the first search.
    var wanted by remember { mutableStateOf(false) }
    if (enabled && query.length >= MIN_SEARCH_QUERY_LENGTH) wanted = true
    if (!wanted) return remember { VideoResults(emptyList(), false, null) }
    val vm: YouTubeViewModel = hiltViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    // What the answers on hand are for; it outlives a visit to the player.
    var asked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val q = if (enabled && query.length >= MIN_SEARCH_QUERY_LENGTH) query else ""
    LaunchedEffect(q) {
        if (q == asked) return@LaunchedEffect
        if (q.isEmpty()) { asked = ""; vm.closeSearchForPane(); return@LaunchedEffect }
        delay(PAUSE_MS)
        vm.startForPane(listOf(com.nuvio.tv.youtube.YtTab.HOME))
        vm.searchForPane(q)
        asked = q
    }
    val fits = q.isNotEmpty() && asked == q && state.subTitle != null
    // The videos before stay until the next ones are here: a row that goes away and comes back makes the page jump.
    val before = remember { arrayOf(emptyList<YtItem>()) }
    val ready = fits && !state.loading
    val items = remember(state.rows, state.grid, ready, q.isEmpty()) {
        if (q.isEmpty()) emptyList() else if (!ready) before[0] else (state.rows.flatMap { it.items } + state.grid)
            .filter { it.kind == YtKind.VIDEO && it.videoId != null }.distinctBy { it.videoId }
    }
    before[0] = items
    return VideoResults(items, q.isNotEmpty() && (asked != q || state.loading), vm)
}

internal class SongResults(val items: List<Song>, val loading: Boolean)

@Composable
internal fun rememberSongResults(query: String, enabled: Boolean): SongResults {
    val context = LocalContext.current
    val q = if (enabled && query.length >= MIN_SEARCH_QUERY_LENGTH) query else ""
    val found by produceState(SongResults(emptyList(), false), q) {
        if (q.isEmpty()) { value = SongResults(emptyList(), false); return@produceState }
        value = SongResults(value.items, true)
        delay(PAUSE_MS)
        MusicPlayer.init(context)
        MusicLibrary.init(context)
        val songs = withContext(Dispatchers.IO) { YtMusicRepository.search(q, SearchFilter.SONGS).getOrDefault(emptyList()) }
            .mapNotNull { (it as? SearchResult.Track)?.song ?: (it as? SearchResult.TopTrack)?.song }.distinctBy { it.videoId }.take(MOST_SONGS)
        value = SongResults(songs, false)
    }
    return found
}

/** One video or song on the page. */
internal class MediaCard(val key: String, val title: String, val under: String, val picture: String?, val busy: Boolean = false)

@Composable
private fun MediaCardView(card: MediaCard, width: Dp, height: Dp, modifier: Modifier, onFocused: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier
            .width(width)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        Box(
            Modifier
                .size(width, height)
                .then(if (focused) Modifier.border(NuvioTheme.focusRing.border(3.dp), shape) else Modifier)
                .clip(shape)
                .background(NuvioTheme.colors.BackgroundCard),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(card.picture, null, Modifier.fillMaxSize().padding(if (focused) 3.dp else 0.dp), contentScale = ContentScale.Crop)
            if (card.busy) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) { LoadingIndicator() }
        }
        Text(card.title, Modifier.padding(top = 6.dp), color = if (focused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(card.under, color = NuvioTheme.colors.TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Videos or songs, as one row among the others or, with [grid], filling the page. */
internal val PANE_EDGE = 10.dp

@Composable
internal fun MediaResults(
    title: String, cards: List<MediaCard>, width: Dp, height: Dp, grid: Boolean, first: FocusRequester,
    /** The card the highlight comes back to after a visit to the player. */
    back: FocusRequester, backTo: Int,
    onFocused: (Int) -> Unit, onOpen: (Int) -> Unit
) {
    @Composable
    fun card(i: Int) = MediaCardView(
        cards[i], width, height,
        Modifier.then(if (i == 0) Modifier.focusRequester(first) else Modifier).then(if (i == backTo) Modifier.focusRequester(back) else Modifier),
        { onFocused(i) }, { onOpen(i) }
    )
    if (grid) LazyVerticalGrid(
        GridCells.Adaptive(width), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = PANE_EDGE, top = 3.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)
    ) { gridItemsIndexed(cards, key = { _, c -> c.key }) { i, _ -> card(i) } }
    else Column(Modifier.fillMaxWidth()) {
        val list = rememberLazyListState(initialFirstVisibleItemIndex = backTo.coerceIn(0, cards.lastIndex))
        val keys = cards.map { it.key }
        androidx.compose.runtime.DisposableEffect(keys) { if (backTo < 0) list.requestScrollToItem(0); onDispose { } }
        Text(title, Modifier.padding(start = NuvioTheme.spacing.xxxl, bottom = NuvioTheme.spacing.md), style = MaterialTheme.typography.headlineMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 1)
        LazyRow(
            state = list,
            contentPadding = PaddingValues(start = NuvioTheme.spacing.xxxl, end = 200.dp), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) { itemsIndexed(cards, key = { _, c -> c.key }) { i, _ -> card(i) } }
    }
}

/** Said in place of results. */
@Composable
internal fun SearchMessage(title: String, text: String) = Column(Modifier.padding(start = 30.dp, top = 70.dp, end = 30.dp).widthIn(max = 460.dp)) {
    Text(title, color = NuvioTheme.colors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    Text(text, Modifier.padding(top = 7.dp), color = NuvioTheme.colors.TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp)
}
