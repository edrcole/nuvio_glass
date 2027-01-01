package com.nuvio.tv.link

import com.nuvio.one.link.Do
import com.nuvio.one.link.Item
import com.nuvio.one.link.Page
import com.nuvio.one.link.Shelf
import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.domain.model.DebridStreamAudioChannel
import com.nuvio.tv.domain.model.DebridStreamAudioTag
import com.nuvio.tv.domain.model.DebridStreamPreferences
import com.nuvio.tv.domain.model.DebridStreamQuality
import com.nuvio.tv.domain.model.DebridStreamResolution
import com.nuvio.tv.domain.model.DebridStreamVisualTag
import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Somebody with a remote chooses the source of what was just opened here. The TV's own list of sources is made as
 * always, but stays covered; what is in it goes to the remote as names and sizes, never as addresses.
 */
object PhonePick {
    sealed interface Choice {
        data class Play(val stream: Stream) : Choice
        /** The TV takes the best one, as its own Play best does. */
        data object Best : Choice
        data object Stop : Choice
    }

    private val _now = MutableStateFlow<Session?>(null)
    val now: StateFlow<Session?> = _now.asStateFlow()

    internal fun begin(remote: String, videoId: String, tell: (Page) -> Unit): Session {
        _now.value?.leave()
        return Session(remote, videoId, tell).also { _now.value = it; it.repeat() }
    }

    internal fun of(remote: String): Session? = _now.value?.takeIf { it.remote == remote }

    class Session internal constructor(internal val remote: String, val videoId: String, private val tell: (Page) -> Unit) {
        val choices = Channel<Choice>(Channel.CONFLATED)
        /** The list of sources is on screen, behind the cover. */
        @Volatile internal var opened = false
            private set
        fun opened() { opened = true }
        private val ids = HashMap<Stream, String>()
        private val streams = HashMap<String, Stream>()
        private var last = Page(PAGE, loading = true)

        /** For a remote that was away for a moment. */
        internal fun repeat() = tell(last)

        private fun say(page: Page) {
            if (page == last) return
            last = page
            tell(page)
        }

        /** [loading]: some add-ons haven't answered yet. Call it off the main thread. */
        fun list(found: List<Stream>, loading: Boolean) {
            val items = synchronized(streams) {
                found.take(MOST).map { stream ->
                    val id = ids.getOrPut(stream) { "src${ids.size}" }
                    streams[id] = stream
                    item(id, stream)
                }
            }
            if (PhonePick.now.value === this) say(Page(PAGE, rows = listOf(Shelf(look = "sources", items = items)), loading = loading))
        }

        /** True when it was about this. */
        internal fun answer(m: Do): Boolean {
            val choice = when {
                m.id == PAGE && m.act == "best" -> Choice.Best
                m.id == PAGE && m.act == "stop" -> Choice.Stop
                m.id == PAGE -> return true
                else -> Choice.Play(synchronized(streams) { streams[m.id] } ?: return false)
            }
            choices.trySend(choice)
            return true
        }

        /** That one doesn't play; the list is still there. */
        fun failed() {
            val list = last.copy(title = "")
            say(last.copy(title = FAILED))
            last = list
        }

        /** It plays, or this TV asks something on its own screen. */
        fun chosen() = end(STARTING)
        /** Nobody chooses any more: the TV was used instead, or it was stopped. */
        fun leave() = end(GONE)

        private fun end(how: String) {
            if (!_now.compareAndSet(this, null)) return
            say(Page(PAGE, title = how))
        }
    }

    internal const val PAGE = "sources"
    internal const val FAILED = "@failed"
    internal const val STARTING = "@starting"
    internal const val GONE = "@gone"
    private const val MOST = 150
    private val plain = DebridStreamPreferences()
    private val ADDRESS = Regex("""\S*(://|magnet:)\S*""")

    /** The quality, what is known about it, the add-on, and its size in bytes ([Item.at]). */
    internal fun item(id: String, s: Stream): Item {
        val f = DirectDebridStreamFilter.factsFor(s, plain)
        val about = listOfNotNull(
            f.visualTags.firstOrNull { it != DebridStreamVisualTag.UNKNOWN && it != DebridStreamVisualTag.SDR }?.label?.removeSuffix(" Only"),
            f.quality.takeIf { it != DebridStreamQuality.UNKNOWN }?.label,
            f.audioTags.firstOrNull { it != DebridStreamAudioTag.UNKNOWN }?.label,
            f.audioChannels.firstOrNull { it != DebridStreamAudioChannel.UNKNOWN }?.label
        ).joinToString(" · ")
        return Item(
            id, "source",
            title = when (f.resolution) {
                DebridStreamResolution.P2160 -> "4K"
                DebridStreamResolution.UNKNOWN -> ""
                else -> f.resolution.label
            },
            sub = about.ifEmpty { clean(s.getDisplayNameOrNull()) },
            note = clean(s.addonName),
            at = f.size ?: 0L
        )
    }

    private fun clean(text: String?): String = text.orEmpty().replace(ADDRESS, " ").replace(Regex("\\s+"), " ").trim().take(120)
}
