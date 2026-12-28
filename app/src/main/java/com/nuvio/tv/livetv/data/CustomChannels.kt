package com.nuvio.tv.livetv.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Build-your-own 24/7 channels: a named pool of films and episodes (whole seasons picked by the
 * user) playing in order or shuffled, from an anchor moment.
 *
 * Definitions live in their own JSON file per profile ([definitionsFile]), kept completely apart
 * from the playlists payload so neither can clobber the other in sync. Live TV sync carries the
 * file's JSON as its own key ("custom_channels", mirrored by LiveTvPreferences), which older
 * builds simply preserve and ignore. Each device derives its local playlist text and schedule
 * file from the definition; episode durations ride along in the JSON so every device computes
 * the same slots without re-fetching meta.
 */
data class CustomChannelEntry(
    val parentType: String,
    val parentId: String,
    val parentTitle: String,
    val videoId: String,
    val season: Int?,
    val episode: Int?,
    val title: String,
    val durationMs: Long
) {
    /** This entry's playout item, with its parent title attached for picking and the guide. */
    fun toSeriesEpisode(): SeriesEpisode = SeriesEpisode(
        videoId = videoId,
        season = season,
        episode = episode,
        title = title,
        durationMs = durationMs,
        parentType = parentType,
        parentId = parentId,
        parentTitle = parentTitle
    )

    /** Stable identity for dedupe when pools merge (same film/episode added twice counts once). */
    fun key(): String = listOf(parentType, parentId, videoId, season, episode).joinToString("|")
}

/** Where a channel this account shared is kept. [sent] tells whether it changed since. */
data class ChannelShare(val id: String, val account: String, val sent: String)

data class CustomChannelDef(
    val id: String,
    val name: String,
    val poster: String,
    val anchorMs: Long,
    val shuffle: Boolean,
    val language: String = "",
    val entries: List<CustomChannelEntry>,
    val plan: ChannelPlan = ChannelPlan.NONE,
    val sources: ChannelSources = ChannelSources.NONE,
    /** The shared channel this is a copy of. */
    val from: String = "",
    val share: ChannelShare? = null
) {
    /** Distinct titles in the pool, as "series:<id>" / "movie:<id>" keys. */
    val titleKeys: List<String> get() = entries.map { "${it.parentType}:${it.parentId}" }.distinct()

    /** This channel without set times or picked sources for titles it no longer has. */
    fun tidied(): CustomChannelDef = titleKeys.toSet().let { titles ->
        copy(plan = plan.forTitles(titles), sources = sources.forTitles(titles))
    }
}

object CustomChannels {

    fun newId(): String = "custom_" + UUID.randomUUID().toString().replace("-", "").take(16)

    /** This profile's definitions file: one JSON file per profile, beside the playlist files. */
    fun definitionsFile(filesDir: File, profileId: Int): File =
        File(File(filesDir, "livetv"), "custom_channels_p$profileId.json")

    /** The sync key name for [profileId]'s definitions (profile 1 keeps the bare name). */
    fun syncKeyName(profileId: Int): String =
        if (profileId <= 1) "custom_channels" else "custom_channels_p$profileId"

    fun profileIdOfSyncKey(name: String): Int? = when {
        name == "custom_channels" -> 1
        name.startsWith("custom_channels_p") -> name.removePrefix("custom_channels_p").toIntOrNull()
        else -> null
    }

    fun isSyncKey(name: String): Boolean = profileIdOfSyncKey(name) != null

    /** Every profile's definitions on this device (for finding one channel by id at playback). */
    fun loadAll(filesDir: File): List<CustomChannelDef> =
        File(filesDir, "livetv").listFiles { f -> f.name.startsWith("custom_channels_p") && f.extension == "json" }
            ?.flatMap { decode(runCatching { it.readText(Charsets.UTF_8) }.getOrDefault("")) }
            .orEmpty()

    /** The definitions saved for [profileId] on this device (empty when none saved yet). */
    fun load(filesDir: File, profileId: Int): List<CustomChannelDef> {
        val file = definitionsFile(filesDir, profileId)
        if (!file.exists()) return emptyList()
        return decode(runCatching { file.readText(Charsets.UTF_8) }.getOrDefault(""))
    }

    /** Atomically replaces [profileId]'s definitions file with [defs] as JSON. */
    fun save(filesDir: File, profileId: Int, defs: List<CustomChannelDef>) {
        saveRaw(filesDir, profileId, encode(defs))
    }

    /** Writes raw definition JSON (as carried by sync) for [profileId], atomically. */
    fun saveRaw(filesDir: File, profileId: Int, json: String) {
        val file = definitionsFile(filesDir, profileId)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        runCatching {
            tmp.writeText(json, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    /** Removes [profileId]'s definitions file (its sync key then reads as empty everywhere). */
    fun delete(filesDir: File, profileId: Int) {
        runCatching { definitionsFile(filesDir, profileId).delete() }
    }

    /** The playout schedule for one definition, in the channel's chosen order mode. */
    fun scheduleFor(def: CustomChannelDef): SeriesSchedule = SeriesSchedule(
        anchorMs = def.anchorMs,
        episodes = def.entries.map { it.toSeriesEpisode() },
        language = def.language,
        shuffle = def.shuffle,
        seed = def.id.hashCode().toLong(),
        plan = def.plan
    )

    fun encode(defs: List<CustomChannelDef>): String {
        val arr = JSONArray()
        defs.forEach { def ->
            val items = JSONArray()
            def.entries.forEach { e ->
                items.put(
                    JSONObject()
                        .put("pt", e.parentType).put("pid", e.parentId).put("ptitle", e.parentTitle)
                        .put("vid", e.videoId)
                        .put("s", e.season ?: JSONObject.NULL).put("e", e.episode ?: JSONObject.NULL)
                        .put("dur", e.durationMs).put("title", e.title)
                )
            }
            // Written only when used, so a plain channel's saved text stays what older versions wrote.
            val channel = JSONObject()
                .put("id", def.id).put("name", def.name).put("poster", def.poster)
                .put("anchor", def.anchorMs).put("shuffle", def.shuffle)
                .put("lang", def.language).put("items", items)
            if (def.plan != ChannelPlan.NONE) channel.put("plan", def.plan.toJson())
            if (!def.sources.isDefault) channel.put("sources", def.sources.toJson())
            if (def.from.isNotEmpty()) channel.put("from", def.from)
            def.share?.let { channel.put("share", JSONObject().put("id", it.id).put("acc", it.account).put("sent", it.sent)) }
            arr.put(channel)
        }
        return arr.toString()
    }

    fun decode(json: String?): List<CustomChannelDef> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val itemsArr = o.optJSONArray("items") ?: JSONArray()
                val entries = (0 until itemsArr.length()).mapNotNull { j ->
                    val e = itemsArr.optJSONObject(j) ?: return@mapNotNull null
                    val videoId = e.optString("vid").trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val durationMs = e.optLong("dur", 0L)
                    if (durationMs <= 0L) return@mapNotNull null
                    CustomChannelEntry(
                        parentType = e.optString("pt").trim().ifBlank { "series" },
                        parentId = e.optString("pid").trim(),
                        parentTitle = e.optString("ptitle").trim(),
                        videoId = videoId,
                        season = if (e.isNull("s")) null else e.optInt("s"),
                        episode = if (e.isNull("e")) null else e.optInt("e"),
                        title = e.optString("title").trim(),
                        durationMs = durationMs
                    )
                }
                if (entries.isEmpty()) return@mapNotNull null
                CustomChannelDef(
                    id = id,
                    name = o.optString("name").trim(),
                    poster = o.optString("poster").trim(),
                    anchorMs = o.optLong("anchor", 0L),
                    shuffle = o.optBoolean("shuffle", false),
                    language = o.optString("lang").trim(),
                    entries = entries,
                    plan = ChannelPlan.fromJson(o.optJSONObject("plan")),
                    sources = ChannelSources.fromJson(o.optJSONObject("sources")),
                    from = o.optString("from"),
                    share = o.optJSONObject("share")?.let { ChannelShare(it.optString("id"), it.optString("acc"), it.optString("sent")) }?.takeIf { it.id.isNotEmpty() }
                )
            }
        }.getOrDefault(emptyList())
    }
}

/** This playout item as a stored definition entry. */
fun SeriesEpisode.toCustomEntry(): CustomChannelEntry = CustomChannelEntry(
    parentType = parentType.ifBlank { if (season == null && episode == null) "movie" else "series" },
    parentId = parentId,
    parentTitle = parentTitle,
    videoId = videoId,
    season = season,
    episode = episode,
    title = title,
    durationMs = durationMs
)
