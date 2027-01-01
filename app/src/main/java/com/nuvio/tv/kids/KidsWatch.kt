package com.nuvio.tv.kids

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Calendar
import java.util.Locale

/** What a child is watching on one of the other devices. */
data class KidsOn(val title: String, val where: String)

/**
 * Counts what the kids profile in use plays, and says when its time is up. What the account's devices counted, and
 * the time a parent added, go through our own sync service; without it this device counts by itself.
 */
object KidsWatch {
    private const val ME = "device"
    private const val SAVE_MS = 15_000L
    private const val PLAYING_MS = 60_000L
    private const val IDLE_MS = 300_000L
    /** A device that hasn't reported for this long isn't playing any more. */
    private const val FRESH_MS = 150_000L

    private val lock = Any()
    private val store by lazy { KidsProfiles.app?.getSharedPreferences("kids_time", Context.MODE_PRIVATE) }
    private val random = SecureRandom()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    internal var clock: () -> KidsMoment = {
        val c = Calendar.getInstance()
        KidsMoment(
            c.timeInMillis, String.format(Locale.ROOT, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)),
            c.get(Calendar.HOUR_OF_DAY) * 3600 + c.get(Calendar.MINUTE) * 60 + c.get(Calendar.SECOND), (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
        )
    }

    /** What the app's own players play now, or null. Asked on the main thread. */
    @Volatile var plays: (() -> String?)? = null

    /** The name of this TV. */
    @Volatile var where: String = "TV"

    private val _use24h = MutableStateFlow(false)
    val use24h: StateFlow<Boolean> = _use24h.asStateFlow()
    fun clock24(on: Boolean) { _use24h.value = on }

    /** Sends one request to the sync service. Null: it couldn't be reached, or Setup Sync is off. */
    @Volatile var cloud: (suspend (body: String) -> String?)? = null

    /** The saved setup changed on another device: the limits may have. */
    @Volatile var onNews: (() -> Unit)? = null

    private val _moment = MutableStateFlow(clock())
    val moment: StateFlow<KidsMoment> = _moment.asStateFlow()

    private val _days = MutableStateFlow<Map<Int, KidsDay>>(emptyMap())
    val days: StateFlow<Map<Int, KidsDay>> = _days.asStateFlow()

    private val _elsewhere = MutableStateFlow<Map<Int, KidsOn>>(emptyMap())
    /** By profile. */
    val elsewhere: StateFlow<Map<Int, KidsOn>> = _elsewhere.asStateFlow()

    private val _shared = MutableStateFlow(true)
    /** Whether the last exchange with the other devices worked. */
    val shared: StateFlow<Boolean> = _shared.asStateFlow()

    private val _over = MutableStateFlow(false)
    /** The profile in use may not watch any more right now. */
    val over: StateFlow<Boolean> = _over.asStateFlow()

    /** Over, and no parent is in the settings: nothing may play. */
    val halted: Boolean get() = _over.value && !KidsProfiles.parentHere.value
    val halts: Flow<Boolean> get() = combine(_over, KidsProfiles.parentHere) { over, parent -> over && !parent }.distinctUntilChanged()

    private val _note = MutableStateFlow<Int?>(null)
    /** The child is told that this many minutes are left. */
    val note: StateFlow<Int?> = _note.asStateFlow()

    /** Whether something was stopped when the time was up. */
    @Volatile var stopped = false
        private set

    /** The players that are playing now, and what. */
    private val playing = LinkedHashMap<Any, String>()
    private var warned = false
    private var partMs = 0L
    private var sinceSave = 0L
    private var sinceSent = IDLE_MS
    private var overFor = 0L
    /** The saved setup changed when this does; the limits are in there. */
    private var setup: Int? = null

    private fun name(bytes: Int) = ByteArray(bytes).also(random::nextBytes).joinToString("") { "%02x".format(Locale.ROOT, it) }

    val device: String by lazy { store?.getString(ME, null) ?: name(12).also { store?.edit()?.putString(ME, it)?.apply() } }

    @Volatile private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            var last = System.nanoTime()
            while (true) {
                delay(1_000)
                val now = System.nanoTime()
                val passed = (now - last) / 1_000_000
                last = now
                if (!KidsProfiles.on) continue
                val title = plays?.let { ask -> withContext(Dispatchers.Main) { runCatching(ask).getOrNull() } }
                playing(this@KidsWatch, title)
                // Longer than that: the TV slept.
                if (step(passed.coerceAtMost(5_000))) {
                    val id = KidsProfiles.id
                    launch { exchange(id) }
                }
            }
        }
    }

    /** A player says what it plays; null when it doesn't. */
    fun playing(player: Any, title: String?) = synchronized(lock) {
        val before = playing.isNotEmpty()
        if (title == null) playing.remove(player) else playing[player] = title
        // The parent's page shows it: not a minute later.
        if (before != playing.isNotEmpty()) sinceSent = maxOf(sinceSent, PLAYING_MS - 5_000)
    }

    fun day(profile: Int): KidsDay = synchronized(lock) { today(profile) }

    fun left(profile: Int): Int = KidsClock.left(KidsProfiles.rules(profile).time, day(profile), _moment.value)

    private fun today(profile: Int): KidsDay {
        val kept = _days.value[profile] ?: store?.getString("$profile", null)?.let { runCatching { decode(it) }.getOrNull() } ?: KidsDay()
        val day = kept.at(_moment.value)
        if (_days.value[profile] != day) _days.value += profile to day
        return day
    }

    private fun keep(profile: Int, day: KidsDay, write: Boolean) {
        _days.value += profile to day
        if (write) store?.edit()?.putString("$profile", encode(day).toString())?.apply()
    }

    /** Looks again whether the profile in use may watch: its rules, its time or the profile changed. */
    fun look() = synchronized(lock) {
        _moment.value = clock()
        judge()
    }

    private fun judge() {
        val rules = KidsProfiles.now
        val left = if (rules.on && rules.time.any) KidsClock.left(rules.time, today(KidsProfiles.id), _moment.value) else KidsClock.NO_LIMIT
        if (left == 0 && !_over.value) stopped = playing.isNotEmpty()
        if (left > 0) overFor = 0
        _over.value = left == 0
        if (left > KidsClock.WARN || left == 0) {
            warned = false
            _note.value = null
        } else if (playing.isNotEmpty() && !warned) {
            warned = true
            _note.value = KidsClock.shown(left)
        }
    }

    fun noted() { _note.value = null }

    /** [passed] ms went by in the kids profile in use. True: it is time to talk to the sync service. */
    internal fun step(passed: Long): Boolean = synchronized(lock) {
        _moment.value = clock()
        val id = KidsProfiles.id
        val count = playing.isNotEmpty() && !_over.value
        if (count) {
            partMs += passed
            val whole = (partMs / 1000).toInt()
            partMs %= 1000
            sinceSave += passed
            if (whole > 0) {
                val day = today(id)
                val save = sinceSave >= SAVE_MS
                if (save) sinceSave = 0
                keep(id, day.copy(used = day.used + (device to (day.used[device] ?: 0) + whole)), save)
            }
        }
        judge()
        sinceSent += passed
        if (_over.value) overFor += passed
        // A parent may be adding time right now; later on that is less likely.
        val wait = when {
            count -> PLAYING_MS
            _over.value -> if (overFor < 600_000) 15_000L else if (overFor < 3_600_000) PLAYING_MS else IDLE_MS
            else -> IDLE_MS
        }
        (sinceSent >= wait).also { if (it) sinceSent = 0 }
    }

    /** A parent gives kids profile [profile] more time today: minutes, or [KidsTime.REST]. The PIN was asked for before this. */
    fun add(profile: Int, minutes: Int) {
        look()
        synchronized(lock) {
            val day = today(profile)
            val id = name(8)
            val more = KidsClock.add(id, minutes, KidsProfiles.rules(profile).time, day, _moment.value)
            keep(profile, day.copy(added = day.added + (id to more)), true)
            warned = false
            judge()
        }
        scope.launch { exchange(profile) }
    }

    // ------------------------------------------------------------------ the other devices

    /** Sends what this device knows about [profile]'s day and takes over what the others sent. */
    suspend fun exchange(profile: Int) {
        look()
        val day = day(profile).day
        val reply = try {
            cloud?.invoke(request(profile))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        _shared.value = reply != null && runCatching { take(profile, reply, day) }.isSuccess
    }

    internal fun request(profile: Int): String = synchronized(lock) {
        val day = today(profile)
        // A device that played nothing has nothing to count.
        val mine = day.used[device]
        JSONObject().put("profile", profile).put("day", day.day).put("added", encode(day).getJSONArray("added")).apply {
            if (mine != null || playing.isNotEmpty()) {
                put("device", device)
                put("seconds", mine ?: 0)
                if (profile == KidsProfiles.id && !_over.value) playing.values.lastOrNull()?.let { put("playing", JSONObject().put("title", it).put("where", where)) }
            }
        }.toString()
    }

    internal fun take(profile: Int, reply: String, asked: String = day(profile).day) {
        val o = JSONObject(reply)
        val devices = o.optJSONArray("devices").items()
        val revision = if (o.has("setup")) o.optInt("setup") else null
        val news = synchronized(lock) {
            val day = today(profile)
            val theirs = KidsDay(asked, devices.associate { it.optString("id") to it.optInt("seconds") }, added(o.optJSONArray("added")))
            val next = day.join(theirs)
            if (next != day) keep(profile, next, true)
            val on = devices.firstOrNull { it.optString("id") != device && it.optJSONObject("playing") != null && it.optLong("age") < FRESH_MS }?.optJSONObject("playing")
            _elsewhere.value = if (on == null) _elsewhere.value - profile else _elsewhere.value + (profile to KidsOn(on.optString("title"), on.optString("where")))
            judge()
            (revision != null && setup != null && setup != revision).also { if (revision != null) setup = revision }
        }
        if (news) onNews?.invoke()
    }

    private fun JSONArray?.items(): List<JSONObject> = this?.let { a -> (0 until a.length()).map(a::getJSONObject) }.orEmpty()

    private fun added(list: JSONArray?): Map<String, KidsAdded> =
        list.items().map { KidsAdded(it.getString("id"), it.optInt("extra"), it.optLong("open"), it.optBoolean("free")) }.associateBy { it.id }

    internal fun encode(day: KidsDay): JSONObject = JSONObject().put("day", day.day).put("used", JSONObject(day.used))
        .put("added", JSONArray(day.added.values.map { JSONObject().put("id", it.id).put("extra", it.extra).put("open", it.open).put("free", it.free) }))

    internal fun decode(text: String): KidsDay = JSONObject(text).let { o ->
        val used = o.optJSONObject("used") ?: JSONObject()
        KidsDay(o.optString("day"), used.keys().asSequence().associateWith { used.optInt(it) }, added(o.optJSONArray("added")))
    }

    internal fun forgetForTests() = synchronized(lock) {
        (1..20).forEach { store?.edit()?.remove("$it")?.apply() }
        playing.clear()
        warned = false
        partMs = 0
        sinceSave = 0
        sinceSent = IDLE_MS
        overFor = 0
        setup = null
        cloud = null
        plays = null
        onNews = null
        _days.value = emptyMap()
        _elsewhere.value = emptyMap()
        _shared.value = true
        _over.value = false
        _note.value = null
    }
}
