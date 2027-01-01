package com.nuvio.tv.myfiles

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Immutable
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.PlayerSessionTracker
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.livetv.record.DriveFolders
import com.nuvio.tv.livetv.record.SmbConfig
import com.nuvio.tv.livetv.record.SmbSettings
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface MyFilesEntryPoint {
    fun tmdbService(): TmdbService
    fun tmdbApi(): TmdbApi
}

/** A scan under way: how many of [total] videos have been looked at in [place]. */
@Immutable
data class FileScan(val place: String, val done: Int, val total: Int)

@Immutable
data class MyFilesState(
    val places: List<FilePlace> = emptyList(),
    val files: List<MyFile> = emptyList(),
    /** Folders that can't be reached now: a drive that is unplugged or a computer that is off. */
    val away: Set<String> = emptySet(),
    val scan: FileScan? = null
)

/**
 * The viewer's own videos on USB drives and shared folders. They are only ever read: nothing here renames,
 * moves or deletes them. What was found is kept on this device, so an unplugged drive's titles stay listed.
 */
internal object MyFiles {
    const val GROUP = "My Files"
    const val BINGE_GROUP = "my-files"
    private const val DEEPEST = 10
    private const val SHARE_EVERY_MS = 6L * 60 * 60 * 1000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(MyFilesState())
    val state: StateFlow<MyFilesState> = _state.asStateFlow()

    private lateinit var app: Context
    private lateinit var store: MyFilesStore
    private var finder: TitleFinder? = null
    private val scanning = Mutex()
    private var job: Job? = null
    private var ready: Job? = null
    private var opened = false

    fun start(context: Context) {
        synchronized(this) {
            if (ready != null) return
            app = context.applicationContext
            store = MyFilesStore(app)
            MyFilesServer.opener = ::open
            ready = scope.launch {
                val (places, files) = store.read()
                _state.value = MyFilesState(places, files)
                refreshAway()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED); addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_REMOVED); addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    scope.launch {
                        // Android announces a drive a moment before it can be read.
                        if (intent.action == Intent.ACTION_MEDIA_MOUNTED) delay(1500)
                        refreshAway()
                        if (intent.action == Intent.ACTION_MEDIA_MOUNTED) scan(_state.value.places.filter { it.drive != null }.map { it.id })
                    }
                }
            }, filter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        }
    }

    /** Looks for new videos once after the app opens; shared folders at most every few hours. */
    fun lookOnOpen(context: Context) {
        start(context)
        if (opened) return
        opened = true
        scope.launch {
            ready?.join()
            val times = app.getSharedPreferences("my_files", Context.MODE_PRIVATE)
            val due = _state.value.places.filter { !it.isShare || System.currentTimeMillis() - times.getLong("at_${it.id}", 0L) > SHARE_EVERY_MS }
            scan(due.map { it.id })
        }
    }

    suspend fun loaded(context: Context): MyFilesState {
        start(context)
        ready?.join()
        return _state.value
    }

    // ------------------------------------------------------------------ folders

    fun shareOf(id: String): SmbConfig? = store.share(id)

    /** Shared folders whose login is known: the one for recordings and those added here. */
    fun knownShares(): List<Pair<String, SmbConfig>> =
        listOfNotNull(SmbSettings.load(app)?.let { FilePlace.RECORDINGS to it }) +
            store.shareIds().mapNotNull { id -> store.share(id)?.let { id to it } }

    /** Keeps a login and gives its id; an address already known keeps its own. */
    fun saveShare(config: SmbConfig): String? {
        val known = knownShares().firstOrNull { (id, c) -> id != FilePlace.RECORDINGS && c.host == config.host && c.share == config.share && c.folder == config.folder }
        val id = known?.first ?: UUID.randomUUID().toString().take(8)
        return id.takeIf { store.saveShare(id, config) }
    }

    fun add(place: FilePlace) {
        val same = _state.value.places.firstOrNull { it.drive == place.drive && it.share == place.share && it.path == place.path }
        if (same != null) return hold(same.id, place.kind)
        _state.update { it.copy(places = it.places + place) }
        save()
        scan(listOf(place.id))
    }

    /** What a folder holds was changed: everything in it that the viewer didn't choose is looked at again. */
    fun hold(id: String, kind: FileKind) {
        _state.update { s ->
            s.copy(places = s.places.map { if (it.id == id) it.copy(kind = kind) else it },
                files = s.files.map { if (it.place == id && !it.chosen) it.copy(title = null, home = false, looked = false) else it })
        }
        save()
        scan(listOf(id))
    }

    fun remove(id: String) {
        val share = _state.value.places.firstOrNull { it.id == id }?.share
        _state.update { s -> s.copy(places = s.places.filter { it.id != id }, files = s.files.filter { it.place != id }, away = s.away - id) }
        if (share != null && share != FilePlace.RECORDINGS && _state.value.places.none { it.share == share }) store.dropShare(share)
        save()
    }

    /** The viewer said what a video is. Others with the same name in that folder are the same show, so they follow. */
    fun choose(file: MyFile, title: FileTitle?, home: Boolean) {
        val guess = FileNames.guess(file.path)
        _state.update { s ->
            s.copy(files = s.files.map { f ->
                if (f.key == file.key) return@map f.copy(title = title, home = home, chosen = true, looked = true)
                if (title?.tv != true || f.chosen || f.home || f.place != file.place || f.title != null && f.title.contentId != file.title?.contentId) return@map f
                val g = FileNames.guess(f.path)
                if (!g.isEpisode || !guess.isEpisode || FileNames.plain(g.title) != FileNames.plain(guess.title)) f
                else f.copy(title = title.copy(season = g.season, episode = g.episode, lastEpisode = g.lastEpisode), chosen = true, looked = true)
            })
        }
        save()
    }

    private fun save() { scope.launch { val s = _state.value; store.write(s.places, s.files) } }

    fun finder(): TitleFinder = finder ?: EntryPointAccessors.fromApplication(app, MyFilesEntryPoint::class.java).let { e ->
        TitleFinder(e.tmdbService(), e.tmdbApi()).also { finder = it }
    }

    // ------------------------------------------------------------------ reaching the files

    /** The way into [place], or null while it can't be reached. */
    internal fun spot(place: FilePlace): FileSpot? {
        if (place.share != null) return store.share(place.share)?.let { ShareSpot(it, place.path) }
        if (!FileDrives.hasAccess(app)) return null
        val root = FileDrives.list(app).firstOrNull { it.id == place.drive }?.root ?: return null
        return DriveSpot(if (place.path.isEmpty()) root else File(root, place.path)).takeIf { it.at("").isDirectory }
    }

    private fun open(key: String): FileBytes {
        val place = _state.value.places.firstOrNull { it.id == key.substringBefore('\n') } ?: throw IOException("Not in My Files")
        val path = key.substringAfter('\n')
        // Links only lead to videos that were found and the subtitles next to them.
        val known = _state.value.files.any { f -> f.place == place.id && (f.path == path || f.subtitles.any { sub(f, it) == path }) }
        if (!known) throw IOException("Not in My Files")
        return (spot(place) ?: throw IOException("The drive isn't connected")).open(path)
    }

    /** Drives are checked every time; a shared folder counts as there until it fails to answer. */
    private fun refreshAway() = _state.update { s ->
        s.copy(away = s.places.filter { p -> if (p.isShare) p.id in s.away else spot(p) == null }.mapTo(HashSet()) { it.id })
    }

    fun checkConnected() {
        scope.launch {
            ready?.join()
            refreshAway()
            _state.value.places.filter { it.isShare }.forEach { p ->
                val there = runCatching { spot(p)?.list("") }.getOrNull() != null
                _state.update { it.copy(away = if (there) it.away - p.id else it.away + p.id) }
            }
        }
    }

    // ------------------------------------------------------------------ looking for videos

    /** Looks through these folders, or all of them. [again] also retries the ones that weren't recognized. */
    fun scan(ids: List<String>? = null, again: Boolean = false) {
        scope.launch {
            ready?.join()
            val before = job
            job = scope.launch {
                before?.join()
                scanning.withLock {
                    if (again) finder().forget()
                    try {
                        _state.value.places.filter { ids == null || it.id in ids }.forEach { scanOne(it, again) }
                    } finally {
                        _state.update { it.copy(scan = null) }
                    }
                }
            }
        }
    }

    private suspend fun scanOne(place: FilePlace, again: Boolean) {
        val spot = spot(place)
        val found = ArrayList<MyFile>()
        val unread = ArrayList<String>()
        val reached = spot != null && try {
            walk(spot, place, "", 0, found, unread)
            true
        } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        _state.update { it.copy(away = if (reached) it.away - place.id else it.away + place.id) }
        if (!reached) return
        val known = _state.value.files.filter { it.place == place.id }.associateBy { it.path }
        val now = found.map { f ->
            val old = known[f.path]?.takeIf { it.size == f.size || it.chosen } ?: return@map f
            f.copy(title = old.title, home = old.home, chosen = old.chosen, looked = old.looked && !(again && old.title == null && !old.chosen))
        } +
            // A folder that couldn't be read this time says nothing about its videos.
            known.values.filter { k -> unread.any { k.path.startsWith("$it/") } }
        if (_state.value.places.none { it.id == place.id }) return
        put(place.id, now)
        val left = now.filter { !it.looked && !it.chosen }
        var done = now.size - left.size
        _state.update { it.copy(scan = FileScan(place.name, done, now.size)) }
        var offline = 0
        val kind = _state.value.places.firstOrNull { it.id == place.id }?.kind ?: return
        for (f in left) {
            currentCoroutineContext().ensureActive()
            waitForPlayer()
            val next = decide(f, kind)
            if (next == null) offline++ else offline = 0
            if (next != null) _state.update { s -> s.copy(files = s.files.map { if (it.key == f.key && !it.chosen) next else it }) }
            done++
            _state.update { it.copy(scan = FileScan(place.name, done, now.size)) }
            if (done % 50 == 0) save()
            // No connection: the rest is looked up next time.
            if (offline >= 5) break
        }
        app.getSharedPreferences("my_files", Context.MODE_PRIVATE).edit().putLong("at_${place.id}", System.currentTimeMillis()).apply()
        save()
    }

    /** [f] with what it turned out to be; null when that can't be looked up now. */
    private suspend fun decide(f: MyFile, kind: FileKind): MyFile? {
        val guess = FileNames.guess(f.path)
        val looksHome = guess.camera || f.folder.split('/').any(FileNames::isHomeFolder)
        if (kind == FileKind.HOME || (kind == FileKind.BOTH && looksHome)) return f.copy(home = true, title = null, looked = true)
        // A camera's own name is never sent anywhere.
        if (guess.camera) return f.copy(looked = true)
        return when (val a = finder().find(guess)) {
            is TitleFinder.Answer.Found -> f.copy(title = a.title, looked = true)
            TitleFinder.Answer.Nothing -> f.copy(looked = true)
            TitleFinder.Answer.Offline -> null
        }
    }

    private fun put(place: String, files: List<MyFile>) =
        _state.update { s -> s.copy(files = s.files.filter { it.place != place } + files.sortedBy { it.path.lowercase() }) }

    private suspend fun walk(spot: FileSpot, place: FilePlace, path: String, depth: Int, into: MutableList<MyFile>, unread: MutableList<String>) {
        waitForPlayer()
        currentCoroutineContext().ensureActive()
        val entries = spot.list(path)
        val subtitles = entries.filter { !it.folder && FileNames.isSubtitle(it.name) }.map { it.name }
        entries.forEach { e ->
            val full = if (path.isEmpty()) e.name else "$path/${e.name}"
            if (e.folder) {
                if (depth >= DEEPEST || e.name.startsWith(".") || e.name in SKIPPED || (place.kind != FileKind.HOME && FileNames.isExtraFolder(e.name))) return@forEach
                try {
                    walk(spot, place, full, depth + 1, into, unread)
                } catch (c: CancellationException) { throw c } catch (_: Exception) { unread += full }
            } else if (FileNames.isVideo(e.name) && (place.kind == FileKind.HOME || !FileNames.isExtraFile(e.name))) {
                into += MyFile(place.id, full, e.size, e.modified, subtitles.filter { FileNames.belongsTo(it, e.name) })
            }
        }
        _state.update { it.copy(scan = FileScan(place.name, 0, into.size)) }
    }

    /** Reading a drive while a video plays from it could make the video stop. */
    private suspend fun waitForPlayer() { PlayerSessionTracker.isSessionOpen.first { !it } }

    private val SKIPPED = setOf("Android", "LOST.DIR", "System Volume Information", "\$RECYCLE.BIN", "@eaDir", "#recycle", "lost+found")

    // ------------------------------------------------------------------ playing them

    fun subtitlesOf(f: MyFile): List<Subtitle> = f.subtitles.map { name ->
        Subtitle(id = "my-files-$name", url = MyFilesServer.urlFor("${f.place}\n${sub(f, name)}"),
            lang = FileNames.subtitleLanguage(name, f.name), addonName = GROUP, addonLogo = null)
    }

    private fun sub(f: MyFile, name: String) = if (f.folder.isEmpty()) name else "${f.folder}/$name"

    /** The viewer's own copies of a film or an episode, the largest first. */
    fun copies(s: MyFilesState, videoId: String, season: Int?, episode: Int?): List<MyFile> {
        val parts = videoId.split(':')
        val tmdb = videoId.takeIf { it.startsWith("tmdb:", ignoreCase = true) }?.let { parts.getOrNull(1)?.toIntOrNull() }
        val rest = parts.drop(if (tmdb != null) 2 else 1)
        val wantedSeason = season ?: rest.getOrNull(0)?.toIntOrNull()
        val wantedEpisode = episode ?: rest.getOrNull(1)?.toIntOrNull()
        return s.files.filter { f ->
            val t = f.title ?: return@filter false
            if (if (tmdb != null) t.tmdb != tmdb else t.imdb == null || t.imdb != parts[0]) return@filter false
            if (wantedEpisode == null) !t.tv
            else t.tv && t.season == (wantedSeason ?: 1) && t.episode != null && wantedEpisode in t.episode..(t.lastEpisode ?: t.episode)
        }.sortedWith(compareBy<MyFile> { it.place in s.away }.thenByDescending { it.size })
    }

    /** Whether the viewer's own copy of this can be played now. */
    fun has(videoId: String): Boolean = _state.value.let { s -> s.files.isNotEmpty() && copies(s, videoId, null, null).any { it.place !in s.away } }

    fun placeOf(s: MyFilesState, f: MyFile): FilePlace? = s.places.firstOrNull { it.id == f.place }

    private fun stream(s: MyFilesState, f: MyFile): Stream {
        val quality = FileNames.quality(f.path)
        return Stream(
            name = listOfNotNull(GROUP, quality).joinToString("\n"),
            title = f.name,
            description = listOfNotNull(f.name, placeOf(s, f)?.on, sizeOf(f.size)).joinToString("\n"),
            url = MyFilesServer.urlFor(f.key),
            ytId = null, infoHash = null, fileIdx = null, externalUrl = null,
            behaviorHints = StreamBehaviorHints(
                notWebReady = null, bingeGroup = BINGE_GROUP, countryWhitelist = null, proxyHeaders = null,
                videoSize = f.size, filename = f.name
            ),
            addonName = GROUP, addonLogo = null,
            subtitles = subtitlesOf(f)
        )
    }

    fun sizeOf(bytes: Long): String {
        val gb = bytes / (1024.0 * 1024 * 1024)
        return if (gb >= 1) String.format(java.util.Locale.getDefault(), if (gb >= 10) "%.0f GB" else "%.1f GB", gb)
        else "${(bytes / (1024 * 1024)).coerceAtLeast(1)} MB"
    }

    /** [source] with the viewer's own copies in front of everything the add-ons found. */
    fun withMine(
        context: Context, source: Flow<NetworkResult<List<AddonStreams>>>, videoId: String, season: Int?, episode: Int?
    ): Flow<NetworkResult<List<AddonStreams>>> = flow {
        val s = runCatching { loaded(context) }.getOrNull()
        val mine = if (s == null) emptyList() else withContext(Dispatchers.IO) {
            copies(s, videoId, season, episode).filter { it.place !in s.away }.map { stream(s, it) }
        }
        if (mine.isEmpty()) return@flow emitAll(source)
        val group = AddonStreams(GROUP, null, mine)
        emitAll(source.map { r ->
            when (r) {
                is NetworkResult.Success -> NetworkResult.Success(listOf(group) + r.data.filter { it.addonName != GROUP })
                is NetworkResult.Error -> NetworkResult.Success(listOf(group))
                else -> r
            }
        })
    }
}
