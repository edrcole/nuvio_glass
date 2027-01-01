package com.nuvio.tv.link

import android.content.Context
import com.nuvio.one.link.KnownRemote
import org.json.JSONArray
import org.json.JSONObject

/** Kept in a file of its own that nothing else reads: no sync, no backup, no report. */
internal class WatchRemoteStore(context: Context) : KnownRemotes {
    private val prefs = context.getSharedPreferences("watch_remote", Context.MODE_PRIVATE)

    var on: Boolean
        get() = prefs.getBoolean("on", false)
        set(value) = prefs.edit().putBoolean("on", value).apply()

    override val tvId: String
        @Synchronized get() = prefs.getString("id", null)
            ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("id", it).apply() }

    @Synchronized
    override fun all(): List<KnownRemote> = runCatching {
        val list = JSONArray(prefs.getString("known", "[]"))
        (0 until list.length()).map { list.getJSONObject(it) }
            .map { KnownRemote(it.getString("id"), it.getString("name"), it.optString("kind"), it.getString("key")) }
    }.getOrDefault(emptyList())

    override fun save(remote: KnownRemote) = write(all().filter { it.id != remote.id } + remote)
    override fun remove(id: String) {
        write(all().filter { it.id != id })
        prefs.edit().remove("used_$id").apply()
    }

    /** When it was last connected, 0 when that isn't known. */
    fun lastUsed(id: String): Long = prefs.getLong("used_$id", 0L)
    fun used(id: String) = prefs.edit().putLong("used_$id", System.currentTimeMillis()).apply()

    @Synchronized
    private fun write(list: List<KnownRemote>) {
        val out = JSONArray()
        list.forEach { out.put(JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind).put("key", it.key)) }
        prefs.edit().putString("known", out.toString()).apply()
    }
}
