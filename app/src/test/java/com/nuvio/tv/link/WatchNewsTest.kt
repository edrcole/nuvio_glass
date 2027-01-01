package com.nuvio.tv.link

import com.nuvio.one.link.Playing
import com.nuvio.one.link.Sound
import com.nuvio.one.link.State
import com.nuvio.tv.link.WatchRemote.Companion.isNews
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchNewsTest {
    private fun state(pos: Long, paused: Boolean = false, speed: Float = 1f) =
        State("TV", Playing("a", "movie", "Film", pos = pos, length = 100_000, paused = paused, speed = speed))

    @Test fun `playing on is not news, the watch counts along`() {
        assertFalse(isNews(state(10_000), state(17_000), 7_000))
        assertFalse(isNews(state(10_000, speed = 2f), state(24_000, speed = 2f), 7_000))
        assertFalse(isNews(state(10_000, paused = true), state(10_000, paused = true), 20_000))
    }

    @Test fun `a jump, a pause, new sound or another title is`() {
        assertTrue(isNews(null, state(0), 0))
        assertTrue(isNews(state(10_000), state(40_000), 700))
        assertTrue(isNews(state(10_000), state(10_700, paused = true), 700))
        assertTrue(isNews(state(10_000), state(10_700).copy(sound = Sound("tv", 3, 15)), 700))
        assertTrue(isNews(state(10_000), State("TV"), 700))
    }

    @org.junit.Test fun `the watch gets the add-ons' subtitles too, the viewer's language first`() {
        fun sub(id: String, lang: String) = com.nuvio.tv.domain.model.Subtitle(id, "https://example.com/$id", lang, "Subs", null)
        val own = listOf(com.nuvio.tv.ui.screens.player.TrackInfo(index = 0, name = "English SDH", language = "en"))
        val found = listOf(sub("a", "fr"), sub("b", "en"), sub("c", "en"))
        val list = watchSubtitles(own, 0, found, found[2], listOf("en"), "None") { "s" + it.id }
        org.junit.Assert.assertEquals(listOf("-1", "0", "sb", "sc", "sa"), list.map { it.id })
        org.junit.Assert.assertEquals(listOf("sc"), list.filter { it.on }.map { it.id })
        org.junit.Assert.assertTrue(list.map { it.name }.distinct().size == list.size && list.none { "example.com" in it.name + it.id })
        org.junit.Assert.assertEquals("-1", watchSubtitles(emptyList(), -1, found, null, emptyList(), "None") { "s" + it.id }.single { it.on }.id)
    }
}
