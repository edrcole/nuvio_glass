package com.nuvio.tv.music

import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicLikedSortTest {
    private fun song(id: String, title: String, artist: String, album: String? = null, artists: List<ArtistRef> = emptyList()) =
        Song(videoId = id, title = title, artist = artist, thumbnailUrl = null, albumName = album, artists = artists)

    private val songs = listOf(
        song("1", "beta", "Zed", "Night"),
        song("2", "Alpha", "amber", null),
        song("3", "Gamma", "Amber & Zed", "Day"),
        song("4", "Delta", "Fire, Wind & Sea", "Day"),
    )

    private fun ids(list: List<Song>) = list.joinToString("") { it.videoId }
    private fun sorted(sort: LikedSort, reversed: Boolean = false) = ids(sortLiked(songs, LikedOrder(sort, reversed)))

    @Test
    fun `every order runs both ways`() {
        assertEquals("1234", sorted(LikedSort.RECENT))
        assertEquals("4321", sorted(LikedSort.RECENT, true))
        assertEquals("2143", sorted(LikedSort.TITLE))
        assertEquals("3412", sorted(LikedSort.TITLE, true))
        assertEquals("2341", sorted(LikedSort.ARTIST))
        assertEquals("4312", sorted(LikedSort.ALBUM))
    }

    @Test
    fun `songs without an album stay last`() {
        assertEquals("1342", sorted(LikedSort.ALBUM, true))
    }

    @Test
    fun `picking the order in use turns it round`() {
        val title = LikedOrder().pick(LikedSort.TITLE)
        assertEquals(LikedOrder(LikedSort.TITLE, false), title)
        assertEquals(LikedOrder(LikedSort.TITLE, true), title.pick(LikedSort.TITLE))
        assertEquals(LikedOrder(LikedSort.RECENT, false), title.pick(LikedSort.RECENT))
    }

    @Test
    fun `a song with two artists is found under both and a band name stays whole`() {
        val artists = LikedArtists(songs)
        assertEquals(listOf("amber" to 2, "Fire, Wind & Sea" to 1, "Zed" to 2), artists.all.map { it.name to it.songs })
        assertEquals("23", ids(filterLiked(songs, LikedFilter.Artist("amber"), artists, emptySet())))
        assertEquals("13", ids(filterLiked(songs, LikedFilter.Artist("zed"), artists, emptySet())))
    }

    @Test
    fun `the credits of a song win over its text`() {
        val one = song("9", "Song", "A and B", artists = listOf(ArtistRef("A"), ArtistRef("B")))
        assertEquals(listOf("A", "B"), LikedArtists(listOf(one)).all.map { it.name })
    }

    @Test
    fun `downloaded shows only what is on the device`() {
        assertEquals("24", ids(filterLiked(songs, LikedFilter.Downloaded, LikedArtists(songs), setOf("2", "4", "x"))))
    }
}
