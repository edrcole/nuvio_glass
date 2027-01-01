package com.nuvio.tv.remote

import android.app.Application
import android.view.KeyEvent
import com.nuvio.tv.livetv.model.BackupOrder
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.sports.SportsAddonSource
import com.nuvio.tv.livetv.ui.BackupCycleLogic
import com.nuvio.tv.livetv.ui.backupList
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [34])
class RemoteBackupCycleTest {
    private fun channel(
        key: String,
        sourceId: String = "pl1",
        sourceName: String = "One",
        name: String = "Sports HD"
    ) = LiveChannel(
        key = key,
        sourceId = sourceId,
        sourceName = sourceName,
        name = name,
        tvgId = null,
        tvgName = null,
        logo = null,
        groupId = "$sourceId|News",
        group = "News",
        number = 1,
        stream = "http://example.invalid/$key"
    )

    @Test
    fun `backup actions are offered only in live tv and start unassigned`() {
        val both = listOf(RemoteAction.NEXT_BACKUP, RemoteAction.PREVIOUS_BACKUP)
        both.forEach { assertTrue(it in RemoteCatalog.supportedActions(RemoteScreen.LIVE_TV)) }
        RemoteScreen.entries.filter { it != RemoteScreen.LIVE_TV }.forEach { screen ->
            both.forEach { assertFalse(it in RemoteCatalog.supportedActions(screen)) }
        }
        both.forEach { action ->
            assertTrue(RemoteCatalog.defaults(RemoteScreen.LIVE_TV).none { it.action == action })
        }
    }

    @Test
    fun `backup actions round trip and unknown names from a newer layout are ignored`() {
        val yellow = RemoteButton(KeyEvent.KEYCODE_PROG_YELLOW)
        val config = RemoteConfiguration()
            .withBinding(RemoteScreen.LIVE_TV, RemotePress.ONCE, yellow, RemoteAction.NEXT_BACKUP)
            .withBinding(RemoteScreen.LIVE_TV, RemotePress.HOLD, yellow, RemoteAction.PREVIOUS_BACKUP)
        val encoded = RemoteControlCodec.encode(config)
        assertEquals(config, RemoteControlCodec.decode(encoded))

        val red = RemoteButton(KeyEvent.KEYCODE_PROG_RED)
        val known = RemoteConfiguration().withBinding(RemoteScreen.LIVE_TV, RemotePress.ONCE, red, RemoteAction.SHOW_INFO)
        val raw = JSONObject(RemoteControlCodec.encode(known.withBinding(
            RemoteScreen.LIVE_TV, RemotePress.ONCE, yellow, RemoteAction.NEXT_BACKUP
        ))).apply {
            val bindings = getJSONArray("bindings")
            for (i in 0 until bindings.length()) {
                val entry = bindings.getJSONObject(i)
                if (entry.getString("action") == RemoteAction.NEXT_BACKUP.name) entry.put("action", "NEXT_BACKUP_V99")
            }
        }.toString()
        assertEquals(known, RemoteControlCodec.decode(raw))
    }

    @Test
    fun `cycle uses the same order as the backups list and leaves locked channels out`() {
        val current = channel("cur", "pl1", "One", "Sports HD")
        val copy = channel("copy", "pl1", "One", "Sports FHD")
        val copyB = channel("copyB", "pl2", "Two", "Sports 4K")
        val game = channel("game", "pl2", "Two", "Sports HD")
        val addon = channel("addon", SportsAddonSource.SOURCE_ID, "Sports Add-on", "Sports 4K")
        val locked = channel("locked", "pl2", "Two", "Sports HD")
        val copies = listOf(current, copy, copyB)
        val gameChannels = listOf(locked, game, addon)
        val settings = LiveTvSettings(backupGroupBy = BackupOrder.SOURCE)
        val playlistNames = linkedMapOf("pl1" to "One", "pl2" to "Two")

        val list = backupList(copies, gameChannels, settings, playlistNames, "Other") { it.key != "locked" }
        // Within each playlist the channel order puts the sharper copy first, then the rest.
        assertEquals(listOf("copy", "cur", "copyB", "game", "addon"), list.map { it.key })
        assertTrue(list.none { it.key == "locked" })

        val state = BackupCycleLogic.start(list, current.key, "game-1")
        assertNotNull(state)
        assertSame(list, state?.channels)
        val move = BackupCycleLogic.advance(state!!, forward = true)
        assertEquals("copyB", move?.target?.key)
        assertEquals(2, move?.index)
        assertEquals(5, move?.total)
        assertSame(list, move?.state?.channels)
    }

    @Test
    fun `cycle wraps forward and backward and starts from a game only list`() {
        val a = channel("a")
        val b = channel("b")
        val c = channel("c")
        val channels = listOf(a, b, c)
        var state = BackupCycleLogic.start(channels, "a", null)!!
        state = BackupCycleLogic.advance(state, forward = true)!!.state
        assertEquals("b", state.cursorKey)
        state = BackupCycleLogic.advance(state, forward = true)!!.state
        assertEquals("c", state.cursorKey)
        val wrap = BackupCycleLogic.advance(state, forward = true)!!
        assertEquals("a", wrap.target.key)
        assertEquals(0, wrap.index)

        val prev = BackupCycleLogic.advance(wrap.state, forward = false)!!
        assertEquals("c", prev.target.key)
        assertEquals(2, prev.index)

        val gameOnly = BackupCycleLogic.start(channels, "not-in-list", "game")!!
        val first = BackupCycleLogic.advance(gameOnly, forward = true)!!
        assertEquals("a", first.target.key)
        assertEquals(0, first.index)
        val last = BackupCycleLogic.advance(gameOnly, forward = false)!!
        assertEquals("c", last.target.key)
        assertEquals(2, last.index)
    }

    @Test
    fun `no backups are available when the list is empty or only has the current channel`() {
        val current = channel("cur")
        assertNull(BackupCycleLogic.start(emptyList(), "cur", null))
        assertNull(BackupCycleLogic.start(listOf(current), "cur", null))
        val manual = com.nuvio.tv.livetv.ui.BackupCycleState(listOf(current), "cur", "cur", null)
        assertNull(BackupCycleLogic.advance(manual, forward = true))
    }

    @Test
    fun `the fixed list survives quick presses but an outside channel or game change starts over`() {
        val a = channel("a")
        val b = channel("b")
        val c = channel("c")
        val state = BackupCycleLogic.start(listOf(a, b, c), "a", "game-1")!!
        val moving = BackupCycleLogic.advance(state, forward = true)!!
        // Still waiting to apply the jump: the old channel or the pending target keeps it.
        assertTrue(BackupCycleLogic.continuesWhilePending(moving.state, "a", "game-1"))
        assertTrue(BackupCycleLogic.continuesWhilePending(moving.state, "b", "game-1"))
        assertFalse(BackupCycleLogic.continuesWhilePending(moving.state, "c", "game-1"))
        assertFalse(BackupCycleLogic.continuesWhilePending(moving.state, "a", "game-2"))
        assertEquals(moving.state.copy(originKey = "b"), BackupCycleLogic.settled(moving.state, "b", "game-1"))
        assertNull(BackupCycleLogic.settled(moving.state, "c", "game-1"))
        assertNull(BackupCycleLogic.settled(moving.state, "b", "game-2"))
        // The fixed list is the same list after the jump settles.
        assertSame(state.channels, moving.state.channels)
    }
}
