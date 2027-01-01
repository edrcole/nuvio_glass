package com.nuvio.tv.myfiles

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.player.StreamSidecarSubtitles

/** What a page knows about the title it plays, for the player's own page, progress and next episode. */
internal data class PlayAs(
    val videoId: String, val contentType: String, val contentId: String?, val name: String,
    val poster: String? = null, val backdrop: String? = null, val logo: String? = null,
    val season: Int? = null, val episode: Int? = null, val episodeTitle: String? = null,
    val year: String? = null, val language: String? = null
)

/** Opens the viewer's own files in the player. */
internal object MyFilesPlay {
    /** The way to the player for [f], or null (with a word on why) while its drive or computer is away. */
    fun route(context: Context, f: MyFile, startOver: Boolean = false, known: PlayAs? = null, returnHome: Boolean = false): String? {
        val s = MyFiles.state.value
        val place = MyFiles.placeOf(s, f) ?: return null
        if (place.id in s.away) {
            Toast.makeText(context, context.getString(if (place.isShare) R.string.my_files_turn_on else R.string.my_files_plug_in, place.on), Toast.LENGTH_LONG).show()
            MyFiles.checkConnected()
            return null
        }
        val url = MyFilesServer.urlFor(f.key)
        StreamSidecarSubtitles.set(url, MyFiles.subtitlesOf(f))
        val t = f.title
        val a = known ?: t?.let { PlayAs(it.videoId, it.type, it.contentId, it.name, it.poster, season = it.season, episode = it.episode, year = it.year?.toString()) }
        if (a == null) {
            val name = f.name.substringBeforeLast('.')
            val id = HomeVideos.idOf(f)
            return Screen.Player.createRoute(
                streamUrl = url, title = name, streamName = f.name, contentId = id, contentType = HomeVideos.CONTENT_TYPE, contentName = name,
                videoId = id, filename = f.name, videoSize = f.size, startFromBeginning = startOver, addonName = MyFiles.GROUP
            )
        }
        return Screen.Player.createRoute(
            streamUrl = url, title = a.name, streamName = f.name, year = a.year, contentId = a.contentId, contentType = a.contentType, contentName = a.name,
            poster = a.poster, backdrop = a.backdrop, logo = a.logo, videoId = a.videoId, season = a.season, episode = a.episode, episodeTitle = a.episodeTitle,
            bingeGroup = MyFiles.BINGE_GROUP, returnToDetailOnBack = !returnHome && a.contentType.equals("series", ignoreCase = true), returnToHomeOnBack = returnHome,
            filename = f.name, videoSize = f.size, startFromBeginning = startOver, addonName = MyFiles.GROUP, contentLanguage = a.language
        )
    }

    /** The viewer's own copy of a title, when it can be played now. */
    fun ownRoute(context: Context, a: PlayAs, startOver: Boolean = false, returnHome: Boolean = false): String? {
        val s = MyFiles.state.value
        val f = MyFiles.copies(s, a.videoId, a.season, a.episode).firstOrNull { it.place !in s.away } ?: return null
        return route(context, f, startOver, a, returnHome)
    }

    /** A home video from its card on Home. */
    fun homeRoute(context: Context, p: WatchProgress, startOver: Boolean): String? {
        HomeVideos.queue = emptyList()
        val f = MyFiles.state.value.files.firstOrNull { it.home && HomeVideos.idOf(it) == p.contentId } ?: return null
        return route(context, f, startOver)
    }

    /** What plays after a home video, when its whole folder is being played. */
    fun nextRoute(context: Context): String? {
        val f = HomeVideos.queue.firstOrNull() ?: return null
        HomeVideos.queue = HomeVideos.queue.drop(1)
        return route(context, f, startOver = true)
    }
}

/** The viewer's own copy of the title on a details page. */
@Immutable
internal data class OwnCopy(val file: MyFile, val on: String, val isShare: Boolean, val connected: Boolean)

@Composable
internal fun rememberOwnCopy(videoId: String, season: Int?, episode: Int?): OwnCopy? {
    val context = LocalContext.current
    remember { MyFiles.start(context); 0 }
    val s by MyFiles.state.collectAsState()
    return remember(s.files, s.places, s.away, videoId, season, episode) {
        val all = MyFiles.copies(s, videoId, season, episode)
        val f = all.firstOrNull { it.place !in s.away } ?: all.firstOrNull() ?: return@remember null
        val place = MyFiles.placeOf(s, f) ?: return@remember null
        OwnCopy(f, place.on, place.isShare, place.id !in s.away)
    }
}
