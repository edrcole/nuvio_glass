package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AudioDelayRouteDataStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    companion object {
        private const val FEATURE = "audio_delay_route_preference"
        private const val DELAY_MS = "delay_ms"
        private const val PAIR_DELAY_MS = "pair_delay_ms"
    }

    private fun store() = factory.get(profileManager.activeProfileId.value, FEATURE)

    private fun key(routeKey: String) = intPreferencesKey("$DELAY_MS|$routeKey")

    private fun pairStorageKey(pairKey: String) = intPreferencesKey("$PAIR_DELAY_MS|$pairKey")

    suspend fun saveDelayMs(routeKey: String, delayMs: Int?) {
        store().edit { prefs ->
            val key = key(routeKey)
            if (delayMs != null && delayMs != 0) {
                prefs[key] = delayMs
            } else {
                prefs.remove(key)
            }
        }
    }

    suspend fun loadDelayMs(routeKey: String): Int? {
        return store().data.first()[key(routeKey)]
    }

    /** Delay for one video and separate audio source pair, kept apart from device route delays. */
    suspend fun savePairDelayMs(pairKey: String, delayMs: Int?) {
        if (pairKey.isBlank()) return
        store().edit { prefs ->
            val storageKey = pairStorageKey(pairKey)
            if (delayMs != null && delayMs != 0) prefs[storageKey] = delayMs else prefs.remove(storageKey)
        }
    }

    suspend fun loadPairDelayMs(pairKey: String): Int? {
        if (pairKey.isBlank()) return null
        return store().data.first()[pairStorageKey(pairKey)]
    }
}
