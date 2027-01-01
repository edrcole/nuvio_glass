package com.nuvio.tv.music

import android.content.Context
import android.util.Log
import com.liskovsoft.mediaserviceinterfaces.ContentService
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem
import com.nuvio.tv.youtube.AccountScope
import com.nuvio.tv.youtube.YouTubeAccountScopes
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.Song
import io.reactivex.Observable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** A playlist that lives on the signed-in YouTube Music account. */
data class MusicAccountPlaylist(
    val id: String,
    val title: String,
    val thumbnailUrl: String?,
    val count: Int? = null
)

/**
 * An artist the signed-in account follows on YouTube Music. [browseId] is the artist's channel id, or an
 * `account:group:` key when YouTube's list didn't give one.
 */
data class MusicAccountArtist(
    val browseId: String,
    val name: String,
    val thumbnailUrl: String?
)

/**
 * The signed-in half of the Music section.
 *
 * The catalogue browsing still comes from BitChord's InnerTube client. This repository only
 * bridges the account data the app's YouTube engine already fetches with the signed-in OAuth
 * token: the personalised Music home, Liked Music and the account's playlists. Sign-in itself
 * is the same TV device-code flow as the YouTube section.
 */
object MusicAccountRepository {
    private const val TAG = "MusicAccount"
    private const val CACHE_MS = 60_000L
    private const val MAX_PAGES = 300
    /** The engine's own list of channels followed from this app. */
    private const val SUBSCRIPTIONS_GROUP_ID = "1000"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val groupItems = ConcurrentHashMap<String, MediaItem>()
    /** The playlist-list cards, so a private playlist can also be opened by its own group key. */
    private val playlistItems = ConcurrentHashMap<String, MediaItem>()

    @Volatile
    private var cachedGroups: List<MediaGroup> = emptyList()

    @Volatile
    private var cachedAt = 0L

    enum class Section { LIKED, PLAYLISTS, ALBUMS, ARTISTS }

    data class Library(
        val liked: List<Song>,
        val playlists: List<MusicAccountPlaylist>,
        val artists: List<MusicAccountArtist> = emptyList(),
        val albums: List<MusicAccountPlaylist> = emptyList(),
        val failed: Set<Section> = emptySet()
    )

    private const val LIBRARY_REFRESH_GAP_MS = 2 * 60 * 1000L

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var lastLibraryLoadedAt = 0L

    @Synchronized
    fun init(context: Context) {
        appContext = context.applicationContext
        GlobalPreferences.instance(context.applicationContext)
        YouTubeServiceManager.instance()
        MusicAccountQueue.init(context.applicationContext)
    }

    /** Keeps the old lists for a section whose fresh load failed; a truly empty fresh list still clears it. */
    internal fun mergeLibrary(previous: Library?, fresh: Library): Library {
        val base = previous ?: Library(emptyList(), emptyList())
        fun <T> pick(section: Section, freshValues: List<T>, oldValues: List<T>): List<T> =
            if (section in fresh.failed) oldValues else freshValues
        return Library(
            liked = pick(Section.LIKED, fresh.liked, base.liked),
            playlists = pick(Section.PLAYLISTS, fresh.playlists, base.playlists),
            artists = pick(Section.ARTISTS, fresh.artists, base.artists),
            albums = pick(Section.ALBUMS, fresh.albums, base.albums),
            failed = fresh.failed
        )
    }

    internal fun markLibraryRefreshed(now: Long = System.currentTimeMillis()) {
        lastLibraryLoadedAt = now
    }

    internal fun libraryRefreshedRecently(now: Long = System.currentTimeMillis(), gapMs: Long = LIBRARY_REFRESH_GAP_MS): Boolean =
        lastLibraryLoadedAt > 0 && now >= lastLibraryLoadedAt && now - lastLibraryLoadedAt < gapMs

    /**
     * Notes which account Music is using, as hashes only. Read by the setup sync and the saved copies, which must not
     * touch the engine themselves: asking it about Music would switch OneTube's account away while it plays.
     */
    fun noteAccount() {
        val context = appContext ?: return
        var weak = false
        val names = runCatching {
            val accounts = service().signInService.accounts.orEmpty().filterNotNull()
            val account = accounts.firstOrNull { it.isSelected } ?: accounts.firstOrNull()
            account?.let {
                val youTube = it as? com.liskovsoft.googlecommon.service.oauth.YouTubeAccount
                weak = youTube?.pageIdToken.isNullOrBlank() && it.email.isNullOrBlank()
                shareNames(youTube?.pageIdToken, it.email, it.name, youTube?.channelName)
            }.orEmpty()
        }.getOrNull() ?: return
        accountPrefs(context).edit().putString(KEY_ACCOUNT_NAMES, names.joinToString(",")).putBoolean(KEY_ACCOUNT_WEAK, weak).commit()
        // Signed out, the music here stays with the account it belongs to.
        if (names.isNotEmpty()) useAccountStores(context, names) else syncOnce(context)
        MusicAccountQueue.kick()
    }

    /** Moves every on-device Music store to the account going by [names]. What the last one had stays saved. */
    @Synchronized
    private fun useAccountStores(context: Context, names: List<String>) {
        MusicAccountData.init(context)
        val slot = MusicAccountData.slotOf(names)
        if (slot == MusicAccountData.slot.value) return syncOnce(context)
        MusicLibrarySync.leaving(context, whoIn(MusicAccountData.slot.value))
        MusicAccountData.use(slot)
        MusicLibrary.useSlot(slot)
        MusicListeningStore.useSlot(slot)
        MusicTasteSignals.useSlot(slot)
        MusicSettings.useSlot(slot)
        MusicSaved.useSlot(slot)
        MusicPins.useSlot(slot)
        MusicSearchHistory.useSlot(slot)
        MusicAccountQueue.useSlot(slot)
        lastLibraryLoadedAt = 0L
        MusicPlayer.followAccount()
        synced = true
        MusicLibrarySync.arrived(context, syncWho(context))
    }

    private var synced = false

    /** The first look at the account since the app started: its music and the other devices' come together. */
    @Synchronized
    private fun syncOnce(context: Context) {
        if (synced) return
        synced = true
        MusicLibrarySync.arrived(context, syncWho(context))
    }

    /** Whose music the stores hold, for the setup sync; null when that is not known yet. Reads storage only. */
    internal fun syncWho(context: Context): MusicLibrarySync.Who? {
        MusicAccountData.init(context)
        val prefs = accountPrefs(context)
        val slot = MusicAccountData.slot.value
        if (!MusicAccountData.hasAccounts()) {
            // Never signed in on this TV, or not looked at yet.
            val plainOwner = MusicLibrary.plainOwner(context)
            return when {
                prefs.getString(KEY_ACCOUNT_NAMES, null) != "" -> null
                plainOwner.isNotBlank() -> MusicLibrarySync.Who(slot, plainOwner)
                else -> MusicLibrarySync.Who(slot, MusicSyncDoc.SIGNED_OUT)
            }
        }
        val who = whoIn(slot) ?: return null
        return who.copy(weak = prefs.getBoolean(KEY_ACCOUNT_WEAK, false) && who.key in shareKeys(context))
    }

    private fun whoIn(slot: String): MusicLibrarySync.Who? {
        val names = MusicAccountData.namesOf(slot)
        return names.firstOrNull()?.let { MusicLibrarySync.Who(slot, it, names - it) }
    }

    /** Every name the account in use can go by in a synced list, its best one first; empty when signed out or not known yet. */
    internal fun shareKeys(context: Context): Set<String> =
        accountPrefs(context).getString(KEY_ACCOUNT_NAMES, null).orEmpty()
            .split(',').filterTo(LinkedHashSet()) { it.isNotBlank() }

    /** Keeps one account's saved copies apart from another's. */
    internal fun accountKey(context: Context): String = shareKeys(context).firstOrNull() ?: "none"

    private fun accountPrefs(context: Context) =
        context.applicationContext.getSharedPreferences("nuvio_music_account", Context.MODE_PRIVATE)

    private const val KEY_ACCOUNT_NAMES = "account_names"
    private const val KEY_ACCOUNT_WEAK = "account_weak"

    /** The same hashes the phone writes for this account. A brand page and its owner share an address, so a page only goes by its own id. */
    internal fun shareNames(pageId: String?, email: String?, name: String?, channel: String?): List<String> {
        fun String?.clean() = this?.trim()?.takeIf { it.isNotEmpty() }
        val page = pageId.clean()
        val bases = if (page != null) listOf("p:$page") else listOfNotNull(
            email.clean()?.lowercase()?.let { "e:$it" },
            name.clean()?.let { "n:$it|${channel.clean().orEmpty()}" }
        )
        return bases.map { basis ->
            java.security.MessageDigest.getInstance("SHA-256")
                .digest("nuvio-music|$basis".toByteArray(Charsets.UTF_8))
                .take(8).joinToString("") { "%02x".format(it) }
        }
    }

    /**
     * The slot of the account the engine is using for Music right now, or null when signed out or not kept yet. After a
     * switch of account or profile this is ahead of [MusicAccountData.slot] until [noteAccount] has run.
     */
    internal fun engineSlot(): String? = runCatching {
        val signIn = service().signInService
        if (!signIn.isSigned) return null
        val accounts = signIn.accounts.orEmpty().filterNotNull()
        val account = accounts.firstOrNull { it.isSelected } ?: accounts.firstOrNull() ?: return null
        val youTube = account as? com.liskovsoft.googlecommon.service.oauth.YouTubeAccount
        MusicAccountData.knownSlot(shareNames(youTube?.pageIdToken, account.email, account.name, youTube?.channelName))
    }.getOrNull()

    /** Whether the engine is on Music's account already. Asks without switching it away from OneTube. */
    internal fun holdsEngine(): Boolean = YouTubeAccountScopes.holds(AccountScope.MUSIC)

    fun isSignedIn(): Boolean =
        runCatching { service().signInService.isSigned }
            .getOrDefault(false)

    /** The account's personalised Music home, without the Liked Music row (Library shows it). */
    fun home(): Result<List<HomeShelf>> {
        val first = runCatching { loadHomeData() }
        if (first.isSuccess) {
            persistSession()
            return first
        }
        if (recoverSession()) {
            val retry = runCatching { loadHomeData() }
            if (retry.isSuccess) {
                persistSession()
                return retry
            }
        }
        return first
    }

    private fun loadHomeData(): List<HomeShelf> = loadGroups()
        .filterNot { it.isLikedGroup() || isWatchLater(null, it.title) }
        .mapNotNull { it.toHomeShelf() }
        .filter { it.items.isNotEmpty() }

    /** The account's Liked Music, playlists, albums and followed artists. */
    fun library(): Result<Library> = runCatching { loadLibraryData() }

    private fun loadLibraryData(): Library {
        var liked = runCatching { loadLikedSongs() }
        var playlists = runCatching { loadAccountPlaylists() }
        var albums = runCatching { loadAccountAlbums() }
        var artists = runCatching { loadAccountArtists() }
        if (listOf(liked, playlists, albums, artists).any { it.isFailure } && recoverSession()) {
            // Drop the cached rows too, so the renewed token is used for every feed that failed.
            invalidate()
            if (liked.isFailure) liked = runCatching { loadLikedSongs() }
            if (playlists.isFailure) playlists = runCatching { loadAccountPlaylists() }
            if (albums.isFailure) albums = runCatching { loadAccountAlbums() }
            if (artists.isFailure) artists = runCatching { loadAccountArtists() }
        }
        val failed = mutableSetOf<Section>()
        if (liked.isFailure) failed += Section.LIKED
        if (playlists.isFailure) failed += Section.PLAYLISTS
        if (albums.isFailure) failed += Section.ALBUMS
        if (artists.isFailure) failed += Section.ARTISTS
        val result = Library(
            liked = liked.getOrDefault(emptyList()),
            playlists = playlists.getOrDefault(emptyList()),
            artists = artists.getOrDefault(emptyList()),
            albums = albums.getOrDefault(emptyList()),
            failed = failed
        )
        if (failed.size < Section.values().size) persistSession()
        return result
    }

    private fun loadLikedSongs(): List<Song> {
        val groups = loadGroups()
        val likedGroup = groups.firstOrNull { it.isLikedGroup() } ?: error("Liked Music is missing")
        // The first Music row only carries the first page of liked songs. Read the rest too,
        // otherwise likes added on another device never appear after the first connection.
        return loadAllGroupItems(likedGroup).mapNotNull { it.toSong() }
    }

    /**
     * The artists the account follows on YouTube Music, from the Music library's own artist feed.
     * The TV list mostly carries no channel id, so the engine's known channels fill in the ids of
     * artists followed here.
     */
    private fun loadAccountArtists(): List<MusicAccountArtist> {
        val items = loadMusicFeed { service().contentService.musicLibraryArtistsObserve }
        val knownIds = runCatching {
            service().channelGroupService.findChannelGroupById(SUBSCRIPTIONS_GROUP_ID)?.items.orEmpty()
                .mapNotNull { known ->
                    val name = known.title?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    known.channelId?.let { name.lowercase() to it }
                }
                .toMap()
        }.getOrDefault(emptyMap())
        return items
            .mapNotNull { item ->
                followedArtist(item, knownIds)?.also { artist ->
                    if (artist.browseId.startsWith("account:")) groupItems[artist.browseId] = item
                }
            }
            .distinctBy { it.browseId }
    }

    /**
     * One entry of the subscribed channels as a followed artist. The TV list mostly carries a reload key and no
     * channel id. [knownIds] (lower-case name to channel id) has the id of artists followed in this app; the rest open
     * through their reload key.
     */
    internal fun followedArtist(item: MediaItem, knownIds: Map<String, String>): MusicAccountArtist? {
        val name = item.title?.takeIf { it.isNotBlank() } ?: return null
        val id = item.channelId?.takeIf { it.startsWith("UC") }
            ?: knownIds[name.lowercase()]?.takeIf { it.startsWith("UC") }
            ?: item.reloadPageKey?.takeIf { it.isNotBlank() }?.let { "account:group:$it" }
            ?: return null
        return MusicAccountArtist(
            browseId = id,
            name = name,
            thumbnailUrl = item.cardImageUrl ?: item.backgroundImageUrl
        )
    }

    /** Whether an open artist page belongs to one of the [artists] the account follows. */
    internal fun isFollowed(artists: List<MusicAccountArtist>, channelId: String?, browseId: String, name: String): Boolean =
        artists.any {
            it.browseId == channelId || it.browseId == browseId ||
                // Listed without a channel id: the name is all there is to go on.
                (it.browseId.startsWith("account:") && it.name.equals(name, ignoreCase = true))
        }

    /** The artists followed here and on the account, each once. */
    internal fun allFollowed(saved: List<SavedArtist>, account: List<MusicAccountArtist>): List<MusicAccountArtist> {
        val names = saved.mapTo(HashSet()) { it.name.lowercase() }
        return saved.map { MusicAccountArtist(it.browseId, it.name, it.thumbnailUrl) } +
            account.filter { a -> a.name.lowercase() !in names && saved.none { it.browseId == a.browseId } }
    }

    /** Follows or unfollows an artist's channel with the TV sign-in; the web client's own call needs a browser cookie. Blocking. */
    fun setFollowing(channelId: String, following: Boolean): Result<Unit> = runCatching {
        check(isSignedIn()) { "Not signed in to Music" }
        val items = service().mediaItemService
        val call = if (following) items.subscribeObserve(channelId) else items.unsubscribeObserve(channelId)
        call.timeout(25, TimeUnit.SECONDS).ignoreElements().blockingAwait()
        invalidate()
    }.onFailure { Log.w(TAG, "Could not ${if (following) "follow" else "unfollow"} the artist: ${it.javaClass.simpleName}") }

    fun playlistSongs(playlistId: String): Result<List<Song>> {
        val first = loadPlaylistSongs(playlistId)
        if (first.isSuccess && !first.getOrNull().isNullOrEmpty()) {
            persistSession()
            return first
        }
        if (recoverSession()) {
            val retry = loadPlaylistSongs(playlistId)
            if (retry.isSuccess && !retry.getOrNull().isNullOrEmpty()) {
                persistSession()
                return retry
            }
        }
        return first
    }

    private fun loadPlaylistSongs(playlistId: String): Result<List<Song>> = runCatching {
        val raw = normalizePlaylistId(playlistId)
        if (raw.startsWith("MPRE")) {
            return@runCatching runBlocking { YtMusicRepository.browseSongs(raw) }.getOrThrow().songs
        }
        // Some private playlists parse empty from the generic playlist page. The card that
        // listed the playlist still knows its own group key, so try that before giving up.
        val fromId = runCatching { service().contentService.getPlaylist(raw) }
            .getOrNull()
            ?.takeIf { !it.mediaItems.isNullOrEmpty() || !it.nextPageKey.isNullOrBlank() }
        val stored = playlistItems[playlistId]
            ?: playlistItems[raw]
            ?: groupItems["account:playlist:$raw"]
            ?: groupItems["account:playlist:$playlistId"]
        val fromGroup = stored
            ?.takeIf { it.reloadPageKey != null }
            ?.let { runCatching { service().contentService.getGroup(it) }.getOrNull() }
            ?.takeIf { !it.mediaItems.isNullOrEmpty() || !it.nextPageKey.isNullOrBlank() }
        val group = fromId ?: fromGroup ?: error("This playlist couldn't be opened.")
        loadAllGroupItems(group).mapNotNull { it.toSong() }
    }

    /** Opens a shelf card that was stored while the account home was loaded. */
    fun groupSongs(key: String): Result<List<Song>> = runCatching {
        val source = groupItems[key]
            ?: error("This shelf has expired. Reload Home and try again.")
        val group = service().contentService.getGroup(source)
            ?: error("This shelf couldn't be opened.")
        loadAllGroupItems(group).mapNotNull { it.toSong() }
    }

    /** Every item in [first], following the service's continuation pages. */
    private fun loadAllGroupItems(first: MediaGroup?): List<MediaItem> {
        if (first == null) return emptyList()
        val items = mutableListOf<MediaItem>()
        var group: MediaGroup? = first
        var pages = 0
        while (true) {
            val current = group ?: break
            items += current.mediaItems.orEmpty()
            if (current.nextPageKey.isNullOrBlank() || pages++ >= MAX_PAGES) break
            // A failed next page must fail the list, not quietly cut it short and replace a good one.
            group = service().contentService.continueGroup(current)
        }
        return items
    }

    /**
     * Sends the heart to the account's Liked Music through the saved queue. The local like is
     * immediate, and a failed request is retried and reported instead of disappearing.
     */
    fun syncLike(song: Song, liked: Boolean) {
        if (song.videoId.isBlank() || song.localUri != null || !isSignedIn()) return
        val context = appContext ?: return
        val alsoRemove = if (!liked) MusicLikedVersions.videosOf(song.videoId).toList() else emptyList()
        MusicAccountQueue.enqueue(
            context,
            MusicWrite(
                kind = if (liked) MusicWriteKind.LIKE else MusicWriteKind.UNLIKE,
                videoId = song.videoId,
                channelId = song.artistId.orEmpty(),
                ids = alsoRemove
            )
        )
    }

    /** Blocking like/unlike used by the saved queue. */
    internal fun sendLike(videoId: String, channelId: String?, liked: Boolean, alsoRemove: List<String>): Result<Unit> = runCatching {
        check(isSignedIn()) { "Not signed in to Music" }
        val items = service().mediaItemService
        if (!liked) {
            // the account may hold the like on the video this song is shown in place of
            alsoRemove.filter { it.isNotBlank() && it != videoId }.forEach { id ->
                items.removeLikeObserve(YouTubeMediaItem.fromIds(id, null))
                    .timeout(25, TimeUnit.SECONDS).ignoreElements().blockingAwait()
            }
        }
        val item = YouTubeMediaItem.fromIds(videoId, channelId)
        val call = if (liked) items.setLikeObserve(item) else items.removeLikeObserve(item)
        call.timeout(25, TimeUnit.SECONDS).ignoreElements().blockingAwait()
        invalidate()
    }

    // ---------- changes to the account's playlists ----------

    private fun write(call: () -> io.reactivex.Observable<Void>?): Result<Unit> = runCatching {
        check(isSignedIn()) { "Not signed in to Music" }
        checkNotNull(call()).timeout(25, TimeUnit.SECONDS).ignoreElements().blockingAwait()
        invalidate()
    }

    /** Makes a playlist named [name] on the account holding [firstVideoId]. */
    fun createPlaylist(name: String, firstVideoId: String): Result<Unit> =
        createPlaylistWithId(name, firstVideoId).map { }

    /** Makes a playlist named [name] holding [firstVideoId] and returns its id when YouTube sends one. */
    fun createPlaylistWithId(name: String, firstVideoId: String): Result<String?> = runCatching {
        check(isSignedIn()) { "Not signed in to Music" }
        val id = service().mediaItemService.createPlaylistWithId(name, firstVideoId)
        invalidate()
        id?.let(::normalizePlaylistId)?.takeIf { it.isNotBlank() }
    }

    fun addToPlaylist(playlistId: String, videoId: String): Result<Unit> =
        write { service().mediaItemService.addToPlaylistObserve(playlistId, videoId) }

    fun removeFromPlaylist(playlistId: String, videoId: String): Result<Unit> =
        write { service().mediaItemService.removeFromPlaylistObserve(playlistId, videoId) }

    fun renamePlaylist(playlistId: String, name: String): Result<Unit> =
        write { service().mediaItemService.renamePlaylistStrictObserve(playlistId, name) }

    /** Deletes a playlist of the account's own, or takes a saved one out of its library. */
    fun deletePlaylist(playlistId: String): Result<Unit> =
        write { service().mediaItemService.removePlaylistStrictObserve(playlistId) }

    /** Saves an album, by its `OLAK5uy_…` playlist, to the account's library. */
    fun saveAlbum(playlistId: String): Result<Unit> =
        write { service().mediaItemService.savePlaylistObserve(playlistId) }

    fun unsaveAlbum(playlistId: String): Result<Unit> = deletePlaylist(playlistId)

    /** The account's Music playlist ids, used to find a playlist just created if its id did not come back. */
    internal fun accountPlaylistIds(): Set<String> = loadAccountPlaylists().mapTo(HashSet()) { it.id }

    internal fun accountPlaylistIdsTitled(title: String): List<String> =
        loadAccountPlaylists().filter { it.title.equals(title, ignoreCase = true) }.map { it.id }

    fun invalidate() {
        cachedGroups = emptyList()
        cachedAt = 0L
        // The shelf map stays: its keys are still valid for this screen session, and clearing
        // them here would break an account detail page opened after the next like.
        runCatching { service().invalidateCache() }
    }

    /** The YouTube engine acting as the profile Music has chosen (OneTube keeps its own). */
    private fun service(): com.liskovsoft.mediaserviceinterfaces.ServiceManager {
        val context = checkNotNull(appContext) { "MusicAccountRepository.init() has not been called" }
        return YouTubeAccountScopes.engine(context, AccountScope.MUSIC)
    }

    /** Writes the refreshed account/token copy for Music (cheap when nothing changed). */
    private fun persistSession() {
        appContext?.let { runCatching { YouTubeAccountScopes.save(it, AccountScope.MUSIC) } }
        noteAccount()
    }

    /** Tries to renew Music's token after an account-data failure. */
    internal fun recoverSession(): Boolean =
        appContext?.let {
            runCatching { YouTubeAccountScopes.recover(it, AccountScope.MUSIC) }.getOrDefault(false)
        } ?: false

    private fun loadGroups(): List<MediaGroup> {
        val now = System.currentTimeMillis()
        if (cachedGroups.isNotEmpty() && now - cachedAt < CACHE_MS) return cachedGroups
        check(isSignedIn()) { "Not signed in to Music" }
        val batches = service().contentService.getMusicObserve()
            .timeout(25, TimeUnit.SECONDS)
            .toList()
            .blockingGet()
        val groups = batches.flatten()
        cachedGroups = groups
        cachedAt = now
        persistSession()
        return groups
    }

    /** YouTube's own Watch later holds videos, not music, so it has no place among the music playlists. */
    internal fun isWatchLater(id: String?, title: String?): Boolean =
        id == "WL" || id == "VLWL" || title.orEmpty().trim().equals("Watch later", ignoreCase = true)

    private fun loadMusicFeed(fetch: () -> Observable<MediaGroup>): List<MediaItem> {
        val group = fetch().timeout(20, TimeUnit.SECONDS).blockingFirst()
            ?: error("Music library feed returned nothing")
        return loadAllGroupItems(group)
    }

    private fun loadAccountPlaylists(): List<MusicAccountPlaylist> {
        val items = loadMusicFeed { service().contentService.musicLikedPlaylistsObserve }
        return items
            .mapNotNull { item ->
                val id = item.accountPlaylistId() ?: return@mapNotNull null
                if (id.startsWith(MusicSaved.ALBUM_PREFIX)) return@mapNotNull null
                if (item.title.orEmpty().contains("liked", ignoreCase = true)) return@mapNotNull null
                if (isWatchLater(id, item.title)) return@mapNotNull null
                playlistItems[id] = item
                MusicAccountPlaylist(
                    id = id,
                    title = item.title.orEmpty().ifBlank { "Playlist" },
                    thumbnailUrl = item.cardImageUrl ?: item.backgroundImageUrl
                )
            }
            .distinctBy { it.id }
    }

    /** Saved albums from YouTube Music's own library feed. */
    private fun loadAccountAlbums(): List<MusicAccountPlaylist> {
        val items = loadMusicFeed { service().contentService.musicLikedAlbumsObserve }
        return items
            .mapNotNull { item ->
                val id = item.accountPlaylistId() ?: return@mapNotNull null
                if (isWatchLater(id, item.title)) return@mapNotNull null
                playlistItems[id] = item
                MusicAccountPlaylist(
                    id = id,
                    title = item.title.orEmpty().ifBlank { "Album" },
                    thumbnailUrl = item.cardImageUrl ?: item.backgroundImageUrl
                )
            }
            .distinctBy { it.id }
    }

    /**
     * A playlist's plain id (`PL…`, `OLAK5uy_…`), however the card carries it: some Music
     * playlist tiles only expose the `VL…` browse id, which must not be fed back in.
     */
    private fun MediaItem.accountPlaylistId(): String? {
        val direct = playlistId?.takeIf { it.isNotBlank() }
        if (direct != null) return normalizePlaylistId(direct)
        val browse = reloadPageKey?.takeIf { it.isNotBlank() } ?: channelId?.takeIf { it.isNotBlank() }
        return when {
            browse == null -> null
            browse.startsWith("VL") -> browse.removePrefix("VL").takeIf { it.isNotBlank() }
            browse.startsWith("MPRE") || browse.startsWith(MusicSaved.ALBUM_PREFIX) -> browse
            else -> null
        }
    }

    internal fun normalizePlaylistId(id: String): String =
        if (id.startsWith("VL") && id.length > 2) id.removePrefix("VL") else id

    private fun MediaGroup.isLikedGroup(): Boolean =
        title == ContentService.LIKED_MUSIC_TITLE

    private fun MediaGroup.toHomeShelf(): HomeShelf? {
        val items = mediaItems.orEmpty().mapNotNull { it.toShelfItem() }
        if (items.isEmpty()) return null
        val tracks = items.count { it.videoId != null }
        val videos = items.count { it.isVideo }
        val layout = when {
            tracks * 2 > items.size -> ShelfLayout.LIST
            videos * 2 > items.size -> ShelfLayout.VIDEO
            else -> ShelfLayout.CARDS
        }
        return HomeShelf(
            title = title.orEmpty().ifBlank { "Music" },
            items = items,
            layout = layout
        )
    }

    private fun MediaItem.toShelfItem(): ShelfItem? {
        val label = title?.takeIf { it.isNotBlank() } ?: return null
        val id = videoId?.takeIf { it.isNotBlank() }
        val playlist = accountPlaylistId()
        if (isWatchLater(playlist, label.takeIf { type == MediaItem.TYPE_PLAYLIST })) return null
        // A playlist card can also carry the first track as a preview. Prefer the playlist
        // browse key for it, otherwise tapping a mix/personal playlist played one track.
        val browseKey = when {
            type == MediaItem.TYPE_PLAYLIST && playlist != null -> {
                val key = "account:playlist:$playlist"
                groupItems[key] = this
                key
            }
            id != null -> null
            playlist != null -> {
                val key = "account:playlist:$playlist"
                groupItems[key] = this
                key
            }
            else -> {
                val key = "account:group:${reloadPageKey ?: channelId ?: label}"
                groupItems[key] = this
                key
            }
        }
        return ShelfItem(
            title = label,
            subtitle = author.orEmpty().ifBlank { secondTitle?.toString().orEmpty() }.withoutChannelHandles(),
            thumbnailUrl = cardImageUrl ?: backgroundImageUrl,
            videoId = id,
            browseId = browseKey,
            isVideo = type == MediaItem.TYPE_VIDEO
        )
    }

    private fun MediaItem.toSong(): Song? {
        val id = videoId?.takeIf { it.isNotBlank() } ?: return null
        val label = title?.takeIf { it.isNotBlank() } ?: return null
        val byline = author?.takeIf { it.isNotBlank() }
            ?: secondTitle?.toString()?.substringBefore(" • ")?.trim().orEmpty()
        return Song(
            videoId = id,
            title = label,
            artist = byline.withoutChannelHandles(),
            thumbnailUrl = cardImageUrl ?: backgroundImageUrl,
            durationText = formatDuration(durationMs),
            artistId = channelId,
            isVideo = type == MediaItem.TYPE_VIDEO
        )
    }

    private fun formatDuration(milliseconds: Long): String? {
        if (milliseconds <= 0L) return null
        val totalSeconds = milliseconds / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }
}
