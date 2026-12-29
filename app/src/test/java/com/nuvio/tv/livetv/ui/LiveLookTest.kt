package com.nuvio.tv.livetv.ui

import com.nuvio.tv.livetv.model.ChannelColumn
import com.nuvio.tv.livetv.model.LiveLook
import com.nuvio.tv.livetv.model.LiveLooks
import com.nuvio.tv.livetv.model.LiveTvSettings
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LiveLookTest {
    @Test
    fun `a look survives being saved, and an untouched one saves nothing`() {
        assertEquals("", LiveLook().encode())
        val look = LiveLook(
            accent = "OCEAN", highlight = "OUTLINE", categories = "TINT", topSize = "LARGE", previewRight = true, halfHours = 8,
            columnWidth = "WIDE", logoStyle = "TILE", logoSize = "LARGE", stripAlways = true, flat = true, shade = "SOLID",
            soften = true, hints = false, showLine = false, mine = "x"
        ).stripMoved("options", -2).stripToggled("search").withGroupIcon("a::News", "star").withGroupColor("a::News", "red")
        assertEquals(look, LiveLook.decode(look.encode()))
    }

    @Test
    fun `guide colors are saved, and only real ones are read`() {
        val look = LiveLook().withGuideColor("bg", "#1B2A41").withGuideColor("now", "blue")
        assertEquals(look, LiveLook.decode(look.encode()))
        assertEquals(LiveLook(), LiveLook.decode("""{"guide":{"now":"rocket","next":"#12","wall":"red"}}"""))
        assertEquals(LiveLook(), look.withGuideColor("bg", null).withGuideColor("now", null))
        LiveLooks.entries.forEach { assertEquals(look.guideColors, LiveLooks.use(LiveTvSettings(look = look), it).look.guideColors) }
    }

    @Test
    fun `only the buttons can have no color, and it is kept`() {
        val look = LiveLook().withGuideColor("buttons", LiveLook.CLEAR)
        assertEquals(look, LiveLook.decode(look.encode()))
        assertEquals(LiveLook(), LiveLook.decode("""{"guide":{"now":"clear"}}"""))
        val none = GuideTints(look.guideColors)
        assertEquals(androidx.compose.ui.graphics.Color.Transparent, none.buttons)
        assertNull(none.textOnButton())
        assertNull(GuideTints(emptyMap()).buttons)
        assertTrue(GuideTints(mapOf("buttons" to "#F0F0F0")).textOnButton() != null)
    }

    @Test
    fun `every ready color works on every part, and sets use only those`() {
        LiveLook.GUIDE_PARTS.forEach { p -> LiveLook.GUIDE_COLORS.forEach { assertTrue("$p $it", guideTint(p, it) != null) } }
        LiveLook.GUIDE_SETS.values.forEach { set ->
            assertTrue(set.keys.all { it in LiveLook.GUIDE_PARTS } && set.values.all { it in LiveLook.GUIDE_COLORS })
        }
        assertEquals("#1B2A41", hexOf(guideTint("bg", "#1B2A41")!!))
    }

    @Test
    fun `your own color comes back from its hue, strength and brightness`() {
        listOf("#1B2A41", "#FF0000", "#00FF80", "#808080", "#000000", "#FFFFFF", "#F0A").forEach { code ->
            val color = guideTint("bg", code)!!
            val (h, s, l) = hslOf(color)
            assertEquals(hexOf(color), hexOf(androidx.compose.ui.graphics.Color.hsl(h, s, l)))
        }
    }

    @Test
    fun `a background stays dark enough for white text`() {
        for (hue in 0 until 360 step 30) {
            val (h, s, l) = darkEnough(floatArrayOf(hue.toFloat(), 1f, 1f))
            assertTrue(1.05f / (androidx.compose.ui.graphics.Color.hsl(h, s, l).luminance() + 0.05f) > 4.5f)
        }
        val dark = floatArrayOf(210f, 0.4f, 0.08f)
        assertTrue(dark.contentEquals(darkEnough(dark)))
    }

    @Test
    fun `text turns dark on a light box unless its own color is set`() {
        val light = GuideTints(mapOf("now" to "#F0F0F0"))
        assertTrue(light.textOn(light.now) != null)
        assertNull(GuideTints(mapOf("now" to "blue")).let { it.textOn(it.now) })
        val own = GuideTints(mapOf("now" to "#F0F0F0", "text" to "red"))
        assertEquals(own.text, own.textOn(own.now))
    }

    @Test
    fun `anything unknown reads as the default`() {
        listOf(null, "", "not json", "{}", """{"highlight":"LATER","half_hours":7,"shade":3,"icons":{"g":"rocket"}}""").forEach {
            assertEquals(LiveLook(), LiveLook.decode(it))
        }
    }

    @Test
    fun `strip buttons move and hide but Settings always stays`() {
        val look = LiveLook()
        assertEquals(look, look.stripMoved(look.stripAll.first(), -1))
        assertEquals("multiview", look.stripMoved("multiview", 1).stripAll[1])
        assertFalse("multiview" in look.stripToggled("multiview").stripShown)
        assertTrue(LiveLook.SETTINGS in look.stripToggled(LiveLook.SETTINGS).stripShown)
        assertEquals(LiveLook.STRIP.toSet(), look.copy(stripOrder = listOf("options", "gone")).stripAll.toSet())
    }

    @Test
    fun `quick looks leave colors alone and keep a mix of your own`() {
        val start = LiveTvSettings(look = LiveLook(accent = "JADE", highlight = "THEME"))
        assertEquals(LiveLooks.STANDARD, LiveLooks.of(start))
        assertFalse(LiveLooks.hasMine(start))
        LiveLooks.entries.forEach {
            val on = LiveLooks.use(start, it)
            assertEquals(it, LiveLooks.of(on))
            assertEquals("JADE", on.look.accent)
            assertEquals("THEME", on.look.highlight)
        }
        val mine = start.copy(look = start.look.copy(halfHours = 8, topSize = "SMALL"))
        assertNull(LiveLooks.of(mine))
        val back = LiveLooks.use(LiveLooks.use(mine, LiveLooks.CINEMA), null)
        assertEquals(8, back.look.halfHours)
        assertEquals("SMALL", back.look.topSize)
    }

    @Test
    fun `channel column covers every mix but nothing at all`() {
        ChannelColumn.entries.forEach { assertEquals(it, ChannelColumn.of(it.on(LiveTvSettings()))) }
        val none = LiveTvSettings(showChannelLogos = false, showChannelNumbers = false, showChannelNames = false)
        assertEquals(ChannelColumn.NAME, ChannelColumn.of(none))
        assertFalse(LookRow.LOGO.useful(ChannelColumn.NAME.on(LiveTvSettings())))
        assertFalse(LookRow.COLUMN_WIDTH.useful(ChannelColumn.LOGO.on(LiveTvSettings())))
    }

    @Test
    fun `topics go by whole words or how they start`() {
        assertEquals(LiveTopic.NEWS, LiveTopic.of("US News"))
        assertEquals(LiveTopic.MUSIC, LiveTopic.of("M\u00fasica"))
        assertNull(LiveTopic.of("Xylophone"))
        assertNull(LiveTopic.of(null))
    }

    @Test
    fun `the everyday buttons are on the new bar only`() {
        val new = panelControls(PanelMode.LIVE, paused = false, canSkip = true, backups = true, everyday = true, record = true, favorite = true)
        assertEquals(
            listOf(PanelControl.PLAY, PanelControl.RECORD, PanelControl.AUDIO, PanelControl.CC, PanelControl.FAVORITE, PanelControl.SLEEP, PanelControl.BACKUPS, PanelControl.MORE),
            new
        )
        assertEquals(
            listOf(PanelControl.PLAY, PanelControl.BACKUPS, PanelControl.MORE),
            panelControls(PanelMode.LIVE, paused = false, canSkip = true, backups = true)
        )
    }

    @Test
    fun `live can be gone back from the seek bar where there is catch-up`() {
        val live = panelControls(PanelMode.LIVE, paused = false, canSkip = false, everyday = true, liveBack = true)
        assertEquals(listOf(PanelControl.TIMELINE, PanelControl.BACK, PanelControl.PLAY), live.take(3))
        // Nothing to go forward to while live.
        assertTrue(PanelControl.FORWARD !in live)
        assertTrue(PanelControl.TIMELINE !in panelControls(PanelMode.LIVE, paused = false, canSkip = false, everyday = true))
        // Paused with a buffer: each button once.
        val paused = panelControls(PanelMode.LIVE, paused = true, canSkip = true, everyday = true, liveBack = true)
        assertEquals(paused.distinct(), paused)
    }

    @Test
    fun `shades go round and the guide shows the hours picked`() {
        assertEquals("CLEAR", LiveShades.next("SOLID"))
        assertEquals("SOLID", LiveShades.next("SOFT"))
        assertEquals(150 * 60_000L, LiveLook().windowMs())
        assertEquals(240 * 60_000L, LiveLook(halfHours = 8).windowMs())
    }

    @Test
    fun `a group's place counts playlist headings and leaves out folded playlists`() {
        val groups = listOf(com.nuvio.tv.livetv.model.ChannelGroup("all", "All", 0)) + listOf("a", "b", "c").flatMap { p ->
            (1..3).map { com.nuvio.tv.livetv.model.ChannelGroup("$p$it", "$p$it", 0, sourceId = p) }
        }
        assertEquals(11, groupListIndex(groups, "c2", true, emptySet()))
        assertEquals(8, groupListIndex(groups, "c2", true, setOf("a")))
        assertEquals(-1, groupListIndex(groups, "c2", true, setOf("c")))
        assertEquals(8, groupListIndex(groups, "c2", false, setOf("a")))
        assertEquals(-1, groupListIndex(groups, "gone", true, emptySet()))
    }
}
