// Adapted from CRaulD, Nuvio-DirectMux (GPL-3.0). Modified for Nuvio TV.
package com.nuvio.tv.ui.screens.player

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioMergePolicyTest {
    @Test
    fun normalizesOnlyHttpAudioUrls() {
        assertEquals("https://media.example/video.mp4", ExternalAudioMergePolicy.normalizeAudioUrl(" https://media.example/video.mp4 "))
        assertEquals("http://media.example/video.mkv", ExternalAudioMergePolicy.normalizeAudioUrl("http://media.example/video.mkv"))
        assertNull(ExternalAudioMergePolicy.normalizeAudioUrl("file:///sdcard/video.mp4"))
        assertNull(ExternalAudioMergePolicy.normalizeAudioUrl("magnet:?xt=urn:btih:abc"))
        assertNull(ExternalAudioMergePolicy.normalizeAudioUrl(""))
    }

    @Test
    fun mergesOrdinaryProgressiveFilesOnly() {
        assertTrue(ExternalAudioMergePolicy.canMerge("https://cdn.example/movie.mp4", "https://other.example/movie.mp4"))
        assertTrue(ExternalAudioMergePolicy.canMerge("https://cdn.example/movie.mkv?token=1", "https://other.example/audio", "movie.mkv"))
        assertFalse(ExternalAudioMergePolicy.canMerge("https://cdn.example/movie.mp4", "https://cdn.example/movie.mp4"))
        assertFalse(ExternalAudioMergePolicy.canMerge("https://cdn.example/master.m3u8", "https://other.example/audio.mp4"))
        assertFalse(ExternalAudioMergePolicy.canMerge("https://cdn.example/movie.mp4", "https://other.example/audio.m3u8"))
        assertFalse(ExternalAudioMergePolicy.canMerge("https://cdn.example/manifest", "https://other.example/audio.mp4", null, "application/dash+xml"))
        assertFalse(ExternalAudioMergePolicy.canMerge("https://cdn.example/movie.mp4", "https://other.example/audio.mp4", null, null, "hls"))
        assertFalse(ExternalAudioMergePolicy.canMerge("file:///movie.mp4", "https://other.example/audio.mp4"))
        assertFalse(ExternalAudioMergePolicy.canMerge("https://cdn.example/BDMV/movie.mp4", "https://other.example/audio.mp4"))
    }

    @Test
    fun aFileNamedAfterItsBluRayIsAnOrdinaryFile() {
        val video = "https://cdn.example/dl/Movie.2010.2160p.BluRay.REMUX.mkv"
        val audio = "https://other.example/dl/Movie.2010.1080p.BluRay.x264.mkv"
        assertTrue(ExternalAudioMergePolicy.canMerge(video, audio, "Movie.2010.2160p.BluRay.REMUX.mkv"))
    }

    @Test
    fun neverSendsVideoHeadersToAnotherHostWithoutAudioHeaders() {
        val videoHeaders = mapOf("Authorization" to "Bearer secret", "Referer" to "https://cdn.example")
        assertEquals(
            emptyMap<String, String>(),
            ExternalAudioMergePolicy.effectiveAudioHeaders(
                "https://cdn.example/video.mp4",
                "https://other.example/audio.mp4",
                videoHeaders,
                null
            )
        )
        assertEquals(
            mapOf("Authorization" to "Bearer secret", "Referer" to "https://cdn.example"),
            ExternalAudioMergePolicy.effectiveAudioHeaders(
                "https://cdn.example/video.mp4",
                "https://cdn.example/audio.mp4",
                videoHeaders,
                null
            )
        )
        assertEquals(
            mapOf("X-Audio" to "signature"),
            ExternalAudioMergePolicy.effectiveAudioHeaders(
                "https://cdn.example/video.mp4",
                "https://other.example/audio.mp4",
                videoHeaders,
                mapOf("X-Audio" to "signature", "Range" to "bytes=0-")
            )
        )
    }

    @Test
    fun pairKeyIsStableDistinctAndHidesUrls() {
        val first = ExternalAudioMergePolicy.pairKey("https://cdn.example/v.mp4", "https://other.example/a.mp4")
        val same = ExternalAudioMergePolicy.pairKey("https://cdn.example/v.mp4", "https://other.example/a.mp4")
        val otherAudio = ExternalAudioMergePolicy.pairKey("https://cdn.example/v.mp4", "https://other.example/b.mp4")
        val otherVideo = ExternalAudioMergePolicy.pairKey("https://cdn.example/w.mp4", "https://other.example/a.mp4")
        assertNotNull(first)
        assertEquals(first, same)
        assertTrue(first != otherAudio)
        assertTrue(first != otherVideo)
        assertFalse(first!!.contains("cdn.example"))
        assertFalse(first.contains("other.example"))
        assertNull(ExternalAudioMergePolicy.pairKey(null, "https://other.example/a.mp4"))
    }

    @Test
    fun warnsOnlyForClearlyDifferentLengths() {
        assertNull(ExternalAudioMergePolicy.lengthWarning(3_600_000L, 3_597_000L))
        assertNull(ExternalAudioMergePolicy.lengthWarning(0L, 3_600_000L))
        assertNull(ExternalAudioMergePolicy.lengthWarning(3_600_000L, null))
        val shorterAudio = ExternalAudioMergePolicy.lengthWarning(3_600_000L, 2_840_000L)
        assertNotNull(shorterAudio)
        assertTrue(shorterAudio!!.audioShorter)
        assertEquals(760_000L, shorterAudio.differenceMs)
        val longerAudio = ExternalAudioMergePolicy.lengthWarning(3_600_000L, 3_700_000L)
        assertNotNull(longerAudio)
        assertFalse(longerAudio!!.audioShorter)
        assertEquals("12:40", ExternalAudioMergePolicy.formatLengthDifference(760_000L))
        assertEquals("1:00:00", ExternalAudioMergePolicy.formatLengthDifference(3_600_000L))
    }

    @Test
    fun anyErrorRightAfterPickingGoesBackToTheVideosOwnSound() {
        val plain = IOException("video error")
        assertTrue(ExternalAudioMergePolicy.returnsToOwnAudio(plain, 2001, 2_000L))
        assertTrue(ExternalAudioMergePolicy.returnsToOwnAudio(plain, 4003, 600_000L))
        assertTrue(ExternalAudioMergePolicy.returnsToOwnAudio(ExternalAudioException(), 2001, 600_000L))
        assertFalse(ExternalAudioMergePolicy.returnsToOwnAudio(plain, 2001, 600_000L))
    }

    @Test
    fun recognizesOnlyErrorsCausedByTheExternalAudioSource() {
        val marked = IOException("outer", IOException("middle", ExternalAudioException()))
        assertTrue(ExternalAudioMergePolicy.isExternalAudioFailure(marked))
        assertFalse(ExternalAudioMergePolicy.isExternalAudioFailure(IOException("video error")))
        assertFalse(ExternalAudioMergePolicy.isExternalAudioFailure(null))
    }
}
