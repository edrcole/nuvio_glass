package com.nuvio.tv.discord

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.livetv.sync.LiveTvCloudSync
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * The choices inside the setup that Setup Sync saves: {"1": choices, ...}, the newest for each profile. The phone does the same.
 * Only the choices: every device has its own sign-in to Discord.
 */
@Singleton
class DiscordSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profiles: ProfileManager,
    private val cloud: Lazy<LiveTvCloudSync>
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs by lazy { context.getSharedPreferences("discord_sync", Context.MODE_PRIVATE) }
    private var soon: Job? = null

    /** A profile's choices came from another device. */
    @Volatile var onTaken: ((Int) -> Unit)? = null

    fun changed() {
        soon?.cancel()
        soon = scope.launch { delay(2_000); runCatching { cloud.get().syncKids(look = true, always = true) } }
    }

    private suspend fun mine(): Map<Int, DiscordChoices> = profiles.knownProfileIds().associateWith { DiscordStore(context, it).choices }

    /** Choices made while another account was signed in say nothing about this one. */
    private fun ours(user: String): Boolean = prefs.getString(OWNER, null).let { it == null || it == user }

    suspend fun outgoing(user: String, saved: String): String = if (ours(user)) join(saved, mine()) else saved

    suspend fun take(user: String, saved: String) {
        val all = mine()
        if (all.isEmpty()) return
        val here = if (ours(user)) all else all.mapValues { (id, c) -> c.copy(changed = 0).also { DiscordStore(context, id).choices = it } }
        newer(saved, here).forEach { (id, c) -> DiscordStore(context, id).choices = c; onTaken?.invoke(id) }
        prefs.edit().putString(OWNER, user).apply()
    }

    companion object {
        const val KEY = "discord_choices"
        private const val OWNER = "owner"

        internal fun decode(text: String): Map<Int, String> = runCatching {
            val o = JSONObject(text)
            o.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to o.getString(k) } }.toMap()
        }.getOrDefault(emptyMap())

        /** What to save, given what is [saved]: the saved text itself when nothing here is newer. */
        internal fun join(saved: String, mine: Map<Int, DiscordChoices>): String {
            val there = decode(saved)
            val newer = mine.filter { (id, c) -> c.same && c.changed > 0 && c.changed > (there[id]?.let { DiscordChoices.from(it).changed } ?: 0L) }
            if (newer.isEmpty()) return saved
            return JSONObject().apply { (there + newer.mapValues { it.value.toJson() }).toSortedMap().forEach { (id, t) -> put("$id", t) } }.toString()
        }

        internal fun newer(saved: String, mine: Map<Int, DiscordChoices>): Map<Int, DiscordChoices> = decode(saved).mapNotNull { (id, text) ->
            val here = mine[id]?.takeIf { it.same } ?: return@mapNotNull null
            DiscordChoices.from(text).takeIf { it.changed > here.changed }?.let { id to it.copy(same = true) }
        }.toMap()
    }
}
