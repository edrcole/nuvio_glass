package com.nuvio.tv.livetv.ui

import com.nuvio.tv.livetv.model.ChannelGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MovedGroupOrderTest {
    private fun g(id: String, playlist: String? = null, favorite: Boolean = false) = ChannelGroup(id, id, 1, sourceId = playlist, favorite = favorite)
    private val all = ChannelGroup(ChannelGroup.ALL, "All channels", 1, special = true)

    private fun move(groups: List<ChannelGroup>, id: String, delta: Int, headings: Boolean = true, playlist: String? = null) =
        movedGroupOrder(listOf(all) + groups, groups.map { it.id }, id, delta, headings, playlist)

    @Test fun `your own group passes the next one of yours, not the playlist groups between them`() {
        val groups = listOf(g("mine1"), g("a1", "a"), g("b1", "b"), g("mine2"))
        assertEquals(listOf("mine2", "mine1", "a1", "b1"), move(groups, "mine2", -1))
        assertEquals(listOf("a1", "b1", "mine2", "mine1"), move(groups, "mine1", 1))
    }

    @Test fun `without headings it passes whatever is next to it`() {
        val groups = listOf(g("mine1"), g("a1", "a"), g("b1", "b"), g("mine2"))
        assertEquals(listOf("mine1", "a1", "mine2", "b1"), move(groups, "mine2", -1, headings = false))
        assertEquals(listOf("mine1", "mine2", "a1", "b1"), move(groups, "mine2", -1, headings = false, playlist = "a"))
    }

    @Test fun `favorite groups stay among themselves, and the ends stay put`() {
        val groups = listOf(g("star", favorite = true), g("mine1"), g("mine2"))
        assertNull(move(groups, "mine1", -1))
        assertNull(move(groups, "star", 1))
        assertNull(move(groups, "mine2", 1))
    }

    @Test fun `a second press goes on from the first, before the list has caught up`() {
        val groups = listOf(g("1"), g("2"), g("3"))
        val once = movedGroupOrder(groups, groups.map { it.id }, "3", -1, true, null)!!
        assertEquals(listOf("3", "1", "2"), movedGroupOrder(groups, once, "3", -1, true, null))
    }
}
