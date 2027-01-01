package com.nuvio.tv.myfiles

import android.content.Context
import androidx.compose.runtime.Immutable
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import com.nuvio.tv.livetv.record.SmbConfig
import com.nuvio.tv.livetv.record.SmbSettings
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** What a folder was said to hold, which decides whether anything is looked up. */
enum class FileKind { TITLES, HOME, BOTH }

/** A folder on a drive or a shared folder that was added to My Files. */
@Immutable
data class FilePlace(
    val id: String,
    val name: String,
    /** What it is on: the drive's or computer's name. */
    val on: String,
    val kind: FileKind,
    /** The drive's id, for a folder on a drive. */
    val drive: String? = null,
    /** The saved login's id, for a shared folder; [RECORDINGS] is the one set up for recordings. */
    val share: String? = null,
    /** Its path on the drive or share. */
    val path: String = ""
) {
    val isShare: Boolean get() = share != null

    companion object {
        const val RECORDINGS = "recordings"
    }
}

/** What a video turned out to be. */
@Immutable
data class FileTitle(
    val name: String,
    val year: Int?,
    val tv: Boolean,
    val imdb: String?,
    val tmdb: Int?,
    val poster: String?,
    val season: Int? = null,
    val episode: Int? = null,
    val lastEpisode: Int? = null
) {
    /** The id the rest of the app knows the title by. */
    val contentId: String get() = imdb ?: "tmdb:$tmdb"
    val type: String get() = if (tv) "series" else "movie"
    val videoId: String get() = if (tv && season != null && episode != null) "$contentId:$season:$episode" else contentId
}

/** One video. [path] is where it is under its folder. */
@Immutable
data class MyFile(
    val place: String,
    val path: String,
    val size: Long,
    val modified: Long,
    /** Names of the subtitles next to it. */
    val subtitles: List<String> = emptyList(),
    val title: FileTitle? = null,
    val home: Boolean = false,
    /** Chosen by the viewer, so a scan never changes it. */
    val chosen: Boolean = false,
    /** Looked for already: only looked for again when asked to. */
    val looked: Boolean = false
) {
    val name: String get() = path.substringAfterLast('/')
    val folder: String get() = path.substringBeforeLast('/', "")
    val key: String get() = "$place\n$path"
}

/** The folders and what was found in them, kept on this device only. */
internal class MyFilesStore(context: Context) {
    private val app = context.applicationContext
    private val dir = File(app.filesDir, "my_files")
    private val index = File(dir, "index.json")

    fun read(): Pair<List<FilePlace>, List<MyFile>> = runCatching {
        val o = JSONObject(index.readText())
        val places = o.getJSONArray("places").objects().mapNotNull(::place)
        val ids = places.mapTo(HashSet()) { it.id }
        places to o.getJSONArray("files").objects().map(::file).filter { it.place in ids }
    }.getOrDefault(emptyList<FilePlace>() to emptyList())

    @Synchronized
    fun write(places: List<FilePlace>, files: List<MyFile>) {
        runCatching {
            dir.mkdirs()
            val o = JSONObject()
                .put("places", JSONArray().also { a -> places.forEach { a.put(json(it)) } })
                .put("files", JSONArray().also { a -> files.forEach { a.put(json(it)) } })
            val next = File(dir, "index.json.tmp")
            next.writeText(o.toString())
            if (!next.renameTo(index)) { next.copyTo(index, overwrite = true); next.delete() }
        }
    }

    // ------------------------------------------------------------ logins of shared folders

    private fun secure() = ProtectedProfilePreferences(app, "my_files_shares", "my_files_shares_key")
    private fun shares(): JSONObject = runCatching { JSONObject(secure().read(0) ?: "{}") }.getOrDefault(JSONObject())

    fun share(id: String): SmbConfig? {
        if (id == FilePlace.RECORDINGS) return SmbSettings.load(app)
        val o = shares().optJSONObject(id) ?: return null
        return SmbConfig(o.optString("host"), o.optInt("port", 445), o.optString("share"), o.optString("folder"),
            o.optString("domain"), o.optString("user"), o.optString("password"))
    }

    fun shareIds(): List<String> = shares().keys().asSequence().toList()

    @Synchronized
    fun saveShare(id: String, c: SmbConfig): Boolean = runCatching {
        secure().write(0, shares().put(id, JSONObject().put("host", c.host).put("port", c.port).put("share", c.share)
            .put("folder", c.folder).put("domain", c.domain).put("user", c.username).put("password", c.password)).toString())
    }.isSuccess

    @Synchronized
    fun dropShare(id: String) {
        runCatching { secure().write(0, shares().apply { remove(id) }.toString()) }
    }

    private fun json(p: FilePlace) = JSONObject().put("id", p.id).put("name", p.name).put("on", p.on).put("kind", p.kind.name)
        .putOpt("drive", p.drive).putOpt("share", p.share).put("path", p.path)

    private fun place(o: JSONObject): FilePlace? = FilePlace(
        o.optString("id").ifEmpty { return null }, o.optString("name"), o.optString("on"),
        runCatching { FileKind.valueOf(o.optString("kind")) }.getOrDefault(FileKind.BOTH),
        o.text("drive"), o.text("share"), o.optString("path")
    )

    private fun json(f: MyFile) = JSONObject().put("place", f.place).put("path", f.path).put("size", f.size).put("modified", f.modified).apply {
        if (f.subtitles.isNotEmpty()) put("subs", JSONArray(f.subtitles))
        if (f.home) put("home", true)
        if (f.chosen) put("chosen", true)
        if (f.looked) put("looked", true)
        f.title?.let { t ->
            put("title", JSONObject().put("name", t.name).putOpt("year", t.year).put("tv", t.tv).putOpt("imdb", t.imdb).putOpt("tmdb", t.tmdb)
                .putOpt("poster", t.poster).putOpt("s", t.season).putOpt("e", t.episode).putOpt("last", t.lastEpisode))
        }
    }

    private fun file(o: JSONObject) = MyFile(
        o.optString("place"), o.optString("path"), o.optLong("size"), o.optLong("modified"),
        o.optJSONArray("subs")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty(),
        o.optJSONObject("title")?.let { t ->
            FileTitle(t.optString("name"), t.number("year"), t.optBoolean("tv"), t.text("imdb"), t.number("tmdb"), t.text("poster"),
                t.number("s"), t.number("e"), t.number("last"))
        },
        o.optBoolean("home"), o.optBoolean("chosen"), o.optBoolean("looked")
    )

    private fun JSONObject.text(k: String) = if (has(k) && !isNull(k)) getString(k).takeIf { it.isNotEmpty() } else null
    private fun JSONObject.number(k: String) = if (has(k) && !isNull(k)) getInt(k) else null
    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }
}
