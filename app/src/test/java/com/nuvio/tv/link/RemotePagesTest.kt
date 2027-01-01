package com.nuvio.tv.link

import com.nuvio.one.link.Item
import com.nuvio.one.link.Page
import com.nuvio.one.link.Playing
import com.nuvio.one.link.Shelf
import com.nuvio.one.link.State
import com.nuvio.one.link.Wire
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.youtube.OneTubeLibrary
import com.nuvio.tv.youtube.YtPlaylistRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemotePagesTest {
    @Test fun `watch later is found on an account and on this TV, by its id and not its name`() {
        val account = listOf(YtPlaylistRow("PL1", "Watch later", false), YtPlaylistRow("WL", "Später ansehen", true))
        assertEquals("WL", RemotePages.laterRow(account)?.id)
        assertEquals(OneTubeLibrary.WATCH_LATER, RemotePages.laterRow(listOf(YtPlaylistRow(OneTubeLibrary.WATCH_LATER, "x", false)))?.id)
        assertNull(RemotePages.laterRow(listOf(YtPlaylistRow("PL1", "Watch later", false))))
        assertNull(RemotePages.laterRow(null))
    }

    @Test fun `continue watching has the next episode of a show whose last one was finished`() {
        fun at(id: String, video: String, time: Long) = WatchProgress(
            contentId = id, contentType = "series", name = id, poster = null, backdrop = null, logo = null, videoId = video,
            season = 1, episode = 1, episodeTitle = null, position = 0, duration = 0, lastWatched = time
        )
        val all = RemotePages.withNext(listOf(at("a", "a2", 20), at("b", "b1", 10)), listOf(at("c", "c4", 30), at("a", "a3", 40)))
        assertEquals(listOf("c4", "a2", "b1"), all.map { it.videoId })
    }

    @Test fun `lyrics and comments arrive as they were sent, and nothing extra goes with other rows`() {
        val page = Page("lyrics:a", rows = listOf(Shelf(look = "lyrics", items = listOf(Item("line0", "line", "First", at = 1_200), Item("line1", "line", "Second", at = 4_000)))))
        assertEquals(page, Wire.read(Wire.write(page)))
        val comment = Item("comment0", "comment", "Ana", note = "Good one", likes = "1.2K", replies = "3")
        val sent = Page("comments:a", rows = listOf(Shelf(look = "comments", items = listOf(comment))))
        assertEquals(sent, Wire.read(Wire.write(sent)))
        val plain = Wire.write(Page("live", rows = listOf(Shelf(items = listOf(Item("1", "live", "News"))))))
        assertFalse("likes" in plain || "replies" in plain)
    }

    @Test fun `a video that has a sponsor part to skip is news at once`() {
        val before = State("TV", Playing("1", "video", "Cranes", pos = 1_000, length = 60_000, acts = listOf("like")))
        val after = before.copy(play = before.play!!.copy(acts = listOf("skip", "like")))
        assertTrue(WatchRemote.isNews(before, after, 700))
        assertFalse(WatchRemote.isNews(before, before.copy(play = before.play!!.copy(pos = 1_700)), 700))
    }
}
