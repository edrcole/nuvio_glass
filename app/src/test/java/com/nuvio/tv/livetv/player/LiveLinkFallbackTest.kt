package com.nuvio.tv.livetv.player

import android.net.Uri
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.XtreamBackupHosts
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The login link plays first; the provider's direct link is only for playlists that refuse it. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class LiveLinkFallbackTest {
    private val source = "fallback-" + System.nanoTime()
    private val login = "https://tv.example/live/u/p/7.ts"
    private val direct = "https://cdn.example/play?id=7&token=a%2Fb"

    private fun channel(id: Int = 7) = LiveChannel(
        key = "$source|$id", sourceId = source, sourceName = "Test", name = "Channel $id", tvgId = null, tvgName = null,
        logo = null, groupId = "g", group = "g", number = id, url = "https://tv.example/live/u/p/$id.ts",
    )

    private fun refused(url: String, code: Int) = java.io.IOException(HttpDataSource.InvalidResponseCodeException(
        code, null, null, emptyMap(), DataSpec(Uri.parse(url)), ByteArray(0)))

    @Before fun setup() {
        LiveStreamFormats.autoFormatSources = { setOf(source) }
        LiveStreamFormats.directLinks = { if (it == source) mapOf("7" to direct, "8" to "$direct&n=8") else emptyMap() }
    }

    @After fun clear() {
        LiveStreamFormats.autoFormatSources = { emptySet() }
        LiveStreamFormats.directLinks = { emptyMap() }
    }

    @Test fun `the login link is used until it is refused`() {
        assertEquals(login, LiveStreamFormats.linkFor(channel()))
        assertTrue(LiveStreamFormats.mayHaveDirect(channel(), login, refused(login, 403)))
        assertFalse(LiveStreamFormats.mayHaveDirect(channel(), login, refused(login, 502)))
        assertFalse(LiveStreamFormats.mayHaveDirect(channel(), direct, refused(direct, 403)))
        assertEquals(direct, LiveStreamFormats.directLinkFor(channel()))
        assertNull(LiveStreamFormats.directLinkFor(channel(9)))
    }

    @Test fun `a stream format chosen by hand never uses the direct link`() {
        LiveStreamFormats.autoFormatSources = { emptySet() }
        assertFalse(LiveStreamFormats.mayHaveDirect(channel(), login, refused(login, 403)))
    }

    @Test fun `a playlist that only answers direct links keeps using them until one is refused`() {
        LiveStreamFormats.directLinkFor(channel())
        LiveStreamFormats.played(channel(), direct)
        assertEquals("$direct&n=8", LiveStreamFormats.linkFor(channel(8)))
        LiveStreamFormats.directRefused(channel(8), "$direct&n=8")
        assertEquals("https://tv.example/live/u/p/8.ts", LiveStreamFormats.linkFor(channel(8)))
    }

    @Test fun `one refused channel does not move a working playlist to direct links`() {
        LiveStreamFormats.played(channel(8), "https://tv.example/live/u/p/8.ts")
        LiveStreamFormats.directLinkFor(channel())
        LiveStreamFormats.played(channel(), direct)
        assertEquals(login, LiveStreamFormats.linkFor(channel()))
    }

    @Test fun `a playlist answer is remembered, and dropped when HLS does not work either`() {
        val key = channel().key
        assertNull(LiveStreamFormats.knownMime(key, login))
        assertTrue(LiveStreamFormats.takePlaylistAnswer(key, login))
        assertFalse(LiveStreamFormats.takePlaylistAnswer(key, login))
        assertEquals(MimeTypes.APPLICATION_M3U8, LiveStreamFormats.knownMime(key, login))
        LiveStreamFormats.readAsPlainTs(key)
        assertEquals(MimeTypes.VIDEO_MP2T, LiveStreamFormats.knownMime(key, login))
        assertFalse(LiveStreamFormats.mayBePlaylist(key, login))
    }

    @Test fun `backup servers are checked as they are typed`() {
        assertEquals(listOf("https://b.example", "http://c.example:8080"),
            XtreamBackupHosts.parse("https://b.example, http://c.example:8080, http://a.example", "a.example"))
        assertEquals(emptyList<String>(), XtreamBackupHosts.parse("", "a.example"))
        assertNull(XtreamBackupHosts.parse("http://b.example/?u=1", "a.example"))
        assertNull(XtreamBackupHosts.parse("a1,a2,a3,a4,a5,a6", "a.example"))
    }
}
