package com.nuvio.tv.livetv.model

import com.nuvio.tv.livetv.ui.buildUi
import com.nuvio.tv.livetv.ui.hasHeadings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class GroupCategoryTest {
    private fun channel(key: String, source: String, group: String, number: Int) =
        LiveChannel(key, source, "Playlist $source", key, null, null, null, "$source/$group", group, number, "https://example.test/$key")

    private val channels = listOf(
        channel("a", "p1", "US | Sports", 1), channel("b", "p1", "Movies HD", 2),
        channel("c", "p2", "Deportes", 3), channel("d", "p2", "Local", 4), channel("e", "p2", "Kids Movies", 5)
    )
    private fun ui(look: LiveLook, group: String? = null) =
        buildUi(channels, LiveUserState(), LiveTvSettings(look = look), group, "", true)

    @Test fun `names say the category in several languages`() {
        fun c(s: String) = GroupCategory.named(s)
        assertEquals(GroupCategory.SPORTS, c("UK| SPORT FHD"))
        assertEquals(GroupCategory.SPORTS, c("Deportes"))
        assertEquals(GroupCategory.SPORTS, c("Sports News"))
        assertEquals(GroupCategory.KIDS, c("Kids Movies"))
        assertEquals(GroupCategory.NEWS, c("Wiadomo\u015bci"))
        assertEquals(GroupCategory.MOVIES, c("FR - Films"))
        assertEquals(GroupCategory.SPORTS, c("AR \u0627\u0644\u0631\u064a\u0627\u0636\u0629"))
        assertEquals(GroupCategory.GENERAL, c("Transport"))
        assertEquals(GroupCategory.GENERAL, c("UK"))
    }

    @Test fun `groups of every playlist come together, with an entry for all of them`() {
        val u = ui(LiveLook(byCategory = true))
        val rows = u.groups.filter { it.category != null }
        assertEquals(listOf("cat:SPORTS", "p1/US | Sports", "p2/Deportes", "p1/Movies HD", "p2/Kids Movies", "p2/Local"), rows.map { it.id })
        assertEquals(2, rows.first().count)
        assertTrue(u.groups.hasHeadings(false))
        assertFalse(u.orderableGroupIds.any(GroupCategory::isKey))
        assertEquals(listOf("a", "c"), ui(LiveLook(byCategory = true), "cat:SPORTS").channels.map { it.key })
        assertTrue(ui(LiveLook()).groups.none { it.category != null })
    }

    @Test fun `a picked category wins and survives saving`() {
        val look = LiveLook(byCategory = true).withGroupCategory("p2/Local", GroupCategory.SPORTS)
        val back = LiveLook.decode(look.encode())
        assertEquals(look, back)
        assertEquals(listOf("a", "c", "d"), ui(back, "cat:SPORTS").channels.map { it.key })
        assertEquals(emptyMap<String, String>(), back.withGroupCategory("p2/Local", null).groupCategories)
    }
}
