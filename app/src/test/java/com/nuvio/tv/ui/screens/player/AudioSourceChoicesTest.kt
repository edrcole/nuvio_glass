package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.ui.screens.player.audiosync.SoundMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class AudioSourceChoicesTest {
    private fun stream(name: String, text: String, url: String? = "https://example.com/${text.hashCode()}.mkv", hash: String? = null) = Stream(
        name = name, title = null, description = text, url = url, ytId = null, infoHash = hash, fileIdx = null, externalUrl = null,
        behaviorHints = StreamBehaviorHints(null, null, null, null, filename = text), addonName = name, addonLogo = null
    )

    private val video = listOf("The.Film.2021.1080p.BluRay.x264-GRP.mkv")

    @Test fun `each source says its languages and what it is`() {
        val list = AudioSourceChoices.of(
            listOf(
                stream("One", "The.Film.2021.1080p.WEB-DL.DDP2.0.FRENCH-ABC.mkv"),
                stream("Two", "The.Film.2021.1080p.BluRay.DTS.5.1.FRENCH.ENGLISH.x264-XYZ.mkv 11 GB")
            ), "https://example.com/video.mkv", video
        ).list
        // The Blu-ray one was made from the same release, so it comes first.
        assertEquals(listOf(true, false), list.map { it.sameVersion })
        assertEquals(setOf("English", "French"), list[0].languages.toSet())
        assertEquals("5.1, 11 GB, 1080p Blu-ray, Two", list[0].detail)
        assertEquals("Stereo, 1080p WEB, One", list[1].detail)
    }

    @Test fun `a few of each kind of sound, the same version first and then the smallest`() {
        val sizes = listOf(40, 9, 22, 14, 30)
        val all = AudioSourceChoices.of(
            sizes.map { stream("S$it", "The.Film.2021.1080p.BluRay.DDP5.1.ENGLISH-A$it.mkv $it GB") } +
                stream("Big", "The.Film.2021.2160p.BluRay.REMUX.TrueHD.7.1.Atmos.ENGLISH-B.mkv 60 GB") +
                stream("Small", "The.Film.2021.1080p.WEB-DL.DDP5.1.ENGLISH-C.mkv 3 GB"),
            null, video
        )
        assertEquals(listOf("S9", "S14", "S22", "S30", "S40", "Big", "Small"), all.list.map { it.stream.name })
        // The large one stays: nothing smaller has its sound.
        assertEquals(listOf("S9", "S14", "S22", "Big"), AudioSourceChoices.fewOfEach(all.list).map { it.stream.name })
        val last = all.list[4].key
        assertTrue(AudioSourceChoices.fewOfEach(all.list, setOf(last)).any { it.key == last })
        assertEquals(listOf("Big"), all.matching("English", setOf(AudioSourceFilter.LOSSLESS)).map { it.stream.name })
        assertEquals(6, all.matching(null, setOf(AudioSourceFilter.SURROUND)).size)
        assertFalse(AudioSourceFilter.STEREO in all.filters)
    }

    @Test fun `subtitle languages are not the sound's, and flags are read`() {
        fun languages(text: String) = AudioSourceChoices.of(
            listOf(stream("One", "The.Film.2021.1080p.mkv").copy(description = text)), null, video
        ).list.single().languages.toSet()
        assertEquals(setOf("English"), languages("Audio: English\nSubs: French, Hindi, Spanish"))
        assertEquals(setOf("French", "English"), languages("Subtitles: Hindi | Audio: French, English"))
        assertEquals(setOf("French", "English"), languages("\uD83C\uDDEC\uD83C\uDDE7 / \uD83C\uDDEB\uD83C\uDDF7"))
        assertEquals(setOf("Hindi", "English"), languages("The Film Hindi English ESub 1080p"))
    }

    @Test fun `the sound plays in the language it was picked for`() {
        fun track(index: Int, language: String?, name: String = "", on: Boolean = false) =
            TrackInfo(index = index, name = name, language = language, isSelected = on, isExternalAudio = true)
        val tracks = listOf(track(1, "en", on = true), track(2, "fre"), track(3, "hin"), track(4, "es", "Latino"), track(5, "es"))
        fun picked(vararg languages: String, heard: String? = "en") = AudioSourceChoices.trackFor(tracks, languages.toList(), heard)?.index
        assertEquals(2, picked("French"))
        assertEquals(3, picked("Hindi"))
        assertEquals(4, picked("Latino"))
        // Picked from the whole list: the language that was on, if the source says it has it.
        assertEquals(1, picked("French", "English"))
        assertEquals(2, picked("French", "Hindi"))
        assertEquals(1, picked())
        assertEquals(null, AudioSourceChoices.missing(tracks, listOf("French")))
        assertEquals(listOf("English"), AudioSourceChoices.missing(tracks.take(1), listOf("French"))!!.has)
        assertEquals(listOf("French"), AudioSourceChoices.missing(tracks.take(1), listOf("French", "English"))!!.languages)
        // One track without a name can be French, but not French and English.
        assertEquals(null, AudioSourceChoices.missing(listOf(track(1, null)), listOf("French")))
        val both = AudioSourceChoices.missing(listOf(track(1, null)), listOf("French", "English"))!!
        assertEquals(listOf("French", "English"), both.languages)
        assertEquals(emptyList<String>(), both.has)
    }

    @Test fun `only one kind of sound can be on`() {
        val on = AudioSourceFilter.ATMOS.pressed(setOf(AudioSourceFilter.STEREO, AudioSourceFilter.LOSSLESS))
        assertEquals(setOf(AudioSourceFilter.ATMOS, AudioSourceFilter.LOSSLESS), on)
        assertEquals(setOf(AudioSourceFilter.LOSSLESS), AudioSourceFilter.ATMOS.pressed(on))
    }

    @Test fun `a longer cut is not the same version`() {
        val choice = AudioSourceChoices.of(listOf(stream("One", "The.Film.2021.EXTENDED.1080p.BluRay.x264-GRP.mkv")), null, video).list.single()
        assertFalse(choice.sameVersion)
    }

    @Test fun `torrents and live streams are left out and counted, the video itself is just skipped`() {
        val choices = AudioSourceChoices.of(
            listOf(
                stream("One", "The.Film.1080p.mkv", url = "https://example.com/video.mkv"),
                stream("One", "The.Film.720p.mkv", url = null, hash = "abc"),
                stream("One", "The.Film.live", url = "https://example.com/live/index.m3u8"),
                stream("One", "The.Film.2021.BluRay.mkv", url = "https://example.com/The.Film.BluRay.mkv")
            ), "https://example.com/video.mkv", video
        )
        assertEquals(1, choices.list.size)
        assertEquals(2, choices.leftOut)
    }

    @Test fun `automatic sync stays inside the film and works out the move`() {
        for ((at, long) in listOf(0L to 7_200_000L, 3_600_000L to 7_200_000L, 7_190_000L to 7_200_000L, 5_000L to 60_000L, 5_000L to 0L)) {
            for (window in SoundWindow.plan(at, long)) {
                assertTrue(window.fromMs >= 0 && window.otherFromMs >= 0)
                if (long > 90_000) assertTrue(window.fromMs + window.lengthMs <= long)
            }
        }
        // Found 6.35 s into a stretch that began 6 s early: it is 350 ms late, so it moves back.
        val window = SoundWindow(100_000, 30_000, 6_000)
        assertEquals(-350, SoundWindow.delayMs(window, SoundMatch.Result(635.0, 20.0, 0.1)))
        // At the very start there is no room before it.
        assertEquals(0, SoundWindow.delayMs(SoundWindow(0, 30_000, 6_000), SoundMatch.Result(0.0, 20.0, 0.1)))
    }
}
