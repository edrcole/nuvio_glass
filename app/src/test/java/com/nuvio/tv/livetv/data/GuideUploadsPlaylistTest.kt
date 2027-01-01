package com.nuvio.tv.livetv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.util.zip.GZIPInputStream

class GuideUploadsPlaylistTest {
    private fun send(text: String, playlist: Boolean, id: String = "a-1"): String? {
        GuideUploads.init(Files.createTempDirectory("uploads").toFile())
        val bytes = text.toByteArray()
        return GuideUploads.receive(ByteArrayInputStream(bytes), bytes.size.toLong(), id, playlist)
    }

    @Test fun aPlaylistFileIsKept_andANewerOneTakesItsPlace() {
        assertEquals("a-1", send("#EXTM3U\n#EXTINF:-1,One\nhttp://host/1", true))
        assertEquals("a-1", send("\uFEFF#EXTINF:-1,Two\nhttp://host/2", true))
        val kept = GZIPInputStream(GuideUploads.pending("a-1")!!.inputStream()).bufferedReader().readText()
        assertEquals("http://host/2", kept.lines().last())
    }

    @Test fun aFileOfTheOtherKindIsRefused() {
        assertNull(send("<html>Sign in</html>", true, "b-1"))
        assertNull(send("<tv></tv>", true, "b-2"))
        assertNull(send("#EXTM3U", false, "b-3"))
        assertNotNull(send("<tv></tv>", false, "b-4"))
        assertNull(GuideUploads.pending("b-1"))
    }
}
