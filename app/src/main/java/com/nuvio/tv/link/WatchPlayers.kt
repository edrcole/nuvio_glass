package com.nuvio.tv.link

import com.nuvio.tv.ui.screens.player.PlayerRuntimeController
import com.nuvio.tv.youtube.YouTubePlayerViewModel

/** What can be done with the OneTube video on screen besides playing it. */
internal class TubeOnScreen(val about: YouTubePlayerViewModel, val previous: () -> Unit, val next: () -> Unit)

/** The movie, episode or OneTube player on screen, for the watch to ask. */
internal object WatchPlayers {
    @Volatile var video: PlayerRuntimeController? = null
        private set

    fun opened(player: PlayerRuntimeController) { video = player }
    fun closed(player: PlayerRuntimeController) { if (video === player) video = null }

    @Volatile var tube: TubeOnScreen? = null
        private set

    fun opened(page: TubeOnScreen) { tube = page }
    fun closed(page: TubeOnScreen) { if (tube === page) tube = null }
}
