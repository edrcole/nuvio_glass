package com.nuvio.tv.kids

import android.content.Context
import com.nuvio.tv.livetv.parental.RecoveryCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/** A OneTube channel a parent approved. */
data class KidsTubeChannel(val id: String, val name: String, val image: String? = null)

/** An approved road map. [titles] is what was in it when it was approved, so one added to it later isn't allowed by itself. */
data class KidsRoad(val name: String, val titles: Set<String>)

/** What a parent chose for one kids profile. Shared with the account's other devices ([KidsSync]). */
data class KidsRules(
    val on: Boolean = false,
    /** Sealed; never the PIN or the code itself. */
    val pin: String = "",
    val recovery: String = "",
    val ratings: Set<String> = KidsAges.KIDS,
    val hideUnrated: Boolean = true,
    /** Keys of the Live TV channels. */
    val live: Set<String> = emptySet(),
    val tube: List<KidsTubeChannel> = emptyList(),
    /** By road map id. */
    val roads: Map<String, KidsRoad> = emptyMap(),
    /** Titles allowed one by one: every id each is known by, and its name. */
    val titles: Map<String, Set<String>> = emptyMap(),
    /** The profile the channels and road maps were picked from. */
    val from: Int = 1,
    /** When it was last changed, on whichever device: the newest wins. 0: never. */
    val changed: Long = 0,
    /** How long and between which hours the child may watch. */
    val time: KidsTime = KidsTime()
) {
    fun allowsRating(rating: String?): Boolean = if (rating == null) !hideUnrated else rating in ratings

    /** Whether a title is allowed by name: on its own, or as part of a road map. */
    fun picked(ids: Collection<String>): Boolean =
        titles.values.any { t -> ids.any(t::contains) } || roads.values.any { r -> ids.any(r.titles::contains) }

    fun encode(): String = JSONObject().put("on", on).put("pin", pin).put("recovery", recovery)
        .put("ratings", JSONArray(ratings)).put("hideUnrated", hideUnrated).put("live", JSONArray(live))
        .put("tube", JSONArray(tube.map { JSONObject().put("id", it.id).put("name", it.name).put("image", it.image) }))
        .put("roads", JSONObject().apply { roads.forEach { (id, r) -> put(id, JSONObject().put("name", r.name).put("titles", JSONArray(r.titles))) } })
        .put("titles", JSONObject().apply { titles.forEach { (name, ids) -> put(name, JSONArray(ids)) } })
        .put("from", from).put("changed", changed)
        .put("time", time.run {
            JSONObject().put("limit", limit).put("week", week).put("weekend", weekend).put("hours", hours)
                .put("weekFrom", weekFrom).put("weekUntil", weekUntil).put("weekendFrom", weekendFrom).put("weekendUntil", weekendUntil)
        })
        .toString()

    companion object {
        fun decode(text: String): KidsRules {
            val o = JSONObject(text)
            fun set(a: JSONArray?): Set<String> = a?.let { (0 until it.length()).mapTo(LinkedHashSet()) { i -> it.getString(i) } }.orEmpty()
            fun <T> map(key: String, read: (JSONObject, String) -> T): Map<String, T> =
                o.optJSONObject(key)?.let { m -> m.keys().asSequence().associateWith { read(m, it) } }.orEmpty()
            return KidsRules(
                on = o.optBoolean("on"), pin = o.optString("pin"), recovery = o.optString("recovery"),
                ratings = set(o.optJSONArray("ratings")), hideUnrated = o.optBoolean("hideUnrated", true), live = set(o.optJSONArray("live")),
                tube = o.optJSONArray("tube")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty().map {
                    KidsTubeChannel(it.getString("id"), it.optString("name"), if (it.isNull("image")) null else it.optString("image"))
                },
                roads = map("roads") { m, k -> m.getJSONObject(k).let { KidsRoad(it.optString("name"), set(it.optJSONArray("titles"))) } },
                titles = map("titles") { m, k -> set(m.optJSONArray(k)) },
                from = o.optInt("from", 1),
                // Made before devices shared them: older than any change since.
                changed = o.optLong("changed", 1),
                time = o.optJSONObject("time")?.let { t ->
                    val d = KidsTime()
                    KidsTime(
                        t.optBoolean("limit"), t.optInt("week", d.week), t.optInt("weekend", d.weekend), t.optBoolean("hours"),
                        t.optInt("weekFrom", d.weekFrom), t.optInt("weekUntil", d.weekUntil), t.optInt("weekendFrom", d.weekendFrom), t.optInt("weekendUntil", d.weekendUntil)
                    ).sane()
                } ?: KidsTime()
            )
        }
    }
}

/** The ratings a parent picks from, and the three to start with. */
object KidsAges {
    val MOVIES = listOf("G", "PG", "PG-13", "R", "NC-17")
    val SHOWS = listOf("TV-Y", "TV-Y7", "TV-G", "TV-PG", "TV-14", "TV-MA")
    val LITTLE = setOf("G", "TV-Y", "TV-G")
    val KIDS = setOf("G", "PG", "TV-Y", "TV-Y7", "TV-G", "TV-PG")
    val TEENS = KIDS + setOf("PG-13", "TV-14")

    private val ORDER = listOf("TV-Y", "G", "TV-G", "TV-Y7", "PG", "TV-PG", "PG-13", "TV-14", "R", "TV-MA", "NC-17")

    /** The one for the oldest viewers. */
    fun highest(ratings: Collection<String>): String? = ratings.filter { it in ORDER }.maxByOrNull(ORDER::indexOf)
}

/** The kids profiles on this TV, and the rules of the one in use. Every page, list and player asks here. */
object KidsProfiles {
    private const val FILE = "kids_profiles"
    private const val TRIES = 5
    private const val WAIT_MS = 30_000L

    private val _all = MutableStateFlow<Map<Int, KidsRules>>(emptyMap())
    val all: StateFlow<Map<Int, KidsRules>> = _all.asStateFlow()

    private val _active = MutableStateFlow(KidsRules())
    /** The rules of the profile in use; off when it isn't a kids profile. */
    val active: StateFlow<KidsRules> = _active.asStateFlow()
    val now: KidsRules get() = _active.value
    val on: Boolean get() = _active.value.on

    private val _parentHere = MutableStateFlow(false)
    /** The PIN was entered to open Settings; ends when Settings is left. */
    val parentHere: StateFlow<Boolean> = _parentHere.asStateFlow()

    private val _once = MutableStateFlow<Set<String>>(emptySet())
    /** Titles allowed until the profile is left or the app closes. */
    val once: StateFlow<Set<String>> = _once.asStateFlow()

    @Volatile private var profile = 1
    /** The profile in use. */
    val id: Int get() = profile
    @Volatile private var loaded = false
    @Volatile internal var app: Context? = null
        private set

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        app = context.applicationContext
        _all.value = prefs(context).all.mapNotNull { (k, v) ->
            val id = k.toIntOrNull() ?: return@mapNotNull null
            // Rules that can't be read must never open everything up.
            id to runCatching { KidsRules.decode(v as String) }.getOrElse { KidsRules(on = true, ratings = emptySet()) }
        }.toMap()
    }

    @Synchronized
    fun setProfile(context: Context, id: Int) {
        load(context)
        if (id != profile) {
            _once.value = emptySet()
            _parentHere.value = false
        }
        profile = id
        _active.value = _all.value[id] ?: KidsRules()
        KidsWatch.look()
    }

    fun rules(id: Int): KidsRules = _all.value[id] ?: KidsRules()

    private val _changes = MutableStateFlow(0)
    /** Counts the changes made on this TV, for the sync. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    @Synchronized
    private fun save(context: Context, id: Int, next: KidsRules) {
        prefs(context).edit().putString("$id", next.encode()).commit()
        _all.value = _all.value + (id to next)
        if (id == profile) {
            _active.value = next
            KidsWatch.look()
        }
    }

    @Synchronized
    fun change(context: Context, id: Int, how: (KidsRules) -> KidsRules) {
        load(context)
        if (id == 1) return
        val before = rules(id)
        val next = how(before)
        if (next == before) return
        // Past the last change even when that came from a device whose clock runs ahead.
        save(context, id, next.copy(changed = maxOf(System.currentTimeMillis(), before.changed + 1)))
        _changes.value++
    }

    /** Takes over what another device has for kids profile [id], if that is [newer]. Text that can't be read changes nothing. */
    @Synchronized
    fun take(context: Context, id: Int, text: String, newer: (mine: KidsRules, theirs: KidsRules) -> Boolean = { mine, theirs -> theirs.changed > mine.changed }): Boolean {
        load(context)
        val theirs = runCatching { KidsRules.decode(text) }.getOrNull() ?: return false
        val mine = rules(id)
        // One that is on without a PIN could be left by anyone.
        if (id == 1 || theirs.on && theirs.pin.isEmpty() || theirs == mine || !newer(mine, theirs)) return false
        save(context, id, theirs)
        return true
    }

    /** The profile was deleted here: whoever gets its number next must not inherit its rules from another device. */
    @Synchronized
    fun deleted(context: Context, id: Int, had: KidsRules) {
        if (id == 1 || had.changed == 0L) return
        save(context, id, KidsRules(changed = maxOf(System.currentTimeMillis(), had.changed + 1)))
        _changes.value++
    }

    @Synchronized
    fun remove(context: Context, id: Int) {
        load(context)
        prefs(context).edit().remove("$id").commit()
        _all.value = _all.value - id
        if (id == profile) {
            _active.value = KidsRules()
            KidsWatch.look()
        }
    }

    fun parent(here: Boolean) { _parentHere.value = here }

    fun allowOnce(ids: Collection<String>) { _once.value = _once.value + ids }

    /** Allowed by a parent, whatever its rating. */
    fun picked(ids: Collection<String>): Boolean = ids.any(_once.value::contains) || now.picked(ids)

    fun playsChannel(key: String): Boolean = now.let { !it.on || it.live.contains(key) }

    fun tubeChannel(id: String?): Boolean = now.let { r -> !r.on || (id != null && r.tube.any { it.id == id }) }

    // ------------------------------------------------------------------ PIN

    private val random = SecureRandom()
    private val wrong = HashMap<Int, Pair<Int, Long>>()

    fun seal(pin: String): String {
        val salt = ByteArray(8).also(random::nextBytes).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
        return "$salt:${digest(salt, pin)}"
    }

    private fun digest(salt: String, pin: String): String =
        MessageDigest.getInstance("SHA-256").digest("$salt$pin".toByteArray()).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }

    fun matches(pin: String, sealed: String): Boolean {
        val salt = sealed.substringBefore(':', "")
        return salt.isNotEmpty() && MessageDigest.isEqual(digest(salt, pin).toByteArray(), sealed.substringAfter(':').toByteArray())
    }

    /** Seconds to wait after too many wrong PINs; 0 when one can be entered. */
    @Synchronized
    fun waitSeconds(id: Int, nowMs: Long = System.currentTimeMillis()): Int {
        val (n, at) = wrong[id] ?: return 0
        val left = if (n >= TRIES) at + WAIT_MS - nowMs else 0
        return if (left <= 0) 0 else ((left + 999) / 1000).toInt().coerceAtMost((WAIT_MS / 1000).toInt())
    }

    /** Whether [entered] is the PIN of kids profile [id], or its recovery code. */
    @Synchronized
    fun check(id: Int, entered: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (waitSeconds(id, nowMs) > 0) return false
        val r = rules(id)
        if (matches(entered, r.pin) || RecoveryCode.matches(entered, r.recovery)) {
            wrong.remove(id)
            return true
        }
        val before = wrong[id]?.takeIf { it.first < TRIES }?.first ?: 0
        wrong[id] = before + 1 to nowMs
        return false
    }
}
