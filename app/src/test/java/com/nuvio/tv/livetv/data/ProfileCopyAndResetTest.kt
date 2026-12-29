package com.nuvio.tv.livetv.data

import android.app.Application
import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.livetv.model.EpgSource
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.livetv.parental.RecoveryCode
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** Copying Live TV between profiles, the recovery code, and the Live TV reset. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [34])
class ProfileCopyAndResetTest {
    private val dir = Files.createTempDirectory("profile_copy_test").toFile()
    private val active = MutableStateFlow(1)
    private val prefs: LiveTvPreferences by lazy {
        val context = mockk<Context>(relaxed = true) {
            every { applicationContext } returns this
            every { filesDir } returns dir
            every { noBackupFilesDir } returns File(dir, "no_backup").apply { mkdirs() }
        }
        val people = (1..3).map { UserProfile(id = it, name = "P$it", avatarColorHex = "#1E88E5") }
        LiveTvPreferences(context, mockk<ProfileManager>(relaxed = true) {
            every { activeProfileId } returns active
            every { profiles } returns MutableStateFlow(people)
        })
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun playlist(id: String, url: String = "http://example.test/$id") = PlaylistSource(id = id, name = id, url = url)
    private suspend fun ids(profile: Int): List<String> { active.value = profile; return prefs.currentPlaylists().map { it.id } }
    private suspend fun pin(profile: Int) = prefs.currentSettings(profile).parentalPin
    private suspend fun locked(profile: Int): Set<String> { active.value = profile; return prefs.userState.first().lockedGroups }

    private suspend fun setUpMain() {
        active.value = 1
        prefs.updatePlaylists { listOf(playlist("a"), playlist("b")) }
        prefs.updateEpgSources { listOf(EpgSource("g", "Guide", "http://example.test/g")) }
    }

    private fun channel(id: String) = CustomChannelDef(id, id, "", 1L, false, entries = listOf(
        CustomChannelEntry("series", "tt1", "Show", "tt1:1:1", 1, 1, "Pilot", 60_000L)))

    @Test fun `a copy brings playlists guides and 24-7 channels and keeps what was there`() = runBlocking {
        setUpMain()
        CustomChannels.save(dir, 1, listOf(channel("one")))
        CustomChannels.save(dir, 2, listOf(channel("two")))
        active.value = 2
        // Its own playlist, and "a" added by hand under another id.
        prefs.updatePlaylists { listOf(playlist("mine"), playlist("again", "http://example.test/a")) }
        prefs.copyProfileChoices(1, 2)
        assertEquals(listOf("a", "b", "mine"), ids(2))
        assertEquals(listOf("g"), prefs.currentEpgSources().map { it.id })
        assertEquals(listOf("one", "two"), CustomChannels.load(dir, 2).map { it.id })
        assertEquals(listOf("a", "b"), ids(1))
        assertEquals(listOf("one"), CustomChannels.load(dir, 1).map { it.id })
    }

    @Test fun `pins and locks stay each profile's own`() = runBlocking {
        setUpMain()
        prefs.setParentalPin("1234")
        prefs.setGroupLocked("adult", true)
        active.value = 3
        prefs.setParentalPin("9999")
        prefs.copyProfileChoices(1, 2)
        prefs.matchProfiles(1, 3)
        assertEquals(listOf("1234", "", "9999"), listOf(pin(1), pin(2), pin(3)))
        assertEquals(setOf("adult"), locked(1))
        assertTrue(locked(2).isEmpty())
        assertTrue(locked(3).isEmpty())
    }

    @Test fun `matched profiles stay the same afterwards`() = runBlocking {
        setUpMain()
        active.value = 2
        prefs.updatePlaylists { listOf(playlist("mine")) }
        prefs.matchProfiles(1, 2)
        assertEquals(ids(1).toSet(), ids(2).toSet())
        active.value = 1
        prefs.updatePlaylists { list -> list.filterNot { it.id == "b" }.map { if (it.id == "a") it.copy(name = "New") else it } + playlist("c") }
        assertEquals(setOf("a", "mine", "c"), ids(2).toSet())
        assertEquals("New", prefs.currentPlaylists().first { it.id == "a" }.name)
        assertTrue("2|b" in prefs.removedSourceIds())
        assertTrue(ids(3).isEmpty())
    }

    @Test fun `a recovery code is given once and only the right one works`() = runBlocking {
        val code = prefs.setParentalPin("1234")!!
        assertTrue(prefs.hasRecoveryCode.first())
        assertTrue(prefs.checkRecoveryCode(RecoveryCode.shown(code)))
        assertFalse(prefs.checkRecoveryCode(code.reversed().let { if (it == code) "0" else it }))
        assertFalse(prefs.checkRecoveryCode(""))
        assertNull(prefs.setParentalPin("5678"))
        val next = prefs.setParentalPin("4321", freshCode = true)
        assertNotNull(next)
        assertNotEquals(code, next)
        assertFalse(prefs.checkRecoveryCode(code))
        // Turning the PIN off retires the code too.
        prefs.updateSettings { it.copy(parentalPin = "") }
        assertFalse(prefs.hasRecoveryCode.first())
        assertFalse(prefs.checkRecoveryCode(next!!))
    }

    @Test fun `a reset erases one profile with its pin`() = runBlocking {
        setUpMain()
        CustomChannels.save(dir, 1, listOf(channel("one")))
        prefs.setParentalPin("1234")
        prefs.setGroupLocked("adult", true)
        prefs.copyProfileChoices(1, 2)
        active.value = 2
        prefs.setParentalPin("5555")
        active.value = 1
        prefs.resetLiveTv()
        assertTrue(ids(1).isEmpty())
        assertTrue(prefs.currentEpgSources().isEmpty())
        assertTrue(CustomChannels.load(dir, 1).isEmpty())
        assertEquals("", pin(1))
        assertTrue(locked(1).isEmpty())
        assertFalse(prefs.hasRecoveryCode.first())
        assertEquals(listOf("a", "b"), ids(2))
        assertEquals("5555", pin(2))
        assertEquals(setOf("1|a", "1|b", "1|g", "1|one"), prefs.removedSourceIds())
    }

    @Test fun `a reset leaves a match without touching the others`() = runBlocking {
        setUpMain()
        prefs.matchProfiles(1, 2)
        active.value = 1
        prefs.resetLiveTv()
        assertEquals(listOf("a", "b"), ids(2))
        assertTrue(prefs.profileMatchGroups.first().isEmpty())
        assertTrue(ids(1).isEmpty())
    }

    @Test fun `a playlist that returns with a sync brings no pin`() = runBlocking {
        setUpMain()
        prefs.setParentalPin("1234")
        val old = prefs.exportForSync()
        prefs.resetLiveTv()
        prefs.importFromSync(prefs.exportForSync().put("playlists", old.getJSONObject("playlists")))
        assertEquals(listOf("a", "b"), ids(1))
        assertEquals("", pin(1))
    }

    @Test fun `24-7 channels are put together and mirrored one by one`() {
        fun series(vararg ids: String) = playlist(SeriesChannels.AGGREGATE_ID, "").copy(
            sourceType = PlaylistSource.SERIES_TYPE,
            seriesEntries = ids.fold("") { all, id -> SeriesChannels.withEntry(all, SeriesChannels.Entry(id, "series", 1L, id, "")) }
        )
        fun entries(list: List<PlaylistSource>) = list.flatMap { SeriesChannels.entryIds(it) }.toSet()
        assertEquals(setOf("x", "y"), entries(ProfileSources.playlists(listOf(series("x")), listOf(series("y")))))
        assertEquals(setOf("y", "z"), entries(ProfileSources.mirrorPlaylists(listOf(series("x")), listOf(series("z")), listOf(series("x", "y")), false)))
        assertEquals(setOf("y"), entries(ProfileSources.mirrorPlaylists(listOf(series("x")), emptyList(), listOf(series("x", "y")), false)))
        assertTrue(ProfileSources.mirrorPlaylists(listOf(series("x")), emptyList(), listOf(series("x")), false).isEmpty())
    }
}
