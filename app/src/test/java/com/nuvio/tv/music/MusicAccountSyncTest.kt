package com.nuvio.tv.music

import android.app.Application
import com.music.bitchord.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [34])
class MusicAccountSyncTest {
    private fun write(kind: MusicWriteKind, videoId: String = "", playlistId: String = "") =
        MusicWrite(kind = kind, videoId = videoId, playlistId = playlistId)

    @Test
    fun `a refused like is reported and not retried`() {
        val refused = IllegalStateException("ErrorResponse: The caller does not have permission")
        assertEquals(MusicWriteFailure.REFUSED, classifyMusicWriteFailure(refused))
        assertEquals(MusicWriteFailure.NETWORK, classifyMusicWriteFailure(IllegalStateException(IOException("offline"))))
        assertEquals(MusicWriteFailure.AUTH, classifyMusicWriteFailure(IllegalStateException("Unknown 401 error")))

        val queued = MusicWriteLogic.enqueue(emptyList(), write(MusicWriteKind.LIKE, videoId = "v1"))
        val result = MusicWriteLogic.onFailure(queued, queued.single().id, now = 1_000L, retryable = false)
        assertTrue(result.dropped)
        assertTrue(result.writes.isEmpty())
        assertNull(result.retryAt)
    }

    @Test
    fun `a failed like waits and succeeds on a later try`() {
        val queued = MusicWriteLogic.enqueue(emptyList(), write(MusicWriteKind.LIKE, videoId = "v1"))
        val failed = MusicWriteLogic.onFailure(queued, queued.single().id, now = 1_000L, retryable = true)
        assertFalse(failed.dropped)
        assertEquals(1, failed.writes.single().attempts)
        assertNotNull(failed.retryAt)
        assertNull(MusicWriteLogic.nextDue(failed.writes, now = 1_001L))

        val due = MusicWriteLogic.nextDue(failed.writes, now = failed.retryAt!!)
        assertNotNull(due)
        assertEquals("v1", due?.videoId)
        val done = MusicWriteLogic.onSuccess(failed.writes, due!!.id)
        assertTrue(done.isEmpty())
    }

    @Test
    fun `retries stop after the last attempt`() {
        var writes = MusicWriteLogic.enqueue(emptyList(), write(MusicWriteKind.UNLIKE, videoId = "v1"))
        val id = writes.single().id
        var now = 0L
        repeat(MusicWriteLogic.MAX_ATTEMPTS) { attempt ->
            val result = MusicWriteLogic.onFailure(writes, id, now, retryable = true)
            writes = result.writes
            if (attempt < MusicWriteLogic.MAX_ATTEMPTS - 1) {
                assertFalse(result.dropped)
                assertTrue(writes.single().nextAt > now)
                now = writes.single().nextAt
            } else {
                assertTrue(result.dropped)
                assertTrue(writes.isEmpty())
            }
        }
    }

    @Test
    fun `repeated likes and playlist edits fold into the latest change`() {
        var writes = MusicWriteLogic.enqueue(emptyList(), write(MusicWriteKind.LIKE, videoId = "v1"))
        writes = MusicWriteLogic.enqueue(writes, write(MusicWriteKind.UNLIKE, videoId = "v1"))
        assertEquals(listOf(MusicWriteKind.UNLIKE), writes.map { it.kind })

        writes = MusicWriteLogic.enqueue(writes, write(MusicWriteKind.ADD_TO_PLAYLIST, videoId = "v1", playlistId = "p1"))
        writes = MusicWriteLogic.enqueue(writes, write(MusicWriteKind.REMOVE_FROM_PLAYLIST, videoId = "v1", playlistId = "p1"))
        assertTrue(writes.none { it.playlistId == "p1" })

        writes = MusicWriteLogic.enqueue(writes, write(MusicWriteKind.ADD_TO_PLAYLIST, videoId = "v2", playlistId = "p2"))
        writes = MusicWriteLogic.enqueue(writes, write(MusicWriteKind.RENAME_PLAYLIST, playlistId = "p2"))
        writes = MusicWriteLogic.enqueue(writes, write(MusicWriteKind.DELETE_PLAYLIST, playlistId = "p2"))
        assertTrue(writes.none { it.playlistId == "p2" && it.kind != MusicWriteKind.DELETE_PLAYLIST })
    }

    @Test
    fun `a failed load keeps the old library and a real empty list clears it`() {
        val old = MusicAccountRepository.Library(
            liked = listOf(Song(videoId = "v1", title = "One", artist = "Artist", thumbnailUrl = null)),
            playlists = listOf(MusicAccountPlaylist("p1", "Mix", null)),
            artists = listOf(MusicAccountArtist("UC1", "Artist", null)),
            albums = listOf(MusicAccountPlaylist("OLAK5uy_1", "Album", null))
        )
        val partial = MusicAccountRepository.Library(
            liked = emptyList(),
            playlists = listOf(MusicAccountPlaylist("p2", "New mix", null)),
            artists = emptyList(),
            albums = emptyList(),
            failed = setOf(MusicAccountRepository.Section.LIKED, MusicAccountRepository.Section.ALBUMS)
        )
        val kept = MusicAccountRepository.mergeLibrary(old, partial)
        assertEquals(listOf("v1"), kept.liked.map { it.videoId })
        assertEquals(listOf("p2"), kept.playlists.map { it.id })
        assertEquals(listOf("OLAK5uy_1"), kept.albums.map { it.id })
        assertTrue(kept.failed.contains(MusicAccountRepository.Section.LIKED))

        val empty = MusicAccountRepository.Library(
            liked = emptyList(),
            playlists = emptyList(),
            artists = emptyList(),
            albums = emptyList(),
            failed = emptySet()
        )
        val cleared = MusicAccountRepository.mergeLibrary(old, empty)
        assertTrue(cleared.liked.isEmpty())
        assertTrue(cleared.playlists.isEmpty())
        assertTrue(cleared.artists.isEmpty())
        assertTrue(cleared.albums.isEmpty())
        assertTrue(cleared.failed.isEmpty())
    }

    @Test
    fun `older likes and app playlists are offered unless already on the account or queued`() {
        fun stored(id: String, title: String = "Title $id", artist: String = "Artist $id", local: String? = null) =
            StoredSong(videoId = id, title = title, artist = artist, localUri = local)
        val localLiked = listOf(
            stored("old1"),
            stored("same-recording", title = "Song (Remastered 2011)", artist = "Band"),
            stored("on-account"),
            stored("queued"),
            stored("local-file", local = "content://x")
        )
        val localPlaylists = listOf(
            StoredPlaylist(id = "local1", name = "Imported playlist", songs = listOf(
                StoredSong(videoId = "old1", title = "Title old1", artist = "Artist old1"),
                StoredSong(videoId = "local-only", title = "Local", artist = "A", localUri = "content://x")
            )),
            StoredPlaylist(id = "mapped", name = "Already sent", songs = listOf(
                StoredSong(videoId = "old1", title = "Title old1", artist = "Artist old1")
            )),
            StoredPlaylist(id = "only-local", name = "Local only", songs = listOf(
                StoredSong(videoId = "local-file", title = "Local", artist = "A", localUri = "content://x")
            ))
        )
        val accountLiked = listOf(
            Song(videoId = "on-account", title = "On account", artist = "Artist", thumbnailUrl = null),
            Song(videoId = "other-upload", title = "Song", artist = "Band", thumbnailUrl = null)
        )
        val pending = MusicAccountSend.pending(
            localLiked = localLiked,
            localPlaylists = localPlaylists,
            accountLiked = accountLiked,
            playlistMap = mapOf("mapped" to "PLaccount"),
            queuedLikeIds = setOf("queued"),
            queuedPlaylistLocalIds = emptySet()
        )
        assertEquals(listOf("old1"), pending.likes.map { it.first })
        assertEquals(listOf("local1"), pending.playlists.map { it.localId })
        assertEquals(listOf("old1"), pending.playlists.single().videoIds)

        val writes = MusicAccountSend.writesFor(pending)
        assertEquals(listOf(MusicWriteKind.LIKE, MusicWriteKind.SEND_PLAYLIST), writes.map { it.kind })
        assertEquals(pending.key, MusicAccountSend.pending(
            localLiked, localPlaylists, accountLiked,
            mapOf("mapped" to "PLaccount"), setOf("queued"), emptySet()
        ).key)
    }

    @Test
    fun `music library tokens use the same envelope as liked music`() {
        val helper = Class.forName("com.liskovsoft.youtubeapi.browse.v2.BrowseApiHelper")
        val instance = helper.getField("INSTANCE").get(null)
        val method = helper.getDeclaredMethod("musicLibraryContinuation", String::class.java)
        method.isAccessible = true
        assertEquals(
            "4qmFsgIWEhRGRW11c2ljX2xpa2VkX3ZpZGVvcw%3D%3D",
            method.invoke(instance, "FEmusic_liked_videos")
        )
        for (browseId in listOf(
            "FEmusic_liked_playlists",
            "FEmusic_liked_albums",
            "FEmusic_library_corpus_track_artists",
            "FEmusic_library_corpus_artists"
        )) {
            val token = method.invoke(instance, browseId) as String
            val decoded = String(
                android.util.Base64.decode(token.replace("%3D", "="), android.util.Base64.NO_WRAP),
                Charsets.ISO_8859_1
            )
            assertTrue(decoded.contains(browseId))
        }
    }

    @Test
    fun undoOfAChangeAlreadyOnItsWayIsSentToo() {
        val save = write(MusicWriteKind.SAVE_ALBUM, videoId = "a1", playlistId = "p1")
        val undo = write(MusicWriteKind.UNSAVE_ALBUM, videoId = "a1", playlistId = "p1")
        val queued = MusicWriteLogic.enqueue(emptyList(), save)
        assertTrue(MusicWriteLogic.enqueue(queued, undo).isEmpty())
        val sent = MusicWriteLogic.enqueue(queued, undo, sending = queued.single().id)
        assertEquals(MusicWriteKind.UNSAVE_ALBUM, sent.last().kind)
    }
}
