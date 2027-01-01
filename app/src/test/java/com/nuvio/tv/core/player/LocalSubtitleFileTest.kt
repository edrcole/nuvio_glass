package com.nuvio.tv.core.player

import android.net.Uri
import com.nuvio.tv.ui.screens.player.autosync.AutoSyncSubtitleHttp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class LocalSubtitleFileTest {
    @get:Rule val folder = TemporaryFolder()
    private val text = "1\n00:00:01,000 --> 00:00:02,000\nHello\n"

    @Test fun `a subtitle saved with a download is read, also with spaces and signs in its name`() {
        val file = folder.newFile("A Film (2017) #1 50%.en.srt").apply { writeText(text) }
        val url = Uri.fromFile(file).toString()
        assertTrue(LocalSubtitleFile.isLocal(url))
        assertEquals(text, LocalSubtitleFile.read(url, "en"))
        assertEquals(text, runBlocking { AutoSyncSubtitleHttp.get(url, emptyMap(), 10_000) }.body)
        assertFalse(LocalSubtitleFile.isLocal("https://example.com/file.srt"))
    }

    @Test(expected = IOException::class) fun `one that is gone fails`() {
        LocalSubtitleFile.read("file:///nowhere/a.srt", null)
    }
}
