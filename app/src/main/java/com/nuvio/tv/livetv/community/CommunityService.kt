package com.nuvio.tv.livetv.community

import androidx.compose.runtime.Immutable
import com.nuvio.tv.franchise.RoadMap
import com.nuvio.tv.franchise.RoadShareException
import com.nuvio.tv.franchise.RoadShareJson
import com.nuvio.tv.franchise.RoadShareService
import com.nuvio.tv.franchise.ShareStatus
import com.nuvio.tv.franchise.SharedCard
import com.nuvio.tv.livetv.data.ChannelShare
import com.nuvio.tv.livetv.data.CustomChannelDef
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** The set time that says most about a channel. A blank [title] is any of its movies. */
@Immutable
data class MainTime(val title: String, val atMinute: Int, val days: Set<Int>)

/** A shared channel as the community page lists it. */
@Immutable
data class ChannelCard(
    val id: String, val name: String, val by: String, val adds: Int, val likes: Int, val at: Long,
    val shuffle: Boolean, val shows: Int, val movies: Int, val videos: Int,
    /** Its first titles' IMDb ids and names. */
    val pics: List<Pair<String, String>>, val main: MainTime?,
    /** Why it is in the spotlight: new, worth finding or popular. */
    val why: Int? = null
)

/** One page of a list, and this week's spotlight when it was asked for. */
@Immutable
data class Listing<T>(val items: List<T> = emptyList(), val spot: List<T> = emptyList(), val more: Boolean = false, val loading: Boolean = true, val failed: Boolean = false)

/** Something this account shared. */
@Immutable
data class OwnShare(val id: String, val name: String, val status: ShareStatus, val live: Boolean, val reason: String?, val adds: Int, val likes: Int, val spot: Boolean)

/** What the service knows about the person looking. */
@Immutable
data class CommunityMe(val week: Long, val channels: List<OwnShare>, val maps: List<OwnShare>, val liked: Set<String>)

internal object CommunityJson {
    private val shareId = Regex("[0-9a-f]{16}")

    fun card(o: JSONObject): ChannelCard? = runCatching {
        ChannelCard(
            id = o.getString("id").also { require(shareId.matches(it)) },
            name = o.getString("name").also { require(it.isNotBlank()) }.take(ChannelPack.MAX_NAME), by = o.getString("by").take(RoadShareJson.MAX_BY),
            adds = o.optInt("adds"), likes = o.optInt("likes"), at = o.getLong("at"), shuffle = o.optBoolean("shuffle"),
            shows = o.getInt("shows"), movies = o.getInt("movies"), videos = o.getInt("videos"),
            pics = o.getJSONArray("pics").let { a -> (0 until minOf(a.length(), 4)).map { i -> a.getJSONArray(i).let { it.getString(0).also { id -> require(ChannelPack.isImdb(id)) } to it.getString(1) } } },
            main = o.optJSONObject("main")?.let { m -> MainTime(m.optString("title"), m.getInt("at"), m.getJSONArray("days").let { d -> (0 until d.length()).map(d::getInt) }.toSet()) },
            why = if (o.has("why")) o.getInt("why") else null
        )
    }.getOrNull()

    fun <T : Any> listing(o: JSONObject, key: String, card: (JSONObject) -> T?): Listing<T> = Listing(
        o.optJSONArray(key)?.objects().orEmpty().mapNotNull(card), o.optJSONArray("spot")?.objects().orEmpty().mapNotNull(card), o.optBoolean("more"), loading = false
    )

    fun me(o: JSONObject): CommunityMe {
        fun own(key: String) = o.getJSONArray(key).objects().map { m ->
            OwnShare(
                m.getString("id"), m.optString("name"), ShareStatus.valueOf(m.getString("status").uppercase()), m.optBoolean("live"),
                if (m.isNull("reason")) null else m.optString("reason").ifEmpty { null }, m.optInt("adds"), m.optInt("likes"), m.optBoolean("spot")
            )
        }
        return CommunityMe(o.getLong("week"), own("channels"), own("maps"), o.getJSONArray("liked").let { a -> (0 until a.length()).map(a::getString) }.toSet())
    }
}

/** Channels and road maps people share, on the same small service as [RoadShareService]. */
@Singleton
class CommunityService @Inject constructor(private val share: RoadShareService) {
    val canShare: Boolean get() = share.canShare
    val signedIn get() = share.signedIn
    val isSignedIn: Boolean get() = share.isSignedIn
    val account: String? get() = share.account

    /** [with] is an IMDb id: only the channels that have that title. */
    suspend fun channels(top: Boolean, page: Int = 0, with: String? = null): Listing<ChannelCard> =
        CommunityJson.listing(share.call("GET", "/v1/channels?${query(top, page)}${if (with != null) "&with=$with" else if (page == 0) "&spot=1" else ""}"), "channels", CommunityJson::card)

    suspend fun maps(top: Boolean, page: Int = 0): Listing<SharedCard> =
        CommunityJson.listing(share.call("GET", "/v1/maps?${query(top, page)}${if (page == 0) "&spot=1" else ""}"), "maps", RoadShareJson::card)

    private fun query(top: Boolean, page: Int) = "sort=${if (top) "top" else "new"}&page=$page"

    suspend fun channel(id: String): Pair<ChannelCard, ChannelPack> {
        val o = share.call("GET", "/v1/channels/$id")
        val card = CommunityJson.card(o)
        val pack = o.optJSONObject("pack")?.let(ChannelPack::parse)
        return if (card == null || pack == null) throw RoadShareException(0, null) else card to pack
    }

    suspend fun me(): CommunityMe = CommunityJson.me(share.call("GET", "/v1/me", signed = true))

    /** The number of likes it has now. */
    suspend fun like(id: String, map: Boolean, on: Boolean): Int =
        share.call(if (on) "POST" else "DELETE", "/v1/${if (map) "maps" else "channels"}/$id/like", if (on) JSONObject() else null, signed = true).optInt("likes")

    suspend fun count(id: String, added: Boolean) { share.call(if (added) "POST" else "DELETE", "/v1/channels/$id/add", if (added) JSONObject() else null, signed = true) }
    suspend fun report(id: String, reason: Int) { share.call("POST", "/v1/channels/$id/report", JSONObject().put("reason", reason), signed = true) }
    suspend fun stop(id: String) { share.call("DELETE", "/v1/channels/$id", signed = true) }

    /** Sends [def]. It keeps its place on the service when this account shared it before. */
    suspend fun send(def: CustomChannelDef, by: String): ChannelShare {
        val me = account ?: throw RoadShareException(401, null)
        val pack = ChannelPack.of(def).first ?: throw RoadShareException(0, null)
        val body = JSONObject().put("pack", pack.toJson()).put("by", by)
        val old = def.share?.takeIf { it.account == me }
        if (old != null) try {
            share.call("PUT", "/v1/channels/${old.id}", body, signed = true)
            return old.copy(sent = pack.content())
        } catch (e: RoadShareException) {
            if (e.code != 404) throw e
        }
        return ChannelShare(share.call("POST", "/v1/channels", body, signed = true).getString("id"), me, pack.content())
    }
}
