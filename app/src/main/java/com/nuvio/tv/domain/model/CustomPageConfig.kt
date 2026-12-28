package com.nuvio.tv.domain.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

const val MAX_CUSTOM_PAGES = 2

enum class CustomPageCategory(val label: String) {
    ALL("Tutto"),
    MOVIE("Film"),
    SERIES("Serie TV");

    companion object {
        fun fromName(value: String?): CustomPageCategory =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: ALL
    }
}

enum class CustomPageSubMode(val label: String) {
    ALL("Tutto"),
    ONLY("Solo animazione"),
    EXCLUDE("Escludi animazione");

    companion object {
        fun fromName(value: String?): CustomPageSubMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: ALL
    }
}

@Immutable
data class CustomPageConfig(
    val id: String,
    val name: String,
    val description: String = "",
    val iconKey: String = "movie",
    val category: CustomPageCategory = CustomPageCategory.ALL,
    val subMode: CustomPageSubMode = CustomPageSubMode.ALL,
    val animeSelected: Boolean = false,
    val cartoonsSelected: Boolean = false,
    val enabled: Boolean = true,
    val catalogOrderKeys: List<String> = emptyList(),
    val disabledCatalogKeys: Set<String> = emptySet(),
    val enabledCatalogKeys: Set<String> = emptySet(),
    val unlinkedFromHome: Boolean = false,
    val pinnedCatalogKeys: List<String> = emptyList()
) {
    val route: String get() = customPageRoute(id)

    fun filterSummary(): String {
        val catLabel = category.label
        return if (subMode != CustomPageSubMode.ALL) {
            "$catLabel · ${subMode.label}"
        } else {
            catLabel
        }
    }
}

fun customPageRoute(id: String): String = when (id) {
    "custom_page_1", "custom_page_2" -> id
    else -> "custom_page_$id"
}

fun nextAvailableCustomPageId(existing: List<CustomPageConfig>): String? {
    val used = existing.map { it.id }.toSet()
    if ("custom_page_1" !in used) return "custom_page_1"
    if ("custom_page_2" !in used) return "custom_page_2"
    return null
}

fun encodeCustomPages(pages: List<CustomPageConfig>): String {
    val array = JSONArray()
    pages.take(MAX_CUSTOM_PAGES).forEach { page ->
        array.put(
            JSONObject().apply {
                put("id", page.id)
                put("name", page.name)
                put("description", page.description)
                put("iconKey", page.iconKey)
                put("category", page.category.name)
                put("subMode", page.subMode.name)
                put("animeSelected", page.animeSelected)
                put("cartoonsSelected", page.cartoonsSelected)
                put("enabled", page.enabled)
                put("catalogOrderKeys", JSONArray(page.catalogOrderKeys))
                put("disabledCatalogKeys", JSONArray(page.disabledCatalogKeys.toList()))
                put("enabledCatalogKeys", JSONArray(page.enabledCatalogKeys.toList()))
                put("unlinkedFromHome", page.unlinkedFromHome)
                put("pinnedCatalogKeys", JSONArray(page.pinnedCatalogKeys))
            }
        )
    }
    return array.toString()
}

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return buildList(length()) {
        for (i in 0 until length()) {
            optString(i).takeIf { it.isNotBlank() }?.let(::add)
        }
    }
}

fun decodeCustomPages(raw: String?): List<CustomPageConfig> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val array = JSONArray(raw)
        buildList {
            for (i in 0 until array.length().coerceAtMost(MAX_CUSTOM_PAGES)) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: "custom_page_${i + 1}"
                val name = obj.optString("name").trim().takeIf { it.isNotEmpty() } ?: continue
                add(
                    CustomPageConfig(
                        id = id,
                        name = name,
                        description = obj.optString("description", "").trim(),
                        iconKey = obj.optString("iconKey", "movie").ifBlank { "movie" },
                        category = CustomPageCategory.fromName(obj.optString("category")),
                        subMode = CustomPageSubMode.fromName(obj.optString("subMode")),
                        animeSelected = obj.optBoolean("animeSelected", false),
                        cartoonsSelected = obj.optBoolean("cartoonsSelected", false),
                        enabled = obj.optBoolean("enabled", true),
                        catalogOrderKeys = obj.optJSONArray("catalogOrderKeys").toStringList(),
                        disabledCatalogKeys = obj.optJSONArray("disabledCatalogKeys").toStringList().toSet(),
                        enabledCatalogKeys = obj.optJSONArray("enabledCatalogKeys").toStringList().toSet(),
                        unlinkedFromHome = obj.optBoolean("unlinkedFromHome", false),
                        pinnedCatalogKeys = obj.optJSONArray("pinnedCatalogKeys").toStringList()
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}
