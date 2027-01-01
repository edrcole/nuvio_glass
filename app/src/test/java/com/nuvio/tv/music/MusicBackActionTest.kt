package com.nuvio.tv.music

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicBackActionTest {
    @Test fun `player bar, then Home, then the menu`() {
        val back = MusicBackAction.PLAYER_HOME
        assertEquals(MusicBackStep.PLAYER_BAR, back.next(hasSong = true, onPlayerBar = false, onHomeTab = false, onTopBar = false))
        assertEquals(MusicBackStep.HOME_TAB, back.next(hasSong = true, onPlayerBar = true, onHomeTab = false, onTopBar = false))
        assertEquals(MusicBackStep.MENU, back.next(hasSong = true, onPlayerBar = false, onHomeTab = true, onTopBar = true))
        assertEquals(MusicBackStep.HOME_TOP, back.next(hasSong = true, onPlayerBar = true, onHomeTab = true, onTopBar = false))
        assertEquals(MusicBackStep.HOME_TAB, back.next(hasSong = false, onPlayerBar = false, onHomeTab = false, onTopBar = true))
    }

    @Test fun `the other choices go where they did`() {
        assertEquals(MusicBackStep.MENU, MusicBackAction.NUVIO_MENU.next(true, false, false, false))
        assertEquals(MusicBackStep.HOME_TAB, MusicBackAction.HOME.next(true, false, false, false))
        assertEquals(MusicBackStep.PLAYER_BAR, MusicBackAction.PLAYER.next(true, false, true, true))
        assertEquals(MusicBackStep.MENU, MusicBackAction.PLAYER.next(true, true, false, false))
    }
}
