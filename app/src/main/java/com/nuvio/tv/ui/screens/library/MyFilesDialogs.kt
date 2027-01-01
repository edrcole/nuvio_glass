package com.nuvio.tv.ui.screens.library

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.nuvio.tv.livetv.home.HomeLiveRow
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.livetv.record.DriveFolders
import com.nuvio.tv.livetv.record.SmbClient
import com.nuvio.tv.livetv.record.SmbConfig
import com.nuvio.tv.myfiles.DriveSpot
import com.nuvio.tv.myfiles.Entry
import com.nuvio.tv.myfiles.FileDrives
import com.nuvio.tv.myfiles.FileKind
import com.nuvio.tv.myfiles.FileNames
import com.nuvio.tv.myfiles.FilePlace
import com.nuvio.tv.myfiles.FileSpot
import com.nuvio.tv.myfiles.FileTitle
import com.nuvio.tv.myfiles.HomeVideos
import com.nuvio.tv.myfiles.MyFile
import com.nuvio.tv.myfiles.MyFiles
import com.nuvio.tv.myfiles.MyFilesState
import com.nuvio.tv.myfiles.ShareSpot
import com.nuvio.tv.myfiles.TitleOffer
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.settings.FormField
import com.nuvio.tv.ui.screens.settings.SmbFindDialog
import com.nuvio.tv.ui.screens.settings.SmbPhoneDialog
import com.nuvio.tv.ui.screens.settings.SourceFormDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.buttonFocusFill
import com.nuvio.tv.ui.theme.buttonFocusInk
import com.nuvio.tv.ui.theme.buttonGray
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Where a folder is being picked: a drive, or a computer's shared folder. */
internal class FileRoot(val name: String, val drive: DriveFolders.Drive? = null, val share: SmbConfig? = null, val shareId: String? = null)

/** The windows of the My Files page, one on top of the other. */
internal sealed class FileWindow {
    /** The row the remote was on, for coming back to it. */
    var at: String? = null

    class Where : FileWindow()
    class Browse(val root: FileRoot, val path: String) : FileWindow()
    class Holds(val root: FileRoot?, val path: String, val place: FilePlace? = null) : FileWindow()
    class Find : FileWindow()
    class Phone : FileWindow()
    class Login(val config: SmbConfig?) : FileWindow()
    class Shares(val config: SmbConfig) : FileWindow()
    class Manage : FileWindow()
    class One(val id: String) : FileWindow()
    class Video(val file: MyFile) : FileWindow()
    class What(val file: MyFile, val words: String? = null) : FileWindow()
    class Search(val file: MyFile) : FileWindow()
    class Season(val file: MyFile, val title: FileTitle) : FileWindow()
    class Episode(val file: MyFile, val title: FileTitle, val season: Int, val count: Int) : FileWindow()
}

/** What the My Files page is showing. It outlives leaving the page for a video or a title. */
@Stable
internal class MyFilesPage {
    var kind by mutableStateOf(MyFilesKind.ALL)
    /** The folder open under Folders: its place and its path there. */
    var folder by mutableStateOf<Pair<String, String>?>(null)
    val windows = mutableStateListOf<FileWindow>()
    var notice by mutableStateOf<String?>(null)

    /** The row that takes the remote next ("" is the first one); null when it can stay where it is. */
    var land by mutableStateOf<String?>(null)

    fun open(w: FileWindow) { windows += w }
    /** Up one folder; false at the top. */
    fun up(): Boolean {
        val (place, path) = folder ?: return false
        land = if (path.isEmpty()) place else "$place/$path/"
        folder = if (path.isEmpty()) null else place to path.substringBeforeLast('/', "")
        return true
    }
    fun back() { windows.removeLastOrNull() }
    fun close() = windows.clear()
}

internal enum class MyFilesKind { ALL, MOVIES, SHOWS, HOME, FOLDERS, UNMATCHED }

@Composable
internal fun kindLabel(kind: FileKind): String = stringResource(
    when (kind) {
        FileKind.TITLES -> R.string.my_files_holds_titles
        FileKind.HOME -> R.string.my_files_home_videos
        FileKind.BOTH -> R.string.my_files_holds_both
    }
)

@Composable
internal fun videosLabel(count: Int): String = pluralStringResource(R.plurals.my_files_videos, count, count)

/** "2 hr 28 min", or "12:41" for something short. */
internal fun lengthLabel(context: Context, ms: Long): String {
    val minutes = (ms / 60_000).toInt()
    return if (minutes < 60) android.text.format.DateUtils.formatElapsedTime(ms / 1000)
    else context.getString(R.string.my_files_hours_minutes, minutes / 60, minutes % 60)
}

internal fun dayLabel(ms: Long): String = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(ms))

@Composable
internal fun MyFilesWindows(state: MyFilesState, page: MyFilesPage, onPlay: (MyFile, startOver: Boolean, wholeFolder: Boolean) -> Unit) {
    val top = page.windows.lastOrNull() ?: return
    key(top) {
        when (top) {
            is FileWindow.Where -> WhereWindow(page, top)
            is FileWindow.Browse -> BrowseWindow(page, top)
            is FileWindow.Holds -> HoldsWindow(page, top)
            is FileWindow.Find -> SmbFindDialog(onDismiss = page::back, onPick = { host ->
                page.back()
                page.open(FileWindow.Login(SmbConfig(host = host, share = "")))
            })
            is FileWindow.Phone -> PhoneWindow(page)
            is FileWindow.Login -> LoginWindow(page, top)
            is FileWindow.Shares -> SharesWindow(page, top)
            is FileWindow.Manage -> ManageWindow(state, page, top)
            is FileWindow.One -> OneWindow(state, page, top)
            is FileWindow.Video -> VideoWindow(page, top, onPlay)
            is FileWindow.What -> WhatWindow(page, top, onPlay)
            is FileWindow.Search -> SearchWindow(page, top)
            is FileWindow.Season -> SeasonWindow(page, top)
            is FileWindow.Episode -> EpisodeWindow(page, top)
        }
    }
}

// ---------------------------------------------------------------------- adding a folder

@Composable
private fun WhereWindow(page: MyFilesPage, w: FileWindow) {
    val context = LocalContext.current
    var access by remember { mutableStateOf(FileDrives.hasAccess(context)) }
    var asked by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        access = ok
        if (!ok) problem = context.getString(R.string.my_files_access_no)
    }
    // Back from Android's settings page.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (asked) {
            asked = false
            access = FileDrives.hasAccess(context)
            if (!access) problem = context.getString(R.string.my_files_access_no)
        }
    }
    // Drives plugged in while this is open turn up by themselves.
    val drives by produceState(emptyList<Pair<DriveFolders.Drive, String>>(), access) {
        while (access) {
            value = withContext(Dispatchers.IO) { FileDrives.list(context).map { it to space(context, it) } }
            delay(2_000)
        }
    }
    val shares = remember { MyFiles.knownShares() }
    FileWindowFrame(page, w, stringResource(R.string.my_files_where), problem) { row ->
        heading(R.string.my_files_usb)
        if (!access) item("access") {
            row.Row("access", stringResource(R.string.my_files_access), stringResource(R.string.my_files_access_help), Icons.Default.Lock) {
                problem = null
                if (FileDrives.asksPermission) permission.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                else if (DriveFolders.openAccessSettings(context)) asked = true
                else problem = context.getString(R.string.my_files_access_missing)
            }
        }
        val usb = drives.filter { !it.first.primary }
        if (access && usb.isEmpty()) item("none") { FileNote(stringResource(R.string.my_files_no_drives)) }
        usb.forEach { (d, space) ->
            item("d" + d.id) { row.Row("d" + d.id, driveName(d), space, Icons.Default.Usb) { page.open(FileWindow.Browse(FileRoot(driveName(context, d), d), "")) } }
        }
        heading(R.string.my_files_network)
        shares.forEach { (id, c) ->
            item("s$id") {
                row.Row("s$id", c.host, if (id == FilePlace.RECORDINGS) stringResource(R.string.my_files_share_recordings) else c.share, Icons.Default.Computer) {
                    page.open(FileWindow.Browse(FileRoot(c.host, share = c.copy(folder = ""), shareId = id), ""))
                }
            }
        }
        item("find") { row.Row("find", stringResource(R.string.my_files_find), stringResource(R.string.my_files_find_help), Icons.Default.Search) { page.open(FileWindow.Find()) } }
        item("phone") { row.Row("phone", stringResource(R.string.my_files_phone), null, Icons.Default.PhoneAndroid) { page.open(FileWindow.Phone()) } }
        item("type") { row.Row("type", stringResource(R.string.my_files_type), null, Icons.Default.Computer) { page.open(FileWindow.Login(null)) } }
        drives.firstOrNull { it.first.primary }?.let { (d, space) ->
            heading(R.string.my_files_this_tv)
            item("internal") { row.Row("internal", driveName(d), space, Icons.Default.Folder) { page.open(FileWindow.Browse(FileRoot(driveName(context, d), d), "")) } }
        }
    }
}

@Composable
private fun driveName(d: DriveFolders.Drive) = driveName(LocalContext.current, d)
private fun driveName(context: Context, d: DriveFolders.Drive) = when {
    d.primary -> context.getString(R.string.my_files_internal)
    // A drive without a name only has a code such as 1A2B-3C4D.
    d.label == d.id -> context.getString(R.string.my_files_usb_drive)
    else -> d.label
}

private fun space(context: Context, d: DriveFolders.Drive): String {
    val total = d.root.totalSpace
    val free = d.root.usableSpace
    fun size(b: Long) = android.text.format.Formatter.formatShortFileSize(context, b)
    return if (d.primary || total <= 0) context.getString(R.string.my_files_free, size(free))
    else context.getString(R.string.my_files_used, size(total - free), size(total))
}

/** What a folder holds, one level down. */
private data class Holding(val folders: Int, val videos: Int)

@Composable
private fun holdingLabel(h: Holding): String? {
    val folders = if (h.folders > 0) pluralStringResource(R.plurals.my_files_folders, h.folders, h.folders) else null
    val videos = if (h.videos > 0) videosLabel(h.videos) else null
    return listOfNotNull(folders, videos).joinToString(", ").ifEmpty { null }
}

@Composable
private fun BrowseWindow(page: MyFilesPage, w: FileWindow.Browse) {
    val spot: FileSpot = remember(w) { w.root.drive?.let { DriveSpot(it.root) } ?: ShareSpot(w.root.share!!, "") }
    val holdings = remember(w) { mutableStateMapOf<String, Holding>() }
    val entries by produceState<Result<List<Entry>>?>(null, w) {
        value = withContext(Dispatchers.IO) { runCatching { spot.list(w.path).filter { shownFolder(it) || isVideo(it) } } }
        val folders = value?.getOrNull().orEmpty().filter { it.folder }
        withContext(Dispatchers.IO) {
            for (f in folders) {
                val inside = try { spot.list(join(w.path, f.name)) } catch (e: CancellationException) { throw e } catch (_: Exception) { continue }
                holdings[f.name] = Holding(inside.count(::shownFolder), inside.count(::isVideo))
            }
        }
    }
    val name = w.path.substringAfterLast('/').ifEmpty { w.root.name }
    val list = entries?.getOrNull()
    val subtitle = when {
        entries == null -> stringResource(R.string.my_files_opening)
        list == null -> stringResource(if (w.root.share != null) R.string.my_files_share_failed else R.string.my_files_folder_failed)
        else -> stringResource(R.string.my_files_browse_help)
    }
    FileWindowFrame(page, w, name, subtitle) { row ->
        if (list != null) {
            item("use") {
                val videos = list.count { !it.folder }
                row.Row("use", stringResource(if (w.path.isNotEmpty()) R.string.my_files_use_folder else if (w.root.drive != null) R.string.my_files_use_drive else R.string.my_files_use_share),
                    if (videos > 0) videosLabel(videos) else stringResource(R.string.my_files_use_help), Icons.Default.Folder) { page.open(FileWindow.Holds(w.root, w.path)) }
            }
            list.filter { it.folder }.sortedBy { it.name.lowercase() }.forEach { f ->
                item("f" + f.name) { row.Row("f" + f.name, f.name, holdings[f.name]?.let { holdingLabel(it) }, Icons.Default.Folder) { page.open(FileWindow.Browse(w.root, join(w.path, f.name))) } }
            }
        } else if (entries != null) {
            if (w.root.share != null) item("login") {
                row.Row("login", stringResource(R.string.my_files_login_change), null, Icons.Default.Computer) { page.back(); page.open(FileWindow.Login(w.root.share)) }
            } else item("back") { row.Row("back", stringResource(R.string.my_files_go_back), null, Icons.Default.Folder) { page.back() } }
        }
    }
}

private fun join(path: String, name: String) = if (path.isEmpty()) name else "$path/$name"
private fun shownFolder(e: Entry) = e.folder && !e.name.startsWith(".") && e.name !in setOf("Android", "LOST.DIR", "System Volume Information", "\$RECYCLE.BIN", "@eaDir", "#recycle", "lost+found")
private fun isVideo(e: Entry) = !e.folder && FileNames.isVideo(e.name)

@Composable
private fun HoldsWindow(page: MyFilesPage, w: FileWindow.Holds) {
    val context = LocalContext.current
    fun chosen(kind: FileKind) {
        val place = w.place
        if (place != null) MyFiles.hold(place.id, kind) else {
            val root = w.root ?: return
            val share = root.share?.let { root.shareId ?: MyFiles.saveShare(it) }
            if (root.share != null && share == null) {
                page.notice = context.getString(R.string.my_files_login_not_saved)
                return page.close()
            }
            MyFiles.add(FilePlace(UUID.randomUUID().toString().take(8), w.path.substringAfterLast('/').ifEmpty { root.share?.share ?: root.name },
                root.name, kind, root.drive?.id, share, w.path))
        }
        page.kind = if (kind == FileKind.HOME) MyFilesKind.HOME else MyFilesKind.ALL
        page.close()
    }
    FileWindowFrame(page, w, stringResource(R.string.my_files_holds), stringResource(R.string.my_files_holds_later)) { row ->
        item("t") { row.Row("t", stringResource(R.string.my_files_holds_titles), stringResource(R.string.my_files_holds_titles_help), Icons.Default.Movie) { chosen(FileKind.TITLES) } }
        item("h") { row.Row("h", stringResource(R.string.my_files_home_videos), stringResource(R.string.my_files_holds_home_help), Icons.Default.Videocam) { chosen(FileKind.HOME) } }
        item("b") { row.Row("b", stringResource(R.string.my_files_holds_both), stringResource(R.string.my_files_holds_both_help), Icons.Default.HelpOutline) { chosen(FileKind.BOTH) } }
    }
}

// ---------------------------------------------------------------------- shared folders

/** After a login: straight to its folder, or to the list of what the computer shares. */
private fun MyFilesPage.goTo(c: SmbConfig) {
    if (c.share.isBlank()) open(FileWindow.Shares(c))
    else open(FileWindow.Browse(FileRoot(c.host, share = c.copy(folder = "")), c.folder.replace('\\', '/').trim('/')))
}

@Composable
private fun PhoneWindow(page: MyFilesPage) {
    // The details arrive on another thread.
    var sent by remember { mutableStateOf<SmbConfig?>(null) }
    LaunchedEffect(sent) {
        val c = sent ?: return@LaunchedEffect
        page.back()
        page.goTo(c)
    }
    SmbPhoneDialog(onDismiss = page::back, onDetails = { d ->
        sent = SmbConfig(d.host.trim(), d.port.toIntOrNull() ?: 445, d.share.trim().trim('/'), d.folder.trim(), d.domain.trim(), d.username.trim(), d.password)
    })
}

@Composable
private fun LoginWindow(page: MyFilesPage, w: FileWindow.Login) {
    val c = w.config
    val needed = stringResource(R.string.my_files_server_needed)
    SourceFormDialog(
        title = stringResource(R.string.my_files_share_title),
        fields = listOf(
            FormField(stringResource(R.string.iptv_settings_server), "192.168.1.10", c?.host.orEmpty()),
            FormField(stringResource(R.string.iptv_rec_smb_share), stringResource(R.string.my_files_share_empty), c?.share.orEmpty()),
            FormField(stringResource(R.string.iptv_settings_username), "", c?.username.orEmpty()),
            FormField(stringResource(R.string.iptv_settings_password), "", c?.password.orEmpty(), secret = true),
            FormField(stringResource(R.string.iptv_rec_smb_port), "445", (c?.port ?: 445).toString()),
            FormField(stringResource(R.string.iptv_rec_smb_domain), "", c?.domain.orEmpty())
        ),
        onDismiss = page::back,
        onSave = { v, _ ->
            page.back()
            page.goTo(SmbConfig(v[0].trim().removePrefix("smb://").trim('/', '\\'), v[4].toIntOrNull()?.takeIf { it in 1..65535 } ?: 445, v[1].trim().trim('/', '\\'), "", v[5].trim(), v[2].trim(), v[3]))
        },
        preserveWhitespaceAt = setOf(3),
        validate = { v -> if (v[0].isBlank()) needed else null }
    )
}

@Composable
private fun SharesWindow(page: MyFilesPage, w: FileWindow.Shares) {
    val shares by produceState<List<String>?>(null, w) {
        value = withContext(Dispatchers.IO) { SmbClient.listShares(w.config.host, w.config.username, w.config.password, w.config.domain) }
    }
    val subtitle = when {
        shares == null -> stringResource(R.string.my_files_opening)
        shares!!.isEmpty() -> stringResource(R.string.my_files_no_shares)
        else -> stringResource(R.string.my_files_pick_share)
    }
    FileWindowFrame(page, w, w.config.host, subtitle) { row ->
        shares.orEmpty().forEach { s ->
            item(s) { row.Row(s, s, null, Icons.Default.Folder) { page.goTo(w.config.copy(share = s)) } }
        }
        if (shares?.isEmpty() == true) item("!login") {
            row.Row("!login", stringResource(R.string.my_files_login_change), null, Icons.Default.Computer) { page.back(); page.open(FileWindow.Login(w.config)) }
        }
    }
}

// ---------------------------------------------------------------------- folders and scanning

@Composable
internal fun placeLabel(state: MyFilesState, p: FilePlace): String {
    val on = stringResource(if (p.isShare) R.string.my_files_on_network else R.string.my_files_on_drive, p.on)
    val count = remember(state.files, p.id) { state.files.count { it.place == p.id } }
    return on + ", " + if (p.id in state.away) stringResource(R.string.my_files_not_connected) else videosLabel(count)
}

@Composable
private fun ManageWindow(state: MyFilesState, page: MyFilesPage, w: FileWindow) {
    val context = LocalContext.current
    val changes by HomeVideos.changes.collectAsState()
    val onHome = remember(changes) { HomeVideos.onHome(context) }
    val setup: com.nuvio.tv.livetv.home.HomeRowsSetupViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val homeRows by setup.rows.collectAsState()
    FileWindowFrame(page, w, stringResource(R.string.my_files_manage), null) { row ->
        state.places.forEach { p ->
            item(p.id) {
                row.Row(p.id, p.name, placeLabel(state, p), if (p.kind == FileKind.HOME) Icons.Default.Videocam else Icons.Default.Movie, tag = kindLabel(p.kind)) { page.open(FileWindow.One(p.id)) }
            }
        }
        item("add") { row.Row("add", stringResource(R.string.my_files_add_folder), null, Icons.Default.Folder) { page.open(FileWindow.Where()) } }
        heading(R.string.my_files_scanning)
        item("scan") {
            row.Row("scan", stringResource(R.string.my_files_look), stringResource(R.string.my_files_look_help), Icons.Default.Refresh) { MyFiles.scan(again = true); page.close() }
        }
        listOf(
            Triple(HomeLiveRow.FILES_TITLES, R.string.my_files_row_titles, R.string.my_files_row_titles_help),
            Triple(HomeLiveRow.FILES_HOME, R.string.my_files_row_home, R.string.my_files_row_home_help)
        ).forEach { (source, title, help) ->
            item("row-$source") {
                val here = homeRows.firstOrNull { it.kind == HomeLiveRow.KIND_FILES && it.source == source }
                row.Row("row-$source", stringResource(title), stringResource(help), if (source == HomeLiveRow.FILES_HOME) Icons.Default.Videocam else Icons.Default.Movie,
                    tag = stringResource(if (here != null) R.string.my_files_on else R.string.my_files_off)) {
                    if (here != null) setup.remove(here) else setup.add(HomeLiveRow.files(source))
                }
            }
        }
        item("home") {
            row.Row("home", stringResource(R.string.my_files_on_home), stringResource(R.string.my_files_on_home_help), Icons.Default.Videocam,
                tag = stringResource(if (onHome) R.string.my_files_on else R.string.my_files_off)) { HomeVideos.setOnHome(context, !onHome) }
        }
    }
}

@Composable
private fun OneWindow(state: MyFilesState, page: MyFilesPage, w: FileWindow.One) {
    val p = state.places.firstOrNull { it.id == w.id }
    if (p == null) {
        LaunchedEffect(Unit) { page.back() }
        return
    }
    FileWindowFrame(page, w, p.name, placeLabel(state, p)) { row ->
        item("kind") { row.Row("kind", stringResource(R.string.my_files_holds), kindLabel(p.kind), Icons.Default.Movie) { page.open(FileWindow.Holds(null, "", p)) } }
        item("scan") { row.Row("scan", stringResource(R.string.my_files_look), null, Icons.Default.Refresh) { MyFiles.scan(listOf(p.id), again = true); page.close() } }
        item("drop") { row.Row("drop", stringResource(R.string.my_files_remove), stringResource(R.string.my_files_remove_help), Icons.Default.Folder) { MyFiles.remove(p.id); page.back() } }
    }
}

// ---------------------------------------------------------------------- one video

@Composable
private fun VideoWindow(page: MyFilesPage, w: FileWindow.Video, onPlay: (MyFile, Boolean, Boolean) -> Unit) {
    val context = LocalContext.current
    val f = w.file
    val look by produceState(HomeVideos.known(context, f), f) { value = HomeVideos.look(context, f) ?: value }
    val spot = remember(f) { HomeVideos.spot(context, HomeVideos.idOf(f)) }
    val about = listOfNotNull(dayLabel(HomeVideos.dayOf(f)), look?.lengthMs?.takeIf { it > 0 }?.let { lengthLabel(context, it) }).joinToString(", ")
    FileWindowFrame(page, w, f.name.substringBeforeLast('.'), about) { row ->
        if (spot != null) {
            item("resume") { row.Row("resume", stringResource(R.string.my_files_resume), stringResource(R.string.my_files_resume_help, android.text.format.DateUtils.formatElapsedTime(spot.first / 1000)), Icons.Default.PlayArrow) { page.close(); onPlay(f, false, false) } }
            item("over") { row.Row("over", stringResource(R.string.my_files_start_over), null, Icons.Default.PlayArrow) { page.close(); onPlay(f, true, false) } }
        } else item("play") { row.Row("play", stringResource(R.string.my_files_play), null, Icons.Default.PlayArrow) { page.close(); onPlay(f, false, false) } }
        item("all") { row.Row("all", stringResource(R.string.my_files_play_folder), stringResource(R.string.my_files_play_folder_help), Icons.Default.Folder) { page.close(); onPlay(f, true, true) } }
        item("what") { row.Row("what", stringResource(R.string.my_files_not_home), null, Icons.Default.HelpOutline) { page.open(FileWindow.What(f)) } }
    }
}

@Composable
private fun WhatWindow(page: MyFilesPage, w: FileWindow.What, onPlay: (MyFile, Boolean, Boolean) -> Unit) {
    val context = LocalContext.current
    val f = w.file
    val guess = remember(f) { FileNames.guess(f.path) }
    val length by produceState<Long?>(null, f) { value = HomeVideos.lengthOf(f) }
    var failed by remember { mutableStateOf(false) }
    val offers by produceState<List<TitleOffer>?>(null, w) {
        // A camera's own name says nothing, and stays on this device.
        val words = w.words ?: guess.title.takeIf { !guess.camera && !f.home && it.length > 1 }
        value = if (words == null) emptyList() else MyFiles.finder().offers(words, guess.isEpisode).also { failed = it == null }.orEmpty()
    }
    fun same(o: TitleOffer) = length?.let { l -> o.minutes?.let { abs(it - l / 60_000) <= 3 } } == true
    val sorted = offers.orEmpty().sortedByDescending(::same)
    val about = listOfNotNull(length?.let { lengthLabel(context, it) }, FileNames.quality(f.path) ?: MyFiles.sizeOf(f.size)).joinToString(", ")
    val note = when {
        failed -> stringResource(R.string.my_files_what_offline)
        w.words != null && offers?.isEmpty() == true -> stringResource(R.string.my_files_what_none)
        sorted.any(::same) -> stringResource(R.string.my_files_what_length)
        else -> null
    }
    var busy by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<TitleOffer?>(null) }
    LaunchedEffect(picked) {
        val o = picked ?: return@LaunchedEffect
        val t = MyFiles.finder().complete(o.title)
        if (t.tv && guess.episode == null) page.open(FileWindow.Season(f, t)) else page.finish(context, f, t.copy(season = guess.season, episode = guess.episode, lastEpisode = guess.lastEpisode))
        busy = false
        picked = null
    }
    FileWindowFrame(page, w, stringResource(R.string.my_files_what, f.name), listOfNotNull(about, note).joinToString(". ")) { row ->
        sorted.forEach { o ->
            val id = (if (o.title.tv) "s" else "m") + o.title.tmdb
            item(id) {
                val kind = if (o.title.tv) stringResource(R.string.my_files_show) else o.minutes?.takeIf { it > 0 }?.let { lengthLabel(context, it * 60_000L) }
                row.Row(id, o.title.name, listOfNotNull(o.title.year?.toString(), kind).joinToString(", "), Icons.Default.Movie, picture = o.title.poster) {
                    if (!busy) { busy = true; picked = o }
                }
            }
        }
        item("search") { row.Row("search", stringResource(R.string.my_files_search), null, Icons.Default.Search) { page.open(FileWindow.Search(f)) } }
        if (!f.home) item("home") {
            row.Row("home", stringResource(R.string.my_files_is_home), stringResource(R.string.my_files_is_home_help), Icons.Default.Videocam) {
                MyFiles.choose(f, null, true)
                page.notice = context.getString(R.string.my_files_moved_home)
                page.land = ""
                page.close()
            }
        }
        item("play") { row.Row("play", stringResource(R.string.my_files_play_it), null, Icons.Default.PlayArrow) { page.close(); onPlay(f, false, false) } }
    }
}

private fun MyFilesPage.finish(context: Context, f: MyFile, t: FileTitle) {
    MyFiles.choose(f, t, false)
    notice = context.getString(R.string.my_files_matched, t.name)
    land = ""
    close()
}

@Composable
private fun SearchWindow(page: MyFilesPage, w: FileWindow.Search) {
    val guess = remember(w) { FileNames.guess(w.file.path) }
    SourceFormDialog(
        title = stringResource(R.string.my_files_search),
        fields = listOf(FormField(stringResource(R.string.my_files_search_title), "", if (guess.camera) "" else guess.title)),
        onDismiss = page::back,
        onSave = { v, _ -> page.back(); if (v[0].isNotBlank()) page.open(FileWindow.What(w.file, v[0].trim())) }
    )
}

@Composable
private fun SeasonWindow(page: MyFilesPage, w: FileWindow.Season) {
    val seasons by produceState<List<Pair<Int, Int>>?>(null, w) { value = MyFiles.finder().seasons(w.title) }
    FileWindowFrame(page, w, stringResource(R.string.my_files_which_season), w.title.name) { row ->
        seasons.orEmpty().forEach { (n, count) ->
            item("s$n") {
                row.Row("s$n", if (n == 0) stringResource(R.string.my_files_specials) else stringResource(R.string.my_files_season, n), pluralStringResource(R.plurals.my_files_episodes, count, count), Icons.Default.Folder) {
                    page.open(FileWindow.Episode(w.file, w.title, n, count))
                }
            }
        }
    }
}

@Composable
private fun EpisodeWindow(page: MyFilesPage, w: FileWindow.Episode) {
    val context = LocalContext.current
    FileWindowFrame(page, w, stringResource(R.string.my_files_which_episode), w.title.name) { row ->
        (1..w.count).forEach { n ->
            item("e$n") { row.Row("e$n", stringResource(R.string.my_files_episode, n), null, Icons.Default.PlayArrow) { page.finish(context, w.file, w.title.copy(season = w.season, episode = n)) } }
        }
    }
}

// ---------------------------------------------------------------------- how the windows look

internal class FileRows(private val w: FileWindow, private val first: FocusRequester) {
    /** One line of a window. The remote comes back to the one it left. */
    @Composable
    fun Row(id: String, title: String, help: String?, icon: ImageVector, picture: String? = null, tag: String? = null, onClick: () -> Unit) {
        FileRow(title, help, icon, picture, tag, onClick, Modifier
            .then(if (w.at == id) Modifier.focusRequester(first) else Modifier)
            .onFocusChanged { if (it.isFocused) w.at = id })
    }
}

@Composable
internal fun FileRow(title: String, help: String?, icon: ImageVector, picture: String?, tag: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = com.nuvio.tv.ui.theme.rowBorder(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = buttonGray(), contentColor = NuvioTheme.colors.TextPrimary,
            focusedContainerColor = buttonFocusFill(), focusedContentColor = buttonFocusInk()
        )
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (picture != null) AsyncImage(picture, null, Modifier.size(32.dp, 48.dp).clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
            else Icon(icon, null, Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (!help.isNullOrEmpty()) Text(help, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = 0.72f))
            }
            if (tag != null) Text(tag, Modifier.clip(RoundedCornerShape(50)).background(LocalContentColor.current.copy(alpha = 0.12f)).padding(horizontal = 9.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
internal fun FileNote(text: String) = Text(text, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)

private fun LazyListScope.heading(text: Int) = item("h$text") {
    Text(stringResource(text), Modifier.padding(top = 8.dp, bottom = 2.dp), style = MaterialTheme.typography.labelMedium, color = NuvioTheme.colors.TextSecondary)
}

@Composable
private fun FileWindowFrame(page: MyFilesPage, w: FileWindow, title: String, subtitle: String?, rows: LazyListScope.(FileRows) -> Unit) {
    NuvioDialog(onDismiss = page::back, title = title, subtitle = subtitle, width = 680.dp, usePlatformDefaultWidth = false) {
        val list = rememberLazyListState()
        val left = remember { FocusRequester() }
        val inside = remember { FocusRequester() }
        var focused by remember { mutableStateOf(false) }
        val scope = remember(w) { FileRows(w, left) }
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).focusRequester(inside).onFocusChanged { focused = it.hasFocus },
            // Room for the ring of the first and the last row.
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) { rows(scope) }
        // Rows can turn up late, and the one with the remote can go: there is always a place for it.
        LaunchedEffect(focused) {
            var tries = 0
            while (!focused) {
                val done = w.at != null && tries < 6 && runCatching { left.requestFocus() }.getOrDefault(false)
                if (!done) runCatching { inside.requestFocus() }
                tries++
                delay(70)
            }
        }
    }
}
