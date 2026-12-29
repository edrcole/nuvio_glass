package com.nuvio.tv.livetv.multiview

import com.nuvio.tv.livetv.model.ChannelPlacement
import com.nuvio.tv.livetv.record.LiveTvNotice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Channels set aside with "Add to Multiview" (guide menu, full-screen menu). Multiview takes
 * them when it opens and starts with them in its panes. Held in memory only, as channel keys:
 * no stream links, and each one is re-checked against what the active profile may watch.
 */
object MultiviewQueue {
    const val MAX = 4
    private val keys = ArrayList<String>()
    private var primary: Pair<Int, String>? = null
    private var oneTubeFirst = false
    private val _count = MutableStateFlow(0)

    /** How many are set aside, for the number on OneTube's Multiview button. */
    val count: StateFlow<Int> = _count.asStateFlow()

    /** The next Multiview opens its picker on the OneTube tab. */
    @Synchronized
    fun startOnOneTube() { oneTubeFirst = true }

    @Synchronized
    internal fun takeOneTubeStart(): Boolean = oneTubeFirst.also { oneTubeFirst = false }

    /** Snapshot the playing channel before navigation can release the single player. */
    @Synchronized
    internal fun preparePrimary(profileId: Int, channelKey: String?) {
        primary = channelKey?.let { profileId to it }
    }

    @Synchronized
    internal fun takePrimary(profileId: Int): String? =
        primary.also { primary = null }?.takeIf { it.first == profileId }?.second

    /** Returns how many are set aside now, or -1 when Multiview is already full. */
    @Synchronized
    fun add(key: String): Int {
        val original = ChannelPlacement.baseKeyOf(key)
        if (original in keys) return keys.size
        if (keys.size >= MAX) return -1
        keys.add(original)
        _count.value = keys.size
        return keys.size
    }

    /** Hands over the set-aside channels and empties the list. */
    @Synchronized
    fun take(): List<String> = keys.toList().also {
        keys.clear()
        _count.value = 0
    }

    fun addAndAnnounce(key: String) {
        val original = ChannelPlacement.baseKeyOf(key)
        val (before, count) = synchronized(this) { (original in keys) to add(original) }
        LiveTvNotice.show(when {
            count < 0 -> "Multiview already has $MAX channels. Open Multiview to change them."
            before -> "Already in Multiview ($count of $MAX)."
            // Set aside on the OneTube page, which has its own Multiview button.
            MultiviewOneTube.isKey(original) -> "Added to Multiview ($count of $MAX). Open Multiview from the top of OneTube."
            else -> "Added to Multiview ($count of $MAX). Open Multiview from the guide's top row."
        })
    }
}
