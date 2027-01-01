package com.nuvio.tv.livetv.multiview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import coil3.compose.AsyncImage
import com.nuvio.tv.livetv.sports.SportsBadge
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.LocalLiveSolidHighlight
import com.nuvio.tv.livetv.ui.liveCellColors
import com.nuvio.tv.livetv.ui.quietOn
import com.nuvio.tv.livetv.ui.solidMark
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.uiText
import com.nuvio.tv.youtube.YouTubeSettings
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtKind
import com.nuvio.tv.youtube.YtTab
import com.nuvio.tv.youtube.YtUiState

/** The feeds the picker leaves out: they list channels, playlists or tall clips, not videos for a pane. */
private val FEEDS_WITHOUT_VIDEOS = setOf(YtTab.CHANNELS, YtTab.PLAYLISTS, YtTab.SHORTS)

/** The OneTube feeds offered over the list, in your own order; account feeds only when signed in, or when channels are [followed] on this TV. */
internal fun multiviewOneTubeFeeds(visible: List<YtTab>, signedIn: Boolean, followed: Boolean = false): List<YtTab> =
    visible.filter { it !in FEEDS_WITHOUT_VIDEOS && (signedIn || !it.needsSignIn || (followed && it == YtTab.SUBSCRIPTIONS)) }.ifEmpty { listOf(YtTab.HOME) }

/** The page's videos as one list, each once, without channels, playlists or Shorts. */
internal fun multiviewOneTubeVideos(state: YtUiState): List<YtItem> =
    (state.rows.asSequence().flatMap { it.items.asSequence() } + state.grid.asSequence())
        .filter { it.kind == YtKind.VIDEO && !it.isShorts && !it.videoId.isNullOrBlank() }
        .distinctBy { it.videoId }.toList()

/** What the picker's OneTube tab shows, and what it can ask for. */
internal class MultiviewOneTubeList(
    private val viewModel: YouTubeViewModel,
    val state: YtUiState,
    val feeds: List<YtTab>,
    val videos: List<YtItem>,
) {
    fun pickFeed(tab: YtTab) = viewModel.selectTab(tab, remember = false)
    fun search(text: String) = viewModel.searchForPane(text)
    fun closeSearch() = viewModel.closeSearchForPane()

    /** The cursor is near the end: ask for the next page, when it would go on the end of the list. */
    fun nearEnd() {
        if (state.grid.isNotEmpty()) viewModel.loadMore()
        else if (state.rows.lastOrNull()?.canLoadMore == true) viewModel.loadMoreRow(state.rows.lastIndex)
    }
}

@Composable
internal fun rememberMultiviewOneTubeList(viewModel: YouTubeViewModel): MultiviewOneTubeList {
    val context = LocalContext.current.applicationContext
    val state by viewModel.state.collectAsState()
    val visible = remember { YouTubeSettings.visibleTabs(context) }
    val feeds = remember(visible, state.signedIn) { multiviewOneTubeFeeds(visible, state.signedIn, com.nuvio.tv.youtube.OneTubeLibrary.library(context).channels.isNotEmpty()) }
    LaunchedEffect(viewModel) { viewModel.startForPane(multiviewOneTubeFeeds(visible, signedIn = true)) }
    val videos = remember(state.rows, state.grid) { multiviewOneTubeVideos(state) }
    return remember(viewModel, state, feeds, videos) { MultiviewOneTubeList(viewModel, state, feeds, videos) }
}

@Composable
internal fun MultiviewOneTubeRows(
    list: MultiviewOneTubeList,
    listState: LazyListState,
    cursor: Int,
    active: Boolean,
    searching: Boolean,
    paneKey: String?,
    /** Which other pane a video is already in, by its key. */
    otherPane: (String) -> Int?,
    onClick: (YtItem) -> Unit,
) {
    val state = list.state
    if (list.videos.isEmpty() || (searching && state.subTitle == null)) {
        LiveText(
            when {
                searching && state.subTitle == null -> uiText("Type what you want to watch.")
                state.loading -> uiText("Loading…")
                state.error != null -> state.error
                searching -> uiText("No videos found.")
                else -> uiText("Nothing here right now. Pick another feed or search.")
            },
            Modifier.padding(18.dp), color = NuvioTheme.colors.TextSecondary, maxLines = 4
        )
        return
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 4.dp)) {
        itemsIndexed(list.videos, key = { _, video -> video.videoId.orEmpty() }) { i, video ->
            val key = MultiviewOneTube.keyOf(video.videoId.orEmpty())
            VideoRow(video, i == cursor, active, playingHere = key == paneKey, otherPane = otherPane(key)) { onClick(video) }
        }
    }
}

/** One video: its picture with the length on it, the title and the channel. */
@Composable
private fun VideoRow(video: YtItem, selected: Boolean, active: Boolean, playingHere: Boolean, otherPane: Int?, onClick: () -> Unit) {
    val lit = selected && active
    val colors = liveCellColors(focused = lit, idle = if (selected) Color.White.copy(alpha = 0.08f) else Color.Transparent)
    val accent = if (lit && LocalLiveSolidHighlight.current) solidMark() else NuvioTheme.colors.Secondary
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.fillMaxWidth().height(74.dp).padding(horizontal = 8.dp, vertical = 3.dp)
            .clip(shape).background(colors.background).border(2.dp, colors.border, shape)
            .clickable(onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.width(96.dp).height(54.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.06f))) {
            AsyncImage(model = video.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            val badge = if (video.isLive) uiText("LIVE") else video.badge?.takeIf { it.isNotBlank() }
            if (badge != null) LiveText(
                badge,
                Modifier.align(Alignment.BottomEnd).padding(3.dp).clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.78f)).padding(horizontal = 4.dp, vertical = 1.dp),
                color = Color.White, size = 9.sp, weight = FontWeight.Bold
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            LiveText(video.title, color = colors.text, size = 13.sp, maxLines = 2)
            video.author?.takeIf { it.isNotBlank() }?.let { LiveText(it, color = quietOn(lit), size = 11.sp) }
        }
        when {
            playingHere -> Icon(Icons.Default.PlayArrow, contentDescription = uiText("Playing here"), tint = accent, modifier = Modifier.size(20.dp))
            otherPane != null -> SportsBadge("P${otherPane + 1}", MultiviewNeutralTag, NuvioTheme.colors.TextPrimary)
        }
    }
}
