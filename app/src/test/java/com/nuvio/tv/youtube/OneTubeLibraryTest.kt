package com.nuvio.tv.youtube

import android.app.Application
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class OneTubeLibraryTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private fun video(id: String) = OwnVideo(id, "Video $id", "Channel", null, "4:05")

    @Before fun fresh() { OneTubeLibrary.setProfile(1); OneTubeChannelFeeds.forget() }

    @Test fun `channels are followed and left, each profile its own`() {
        OneTubeLibrary.subscribe(app, OwnChannel("UCa", "A"))
        OneTubeLibrary.subscribe(app, OwnChannel("UCa", "A"))
        assertEquals(1, OneTubeLibrary.library(app).channels.size)
        OneTubeLibrary.setProfile(2)
        assertFalse(OneTubeLibrary.isSubscribed(app, "UCa"))
        OneTubeLibrary.setProfile(1)
        OneTubeLibrary.unsubscribe(app, "UCa")
        assertFalse(OneTubeLibrary.isSubscribed(app, "UCa"))
    }

    @Test fun `videos are saved, Watch later without making it first`() {
        assertEquals(listOf("Watch later" to false), OneTubeLibrary.choices(app, "v1", "Watch later").map { it.title to it.contains })
        OneTubeLibrary.add(app, OneTubeLibrary.WATCH_LATER, "Watch later", video("v1"))
        OneTubeLibrary.create(app, "Music", video("v1"))
        OneTubeLibrary.create(app, "music", video("v2"))
        assertEquals(listOf("Watch later" to false, "Music" to true), OneTubeLibrary.choices(app, "v2", "Watch later").map { it.title to it.contains })
        val music = OneTubeLibrary.library(app).playlists.first { it.title == "Music" }
        assertTrue(OneTubeLibrary.isLocal(music.id))
        assertEquals(listOf("v2", "v1"), music.videos.map { it.id })
        OneTubeLibrary.take(app, music.id, "v2")
        assertEquals(listOf(video("v1")), OneTubeLibrary.playlist(app, music.id)!!.videos)
        // The same through a backup.
        val saved = OneTubeLibrary.export(app, 1)!!
        OneTubeLibrary.delete(app, music.id)
        OneTubeLibrary.restore(app, 1, saved)
        assertEquals(2, OneTubeLibrary.library(app).playlists.size)
        assertEquals(OwnLibrary(), OneTubeLibrary.read("not json"))
    }

    @Test fun `a channel's feed is read`() {
        val found = OneTubeChannelFeeds.parse("""<?xml version="1.0"?><feed xmlns:yt="y" xmlns:media="m"><title>Chan</title><published>2010-01-01T00:00:00+00:00</published>
            <entry><id>yt:video:aaa</id><yt:videoId>aaa</yt:videoId><yt:channelId>UCa</yt:channelId><title>One &amp; two</title><link rel="alternate" href="https://www.youtube.com/watch?v=aaa"/>
            <author><name>Chan</name></author><published>2026-12-23T20:00:01+00:00</published><media:group><media:title>Other</media:title></media:group></entry>
            <entry><yt:videoId>bbb</yt:videoId><yt:channelId>UCa</yt:channelId><title>S</title><link rel="alternate" href="https://www.youtube.com/shorts/bbb"/><published>2026-12-24T20:00:01+00:00</published></entry></feed>""")
        assertEquals(listOf("aaa", "bbb"), found.map { it.id })
        assertEquals("One & two", found[0].title)
        assertEquals("Chan", found[0].channel)
        assertEquals(1798056001000L, found[0].published)
        assertEquals(listOf(false, true), found.map { it.isShort })
    }

    @Test fun `all channels come together, newest first, and one that fails doesn't stop the rest`() = runBlocking {
        fun v(id: String, at: Long) = FeedVideo(id, "c", id, "n", at, false)
        val channels = listOf("UCa", "UCb", "UCc").map { OwnChannel(it, it) }
        val out = OneTubeChannelFeeds.newest(channels, ask = {
            when (it) { "UCa" -> listOf(v("a2", 20), v("a1", 5)); "UCb" -> listOf(v("b1", 10)); else -> error("down") }
        }, other = { if (it.id == "UCc") listOf(v("c1", 0)) else emptyList() })
        assertEquals(listOf("a2", "b1", "a1", "c1"), out.map { it.id })
        OneTubeChannelFeeds.forget()
        assertTrue(runCatching { OneTubeChannelFeeds.newest(channels, ask = { error("down") }) }.isFailure)
    }
}
