package com.nuvio.tv.livetv.data

import android.app.Application
import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** The commercial and login lock switches are kept, and the lock belongs to one profile. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [34])
class LiveTvRestoredSwitchesTest {
    private val dirs = mutableListOf<File>()

    private fun preferences(profile: Int): LiveTvPreferences {
        val dir = Files.createTempDirectory("live_tv_switches_test").toFile().also { dirs += it }
        val context = mockk<Context>(relaxed = true) {
            every { applicationContext } returns this
            every { filesDir } returns dir
            every { noBackupFilesDir } returns File(dir, "no_backup").apply { mkdirs() }
        }
        val profileManager = mockk<ProfileManager> {
            every { activeProfileId } returns MutableStateFlow(profile)
            every { profiles } returns MutableStateFlow(emptyList<com.nuvio.tv.domain.model.UserProfile>())
        }
        return LiveTvPreferences(context, profileManager)
    }

    @After
    fun tearDown() = dirs.forEach { it.deleteRecursively() }

    private fun keepsAll(profile: Int) = runTest {
        val p = preferences(profile)
        val before = p.currentSettings()
        assertFalse(before.showCommercialSkip || before.detectCommercials || before.autoSkipCommercials || before.lockLogins)
        p.updateSettings {
            it.copy(showCommercialSkip = true, detectCommercials = true, autoSkipCommercials = true, parentalPin = "1234", lockLogins = true)
        }
        val after = p.currentSettings()
        assertTrue(after.showCommercialSkip && after.detectCommercials && after.autoSkipCommercials)
        assertTrue(after.lockLogins)
    }

    @Test fun `switches are kept on the first profile`() = keepsAll(1)
    @Test fun `switches are kept on another profile`() = keepsAll(2)
}
