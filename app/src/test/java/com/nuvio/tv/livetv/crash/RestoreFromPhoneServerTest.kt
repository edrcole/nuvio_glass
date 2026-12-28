package com.nuvio.tv.livetv.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class RestoreFromPhoneServerTest {
    private val texts = RestoreFromPhoneServer.Texts(
        "en", false, "Backup", "Connected", "Restore", "Pick", "Choose", "%1\$s", "Send", "Private",
        "Sending", "Received", "Too large", "Unreachable", "Nothing", "Same Wi-Fi"
    )
    private val save = RestoreFromPhoneServer.Save("Save", "Saves it", "Save file", { "backup.json" }, { "{\"n\":\"é\"}" })

    private fun call(url: String, body: String? = null): Pair<HttpURLConnection, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
        val text = (if (c.responseCode < 400) c.inputStream else c.errorStream).use { it.readBytes().toString(Charsets.UTF_8) }
        return c to text
    }

    @Test fun `the phone can save a file and send one back`() {
        val got = mutableListOf<String>()
        val h = RestoreFromPhoneServer.start(texts, "#FFFFFF", save) { body ->
            if (body == "bad") throw RestoreFromPhoneServer.Refused("Not a backup")
            got += body; "Check your TV"
        }
        assumeTrue("needs a home network", h != null)
        try {
            val page = call(h!!.url).second
            assertTrue(page.contains("Save file") && page.contains("/backup\" download"))
            val (file, text) = call(h.url + "/backup")
            assertEquals("attachment; filename=\"backup.json\"", file.getHeaderField("Content-Disposition"))
            assertEquals("{\"n\":\"é\"}", text)
            assertEquals("{\"ok\":true,\"message\":\"Check your TV\"}", call(h.url + "/restore", text).second)
            assertEquals("{\"ok\":false,\"message\":\"Not a backup\"}", call(h.url + "/restore", "bad").second)
            assertEquals(listOf(text), got)
            assertEquals(404, call(h.url.substringBeforeLast('/') + "/wrong/backup").first.responseCode)
        } finally { h?.stop() }
    }

    @Test fun `without a save part there is nothing to download`() {
        val h = RestoreFromPhoneServer.start(texts, "#FFFFFF") { "ok" }
        assumeTrue("needs a home network", h != null)
        try {
            assertFalse(call(h!!.url).second.contains("/backup"))
            assertEquals(404, call(h.url + "/backup").first.responseCode)
        } finally { h?.stop() }
    }
}
