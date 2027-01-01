package com.nuvio.tv.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** How the Liked songs list is ordered. */
internal enum class LikedSort(val key: String, @androidx.annotation.StringRes val labelRes: Int) {
    /** The order the songs were liked in, the newest first. */
    RECENT("recent", R.string.music_liked_sort_recent),
    TITLE("title", R.string.music_liked_sort_title),
    ARTIST("artist", R.string.music_liked_sort_artist),
    ALBUM("album", R.string.music_liked_sort_album),
    ;

    companion object {
        fun fromKey(key: String?): LikedSort = entries.firstOrNull { it.key == key } ?: RECENT
    }
}

/** An order and which way round it runs. */
internal data class LikedOrder(val sort: LikedSort = LikedSort.RECENT, val reversed: Boolean = false)

/** Which of the liked songs are shown. */
internal sealed interface LikedFilter {
    data object All : LikedFilter
    data object Downloaded : LikedFilter

    /** [key] is the artist's name in lower case. */
    data class Artist(val key: String) : LikedFilter
}

/** One artist of the liked songs, with how many of them are theirs. */
internal data class LikedArtist(val key: String, val name: String, val songs: Int)

/** The filter in use, kept while the app runs so that opening a page and coming back does not lose it. */
internal object MusicLikedFilter {
    val current = MutableStateFlow<LikedFilter>(LikedFilter.All)
}

/** The liked songs with the artists each of them is filed under. */
internal class LikedArtists(songs: List<Song>) {
    private val names = HashMap<String, String>()
    private val credits: Map<String, Set<String>>

    /** Every artist, A to Z. */
    val all: List<LikedArtist>

    init {
        songs.forEach { song ->
            if (song.artists.isEmpty()) note(song.artist) else song.artists.forEach { note(it.name) }
        }
        credits = songs.associate { it.videoId to creditsOf(it) }
        val counts = HashMap<String, Int>()
        credits.values.forEach { keys -> keys.forEach { counts[it] = (counts[it] ?: 0) + 1 } }
        all = counts.map { (key, count) -> LikedArtist(key, names[key] ?: key, count) }.sortedBy { it.key }
    }

    fun has(song: Song, artist: String): Boolean = artist in credits[song.videoId].orEmpty()

    private fun note(name: String) {
        val shown = name.trim()
        if (shown.isNotEmpty()) names.putIfAbsent(shown.lowercase(), shown)
    }

    /**
     * "A & B" goes under each name that is also an artist on its own here, and under the whole text when neither
     * is, so that a band with a comma or an "&" in its name is not cut into pieces.
     */
    private fun creditsOf(song: Song): Set<String> {
        val named = song.artists.map { it.name.trim().lowercase() }.filter { it.isNotEmpty() }
        if (named.isNotEmpty()) return named.toSet()
        val whole = song.artist.trim().lowercase()
        if (whole.isEmpty()) return emptySet()
        val known = whole.split(SEPARATORS).map { it.trim() }.filter { it != whole && it in names }
        return if (known.isEmpty()) setOf(whole) else known.toSet()
    }

    private companion object {
        val SEPARATORS = Regex(",| & | x | feat\\.? | ft\\.? ")
    }
}

/** [songs] in [order]. They come newest first, which is what [LikedSort.RECENT] shows. */
internal fun sortLiked(songs: List<Song>, order: LikedOrder): List<Song> {
    val sorted = when (order.sort) {
        LikedSort.RECENT -> songs
        LikedSort.TITLE -> songs.sortedWith(compareBy({ it.title.lowercase() }, { it.artist.lowercase() }))
        LikedSort.ARTIST -> songs.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
        LikedSort.ALBUM -> {
            // Songs that name no album stay at the end, whichever way the albums run.
            val (named, unnamed) = songs.partition { !it.albumName.isNullOrBlank() }
            val albums = named.sortedWith(compareBy({ it.albumName.orEmpty().lowercase() }, { it.title.lowercase() }))
            return (if (order.reversed) albums.reversed() else albums) + unnamed.sortedBy { it.title.lowercase() }
        }
    }
    return if (order.reversed) sorted.reversed() else sorted
}

internal fun filterLiked(
    songs: List<Song>,
    filter: LikedFilter,
    artists: LikedArtists,
    downloaded: Set<String>,
): List<Song> = when (filter) {
    LikedFilter.All -> songs
    LikedFilter.Downloaded -> songs.filter { it.videoId in downloaded }
    is LikedFilter.Artist -> songs.filter { artists.has(it, filter.key) }
}

/** Picking the order in use turns it round; picking another starts it in its usual direction. */
internal fun LikedOrder.pick(sort: LikedSort): LikedOrder =
    if (sort == this.sort) copy(reversed = !reversed) else LikedOrder(sort)

@Composable
internal fun likedOrderText(order: LikedOrder): String {
    val direction = stringResource(
        when (order.sort) {
            LikedSort.RECENT -> if (order.reversed) R.string.music_liked_sort_oldest else R.string.music_liked_sort_newest
            else -> if (order.reversed) R.string.music_liked_sort_desc else R.string.music_liked_sort_asc
        }
    )
    return stringResource(order.sort.labelRes) + " · " + direction
}

@Composable
internal fun LikedSortMenu(order: LikedOrder, onPick: (LikedOrder) -> Unit, onDismiss: () -> Unit) {
    LikedMenu(
        title = stringResource(R.string.music_liked_sort_heading),
        subtitle = stringResource(R.string.music_liked_sort_hint),
        choices = LikedSort.entries.map { sort ->
            val used = sort == order.sort
            MusicChoice(
                label = if (used) likedOrderText(order) else stringResource(sort.labelRes),
                icon = when (sort) {
                    LikedSort.RECENT -> Icons.Default.History
                    LikedSort.TITLE -> Icons.Default.SortByAlpha
                    LikedSort.ARTIST -> Icons.Default.Person
                    LikedSort.ALBUM -> Icons.Default.Album
                },
                selected = used
            ) { onPick(order.pick(sort)) }
        },
        onDismiss = onDismiss
    )
}

@Composable
internal fun LikedFilterMenu(
    filter: LikedFilter,
    artists: List<LikedArtist>,
    onPick: (LikedFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    val all = stringResource(R.string.music_liked_filter_all)
    val downloaded = stringResource(R.string.music_liked_filter_downloaded)
    LikedMenu(
        title = stringResource(R.string.music_liked_filter_heading),
        subtitle = null,
        choices = remember(filter, artists, all, downloaded) {
            buildList {
                add(MusicChoice(all, Icons.Default.LibraryMusic, filter == LikedFilter.All) { onPick(LikedFilter.All) })
                add(MusicChoice(downloaded, Icons.Default.Download, filter == LikedFilter.Downloaded) {
                    onPick(LikedFilter.Downloaded)
                })
                artists.forEach { artist ->
                    val pick = LikedFilter.Artist(artist.key)
                    add(MusicChoice("${artist.name} (${artist.songs})", Icons.Default.Person, filter == pick) { onPick(pick) })
                }
            }
        },
        onDismiss = onDismiss
    )
}

/** A menu in its own window. Its rows are built as they come into view, so a long list of artists stays light. */
@Composable
private fun LikedMenu(title: String, subtitle: String?, choices: List<MusicChoice>, onDismiss: () -> Unit) {
    MusicOverlayDialog(onDismiss = onDismiss) {
        BackHandler(onBack = onDismiss)
        val start = remember { choices.indexOfFirst { it.selected }.coerceAtLeast(0) }
        val list = rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0))
        val focus = remember { FocusRequester() }
        val window = LocalWindowInfo.current
        LaunchedEffect(Unit) {
            snapshotFlow { window.isWindowFocused }.first { it }
            withFrameNanos { }
            runCatching { focus.requestFocus() }
        }
        Box(Modifier.fillMaxSize().background(Color(0xD9000000)), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .padding(vertical = 24.dp)
                    .width(420.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MusicPalette.surface)
                    .padding(20.dp)
            ) {
                Text(text = title, color = MusicPalette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (subtitle != null) Text(text = subtitle, color = MusicPalette.textSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    state = list,
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(choices) { index, choice ->
                        MusicChoiceRow(choice, if (index == start) Modifier.focusRequester(focus) else Modifier)
                    }
                }
            }
        }
    }
}
