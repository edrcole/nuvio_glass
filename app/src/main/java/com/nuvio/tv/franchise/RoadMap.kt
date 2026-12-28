package com.nuvio.tv.franchise

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.atomic.AtomicInteger

/** One line of a road map somebody builds: a chapter's name, or a stop. */
@Immutable
sealed interface RoadItem {
    /** Tells lines apart while editing; never saved. */
    val uid: Int

    @Immutable
    data class Chapter(val title: String, override val uid: Int = nextUid()) : RoadItem

    @Immutable
    data class Stop(
        val imdb: String?,
        val tmdb: Int?,
        val tv: Boolean,
        val title: String,
        val year: Int,
        /** Empty = every season (or a movie). */
        val seasons: List<Int> = emptyList(),
        val episodeFrom: Int? = null,
        /** Null with [episodeFrom] set = from there to the end of the season. */
        val episodeTo: Int? = null,
        override val uid: Int = nextUid()
    ) : RoadItem {
        fun isSame(other: Stop): Boolean = tv == other.tv && (tmdb != null && tmdb == other.tmdb || imdb != null && imdb == other.imdb)

        fun node(key: String = "n", group: String = "") = FranchiseNode(
            key = key, tmdb = tmdb, imdb = imdb, tv = tv, title = title, year = year, group = group, seasons = seasons,
            episodeFrom = episodeFrom, episodeTo = episodeTo, introduces = emptyList()
        )
    }

    companion object {
        private val last = AtomicInteger()
        fun nextUid(): Int = last.incrementAndGet()
    }
}

enum class ShareStatus { WAITING, LIVE, DENIED }

/** A road map being shared: which one it is on the server, and how it is doing there. */
@Immutable
data class RoadShare(
    val id: String,
    /** Which account sent it, as a short hash. */
    val account: String,
    val status: ShareStatus,
    /** The version people see is still up (a changed one may be waiting, or was turned down). */
    val live: Boolean = false,
    val reason: String? = null,
    val adds: Int = 0,
    /** What was sent, to know whether it has changed since. */
    val sent: String = ""
)

/** A season as TMDB lists it. */
@Immutable
data class SeasonInfo(val number: Int, val episodes: Int, val year: Int?)

/** A road map made on this TV. */
@Immutable
data class RoadMap(
    val id: String,
    val name: String,
    /** 0xFFRRGGBB. */
    val accent: Int,
    val emblem: String,
    val items: List<RoadItem>,
    /** The question whether to share it has been asked. */
    val asked: Boolean = false,
    val share: RoadShare? = null,
    /** The logo on its poster, as [RoadLogo] keeps it; null follows the first title. */
    val logo: String? = null,
    val cast: RoadCastChoice = RoadCastChoice(),
    /** What the cast was last looked over for ([RoadCasting.checked]). Stays on this TV. */
    val castChecked: String = ""
) {
    val stops: List<RoadItem.Stop> get() = items.filterIsInstance<RoadItem.Stop>()
    val chapters: Int get() = items.count { it is RoadItem.Chapter }

    /** Its titles as the road shows them, each with its chapter's name. */
    fun nodes(): List<FranchiseNode> {
        var group = ""
        var n = 0
        return items.mapNotNull { x ->
            when (x) {
                is RoadItem.Chapter -> { group = x.title; null }
                is RoadItem.Stop -> x.node("n${++n}", group)
            }
        }
    }

    /** The pack format the road maps are read from, which is also what is shared. */
    fun packJson(): JSONObject {
        var group = ""
        val nodes = JSONArray()
        items.forEach { x ->
            when (x) {
                is RoadItem.Chapter -> group = x.title
                is RoadItem.Stop -> nodes.put(JSONObject().apply {
                    put("key", "n${nodes.length() + 1}").put("type", if (x.tv) "tv" else "movie").put("title", x.title).put("year", x.year)
                    x.imdb?.let { put("imdb", it) }
                    x.tmdb?.let { put("tmdb", it) }
                    if (group.isNotEmpty()) put("group", group)
                    if (x.seasons.isNotEmpty()) put("seasons", JSONArray(x.seasons))
                    x.episodeFrom?.let { from -> put("episodeRange", JSONObject().put("from", from).apply { x.episodeTo?.let { put("to", it) } }) }
                })
            }
        }
        return JSONObject().put("id", id).put("name", name)
            .put("theme", JSONObject().put("accent", "#%06x".format(accent and 0xFFFFFF)).put("emblem", emblem))
            .put("nodes", nodes)
            .put("routes", JSONObject().put("order", JSONObject().put("name", ROUTE).put("keys", JSONArray((1..nodes.length()).map { "n$it" }))))
            .apply {
                logo?.let { put("logo", it) }
                if (!cast.isDefault) put("cast", cast.toJson())
            }
    }

    /** What others would see, as one line: two versions with the same one are the same road map. */
    fun content(): String = buildString {
        append(name).append('|').append(accent).append('|').append(emblem)
        items.forEach { x ->
            when (x) {
                is RoadItem.Chapter -> append("|#").append(x.title)
                is RoadItem.Stop -> append('|').append(x.tv).append(x.imdb ?: x.tmdb).append(x.seasons).append(x.episodeFrom).append('-').append(x.episodeTo)
            }
        }
        // Only when chosen, so a road map shared before these existed hasn't changed.
        logo?.let { append("|logo:").append(it) }
        if (!cast.isDefault) append("|cast:").append(cast.off).append(cast.out.sorted()).append(cast.into.sorted())
    }.hashCode().toString(36)

    fun pack(): FranchisePack? = FranchisePackParser.parse(packJson(), id)?.copy(origin = RoadOrigin.MINE)

    fun toJson(): JSONObject = JSONObject().put("pack", packJson()).put("asked", asked).apply {
        if (castChecked.isNotEmpty()) put("castChecked", castChecked)
        share?.let { s ->
            put("share", JSONObject().put("id", s.id).put("account", s.account).put("status", s.status.name).put("live", s.live)
                .put("reason", s.reason.orEmpty()).put("adds", s.adds).put("sent", s.sent))
        }
    }

    companion object {
        private const val ROUTE = "Watch order"
        const val MAX_NAME = 40
        const val MAX_CHAPTER = 30
        const val MAX_STOPS = 600

        fun fromJson(o: JSONObject): RoadMap? = runCatching {
            val pack = FranchisePackParser.parse(o.getJSONObject("pack")) ?: return null
            of(pack, pack.id, pack.name).copy(
                asked = o.optBoolean("asked"),
                castChecked = o.optString("castChecked"),
                share = o.optJSONObject("share")?.let { s ->
                    RoadShare(
                        s.getString("id"), s.optString("account"), ShareStatus.valueOf(s.getString("status")), s.optBoolean("live"),
                        s.optString("reason").ifEmpty { null }, s.optInt("adds"), s.optString("sent")
                    )
                }
            )
        }.getOrNull()

        /** A road map that starts as a copy of [pack], in the order of its [route]. */
        fun of(pack: FranchisePack, id: String, name: String, route: FranchiseRoute = pack.routes.first()): RoadMap {
            val items = ArrayList<RoadItem>()
            var group = ""
            pack.nodesOf(route).forEach { n ->
                if (n.group.isNotBlank() && n.group != group) {
                    group = n.group
                    items += RoadItem.Chapter(n.group.take(MAX_CHAPTER))
                }
                items += RoadItem.Stop(n.imdb, n.tmdb, n.tv, n.title, n.year, n.seasons, n.episodeFrom, n.episodeTo)
            }
            return RoadMap(id, name.take(MAX_NAME), pack.accent, pack.emblem, items, logo = if (pack.origin == RoadOrigin.APP) pack.logo ?: RoadLogo.ofPack(pack.id) else pack.logo, cast = pack.cast)
        }

        fun newId(): String = "my-" + java.util.UUID.randomUUID().toString().take(12)
    }
}

/** Somebody else's road map, kept on this TV. */
@Immutable
data class AddedRoad(val id: String, val by: String, val at: Long, val packJson: String) {
    fun pack(): FranchisePack? = FranchisePackParser.parse(packJson)?.copy(id = packId(id), origin = RoadOrigin.COMMUNITY, by = by)
    fun toJson(): JSONObject = JSONObject().put("id", id).put("by", by).put("at", at).put("pack", packJson)

    companion object {
        fun packId(id: String) = "by-$id"
        fun fromJson(o: JSONObject): AddedRoad? =
            runCatching { AddedRoad(o.getString("id"), o.getString("by"), o.getLong("at"), o.getString("pack")) }.getOrNull()
    }
}

/** What the builder does to a road map's lines. Every change gives a new list. */
internal object RoadEdit {
    /** Adds the title at the end, or takes every stop of it off the road. */
    fun toggle(items: List<RoadItem>, stop: RoadItem.Stop): List<RoadItem> =
        if (items.any { it is RoadItem.Stop && it.isSame(stop) }) items.filterNot { it is RoadItem.Stop && it.isSame(stop) } else items + stop

    /** Adds what is missing of a collection; with nothing missing, takes it all off. */
    fun toggleAll(items: List<RoadItem>, stops: List<RoadItem.Stop>): List<RoadItem> {
        val missing = stops.filterNot { s -> items.any { it is RoadItem.Stop && it.isSame(s) } }
        return if (missing.isNotEmpty()) items + missing else items.filterNot { x -> x is RoadItem.Stop && stops.any(x::isSame) }
    }

    /** Release order. Chapters go: the titles in them no longer belong together. */
    fun byYear(items: List<RoadItem>): List<RoadItem> = items.filterIsInstance<RoadItem.Stop>()
        .sortedWith(compareBy<RoadItem.Stop> { it.year }.thenBy { if (it.tv) it.seasons.firstOrNull() ?: 1 else 0 })

    fun move(items: List<RoadItem>, from: Int, by: Int): List<RoadItem> {
        val to = from + by
        if (from !in items.indices || to !in items.indices) return items
        return items.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** [chosen] of [all] seasons at this stop; all of them is the whole show. */
    fun withSeasons(stop: RoadItem.Stop, chosen: Collection<Int>, all: List<SeasonInfo>): RoadItem.Stop {
        val list = chosen.distinct().sorted()
        val whole = list.containsAll(all.map { it.number })
        val year = all.firstOrNull { it.number == (if (whole) all.first().number else list.first()) }?.year ?: stop.year
        return stop.copy(seasons = if (whole) emptyList() else list, year = year, episodeFrom = null, episodeTo = null)
    }

    /** The one season this stop is about, when it is only one. */
    fun oneSeason(stop: RoadItem.Stop, all: List<SeasonInfo>): SeasonInfo? {
        val number = stop.seasons.singleOrNull() ?: if (stop.seasons.isEmpty()) all.singleOrNull()?.number else null
        return all.firstOrNull { it.number == number }
    }

    fun episodes(stop: RoadItem.Stop, season: SeasonInfo): IntRange = (stop.episodeFrom ?: 1)..maxOf(stop.episodeTo ?: season.episodes, stop.episodeFrom ?: 1)

    fun perSeason(items: List<RoadItem>, stop: RoadItem.Stop, all: List<SeasonInfo>): List<RoadItem> = items.flatMap { x ->
        if (x.uid != stop.uid) listOf(x)
        else stop.seasons.ifEmpty { all.map { it.number } }.mapIndexed { i, n ->
            stop.copy(seasons = listOf(n), year = all.firstOrNull { it.number == n }?.year ?: stop.year, uid = if (i == 0) stop.uid else RoadItem.nextUid())
        }
    }

    /** Two stops out of one: up to and including episode [last], and the rest. */
    fun split(items: List<RoadItem>, stop: RoadItem.Stop, season: SeasonInfo, last: Int): List<RoadItem> {
        val range = episodes(stop, season)
        if (last < range.first || last >= range.last) return items
        return items.flatMap { x ->
            if (x.uid != stop.uid) listOf(x) else listOf(
                stop.copy(seasons = listOf(season.number), episodeFrom = range.first, episodeTo = last),
                stop.copy(seasons = listOf(season.number), episodeFrom = last + 1, episodeTo = range.last, uid = RoadItem.nextUid())
            )
        }
    }

    /** The part of the same season that ends where [stop] starts, or the other way around. */
    fun joinable(items: List<RoadItem>, stop: RoadItem.Stop): RoadItem.Stop? {
        val from = stop.episodeFrom ?: return null
        return items.filterIsInstance<RoadItem.Stop>().firstOrNull { x ->
            x.uid != stop.uid && x.isSame(stop) && x.seasons == stop.seasons && x.episodeFrom != null &&
                (x.episodeTo?.let { it + 1 == from } == true || stop.episodeTo?.let { it + 1 == x.episodeFrom } == true)
        }
    }

    fun join(items: List<RoadItem>, stop: RoadItem.Stop, season: SeasonInfo?): List<RoadItem> {
        val other = joinable(items, stop) ?: return items
        val (a, b) = if (stop.episodeFrom!! < other.episodeFrom!!) stop to other else other to stop
        val whole = a.episodeFrom == 1 && (b.episodeTo == null || season != null && b.episodeTo >= season.episodes)
        val joined = a.copy(episodeFrom = if (whole) null else a.episodeFrom, episodeTo = if (whole) null else b.episodeTo)
        // It stays where the first of the two is on the road.
        val at = items.indexOfFirst { it.uid == a.uid || it.uid == b.uid }
        return items.mapIndexedNotNull { i, x -> if (i == at) joined else x.takeIf { it.uid != a.uid && it.uid != b.uid } }
    }

    /** Ready to save: no chapter without titles, and none without a name. */
    fun tidy(items: List<RoadItem>, unnamed: String): List<RoadItem> = items.filterIndexed { i, x -> x is RoadItem.Stop || items.getOrNull(i + 1) is RoadItem.Stop }
        .map { if (it is RoadItem.Chapter) it.copy(title = it.title.trim().ifEmpty { unnamed }) else it }

    /** The year of a TMDB date, or null for a title that has none yet. */
    fun yearOf(date: String?): Int? = date?.take(4)?.toIntOrNull()?.takeIf { it in 1870..Calendar.getInstance().get(Calendar.YEAR) + 20 }
}
