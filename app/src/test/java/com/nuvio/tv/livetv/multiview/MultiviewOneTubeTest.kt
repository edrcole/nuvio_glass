package com.nuvio.tv.livetv.multiview

import androidx.media3.common.MimeTypes
import com.nuvio.tv.livetv.model.ChannelPlacement
import com.nuvio.tv.youtube.YtTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiviewOneTubeTest {
    @Test
    fun `a video set aside is found again by the key the queue keeps`() {
        val video = MultiviewOneTube.remember("a-B_c1#x".substringBefore('#'), "Title", "Channel", "thumb")
        assertTrue(MultiviewOneTube.isKey(video.key))
        assertEquals(video.key, ChannelPlacement.baseKeyOf(video.key))
        assertSame(video, MultiviewOneTube.find(video.key))
        assertEquals("a-B_c1", MultiviewOneTube.videoIdOf(video.key))
        assertFalse(MultiviewOneTube.isKey("m3u:1"))
        assertFalse(MultiviewOneTube.isKey(null))
    }

    @Test
    fun `live and finished videos open as the right kind of stream`() {
        assertEquals(MimeTypes.APPLICATION_M3U8, MultiviewOneTube.mimeOf("https://manifest.example.com/api/manifest/hls_variant/expire/1/file/index.m3u8"))
        assertEquals(MimeTypes.APPLICATION_MPD, MultiviewOneTube.mimeOf("https://manifest.example.com/api/manifest/dash/expire/1"))
        assertNull(MultiviewOneTube.mimeOf("https://media.example.com/videoplayback?mime=video/mp4"))
    }

    @Test
    fun `only feeds with videos are offered and account feeds need a sign-in`() {
        val out = multiviewOneTubeFeeds(YtTab.entries, signedIn = false)
        assertTrue(YtTab.HOME in out && YtTab.LIVE in out)
        assertTrue(out.none { it.needsSignIn || it == YtTab.SHORTS })
        val signedIn = multiviewOneTubeFeeds(YtTab.entries, signedIn = true)
        assertTrue(YtTab.SUBSCRIPTIONS in signedIn && YtTab.HISTORY in signedIn)
        assertFalse(YtTab.CHANNELS in signedIn || YtTab.PLAYLISTS in signedIn)
        assertEquals(listOf(YtTab.HOME), multiviewOneTubeFeeds(listOf(YtTab.SHORTS), signedIn = false))
    }

    @Test
    fun `the button's number follows what is set aside, and its start is used once`() {
        MultiviewQueue.take()
        try {
            MultiviewQueue.add(MultiviewOneTube.keyOf("a"))
            MultiviewQueue.add(MultiviewOneTube.keyOf("a"))
            MultiviewQueue.add(MultiviewOneTube.keyOf("b"))
            assertEquals(2, MultiviewQueue.count.value)
            MultiviewQueue.startOnOneTube()
            assertEquals(true, MultiviewQueue.takeOneTubeStart())
            assertEquals(false, MultiviewQueue.takeOneTubeStart())
        } finally {
            MultiviewQueue.take()
        }
        assertEquals(0, MultiviewQueue.count.value)
    }
}
