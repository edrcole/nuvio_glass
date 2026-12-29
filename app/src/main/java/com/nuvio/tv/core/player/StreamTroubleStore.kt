package com.nuvio.tv.core.player

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.tv.data.local.BadStreamLinks
import com.nuvio.tv.domain.model.Stream

/**
 * Links that let this TV down lately: ones that didn't start, and ones that kept buffering. Play best puts
 * them behind the others for a while. Nothing is hidden, and a link gets its place back once the time is up
 * (a link marked as not working by hand is [BadStreamLinks], which never expires).
 */
object StreamTroubleStore {
    private const val PREFS = "stream_trouble"
    private const val HOUR_MS = 60L * 60 * 1000
    /** A link that didn't start is often a service having a bad moment, so it is forgotten sooner. */
    internal const val FAILED_FOR_MS = 12 * HOUR_MS
    internal const val BUFFERED_FOR_MS = 14 * 24 * HOUR_MS
    private const val MAX_ENTRIES = 400
    private const val ADDON_PREFIX = "addon:"
    /** How much an add-on's older results still count each time a new one is noted. */
    private const val ADDON_MEMORY = 0.92
    private const val ADDON_MIN_RESULTS = 4.0
    private const val ADDON_FAIL_SHARE = 0.3
    private const val ADDON_MAX_POINTS = 10.0

    /** How an add-on's links did on this TV, older ones counting less. */
    internal data class AddonRecord(val played: Double = 0.0, val failed: Double = 0.0)

    private val addons = HashMap<String, AddonRecord>()

    /** Changes when a link or an add-on gets worse, so a ranking made before that is known to be out of date. */
    @Volatile var version: Int = 0
        private set

    internal data class Trouble(val failedAt: Long = 0L, val bufferedAt: Long = 0L)

    private var prefs: SharedPreferences? = null
    private val entries = HashMap<String, Trouble>()

    /** Call once at app start. */
    fun init(context: Context) = synchronized(entries) {
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = store
        entries.clear()
        addons.clear()
        store.all.forEach { (key, value) ->
            val parts = (value as? String)?.split(':') ?: return@forEach
            if (key.startsWith(ADDON_PREFIX)) {
                addons[key.removePrefix(ADDON_PREFIX)] =
                    AddonRecord(parts.getOrNull(0)?.toDoubleOrNull() ?: 0.0, parts.getOrNull(1)?.toDoubleOrNull() ?: 0.0)
                return@forEach
            }
            entries[key] = Trouble(parts.getOrNull(0)?.toLongOrNull() ?: 0L, parts.getOrNull(1)?.toLongOrNull() ?: 0L)
        }
    }

    fun failed(stream: Stream) {
        failed(BadStreamLinks.identityKeys(stream))
        addonResult(stream.addonName, played = false)
    }

    /** Whether this link didn't start lately. */
    fun failedLately(stream: Stream): Boolean = failedLately(BadStreamLinks.identityKeys(stream))

    fun failedLately(keys: Collection<String>): Boolean = synchronized(entries) {
        if (entries.isEmpty()) return false
        val now = System.currentTimeMillis()
        keys.any { key -> entries[key]?.let { it.failedAt > 0L && now - it.failedAt < FAILED_FOR_MS } == true }
    }

    /** Notes whether a link of this add-on started. */
    fun addonResult(addonName: String?, played: Boolean) = synchronized(entries) {
        if (addonName.isNullOrBlank()) return@synchronized
        val old = addons[addonName] ?: AddonRecord()
        val record = AddonRecord(
            played = old.played * ADDON_MEMORY + if (played) 1.0 else 0.0,
            failed = old.failed * ADDON_MEMORY + if (played) 0.0 else 1.0
        )
        addons[addonName] = record
        if (!played) version++
        prefs?.edit()?.putString(ADDON_PREFIX + addonName, "${record.played}:${record.failed}")?.apply()
    }

    /** Points to take off every link of an add-on whose links often don't start: a nudge, never a ban. */
    fun addonPenalty(addonName: String): Double = synchronized(entries) { addonPenaltyOf(addons[addonName]) }

    internal fun addonPenaltyOf(record: AddonRecord?): Double {
        val total = (record ?: return 0.0).played + record.failed
        if (total < ADDON_MIN_RESULTS) return 0.0
        val share = record.failed / total
        return if (share < ADDON_FAIL_SHARE) 0.0 else share * ADDON_MAX_POINTS
    }

    fun failed(keys: Collection<String>) = note(keys) { copy(failedAt = System.currentTimeMillis()) }

    fun buffered(keys: Collection<String>) = note(keys) { copy(bufferedAt = System.currentTimeMillis()) }

    /** Points to take off this link's score; 0 for a link without recent trouble. */
    fun penalty(stream: Stream): Double = synchronized(entries) {
        if (entries.isEmpty()) return 0.0
        val now = System.currentTimeMillis()
        BadStreamLinks.identityKeys(stream).maxOf { key -> penaltyOf(entries[key], now) }
    }

    internal fun penaltyOf(trouble: Trouble?, now: Long): Double {
        if (trouble == null) return 0.0
        var points = 0.0
        if (trouble.failedAt > 0L && now - trouble.failedAt < FAILED_FOR_MS) points += 70.0
        if (trouble.bufferedAt > 0L && now - trouble.bufferedAt < BUFFERED_FOR_MS) points += 40.0
        return points
    }

    private fun note(keys: Collection<String>, change: Trouble.() -> Trouble) = synchronized(entries) {
        val known = keys.filter { it.isNotBlank() }
        if (known.isEmpty()) return@synchronized
        known.forEach { key -> entries[key] = (entries[key] ?: Trouble()).change() }
        version++
        val now = System.currentTimeMillis()
        val dropped = entries.filterValues { penaltyOf(it, now) == 0.0 }.keys.toMutableSet()
        val left = entries.size - dropped.size
        if (left > MAX_ENTRIES) {
            dropped += entries.entries.filter { it.key !in dropped }
                .sortedBy { maxOf(it.value.failedAt, it.value.bufferedAt) }
                .take(left - MAX_ENTRIES).map { it.key }
        }
        entries.keys.removeAll(dropped)
        val edit = prefs?.edit() ?: return@synchronized
        dropped.forEach(edit::remove)
        known.forEach { key -> entries[key]?.let { edit.putString(key, "${it.failedAt}:${it.bufferedAt}") } }
        edit.apply()
    }

    internal fun clearForTest() = synchronized(entries) {
        entries.clear()
        addons.clear()
    }
}
