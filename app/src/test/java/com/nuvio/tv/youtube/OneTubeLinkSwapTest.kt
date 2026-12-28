package com.nuvio.tv.youtube

import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.delay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OneTubeLinkSwapTest {
    private val picture = link("old", itag = 313, length = 9_000_000)
    private val sound = link("old", itag = 251, length = 90_000)
    private val fresh = YtPlayable("http://127.0.0.1:1/yt/v.mpd", "Video", null, "v", mapOf("User-Agent" to "new"), lookedUpAt = 0L)

    private fun link(batch: String, itag: Int, length: Int, modified: Int = 7) =
        "https://a.googlevideo.com/videoplayback?expire=1&id=$batch&itag=$itag&clen=$length&dur=600.0&lmt=$modified"

    @Before @After fun reset() {
        OneTubeLinkSwap.resetForTest()
        OneTubeStreamRefresh.resetForTest()
    }

    @Test fun `picture and sound move to the new links after one lookup`() {
        val lookups = AtomicInteger()
        val newLinks = listOf(link("new", 313, 9_000_000), link("new", 251, 90_000))
        val results = java.util.Collections.synchronizedList(ArrayList<Boolean>())
        listOf(picture, sound).map { url ->
            thread {
                results += OneTubeLinkSwap.replace("v", url, { lookups.incrementAndGet(); delay(100); fresh }, { newLinks })
            }
        }.forEach { it.join() }
        assertEquals(listOf(true, true), results.toList())
        assertEquals(1, lookups.get())
        assertEquals(newLinks[0], OneTubeLinkSwap.linkFor(picture)?.url)
        assertEquals(newLinks[1], OneTubeLinkSwap.linkFor(sound)?.url)
        assertEquals("new", OneTubeLinkSwap.linkFor(picture)?.headers?.get("User-Agent"))
        // Read straight from the new manifest, the new links still go out with their own headers.
        assertEquals(OneTubeLink(newLinks[0], fresh.headers), OneTubeLinkSwap.linkFor(newLinks[0]))
    }

    @Test fun `links refused again move on once more`() {
        assertTrue(OneTubeLinkSwap.replace("v", picture, { fresh }, { listOf(link("new", 313, 9_000_000)) }))
        val second = OneTubeLinkSwap.linkFor(picture)!!.url
        assertTrue(OneTubeLinkSwap.replace("v", second, { fresh }, { listOf(link("third", 313, 9_000_000)) }))
        assertTrue("id=third" in OneTubeLinkSwap.linkFor(picture)!!.url)
        // Two lookups for one video is the limit.
        assertFalse(OneTubeLinkSwap.replace("v", OneTubeLinkSwap.linkFor(picture)!!.url, { error("no") }, { emptyList() }))
    }

    @Test fun `a different encode is never spliced in and is kept for the restart`() {
        assertFalse(OneTubeLinkSwap.replace("v", picture, { fresh.copy(lookedUpAt = android.os.SystemClock.elapsedRealtime()) }, { listOf(link("new", 313, 9_000_000, modified = 8)) }))
        assertNull(OneTubeLinkSwap.linkFor(picture))
        assertFalse(OneTubeLinkSwap.replace("v", picture, { error("looked up twice") }, { emptyList() }))
        assertNotNull(OneTubeLinkSwap.takeUnused("v"))
        assertNull(OneTubeLinkSwap.takeUnused("v"))
    }

    @Test fun `with no other links the client stays in use`() {
        OneTubeStreamRefresh.noteClient("v", "VISIONOS")
        OneTubeStreamRefresh.refuseClientOf("v")
        assertFalse(OneTubeLinkSwap.replace("v", picture, { null }, { emptyList() }))
        assertFalse(OneTubeStreamRefresh.isRefused("VISIONOS"))
    }

    @Test fun `the check lands past the first minute`() {
        assertEquals(1_800_000L, OneTubeLinkSwap.checkPosition(picture))
        assertEquals(900L, OneTubeLinkSwap.checkPosition("https://a/videoplayback?clen=1000&dur=100"))
        assertNull(OneTubeLinkSwap.checkPosition("https://a/videoplayback?clen=1000&dur=60"))
    }

    @Test fun `only OneTube manifests and media files are touched`() {
        assertEquals("abc_-1", OneTubeLinkSwap.videoIdOf("http://127.0.0.1:4001/yt/abc_-1.mpd"))
        assertNull(OneTubeLinkSwap.videoIdOf("https://host/yt/abc.mpd"))
        assertFalse(OneTubeLinkSwap.isMediaLink("http://127.0.0.1:4001/yt/abc.mpd"))
        assertTrue(OneTubeLinkSwap.isMediaLink(picture))
    }

    @Test fun `media links are read from a manifest without the captions`() {
        val xml = "<MPD><BaseURL yt:contentLength=\"5\">https://a/videoplayback?id=1&amp;itag=2</BaseURL><BaseURL>https://a/api/timedtext?v=1</BaseURL></MPD>"
        assertEquals(listOf("https://a/videoplayback?id=1&itag=2"), YouTubeMpdServer.mediaLinksIn(xml))
    }
}
