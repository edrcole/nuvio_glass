package com.nuvio.tv.kids

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.franchise.FranchiseRepository
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.sync.LiveTvCloudSync
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** The kids rules inside the saved setup (Setup Sync and Google Drive): {"2": rules, ...}, joined profile by profile. */
object KidsDrive {
    const val KEY = "kids_profiles"

    fun export(setup: JSONObject, ids: Collection<Int>) = put(setup, KidsProfiles.all.value.filter { (id, r) -> id != 1 && r.changed > 0 && (id in ids || !r.on) }.mapValues { it.value.encode() })

    /** [setup] with the newest rules of both. */
    fun join(setup: JSONObject, mine: JSONObject, saved: JSONObject): JSONObject {
        val a = read(mine)
        val b = read(saved)
        val all = (a.keys + b.keys).associateWith { id -> listOfNotNull(b[id], a[id]).maxByOrNull(::changed)!! }
        return when {
            all.isEmpty() -> setup
            // Nothing newer: the saved text itself, as the phone and the TV don't write it letter for letter the same.
            all == b -> JSONObject(setup.toString()).put(KEY, saved.optString(KEY))
            else -> JSONObject(setup.toString()).also { put(it, all) }
        }
    }

    fun import(
        context: Context, setup: JSONObject, ids: Collection<Int>,
        newer: (mine: KidsRules, theirs: KidsRules) -> Boolean = { mine, theirs -> theirs.changed > mine.changed }
    ): List<Int> = read(setup).filter { (id, text) -> id in ids && KidsProfiles.take(context, id, text, newer) }.keys.toList()

    fun ids(setup: JSONObject): Set<Int> = read(setup).keys

    private fun put(setup: JSONObject, rules: Map<Int, String>) {
        if (rules.isNotEmpty()) setup.put(KEY, JSONObject().apply { rules.toSortedMap().forEach { (id, r) -> put("$id", r) } }.toString())
    }

    private fun read(setup: JSONObject): Map<Int, String> = runCatching {
        val o = JSONObject(setup.optString(KEY))
        o.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to o.getString(k) } }.toMap()
    }.getOrDefault(emptyMap())

    private fun changed(text: String): Long = runCatching { JSONObject(text).optLong("changed", 1) }.getOrDefault(0)
}

/**
 * Keeps the kids rules the same on every device: they travel in the setup that Setup Sync saves in
 * our own service ([LiveTvCloudSync] asks here what to take and what to send) and in the Google Drive copy.
 */
@Singleton
class KidsSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profiles: ProfileManager,
    private val live: Lazy<LiveTvPreferences>,
    private val roads: Lazy<FranchiseRepository>,
    private val cloud: Lazy<LiveTvCloudSync>
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs by lazy { context.getSharedPreferences("kids_sync", Context.MODE_PRIVATE) }

    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch { KidsProfiles.changes.drop(1).debounce(1_500).collect { sync() } }
        KidsProfiles.load(context)
        KidsWatch.where = runCatching { Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL
        KidsWatch.cloud = { cloud.get().kidsTime(it) }
        KidsWatch.onNews = { scope.launch { runCatching { sync() } } }
        KidsWatch.start()
        // A profile without rules here may have got some on another device since the last look.
        scope.launch {
            profiles.activeProfileId.collect { id ->
                if (id != 1 && KidsProfiles.rules(id).changed == 0L) runCatching { cloud.get().syncKids(look = true, opened = true) }
            }
        }
        scope.launch {
            // Nothing is read for homes without time limits.
            KidsProfiles.all.first { all -> all.values.any { it.on && it.time.any } }
            live.get().settings.map { it.use24HourClock }.distinctUntilChanged().collect(KidsWatch::clock24)
        }
    }

    /** [look]: ask the service again; otherwise only what it said last is used (the profiles may have come later). */
    suspend fun sync(look: Boolean = true) = cloud.get().syncKids(look)

    /** Rules made while another account was signed in say nothing about this one. */
    private fun ours(user: String): Boolean = prefs.getString(OWNER, null).let { it == null || it == user }

    /** What to save for [user], given what is [saved] there: the newest of both, for each profile. */
    suspend fun outgoing(user: String, saved: String): String {
        KidsProfiles.load(context)
        val there = JSONObject().put(KidsDrive.KEY, saved)
        val mine = JSONObject()
        if (ours(user)) KidsDrive.export(mine, profiles.knownProfileIds())
        return KidsDrive.join(JSONObject(), mine, there).optString(KidsDrive.KEY)
    }

    /** Takes over what is newer in [saved]. */
    suspend fun take(user: String, saved: String) {
        KidsProfiles.load(context)
        val known = profiles.knownProfileIds()
        // The profiles aren't known yet: asked again when they are.
        if (known.isEmpty()) return
        val there = JSONObject().put(KidsDrive.KEY, saved)
        if (!ours(user)) {
            val has = KidsDrive.ids(there)
            known.filter { it != 1 && it !in has }.forEach { KidsProfiles.remove(context, it) }
            arrived(KidsDrive.import(context, there, known) { _, _ -> true })
        } else arrived(KidsDrive.import(context, there, known))
        prefs.edit().putString(OWNER, user).apply()
    }

    /** Rules that came from another device: the child needs the playlists and road maps they are about. */
    fun arrived(ids: List<Int>) = ids.forEach { id -> scope.launch { give(id) } }

    private suspend fun give(id: Int) {
        val rules = KidsProfiles.rules(id)
        val what = "${rules.from}|${(rules.live.sorted() + "|" + rules.roads.keys.sorted()).hashCode()}"
        // Once for each choice: the child's own favorites are left alone after that.
        if (!rules.on || rules.from == id || prefs.getString("given_$id", null) == what || rules.from !in profiles.knownProfileIds()) return
        try {
            if (rules.live.isNotEmpty()) live.get().copyProfileChoices(rules.from, id)
            if (rules.roads.isNotEmpty()) roads.get().giveRoads(rules.roads.keys, rules.from, id)
            prefs.edit().putString("given_$id", what).apply()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Not everything was given to kids profile $id: ${e.javaClass.simpleName}")
        }
    }

    private companion object {
        const val TAG = "KidsSync"
        const val OWNER = "owner"
    }
}
