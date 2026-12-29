package com.nuvio.tv.livetv.player

import com.nuvio.tv.data.repository.SkipInterval
import com.nuvio.tv.livetv.data.SeriesEpisode
import com.nuvio.tv.ui.screens.player.findActiveSkipInterval
import com.nuvio.tv.ui.screens.player.followingPostCreditsScene

/** A movie on a 24/7 channel is in its credits: where skipping them goes. */
data class CreditsOffer(
    val channelKey: String,
    /** The scene after the credits, or null when skipping moves on to the next title. */
    val sceneStartMs: Long?
)

internal object MovieCredits {
    fun isMovie(episode: SeriesEpisode): Boolean =
        episode.parentType.equals("movie", ignoreCase = true) ||
            (episode.parentType.isBlank() && episode.season == null && episode.episode == null)

    /** What to offer at [positionMs], by the same rules as the main player. Null outside the credits. */
    fun offer(channelKey: String, intervals: List<SkipInterval>, positionMs: Long, durationMs: Long): CreditsOffer? {
        val credits = findActiveSkipInterval(intervals.filter { it.type == "movie-credits" }, positionMs) ?: return null
        val scene = credits.followingPostCreditsScene(intervals, durationMs)
        return CreditsOffer(channelKey, scene?.let { (it.startTime * 1000.0).toLong() })
    }
}
