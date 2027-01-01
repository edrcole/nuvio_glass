package com.nuvio.tv.link

import android.content.Intent
import android.util.LruCache
import com.music.bitchord.data.model.Song
import com.nuvio.tv.domain.model.MetaCastMember
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.youtube.YtItem
import java.security.MessageDigest

/** What an id sent to a remote stands for. */
internal sealed interface Target {
    class Live(val key: String) : Target
    /** [rated] is what Curio knows it by. */
    class Title(val intent: Intent, val rated: String = "") : Target
    class Game(val id: String) : Target
    class Track(val list: List<Song>, val at: Int) : Target
    class Queued(val at: Int, val song: Song) : Target
    /** [own]: the playlist it is, when songs can be put in it. */
    class Songs(val name: String, val songs: List<Song>, val own: String = "") : Target
    class Album(val browseId: String, val name: String) : Target
    /** A highlight or replay of a finished game. */
    class Clip(val channel: LiveChannel) : Target
    /** A video, or a channel or playlist that opens another page. */
    class Tube(val item: YtItem, val from: List<YtItem>) : Target
    class Actor(val who: MetaCastMember) : Target
}

/** Addresses of streams, add-ons and pictures never leave the TV: a remote only gets the ids made here. */
internal class RemoteTargets {
    private val targets = LruCache<String, Target>(3_000)
    private val pictures = LruCache<String, String>(3_000)
    private val salt = java.util.UUID.randomUUID().toString()

    fun idOf(what: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + what).toByteArray()).take(9).joinToString("") { "%02x".format(it) }

    fun put(what: String, target: Target): String = idOf(what).also { targets.put(it, target) }
    operator fun get(id: String): Target? = targets.get(id)

    fun artOf(url: String?): String {
        val u = url?.takeIf { it.isNotBlank() } ?: return ""
        return idOf("art$u").also { pictures.put(it, u) }
    }
    fun picture(id: String): String? = pictures.get(id)

    /** Another person is watching: what the last one was offered can't be opened any more. */
    fun forget() = targets.evictAll()
}
