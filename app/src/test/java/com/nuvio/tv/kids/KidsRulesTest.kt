package com.nuvio.tv.kids

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class KidsRulesTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun `rules come back as they were saved`() {
        val r = KidsRules(
            on = true, pin = KidsProfiles.seal("1234"), recovery = "a:b", ratings = setOf("G", "TV-Y"), hideUnrated = false,
            live = setOf("p1|a", "p1|b"), tube = listOf(KidsTubeChannel("UC1", "Crafts", null), KidsTubeChannel("UC2", "Songs", "https://x/y.jpg")),
            roads = mapOf("toy" to KidsRoad("Toy", setOf("tt1", "tmdb:movie:5"))), titles = mapOf("Film" to setOf("tt9"))
        )
        assertEquals(r, KidsRules.decode(r.encode()))
    }

    private fun kid(changed: Long, vararg live: String) = KidsRules(on = true, pin = "a:b", live = live.toSet(), changed = changed)

    @Test
    fun `the newest rules win and a bad copy changes nothing`() {
        KidsProfiles.change(context, 4) { it.copy(on = true, pin = "a:b", live = setOf("old")) }
        val mine = KidsProfiles.rules(4)
        assertTrue(mine.changed > 1)
        assertFalse(KidsProfiles.take(context, 4, kid(mine.changed - 1, "x").encode()))
        assertFalse(KidsProfiles.take(context, 4, "{broken"))
        assertFalse(KidsProfiles.take(context, 4, kid(mine.changed + 5).copy(pin = "").encode()))
        assertFalse(KidsProfiles.take(context, 1, kid(9, "x").encode()))
        assertEquals(mine, KidsProfiles.rules(4))
        // From a device whose clock runs ahead: the next change here still counts as newer.
        val ahead = mine.changed + 1_000_000
        assertTrue(KidsProfiles.take(context, 4, kid(ahead, "new").encode()))
        assertEquals(setOf("new"), KidsProfiles.rules(4).live)
        KidsProfiles.change(context, 4) { it.copy(hideUnrated = false) }
        assertEquals(ahead + 1, KidsProfiles.rules(4).changed)
    }

    @Test
    fun `a deleted profile does not come back as a kids profile`() {
        KidsProfiles.change(context, 5) { it.copy(on = true, pin = "a:b") }
        val had = KidsProfiles.rules(5)
        KidsProfiles.remove(context, 5)
        KidsProfiles.deleted(context, 5, had)
        assertFalse(KidsProfiles.rules(5).on)
        assertFalse(KidsProfiles.take(context, 5, had.encode()))
    }

    @Test
    fun `Drive keeps the newest rules of each profile`() {
        (2..5).forEach { KidsProfiles.remove(context, it) }
        KidsProfiles.change(context, 6) { it.copy(on = true, pin = "a:b", live = setOf("here")) }
        val at = KidsProfiles.rules(6).changed
        val mine = org.json.JSONObject().put("playlists", "[]").also { KidsDrive.export(it, listOf(1, 6)) }
        fun saved(vararg r: Pair<Int, KidsRules>) = org.json.JSONObject().put(KidsDrive.KEY, org.json.JSONObject().apply { r.forEach { (id, k) -> put("$id", k.encode()) } }.toString())
        fun rules(o: org.json.JSONObject) = org.json.JSONObject(o.getString(KidsDrive.KEY))
        val joined = KidsDrive.join(mine, mine, saved(6 to kid(at - 1, "older"), 3 to kid(7, "other")))
        assertEquals(setOf("here"), KidsRules.decode(rules(joined).getString("6")).live)
        assertEquals(setOf("other"), KidsRules.decode(rules(joined).getString("3")).live)
        assertEquals("[]", joined.getString("playlists"))
        // Written a little differently by the phone, but nothing newer: kept letter for letter, so nobody saves it again.
        val same = org.json.JSONObject().put(KidsDrive.KEY, " " + saved(6 to kid(at + 1, "phone")).getString(KidsDrive.KEY))
        assertEquals(same.getString(KidsDrive.KEY), KidsDrive.join(mine, mine, same).getString(KidsDrive.KEY))
        // Only for profiles this TV has.
        assertEquals(listOf(6), KidsDrive.import(context, KidsDrive.join(mine, mine, saved(6 to kid(at + 9, "newer"), 3 to kid(7))), listOf(1, 6)))
        assertEquals(setOf("newer"), KidsProfiles.rules(6).live)
        assertEquals("{}", KidsDrive.join(org.json.JSONObject(), org.json.JSONObject(), org.json.JSONObject()).toString())
    }

    @Test
    fun `a title without a rating is hidden unless the parent says otherwise`() {
        assertFalse(KidsRules(on = true).allowsRating(null))
        assertTrue(KidsRules(on = true, hideUnrated = false).allowsRating(null))
        assertTrue(KidsRules(on = true).allowsRating("PG"))
        assertFalse(KidsRules(on = true).allowsRating("PG-13"))
    }

    @Test
    fun `an approved road map allows what was in it`() {
        val r = KidsRules(on = true, roads = mapOf("spider" to KidsRoad("Spider", setOf("tt0145487", "tmdb:movie:557"))))
        assertTrue(r.picked(listOf("tmdb:movie:557")))
        assertFalse(r.picked(listOf("tmdb:tv:557")))
    }

    @Test
    fun `ratings of other countries are read on the same scale`() {
        assertEquals("PG", KidsScale.of(mapOf("US" to listOf("", "PG"), "GB" to listOf("18")), tv = false))
        assertEquals("R", KidsScale.of(mapOf("US" to listOf("PG-13", "R")), tv = false))
        assertEquals("PG-13", KidsScale.of(mapOf("GB" to listOf("PG"), "DE" to listOf("12")), tv = false))
        assertEquals("TV-MA", KidsScale.of(mapOf("GB" to listOf("15")), tv = true))
        assertNull(KidsScale.of(mapOf("FR" to listOf("12"), "US" to listOf("NR")), tv = false))
    }

    @Test
    fun `episodes belong to their show`() {
        assertEquals("tt123", KidsRatings.baseOf("tt123:1:4"))
        assertEquals("tmdb:55", KidsRatings.baseOf("tmdb:55:1:4"))
        assertEquals("tmdb:55", KidsRatings.baseOf("tmdb:55"))
        assertEquals("kitsu:7", KidsRatings.baseOf("kitsu:7:3"))
    }

    @Test
    fun `five wrong PINs have to wait, and the recovery code opens it too`() {
        val code = com.nuvio.tv.livetv.parental.RecoveryCode.create()
        KidsProfiles.change(context, 3) { it.copy(on = true, pin = KidsProfiles.seal("4321"), recovery = com.nuvio.tv.livetv.parental.RecoveryCode.seal(code)) }
        assertTrue(KidsProfiles.check(3, "4321", 1_000))
        assertTrue(KidsProfiles.check(3, code, 1_000))
        repeat(5) { assertFalse(KidsProfiles.check(3, "0000", 2_000)) }
        assertEquals(30, KidsProfiles.waitSeconds(3, 2_000))
        assertFalse(KidsProfiles.check(3, "4321", 3_000))
        assertTrue(KidsProfiles.check(3, "4321", 33_000))
        KidsProfiles.remove(context, 3)
        assertFalse(KidsProfiles.rules(3).on)
    }

    @Test
    fun `leaving the profile ends what was allowed once`() {
        KidsProfiles.change(context, 4) { it.copy(on = true) }
        KidsProfiles.setProfile(context, 4)
        KidsProfiles.allowOnce(listOf("tt5"))
        assertTrue(KidsProfiles.picked(listOf("tt5")))
        KidsProfiles.setProfile(context, 1)
        assertFalse(KidsProfiles.on)
        KidsProfiles.setProfile(context, 4)
        assertFalse(KidsProfiles.picked(listOf("tt5")))
        KidsProfiles.setProfile(context, 1)
        KidsProfiles.remove(context, 4)
    }

    @Test
    fun `only pages a child may use open`() {
        val r = KidsRules(on = true, live = setOf("a"))
        assertEquals(KidsPage.OPEN, kidsPage("home", r))
        assertEquals(KidsPage.OPEN, kidsPage("live_tv", r))
        assertEquals(KidsPage.OFF, kidsPage("youtube", r))
        assertEquals(KidsPage.OFF, kidsPage("music", r))
        assertEquals(KidsPage.OFF, kidsPage("something_new", r))
        assertEquals(KidsPage.PARENT, kidsPage("settings", r))
        assertEquals(KidsPage.TITLE, kidsPage("player/{streamUrl}/{title}?x={x}", r))
    }
}
