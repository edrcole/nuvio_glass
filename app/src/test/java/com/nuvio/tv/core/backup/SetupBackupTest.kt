package com.nuvio.tv.core.backup

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.ProfileSettingsSyncService
import com.nuvio.tv.core.sync.WatchStateMutationStore
import com.nuvio.tv.data.local.LibraryPreferences
import com.nuvio.tv.data.local.PluginDataStore
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchProgressPreferences
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.SavedLibraryItem
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.model.WatchedItem
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.sync.LiveTvDriveSync
import com.squareup.moshi.Moshi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A backup saved on one TV and restored on another, with real storage on both. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SetupBackupTest {
    @get:Rule val temp = TemporaryFolder()

    private inner class Tv(val name: String, vararg profiles: UserProfile) {
        val stored = MutableStateFlow(profiles.toList())
        val context = mockk<Context>(relaxed = true).also { c ->
            val app = RuntimeEnvironment.getApplication() as Context
            val files = temp.newFolder(name)
            every { c.applicationContext } returns c
            every { c.filesDir } returns files
            every { c.cacheDir } returns java.io.File(files, "cache")
            every { c.getSharedPreferences(any(), any()) } answers { app.getSharedPreferences(name + firstArg<String>(), 0) }
        }
        val factory = ProfileDataStoreFactory(context)
        val profileStore = mockk<ProfileDataStore>(relaxed = true).also { s ->
            every { s.profilesList } returns stored
            every { s.activeProfileId } returns flowOf(1)
            every { s.hasEverSelectedProfile } returns flowOf(true)
            every { s.rememberLastProfileEnabled } returns flowOf(false)
            every { s.confirmExitEnabled } returns flowOf(false)
            every { s.startupSplashEnabled } returns flowOf(true)
            coEvery { s.replaceAllProfiles(any()) } answers { stored.value = firstArg() }
        }
        val manager = ProfileManager(profileStore, factory, emptySet(), context)
        val auth = mockk<AuthManager>(relaxed = true).also { every { it.isAuthenticated } returns false }
        val library = LibraryPreferences(factory, manager)
        val watched = WatchedItemsPreferences(factory, manager)
        val progress = WatchProgressPreferences(factory, manager)
        val mutations = WatchStateMutationStore(factory)
        val drive = mockk<LiveTvDriveSync>(relaxed = true)
        val live = mockk<LiveTvPreferences>(relaxed = true).also {
            every { it.profilesWithOwnDriveSync } returns emptySet()
            coEvery { it.exportForSync(null) } returns LIVE
            every { it.syncHasSources(any()) } answers { firstArg<JSONObject?>()?.has("playlists") == true }
        }
        val backup = SetupBackup(
            context, manager, factory,
            ProfileSettingsSyncService(auth, mockk(relaxed = true), manager, factory, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)),
            mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), live, mockk(relaxed = true), drive,
            library, watched, progress, mutations, mockk(relaxed = true), mockk(relaxed = true),
            PluginDataStore(context, Moshi.Builder().build(), factory, manager), mockk(relaxed = true), auth, mockk(relaxed = true), mockk(relaxed = true)
        )

        suspend fun put(profile: Int, feature: String, key: String, value: String) {
            factory.get(profile, feature).edit { it[stringPreferencesKey(key)] = value }
        }
        suspend fun get(profile: Int, feature: String, key: String): String? = factory.get(profile, feature).data.first()[stringPreferencesKey(key)]
        fun ready(text: String) = backup.read(text) as SetupBackup.Read.Ready
    }

    private fun item(id: String) = SavedLibraryItem(id, "movie", "Title $id", null, PosterShape.POSTER, null, null, null, 7.5f, listOf("Drama"), null, addedAt = 5L)
    private fun seen(id: String, at: Long) = WatchedItem(id, "movie", "Title $id", watchedAt = at)
    private fun at(id: String, position: Long, last: Long) =
        WatchProgress(id, "movie", "Title $id", null, null, null, id, null, null, null, position, 100_000L, last)

    @Test fun `everything a profile has goes over, and new profiles are made`() = runBlocking {
        val a = Tv("a", UserProfile(1, "Main", "#111111"), UserProfile(2, "Kids", "#222222", avatarId = "fox"))
        a.put(1, "theme_settings", "selected_theme", "OCEAN")
        a.put(2, "theme_settings", "selected_theme", "ROSE")
        a.put(2, "addon_preferences", "installed_addon_urls_ordered", "[\"https://one.example\"]")
        a.put(1, "collections", "collections_json", "[{\"id\":\"c\"}]")
        a.put(1, "layout_settings", "home_catalog_order_keys", "[\"x\",\"y\"]")
        a.put(1, "curio", "state", "{\"mood\":\"m\"}")
        a.factory.get(1, "player_settings").edit { it[intPreferencesKey("min_buffer_ms")] = 4321 }
        a.library.addItem(item("lib"), 2)
        a.watched.markAsWatched(seen("seen", 9L), 2)
        a.progress.saveProgress(at("half", 50_000L, 10L), 2)
        a.context.getSharedPreferences("youtube_settings", 0).edit().putBoolean("hide_shorts", true).commit()
        val text = a.backup.export()

        val b = Tv("b", UserProfile(1, "Old name", "#999999"))
        val file = b.ready(text)
        assertEquals(listOf("Main", "Kids"), file.preview.profiles)
        assertFalse(file.preview.liveTvOnly)
        assertTrue(b.backup.restore(file))

        assertEquals(a.stored.value, b.stored.value)
        assertEquals("OCEAN", b.get(1, "theme_settings", "selected_theme"))
        assertEquals("ROSE", b.get(2, "theme_settings", "selected_theme"))
        assertEquals("[\"https://one.example\"]", b.get(2, "addon_preferences", "installed_addon_urls_ordered"))
        assertEquals("[{\"id\":\"c\"}]", b.get(1, "collections", "collections_json"))
        assertEquals("[\"x\",\"y\"]", b.get(1, "layout_settings", "home_catalog_order_keys"))
        assertEquals("{\"mood\":\"m\"}", b.get(1, "curio", "state"))
        assertEquals(4321, b.factory.get(1, "player_settings").data.first()[intPreferencesKey("min_buffer_ms")])
        assertEquals(listOf(item("lib")), b.library.getAllItems(2))
        assertEquals(listOf(seen("seen", 9L)), b.watched.getAllItems(2))
        assertEquals(50_000L, b.progress.getAllRawEntries(2)["half"]?.position)
        assertTrue(b.context.getSharedPreferences("youtube_settings", 0).getBoolean("hide_shorts", false))
        // Waiting to be sent to the account at the next sync.
        assertEquals(setOf("half"), b.mutations.pendingProgressUpserts(2).keys)
        assertEquals(1, b.library.getSyncState(2).pendingUpsertKeys.size)
        coVerify(exactly = 1) { b.drive.applyLocally(match { it.toString() == LIVE.toString() }) }
    }

    @Test fun `newer history and profiles only on this TV stay`() = runBlocking {
        val a = Tv("c", UserProfile(1, "Main", "#111111"))
        a.progress.saveProgress(at("same", 10_000L, 10L), 1)
        a.progress.saveProgress(at("older", 90_000L, 50L), 1)
        a.library.addItem(item("one"), 1)
        val text = a.backup.export()

        val b = Tv("d", UserProfile(1, "Main", "#111111"), UserProfile(3, "Guest", "#333333"))
        b.progress.saveProgress(at("same", 70_000L, 99L), 1)
        b.progress.saveProgress(at("older", 1_000L, 5L), 1)
        b.library.addItem(item("two"), 1)
        assertTrue(b.backup.restore(b.ready(text)))

        assertEquals(listOf(1, 3), b.stored.value.map { it.id })
        val progress = b.progress.getAllRawEntries(1)
        assertEquals(70_000L, progress["same"]?.position)
        assertEquals(90_000L, progress["older"]?.position)
        assertEquals(setOf("one", "two"), b.library.getAllItems(1).map { it.id }.toSet())
    }

    @Test fun `sign-ins stay out of the file and stay on the TV`() = runBlocking {
        val a = Tv("e", UserProfile(1, "Main", "#111111"))
        a.put(1, "debrid_settings", "real_debrid_api_key", "SECRETKEY")
        a.put(1, "trakt_auth_store", "access_token", "SECRETTOKEN")
        val text = a.backup.export()
        assertFalse(text.contains("SECRET"))

        val b = Tv("f", UserProfile(1, "Main", "#111111"))
        b.put(1, "debrid_settings", "real_debrid_api_key", "MINE")
        assertTrue(b.backup.restore(b.ready(text)))
        assertEquals("MINE", b.get(1, "debrid_settings", "real_debrid_api_key"))
    }

    @Test fun `player settings of another TV model are left alone`() = runBlocking {
        val a = Tv("g", UserProfile(1, "Main", "#111111"))
        a.put(1, "player_settings", "decoder_priority", "x")
        val text = JSONObject(a.backup.export()).put("device", "Another TV").toString()
        val b = Tv("h", UserProfile(1, "Main", "#111111"))
        assertTrue(b.backup.restore(b.ready(text)))
        assertNull(b.get(1, "player_settings", "decoder_priority"))
    }

    @Test fun `one part failing leaves the rest restored`() = runBlocking {
        val a = Tv("i", UserProfile(1, "Main", "#111111"))
        a.library.addItem(item("one"), 1)
        val text = a.backup.export()
        val b = Tv("j", UserProfile(1, "Main", "#111111"))
        coEvery { b.drive.applyLocally(any()) } throws IllegalStateException("no")
        assertFalse(b.backup.restore(b.ready(text)))
        assertEquals(1, b.library.getAllItems(1).size)
    }

    @Test fun `older Live TV files work, and other files are refused`() = runBlocking {
        val b = Tv("k", UserProfile(1, "Main", "#111111"))
        val drive = b.ready(JSONObject().put("format", 1).put("savedAt", 5L).put("device", "TV").put("data", LIVE).toString())
        assertTrue(drive.preview.liveTvOnly)
        assertTrue(b.backup.restore(drive))
        coVerify(exactly = 1) { b.drive.applyLocally(any()) }
        assertTrue(b.ready("\uFEFF" + LIVE).preview.liveTvOnly)
        listOf("", "hello", "{}", "[]", "{\"app\":\"nuvio-tv-setup\",\"format\":1}").forEach {
            assertEquals(it, SetupBackup.Read.NotABackup, b.backup.read(it))
        }
        assertEquals(SetupBackup.Read.TooNew, b.backup.read("{\"app\":\"nuvio-tv-setup\",\"format\":2,\"profiles\":[]}"))
    }

    private companion object {
        val LIVE: JSONObject = JSONObject().put("playlists", JSONObject().put("t", "str").put("v", "[]"))
    }
}
