package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.nuvio.tv.core.profile.ProfileManager
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** What starts by itself while the settings are being made must not read one that isn't there yet: that closed the app at every start on slow devices. */
class LayoutPreferencesStartTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun aSlowDeviceStarts() {
        val data = PreferenceDataStoreFactory.create { folder.root.resolve("layout.preferences_pb") }
        val factory = mockk<ProfileDataStoreFactory> { every { get(any(), any()) } returns data }
        val profiles = mockk<ProfileManager> {
            // Asked for by every setting as it is made, so this makes each of them slow.
            every { activeProfileId } answers { Thread.sleep(15); MutableStateFlow(1) }
            every { this@mockk.profiles } returns MutableStateFlow(emptyList())
        }
        val crashes = CopyOnWriteArrayList<String>()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> crashes += e.toString() }
        try {
            LayoutPreferenceDataStore(factory, profiles)
            Thread.sleep(300)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
        assertEquals(emptyList<String>(), crashes.toList())
    }
}
