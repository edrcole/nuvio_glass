package com.nuvio.tv.core.player

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.tv.domain.model.DebridStreamAudioTag
import com.nuvio.tv.domain.model.DebridStreamLanguage
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.domain.model.StreamDebridCacheState
import com.nuvio.tv.domain.model.StreamDebridCacheStatus
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlayBestTest {
    private val gb = 1_000_000_000L
    private val order = listOf("First", "Second")

    @Before fun start() = StreamTroubleStore.clearForTest()
    @After fun stop() = StreamTroubleStore.clearForTest()

    @Test
    fun aClearlyBetterLinkBeatsTheAddonOrder() {
        val small = link("First", "Movie.2024.720p.WEB-DL.x264-RANDOM.mkv")
        val sharp = link("Second", "Movie.2024.1080p.WEB-DL.x264-RANDOM.mkv")
        val links = listOf(small, sharp)
        assertEquals(sharp, PlayBest.pick(links, PlayBest.Choices(addonOrder = order)))
        assertEquals(small, PlayBest.pick(links, PlayBest.Choices(addonOrder = order, strictAddonOrder = true)))
        val uhd = link("Second", "Movie.2024.2160p.WEB-DL.x264-RANDOM.mkv")
        val hd = link("First", "Movie.2024.1080p.WEB-DL.x264-RANDOM.mkv")
        val expected = if (DeviceMatchScore.maxComfortableLines() >= 2160) uhd else hd
        assertEquals(expected, PlayBest.pick(listOf(hd, uhd), PlayBest.Choices(addonOrder = order)))
    }

    @Test
    fun aboutAsGoodKeepsTheAddonOrder() {
        val first = link("First", "Movie.2024.1080p.WEBRip.x264-RANDOM.mkv")
        val second = link("Second", "Movie.2024.1080p.WEB-DL.x264-RANDOM.mkv")
        assertEquals(first, PlayBest.pick(listOf(second, first), PlayBest.Choices(addonOrder = order)))
    }

    @Test
    fun theQueueGoesOnFromThePickWithoutRepeats() {
        val links = (1..14).map { link("First", "Movie.2024.1080p.WEB-DL.x264-GRP$it.mkv") }
        val queue = PlayBest.queue(links, PlayBest.Choices(addonOrder = order))
        assertEquals(10, queue.size)
        assertEquals(queue.size, queue.toSet().size)
        assertEquals(queue.first(), PlayBest.pick(links, PlayBest.Choices(addonOrder = order)))
    }

    @Test
    fun aLinkThatFailedLatelyGoesBehindTheOthers() {
        val best = link("First", "Movie.2024.1080p.WEB-DL.x264-AAA.mkv")
        val other = link("First", "Movie.2024.1080p.WEBRip.x264-BBB.mkv")
        assertEquals(best, PlayBest.pick(listOf(best, other), PlayBest.Choices()))
        StreamTroubleStore.failed(best)
        assertEquals(other, PlayBest.pick(listOf(best, other), PlayBest.Choices()))
        assertEquals("still plays when it is all there is", best, PlayBest.pick(listOf(best), PlayBest.Choices()))
    }

    @Test
    fun aFailedLinkLosesItsPlaceInARankingMadeEarlier() {
        val best = link("First", "Movie.2024.1080p.WEB-DL.x264-AAA.mkv")
        val other = link("Second", "Movie.2024.720p.WEBRip.x264-BBB.mkv")
        val links = listOf(best, other)
        val ranked = StreamListOrder.of(links, null, LowQualityGroups.PUSH_DOWN) { it.badgeMergeKey() }
        val strict = PlayBest.Choices(addonOrder = order, strictAddonOrder = true)
        assertEquals(best, PlayBest.pick(links, strict, ranked))
        StreamTroubleStore.failed(best)
        assertFalse(ranked.covers(links))
        assertEquals(other, PlayBest.pick(links, strict, ranked))
    }

    @Test
    fun aFailedLinkIsKnownAgainUnderANewAddress() {
        val before = link("First", "Movie.2024.1080p.WEB-DL.x264-AAA.mkv")
        StreamTroubleStore.failed(before.copy(url = "https://a.example/token-1"))
        assertTrue(StreamTroubleStore.failedLately(before.copy(url = "https://a.example/token-2")))
        assertFalse(StreamTroubleStore.failedLately(link("First", "Movie.2024.1080p.WEB-DL.x264-BBB.mkv")))
    }

    @Test
    fun anAddonIsJudgedOnlyAfterAFewLinks() {
        assertEquals(0.0, StreamTroubleStore.addonPenaltyOf(StreamTroubleStore.AddonRecord(played = 0.0, failed = 2.0)), 0.0)
        assertEquals(0.0, StreamTroubleStore.addonPenaltyOf(StreamTroubleStore.AddonRecord(played = 9.0, failed = 1.0)), 0.0)
        assertTrue(StreamTroubleStore.addonPenaltyOf(StreamTroubleStore.AddonRecord(played = 2.0, failed = 6.0)) > 0.0)
    }

    @Test
    fun troubleIsForgottenInTime() {
        val now = 1_000_000_000_000L
        val failed = StreamTroubleStore.Trouble(failedAt = now)
        assertTrue(StreamTroubleStore.penaltyOf(failed, now + 1) > 0.0)
        assertEquals(0.0, StreamTroubleStore.penaltyOf(failed, now + StreamTroubleStore.FAILED_FOR_MS), 0.0)
        val buffered = StreamTroubleStore.Trouble(bufferedAt = now)
        assertTrue(StreamTroubleStore.penaltyOf(buffered, now + StreamTroubleStore.FAILED_FOR_MS) > 0.0)
        assertEquals(0.0, StreamTroubleStore.penaltyOf(buffered, now + StreamTroubleStore.BUFFERED_FOR_MS), 0.0)
    }

    @Test
    fun sizesAreJudgedByTheTitlesOwnLength() {
        assertEquals(10.0, DeviceMatchScore.neededMbps(9 * gb, 120)!!, 0.01)
        assertEquals(20.0, DeviceMatchScore.neededMbps(9 * gb, 60)!!, 0.01)
        assertEquals(DeviceMatchScore.neededMbps(9 * gb, 120), DeviceMatchScore.neededMbps(9 * gb, null))
        assertNull("a whole season's size says nothing about one episode", DeviceMatchScore.neededMbps(80 * gb, 45))
        assertEquals(45, PlayBest.runtimeFor(null, isEpisode = true))
        assertEquals(24, PlayBest.runtimeFor(24, isEpisode = true))
        assertNull(PlayBest.runtimeFor(null, isEpisode = false))
    }

    @Test
    fun aLighterLinkIsClearlySmallerAndTheBestOfThose() {
        val current = link("First", "Movie.2024.1080p.BluRay.REMUX.x264-AAA.mkv", 30 * gb)
        val almost = link("First", "Movie.2024.1080p.BluRay.x264-BBB.mkv", 25 * gb)
        val good = link("First", "Movie.2024.1080p.WEB-DL.x264-CCC.mkv", 8 * gb)
        val tiny = link("First", "Movie.2024.480p.WEB-DL.x264-DDD.mkv", gb)
        val unknown = link("First", "Movie.2024.1080p.WEB-DL.x264-EEE.mkv")
        val all = listOf(current, almost, good, tiny, unknown)
        assertEquals(good, PlayBest.lighter(all, PlayBest.Choices(), 30 * gb))
        assertNull(PlayBest.lighter(listOf(current, almost), PlayBest.Choices(), 30 * gb))
        assertNull(PlayBest.lighter(all, PlayBest.Choices(), null))
    }

    @Test
    fun aPageOnlyLinkIsNeverPickedOverAPlayableOne() {
        val page = Stream(
            name = "Movie.2024.1080p.WEB-DL.mkv", title = null, description = null, url = null, ytId = null, infoHash = null,
            fileIdx = null, externalUrl = "https://page.example/x", behaviorHints = null, addonName = "First", addonLogo = null
        )
        val real = link("Second", "Movie.2024.480p.WEB-DL.x264-AAA.mkv")
        assertEquals(real, PlayBest.pick(listOf(page, real), PlayBest.Choices(addonOrder = order, strictAddonOrder = true)))
    }

    @Test
    fun soundThatThisSetupPlaysCountsMost() {
        val soundbar = PlaybackDeviceSupport.Surround(dolby = true, trueHd = false, dts = false)
        val receiver = PlaybackDeviceSupport.Surround(dolby = true, trueHd = true, dts = true)
        val ddAtmos = setOf(DebridStreamAudioTag.ATMOS, DebridStreamAudioTag.DD_PLUS)
        val hdAtmos = setOf(DebridStreamAudioTag.ATMOS, DebridStreamAudioTag.TRUEHD)
        val dts = setOf(DebridStreamAudioTag.DTS_HD_MA)
        fun score(tags: Set<DebridStreamAudioTag>, out: PlaybackDeviceSupport.Surround?) = DeviceMatchScore.audioScore(tags, out)
        assertTrue(score(ddAtmos, soundbar) > score(hdAtmos, soundbar))
        assertTrue(score(hdAtmos, receiver) > score(ddAtmos, receiver))
        assertTrue(score(dts, receiver) > score(dts, soundbar))
        assertEquals(3.0, score(ddAtmos, null), 0.0)
        assertEquals(1.0, score(dts, null), 0.0)
    }

    @Test
    fun aLinkItsAddonStillHasToDownloadGoesLast() {
        val ready = link("First", "Movie.2024.720p.WEB-DL.x264-AAA.mkv").copy(name = "[RD+] Addon 720p")
        val sharp = link("First", "Movie.2024.1080p.WEB-DL.x264-BBB.mkv")
        val marks = listOf("[RD download] Addon 1080p", "[TB⏳] Addon 1080p", "[RD⬇️] Addon 1080p", "Addon 1080p (Not Ready)", "Addon 1080p uncached")
        marks.forEach { name ->
            val waiting = sharp.copy(name = name)
            assertEquals(name, ready, PlayBest.pick(listOf(waiting, ready), PlayBest.Choices()))
            assertEquals("still plays when it is all there is", waiting, PlayBest.pick(listOf(waiting), PlayBest.Choices()))
        }
        val told = sharp.copy(name = "Addon 1080p", description = "Movie 2024\nNot Ready")
        assertEquals(ready, PlayBest.pick(listOf(told, ready), PlayBest.Choices()))
        val cached = sharp.copy(name = "[TB⚡] Addon 1080p")
        assertEquals(cached, PlayBest.pick(listOf(cached, ready), PlayBest.Choices()))
    }

    @Test
    fun aLinkCheckedAsNotReadyGoesAfterOneThatPlaysNow() {
        fun known(link: Stream, state: StreamDebridCacheState) =
            link.copy(debridCacheStatus = StreamDebridCacheStatus(providerId = "x", providerName = "X", state = state))
        val sharp = known(link("First", "Movie.2024.2160p.WEB-DL.HEVC-AAA.mkv"), StreamDebridCacheState.NOT_CACHED)
        val ready = known(link("First", "Movie.2024.720p.WEB-DL.x264-BBB.mkv"), StreamDebridCacheState.CACHED)
        assertEquals(ready, PlayBest.pick(listOf(sharp, ready), PlayBest.Choices()))
        assertEquals("still plays when it is all there is", sharp, PlayBest.pick(listOf(sharp), PlayBest.Choices()))
        // A ready one the rules leave out doesn't come back for it.
        val rules = QualityRules.DEFAULT.copy(excludedLanguages = listOf(DebridStreamLanguage.IT))
        val unwanted = known(link("First", "Movie.2024.iTALiAN.720p.WEB-DL.x264-CCC.mkv"), StreamDebridCacheState.CACHED)
        assertEquals(sharp, PlayBest.pick(listOf(unwanted, sharp), PlayBest.Choices(rules = rules)))
    }

    @Test
    fun aLinkInOnlyAnotherLanguageGoesBehind() {
        val english = PlayBest.Choices(audioLanguages = setOf(DebridStreamLanguage.EN))
        val italian = link("First", "Movie.2024.iTALiAN.1080p.WEB-DL.x264-AAA.mkv")
        val plain = link("First", "Movie.2024.1080p.HDTV.x264-BBB.mkv")
        assertEquals(italian, PlayBest.pick(listOf(italian, plain), PlayBest.Choices()))
        assertEquals(plain, PlayBest.pick(listOf(italian, plain), english))
        assertEquals("still plays when it is all there is", italian, PlayBest.pick(listOf(italian), english))
        val both = link("First", "Movie.2024.iTALiAN.ENGLiSH.1080p.WEB-DL.x264-CCC.mkv")
        assertEquals(both, PlayBest.pick(listOf(plain, both), english))
        // A language in the rules is the one that counts.
        val rules = QualityRules.DEFAULT.copy(preferredLanguages = listOf(DebridStreamLanguage.IT))
        assertEquals(italian, PlayBest.pick(listOf(plain, italian), english.copy(rules = rules)))
    }

    @Test
    fun theAudioSettingsSayWhatIsListenedTo() {
        assertEquals(setOf(DebridStreamLanguage.EN), PlayBest.audioLanguages("device", null, device = "en"))
        assertEquals(setOf(DebridStreamLanguage.FR, DebridStreamLanguage.EN), PlayBest.audioLanguages("fr", "en", device = "de"))
        assertEquals(setOf(DebridStreamLanguage.ES, DebridStreamLanguage.LA), PlayBest.audioLanguages("es", null))
        listOf("default", "original", "xx").forEach { assertEquals(it, emptySet<DebridStreamLanguage>(), PlayBest.audioLanguages(it, "en")) }
    }

    @Test
    fun onlyAKnownLackOfSpeedMakesALinkTooHeavy() {
        assertTrue(DeviceMatchScore.isTooHeavy(60.0, 30.0))
        assertFalse(DeviceMatchScore.isTooHeavy(20.0, 30.0))
        assertFalse(DeviceMatchScore.isTooHeavy(null, 30.0))
        assertFalse(DeviceMatchScore.isTooHeavy(60.0, null))
    }

    @Test
    fun aLinkTooHeavyForTheConnectionGoesAfterTheOnesThatFit() {
        val context = speeds("Slow" to 30f)
        StreamThroughputStore.init(context)
        try {
            val heavy = link("Slow", "Movie.2024.1080p.BluRay.REMUX.x264-AAA.mkv", 54 * gb)
            val fits = link("Slow", "Movie.2024.720p.WEB-DL.x264-BBB.mkv", 4 * gb)
            val rough = link("Slow", "Movie.2024.720p.HDCAM.x264-CCC.mkv", 2 * gb)
            assertEquals(listOf(fits, heavy), PlayBest.queue(listOf(heavy, fits), PlayBest.Choices()))
            assertEquals("nothing else worth watching", heavy, PlayBest.pick(listOf(rough, heavy), PlayBest.Choices()))
        } finally {
            StreamThroughputStore.init(speeds())
        }
    }

    @Test
    fun aCinemaRecordingIsKnownByAllItsNames() {
        val real = link("First", "Movie.2024.480p.WEB-DL.x264-AAA.mkv")
        listOf("CAM", "HDCAM", "CAMRip", "HDTS", "HD-TS", "TELESYNC", "HDTC", "DVDSCR").forEach { name ->
            val rough = link("First", "Movie.2024.1080p.$name.x264-BBB.mkv")
            assertEquals(name, real, PlayBest.pick(listOf(rough, real), PlayBest.Choices()))
        }
    }

    @Test
    fun theDeadFileIsKnownInAnotherListing() {
        val other = link("Second", "Movie.2024.1080p.WEB-DL.x264-AAA.mkv")
        assertTrue(PlayBest.isSameFile(other, "movie.2024.1080p.web-dl.x264-aaa.mkv"))
        assertFalse(PlayBest.isSameFile(other, "Movie.2024.1080p.WEB-DL.x264-BBB.mkv"))
        assertFalse(PlayBest.isSameFile(other, null))
    }

    @Test
    fun anUncheckedLinkIsNotGreat() {
        assertFalse(PlayBest.isGreat(link("First", "Movie.2024.2160p.WEB-DL.HEVC-AAA.mkv", 10 * gb), PlayBest.Choices()))
    }

    /** What was measured on this TV, without a real one. */
    private fun speeds(vararg known: Pair<String, Float>): Context {
        val saved = mockk<SharedPreferences> {
            every { contains(any()) } returns false
            known.forEach { (addon, mbps) ->
                every { contains("mbps:$addon") } returns true
                every { getFloat("mbps:$addon", any()) } returns mbps
            }
        }
        return mockk { every { applicationContext } returns this@mockk; every { getSharedPreferences(any(), any()) } returns saved }
    }

    private fun link(addon: String, file: String, size: Long? = null) = Stream(
        name = file, title = null, description = null, url = "https://cdn.example/$addon/$file", ytId = null, infoHash = null,
        fileIdx = null, externalUrl = null,
        behaviorHints = StreamBehaviorHints(notWebReady = null, bingeGroup = null, countryWhitelist = null, proxyHeaders = null, filename = file, videoSize = size),
        addonName = addon, addonLogo = null
    )
}
