package com.nuvio.tv.link

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [35], application = android.app.Application::class)
class SentTitleTest {
    private fun title() = JSONObject().put("t", "webPlay").put("id", "tt1").put("type", "series").put("video", "tt1:2:3").put("name", "A Show")

    @Test fun `an episode sent by the phone opens with what it needs to play`() {
        val sent = SentTitle.read(title().put("season", 2).put("episode", 3).put("episodeName", "Third"))!!
        val intent = sent.intent(null)
        assertEquals("tt1", intent.getStringExtra("contentId"))
        assertEquals("tt1:2:3", intent.getStringExtra("videoId"))
        assertEquals(2, intent.getIntExtra("season", -1))
        assertEquals(3, intent.getIntExtra("episode", -1))
        assertEquals("Third", intent.getStringExtra("episodeTitle"))
    }

    @Test fun `a movie has no episode`() {
        val intent = SentTitle.read(title().put("type", "movie"))!!.intent(null)
        assertFalse(intent.hasExtra("season"))
    }

    @Test fun `half a title and addresses are left alone`() {
        assertNull(SentTitle.read(title().put("video", " ")))
        assertNull(SentTitle.read(JSONObject()))
        assertNull(SentTitle.read(title().put("id", "https://example.com/a")))
        assertNull(SentTitle.read(title().put("name", "a".repeat(301))))
    }
}
