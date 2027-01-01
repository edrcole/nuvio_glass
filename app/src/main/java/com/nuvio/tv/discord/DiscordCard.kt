package com.nuvio.tv.discord

import com.nuvio.tv.domain.model.AppIconOption
import org.json.JSONArray
import org.json.JSONObject

/** What somebody chose to show. Kept for each profile; the phone reads and writes the same text. */
internal data class DiscordChoices(
    val all: Boolean = true,
    val movies: Boolean = true,
    val live: Boolean = true,
    val tube: Boolean = true,
    val music: Boolean = true,
    /** "Browsing Nuvio One" while the app is open and nothing plays. */
    val browsing: Boolean = true,
    /** [TITLE]: "Heat on Nuvio One". [APP]: "Nuvio One". */
    val line: String = TITLE,
    /** [FULL], [NUMBER] or [NONE]. */
    val episode: String = FULL,
    val picture: Boolean = true,
    /** An [AppIconOption] name, or empty for the app icon's own color. */
    val logo: String = "",
    val time: Boolean = true,
    /** "Marvel road map · 14 of 62" for a title of a road map that is under way. */
    val road: Boolean = true,
    val hidePaused: Boolean = false,
    /** [GET], [ABOUT], [PARTY] or [NONE]. */
    val button1: String = GET,
    val button2: String = ABOUT,
    /** [AUTO]: watching or listening. [PLAY]: playing, like a game. */
    val type: String = AUTO,
    /** "online", "idle" or "dnd". */
    val status: String = "online",
    /** Nothing is shown until then, in clock time. */
    val until: Long = 0L,
    /** Titles that are never shown: name by id. */
    val hidden: Map<String, String> = emptyMap(),
    /** The same choices on the account's other devices. */
    val same: Boolean = true,
    /** When somebody last changed something; 0 when nobody did. */
    val changed: Long = 0L
) {
    fun shows(kind: DiscordItem.Kind, now: Long = System.currentTimeMillis()): Boolean = all && now >= until && when (kind) {
        DiscordItem.Kind.TITLE -> movies
        DiscordItem.Kind.LIVE -> live
        DiscordItem.Kind.TUBE -> tube
        DiscordItem.Kind.MUSIC -> music
        DiscordItem.Kind.BROWSING -> browsing
    }

    fun hides(id: String?, name: String): Boolean =
        hidden.isNotEmpty() && (key(id) in hidden || hidden.values.any { it.equals(name.trim(), ignoreCase = true) })

    fun hiding(id: String?, name: String, hide: Boolean): DiscordChoices {
        val rest = hidden.filterNot { (k, v) -> k == key(id) || v.equals(name.trim(), ignoreCase = true) }
        return copy(hidden = if (hide) (rest + (key(id) to name.trim())).entries.toList().takeLast(MOST_HIDDEN).associate { it.toPair() } else rest)
    }

    fun toJson(): String = JSONObject().put("all", all).put("movies", movies).put("live", live).put("tube", tube).put("music", music).put("browsing", browsing)
        .put("line", line).put("episode", episode).put("picture", picture).put("logo", logo).put("time", time).put("road", road).put("hidePaused", hidePaused)
        .put("button1", button1).put("button2", button2).put("type", type).put("status", status).put("until", until)
        .put("hidden", JSONObject().apply { hidden.forEach { (k, v) -> put(k, v) } }).put("same", same).put("changed", changed).toString()

    companion object {
        const val TITLE = "title"
        const val APP = "app"
        const val FULL = "full"
        const val NUMBER = "number"
        const val NONE = "none"
        const val GET = "get"
        const val ABOUT = "about"
        const val PARTY = "party"
        const val AUTO = "auto"
        const val PLAY = "play"
        private const val MOST_HIDDEN = 200

        /** A show by its public id, whichever episode it is. */
        fun key(id: String?): String = id.orEmpty().trim().let { if (it.startsWith("tt")) it.substringBefore(':') else it }.ifEmpty { "-" }

        fun from(text: String?): DiscordChoices {
            val o = runCatching { JSONObject(text.orEmpty()) }.getOrNull() ?: return DiscordChoices()
            val d = DiscordChoices()
            // Before there were two buttons to choose, there was one to turn off.
            val none = !o.has("button1") && !o.optBoolean("button", true)
            val hidden = o.optJSONObject("hidden")
            return DiscordChoices(
                all = o.optBoolean("all", d.all), movies = o.optBoolean("movies", d.movies), live = o.optBoolean("live", d.live), tube = o.optBoolean("tube", d.tube),
                music = o.optBoolean("music", d.music), browsing = o.optBoolean("browsing", d.browsing), line = o.optString("line", d.line), episode = o.optString("episode", d.episode),
                picture = o.optBoolean("picture", d.picture), logo = o.optString("logo"), time = o.optBoolean("time", d.time), road = o.optBoolean("road", d.road),
                hidePaused = o.optBoolean("hidePaused", d.hidePaused), button1 = o.optString("button1", if (none) NONE else d.button1), button2 = o.optString("button2", if (none) NONE else d.button2),
                type = o.optString("type", d.type), status = o.optString("status", d.status), until = o.optLong("until"),
                hidden = hidden?.keys()?.asSequence()?.associateWith { hidden.optString(it) }.orEmpty(), same = o.optBoolean("same", d.same), changed = o.optLong("changed")
            )
        }
    }
}

/** The words on a card, in the viewer's language. */
internal class DiscordWords(val paused: String, val live: String, val get: String, val imdb: String, val youTube: String, val party: String)

/** What is playing, as it is told to Discord. [start] and [end] are clock times, 0 when there is nothing to count. */
internal data class DiscordItem(
    val kind: Kind, val title: String, val sub: String, val picture: String?, val start: Long = 0L, val end: Long = 0L,
    val paused: Boolean = false,
    /** "S2 E3", or null for something without episodes; [name] is the episode's own name. */
    val episode: String? = null, val name: String? = null,
    val id: String? = null,
    /** Where a title can be looked up, if that is a public page. */
    val about: String? = null,
    val road: String? = null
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

    fun imdb(contentId: String?): String? = contentId?.substringBefore(':')?.takeIf { Regex("tt\\d{5,12}").matches(it) }

    /** The poster of a movie or show by its public id, whatever poster service this TV uses. */
    fun posterOf(contentId: String?): String? = imdb(contentId)?.let { "https://images.metahub.space/poster/medium/$it/img" }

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

    /** What stands under the title. */
    fun second(item: DiscordItem, choices: DiscordChoices): String = if (item.episode == null) item.sub else when (choices.episode) {
        DiscordChoices.NONE -> ""
        DiscordChoices.NUMBER -> item.episode
        else -> listOfNotNull(item.episode, item.name?.takeIf { it.isNotBlank() }).joinToString(" · ")
    }

    /** At most two; the same one isn't shown twice. [party] is the invitation to the party that is open now. */
    fun buttons(item: DiscordItem, choices: DiscordChoices, party: String?, words: DiscordWords): List<Pair<String, String>> =
        listOf(choices.button1, choices.button2).distinct().mapNotNull { b ->
            when (b) {
                DiscordChoices.GET -> words.get to APP_URL
                DiscordChoices.ABOUT -> item.about?.let { (if (item.kind == DiscordItem.Kind.TUBE) words.youTube else words.imdb) to it }
                DiscordChoices.PARTY -> party?.takeIf { it.startsWith("https://") && item.kind == DiscordItem.Kind.TITLE }?.let { words.party to it }
                else -> null
            }
        }

    /** [picture] is Discord's own name for the big picture, null when there is none to show. */
    fun activity(item: DiscordItem, choices: DiscordChoices, picture: String?, logo: String, words: DiscordWords, party: String? = null): JSONObject {
        val browsing = item.kind == DiscordItem.Kind.BROWSING
        val note = when {
            item.paused -> words.paused
            item.kind == DiscordItem.Kind.LIVE -> words.live
            else -> item.road?.takeIf { choices.road }?.let(::line)
        }
        val assets = JSONObject().put("large_image", picture ?: logo)
        if (note != null) assets.put("large_text", note)
        if (picture != null) assets.put("small_image", logo).put("small_text", "Nuvio One")
        val buttons = buttons(item, choices, party, words)
        return JSONObject()
            .put("application_id", APP_ID)
            .put("name", if (browsing || choices.line == DiscordChoices.APP) "Nuvio One" else "${short(item.title)} on Nuvio One")
            .put("type", when { browsing || choices.type == DiscordChoices.PLAY -> 0; item.kind == DiscordItem.Kind.MUSIC -> 2; else -> 3 })
            .put("details", line(item.title))
            .putOpt("state", line(second(item, choices)))
            .put("assets", assets)
            .apply {
                if (choices.time && !item.paused && item.end > item.start && item.start > 0) put("timestamps", JSONObject().put("start", item.start).put("end", item.end))
                if (buttons.isNotEmpty()) put("buttons", JSONArray(buttons.map { it.first })).put("metadata", JSONObject().put("button_urls", JSONArray(buttons.map { it.second })))
            }
    }
}
