package com.nuvio.tv.franchise

import kotlinx.coroutines.flow.collectLatest
import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tmdb.TmdbImages
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.remote.api.TmdbAggregateCreditsResponse
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbRecommendationResult
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.livetv.data.BackgroundWork
import com.nuvio.tv.livetv.data.ForkHttp
import com.nuvio.tv.livetv.startup.AppSettled
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** What this profile chose on its road maps. */
@Immutable
data class FranchiseChoices(
    /** Only hidden franchises are kept, so new ones show up by themselves. */
    val hidden: Set<String> = emptySet(),
    /** Newly added franchises this profile has already opened. */
    val opened: Set<String> = emptySet(),
    val routes: Map<String, String> = emptyMap()
) {
    fun encode(): String = JSONObject().put("hidden", JSONArray(hidden)).put("opened", JSONArray(opened))
        .put("routes", JSONObject(routes)).toString()

    companion object {
        fun decode(json: String?): FranchiseChoices = runCatching {
            val o = JSONObject(json ?: return FranchiseChoices())
            fun set(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).mapTo(LinkedHashSet()) { a.getString(it) } }.orEmpty()
            fun map(k: String) = o.optJSONObject(k)?.let { m -> m.keys().asSequence().associateWith { m.getString(it) } }.orEmpty()
            FranchiseChoices(set("hidden"), set("opened"), map("routes"))
        }.getOrDefault(FranchiseChoices())
    }
}

/** Everything the road maps are drawn from. */
@Immutable
data class FranchiseState(
    val packs: List<FranchisePack>,
    val choices: FranchiseChoices,
    val watched: WatchedSnapshot,
    val counts: Map<Int, Map<Int, Int>>,
    val added: Set<String>,
    /** When the saved packs were last current, set while GitHub can't be reached. */
    val offlineSince: Long?
) {
    fun pack(id: String): FranchisePack? = packs.firstOrNull { it.id == id }
    fun route(pack: FranchisePack): FranchiseRoute = pack.route(choices.routes[pack.id])
    fun stops(pack: FranchisePack, route: FranchiseRoute = route(pack)): List<FranchiseStop> =
        pack.nodesOf(route).map { FranchiseProgress.resolve(it, watched, it.tmdb?.let(counts::get)) }

    /** Your own road maps and the ones you added. */
    val own: List<FranchisePack> get() = packs.filter { it.origin != RoadOrigin.APP }

    fun isNew(pack: FranchisePack): Boolean = pack.id in added && pack.id !in choices.opened

    fun cover(p: FranchisePack): FranchiseCover {
        val route = route(p)
        val stops = stops(p, route)
        return FranchiseCover(p, route, stops, stops.count { it.isWatched }, isNew(p))
    }

    /** Franchises on Home: the ones under way first, then your own, then newly added ones, then by popularity. */
    fun covers(): List<FranchiseCover> = packs.filter { it.id !in choices.hidden }.map(::cover).sortedWith(
        compareByDescending<FranchiseCover> { it.underWay }.thenByDescending { it.pack.origin != RoadOrigin.APP }.thenByDescending { it.isNew }
    )
}

@Immutable
data class FranchiseCover(
    val pack: FranchisePack, val route: FranchiseRoute, val stops: List<FranchiseStop>, val watched: Int, val isNew: Boolean
) {
    val underWay: Boolean = watched < stops.size && (watched > 0 || stops.any { it.status == StopStatus.IN_PROGRESS })
    val nextUp: FranchiseStop? = FranchiseProgress.nextUp(stops)
    val share: Float get() = watched.toFloat() / stops.size
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@Singleton
class FranchiseRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val watchProgress: WatchProgressRepository,
    private val profiles: ProfileManager,
    private val stores: ProfileDataStoreFactory,
    private val tmdb: TmdbService,
    private val tmdbApi: TmdbApi,
    private val icons: RoadIcons,
    private val share: RoadShareService
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = File(context.filesDir, "franchises")
    private val store = FranchisePackStore(dir, { context.assets.open("franchises/$it") }, ForkHttp.builder().build())

    private val loaded = MutableStateFlow<FranchisePackStore.Loaded?>(null)
    private val updateFailed = MutableStateFlow(false)

    /** Where titles go in their stories, from the app's own road maps. */
    @Volatile private var stories: Pair<List<FranchisePack>, RoadStory>? = null
    internal val story: RoadStory
        get() {
            val packs = loaded.value?.packs.orEmpty()
            return stories?.takeIf { it.first === packs }?.second ?: RoadStory(packs).also { stories = packs to it }
        }

    // ------------------------------------------------------------------ this profile

    private fun choiceStore(profile: Int) = stores.get(profile, "franchise_roadmaps")

    private val choices: Flow<FranchiseChoices> = profiles.activeProfileId
        .flatMapLatest { choiceStore(it).data.map { p -> FranchiseChoices.decode(p[CHOICES]) } }
        .distinctUntilChanged()

    private fun choose(change: (FranchiseChoices) -> FranchiseChoices) {
        val profile = profiles.activeProfileId.value
        scope.launch {
            choiceStore(profile).edit { it[CHOICES] = change(FranchiseChoices.decode(it[CHOICES])).encode() }
        }
    }

    fun setHidden(ids: Set<String>) = choose { it.copy(hidden = ids) }
    fun chooseRoute(pack: String, route: String) = choose { it.copy(routes = it.routes + (pack to route)) }
    fun markOpened(pack: String) {
        if (loaded.value?.added?.contains(pack) == true) choose { it.copy(opened = it.opened + pack) }
    }

    // ------------------------------------------------------------------ road maps people made

    /** The road maps this profile made, newest first. */
    val mine: Flow<List<RoadMap>> = roads(MINE, RoadMap::fromJson)
    /** The ones it added from the community. */
    val addedRoads: Flow<List<AddedRoad>> = roads(ADDED, AddedRoad::fromJson)
    /** The name others see on what this profile shares; empty = anonymous. */
    val makerName: Flow<String> = profiles.activeProfileId.flatMapLatest { choiceStore(it).data.map { p -> p[MAKER].orEmpty() } }.distinctUntilChanged()

    private fun <T> roads(key: Preferences.Key<String>, read: (JSONObject) -> T?): Flow<List<T>> = profiles.activeProfileId
        .flatMapLatest { choiceStore(it).data.map { p -> p[key] } }.distinctUntilChanged()
        .map { json -> list(json, read) }.flowOn(Dispatchers.Default)

    private fun <T> list(json: String?, read: (JSONObject) -> T?): List<T> = runCatching {
        val a = JSONArray(json ?: return emptyList())
        (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(read) }
    }.getOrDefault(emptyList())

    private suspend fun changeMine(change: (List<RoadMap>) -> List<RoadMap>) {
        choiceStore(profiles.activeProfileId.value).edit { p ->
            p[MINE] = JSONArray(change(list(p[MINE], RoadMap::fromJson)).map { it.toJson() }).toString()
        }
    }

    /** Saves a new road map in front of the others, or a changed one in its place. */
    suspend fun saveRoad(map: RoadMap) {
        changeMine { l ->
            val old = l.firstOrNull { it.id == map.id }
            val new = map.copy(changed = RoadSync.after(old), keptBy = old?.keptBy)
            if (old != null) l.map { if (it.id == map.id) new else it } else listOf(new) + l
        }
        syncSoon()
    }

    suspend fun deleteRoad(id: String) {
        choiceStore(profiles.activeProfileId.value).edit { p ->
            val l = list(p[MINE], RoadMap::fromJson)
            l.firstOrNull { it.id == id }?.let { m -> m.keptBy?.let { p[GONE] = RoadSync.gone(RoadSync.gone(p[GONE]) + RoadGone(id, it, RoadSync.after(m))) } }
            p[MINE] = JSONArray(l.filterNot { it.id == id }.map { it.toJson() }).toString()
        }
        syncSoon()
    }

    suspend fun setShare(id: String, share: RoadShare?) {
        changeMine { l -> l.map { if (it.id == id) it.copy(share = share, changed = RoadSync.after(it)) else it } }
        syncSoon()
    }

    // ------------------------------------------------------------------ the same road maps on every device

    private val syncLock = Mutex()
    /** Whether the account has this profile's road maps, as of the last try. */
    private val _synced = MutableStateFlow(false)
    val synced: StateFlow<Boolean> = _synced
    fun syncSoon() { scope.launch { syncRoads() } }

    /** Makes this profile's road maps the same here and on the account. The newest version of each one wins. */
    suspend fun syncRoads() = syncLock.withLock {
        val me = share.account
        if (me == null || !share.canShare) {
            _synced.value = false
            return@withLock
        }
        val profile = profiles.activeProfileId.value
        val store = choiceStore(profile)
        try {
            val there = share.kept(profile)
            var plan: RoadSync.Plan? = null
            store.edit { p ->
                val next = RoadSync.plan(list(p[MINE], RoadMap::fromJson), RoadSync.gone(p[GONE]), there, me)
                plan = next
                p[MINE] = JSONArray(next.maps.map { it.toJson() }).toString()
                p[GONE] = RoadSync.gone(next.gone)
            }
            val todo = plan ?: return@withLock
            for (g in todo.gone) {
                if (g.account != me) continue
                share.keep(profile, g.id, g.at, null)
                store.edit { p -> p[GONE] = RoadSync.gone(RoadSync.gone(p[GONE]).filterNot { it.id == g.id }) }
            }
            for (m in todo.send) {
                val at = try {
                    share.keep(profile, m.id, m.changed, m.forAccount())
                } catch (e: RoadShareException) {
                    // One that is too large, or that changed somewhere else just now, doesn't hold up the others.
                    if (e.code in setOf(400, 409, 413)) continue else throw e
                }
                store.edit { p ->
                    p[MINE] = JSONArray(list(p[MINE], RoadMap::fromJson).map { x ->
                        // Changed again in the meantime: that version goes next time.
                        (if (x.id != m.id) x else if (x.changed == m.changed) x.copy(changed = at, keptBy = me) else x.copy(keptBy = me)).toJson()
                    }).toString()
                }
            }
            _synced.value = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _synced.value = false
            Log.w(TAG, "Road maps not synced: ${(e as? RoadShareException)?.code ?: e.javaClass.simpleName}")
        }
    }

    /** Whether [map] is on the account that is signed in now. */
    fun isKept(map: RoadMap): Boolean = map.keptBy != null && map.keptBy == share.account

    /** Brings the shared ones up to date with what the server says. One it no longer has isn't shared anymore. */
    suspend fun updateShares(account: String, now: Map<String, RoadShare>) = changeMine { l ->
        l.map { m ->
            val s = m.share?.takeIf { it.account == account } ?: return@map m
            m.copy(share = now[s.id]?.copy(account = s.account, sent = s.sent))
        }
    }

    suspend fun addRoad(road: AddedRoad) = changeAdded { l -> if (l.any { it.id == road.id }) l.map { if (it.id == road.id) road else it } else listOf(road) + l }
    suspend fun removeRoad(id: String) = changeAdded { l -> l.filterNot { it.id == id } }
    private suspend fun changeAdded(change: (List<AddedRoad>) -> List<AddedRoad>) {
        choiceStore(profiles.activeProfileId.value).edit { p ->
            p[ADDED] = JSONArray(change(list(p[ADDED], AddedRoad::fromJson)).map { it.toJson() }).toString()
        }
    }

    /** Puts a road map profile [from] made or added in profile [to] as well. The app's own are there already. */
    suspend fun giveRoad(pack: FranchisePack, from: Int, to: Int) {
        if (from == to || pack.origin == RoadOrigin.APP) return
        val source = choiceStore(from).data.first()
        choiceStore(to).edit { p ->
            list(source[MINE], RoadMap::fromJson).firstOrNull { it.pack()?.id == pack.id }?.let { m ->
                val copy = m.copy(share = null, changed = RoadSync.after(m), keptBy = null)
                p[MINE] = JSONArray((listOf(copy) + list(p[MINE], RoadMap::fromJson).filterNot { it.id == m.id }).map { it.toJson() }).toString()
            }
            list(source[ADDED], AddedRoad::fromJson).firstOrNull { AddedRoad.packId(it.id) == pack.id }?.let { a ->
                p[ADDED] = JSONArray((listOf(a) + list(p[ADDED], AddedRoad::fromJson).filterNot { it.id == a.id }).map { it.toJson() }).toString()
            }
        }
    }

    /** The same for road maps known only by their ids: whatever [from] has of them. */
    suspend fun giveRoads(ids: Set<String>, from: Int, to: Int) {
        val source = choiceStore(from).data.first()
        (list(source[MINE], RoadMap::fromJson).mapNotNull { it.pack() } + list(source[ADDED], AddedRoad::fromJson).mapNotNull { it.pack() })
            .filter { it.id in ids }.forEach { giveRoad(it, from, to) }
    }

    suspend fun setMakerName(name: String) { choiceStore(profiles.activeProfileId.value).edit { it[MAKER] = name } }

    /** What this profile has watched. Null only while a profile's history hasn't been read yet. */
    @Volatile private var snapshotProfile: Int? = null
    private val watched: Flow<WatchedSnapshot?> = profiles.activeProfileId.flatMapLatest { profile ->
        channelFlow {
            if (snapshotProfile != profile) send(null)
            val first = launch {
                // A tracker that can't be reached shouldn't keep the road maps off the screen.
                delay(2_500)
                if (snapshotProfile != profile) send(WatchedSnapshot())
            }
            combine(
                watchProgress.allProgress, watchProgress.watchedItems, watchProgress.observeWatchedMovieIds()
            ) { progress, _, movies -> progress to movies }
                .debounce(300)
                .conflate()
                .collect { (progress, movies) ->
                    val (finished, started) = progress.filter { it.isCompleted() || it.progressPercentage > 0.01f }
                        .partition { it.isCompleted() }
                    val episodes = HashMap<String, MutableSet<Pair<Int, Int>>>()
                    watchProgress.getWatchedShowEpisodes().forEach { (id, eps) -> episodes.getOrPut(id.lowercase()) { HashSet() } += eps }
                    fun episodesOf(list: List<com.nuvio.tv.domain.model.WatchProgress>, into: MutableMap<String, MutableSet<Pair<Int, Int>>>) =
                        list.forEach { p ->
                            val s = p.season
                            val e = p.episode
                            if (s != null && e != null) into.getOrPut(p.contentId.lowercase()) { HashSet() } += s to e
                        }
                    episodesOf(finished, episodes)
                    val startedEpisodes = HashMap<String, MutableSet<Pair<Int, Int>>>().also { episodesOf(started, it) }
                    val snapshot = WatchedSnapshot(
                        movies = movies.mapTo(HashSet()) { it.lowercase() },
                        startedMovies = started.filter { it.season == null }
                            .associate { it.contentId.lowercase() to it.progressPercentage },
                        episodes = episodes,
                        startedEpisodes = startedEpisodes,
                        siblings = watchProgress.getShowIdSiblings().entries
                            .associate { (id, others) -> id.lowercase() to others.mapTo(HashSet()) { it.lowercase() } }
                    )
                    first.cancel()
                    snapshotProfile = profile
                    send(snapshot)
                }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    // ------------------------------------------------------------------ episode counts, faces

    private val countsFile = File(dir, "episode_counts.json")
    private val facesFile = File(dir, "faces.json")

    /** TMDB show id -> episodes per season. */
    private val counts = MutableStateFlow<Map<Int, Map<Int, Int>>>(emptyMap())
    private val countsAt = ConcurrentHashMap<Int, Long>()

    private val _faces = MutableStateFlow<Map<String, String>>(emptyMap())
    /** An actor's portrait on TMDB by [faceKey]; blank when TMDB has none. */
    val faces: StateFlow<Map<String, String>> = _faces

    private val _names = MutableStateFlow(RoadNames())
    val names: StateFlow<RoadNames> = _names

    private val ownPacks: Flow<List<FranchisePack>> = combine(mine, addedRoads) { m, a -> m.mapNotNull { it.pack() } + a.mapNotNull { it.pack() } }
        .distinctUntilChanged()

    /** Every road map, with its titles called what they are in the viewer's language. */
    private val shownPacks = combine(loaded, ownPacks, names, com.nuvio.tv.kids.KidsProfiles.active) { l, own, n, kids ->
        l to (own + l?.packs.orEmpty()).filter { !kids.on || it.id in kids.roads }.map(n::of)
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<FranchiseState?> = combine(
        combine(shownPacks, updateFailed) { (l, packs), failed -> Triple(l, failed, packs) },
        choices, watched, counts
    ) { (l, failed, packs), choice, seen, count ->
        if (l == null || seen == null) null
        else FranchiseState(packs, choice, seen, count, l.added, l.currentAt.takeIf { failed })
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    val covers: StateFlow<List<FranchiseCover>?> = state.map { it?.covers() }.distinctUntilChanged()
        .flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        scope.launch {
            // Reading the packs waits for Home's first picture.
            AppSettled.awaitDrawn(4_000)
            readSaved()
            runCatching { loaded.value = store.load() }.onFailure { Log.e(TAG, "Packs could not be read", it) }
            launch { state.collect { s -> if (s != null) { wantHomeNames(s); fetchCounts(s) } } }
            launch {
                combine(share.signedIn, profiles.activeProfileId) { on, profile -> on to profile }.distinctUntilChanged().collectLatest { (on, _) ->
                    if (!on) return@collectLatest
                    delay(5_000)
                    BackgroundWork.awaitIdle()
                    syncRoads()
                }
            }
            keepCurrent()
        }
    }

    /** Checks GitHub once a day, never while something is playing. */
    private suspend fun keepCurrent() {
        delay(60_000)
        while (true) {
            val playing = BackgroundWork.nuvioPlaying.value || BackgroundWork.onDemandPlaying.value || BackgroundWork.liveChannelPlaying.value
            if (!playing && System.currentTimeMillis() - store.checkedAt() !in 0 until UPDATE_EVERY_MS) {
                try {
                    val changed = store.update()
                    updateFailed.value = false
                    if (changed) loaded.value = store.load()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Packs not updated, using the saved copy: ${e.message}")
                    updateFailed.value = true
                    // Packs that did arrive are kept.
                    runCatching { loaded.value = store.load() }
                }
            }
            if (!playing) syncRoads()
            delay(if (playing) 5 * 60_000L else 60 * 60_000L)
        }
    }

    private fun readSaved() {
        runCatching {
            val o = JSONObject(countsFile.readText())
            counts.value = o.keys().asSequence().associate { show ->
                val e = o.getJSONObject(show)
                countsAt[show.toInt()] = e.getLong("at")
                val s = e.getJSONObject("seasons")
                show.toInt() to s.keys().asSequence().associate { it.toInt() to s.getInt(it) }
            }
        }
        runCatching {
            val o = JSONObject(facesFile.readText())
            _faces.value = o.keys().asSequence().associateWith(o::getString)
        }
    }

    /** Episode counts, only for shows this profile has started: nothing else needs them. */
    private suspend fun fetchCounts(s: FranchiseState) {
        val cutoff = System.currentTimeMillis() - COUNTS_KEPT_MS
        val shows = s.packs.asSequence().flatMap { p -> p.nodes + listOfNotNull(p.finale?.node) }
            .filter { FranchiseProgress.needsEpisodeCounts(it, s.watched) }
            .mapNotNull { it.tmdb }.distinct().filter { (countsAt[it] ?: 0L) < cutoff }.toList()
        var changed = false
        for (show in shows) {
            BackgroundWork.awaitIdle()
            // Tried once per app start at most, found or not.
            countsAt[show] = System.currentTimeMillis()
            val seasons = attempt { tmdbApi.getTvDetails(show, tmdb.apiKey()).body()?.seasons }
                ?.mapNotNull { x -> x.seasonNumber?.let { n -> x.episodeCount?.let { n to it } } }?.toMap() ?: continue
            counts.update { it + (show to seasons) }
            changed = true
        }
        if (changed) runCatching {
            replace(countsFile, JSONObject().apply {
                counts.value.forEach { (show, seasons) ->
                    put("$show", JSONObject().put("at", countsAt[show] ?: 0L)
                        .put("seasons", JSONObject(seasons.mapKeys { it.key.toString() })))
                }
            }.toString())
        }
    }

    private val facesLock = Mutex()
    private val facesTried = ConcurrentHashMap.newKeySet<String>()

    /** Finds portraits for the characters these stops introduce. */
    fun wantFaces(nodes: List<FranchiseNode>) {
        scope.launch {
            facesLock.withLock {
                var changed = false
                for (n in nodes) {
                    val id = n.tmdb ?: continue
                    val wanted = n.introduces.filter { it.image == null && it.actor.isNotBlank() }.map { faceKey(it.actor) }
                    if (wanted.all { it in _faces.value } || !facesTried.add("${n.contentType}:$id")) continue
                    val cast = attempt {
                        if (n.tv) tmdbApi.getTvAggregateCredits(id, tmdb.apiKey()).body()?.cast?.map { listOf(it.name, it.originalName) to it.profilePath }
                        else tmdbApi.getMovieCredits(id, tmdb.apiKey()).body()?.cast?.map { listOf(it.name, it.originalName) to it.profilePath }
                    } ?: continue
                    val byName = cast.flatMap { (names, path) -> names.filterNotNull().map { faceKey(it) to path.orEmpty() } }
                        .filter { it.second.isNotEmpty() }.toMap()
                    _faces.update { known -> known + wanted.filter { known[it].isNullOrEmpty() }.associateWith { byName[it].orEmpty() } }
                    changed = true
                }
                if (changed) runCatching {
                    // Names without a portrait are looked up again next time.
                    replace(facesFile, JSONObject(_faces.value.filterValues { it.isNotEmpty() }).toString())
                }
            }
        }
    }

    // ------------------------------------------------------------------ who a road map somebody made introduces

    private val castFile = File(dir, "casts.json")
    private val castLock = Mutex()
    /** Main casts by movie, show ("t:1") or season ("t:1:2"), with when they were looked up. Null until read from this TV. */
    @Volatile private var billed: ConcurrentHashMap<String, Pair<Long, List<FranchiseCharacter>>>? = null

    private suspend fun billed(): ConcurrentHashMap<String, Pair<Long, List<FranchiseCharacter>>> = billed ?: castLock.withLock {
        billed ?: withContext(Dispatchers.IO) {
            val m = ConcurrentHashMap<String, Pair<Long, List<FranchiseCharacter>>>()
            runCatching {
                val o = JSONObject(castFile.readText())
                o.keys().forEach { k ->
                    val e = o.getJSONObject(k)
                    val a = e.getJSONArray("cast")
                    m[k] = e.getLong("at") to (0 until a.length()).map { a.getJSONArray(it) }.map { FranchiseCharacter(it.getString(0), it.getString(1), it.optString(2).ifEmpty { null }) }
                }
            }
            m
        }.also { billed = it }
    }

    private suspend fun saveBilled() = castLock.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                replace(castFile, JSONObject().apply {
                    billed.orEmpty().forEach { (k, v) ->
                        put(k, JSONObject().put("at", v.first).put("cast", JSONArray(v.second.map { JSONArray(listOf(it.name, it.actor, it.image.orEmpty())) })))
                    }
                }.toString())
            }
        }
    }

    /** One main cast, from this TV or TMDB; an old one does when TMDB can't be reached. The second says it is new. */
    private suspend fun billed(key: String, load: suspend () -> List<FranchiseCharacter?>?): Pair<List<FranchiseCharacter>?, Boolean> {
        val known = billed()[key]
        if (known != null && System.currentTimeMillis() - known.first in 0 until CAST_KEPT_MS) return known.second to false
        val l = attempt { load() } ?: return known?.second to false
        val list = l.filterNotNull().distinctBy(RoadCasting::key).take(RoadCasting.BILLED)
        billed()[key] = System.currentTimeMillis() to list
        return list to true
    }

    /** The cast of [n]; null when nothing is known about it now. The second says something new was looked up. */
    private suspend fun castOf(n: FranchiseNode, packs: List<FranchisePack>): Pair<TitleCast?, Boolean> {
        val id = n.tmdb ?: n.imdb?.let { attempt { tmdb.imdbToTmdb(it, n.contentType) } }
        var fresh = false
        val parts: List<List<FranchiseCharacter>?> = when {
            id == null -> listOf(null)
            !n.tv -> listOf(billed("m:$id") {
                tmdbApi.getMovieCredits(id, tmdb.apiKey()).body()?.cast?.map { RoadCasting.character(it.character, it.name, it.profilePath) }
            }.also { fresh = it.second }.first)
            // A long run of seasons is the whole show's cast.
            n.seasons.isEmpty() || n.seasons.size > MAX_SEASON_CASTS -> listOf(billed("t:$id") {
                shown(tmdbApi.getTvAggregateCredits(id, tmdb.apiKey()).body())
            }.also { fresh = it.second }.first)
            else -> n.seasons.map { s ->
                billed("t:$id:$s") { shown(tmdbApi.getTvSeasonAggregateCredits(id, s, tmdb.apiKey()).body()) }.also { fresh = fresh || it.second }.first
            }
        }
        val list = ArrayList<FranchiseCharacter>()
        parts.forEach { p -> p.orEmpty().forEach { c -> if (list.none { RoadCasting.same(it, c) }) list += c } }
        val cast = RoadCasting.titleCast(n, packs, list)
        return cast.takeIf { parts.all { it != null } || it.auto.isNotEmpty() } to fresh
    }

    /** A show's cast, each by the part they played most. */
    private fun shown(r: TmdbAggregateCreditsResponse?): List<FranchiseCharacter?>? = r?.cast?.map { m ->
        RoadCasting.character(m.roles.orEmpty().maxByOrNull { it.episodeCount ?: 0 }?.character, m.name, m.profilePath)
    }

    /** Looks up the casts of [nodes], telling [onSome] what is known each time more of them are. Titles that can't be looked up are left out. */
    suspend fun casts(nodes: List<FranchiseNode>, onSome: (Map<String, TitleCast>) -> Unit = {}): Map<String, TitleCast> = withContext(Dispatchers.Default) {
        val packs = loaded.value?.packs.orEmpty()
        val out = LinkedHashMap<String, TitleCast>()
        var fresh = false
        try {
            nodes.distinctBy(RoadCasting::castKey).chunked(6).forEach { group ->
                coroutineScope { group.map { n -> async { n to castOf(n, packs) } }.awaitAll() }.forEach { (n, r) ->
                    r.first?.let { out[RoadCasting.castKey(n)] = it }
                    fresh = fresh || r.second
                }
                onSome(out.toMap())
            }
        } finally {
            if (fresh) withContext(NonCancellable) { saveBilled() }
        }
        out
    }

    /** [pack] with the people it introduces, for one somebody made; the app's own have theirs already. */
    suspend fun withCast(pack: FranchisePack): FranchisePack {
        if (pack.origin == RoadOrigin.APP || pack.cast.off) return pack
        val order = pack.nodesOf(pack.routes.first())
        val filled = RoadCasting.fill(order, casts(order), pack.cast).associateBy { it.key }
        return pack.copy(nodes = pack.nodes.map { filled[it.key] ?: it })
    }

    /** The names each chapter of [map] introduces, for whoever approves it. */
    suspend fun introducing(map: RoadMap): List<List<String>> = if (map.cast.off) emptyList() else map.nodes().let { n ->
        RoadCasting.intros(n, casts(n), map.cast).map { c -> c.faces.filter { it.on }.map { it.who.name } }
    }

    private suspend fun <T> attempt(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    // ------------------------------------------------------------------ official names in the viewer's language

    private val namesFile = File(dir, "names.json")
    private val namesLock = Mutex()
    private val namesTried = ConcurrentHashMap<String, Long>()
    /** The language and country [_names] is for. */
    private var namesFor: String? = null

    private class Wanted(val key: String, val imdb: String?, val tmdb: Int?, val tv: Boolean?)

    /** Whether [pack] can have names in it that are called something else in the viewer's language. Titles are saved in English. */
    private fun foreign(pack: FranchisePack) = RoadLanguage.current != "en" || pack.written != null && pack.written != "en"

    /** Looks up what the titles of [pack] are called. */
    fun wantNames(pack: FranchisePack) {
        if (foreign(pack)) lookUp((pack.nodes + listOfNotNull(pack.finale?.node)).map { Wanted(RoadNames.keyOf(it), it.imdb, it.tmdb, it.tv) }, wait = false)
    }

    /** Looks up what listed road maps are called, where their name may be their first title's. */
    fun wantNames(cards: List<SharedCard>) =
        lookUp(cards.filter { it.first != null && it.lang != RoadLanguage.current && (RoadLanguage.current != "en" || it.lang != null) }.map { Wanted(it.first!!, it.first, null, null) }, wait = false)

    /** Looks up what titles are called by their IMDb ids, with whether each is a show where that is known. [lang] is what they are with is written in. */
    fun wantNames(ids: List<Pair<String, Boolean?>>, lang: String?) {
        if (RoadLanguage.current != "en" || lang != null && lang != "en") lookUp(ids.map { (id, tv) -> Wanted(id, id, null, tv) }, wait = false)
    }

    /** What the franchises on Home show: their names and what comes next. */
    private fun wantHomeNames(s: FranchiseState) = lookUp(
        s.packs.filter { it.id !in s.choices.hidden && foreign(it) }
            .flatMap { p -> listOfNotNull(p.nodesOf(s.route(p)).firstOrNull(), FranchiseProgress.nextUp(s.stops(p))?.node) }.map { Wanted(RoadNames.keyOf(it), it.imdb, it.tmdb, it.tv) }, wait = true
    )

    private fun lookUp(titles: List<Wanted>, wait: Boolean) {
        if (titles.isEmpty()) return
        scope.launch {
            if (wait) BackgroundWork.awaitIdle()
            namesLock.withLock {
                val tag = "${RoadLanguage.current}-${RoadLanguage.country}"
                if (namesFor != tag) {
                    _names.value = runCatching { RoadNames.fromJson(namesFile.readText(), tag) }.getOrDefault(RoadNames())
                    namesFor = tag
                    namesTried.clear()
                }
                val now = System.currentTimeMillis()
                val old = titles.distinctBy { it.key }.filter { t -> (_names.value[t.key]?.at ?: 0L) !in now - NAMES_KEPT_MS..now && now - (namesTried[t.key] ?: 0L) > NAMES_AGAIN_MS }
                if (old.isEmpty()) return@withLock
                val new = LinkedHashMap<String, TitleNames>()
                old.chunked(6).forEach { group ->
                    coroutineScope { group.map { t -> async { namesTried[t.key] = now; t.key to attempt { namesOf(t.imdb, t.tmdb, t.tv, now) } } }.awaitAll() }.forEach { (k, n) -> if (n != null) new[k] = n }
                }
                if (new.isEmpty()) return@withLock
                // All at once: the page isn't drawn again for every title.
                _names.value = _names.value.plus(new)
                runCatching { replace(namesFile, _names.value.toJson(tag)) }
            }
        }
    }

    /** Everything TMDB says a title is called. [tv] null: only its IMDb id is known. */
    private suspend fun namesOf(imdb: String?, id: Int?, tv: Boolean?, now: Long): TitleNames? {
        val (n, show) = if (id != null && tv != null) id to tv else {
            val found = tmdbApi.findByExternalId(imdb ?: return null, tmdb.apiKey()).body() ?: return null
            val movie = found.movieResults?.firstOrNull()?.id.takeIf { tv != true }
            val series = found.tvResults?.firstOrNull()?.id.takeIf { tv != false }
            if (movie != null) movie to false else if (series != null) series to true else return TitleNames(null, emptySet(), now)
        }
        val r = tmdbApi.getTitleNames(if (show) "tv" else "movie", n, tmdb.apiKey()).let { if (it.code() == 404) return TitleNames(null, emptySet(), now) else it.body() } ?: return null
        val listed = r.translations?.translations.orEmpty().mapNotNull { x -> RoadNames.Companion.Listed(x.language ?: return@mapNotNull null, x.country.orEmpty(), x.data?.title ?: x.data?.name ?: return@mapNotNull null) }
        return RoadNames.pick(r.title ?: r.name, r.originalTitle ?: r.originalName, r.originalLanguage, listed, RoadLanguage.current, RoadLanguage.country, now)
    }

    // ------------------------------------------------------------------ pictures

    private val emblems = ConcurrentHashMap<String, String>()

    fun emblem(name: String): String = emblems[name] ?: store.emblem(name)?.also { emblems[name] = it }
        // One from the collection: shown from the service this time, and from this TV after that.
        ?: icons.url(name)?.also { icons.keep(name) } ?: DEFAULT_EMBLEM_URL

    /**
     * The franchise's own logo: one that comes with the app, or its first title's when that is what
     * the franchise is called. Null for newly added franchises.
     */
    fun logo(pack: String): String? =
        if (pack in ownLogos) "file:///android_asset/franchises/logos/$pack.webp"
        else titleLogos[pack]?.let { "https://images.metahub.space/logo/medium/$it/img" }

    private val images = ConcurrentHashMap<String, TmdbImages>()

    /** TMDB's pictures, for a title the usual ones don't exist for. */
    suspend fun images(node: FranchiseNode): TmdbImages? = images[node.contentId]
        ?: (node.imdb?.let { id -> attempt { tmdb.fetchImdbImages(id, node.contentType) } } ?: node.tmdb?.let { id ->
            attempt { if (node.tv) tmdbApi.getTvDetails(id, tmdb.apiKey()).body() else tmdbApi.getMovieDetails(id, tmdb.apiKey()).body() }?.let { d ->
                TmdbImages(d.backdropPath?.let { tmdbImage(it, "w1280") }, d.posterPath?.let { tmdbImage(it, "w500") }, d.runtime)
            }
        })?.also { images[node.contentId] = it }

    // ------------------------------------------------------------------ finding titles for the builder

    @Immutable
    data class Found(val stop: RoadItem.Stop, val poster: String?)
    @Immutable
    data class Collection(val id: Int, val name: String, val movies: List<RoadItem.Stop>)
    @Immutable
    data class Results(val titles: List<Found>, val collections: List<Collection>)

    /** Movies, shows and collections called [query], or what is popular now without one. Null when TMDB can't be reached. */
    suspend fun search(query: String): Results? = coroutineScope {
        val key = tmdb.apiKey()
        val q = query.trim()
        val movies = async { if (q.isEmpty()) trending(false) else attempt { tmdbApi.searchMovies(key, q).body()?.results }?.let { found(it, false) } }
        val shows = async { if (q.isEmpty()) trending(true) else attempt { tmdbApi.searchTv(key, q).body()?.results }?.let { found(it, true) } }
        val sets = async {
            if (q.isEmpty()) return@async emptyList()
            attempt { tmdbApi.searchCollections(key, q).body()?.results }.orEmpty().take(3).map { c -> async { collection(c.id) } }.awaitAll().filterNotNull()
        }
        val m = movies.await()
        val s = shows.await()
        if (m == null && s == null) return@coroutineScope null
        // The better known one of two with the same name comes first.
        Results((m.orEmpty() + s.orEmpty()).sortedByDescending { it.second }.map { it.first }.take(36), sets.await())
    }

    private fun found(id: Int, title: String?, date: String?, poster: String?, tv: Boolean): Found? {
        val year = RoadEdit.yearOf(date) ?: return null
        return Found(RoadItem.Stop(null, id, tv, title?.takeIf { it.isNotBlank() }?.take(200) ?: return null, year, date = RoadEdit.dayOf(date)), poster?.let { tmdbImage(it, "w342") })
    }

    private fun found(l: List<TmdbRecommendationResult>, tv: Boolean): List<Pair<Found, Double>> = l.mapNotNull { r ->
        found(r.id, if (tv) r.name else r.title, if (tv) r.firstAirDate else r.releaseDate, r.posterPath, tv)?.let { it to (r.voteCount ?: 0).toDouble() }
    }

    /** This week's most watched, in their own order. */
    private suspend fun trending(tv: Boolean): List<Pair<Found, Double>>? =
        attempt { tmdbApi.getTrending(if (tv) "tv" else "movie", tmdb.apiKey()).body()?.results }?.mapIndexedNotNull { i, r ->
            found(r.id, if (tv) r.name else r.title, if (tv) r.firstAirDate else r.releaseDate, r.posterPath, tv)?.let { it to -i.toDouble() }
        }

    private val collections = ConcurrentHashMap<Int, Collection>()
    private suspend fun collection(id: Int): Collection? = collections[id] ?: attempt { tmdbApi.getCollectionDetails(id, tmdb.apiKey()).body() }?.let { c ->
        val movies = c.parts.orEmpty().sortedBy { it.releaseDate.orEmpty().ifEmpty { "9999" } }.mapNotNull { p ->
            RoadItem.Stop(null, p.id, false, p.title?.takeIf { it.isNotBlank() }?.take(200) ?: return@mapNotNull null, RoadEdit.yearOf(p.releaseDate) ?: return@mapNotNull null, date = RoadEdit.dayOf(p.releaseDate))
        }
        Collection(id, c.name.orEmpty(), movies).takeIf { movies.size > 1 && it.name.isNotBlank() }?.also { collections[id] = it }
    }

    /** The IMDb id add-ons know [stop] by; null when it has none or it can't be looked up now. */
    suspend fun imdbOf(stop: RoadItem.Stop): String? = stop.imdb
        ?: stop.tmdb?.let { id -> attempt { tmdb.tmdbToImdb(id, if (stop.tv) "series" else "movie") } }?.takeIf { it.startsWith("tt") }

    private val seasonLists = ConcurrentHashMap<String, List<SeasonInfo>>()

    /** The show's seasons that have episodes; its specials are season 0, at the end. Null when they can't be looked up now. */
    suspend fun seasons(stop: RoadItem.Stop): List<SeasonInfo>? {
        val key = stop.tmdb?.toString() ?: stop.imdb ?: return null
        seasonLists[key]?.let { return it }
        val id = stop.tmdb ?: attempt { tmdb.imdbToTmdb(stop.imdb!!, "series") } ?: return null
        return attempt { tmdbApi.getTvDetails(id, tmdb.apiKey()).body()?.seasons }?.mapNotNull { s ->
            val n = s.seasonNumber?.takeIf { it >= 0 } ?: return@mapNotNull null
            SeasonInfo(n, s.episodeCount?.takeIf { it > 0 } ?: return@mapNotNull null, RoadEdit.yearOf(s.airDate), RoadEdit.dayOf(s.airDate))
        }?.sortedBy { if (it.number == 0) Int.MAX_VALUE else it.number }?.takeIf { it.isNotEmpty() }?.also { seasonLists[key] = it }
    }

    companion object {
        private const val TAG = "Franchises"
        private val CHOICES = stringPreferencesKey("choices")
        private val MINE = stringPreferencesKey("my_road_maps")
        private val ADDED = stringPreferencesKey("added_road_maps")
        /** Deleted here, but not yet on the account. */
        private val GONE = stringPreferencesKey("deleted_road_maps")
        private val MAKER = stringPreferencesKey("maker_name")
        private const val DAY_MS = 24 * 60 * 60_000L
        private const val UPDATE_EVERY_MS = DAY_MS
        private const val CAST_KEPT_MS = 30 * DAY_MS
        private const val MAX_SEASON_CASTS = 8
        private const val COUNTS_KEPT_MS = 7 * DAY_MS
        private const val NAMES_KEPT_MS = 60 * DAY_MS
        /** One that couldn't be looked up is tried again after this. */
        private const val NAMES_AGAIN_MS = 10 * 60_000L
        internal val ownLogos = setOf("mcu", "harry-potter", "middle-earth", "indiana-jones", "james-bond", "monsterverse",
            "dceu", "arrowverse", "dcau")
        internal val titleLogos = mapOf(
            "alien-predator" to "tt0370263", "avatar-last-airbender" to "tt0417299", "battlestar-galactica" to "tt0407362",
            "blade-runner" to "tt0083658", "breaking-bad" to "tt0903747", "conjuring" to "tt1457767", "doctor-who" to "tt0436992",
            "evil-dead" to "tt0083907", "fast-and-furious" to "tt1013752", "final-destination" to "tt0195714",
            "hunger-games" to "tt1392170", "john-wick" to "tt2911666", "jurassic-park" to "tt0107290", "mad-max" to "tt0079501",
            "matrix" to "tt0133093", "mission-impossible" to "tt0117060", "rocky" to "tt0075148", "stargate" to "tt0111282",
            "startrek" to "tt0060028", "starwars" to "tt0076759", "the-boys" to "tt1190634", "transformers" to "tt0418279",
            "unbreakable" to "tt0217869", "xmen" to "tt0120903"
        )
        fun faceKey(actor: String): String = actor.trim().lowercase()
    }
}
