package com.nuvio.tv.discord

import com.nuvio.tv.domain.model.AppIconOption
import org.json.JSONArray
import org.json.JSONObject

/** What somebody chose to show. Kept for each profile. */
internal data class DiscordChoices(
    val all: Boolean = true,
    val movies: Boolean = true,
    val live: Boolean = true,
    val tube: Boolean = true,
    val music: Boolean = true,
    val picture: Boolean = true,
    /** An [AppIconOption] name, or empty for the app icon's own color. */
    val logo: String = "",
    val time: Boolean = true,
    val hidePaused: Boolean = false,
    val button: Boolean = true,
    /** "Browsing Nuvio One" while the app is open and nothing plays. */
    val browsing: Boolean = true
) {
    fun shows(kind: DiscordItem.Kind): Boolean = all && when (kind) {
        DiscordItem.Kind.TITLE -> movies
        DiscordItem.Kind.LIVE -> live
        DiscordItem.Kind.TUBE -> tube
        DiscordItem.Kind.MUSIC -> music
        DiscordItem.Kind.BROWSING -> browsing
    }

    fun toJson(): String = JSONObject().put("all", all).put("movies", movies).put("live", live).put("tube", tube).put("music", music)
        .put("picture", picture).put("logo", logo).put("time", time).put("hidePaused", hidePaused).put("button", button).put("browsing", browsing).toString()

    companion object {
        fun from(text: String?): DiscordChoices {
            val o = runCatching { JSONObject(text.orEmpty()) }.getOrNull() ?: return DiscordChoices()
            val d = DiscordChoices()
            return DiscordChoices(
                o.optBoolean("all", d.all), o.optBoolean("movies", d.movies), o.optBoolean("live", d.live), o.optBoolean("tube", d.tube), o.optBoolean("music", d.music),
                o.optBoolean("picture", d.picture), o.optString("logo"), o.optBoolean("time", d.time), o.optBoolean("hidePaused", d.hidePaused), o.optBoolean("button", d.button),
                o.optBoolean("browsing", d.browsing)
            )
        }
    }
}

/** What is playing, as it is told to Discord. [start] and [end] are clock times, 0 when there is nothing to count. */
internal data class DiscordItem(
    val kind: Kind, val title: String, val sub: String, val picture: String?, val start: Long = 0L, val end: Long = 0L,
    val paused: Boolean = false
) {
    enum class Kind { TITLE, LIVE, TUBE, MUSIC, BROWSING }

    /** The same card apart from the clock, which only counts when it has jumped. */
    fun sameAs(other: DiscordItem?): Boolean = other != null && copy(start = 0, end = 0) == other.copy(start = 0, end = 0) &&
        (paused || kotlin.math.abs(start - other.start) < 5_000 && kotlin.math.abs(end - other.end) < 5_000)
}

internal object DiscordCard {
    const val APP_ID = "1587919369000722556"
    const val APP_URL = "https://github.com/zoga2o3-ops/Nuvio-One"
    private const val FIRST_LINE = 34
    /** Discord refuses a line that is longer. */
    private const val LONGEST = 128

    /** Pictures anybody may see. Every other address could hold a provider's login or a key, so it never leaves the TV. */
    private val PUBLIC = setOf(
        "images.metahub.space", "episodes.metahub.space", "image.tmdb.org", "artworks.thetvdb.com", "i.ytimg.com", "img.youtube.com",
        "yt3.ggpht.com", "lh3.googleusercontent.com", "yt3.googleusercontent.com"
    )

    fun publicPicture(url: String?): String? {
        val u = runCatching { java.net.URI(url?.trim().orEmpty()) }.getOrNull() ?: return null
        val host = u.host?.lowercase() ?: return null
        return url?.trim()?.takeIf { u.scheme.equals("https", true) && u.userInfo == null && u.query == null && host in PUBLIC }
    }

    /** The poster of a movie or show by its public id, whatever poster service this TV uses. */
    fun posterOf(contentId: String?): String? = contentId?.substringBefore(':')?.takeIf { Regex("tt\\d{5,12}").matches(it) }
        ?.let { "https://images.metahub.space/poster/medium/$it/img" }

    /** Long titles are cut in the first line, so "on Nuvio One" still fits; the whole title is under it. */
    fun short(title: String): String {
        if (title.length <= FIRST_LINE) return title
        val cut = title.take(FIRST_LINE - 2)
        return cut.substringBeforeLast(' ', cut).trimEnd(' ', ',', '.', ':', '-') + "…"
    }

    /** The icon among the app's pictures at Discord. Its number, as only Discord on a computer looks one up by name. */
    fun logo(choice: String, icon: AppIconOption): String = when (AppIconOption.entries.firstOrNull { it.name == choice } ?: icon) {
        AppIconOption.ORIGINAL -> "1587924324684406945"
        AppIconOption.ARCTIC_BLUE -> "1587927042626822204"
        AppIconOption.EMERALD -> "1587927042521960458"
        AppIconOption.ROSE_GOLD -> "1587927042438201345"
        AppIconOption.COPPER -> "1587927042375028767"
        AppIconOption.GRAPHITE -> "1587927042408579263"
    }

    private fun line(text: String): String? = text.trim().takeIf { it.isNotEmpty() }?.let { if (it.length < 2) "$it " else if (it.length > LONGEST) it.take(LONGEST - 1) + "…" else it }

    /** [picture] is Discord's own name for the big picture, null when there is none to show. */
    fun activity(item: DiscordItem, choices: DiscordChoices, picture: String?, logo: String, paused: String, live: String): JSONObject {
        val note = when { item.paused -> paused; item.kind == DiscordItem.Kind.LIVE -> live; else -> null }
        val assets = JSONObject().put("large_image", picture ?: logo)
        if (note != null) assets.put("large_text", note)
        if (picture != null) assets.put("small_image", logo).put("small_text", "Nuvio One")
        return JSONObject()
            .put("application_id", APP_ID)
            .put("name", if (item.kind == DiscordItem.Kind.BROWSING) "Nuvio One" else "${short(item.title)} on Nuvio One")
            .put("type", when (item.kind) { DiscordItem.Kind.BROWSING -> 0; DiscordItem.Kind.MUSIC -> 2; else -> 3 })
            .put("details", line(item.title))
            .putOpt("state", line(item.sub))
            .put("assets", assets)
            .apply {
                if (choices.time && !item.paused && item.end > item.start && item.start > 0) put("timestamps", JSONObject().put("start", item.start).put("end", item.end))
                if (choices.button) put("buttons", JSONArray().put("Get Nuvio One")).put("metadata", JSONObject().put("button_urls", JSONArray().put(APP_URL)))
            }
    }
}
