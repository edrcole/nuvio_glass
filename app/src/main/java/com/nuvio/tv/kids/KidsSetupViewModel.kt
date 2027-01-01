package com.nuvio.tv.kids

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.HomeSnapshotFiles
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.franchise.FranchiseNode
import com.nuvio.tv.franchise.FranchisePack
import com.nuvio.tv.franchise.FranchiseRepository
import com.nuvio.tv.livetv.data.LiveTvChannelStore
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.parental.RecoveryCode
import com.nuvio.tv.livetv.ui.allowedLiveTvChannels
import com.nuvio.tv.youtube.AccountScope
import com.nuvio.tv.youtube.OneTubeLibrary
import com.nuvio.tv.youtube.YouTubeAccountScopes
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** One group of the parent's channels. */
data class KidsGroup(val name: String, val channels: List<LiveChannel>)

data class KidsTubeState(val following: List<KidsTubeChannel> = emptyList(), val found: List<KidsTubeChannel>? = null, val busy: Boolean = false, val failed: Boolean = false)

/** The highest rating in a road map, once it has been looked up; [unknown] titles have none. */
data class KidsRoadRating(val highest: String?, val unknown: Int)

/** Behind the parent's page: what can be picked comes from the profile in use, what is picked is saved for the kids profile. */
@HiltViewModel
class KidsSetupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profiles: ProfileManager,
    private val channels: LiveTvChannelStore,
    private val live: LiveTvRepository,
    private val livePrefs: LiveTvPreferences,
    private val roads: FranchiseRepository,
    private val ratings: KidsRatings,
    private val layouts: LayoutPreferenceDataStore
) : ViewModel() {
    val all: StateFlow<Map<Int, KidsRules>> = KidsProfiles.all
    init { live.ensureLoaded() }

    val from: Int get() = profiles.activeProfileId.value

    fun change(profile: Int, how: (KidsRules) -> KidsRules) = KidsProfiles.change(context, profile) { before ->
        // What was picked comes from the profile in use.
        how(before).let { if (it != before && from != profile) it.copy(from = from) else it }
    }

    /** Turns [profile] into a kids profile. Returns the code that opens it when the PIN is forgotten. */
    fun setPin(profile: Int, pin: String): String {
        val code = RecoveryCode.create()
        change(profile) { it.copy(on = true, pin = KidsProfiles.seal(pin), recovery = RecoveryCode.seal(code)) }
        // A child never gets the page that asks for a layout.
        kept.launch { layouts.chooseLayoutOf(profile) }
        return RecoveryCode.shown(code)
    }

    /** Home's saved rows were made with the rules before. */
    fun forgetHome(profile: Int) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { HomeSnapshotFiles.clear(context.cacheDir, profile) } }
    }

    fun layout(profile: Int): Flow<HomeLayout> = layouts.layoutOf(profile)
    fun setLayout(profile: Int, layout: HomeLayout) { viewModelScope.launch { layouts.setLayoutOf(profile, layout) } }

    // ------------------------------------------------------------------ Live TV

    /** Null until the profile in use has its channels. */
    val groups: StateFlow<List<KidsGroup>?> = combine(channels.displayChannels, livePrefs.userState, livePrefs.settings) { list, user, settings ->
        allowedLiveTvChannels(list, user, settings).groupBy { it.group }.map { (g, l) -> KidsGroup(g, l.distinctBy { it.key }) }.takeIf { it.isNotEmpty() }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, 0), null)

    /** The kids profile needs the playlists its channels are in. */
    fun giveChannels(profile: Int) {
        if (KidsProfiles.rules(profile).live.isEmpty()) return
        val source = from
        kept.launch {
            try {
                livePrefs.copyProfileChoices(source, profile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("KidsSetup", "Channels not copied: ${e.javaClass.simpleName}")
            }
        }
    }

    // ------------------------------------------------------------------ OneTube

    private val _tube = MutableStateFlow(KidsTubeState())
    val tube: StateFlow<KidsTubeState> = _tube.asStateFlow()
    private var tubeJob: Job? = null

    private fun MediaItem.asChannel(): KidsTubeChannel? {
        val id = channelId?.takeIf { it.startsWith("UC") } ?: return null
        return KidsTubeChannel(id, title?.takeIf { it.isNotBlank() } ?: return null, cardImageUrl)
    }

    fun openTube() {
        tubeJob?.cancel()
        tubeJob = viewModelScope.launch {
            _tube.value = KidsTubeState(busy = true)
            val list = withContext(Dispatchers.IO) {
                val kept = OneTubeLibrary.library(context).channels.map { KidsTubeChannel(it.id, it.name, it.image) }
                val account = runCatching {
                    val engine = YouTubeAccountScopes.engine(context, AccountScope.ONETUBE)
                    if (engine.signInService.isSigned) engine.contentService.subscribedChannels?.mediaItems.orEmpty().mapNotNull { it.asChannel() } else emptyList()
                }.getOrDefault(emptyList())
                (kept + account).distinctBy { it.id }.sortedBy { it.name.lowercase() }
            }
            _tube.value = _tube.value.copy(following = list, busy = false)
        }
    }

    fun searchTube(query: String) {
        tubeJob?.cancel()
        if (query.isBlank()) {
            _tube.value = _tube.value.copy(found = null, busy = false, failed = false)
            return
        }
        tubeJob = viewModelScope.launch {
            _tube.value = _tube.value.copy(found = emptyList(), busy = true, failed = false)
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    YouTubeAccountScopes.engine(context, AccountScope.ONETUBE).contentService.getSearchObserve(query.trim(), SearchOptions.TYPE_CHANNEL).blockingFirst()
                        .flatMap { it.mediaItems.orEmpty() }.mapNotNull { it.asChannel() }.distinctBy { it.id }
                }
            }
            _tube.value = _tube.value.copy(found = r.getOrDefault(emptyList()), busy = false, failed = r.isFailure)
        }
    }

    // ------------------------------------------------------------------ road maps

    val packs: StateFlow<List<FranchisePack>?> = roads.state.map { s -> s?.packs?.sortedBy { it.name.lowercase() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, 0), null)

    private val _roadRatings = MutableStateFlow<Map<String, KidsRoadRating>>(emptyMap())
    val roadRatings: StateFlow<Map<String, KidsRoadRating>> = _roadRatings.asStateFlow()
    private val asked = HashSet<String>()

    private fun FranchiseNode.ids(): Set<String> = setOfNotNull(imdb, tmdb?.let { KidsRatings.tmdbKey(it, tv) })

    /** Looks up a road map's highest rating while its line is on screen. */
    fun wantRating(pack: FranchisePack) {
        if (!asked.add(pack.id)) return
        viewModelScope.launch {
            val found = coroutineScope {
                pack.nodes.distinctBy { it.ids() }.map { n ->
                    async { ratings.find(n.tmdb?.let { "tmdb:$it" } ?: n.imdb.orEmpty(), if (n.tv) "series" else "movie", imdb = n.imdb) }
                }.awaitAll()
            }
            if (found.any { it.failed }) asked.remove(pack.id)
            _roadRatings.value = _roadRatings.value + (pack.id to KidsRoadRating(KidsAges.highest(found.mapNotNull { it.rating }), found.count { it.rating == null }))
        }
    }

    fun flipRoad(profile: Int, pack: FranchisePack) {
        val was = pack.id in KidsProfiles.rules(profile).roads
        change(profile) { r ->
            r.copy(roads = if (was) r.roads - pack.id else r.roads + (pack.id to KidsRoad(pack.name, pack.nodes.flatMap { it.ids() }.toSet())))
        }
        // One you made or added is only in your own profile, so the child gets a copy.
        if (!was) kept.launch { roads.giveRoad(pack, from, profile) }
    }

    private companion object {
        /** What has to be finished after the page is closed. */
        val kept = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
