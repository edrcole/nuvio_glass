package com.nuvio.tv.livetv.multiview

import kotlinx.coroutines.flow.MutableStateFlow

/** Multiview for a watch: what is in the panes, and the few things it can change. Null while it is closed. Main thread. */
object MultiviewRemote {
    data class Shown(val pane: Int, val channelKey: String, val name: String, val eventId: String?, val on: Boolean)
    interface Door {
        fun focus(pane: Int, full: Boolean)
        /** False when there is no room, or the game has no channel here. */
        fun add(channelKey: String, eventId: String): Boolean
    }
    val shown = MutableStateFlow<List<Shown>>(emptyList())
    var door: Door? = null
}
