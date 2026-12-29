package com.nuvio.tv.music

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicSilentStreamTest {
    private fun group(mime: String, support: Int) = Tracks.Group(
        TrackGroup(Format.Builder().setSampleMimeType(mime).build()), false, intArrayOf(support), booleanArrayOf(false)
    )

    @Test
    fun `a sound the device has no decoder for is noticed`() {
        assertTrue(hasUnplayableSound(Tracks(listOf(group("audio/flac", C.FORMAT_UNSUPPORTED_SUBTYPE)))))
        assertTrue(hasUnplayableSound(Tracks(listOf(group("video/avc", C.FORMAT_HANDLED)))))
    }

    @Test
    fun `a playable sound, or nothing loaded yet, is left alone`() {
        assertFalse(hasUnplayableSound(Tracks(listOf(group("audio/flac", C.FORMAT_HANDLED)))))
        assertFalse(hasUnplayableSound(Tracks(listOf(group("video/avc", C.FORMAT_HANDLED), group("audio/mp4a-latm", C.FORMAT_HANDLED)))))
        assertFalse(hasUnplayableSound(Tracks.EMPTY))
    }
}
