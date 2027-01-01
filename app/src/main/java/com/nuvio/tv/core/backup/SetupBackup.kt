package com.nuvio.tv.core.backup

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.datastore.preferences.core.edit
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.plugin.PluginManager
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.HomeCatalogSettingsSyncService
import com.nuvio.tv.core.sync.PluginSyncService
import com.nuvio.tv.core.sync.ProfileSettingsSyncService
import com.nuvio.tv.core.sync.ProfileSyncService
import com.nuvio.tv.core.sync.StartupSyncService
import com.nuvio.tv.core.sync.SyncClientIdentity
import com.nuvio.tv.core.sync.WatchStateMutationStore
import com.nuvio.tv.core.sync.putSyncOriginClientId
import com.nuvio.tv.core.sync.sanitizeSyncError
import com.nuvio.tv.core.sync.shouldExcludePreferenceFromProfileSettingsSync
import com.nuvio.tv.data.local.LibraryPreferences
import com.nuvio.tv.data.local.PluginDataStore
import com.nuvio.tv.data.local.PluginSyncProfile
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchProgressPreferences
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.domain.model.RemotePluginInfo
import com.nuvio.tv.domain.model.SavedLibraryItem
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.model.WatchedItem
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.sync.LiveTvDriveSync
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The whole setup as one JSON file a person keeps themself: the Live TV setup that syncs between
 * TVs, and for every profile its settings, add-ons, collections, library and watch history.
 *
 * Sign-ins (the Nuvio account, tracking services, debrid keys, YouTube) are never in it, nor is a
 * profile's PIN. Restoring replaces settings and lists; library and watch history are added to
 * what's here, so a newer position on this TV is never lost.
 */
@Singleton
class SetupBackup @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profileManager: ProfileManager,
    private val factory: ProfileDataStoreFactory,
    private val settings: ProfileSettingsSyncService,
    private val profileSync: ProfileSyncService,
    private val homeCatalogs: HomeCatalogSettingsSyncService,
    private val addonRepository: AddonRepository,
    private val liveTv: LiveTvPreferences,
    private val liveTvRepository: LiveTvRepository,
    private val driveSync: LiveTvDriveSync,
    private val library: LibraryPreferences,
    private val watched: WatchedItemsPreferences,
    private val progress: WatchProgressPreferences,
    private val mutations: WatchStateMutationStore,
    private val startupSync: StartupSyncService,
    private val plugins: PluginManager,
    private val pluginStore: PluginDataStore,
    private val pluginSync: PluginSyncService,
    private val authManager: AuthManager,
    private val postgrest: Postgrest,
    private val syncClientIdentity: SyncClientIdentity
) {
    enum class Restore { IDLE, WORKING, DONE, PARTLY }

    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _restore = MutableStateFlow(Restore.IDLE)
    val restore: StateFlow<Restore> = _restore

    // ---------- saving ----------

    suspend fun export(): String = withContext(Dispatchers.IO) {
        val root = JSONObject()
            .put("app", SetupBackupFormat.APP)
            .put("format", SetupBackupFormat.VERSION)
            .put("savedAt", System.currentTimeMillis())
            .put("device", Build.MODEL.orEmpty())
            .put("version", BuildConfig.VERSION_NAME)
            .put("liveTv", liveTv.exportForSync())
        // Profiles with their own Google Drive are left out of the shared setup, so they come separately.
        val own = JSONObject()
        liveTv.profilesWithOwnDriveSync.forEach { id -> own.put(id.toString(), liveTv.exportForSync(id)) }
        root.put("liveTvProfiles", own)
        root.put("oneTube", SetupBackupFormat.encodeAll(oneTubePrefs().all.filterKeys { it != "last_tab" }))
        val profiles = JSONArray()
        val ids = profileManager.knownProfileIds()
        profileManager.profiles.first { list -> ids.all { id -> list.any { it.id == id } } }
            .forEach { profiles.put(exportProfile(it)) }
        root.put("profiles", profiles).toString()
    }

    private suspend fun exportProfile(profile: UserProfile): JSONObject {
        val id = profile.id
        val out = JSONObject()
            .put("id", id)
            .put("name", profile.name)
            .put("color", profile.avatarColorHex)
            .put("usesPrimaryAddons", profile.usesPrimaryAddons)
            .put("usesPrimaryPlugins", profile.usesPrimaryPlugins)
            .put("avatarId", profile.avatarId)
            .put("avatarUrl", profile.avatarUrl)
            .put("backgroundId", profile.profileBackgroundId)
            .put("backgroundUrl", profile.profileBackgroundUrl)
            .put("settings", JSONObject(settings.exportForBackup(id).toString()))
        val device = JSONObject()
        DEVICE_FEATURES.forEach { f -> device.put(f, SetupBackupFormat.encode(read(id, f)) { isDeviceSetting(f, it) }) }
        out.put("deviceSettings", device)
        val stores = JSONObject()
        STORES.forEach { (feature, keep) -> stores.put(feature, SetupBackupFormat.encode(read(id, feature), keep)) }
        out.put("stores", stores)
        if (id == 1 || !profile.usesPrimaryPlugins) out.put("plugins", exportPlugins(id))
        out.putOpt("oneTubeLibrary", com.nuvio.tv.youtube.OneTubeLibrary.export(context, id))
        out.put("library", rows(library.getAllItems(id)))
        out.put("watched", rows(watched.getAllItems(id)))
        out.put("progress", rows(progress.getAllRawEntries(id).values))
        return out
    }

    private suspend fun exportPlugins(profileId: Int): JSONObject = withContext(PluginSyncProfile(profileId)) {
        val scrapers = pluginStore.scrapers.first()
        val repos = JSONArray()
        pluginStore.repositories.first().forEach { repo ->
            repos.put(
                JSONObject().put("url", repo.url).put("type", repo.type.name)
                    .put("off", JSONArray(scrapers.filter { it.repositoryId == repo.id && !it.enabled }.map { it.name }))
            )
        }
        JSONObject().put("on", pluginStore.pluginsEnabled.first()).put("repositories", repos)
    }

    private fun rows(items: Collection<Any>): JSONArray = JSONArray().also { out ->
        items.forEach { out.put(JSONObject(gson.toJson(it))) }
    }

    // ---------- reading a file ----------

    internal sealed interface Read {
        class Ready(val root: JSONObject, val kind: SetupBackupFormat.Kind, val preview: BackupPreview) : Read
        data object TooNew : Read
        data object NotABackup : Read
    }

    internal fun read(text: String): Read {
        val root = SetupBackupFormat.parse(text) ?: return Read.NotABackup
        return when (val kind = SetupBackupFormat.kindOf(root, liveTv::syncHasSources)) {
            SetupBackupFormat.Kind.TOO_NEW -> Read.TooNew
            SetupBackupFormat.Kind.NOT_A_BACKUP -> Read.NotABackup
            else -> Read.Ready(root, kind, SetupBackupFormat.preview(root, kind))
        }
    }

    // ---------- restoring ----------

    /** Runs to the end even when the page that started it is closed. */
    internal fun startRestore(file: Read.Ready) {
        if (_restore.value == Restore.WORKING) return
        _restore.value = Restore.WORKING
        scope.launch {
            _restore.value = if (restore(file)) Restore.DONE else Restore.PARTLY
        }
    }

    fun clearResult() {
        if (_restore.value != Restore.WORKING) _restore.value = Restore.IDLE
    }

    /** True when every part went in. A part that fails is skipped; the others still go in. */
    internal suspend fun restore(file: Read.Ready): Boolean = mutex.withLock {
        var ok = true
        suspend fun part(name: String, block: suspend () -> Unit) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ok = false
                Log.w(TAG, "Backup part not restored: $name (${sanitizeSyncError(e)})")
            }
        }
        val root = file.root
        val live = SetupBackupFormat.liveTvOf(root)
        if (file.kind == SetupBackupFormat.Kind.LIVE_TV) {
            part("live tv") { driveSync.applyLocally(live) }
            return@withLock ok
        }
        val profiles = root.optJSONArray("profiles").objects().filter { it.optInt("id") in 1..ProfileManager.MAX_PROFILES }
        var listOk = false
        part("profile list") { restoreProfileList(profiles); listOk = true }
        // Without its profile, a profile's data would land in one that doesn't exist.
        val present = profileManager.knownProfileIds().toSet()
        if (listOk) part("live tv") { restoreLiveTv(live, root.optJSONObject("liveTvProfiles"), present) }
        part("onetube") {
            root.optJSONObject("oneTube")?.let { saved -> oneTubePrefs().edit().also { SetupBackupFormat.decode(saved, it) }.apply() }
        }
        val sameDevice = root.optString("device") == Build.MODEL.orEmpty()
        val restored = profiles.filter { it.optInt("id") in present }
        restored.forEach { p ->
            val id = p.optInt("id")
            part("settings $id") {
                p.optJSONObject("settings")?.let { settings.restoreFromBackup(id, Json.parseToJsonElement(it.toString()) as JsonObject) }
            }
            if (sameDevice) part("device settings $id") {
                DEVICE_FEATURES.forEach { f -> write(id, f, p.optJSONObject("deviceSettings")?.optJSONObject(f)) { isDeviceSetting(f, it) } }
            }
            STORES.forEach { (feature, keep) ->
                part("$feature $id") { write(id, feature, p.optJSONObject("stores")?.optJSONObject(feature), keep) }
            }
            part("library $id") { library.addMissingItems(read<SavedLibraryItem>(p, "library").filter { (it.id as String?) != null && (it.type as String?) != null }, id) }
            part("onetube library $id") { p.textOrNull("oneTubeLibrary")?.let { com.nuvio.tv.youtube.OneTubeLibrary.restore(context, id, it) } }
            part("watched $id") { restoreWatched(id, read(p, "watched")) }
            part("progress $id") { restoreProgress(id, read(p, "progress")) }
        }
        if (authManager.isAuthenticated) {
            restored.forEach { p ->
                val id = p.optInt("id")
                part("account $id") { saveToAccount(id, p.optBoolean("usesPrimaryAddons") && id != 1) }
            }
            part("account home rows") { saveHomeRowsToAccount() }
        }
        // Plugins are downloaded again from their addresses.
        restored.forEach { p -> part("plugins ${p.optInt("id")}") { restorePlugins(p.optInt("id"), p.optJSONObject("plugins")) } }
        if (authManager.isAuthenticated) startupSync.requestSyncNow(includeProfileSettings = false)
        ok
    }

    private suspend fun restoreProfileList(saved: List<JSONObject>) {
        if (saved.isEmpty()) return
        val here = profileManager.knownProfileIds()
        val current = profileManager.profiles.first { list -> here.all { id -> list.any { it.id == id } } }
        val fromFile = saved.map { p ->
            UserProfile(
                id = p.optInt("id"),
                name = p.optString("name"),
                avatarColorHex = p.textOrNull("color") ?: "#1E88E5",
                usesPrimaryAddons = p.optBoolean("usesPrimaryAddons"),
                usesPrimaryPlugins = p.optBoolean("usesPrimaryPlugins"),
                avatarId = p.textOrNull("avatarId"),
                avatarUrl = p.textOrNull("avatarUrl"),
                profileBackgroundId = p.textOrNull("backgroundId"),
                profileBackgroundUrl = p.textOrNull("backgroundUrl")
            )
        }
        val ids = fromFile.mapTo(HashSet()) { it.id }
        // Profiles only on this TV stay as they are.
        val merged = (current.filter { it.id !in ids } + fromFile).sortedBy { it.id }
        profileManager.replaceAllProfiles(merged)
        withTimeoutOrNull(5_000) { profileManager.profiles.first { list -> ids.all { id -> list.any { it.id == id } } } }
        // The account's list would otherwise come back and remove the profiles just added.
        if (authManager.isAuthenticated) profileSync.pushToRemote().getOrThrow()
    }

    private suspend fun restoreLiveTv(shared: JSONObject, separate: JSONObject?, present: Set<Int>) {
        driveSync.applyLocally(shared)
        val apart = separate?.keys()?.asSequence()?.mapNotNull { it.toIntOrNull() }?.toSet().orEmpty()
        (apart + liveTv.profilesWithOwnDriveSync).filter { it in present && it != 1 }.forEach { id ->
            val changed = liveTv.importFromSync(separate?.optJSONObject(id.toString()) ?: shared, id)
            liveTvRepository.reloadAfterSync(changed)
        }
    }

    private suspend fun restoreWatched(profileId: Int, saved: List<WatchedItem>) {
        fun key(i: WatchedItem) = Triple(i.contentId, i.season, i.episode)
        val here = watched.getAllItems(profileId).mapTo(HashSet(), ::key)
        val missing = saved.filter { (it.contentId as String?) != null && here.add(key(it)) }
        watched.markAsWatchedBatch(missing, profileId)
        mutations.queueWatchedUpserts(missing, profileId)
    }

    private suspend fun restoreProgress(profileId: Int, saved: List<WatchProgress>) {
        fun key(p: WatchProgress) = if (p.season != null && p.episode != null) "${p.contentId}_s${p.season}e${p.episode}" else p.contentId
        val here = progress.getAllRawEntries(profileId)
        val newer = saved.filter { (it.contentId as String?) != null && (here[key(it)]?.lastWatched ?: -1L) < it.lastWatched }
            .sortedBy { it.lastWatched }
        val applied = progress.saveProgressBatch(newer, profileId)
        mutations.queueProgressUpserts(applied.associateBy(::key), profileId)
    }

    private suspend fun restorePlugins(profileId: Int, saved: JSONObject?) {
        val repos = saved?.optJSONArray("repositories").objects().filter { it.optString("url").isNotBlank() }
        if (saved == null) return
        withContext(PluginSyncProfile(profileId)) {
            pluginStore.setPluginsEnabled(saved.optBoolean("on", true))
            if (repos.isEmpty()) return@withContext
            plugins.reconcileWithRemoteRepoUrls(repos.map { RemotePluginInfo(it.optString("url"), it.textOrNull("type")) }, removeMissingLocal = true)
            val byUrl = pluginStore.repositories.first().associateBy { it.url.trimEnd('/') }
            repos.forEach { r ->
                val repo = byUrl[r.optString("url").trimEnd('/')] ?: return@forEach
                val off = r.optJSONArray("off")?.let { a -> (0 until a.length()).mapTo(HashSet()) { a.optString(it) } }.orEmpty()
                pluginStore.scrapers.first().filter { it.repositoryId == repo.id && it.enabled && it.name in off }
                    .forEach { plugins.toggleScraper(it.id, false) }
            }
            if (authManager.isAuthenticated) pluginSync.pushToRemote().getOrThrow()
        }
    }

    // ---------- the account ----------

    /**
     * Add-ons and collections are read back from the account whenever a profile opens, so the
     * account gets the restored ones straight away, for every profile and not just the open one.
     */
    private suspend fun saveToAccount(profileId: Int, usesPrimaryAddons: Boolean) {
        if (!usesPrimaryAddons) {
            val stored = read(profileId, ADDONS).asMap().mapKeys { it.key.name }
            val urls = runCatching { JsonParser.parseString(stored[ADDON_URLS] as String).asJsonArray.map { it.asString } }.getOrNull()
            if (urls != null) {
                val names = runCatching { JSONObject(stored[ADDON_NAMES] as String) }.getOrDefault(JSONObject())
                val states = runCatching { JSONObject(stored[ADDON_STATES] as String) }.getOrDefault(JSONObject())
                push("sync_push_addons", buildJsonObject {
                    put("p_addons", buildJsonArray {
                        urls.forEachIndexed { index, url ->
                            addJsonObject {
                                put("url", url)
                                put("sort_order", index)
                                put("enabled", states.optBoolean(url, true))
                                names.textOrNull(url)?.let { put("name", it) }
                            }
                        }
                    })
                    put("p_profile_id", profileId)
                    putSyncOriginClientId(syncClientIdentity)
                })
            }
        }
        val collections = read(profileId, COLLECTIONS).asMap().entries.firstOrNull { it.key.name == "collections_json" }?.value as? String
        if (!collections.isNullOrBlank()) push("sync_push_collections", buildJsonObject {
            put("p_profile_id", profileId)
            put("p_collections_json", Json.parseToJsonElement(collections) as? JsonArray ?: JsonArray(emptyList()))
            putSyncOriginClientId(syncClientIdentity)
        })
    }

    private suspend fun push(name: String, params: JsonObject) {
        try {
            postgrest.rpc(name, params)
        } catch (e: Exception) {
            if (!authManager.refreshSessionIfJwtExpired(e)) throw e
            postgrest.rpc(name, params)
        }
    }

    /** The open profile's Home rows. They are named after the add-ons, so those have to load first. */
    private suspend fun saveHomeRowsToAccount() {
        val stored = read(profileManager.activeProfileId.value, ADDONS).asMap().mapKeys { it.key.name }
        val wanted = runCatching { JsonParser.parseString(stored[ADDON_URLS] as String).asJsonArray.size() }.getOrDefault(0)
        withTimeoutOrNull(20_000) { addonRepository.getInstalledAddons().first { it.size >= wanted } }
        homeCatalogs.pushToRemote(reason = "backup restored").getOrThrow()
    }

    // ---------- helpers ----------

    private suspend fun read(profileId: Int, feature: String) = factory.get(profileId, feature).data.first()

    private suspend fun write(profileId: Int, feature: String, saved: JSONObject?, keep: (String) -> Boolean) {
        if (saved == null || saved.length() == 0) return
        factory.get(profileId, feature).edit { SetupBackupFormat.decode(saved, it, keep) }
    }

    private inline fun <reified T : Any> read(profile: JSONObject, name: String): List<T> =
        profile.optJSONArray(name).objects().mapNotNull { runCatching { gson.fromJson(it.toString(), T::class.java) }.getOrNull() }

    private fun oneTubePrefs() = context.getSharedPreferences("youtube_settings", Context.MODE_PRIVATE)

    internal companion object {
        private const val TAG = "SetupBackup"
        private const val ADDONS = "addon_preferences"
        private const val ADDON_URLS = "installed_addon_urls_ordered"
        private const val ADDON_NAMES = "addon_user_set_names"
        private const val ADDON_STATES = "installed_addon_enabled_states"
        private const val COLLECTIONS = "collections"
        private const val LAYOUT = "layout_settings"

        /** The settings that belong to one TV (player, buffer, picture): put back only on the same model. */
        private val DEVICE_FEATURES = listOf("player_settings", "trailer_settings")

        /** What the player noted about this TV by itself, not something anyone chose. */
        private val NOTES = setOf("last_playback_diagnostics_json", "audio_rejections_seen", "audio_rejections_confirmed", "tunnel_dead_audio_classes", "tunnel_dead_audio_signature")

        fun isDeviceSetting(feature: String, key: String) = shouldExcludePreferenceFromProfileSettingsSync(feature, key) && key !in NOTES

        private val HOME_ROWS = setOf("home_catalog_order_keys", "disabled_home_catalog_keys", "custom_catalog_titles")

        /** Stores copied as they are, and which of their keys. */
        private val STORES: List<Pair<String, (String) -> Boolean>> = listOf(
            ADDONS to { k: String -> k == ADDON_URLS || k == ADDON_NAMES || k == ADDON_STATES },
            COLLECTIONS to { k: String -> k == "collections_json" },
            LAYOUT to { k: String -> k in HOME_ROWS },
            "curio" to { _: String -> true },
            // Road maps made here and added from others, with which ones show on Home.
            "franchise_roadmaps" to { _: String -> true }
        )
    }
}
