package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

/**
 * Reads the links for their sound. A film can have over a thousand of them, and the list changes many times
 * while add-ons answer, so what is read is kept, and what is ready is shown while the rest is still being read.
 */
internal class AudioSourceReader {
    class Request(val streams: List<Stream>, val playingUrl: String?, val playing: List<String?>) {
        // A new list with the same links is still a new one: [State.read] has to become that very list.
        override fun equals(other: Any?) =
            other is Request && other.streams === streams && other.playingUrl == playingUrl && other.playing == playing
        override fun hashCode() = System.identityHashCode(streams)
    }

    /** [read] is the list [choices] is complete for. */
    class State(val choices: AudioSourceChoices, val read: List<Stream>?)

    private val _state = MutableStateFlow(State(AudioSourceChoices(), null))
    val state = _state.asStateFlow()

    private var video: Pair<String?, List<String?>>? = null
    private val known = HashMap<Stream, AudioSourceChoices.Companion.Found>()

    /** A list that is being read is finished before the newest one is started, or a busy list never would be. */
    suspend fun follow(requests: Flow<Request>) = requests.conflate().collect { read(it) }

    suspend fun read(request: Request) = withContext(Dispatchers.Default) {
        val now = request.playingUrl to request.playing
        if (video != now) {
            video = now
            known.clear()
            _state.value = State(AudioSourceChoices(), null)
        }
        val described = AudioSourceChoices.video(request.playingUrl, request.playing)
        val found = ArrayList<AudioSourceChoices.Companion.Found>(request.streams.size)
        val fresh = ArrayList<Stream>()
        // The badges are put on later and say nothing about the sound.
        request.streams.forEach { stream ->
            val bare = stream.withoutBadges()
            known[bare]?.let(found::add) ?: fresh.add(bare)
        }
        fresh.chunked(PART).chunked(AT_ONCE).forEach { parts ->
            coroutineScope { parts.map { part -> async { part.map { it to AudioSourceChoices.find(it, described) } } }.awaitAll() }
                .forEach { part -> part.forEach { (stream, result) -> known[stream] = result; found.add(result) } }
            if (_state.value.choices.list.size < found.size) {
                val part = AudioSourceChoices.arrange(found)
                // What was there from the list before stays until this one has more.
                if (part.list.size > _state.value.choices.list.size) _state.value = State(part, null)
            }
        }
        _state.value = State(AudioSourceChoices.arrange(found), request.streams)
    }

    private fun Stream.withoutBadges() = if (badges.isEmpty()) this else copy(badges = emptyList())

    private companion object {
        const val PART = 24
        const val AT_ONCE = 3
    }
}
