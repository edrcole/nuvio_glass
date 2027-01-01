package com.nuvio.tv.ui.screens.library

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.myfiles.FileNames
import com.nuvio.tv.myfiles.FilePlace
import com.nuvio.tv.myfiles.HomeVideos
import com.nuvio.tv.myfiles.MyFile
import com.nuvio.tv.myfiles.MyFiles
import com.nuvio.tv.myfiles.MyFilesState
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.RoundButtonShape
import com.nuvio.tv.ui.theme.buttonBorder
import com.nuvio.tv.ui.theme.buttonFocusFill
import com.nuvio.tv.ui.theme.buttonFocusInk
import com.nuvio.tv.ui.theme.buttonGray
import com.nuvio.tv.ui.util.rememberLongPressKeyTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/** A film, or a show with its episodes, among the viewer's own files. */
internal class OwnTitle(val files: List<MyFile>) {
    val title = files.first().title!!
    val key = title.type + title.contentId
    /** Each episode once, however many copies there are. */
    val episodes = files.flatMap { f -> f.title!!.let { t -> t.episode?.let { e -> (e..(t.lastEpisode ?: e)).map { t.season to it } }.orEmpty() } }.toSet().size
    val quality by lazy { files.map { FileNames.quality(it.path) }.firstOrNull { it == "4K" } ?: FileNames.quality(files.maxBy { it.size }.path) }
}

internal fun ownTitles(files: List<MyFile>): List<OwnTitle> =
    files.filter { it.title != null }.groupBy { it.title!!.type + it.title.contentId }.values.map(::OwnTitle)
        .sortedBy { FileNames.plain(it.title.name) }

/** What the page shows of the files, worked out away from the screen. */
internal class OwnVideos(val titles: List<OwnTitle> = emptyList(), val homes: List<Pair<String, List<MyFile>>> = emptyList())

internal fun ownVideos(): Flow<OwnVideos> = MyFiles.state.map { it.files to it.places }.distinctUntilChanged().conflate()
    .map { (files, places) -> OwnVideos(ownTitles(files), HomeVideos.byFolder(files, places)).also { delay(250) } }
    .onStart { MyFiles.state.value.let { emit(OwnVideos(ownTitles(it.files), HomeVideos.byFolder(it.files, it.places))) } }
    .flowOn(Dispatchers.Default)

/** The My Files tab, under the Library's own tabs. */
internal fun LazyGridScope.libraryMyFiles(
    state: MyFilesState,
    page: MyFilesPage,
    titles: List<OwnTitle>,
    homes: List<Pair<String, List<MyFile>>>,
    /** How far each film was watched, 0 to 1. */
    watched: Map<String, Float>,
    corner: Dp,
    onOpenTitle: (OwnTitle) -> Unit,
    onPlay: (MyFile, startOver: Boolean, wholeFolder: Boolean) -> Unit
) {
    fun whole(key: String, content: @Composable () -> Unit) = item(key = "my-files-$key", span = { GridItemSpan(maxLineSpan) }) { content() }
    if (state.places.isEmpty()) return whole("empty") { NothingYet { page.open(FileWindow.Where()) } }

    val unmatched = state.files.filter { it.title == null && !it.home && it.looked }
    val kind = if (page.kind == MyFilesKind.UNMATCHED && unmatched.isEmpty()) MyFilesKind.ALL else page.kind
    whole("kinds") { KindsRow(page, kind, unmatched.size) }
    page.notice?.let { whole("notice") { FileNote(it) } }
    state.places.filter { it.id in state.away }.distinctBy { it.on }.forEach { p ->
        whole("away-" + p.on) { FileNote(stringResource(if (p.isShare) R.string.my_files_away_share else R.string.my_files_away_drive, p.on)) }
    }
    state.scan?.let { s ->
        whole("scan") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FileNote(if (s.done == 0) stringResource(R.string.my_files_scan_finding, s.place, videosLabel(s.total)) else stringResource(R.string.my_files_scan, s.place, s.done, videosLabel(s.total)))
                Bar(if (s.total == 0) 0f else s.done.toFloat() / s.total, Modifier.fillMaxWidth().height(4.dp))
            }
        }
    }

    if (kind == MyFilesKind.FOLDERS) return folders(state, page, corner, onPlay)
    if (kind == MyFilesKind.UNMATCHED) {
        whole("why") { FileNote(stringResource(R.string.my_files_unmatched_help)) }
        return cards("unmatched", unmatched.map { f ->
            val where = f.folder.substringAfterLast('/').ifEmpty { MyFiles.placeOf(state, f)?.name.orEmpty() }
            DirCard(f.key, f.name, f, Icons.Default.HelpOutline, { where + ", " + MyFiles.sizeOf(f.size) }) { page.open(FileWindow.What(f)) }
        }, state, page, corner, land = false)
    }
    if (kind != MyFilesKind.HOME) items(titles.filter { kind == MyFilesKind.ALL || it.title.tv == (kind == MyFilesKind.SHOWS) }, key = { "t" + it.key }) { t ->
        val away = t.files.all { it.place in state.away }
        FileCard(
            picture = t.title.poster, shape = 2f / 3f, corner = corner, name = t.title.name,
            about = when {
                away -> stringResource(R.string.my_files_card_away)
                t.title.tv -> pluralStringResource(R.plurals.my_files_episodes, t.episodes, t.episodes)
                else -> t.title.year?.toString().orEmpty()
            },
            mark = if (t.title.tv) null else t.quality, length = null, done = if (t.title.tv) null else watched[t.title.contentId], away = away,
            onClick = { onOpenTitle(t) },
            onLong = { page.open(FileWindow.What(t.files.first())) }
        )
    }
    val rows = if (kind == MyFilesKind.ALL) listOfNotNull(homes.flatMap { it.second }.sortedByDescending(HomeVideos::dayOf).take(4).takeIf { it.isNotEmpty() }?.let { null to it }) else if (kind == MyFilesKind.HOME) homes else emptyList()
    rows.forEachIndexed { at, (name, list) ->
        whole("home-$at") {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(name ?: stringResource(R.string.my_files_home_videos), style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary)
                if (name != null) Text(videosLabel(list.size), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
            }
        }
        list.chunked(ACROSS).forEachIndexed { line, four ->
            whole("home-$at-$line") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    four.forEach { f -> HomeCard(f, f.place in state.away, corner) { if (f.place in state.away) onPlay(f, false, false) else page.open(FileWindow.Video(f)) } }
                    repeat(ACROSS - four.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    val empty = if (kind == MyFilesKind.HOME) homes.isEmpty() else kind != MyFilesKind.ALL && titles.none { it.title.tv == (kind == MyFilesKind.SHOWS) }
    if (state.scan == null && (empty || state.files.isEmpty())) whole("none") { FileNote(stringResource(R.string.my_files_none_here)) }
}

private const val ACROSS = 4

/** A folder, or a file by its own name. [video] is the one its picture is taken from. */
private class DirCard(
    val key: String, val name: String, val video: MyFile?, val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val about: @Composable () -> String, val folder: Boolean = false, val onClick: () -> Unit
)

private fun LazyGridScope.cards(part: String, cards: List<DirCard>, state: MyFilesState, page: MyFilesPage, corner: Dp, land: Boolean = true) {
    // Opening a folder takes the card with the remote away: the first one takes over, or the folder just left.
    val landing = if (!land) null else page.land?.let { l -> if (l == "") cards.firstOrNull()?.key else l }
    cards.chunked(ACROSS).forEach { four ->
        item(key = "$part-${four.first().key}", span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                four.forEach { c ->
                    androidx.compose.runtime.key(c.key) {
                        val context = LocalContext.current
                        val away = c.video != null && c.video.place in state.away
                        val look by produceState(c.video?.let { HomeVideos.known(context, it) }, c.video?.key, c.video?.size, away) {
                            if (value == null && c.video != null && !away) value = HomeVideos.look(context, c.video)
                        }
                        Box(Modifier.weight(1f)) {
                            FileCard(
                                picture = look?.picture, shape = 16f / 9f, corner = corner, name = c.name,
                                about = if (away) stringResource(R.string.my_files_card_away) else c.about(), mark = null,
                                length = if (c.folder) null else look?.lengthMs?.takeIf { it > 0 }?.let { android.text.format.DateUtils.formatElapsedTime(it / 1000) },
                                done = null, away = away, onClick = c.onClick, onLong = null, icon = c.icon, badge = c.folder,
                                modifier = Modifier.landing(page, c.key == landing)
                            )
                        }
                    }
                }
                repeat(ACROSS - four.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private fun LazyGridScope.folders(state: MyFilesState, page: MyFilesPage, corner: Dp, onPlay: (MyFile, Boolean, Boolean) -> Unit) {
    val at = page.folder?.takeIf { (id, _) -> state.places.any { it.id == id } }
    if (at == null) return cards("dir", state.places.map { p ->
        val files = state.files.filter { it.place == p.id }
        DirCard(p.id, p.name, files.firstOrNull(), Icons.Default.Folder, { listOf(p.on, videosLabel(files.size)).filter { it.isNotEmpty() }.joinToString(", ") }, folder = true) { page.folder = p.id to ""; page.land = "" }
    }, state, page, corner)
    val (place, path) = at
    val under = state.files.filter { it.place == place && (path.isEmpty() || it.path.startsWith("$path/")) }
    val rest = { f: MyFile -> if (path.isEmpty()) f.path else f.path.removePrefix("$path/") }
    item(key = "dir-here", span = { GridItemSpan(maxLineSpan) }) { FileNote(listOf(state.places.first { it.id == place }.name, path).filter { it.isNotEmpty() }.joinToString("/")) }
    val inside = under.filter { '/' in rest(it) }.groupBy { rest(it).substringBefore('/') }.toList().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.first }).map { (name, files) ->
        val full = if (path.isEmpty()) name else "$path/$name"
        DirCard("$place/$full/", name, files.first(), Icons.Default.Folder, { videosLabel(files.size) }, folder = true) { page.folder = place to full; page.land = "" }
    }
    cards("dir", inside + under.filter { '/' !in rest(it) }.map { f ->
        DirCard(f.key, f.name, f, if (f.home) Icons.Default.Videocam else Icons.Default.Movie, { listOfNotNull(f.title?.let { nameOf(it) }, MyFiles.sizeOf(f.size)).joinToString(", ") }) {
            if (f.home) page.open(FileWindow.Video(f)) else onPlay(f, false, false)
        }
    }, state, page, corner)
}

/** Takes the remote when [here], once it is on screen. */
@Composable
private fun Modifier.landing(page: MyFilesPage, here: Boolean): Modifier {
    val spot = remember { FocusRequester() }
    LaunchedEffect(here) {
        if (!here) return@LaunchedEffect
        repeat(8) {
            withFrameNanos { }
            if (runCatching { spot.requestFocus() }.getOrDefault(false)) { page.land = null; return@LaunchedEffect }
        }
        page.land = null
    }
    return focusRequester(spot)
}

@Composable
private fun nameOf(t: com.nuvio.tv.myfiles.FileTitle): String =
    if (t.tv && t.season != null && t.episode != null) "${t.name} S${t.season} E${t.episode}" else t.name

@Composable
private fun NothingYet(onAdd: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(Icons.Default.Folder, null, Modifier.size(56.dp), tint = NuvioTheme.colors.TextSecondary)
        Text(stringResource(R.string.my_files_empty_title), style = MaterialTheme.typography.headlineSmall, color = NuvioTheme.colors.TextPrimary)
        Text(stringResource(R.string.my_files_empty_text), Modifier.widthIn(max = 560.dp), style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary, textAlign = TextAlign.Center)
        SmallButton(stringResource(R.string.my_files_add_folder), false, onAdd)
    }
}

@Composable
private fun KindsRow(page: MyFilesPage, kind: MyFilesKind, unmatched: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        // A second line when they don't fit: a longer language, or larger text.
        androidx.compose.foundation.layout.FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { MyFilesKind.entries.filter { it != MyFilesKind.UNMATCHED || unmatched > 0 }.forEach { k ->
            SmallButton(
                when (k) {
                    MyFilesKind.ALL -> stringResource(R.string.my_files_all)
                    MyFilesKind.MOVIES -> stringResource(R.string.my_files_movies)
                    MyFilesKind.SHOWS -> stringResource(R.string.my_files_shows)
                    MyFilesKind.HOME -> stringResource(R.string.my_files_home_videos)
                    MyFilesKind.FOLDERS -> stringResource(R.string.my_files_folders)
                    MyFilesKind.UNMATCHED -> stringResource(R.string.my_files_unmatched, unmatched)
                }, k == kind, { page.kind = k; page.folder = null; page.notice = null },
                Modifier.landing(page, k == kind && page.land == "" && page.folder == null)
            )
        } }
        SmallButton(stringResource(R.string.my_files_add), null, { page.open(FileWindow.Where()) })
        SmallButton(stringResource(R.string.my_files_manage), null, { page.open(FileWindow.Manage()) })
    }
}

/** [on] is null for a button that isn't one of a choice. */
@Composable
private fun SmallButton(text: String, on: Boolean?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val rest = if (on == true) NuvioTheme.colors.FocusBackground else buttonGray()
    Button(
        onClick = onClick,
        modifier = modifier.semantics { if (on != null) { role = Role.Tab; selected = on } },
        colors = ButtonDefaults.colors(containerColor = rest, contentColor = NuvioTheme.colors.TextPrimary, focusedContainerColor = buttonFocusFill(rest), focusedContentColor = buttonFocusInk()),
        shape = ButtonDefaults.shape(RoundButtonShape),
        border = buttonBorder(),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp)
    ) { Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
}

@Composable
private fun RowScope.HomeCard(f: MyFile, away: Boolean, corner: Dp, onClick: () -> Unit) {
    val context = LocalContext.current
    val look by produceState(HomeVideos.known(context, f), f.key, f.size, away) { if (value == null && !away) value = HomeVideos.look(context, f) }
    val spot = remember(f.key) { HomeVideos.spot(context, HomeVideos.idOf(f)) }
    Box(Modifier.weight(1f)) {
        FileCard(
            picture = look?.picture, shape = 16f / 9f, corner = corner, name = f.name.substringBeforeLast('.'),
            about = if (away) stringResource(R.string.my_files_card_away) else dayLabel(HomeVideos.dayOf(f)),
            mark = null, length = look?.lengthMs?.takeIf { it > 0 }?.let { android.text.format.DateUtils.formatElapsedTime(it / 1000) },
            done = spot?.let { (at, length, _) -> if (length > 0) at.toFloat() / length else null }, away = away, onClick = onClick, onLong = null
        )
    }
}

@Composable
private fun Bar(done: Float, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.22f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(done.coerceIn(0f, 1f)).background(NuvioTheme.colors.FocusBackground))
    }
}

private fun isOk(code: Int) = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER || code == AndroidKeyEvent.KEYCODE_ENTER || code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER

@Composable
private fun FileCard(
    picture: Any?, shape: Float, corner: Dp, name: String, about: String, mark: String?, length: String?, done: Float?, away: Boolean,
    onClick: () -> Unit, onLong: (() -> Unit)?, modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Default.Videocam,
    /** The icon stays on the picture too: a folder is not mistaken for a video. */
    badge: Boolean = false
) {
    var held by remember { mutableStateOf(false) }
    val tracker = rememberLongPressKeyTracker()
    Column(Modifier.fillMaxWidth().alpha(if (away) 0.45f else 1f), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
        Card(
            onClick = { if (held) held = false else onClick() },
            modifier = modifier.fillMaxWidth().onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                if (onLong == null) return@onPreviewKeyEvent false
                val hold = { held = true; onLong() }
                if (key.action == AndroidKeyEvent.ACTION_DOWN && key.keyCode == AndroidKeyEvent.KEYCODE_MENU) { hold(); return@onPreviewKeyEvent true }
                if (tracker.handle(key, ::isOk) { hold() }) {
                    if (key.action == AndroidKeyEvent.ACTION_UP) held = false
                    return@onPreviewKeyEvent true
                }
                if (key.action == AndroidKeyEvent.ACTION_UP && held && (isOk(key.keyCode) || key.keyCode == AndroidKeyEvent.KEYCODE_MENU)) { held = false; return@onPreviewKeyEvent true }
                false
            },
            shape = CardDefaults.shape(RoundedCornerShape(corner)),
            colors = CardDefaults.colors(containerColor = buttonGray(), focusedContainerColor = buttonGray()),
            scale = CardDefaults.scale(focusedScale = 1.04f, pressedScale = 0.98f)
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(shape), contentAlignment = Alignment.Center) {
                if (picture != null) AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else if (shape > 1f) Icon(icon, null, Modifier.size(32.dp), tint = NuvioTheme.colors.TextTertiary)
                else Text(name, Modifier.padding(NuvioTheme.spacing.sm), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
                if (badge && picture != null) Icon(icon, null, Modifier.align(Alignment.BottomStart).padding(7.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.72f)).padding(4.dp).size(18.dp), tint = Color.White)
                if (mark != null) Mark(mark, Modifier.align(Alignment.TopEnd))
                if (length != null) Mark(length, Modifier.align(Alignment.BottomEnd).padding(bottom = if (done != null) 6.dp else 0.dp))
                if (done != null && done > 0f) Bar(done, Modifier.align(Alignment.BottomCenter).padding(8.dp).fillMaxWidth().height(4.dp))
            }
        }
        Text(name, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 4, overflow = TextOverflow.Ellipsis)
        Text(about, style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Mark(text: String, modifier: Modifier) = Box(modifier.padding(7.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 7.dp, vertical = 2.dp)) {
    Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = Color.White)
}
