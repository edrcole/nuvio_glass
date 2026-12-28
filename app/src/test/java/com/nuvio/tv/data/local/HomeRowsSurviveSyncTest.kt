package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.SyncCatalogItem
import com.nuvio.tv.core.sync.SyncHomeCatalogPayload
import com.nuvio.tv.livetv.home.HomeLiveRow
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The account's shared settings only list add-on catalogs and collections; they come in at every start. */
class HomeRowsSurviveSyncTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val franchises = HomeLiveRow.FRANCHISES.key
    private val curio = "curio_home_for_you"

    private fun store(): LayoutPreferenceDataStore {
        val data = PreferenceDataStoreFactory.create { folder.root.resolve("layout.preferences_pb") }
        val factory = mockk<ProfileDataStoreFactory> { every { get(any(), any()) } returns data }
        val profiles = mockk<ProfileManager> {
            every { activeProfileId } returns MutableStateFlow(1)
            every { this@mockk.profiles } returns MutableStateFlow(emptyList())
        }
        return LayoutPreferenceDataStore(factory, profiles)
    }

    private fun shared(vararg on: Pair<String, Boolean>) = SyncHomeCatalogPayload(
        items = on.mapIndexed { i, (id, enabled) ->
            SyncCatalogItem(addonId = "addon", type = "movie", catalogId = id, enabled = enabled, order = i)
        }
    )

    @Test
    fun aRowTurnedOffStaysOffAfterTheAccountSettingsComeIn() = runBlocking {
        val store = store()
        store.setHomeCatalogOrderKeys(listOf("addon_movie_top", franchises, curio, "addon_movie_new"))
        store.setDisabledHomeCatalogKeys(listOf(franchises, curio, "addon_movie_top"))

        store.applyCatalogSettingsFromRemote(shared("top" to true, "new" to false))

        // The add-on rows follow the account, the TV's own rows follow the TV.
        assertEquals(setOf(franchises, curio, "addon_movie_new"), store.disabledHomeCatalogKeys.first().toSet())
        assertEquals(
            listOf("addon_movie_top", franchises, curio, "addon_movie_new"),
            store.homeCatalogOrderKeys.first()
        )
    }

    @Test
    fun aRowTurnedBackOnStaysOn() = runBlocking {
        val store = store()
        store.setDisabledHomeCatalogKeys(listOf(franchises))
        store.setDisabledHomeCatalogKeys(emptyList())
        store.applyCatalogSettingsFromRemote(shared("top" to true))
        assertEquals(emptyList<String>(), store.disabledHomeCatalogKeys.first())
    }
}
