package com.nuvio.tv.myfiles

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.os.Build
import com.nuvio.tv.core.player.PlayerSessionTracker
import com.nuvio.tv.domain.model.WatchProgress
import java.io.File
import java.security.MessageDigest
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A picture from a video and how long it is. */
data class HomeLook(val picture: File?, val lengthMs: Long)

/**
 * The viewer's own recordings. Nothing about them leaves this device: they are never looked up, tracked, synced
 * or offered to add-ons, and where each was stopped is kept here only.
 */
internal object HomeVideos {
    const val CONTENT_TYPE = "homevideo"
    private const val PREFIX = "homevideo:"
    private const val PLACES = "my_files_home"
    private const val ON_HOME = "in_continue_watching"

    private val _changes = MutableStateFlow(0)
    /** Goes up when a spot, or the Home switch, changes. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    /** The rest of a folder being played, in order. */
    @Volatile var queue: List<MyFile> = emptyList()

    /** The other videos of [f]'s folder by date, from the day it was made on; the older ones come last. */
    fun restOfFolder(f: MyFile, files: List<MyFile> = MyFiles.state.value.files): List<MyFile> {
        val all = files.filter { it.home && it.place == f.place && it.folder == f.folder }.sortedWith(compareBy(::dayOf, { it.name.lowercase() }))
        val at = all.indexOfFirst { it.key == f.key }
        return if (at < 0) all else all.drop(at + 1) + all.take(at)
    }

    fun isHome(contentId: String?): Boolean = contentId?.startsWith(PREFIX) == true
    fun idOf(f: MyFile): String = PREFIX + hash(f.key)

    private fun hash(text: String) = MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PLACES, Context.MODE_PRIVATE)

    // ------------------------------------------------------------------ where each was stopped

    /** Position, length and when, of a video that was started and not finished. */
    fun spot(context: Context, contentId: String): Triple<Long, Long, Long>? {
        val p = prefs(context).getString(contentId, null)?.split(',')?.mapNotNull { it.toLongOrNull() } ?: return null
        return if (p.size == 3) Triple(p[0], p[1], p[2]) else null
    }

    fun load(context: Context, contentId: String): Pair<Long, Long>? = spot(context, contentId)?.let { it.first to it.second }

    fun save(context: Context, contentId: String, position: Long, length: Long) {
        // A short clip that is nearly over is done, like a long one in its last minute.
        val done = length > 0 && position >= length - minOf(60_000L, length / 10)
        if (done) return clear(context, contentId)
        prefs(context).edit().putString(contentId, "$position,$length,${System.currentTimeMillis()}").apply()
        _changes.update { it + 1 }
    }

    fun clear(context: Context, contentId: String) {
        prefs(context).edit().remove(contentId).apply()
        _changes.update { it + 1 }
    }

    /** Off unless the viewer wants them in Continue Watching on Home. */
    fun onHome(context: Context): Boolean = prefs(context).getBoolean(ON_HOME, false)
    fun setOnHome(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(ON_HOME, on).apply()
        _changes.update { it + 1 }
    }

    // ------------------------------------------------------------------ dates and pictures

    /** The day it was made: from its name when that has one, else when the file was last changed. */
    fun dayOf(f: MyFile): Long = FileNames.dateIn(f.name)?.let { (y, m, d) ->
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, 12, 0) }.timeInMillis
    } ?: f.modified

    /** Home videos by folder, the newest folder first; in each, the newest first. */
    fun byFolder(files: List<MyFile>, places: List<FilePlace>): List<Pair<String, List<MyFile>>> =
        files.filter { it.home }.groupBy { it.place to it.folder }.map { (k, list) ->
            val name = k.second.substringAfterLast('/').ifEmpty { places.firstOrNull { it.id == k.first }?.name.orEmpty() }
            name to list.sortedByDescending(::dayOf)
        }.sortedByDescending { (_, list) -> dayOf(list.first()) }

    /** The ones stopped part-way, for Continue Watching on Home; none while its switch is off. */
    fun started(context: Context): Flow<List<WatchProgress>> =
        combine(changes, MyFiles.state.map { it.files }.distinctUntilChanged()) { _, files ->
            if (!onHome(context)) return@combine emptyList()
            files.filter { it.home }.mapNotNull { f ->
                val id = idOf(f)
                val (at, length, day) = spot(context, id) ?: return@mapNotNull null
                WatchProgress(
                    contentId = id, contentType = CONTENT_TYPE, name = f.name.substringBeforeLast('.'),
                    poster = known(context, f)?.picture?.absolutePath, backdrop = null, logo = null, videoId = id,
                    season = null, episode = null, episodeTitle = null, position = at, duration = length, lastWatched = day,
                    progressPercent = if (length > 0) at * 100f / length else null
                )
            }.sortedByDescending { it.lastWatched }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private val looking = Mutex()

    /** Already made before, without opening the video. */
    fun known(context: Context, f: MyFile): HomeLook? {
        val id = hash(f.key + f.size)
        val length = prefs(context).getLong("length_$id", -1L)
        if (length < 0) return null
        return HomeLook(File(File(context.cacheDir, "my_files"), "$id.jpg").takeIf { it.isFile }, length)
    }

    /** One video at a time, and never while something plays. */
    suspend fun look(context: Context, f: MyFile): HomeLook? = withContext(Dispatchers.IO) {
        known(context, f)?.let { return@withContext it }
        looking.withLock {
            known(context, f)?.let { return@withLock it }
            PlayerSessionTracker.isSessionOpen.first { !it }
            val id = hash(f.key + f.size)
            val made = read(f) { r, length ->
                val at = if (length > 0) length * 100 else 0L
                val frame = if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 270)
                    else r.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { b ->
                        Bitmap.createScaledBitmap(b, 480, (480L * b.height / b.width.coerceAtLeast(1)).toInt().coerceAtLeast(1), true)
                    }
                val file = File(File(context.cacheDir, "my_files").apply { mkdirs() }, "$id.jpg")
                if (frame != null) file.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                HomeLook(file.takeIf { frame != null }, length)
            }
            // A video that can't be opened while its drive is there is not tried again and again.
            if (made != null) prefs(context).edit().putLong("length_$id", made.lengthMs).apply()
            made
        }
    }

    suspend fun lengthOf(f: MyFile): Long? = withContext(Dispatchers.IO) { looking.withLock { read(f) { _, length -> length } }?.takeIf { it > 0 } }

    private fun <T> read(f: MyFile, block: (MediaMetadataRetriever, Long) -> T): T? {
        val place = MyFiles.placeOf(MyFiles.state.value, f) ?: return null
        val bytes = runCatching { MyFiles.spot(place)?.open(f.path) }.getOrNull() ?: return null
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(Whole(bytes))
            block(r, r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { r.release() }
            runCatching { bytes.close() }
        }
    }

    private class Whole(private val bytes: FileBytes) : MediaDataSource() {
        override fun getSize(): Long = bytes.length
        override fun close() = Unit
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (size == 0) return 0
            if (position >= bytes.length) return -1
            bytes.seek(position)
            val part = if (offset == 0) buffer else ByteArray(size)
            val n = bytes.read(part, minOf(size, part.size))
            if (n > 0 && offset != 0) part.copyInto(buffer, offset, 0, n)
            return n
        }
    }
}
