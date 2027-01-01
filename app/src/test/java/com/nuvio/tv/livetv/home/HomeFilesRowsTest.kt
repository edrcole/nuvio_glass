package com.nuvio.tv.livetv.home

import com.nuvio.tv.myfiles.HomeVideos
import com.nuvio.tv.myfiles.MyFile
import com.nuvio.tv.myfiles.MyFilesState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFilesRowsTest {
    private fun video(place: String, name: String, modified: Long) = MyFile(place = place, path = name, size = 1, modified = modified, home = true)

    @Test fun `newest home videos first, without the ones on an absent drive`() {
        val s = MyFilesState(files = listOf(video("a", "one.mp4", 1_000), video("a", "two.mp4", 9_000), video("b", "three.mp4", 5_000)), away = setOf("b"))
        assertEquals(listOf("two.mp4", "one.mp4"), HomeFilesRows.homeVideos(s).map { it.path })
        assertTrue(HomeFilesRows.titles(s).isEmpty())
        assertEquals("one.mp4", HomeFilesRows.fileOf(HomeVideos.idOf(s.files[0]), s.files)?.path)
    }

    @Test fun `the row's settings are kept and it counts as a poster row`() {
        val r = HomeLiveRow.files(HomeLiveRow.FILES_HOME)
        assertTrue(r.isSavedRow && r.isPosterRow)
        assertEquals(r.id, HomeLiveRow.files(HomeLiveRow.FILES_HOME).id)
        assertTrue(r.isKnown)
    }
}
