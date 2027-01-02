package com.nuvio.tv.link

import com.nuvio.tv.domain.model.Video

/** A show's episodes in the order a remote shows them. Specials (season 0) come last. */
internal object EpisodeList {
    fun of(videos: List<Video>): List<Video> = videos
        .filter { it.episode != null && it.available != false && it.id.isNotBlank() }
        .distinctBy { (it.season ?: 0) to it.episode }
        .sortedWith(compareBy({ rank(it.season ?: 0) }, { it.episode }))

    fun seasons(all: List<Video>): List<Int> = all.map { it.season ?: 0 }.distinct()

    /** The one after the last that was watched, else the first. Specials don't count. */
    fun next(all: List<Video>, watched: (Pair<Int, Int>) -> Boolean): Video? {
        val main = all.filter { (it.season ?: 0) > 0 }.ifEmpty { all }
        val last = main.indexOfLast { watched((it.season ?: 0) to (it.episode ?: 0)) }
        return main.getOrNull(last + 1) ?: main.lastOrNull()
    }

    private fun rank(season: Int): Int = if (season == 0) Int.MAX_VALUE else season
}
