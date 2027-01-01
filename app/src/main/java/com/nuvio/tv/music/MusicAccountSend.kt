package com.nuvio.tv.music

import com.music.bitchord.data.model.Song

/** One playlist kept on this TV that can be sent to the signed-in YouTube Music account. */
internal data class PendingLocalPlaylist(
    val localId: String,
    val name: String,
    val videoIds: List<String>
)

/** Local likes and playlists the account does not have yet. Sent only after the user says yes. */
internal data class PendingLocalLibrary(
    val likes: List<Pair<String, String?>>,
    val playlists: List<PendingLocalPlaylist>,
    val key: String
) {
    val isEmpty: Boolean get() = likes.isEmpty() && playlists.isEmpty()
    val likeCount: Int get() = likes.size
    val playlistCount: Int get() = playlists.size
}

/**
 * Works out what is only on this TV and could be sent to YouTube Music. Likes already on the
 * account (by video or by the same recording under another upload), likes and playlists already
 * queued, and playlists already mapped to an account playlist are left out.
 */
internal object MusicAccountSend {
    fun isYouTubeSong(videoId: String, localUri: String?): Boolean =
        videoId.isNotBlank() && ':' !in videoId && localUri == null

    fun pending(
        localLiked: List<StoredSong>,
        localPlaylists: List<StoredPlaylist>,
        accountLiked: List<Song>,
        playlistMap: Map<String, String>,
        queuedLikeIds: Set<String>,
        queuedPlaylistLocalIds: Set<String>
    ): PendingLocalLibrary {
        val accountIds = accountLiked.mapTo(HashSet()) { it.videoId }
        val accountKeys = accountLiked.mapTo(HashSet()) { MusicMatchKeys.song(it.title, it.artist) }

        val seenIds = HashSet<String>()
        val seenKeys = HashSet<String>()
        val likes = ArrayList<Pair<String, String?>>()
        for (song in localLiked) {
            if (!isYouTubeSong(song.videoId, song.localUri)) continue
            if (song.videoId in accountIds || song.videoId in queuedLikeIds) continue
            val key = MusicMatchKeys.song(song.title, song.artist)
            if (key in accountKeys || song.videoId in seenIds || key in seenKeys) continue
            seenIds += song.videoId
            seenKeys += key
            likes += song.videoId to song.artistId
        }

        val playlists = localPlaylists.mapNotNull { playlist ->
            if (playlist.id in playlistMap || playlist.id in queuedPlaylistLocalIds) return@mapNotNull null
            val ids = playlist.songs.mapNotNull { song ->
                song.videoId.takeIf { isYouTubeSong(it, song.localUri) }
            }.distinct()
            if (ids.isEmpty()) return@mapNotNull null
            PendingLocalPlaylist(playlist.id, playlist.name, ids)
        }

        val key = buildString {
            append("L:")
            likes.forEach { append(it.first).append(',') }
            append("|P:")
            playlists.forEach { append(it.localId).append(',') }
        }
        return PendingLocalLibrary(likes, playlists, key)
    }

    /** Writes that ask the account to take everything in [pending]. */
    fun writesFor(pending: PendingLocalLibrary): List<MusicWrite> = buildList {
        pending.likes.forEach { (videoId, channelId) ->
            add(MusicWrite(kind = MusicWriteKind.LIKE, videoId = videoId, channelId = channelId.orEmpty()))
        }
        pending.playlists.forEach { playlist ->
            add(
                MusicWrite(
                    kind = MusicWriteKind.SEND_PLAYLIST,
                    localId = playlist.localId,
                    name = playlist.name,
                    ids = playlist.videoIds
                )
            )
        }
    }
}
