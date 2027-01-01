package com.nuvio.tv.livetv.data

import android.app.Application
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [34])
class ChannelAudioLanguageTest {
    private val episode = SeriesEpisode(
        videoId = "tt1:1:1", season = 1, episode = 1, title = "Pilot", durationMs = 3_600_000L,
        parentType = "series", parentId = "tt1", parentTitle = "Show"
    )

    private fun stream(label: String, path: String, addon: String = "A"): Stream = Stream(
        name = label,
        title = label,
        description = label,
        url = "https://streams.test$path",
        ytId = null,
        infoHash = null,
        fileIdx = null,
        externalUrl = null,
        behaviorHints = null,
        addonName = addon,
        addonLogo = null
    )

    @Test
    fun oldJsonStaysAsIsAndLanguageIsWrittenOnlyWhenUsed() {
        val old = JSONObject()
            .put("own", true)
            .put("order", org.json.JSONArray(listOf("A")))
            .put("height", 1080)
        val sources = ChannelSources.fromJson(old)
        assertNull(sources.audioLanguageFor(episode))
        val oldOut = sources.toJson()
        assertFalse(oldOut.has("audio"))
        assertFalse(oldOut.has("audioByTitle"))

        val withChannel = sources.withAudioLanguage("fr")
        assertEquals("fr", withChannel.audioLanguageFor(episode))
        assertEquals("fr", withChannel.toJson().getString("audio"))
        val withTitle = withChannel
            .withTitleAudioLanguage("series:tt1", "de")
            .withTitleAudioLanguage("series:other", "original")
        val restored = ChannelSources.fromJson(withTitle.toJson())
        assertEquals("de", restored.audioLanguageFor(episode))
        assertEquals("original", restored.titleAudioLanguage("series:other"))
        assertNull(restored.audioLanguageFor("series:other"))
        assertEquals("fr", restored.audioLanguageFor("series:new"))

        val cleared = restored.withTitleAudioLanguage("series:tt1", null)
        assertNull(cleared.titleAudioLanguage("series:tt1"))
        assertEquals("fr", cleared.audioLanguageFor(episode))
    }

    @Test
    fun matchingLanguageRanksHigherAndRanksReturnsTrue() {
        val french = stream("French 1080p", "/fr", "B")
        val english = stream("English 1080p", "/en", "A")
        val rules = ChannelSources(own = true, order = listOf("A", "B"), audioLanguage = "fr")
        assertTrue(rules.ranks(episode))
        assertTrue(rules.rank(episode, french) < rules.rank(episode, english))
        assertTrue(ChannelSources(audioLanguage = "fr").ranks(episode))
        // A title override beats the channel setting, including a deliberate Original language override.
        assertEquals("de", rules.withTitleAudioLanguage("series:tt1", "de").audioLanguageFor(episode))
        val original = rules.withTitleAudioLanguage("series:tt1", ChannelSources.AUDIO_ORIGINAL)
        assertNull(original.audioLanguageFor(episode))
        assertFalse(ChannelSources(audioLanguage = "fr").withTitleAudioLanguage("series:tt1", ChannelSources.AUDIO_ORIGINAL).ranks(episode))
    }

    @Test
    fun pickedReleaseWinsOverLanguageRanking() = runBlocking {
        val french = stream("French 2160p", "/fr", "B")
        val picked = stream("English 720p", "/en", "A")
        val pin = ChannelSources.pinOf(picked)
        val rules = ChannelSources(
            own = true,
            order = listOf("B", "A"),
            pins = mapOf("series:tt1" to pin),
            audioLanguage = "fr"
        )
        val links = SeriesChannels.playableLinks(
            listOf(AddonStreams("Test", null, listOf(french, picked))),
            episode, 0, null, sources = rules
        )
        assertEquals("/en", links.first().url.substringAfter("streams.test"))
    }

    @Test
    fun missingLanguageTriesASourceThenFallsBackOrSkips() {
        assertEquals(AudioLanguageFallbackAction.TRY_ANOTHER, SeriesAudioFallback.action(1, skipWhenNone = false))
        assertEquals(AudioLanguageFallbackAction.TRY_ANOTHER, SeriesAudioFallback.action(2, skipWhenNone = true))
        assertEquals(AudioLanguageFallbackAction.FALLBACK_BEST, SeriesAudioFallback.action(3, skipWhenNone = false))
        assertEquals(AudioLanguageFallbackAction.SKIP, SeriesAudioFallback.action(3, skipWhenNone = true))
    }

    @Test
    fun languageNameAliasesMatchTracksAndReleases() {
        assertTrue(com.nuvio.tv.core.debrid.DirectDebridStreamFilter.streamMatchesLanguage(stream("Movie FRE 1080p", "/x"), "fr"))
        assertTrue(com.nuvio.tv.core.debrid.DirectDebridStreamFilter.textMatchesLanguage("French 5.1", "fr"))
        assertFalse(com.nuvio.tv.core.debrid.DirectDebridStreamFilter.streamMatchesLanguage(stream("Movie GER 1080p", "/y"), "fr"))
    }
}
