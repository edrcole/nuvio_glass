package com.nuvio.tv.link

import android.content.Intent
import com.nuvio.tv.domain.model.Meta
import org.json.JSONObject

/**
 * A movie or episode somebody picked on the phone's own pages, to play here. Only what it is comes with it, never
 * an address: the TV finds its own pictures and sources.
 */
internal data class SentTitle(
    val id: String, val type: String, val video: String, val name: String,
    val season: Int? = null, val episode: Int? = null, val episodeName: String = ""
) {
    /** [meta] is what this TV's own add-ons know about it. */
    fun intent(meta: Meta?): Intent = Intent().apply {
        putExtra("contentId", id)
        putExtra("contentType", type)
        putExtra("videoId", video)
        putExtra("name", name)
        putExtra("poster", meta?.poster)
        putExtra("backdrop", meta?.backdropUrl)
        putExtra("logo", meta?.logo)
        season?.let { putExtra("season", it) }
        episode?.let { putExtra("episode", it) }
        episodeName.takeIf { it.isNotEmpty() }?.let { putExtra("episodeTitle", it) }
    }

    companion object {
        private const val LONGEST = 300

        /** Null for anything that isn't a title. */
        fun read(m: JSONObject): SentTitle? {
            fun words(key: String): String? = m.optString(key).trim().takeIf { it.isNotEmpty() && it.length <= LONGEST && "://" !in it }
            fun number(key: String): Int? = m.optInt(key, -1).takeIf { it >= 0 }
            return SentTitle(
                words("id") ?: return null, words("type") ?: return null, words("video") ?: return null, words("name") ?: return null,
                number("season"), number("episode"), words("episodeName").orEmpty()
            )
        }
    }
}
