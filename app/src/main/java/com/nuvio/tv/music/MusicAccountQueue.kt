package com.nuvio.tv.music

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.music.bitchord.data.YtMusicRepository
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.UUID

@Serializable
internal enum class MusicWriteKind {
    LIKE,
    UNLIKE,
    ADD_TO_PLAYLIST,
    REMOVE_FROM_PLAYLIST,
    RENAME_PLAYLIST,
    DELETE_PLAYLIST,
    SAVE_ALBUM,
    UNSAVE_ALBUM,
    FOLLOW_ARTIST,
    UNFOLLOW_ARTIST,
    CREATE_PLAYLIST,
    SEND_PLAYLIST
}

@Serializable
internal data class MusicWrite(
    val id: String = UUID.randomUUID().toString(),
    val kind: MusicWriteKind,
    val playlistId: String = "",
    val videoId: String = "",
    val channelId: String = "",
    val name: String = "",
    val ids: List<String> = emptyList(),
    val localId: String = "",
    val attempts: Int = 0,
    val nextAt: Long = 0L,
    val recovered: Boolean = false
)

internal enum class MusicWriteFailure { NETWORK, AUTH, REFUSED }

/** Tells a refused or signed-out write apart from one that can succeed when the connection returns. */
internal fun classifyMusicWriteFailure(error: Throwable?): MusicWriteFailure {
    var cause: Throwable? = error
    var message = ""
    while (cause != null) {
        if (cause is IOException) return MusicWriteFailure.NETWORK
        if (message.isEmpty()) message = cause.message.orEmpty()
        if (cause.cause === cause) break
        cause = cause.cause
    }
    val lower = message.lowercase()
    return when {
        "401" in lower || "autherror" in lower || "invalid_grant" in lower -> MusicWriteFailure.AUTH
        "403" in lower || "400" in lower || "404" in lower || "428" in lower ||
            "errorresponse" in lower -> MusicWriteFailure.REFUSED
        else -> MusicWriteFailure.NETWORK
    }
}

internal data class MusicWriteFailureResult(
    val writes: List<MusicWrite>,
    val dropped: Boolean,
    val retryAt: Long?
)

/** Keeps the small saved queue in order, folds repeated changes together, and spaces retries out. */
internal object MusicWriteLogic {
    const val MAX_ATTEMPTS = 4
    const val MAX_QUEUE = 500
    private val BACKOFF_MS = longArrayOf(5_000L, 30_000L, 120_000L)

    fun retryDelayMs(failures: Int): Long = BACKOFF_MS[(failures - 1).coerceIn(0, BACKOFF_MS.lastIndex)]

    /** [sending] is the write on its way to YouTube: too late to call back, so its undo has to be sent too. */
    fun enqueue(current: List<MusicWrite>, next: MusicWrite, sending: String? = null): List<MusicWrite> {
        // A change and its undo while the first is still unsent cancel each other out.
        when (next.kind) {
            MusicWriteKind.ADD_TO_PLAYLIST, MusicWriteKind.REMOVE_FROM_PLAYLIST -> {
                val opposite = if (next.kind == MusicWriteKind.ADD_TO_PLAYLIST) {
                    MusicWriteKind.REMOVE_FROM_PLAYLIST
                } else {
                    MusicWriteKind.ADD_TO_PLAYLIST
                }
                if (current.any { it.id != sending && it.kind == opposite && it.playlistId == next.playlistId && it.videoId == next.videoId }) {
                    return current.filterNot {
                        it.id != sending && it.kind == opposite && it.playlistId == next.playlistId && it.videoId == next.videoId
                    }
                }
            }
            MusicWriteKind.SAVE_ALBUM, MusicWriteKind.UNSAVE_ALBUM -> {
                val opposite = if (next.kind == MusicWriteKind.SAVE_ALBUM) {
                    MusicWriteKind.UNSAVE_ALBUM
                } else {
                    MusicWriteKind.SAVE_ALBUM
                }
                if (current.any { it.id != sending && it.kind == opposite && it.playlistId == next.playlistId && it.videoId == next.videoId }) {
                    return current.filterNot {
                        it.id != sending && it.kind == opposite && it.playlistId == next.playlistId && it.videoId == next.videoId
                    }
                }
            }
            else -> Unit
        }
        val kept = current.filterNot { replacedBy(it, next) }
        val merged = kept + next
        return if (merged.size <= MAX_QUEUE) merged else merged.drop(merged.size - MAX_QUEUE)
    }

    private fun replacedBy(existing: MusicWrite, next: MusicWrite): Boolean = when (next.kind) {
        MusicWriteKind.LIKE, MusicWriteKind.UNLIKE ->
            (existing.kind == MusicWriteKind.LIKE || existing.kind == MusicWriteKind.UNLIKE) &&
                existing.videoId == next.videoId
        MusicWriteKind.ADD_TO_PLAYLIST, MusicWriteKind.REMOVE_FROM_PLAYLIST ->
            (existing.kind == MusicWriteKind.ADD_TO_PLAYLIST || existing.kind == MusicWriteKind.REMOVE_FROM_PLAYLIST) &&
                existing.playlistId == next.playlistId && existing.videoId == next.videoId
        MusicWriteKind.RENAME_PLAYLIST ->
            existing.kind == MusicWriteKind.RENAME_PLAYLIST && existing.playlistId == next.playlistId
        MusicWriteKind.DELETE_PLAYLIST ->
            existing.playlistId == next.playlistId && existing.kind in setOf(
                MusicWriteKind.ADD_TO_PLAYLIST, MusicWriteKind.REMOVE_FROM_PLAYLIST,
                MusicWriteKind.RENAME_PLAYLIST, MusicWriteKind.DELETE_PLAYLIST,
                MusicWriteKind.SAVE_ALBUM, MusicWriteKind.UNSAVE_ALBUM
            )
        MusicWriteKind.SAVE_ALBUM, MusicWriteKind.UNSAVE_ALBUM ->
            (existing.kind == MusicWriteKind.SAVE_ALBUM || existing.kind == MusicWriteKind.UNSAVE_ALBUM) &&
                existing.playlistId == next.playlistId && existing.videoId == next.videoId
        MusicWriteKind.FOLLOW_ARTIST, MusicWriteKind.UNFOLLOW_ARTIST ->
            (existing.kind == MusicWriteKind.FOLLOW_ARTIST || existing.kind == MusicWriteKind.UNFOLLOW_ARTIST) &&
                existing.channelId == next.channelId
        MusicWriteKind.SEND_PLAYLIST ->
            existing.kind == MusicWriteKind.SEND_PLAYLIST && existing.localId == next.localId
        MusicWriteKind.CREATE_PLAYLIST -> false
    }

    fun nextDue(writes: List<MusicWrite>, now: Long): MusicWrite? =
        writes.firstOrNull { it.nextAt <= now }

    fun nextWakeAt(writes: List<MusicWrite>): Long? = writes.minOfOrNull { it.nextAt }

    fun onSuccess(writes: List<MusicWrite>, id: String): List<MusicWrite> =
        writes.filterNot { it.id == id }

    fun markRecovered(writes: List<MusicWrite>, id: String): List<MusicWrite> =
        writes.map { if (it.id == id) it.copy(recovered = true) else it }

    fun onFailure(
        writes: List<MusicWrite>,
        id: String,
        now: Long,
        retryable: Boolean,
        maxAttempts: Int = MAX_ATTEMPTS
    ): MusicWriteFailureResult {
        val target = writes.firstOrNull { it.id == id } ?: return MusicWriteFailureResult(writes, false, null)
        val attempts = target.attempts + 1
        if (!retryable || attempts >= maxAttempts) {
            return MusicWriteFailureResult(writes.filterNot { it.id == id }, true, null)
        }
        val updated = target.copy(attempts = attempts, nextAt = now + retryDelayMs(attempts))
        return MusicWriteFailureResult(
            writes.map { if (it.id == id) updated else it },
            dropped = false,
            retryAt = updated.nextAt
        )
    }
}

/**
 * Everything Music sends to the signed-in YouTube Music account goes through here. Writes are saved
 * per account before they run, retried with backoff, and dropped with a short message when YouTube
 * refuses them or they still fail after the last retry.
 */
internal object MusicAccountQueue {
    private const val TAG = "MusicAccountQueue"
    private const val PREFS = "nuvio_music_account_queue"
    private const val KEY_QUEUE = "queue"
    private const val KEY_PLAYLIST_MAP = "playlist_map"
    private const val KEY_OFFER = "offer_key"
    private const val FAILURE_NOTICE_GAP_MS = 3_000L
    private const val OFFLINE_RETRY_MS = 60_000L

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null
    private var slot = MusicAccountData.PRIMARY_SLOT
    private var writes: List<MusicWrite> = emptyList()
    private var playlistMap: Map<String, String> = emptyMap()
    private var offerKey: String? = null
    private var processing = false
    /** Asked to run while already running: look once more afterwards. */
    private var kickedAgain = false
    /** The write YouTube is being asked for right now. */
    private var sendingId: String? = null
    private var wakeJob: Job? = null
    private var lastFailureAt = 0L

    private val _completed = MutableSharedFlow<MusicWrite>(extraBufferCapacity = 64)
    val completed: SharedFlow<MusicWrite> = _completed.asSharedFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs != null) return
            val app = context.applicationContext
            appContext = app
            prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            slot = MusicAccountData.slot.value
            readLocked()
        }
        kick()
    }

    fun useSlot(next: String) {
        val changed = synchronized(lock) {
            if (prefs == null || next == slot) return
            slot = next
            readLocked()
            true
        }
        if (changed) kick()
    }

    fun enqueue(context: Context, write: MusicWrite) {
        init(context)
        synchronized(lock) {
            writes = MusicWriteLogic.enqueue(writes, write, sendingId)
            persistQueueLocked()
        }
        kick()
    }

    fun enqueue(write: MusicWrite) {
        if (appContext == null) return
        synchronized(lock) {
            writes = MusicWriteLogic.enqueue(writes, write, sendingId)
            persistQueueLocked()
        }
        kick()
    }

    fun mappedPlaylistId(localId: String): String? = synchronized(lock) { playlistMap[localId] }

    fun playlistMappings(): Map<String, String> = synchronized(lock) { playlistMap.toMap() }

    fun pendingLikeIds(): Set<String> = synchronized(lock) {
        writes.filter { it.kind == MusicWriteKind.LIKE || it.kind == MusicWriteKind.UNLIKE }
            .mapTo(HashSet()) { it.videoId }
    }

    fun pendingPlaylistLocalIds(): Set<String> = synchronized(lock) {
        writes.filter { it.kind == MusicWriteKind.SEND_PLAYLIST }.mapTo(HashSet()) { it.localId }
    }

    fun hasPending(): Boolean = synchronized(lock) { writes.isNotEmpty() }

    fun offerHandled(key: String?): Boolean = synchronized(lock) {
        key != null && offerKey == key
    }

    fun markOfferHandled(key: String) {
        synchronized(lock) {
            offerKey = key
            prefs?.edit()?.putString(MusicAccountData.name(KEY_OFFER, slot), key)?.apply()
        }
    }

    fun kick() {
        val canRun = synchronized(lock) {
            if (prefs == null || processing) {
                kickedAgain = processing
                false
            } else {
                processing = true
                kickedAgain = false
                wakeJob?.cancel()
                wakeJob = null
                true
            }
        }
        if (!canRun) return
        scope.launch {
            var wait: Long? = null
            try {
                wait = drain()
            } catch (error: Throwable) {
                Log.w(TAG, "Queue stopped: ${error.javaClass.simpleName}")
            } finally {
                val again = synchronized(lock) {
                    processing = false
                    sendingId = null
                    kickedAgain.also { kickedAgain = false }
                }
                if (again) kick() else if (wait != null) scheduleWake(wait)
            }
        }
    }

    /**
     * Sends everything that is due. Returns how long to wait at least before looking again, or null to wait for the
     * next [kick]: signed out, OneTube has the engine, or the engine is on an account this queue does not belong to.
     */
    private suspend fun drain(): Long? {
        var first = true
        while (currentCoroutineContext().isActive) {
            val (owner, next) = synchronized(lock) {
                slot to MusicWriteLogic.nextDue(writes, System.currentTimeMillis())
            }
            if (next == null) return 0L
            // Asking for Music's account takes the engine from OneTube, so only what the user does in Music may.
            if (!first && !MusicAccountRepository.holdsEngine()) return null
            first = false
            // One person's changes never go to another's account, whatever was switched since they were made.
            if (MusicAccountRepository.engineSlot() != owner) return null
            // Offline is not a failed try: the change waits for the connection.
            if (!hasNetwork()) return OFFLINE_RETRY_MS
            synchronized(lock) { sendingId = next.id }
            val outcome = runCatching { execute(next, owner) }
            synchronized(lock) { sendingId = null }
            if (outcome.isSuccess) {
                changeQueue(owner) { MusicWriteLogic.onSuccess(it, next.id) }
                afterSuccess(next)
            } else {
                val error = outcome.exceptionOrNull()
                val failure = classifyMusicWriteFailure(error)
                if (failure == MusicWriteFailure.AUTH && !next.recovered) {
                    val renewed = runCatching { MusicAccountRepository.recoverSession() }.getOrDefault(false)
                    if (renewed) {
                        changeQueue(owner) { MusicWriteLogic.markRecovered(it, next.id) }
                        continue
                    }
                }
                var dropped = false
                changeQueue(owner) { queued ->
                    MusicWriteLogic.onFailure(
                        queued,
                        next.id,
                        System.currentTimeMillis(),
                        retryable = failure == MusicWriteFailure.NETWORK
                    ).also { dropped = it.dropped }.writes
                }
                if (dropped) {
                    afterDrop(next)
                    if (!MusicAccountPlaylists.owns(next.kind)) _completed.tryEmit(next)
                }
            }
        }
        return null
    }

    /** Changes the queue of the account the write came from, also when another one is in use by now. */
    private fun changeQueue(owner: String, change: (List<MusicWrite>) -> List<MusicWrite>) = synchronized(lock) {
        if (owner == slot) {
            writes = change(writes)
            persistQueueLocked()
        } else {
            val key = MusicAccountData.name(KEY_QUEUE, owner)
            val saved = decode<List<MusicWrite>>(prefs?.getString(key, null), emptyList())
            prefs?.edit()?.putString(key, json.encodeToString(change(saved)))?.apply()
        }
    }

    private fun hasNetwork(): Boolean {
        val manager = appContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            ?: return true
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return false) ?: return false
        return capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun scheduleWake(atLeastMs: Long) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            if (processing) return
            val wakeAt = MusicWriteLogic.nextWakeAt(writes) ?: return
            wakeJob?.cancel()
            wakeJob = scope.launch {
                delay(maxOf(wakeAt - now, atLeastMs))
                // The user may be in OneTube by now; Music looks again itself the next time it is opened.
                if (MusicAccountRepository.holdsEngine()) kick()
            }
        }
    }

    private suspend fun execute(write: MusicWrite, owner: String) {
        when (write.kind) {
            MusicWriteKind.LIKE, MusicWriteKind.UNLIKE ->
                MusicAccountRepository.sendLike(
                    write.videoId,
                    write.channelId.ifBlank { null },
                    write.kind == MusicWriteKind.LIKE,
                    write.ids
                ).getOrThrow()
            MusicWriteKind.ADD_TO_PLAYLIST ->
                MusicAccountRepository.addToPlaylist(write.playlistId, write.videoId).getOrThrow()
            MusicWriteKind.REMOVE_FROM_PLAYLIST ->
                MusicAccountRepository.removeFromPlaylist(write.playlistId, write.videoId).getOrThrow()
            MusicWriteKind.RENAME_PLAYLIST ->
                MusicAccountRepository.renamePlaylist(write.playlistId, write.name).getOrThrow()
            MusicWriteKind.DELETE_PLAYLIST ->
                MusicAccountRepository.deletePlaylist(write.playlistId).getOrThrow()
            MusicWriteKind.CREATE_PLAYLIST ->
                MusicAccountRepository.createPlaylist(write.name, write.videoId).getOrThrow()
            MusicWriteKind.SAVE_ALBUM, MusicWriteKind.UNSAVE_ALBUM -> {
                val id = write.playlistId.ifBlank {
                    YtMusicRepository.albumPlaylistId(write.videoId).getOrThrow() ?: error("Album playlist id is missing")
                }
                if (write.kind == MusicWriteKind.SAVE_ALBUM) {
                    MusicAccountRepository.saveAlbum(id).getOrThrow()
                } else {
                    MusicAccountRepository.unsaveAlbum(id).getOrThrow()
                }
                if (write.playlistId.isBlank()) MusicSaved.recordPlaylistId(write.videoId, id)
            }
            MusicWriteKind.FOLLOW_ARTIST, MusicWriteKind.UNFOLLOW_ARTIST ->
                MusicAccountRepository.setFollowing(write.channelId, write.kind == MusicWriteKind.FOLLOW_ARTIST).getOrThrow()
            MusicWriteKind.SEND_PLAYLIST -> sendLocalPlaylist(write, owner)
        }
    }

    private suspend fun sendLocalPlaylist(write: MusicWrite, owner: String) {
        if (write.ids.isEmpty()) return
        var accountId = mappedPlaylistId(write.localId)
        var justCreated = false
        if (accountId.isNullOrBlank()) {
            val before = runCatching { MusicAccountRepository.accountPlaylistIds() }.getOrDefault(emptySet())
            val created = MusicAccountRepository.createPlaylistWithId(write.name, write.ids.first()).getOrThrow()
            accountId = created?.let { MusicAccountRepository.normalizePlaylistId(it) }?.takeIf { it.isNotBlank() }
                ?: MusicAccountRepository.accountPlaylistIdsTitled(write.name)
                    .firstOrNull { it !in before }
                ?: error("The new playlist id was not returned")
            synchronized(lock) {
                if (owner == slot) {
                    playlistMap = playlistMap + (write.localId to accountId)
                    persistPlaylistMapLocked()
                } else {
                    val key = MusicAccountData.name(KEY_PLAYLIST_MAP, owner)
                    val saved = decode<Map<String, String>>(prefs?.getString(key, null), emptyMap())
                    prefs?.edit()?.putString(key, json.encodeToString(saved + (write.localId to accountId)))?.apply()
                }
            }
            justCreated = true
        }
        val id = accountId!!
        if (synchronized(lock) { slot } != owner) throw IOException("The account changed")
        val existing = MusicAccountRepository.playlistSongs(id).getOrThrow()
            .mapTo(HashSet()) { it.videoId }
        val wanted = if (justCreated) write.ids.drop(1) else write.ids
        for (videoId in wanted) {
            if (videoId in existing) continue
            MusicAccountRepository.addToPlaylist(id, videoId).getOrThrow()
        }
    }

    private suspend fun afterSuccess(write: MusicWrite) {
        runCatching { MusicAccountRepository.invalidate() }
        if (MusicAccountPlaylists.owns(write.kind)) {
            runCatching { MusicAccountPlaylists.completed(appContext, write) }
        }
        _completed.tryEmit(write)
    }

    private suspend fun afterDrop(write: MusicWrite) {
        val app = appContext ?: return
        val now = System.currentTimeMillis()
        val show = synchronized(lock) {
            if (now - lastFailureAt < FAILURE_NOTICE_GAP_MS) {
                false
            } else {
                lastFailureAt = now
                true
            }
        }
        if (!show) return
        val message = if (MusicAccountPlaylists.owns(write.kind)) {
            R.string.music_lib_failed
        } else {
            R.string.music_account_sync_failed
        }
        runCatching { MusicAccountPlaylists.say(app, app.withAppLocale().getString(message)) }
    }

    private fun readLocked() {
        val store = prefs ?: return
        writes = decode(store.getString(MusicAccountData.name(KEY_QUEUE, slot), null), emptyList())
        playlistMap = decode(store.getString(MusicAccountData.name(KEY_PLAYLIST_MAP, slot), null), emptyMap())
        offerKey = store.getString(MusicAccountData.name(KEY_OFFER, slot), null)
    }

    private fun persistQueueLocked() {
        prefs?.edit()?.putString(MusicAccountData.name(KEY_QUEUE, slot), json.encodeToString(writes))?.apply()
    }

    private fun persistPlaylistMapLocked() {
        prefs?.edit()?.putString(MusicAccountData.name(KEY_PLAYLIST_MAP, slot), json.encodeToString(playlistMap))?.apply()
    }

    private inline fun <reified T> decode(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { json.decodeFromString<T>(raw) }.getOrDefault(fallback)
    }
}
