package com.nuvio.tv.link

import com.nuvio.one.link.Do
import com.nuvio.one.link.Page
import com.nuvio.one.link.Wire
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.Video
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhonePickTest {
    private val told = mutableListOf<Page>()
    private fun stream(name: String, addon: String = "Add-on one") = Stream(
        name = name, title = null, description = null, url = "https://example.com/secret/$name.mkv", ytId = null, infoHash = null,
        fileIdx = null, externalUrl = null, behaviorHints = null, addonName = addon, addonLogo = null
    )
    private fun begin() = PhonePick.begin("phone", "tt1") { told += it }

    @After fun clean() { PhonePick.now.value?.leave() }

    @Test fun `the list has names and sizes, never an address`() {
        val session = begin()
        assertTrue(told.single().loading)
        session.list(listOf(stream("Movie 2160p WEB-DL DV Atmos 5.1"), stream("See https://example.com/key now")), loading = false)
        val items = told.last().rows.single().items
        assertEquals("4K", items[0].title)
        assertTrue(items[0].sub, "WEB-DL" in items[0].sub && "Atmos" in items[0].sub)
        assertEquals("", items[1].title)
        assertEquals("See now", items[1].sub)
        assertFalse(Wire.write(told.last()).contains("://"))
    }

    @Test fun `what was picked is the right one, also after the list grew`() {
        val session = begin()
        val a = stream("Movie 1080p")
        session.list(listOf(a), loading = true)
        val id = told.last().rows.single().items.single().id
        session.list(listOf(stream("Movie 2160p"), a), loading = false)
        assertEquals(id, told.last().rows.single().items[1].id)
        assertFalse(session.answer(Do("something else", "play")))
        assertTrue(session.answer(Do(id, "play")))
        assertEquals(PhonePick.Choice.Play(a), session.choices.tryReceive().getOrNull())
        session.answer(Do("sources", "best"))
        assertEquals(PhonePick.Choice.Best, session.choices.tryReceive().getOrNull())
    }

    @Test fun `one that doesn't play leaves the list open, each time`() {
        val session = begin()
        session.list(listOf(stream("Movie 1080p")), loading = false)
        repeat(2) {
            session.failed()
            assertEquals(PhonePick.FAILED, told.last().title)
            assertEquals(1, told.last().rows.single().items.size)
        }
        assertEquals(4, told.size)
        session.chosen()
        assertEquals(PhonePick.STARTING, told.last().title)
        session.leave()
        assertEquals(5, told.size)
        assertNull(PhonePick.now.value)
    }

    @Test fun `only the phone that asked is listened to, and a new title takes the place of the last one`() {
        val first = begin()
        assertNull(PhonePick.of("another"))
        begin()
        assertEquals(PhonePick.GONE, told[1].title)
        first.list(listOf(stream("Movie 1080p")), loading = false)
        assertEquals(3, told.size)
    }

    @Test fun `episodes are in order with the specials last, and it goes on after the last one watched`() {
        fun video(s: Int?, e: Int?, there: Boolean? = null) = Video("v$s-$e", "Episode", null, null, season = s, episode = e, overview = null, available = there)
        val all = EpisodeList.of(listOf(video(0, 1), video(2, 1), video(1, 2), video(1, 1), video(1, 1), video(2, 2, false), video(3, null)))
        assertEquals(listOf("v1-1", "v1-2", "v2-1", "v0-1"), all.map { it.id })
        assertEquals(listOf(1, 2, 0), EpisodeList.seasons(all))
        assertEquals("v1-1", EpisodeList.next(all) { false }?.id)
        assertEquals("v2-1", EpisodeList.next(all) { it == 1 to 2 || it == 0 to 1 }?.id)
        assertEquals("v2-1", EpisodeList.next(all) { true }?.id)
        assertNull(EpisodeList.next(emptyList()) { true })
    }
}
