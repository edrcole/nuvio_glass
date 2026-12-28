package com.nuvio.tv.core.backup

import android.content.SharedPreferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import org.json.JSONArray
import org.json.JSONObject

/** What a backup file holds, read before anything on this TV changes. */
data class BackupPreview(
    val savedAtMs: Long,
    val device: String,
    val profiles: List<String>,
    /** An older file with the Live TV setup only (Google Drive's, or another version's). */
    val liveTvOnly: Boolean
)

/** The backup file's layout: one JSON object, readable by later versions of the app. */
internal object SetupBackupFormat {
    const val APP = "nuvio-tv-setup"
    const val VERSION = 1

    enum class Kind { FULL, LIVE_TV, TOO_NEW, NOT_A_BACKUP }

    fun parse(text: String): JSONObject? =
        runCatching { JSONObject(text.trim().removePrefix("\uFEFF")) }.getOrNull()

    /** The Live TV setup in any kind of backup: this file's, Google Drive's, or a bare one. */
    fun liveTvOf(root: JSONObject): JSONObject = root.optJSONObject("liveTv") ?: root.optJSONObject("data") ?: root

    fun kindOf(root: JSONObject, hasSources: (JSONObject) -> Boolean): Kind = when {
        root.optString("app") == APP ->
            if (root.optInt("format") > VERSION) Kind.TOO_NEW
            else if (root.optJSONArray("profiles") == null) Kind.NOT_A_BACKUP
            else Kind.FULL
        hasSources(liveTvOf(root)) -> Kind.LIVE_TV
        else -> Kind.NOT_A_BACKUP
    }

    fun preview(root: JSONObject, kind: Kind) = BackupPreview(
        savedAtMs = root.optLong("savedAt"),
        device = root.optString("device"),
        profiles = root.optJSONArray("profiles").objects().map { it.optString("name") }.filter { it.isNotBlank() },
        liveTvOnly = kind == Kind.LIVE_TV
    )

    // ---------- stored settings, with their type ----------

    fun encode(value: Any?): JSONObject? = when (value) {
        is Boolean -> entry("b", value)
        is Int -> entry("i", value)
        is Long -> entry("l", value)
        is Float -> entry("f", value.toDouble())
        is Double -> entry("d", value)
        is String -> entry("str", value)
        is Set<*> -> entry("s", JSONArray(value.map { it.toString() }))
        else -> null
    }

    private fun entry(type: String, value: Any) = JSONObject().put("t", type).put("v", value)

    fun encodeAll(values: Map<String, Any?>): JSONObject = JSONObject().also { out ->
        values.forEach { (name, value) -> encode(value)?.let { out.put(name, it) } }
    }

    fun encode(prefs: Preferences, keep: (String) -> Boolean = { true }): JSONObject =
        encodeAll(prefs.asMap().mapKeys { it.key.name }.filterKeys(keep))

    fun decode(from: JSONObject, into: MutablePreferences, keep: (String) -> Boolean = { true }) = each(from, keep) { name, value ->
        // A key stored earlier with another type would clash when read.
        into.asMap().keys.firstOrNull { it.name == name }?.let {
            @Suppress("UNCHECKED_CAST")
            into.remove(it as Preferences.Key<Any>)
        }
        when (value) {
            is Boolean -> into[booleanPreferencesKey(name)] = value
            is Int -> into[intPreferencesKey(name)] = value
            is Long -> into[longPreferencesKey(name)] = value
            is Float -> into[floatPreferencesKey(name)] = value
            is Double -> into[doublePreferencesKey(name)] = value
            is String -> into[stringPreferencesKey(name)] = value
            is Set<*> -> into[stringSetPreferencesKey(name)] = value.mapTo(HashSet()) { it.toString() }
        }
    }

    fun decode(from: JSONObject, into: SharedPreferences.Editor) = each(from, { true }) { name, value ->
        when (value) {
            is Boolean -> into.putBoolean(name, value)
            is Int -> into.putInt(name, value)
            is Long -> into.putLong(name, value)
            is Float -> into.putFloat(name, value)
            is String -> into.putString(name, value)
            is Set<*> -> into.putStringSet(name, value.mapTo(HashSet()) { it.toString() })
        }
    }

    private fun each(from: JSONObject, keep: (String) -> Boolean, put: (String, Any) -> Unit) {
        from.keys().asSequence().toList().filter(keep).forEach { name ->
            val e = from.optJSONObject(name) ?: return@forEach
            if (e.isNull("v")) return@forEach
            val value: Any = when (e.optString("t")) {
                "b" -> e.optBoolean("v")
                "i" -> e.optInt("v")
                "l" -> e.optLong("v")
                "f" -> e.optDouble("v").toFloat()
                "d" -> e.optDouble("v")
                "str" -> e.optString("v")
                "s" -> e.optJSONArray("v")?.let { a -> (0 until a.length()).mapTo(HashSet()) { a.optString(it) } } ?: return@forEach
                else -> return@forEach
            }
            put(name, value)
        }
    }
}

internal fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

internal fun JSONObject.textOrNull(name: String): String? = if (isNull(name)) null else optString(name).ifBlank { null }
