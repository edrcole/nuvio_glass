package com.nuvio.tv.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CustomLibraryCollection(
    val id: String,
    val name: String,
    val itemKeys: Set<String> = emptySet()
)

object LibraryCollectionsStore {
    private const val PREFS_NAME = "nuvio_glass_library_collections"
    private const val KEY_PREFIX = "collections_profile_"

    private val _collections = MutableStateFlow<List<CustomLibraryCollection>>(emptyList())
    val collections: StateFlow<List<CustomLibraryCollection>> = _collections.asStateFlow()

    @Volatile
    private var loadedProfileId: Int = -1

    fun itemKey(type: String, id: String): String = "${type.lowercase()}:$id"

    fun ensureLoaded(context: Context, profileId: Int) {
        if (loadedProfileId == profileId) return
        loadedProfileId = profileId
        _collections.value = readFromPrefs(context.applicationContext, profileId)
    }

    fun reload(context: Context, profileId: Int) {
        loadedProfileId = profileId
        _collections.value = readFromPrefs(context.applicationContext, profileId)
    }

    fun createCollection(context: Context, profileId: Int, rawName: String, initialItemKey: String? = null): CustomLibraryCollection? {
        val name = rawName.trim()
        if (name.isEmpty()) return null
        ensureLoaded(context, profileId)
        val existing = _collections.value.firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (existing != null) {
            if (initialItemKey != null && initialItemKey !in existing.itemKeys) {
                toggleItem(context, profileId, existing.id, initialItemKey)
            }
            return existing
        }
        val created = CustomLibraryCollection(
            id = UUID.randomUUID().toString(),
            name = name,
            itemKeys = if (initialItemKey != null) setOf(initialItemKey) else emptySet()
        )
        val updated = _collections.value + created
        save(context.applicationContext, profileId, updated)
        return created
    }

    fun toggleItem(context: Context, profileId: Int, collectionId: String, itemKey: String): Boolean {
        ensureLoaded(context, profileId)
        var added = false
        val updated = _collections.value.map { col ->
            if (col.id != collectionId) {
                col
            } else {
                val nextKeys = if (itemKey in col.itemKeys) {
                    added = false
                    col.itemKeys - itemKey
                } else {
                    added = true
                    col.itemKeys + itemKey
                }
                col.copy(itemKeys = nextKeys)
            }
        }
        save(context.applicationContext, profileId, updated)
        return added
    }

    fun deleteCollection(context: Context, profileId: Int, collectionId: String) {
        ensureLoaded(context, profileId)
        val updated = _collections.value.filterNot { it.id == collectionId }
        save(context.applicationContext, profileId, updated)
    }

    private fun save(appContext: Context, profileId: Int, list: List<CustomLibraryCollection>) {
        _collections.value = list
        val arr = JSONArray()
        list.forEach { col ->
            val obj = JSONObject()
            obj.put("id", col.id)
            obj.put("name", col.name)
            val items = JSONArray()
            col.itemKeys.forEach { items.put(it) }
            obj.put("items", items)
            arr.put(obj)
        }
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("$KEY_PREFIX$profileId", arr.toString())
            .apply()
    }

    private fun readFromPrefs(appContext: Context, profileId: Int): List<CustomLibraryCollection> {
        val raw = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("$KEY_PREFIX$profileId", null)
            ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val itemsArr = obj.optJSONArray("items")
                    val keys = buildSet {
                        if (itemsArr != null) {
                            for (j in 0 until itemsArr.length()) {
                                val k = itemsArr.optString(j)
                                if (k.isNotBlank()) add(k)
                            }
                        }
                    }
                    add(CustomLibraryCollection(id = id, name = name, itemKeys = keys))
                }
            }
        }.getOrDefault(emptyList())
    }
}
