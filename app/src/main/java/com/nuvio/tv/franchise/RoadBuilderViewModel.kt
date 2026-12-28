package com.nuvio.tv.franchise

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Where the road map pages are. */
@Immutable
sealed interface RoadScreen {
    data object Hub : RoadScreen
    /** Everything from the community. */
    data object All : RoadScreen
    /** An empty road, or a copy of one. */
    data object Start : RoadScreen
    /** One of yours. */
    data class Mine(val id: String) : RoadScreen
    /** One from the community. */
    data class Shared(val id: String) : RoadScreen
    data object Builder : RoadScreen
    data class Preview(val pack: FranchisePack) : RoadScreen
}

/** What the builder's right side shows. [NONE] is about the highlighted line. */
enum class RoadSide { NONE, ADD, LOOK, CHAPTER_NAME, SEASONS, SPLIT, ICONS, LOGOS, CAST }

/** A question on a road map's own page. */
enum class RoadAsk { NONE, DELETE, STOP, REPORT }

enum class ShareView { SIGN_IN, ASK, NAME, SENDING, SENT }

@Immutable
data class ShareCard(val mapId: String, val view: ShareView, val error: String? = null)

/** What came from the community, or why it didn't. */
@Immutable
data class Community(val cards: List<SharedCard> = emptyList(), val loading: Boolean = true, val failed: Boolean = false, val more: Boolean = false)

/** The road map pages' state. Kept here, so signing in or opening a title and coming back loses nothing. */
@HiltViewModel
class RoadBuilderViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val repository: FranchiseRepository,
    private val share: RoadShareService,
    val icons: RoadIcons
) : ViewModel() {
    val mine: StateFlow<List<RoadMap>?> = repository.mine.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val added: StateFlow<List<AddedRoad>?> = repository.addedRoads.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val maker: StateFlow<String> = repository.makerName.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val canShare: Boolean get() = share.canShare

    var screen by mutableStateOf<RoadScreen>(RoadScreen.Hub)
        private set
    private val trail = ArrayList<Pair<RoadScreen, String?>>()

    /** The highlighted element's code, and the one that should get the highlight next. */
    var focused: String? = null
    var want by mutableStateOf<String?>("build")
        private set

    var toast by mutableStateOf<String?>(null)
        private set
    private var toastJob: Job? = null

    private fun text(@StringRes id: Int, vararg args: Any): String = context.withAppLocale().getString(id, *args)
    private fun say(@StringRes id: Int, vararg args: Any) = say(text(id, *args))
    private fun say(line: String) {
        toastJob?.cancel()
        toast = line
        toastJob = viewModelScope.launch { delay(3_000); toast = null }
    }

    fun focusOn(code: String) { want = code }
    fun focusDone(code: String) { if (want == code) want = null }

    private fun go(to: RoadScreen, focus: String) {
        trail += screen to focused
        screen = to
        want = focus
    }

    /** Back to where this page was opened from. False when there is nowhere left to go. */
    private fun leave(): Boolean {
        val (to, focus) = trail.removeLastOrNull() ?: return false
        screen = to
        want = focus ?: firstOf(to)
        return true
    }

    private fun firstOf(s: RoadScreen) = when (s) {
        RoadScreen.Hub -> "build"
        RoadScreen.All -> "sort:new"
        RoadScreen.Start -> "empty"
        is RoadScreen.Mine, is RoadScreen.Shared -> "road"
        RoadScreen.Builder -> ADD
        is RoadScreen.Preview -> ""
    }

    // ------------------------------------------------------------------ the pages

    var topSort by mutableStateOf(false)
        private set
    var newest by mutableStateOf(Community())
        private set
    var top by mutableStateOf(Community())
        private set
    /** The community road map that is open, once it is here. */
    var road by mutableStateOf<SharedRoad?>(null)
        private set
    var roadFailed by mutableStateOf(false)
        private set
    var ask by mutableStateOf(RoadAsk.NONE)
        private set

    init {
        loadCommunity(top = true)
        refreshShares()
    }

    fun loadCommunity(top: Boolean) {
        fun set(c: Community) { if (top) this.top = c else newest = c }
        val now = if (top) this.top else newest
        set(now.copy(loading = true, failed = false))
        viewModelScope.launch {
            val r = attempt { share.list(top) }
            set(if (r == null) now.copy(loading = false, failed = now.cards.isEmpty()) else Community(r.first, loading = false, more = r.second))
        }
    }

    /** The end of the list is near. */
    fun loadMore() {
        val sort = topSort
        val now = if (sort) top else newest
        if (now.loading || !now.more) return
        fun set(c: Community) { if (sort) top = c else newest = c }
        set(now.copy(loading = true))
        viewModelScope.launch {
            val r = attempt { share.list(sort, now.cards.size / PAGE) }
            set(if (r == null) now.copy(loading = false, more = false) else Community((now.cards + r.first).distinctBy { it.id }, loading = false, more = r.second && r.first.isNotEmpty()))
        }
    }

    private fun refreshShares() {
        val me = share.account ?: return
        viewModelScope.launch { attempt { share.mine() }?.let { repository.updateShares(me, it) } }
    }

    fun openStart() = go(RoadScreen.Start, "empty")
    fun openAll() {
        if (newest.cards.isEmpty()) loadCommunity(top = false)
        go(RoadScreen.All, "sort:${if (topSort) "top" else "new"}")
    }
    fun sortBy(top: Boolean) {
        topSort = top
        if ((if (top) this.top else newest).cards.isEmpty()) loadCommunity(top)
    }
    fun openMine(id: String) { ask = RoadAsk.NONE; go(RoadScreen.Mine(id), "road"); refreshShares() }

    fun openShared(id: String) {
        ask = RoadAsk.NONE
        roadFailed = false
        val kept = added.value.orEmpty().firstOrNull { it.id == id }
        val card = (top.cards + newest.cards).firstOrNull { it.id == id }
        // The copy on this TV shows right away, and offline.
        road = kept?.pack()?.let { p -> SharedRoad(card ?: SharedCard(id, p.name, kept.by, p.accent, p.emblem, p.nodes.size, 0, kept.at), p, kept.packJson) }
        go(RoadScreen.Shared(id), if (kept != null) "road" else "add")
        loadShared(id)
    }

    /** The community page is open over this one. */
    var browsing by mutableStateOf(false)

    /** Opened for just this road map: Back from it leaves. */
    fun openAlone(id: String) {
        openShared(id)
        trail.clear()
    }

    fun loadShared(id: String) {
        roadFailed = false
        viewModelScope.launch {
            val r = attempt { share.get(id) }
            if (screen != RoadScreen.Shared(id) && trail.none { it.first == RoadScreen.Shared(id) }) return@launch
            if (r == null) { roadFailed = road == null; return@launch }
            val first = road == null
            road = r
            if (first) want = "add"
            if (added.value.orEmpty().any { it.id == id && it.at != r.card.at }) repository.addRoad(r.added())
        }
    }

    fun openRoad(pack: FranchisePack) = go(RoadScreen.Preview(pack), "")
    fun askFor(what: RoadAsk) { ask = what; want = if (what == RoadAsk.REPORT) "report:0" else "ask-back" }

    fun addShared() {
        val r = road ?: return
        val id = r.card.id
        viewModelScope.launch {
            repository.addRoad(r.added())
            want = "road"
            say(R.string.road_added)
            counted(id, true)
        }
    }

    fun removeShared() {
        val id = (screen as? RoadScreen.Shared)?.id ?: return
        viewModelScope.launch {
            repository.removeRoad(id)
            want = "add"
            say(R.string.road_removed)
            counted(id, false)
        }
    }

    /** The number of people who added it; only accounts are counted. */
    private suspend fun counted(id: String, added: Boolean) {
        if (share.canShare && share.isSignedIn) attempt { share.count(id, added) }
    }

    val canReport: Boolean get() = share.canShare && share.isSignedIn

    fun report(reason: Int) {
        val id = (screen as? RoadScreen.Shared)?.id ?: return
        ask = RoadAsk.NONE
        want = "ask-report"
        viewModelScope.launch {
            if (attempt { share.report(id, reason); true } == true) say(R.string.road_reported) else say(R.string.road_share_failed)
        }
    }

    /** Takes it off the server. False when that didn't work, with the reason on screen. */
    private suspend fun unshare(m: RoadMap): Boolean {
        val s = m.share ?: return true
        if (s.account != share.account) {
            say(R.string.road_other_account)
            return false
        }
        return try {
            share.stop(s.id)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            say(R.string.road_stop_failed)
            false
        }
    }

    fun stopSharing(m: RoadMap) {
        ask = RoadAsk.NONE
        want = "road"
        viewModelScope.launch {
            if (unshare(m)) {
                repository.setShare(m.id, null)
                say(R.string.road_stopped)
            }
        }
    }

    fun delete(m: RoadMap) {
        ask = RoadAsk.NONE
        want = "road"
        viewModelScope.launch {
            if (!unshare(m)) return@launch
            // The page goes first: it is about the road map that is going.
            trail.clear()
            screen = RoadScreen.Hub
            want = "build"
            repository.deleteRoad(m.id)
            say(R.string.road_deleted)
        }
    }

    // ------------------------------------------------------------------ the builder

    var draft by mutableStateOf(RoadMap("", "", COLORS[0], ICONS[0], emptyList()))
        private set
    private var before: RoadMap? = null
    var side by mutableStateOf(RoadSide.NONE)
        private set
    /** The line of the list the right side is about: a tool, or "i:" and the item. */
    var row by mutableStateOf(ADD)
        private set
    /** The highlight is on the right side. */
    var inSide by mutableStateOf(false)
        private set
    var held by mutableStateOf<Int?>(null)
        private set
    private var heldFrom: List<RoadItem> = emptyList()
    var needName by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set
    private var leaving = false

    val item: RoadItem? get() = draft.items.firstOrNull { row == code(it.uid) }
    /** Seasons of the highlighted show; null until they are here. */
    var seasons by mutableStateOf<List<SeasonInfo>?>(null)
        private set
    var seasonsFailed by mutableStateOf(false)
        private set
    private var seasonsOf: Int? = null
    private var seasonsJob: Job? = null

    fun startEmpty() = edit(RoadMap(RoadMap.newId(), "", COLORS[0], ICONS[0], emptyList()))
    fun copyOf(pack: FranchisePack, route: FranchiseRoute, name: String) = edit(RoadMap.of(pack, RoadMap.newId(), name, route))

    /** The franchise's own logo, for a road map copied from one of the app's. */
    var ownLogo by mutableStateOf<String?>(null)
        private set
    fun packName(id: String): String? = repository.state.value?.pack(id)?.name

    fun edit(map: RoadMap) {
        draft = map
        before = map
        side = RoadSide.NONE
        row = ADD
        inSide = false
        held = null
        needName = false
        leaving = false
        query = ""
        results = null
        ownLogo = map.logo?.takeIf { l -> RoadLogo.packId(l).isNotEmpty() || l.isNotEmpty() && map.stops.none { it.imdb == l } }
        casts = emptyMap()
        castSaving = false
        findCast()
        go(RoadScreen.Builder, ADD)
    }

    private fun items(l: List<RoadItem>) {
        draft = draft.copy(items = l)
        findCast()
    }
    private fun put(s: RoadItem) = items(draft.items.map { if (it.uid == s.uid) s else it })

    /** The highlight reached this line of the list. */
    fun onRow(code: String) {
        if (held != null || inSide || code == row) return
        row = code
        val s = item as? RoadItem.Stop
        if (s?.uid != seasonsOf) {
            seasonsJob?.cancel()
            seasonsOf = s?.uid
            seasons = null
            seasonsFailed = false
            if (s != null && s.tv) seasonsJob = viewModelScope.launch { delay(150); loadSeasons(s) }
        }
    }

    private suspend fun loadSeasons(s: RoadItem.Stop) {
        val l = repository.seasons(s)
        if (seasonsOf == s.uid) {
            seasons = l
            seasonsFailed = l == null
        }
    }

    /** Into the right side, on its first choice. */
    fun enterSide() {
        val x = item ?: return
        inSide = true
        want = if (x is RoadItem.Chapter) "o:rename" else "o:move"
    }

    private fun toList(code: String) {
        side = RoadSide.NONE
        inSide = false
        needName = false
        // The highlight decides the line; until it is there the right side is already about it.
        row = code
        want = code
        (item as? RoadItem.Stop)?.let { s ->
            if (s.uid != seasonsOf) {
                seasonsOf = s.uid
                seasons = null
                seasonsJob?.cancel()
                if (s.tv) seasonsJob = viewModelScope.launch { loadSeasons(s) }
            }
        }
    }

    fun openAdd() {
        side = RoadSide.ADD
        inSide = true
        want = "q"
        if (results == null) search(query)
    }

    fun openLook() { side = RoadSide.LOOK; inSide = true; want = "name" }
    fun sortByYear() { items(RoadEdit.byYear(draft.items)); say(R.string.road_sorted) }
    fun preview() { tidied().pack()?.let(::openRoad) }

    // Adding titles
    var query by mutableStateOf("")
        private set
    var results by mutableStateOf<FranchiseRepository.Results?>(null)
        private set
    var searching by mutableStateOf(false)
        private set
    var searchFailed by mutableStateOf(false)
        private set
    private var searchJob: Job? = null

    fun search(q: String) {
        query = q
        searchJob?.cancel()
        searchFailed = false
        searching = true
        searchJob = viewModelScope.launch {
            if (q.isNotBlank()) delay(400)
            val r = repository.search(q)
            searching = false
            searchFailed = r == null
            if (r != null) results = r
        }
    }

    fun toggle(s: RoadItem.Stop) = addTo(RoadEdit.toggle(draft.items, s.copy(uid = RoadItem.nextUid())))
    fun toggleAll(c: FranchiseRepository.Collection) = addTo(RoadEdit.toggleAll(draft.items, c.movies.map { it.copy(uid = RoadItem.nextUid()) }))

    private fun addTo(l: List<RoadItem>) {
        if (l.count { it is RoadItem.Stop } > RoadMap.MAX_STOPS) return say(R.string.road_full, RoadMap.MAX_STOPS)
        items(l)
        // Posters and add-ons go by the IMDb id, so it is looked up while the person carries on.
        viewModelScope.launch { identify() }
    }

    private var identifying: Job? = null
    private suspend fun identify() {
        identifying?.join()
        coroutineScope {
            identifying = launch {
                draft.stops.filter { it.imdb == null }.distinctBy { it.tv to it.tmdb }.chunked(6).forEach { group ->
                    val found = group.map { s -> async { s to repository.imdbOf(s) } }.awaitAll().filter { it.second != null }
                    if (found.isNotEmpty()) items(draft.items.map { x ->
                        if (x is RoadItem.Stop && x.imdb == null) found.firstOrNull { it.first.tv == x.tv && it.first.tmdb == x.tmdb }?.let { x.copy(imdb = it.second) } ?: x else x
                    })
                }
            }
        }
    }

    // Name and look
    fun rename(s: String) { draft = draft.copy(name = s.replace('\n', ' ').take(RoadMap.MAX_NAME)) }
    fun color(c: Int) { draft = draft.copy(accent = c) }
    fun icon(e: String) { draft = draft.copy(emblem = e) }

    // The logo in the name's place
    fun openLogos() { side = RoadSide.LOGOS; want = logoCode(draft.logo).takeIf { draft.logo == null || RoadLogo.ofRoad(draft) == draft.logo } ?: logoCode(null) }
    fun pickLogo(choice: String?) {
        draft = draft.copy(logo = choice)
        side = RoadSide.LOOK
        want = LOGO
    }

    // Who the chapters introduce
    private var casts by mutableStateOf<Map<String, TitleCast>>(emptyMap())
    private var castJob: Job? = null
    private val unnamed by lazy { text(R.string.road_chapter) }
    private val castItems by derivedStateOf { RoadEdit.tidy(draft.items, unnamed) }
    private val castNodes by derivedStateOf { draft.copy(items = castItems).nodes() }
    /** Each chapter with the people it can introduce, as far as their casts are here. */
    val intros: List<RoadIntro> by derivedStateOf { RoadCasting.intros(castNodes, casts, draft.cast) }
    val hasCast: Boolean by derivedStateOf { intros.any { it.faces.isNotEmpty() } }
    /** The cast is being looked over on the way to saving. */
    var castSaving by mutableStateOf(false)
        private set

    /** Looks up the casts that aren't here yet, while the person carries on. */
    private fun findCast() {
        val missing = draft.nodes().filter { RoadCasting.castKey(it) !in casts }
        if (missing.isEmpty()) return
        castJob?.cancel()
        castJob = viewModelScope.launch {
            // Seasons and splits are often changed a few at a time.
            delay(400)
            repository.casts(missing) { some -> casts = casts + some }
        }
    }

    fun wantFaces() = repository.wantFaces(intros.flatMap { c -> c.faces.filter { it.who.image == null } }.groupBy({ it.node }, { it.who }).map { (n, l) -> n.copy(introduces = l) })

    fun openCast() {
        side = RoadSide.CAST
        inSide = true
        want = if (castSaving) "ca:ok" else if (draft.cast.off) "ca:off" else intros.firstNotNullOfOrNull { it.faces.firstOrNull() }?.let { "w:${it.key}" } ?: "ca:off"
    }
    fun toggleCast() { draft = draft.copy(cast = draft.cast.copy(off = !draft.cast.off)) }
    fun toggleFace(c: RoadIntro, f: RoadFace) {
        if (!f.on && c.chosen >= RoadCasting.MAX) return say(R.string.road_cast_full, RoadCasting.MAX)
        draft = draft.copy(cast = RoadCasting.toggle(draft.cast, f))
    }
    fun castOk() {
        draft = draft.copy(castChecked = RoadCasting.checked(castItems))
        val save = castSaving
        castSaving = false
        toList(row)
        if (save) save()
    }

    // The rest of the icons
    var iconLibrary by mutableStateOf<RoadIconLibrary?>(null)
        private set
    var iconsFailed by mutableStateOf(false)
        private set
    var iconGroup by mutableStateOf(RoadIconGroup.MIXED)
        private set
    var iconQuery by mutableStateOf("")
        private set
    var iconList by mutableStateOf<List<RoadIcon>>(emptyList())
        private set
    private var iconJob: Job? = null

    fun openIcons() {
        side = RoadSide.ICONS
        iconQuery = ""
        want = groupCode(iconGroup)
        loadIcons()
    }

    fun loadIcons() {
        iconsFailed = false
        iconJob?.cancel()
        iconJob = viewModelScope.launch {
            val l = iconLibrary ?: attempt { icons.library() }
            iconLibrary = l
            iconsFailed = l == null
            listIcons()
        }
    }

    /** Not one picture came through, so there is nothing to choose from. */
    fun iconsUnreachable() { iconsFailed = true }

    fun showIcons(g: RoadIconGroup) {
        iconGroup = g
        iconQuery = ""
        refreshIcons(0)
    }

    fun searchIcons(q: String) {
        iconQuery = q
        refreshIcons(250)
    }

    private fun refreshIcons(wait: Long) {
        if (iconLibrary == null) return
        iconJob?.cancel()
        iconJob = viewModelScope.launch {
            delay(wait)
            listIcons()
        }
    }

    private suspend fun listIcons() {
        val l = iconLibrary ?: return
        val q = iconQuery
        val g = iconGroup
        iconList = withContext(Dispatchers.Default) { if (q.isBlank()) l.of(g) else l.search(q) }
    }

    fun pickIcon(id: String) {
        icon(id)
        if (id !in ICONS) icons.keep(id)
        side = RoadSide.LOOK
        want = "e:$id"
    }
    fun nameDone() { if (needName && draft.name.isNotBlank()) save() }

    // One line
    fun renameChapter(s: String) { (item as? RoadItem.Chapter)?.let { put(it.copy(title = s.replace('\n', ' ').take(RoadMap.MAX_CHAPTER))) } }
    fun openChapterName() { side = RoadSide.CHAPTER_NAME; want = "chn" }

    fun startChapter() {
        val at = draft.items.indexOfFirst { code(it.uid) == row }
        if (at < 0) return
        val c = RoadItem.Chapter("")
        items(draft.items.toMutableList().apply { add(at, c) })
        row = code(c.uid)
        openChapterName()
    }

    fun remove() {
        val at = draft.items.indexOfFirst { code(it.uid) == row }
        if (at < 0) return
        val l = draft.items.toMutableList().apply { removeAt(at) }
        items(l)
        toList(l.getOrNull(at.coerceAtMost(l.lastIndex))?.let { code(it.uid) } ?: ADD)
    }

    fun pickUp() {
        val x = item ?: return
        heldFrom = draft.items
        held = x.uid
        inSide = false
        side = RoadSide.NONE
        want = row
    }
    fun moveHeld(by: Int) {
        val at = draft.items.indexOfFirst { it.uid == held }
        items(RoadEdit.move(draft.items, at, by))
        want = row
    }
    fun putDown() { held = null; want = row }

    fun openSeasons() { side = RoadSide.SEASONS; want = "s:${(item as? RoadItem.Stop)?.seasons?.firstOrNull() ?: seasons?.firstOrNull()?.number}" }
    fun toggleSeason(n: Int) {
        val s = item as? RoadItem.Stop ?: return
        val all = seasons ?: return
        val now = s.seasons.ifEmpty { all.map { it.number } }
        val next = if (n in now) now - n else now + n
        if (next.isEmpty()) return say(R.string.road_one_season)
        put(RoadEdit.withSeasons(s, next, all))
    }

    fun perSeason() {
        val s = item as? RoadItem.Stop ?: return
        items(RoadEdit.perSeason(draft.items, s, seasons ?: return))
        toList(code(s.uid))
        say(R.string.road_each_done)
    }

    /** The last episode of the first part. */
    var cut by mutableStateOf(1)
    fun openSplit() {
        val s = item as? RoadItem.Stop ?: return
        val season = RoadEdit.oneSeason(s, seasons ?: return) ?: return
        val r = RoadEdit.episodes(s, season)
        cut = (r.first + r.last - 1) / 2
        side = RoadSide.SPLIT
        want = "sp:$cut"
    }
    fun split(last: Int) {
        val s = item as? RoadItem.Stop ?: return
        val season = RoadEdit.oneSeason(s, seasons ?: return) ?: return
        items(RoadEdit.split(draft.items, s, season, last))
        toList(code(s.uid))
        say(R.string.road_split_done)
    }
    fun join() {
        val s = item as? RoadItem.Stop ?: return
        val other = RoadEdit.joinable(draft.items, s) ?: return
        items(RoadEdit.join(draft.items, s, seasons?.let { RoadEdit.oneSeason(s, it) }))
        toList(code(if (draft.items.any { it.uid == s.uid }) s.uid else other.uid))
        say(R.string.road_joined)
    }

    private fun tidied() = draft.copy(name = draft.name.trim().ifEmpty { text(R.string.road_no_name) }, items = RoadEdit.tidy(draft.items, text(R.string.road_chapter)))

    fun save() {
        if (saving || draft.stops.isEmpty()) return
        if (draft.name.isBlank()) {
            needName = true
            openLook()
            return
        }
        saving = true
        viewModelScope.launch {
            try {
                // Whatever can't be found quickly is saved without; it is only slower to open.
                withTimeoutOrNull(6_000) { identify() }
                if (!draft.cast.off && draft.castChecked != RoadCasting.checked(castItems)) {
                    withTimeoutOrNull(6_000) { castJob?.join() }
                    if (hasCast) {
                        castSaving = true
                        openCast()
                        return@launch
                    }
                }
                val map = tidied()
                val s = map.share?.takeIf { it.account == share.account || !share.isSignedIn }
                // A shared one is asked about when it changed; any other only the first time.
                val asks = share.canShare && if (s != null && s.status != ShareStatus.DENIED) s.sent != map.content() else !map.asked
                val saved = map.copy(asked = map.asked || share.canShare)
                repository.saveRoad(saved)
                val known = trail.lastOrNull()?.first == RoadScreen.Mine(map.id)
                if (known) trail.removeAt(trail.lastIndex) else trail.clear()
                if (trail.isEmpty()) trail += RoadScreen.Hub to "m:${map.id}"
                side = RoadSide.NONE
                inSide = false
                needName = false
                ask = RoadAsk.NONE
                justSaved = saved
                screen = RoadScreen.Mine(map.id)
                if (asks) openShare(map.id) else {
                    want = "road"
                    say(R.string.road_saved)
                }
            } finally {
                saving = false
            }
        }
    }

    /** Shown until the saved list has caught up. */
    private var justSaved: RoadMap? = null
    fun mineBy(id: String, list: List<RoadMap>): RoadMap? = list.firstOrNull { it.id == id } ?: justSaved?.takeIf { it.id == id }

    // ------------------------------------------------------------------ sharing

    var card by mutableStateOf<ShareCard?>(null)
        private set

    fun openShare(id: String) {
        card = ShareCard(id, if (share.isSignedIn) ShareView.ASK else ShareView.SIGN_IN)
        want = if (share.isSignedIn) "sh:yes" else "sh:signin"
    }

    /** Back from signing in, or from anywhere else with the card still open. */
    fun resumed() {
        if (card?.view == ShareView.SIGN_IN && share.isSignedIn) {
            card = card?.copy(view = ShareView.ASK)
            want = "sh:yes"
        }
    }
    val signedIn = combine(share.signedIn, mine) { s, _ -> s }

    fun openMakerName() { card = card?.copy(view = ShareView.NAME); want = "me" }
    fun setMaker(name: String) { viewModelScope.launch { repository.setMakerName(name.trim().take(RoadShareJson.MAX_BY)) } }

    fun send() {
        val c = card ?: return
        val map = mineBy(c.mapId, mine.value.orEmpty()) ?: return
        card = c.copy(view = ShareView.SENDING, error = null)
        viewModelScope.launch {
            val error = try {
                repository.setShare(map.id, share.send(map, maker.value.ifBlank { ANONYMOUS }, withTimeoutOrNull(10_000) { repository.introducing(map) }.orEmpty()))
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: RoadShareException) {
                Log.w(TAG, "Not shared: ${e.code}")
                if (e.code == 401) {
                    card = c.copy(view = ShareView.SIGN_IN)
                    want = "sh:signin"
                    return@launch
                }
                e.reason ?: text(R.string.road_share_failed)
            } catch (e: Exception) {
                Log.w(TAG, "Not shared: ${e.javaClass.simpleName}")
                text(R.string.road_share_failed)
            }
            if (card?.mapId != c.mapId) return@launch
            card = c.copy(view = if (error == null) ShareView.SENT else ShareView.ASK, error = error)
            want = if (error == null) "sh:no" else "sh:yes"
        }
    }

    fun closeShare() {
        if (card?.view == ShareView.SENDING) return
        card = null
        want = "road"
    }

    // ------------------------------------------------------------------ Back

    /** False when Back should leave the road map pages. */
    fun back(): Boolean {
        card?.let {
            if (it.view == ShareView.NAME) { card = it.copy(view = ShareView.ASK); want = "sh:name" } else closeShare()
            return true
        }
        if (ask != RoadAsk.NONE) {
            want = when (ask) { RoadAsk.DELETE -> "ask-delete"; RoadAsk.STOP -> "ask-stop"; else -> "ask-report" }
            ask = RoadAsk.NONE
            return true
        }
        if (screen == RoadScreen.Builder) {
            if (saving) return true
            if (held != null) {
                items(heldFrom)
                putDown()
                return true
            }
            if (inSide) {
                when (side) {
                    RoadSide.CHAPTER_NAME -> { side = RoadSide.NONE; want = "o:rename" }
                    RoadSide.SEASONS -> { side = RoadSide.NONE; want = "o:seasons" }
                    RoadSide.ICONS -> { side = RoadSide.LOOK; want = MORE }
                    RoadSide.LOGOS -> { side = RoadSide.LOOK; want = LOGO }
                    RoadSide.CAST -> { castSaving = false; toList(row) }
                    RoadSide.SPLIT -> { side = RoadSide.NONE; want = "o:split" }
                    else -> toList(row)
                }
                return true
            }
            val b = before
            val changed = b == null || draft.content() != b.content()
            if (changed && draft.items.isNotEmpty() && !leaving) {
                leaving = true
                viewModelScope.launch { delay(3_000); leaving = false }
                say(R.string.road_not_saved)
                return true
            }
        }
        return leave()
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Road maps: ${(e as? RoadShareException)?.code ?: e.javaClass.simpleName}")
        null
    }

    companion object {
        private const val TAG = "RoadBuilder"
        private const val PAGE = 48
        private const val ANONYMOUS = "Anonymous"
        const val ADD = "t:add"
        const val MORE = "more-icons"
        const val LOGO = "choose-logo"
        const val CAST = "t:cast"
        fun logoCode(choice: String?) = if (choice == null) "l:auto" else "l:$choice"
        fun logoOf(code: String): String? = code.removePrefix("l:").takeIf { it != "auto" }
        fun groupCode(g: RoadIconGroup) = "g:${g.name}"
        fun code(uid: Int) = "i:$uid"

        internal val COLORS = listOf(0xFFE62429, 0xFFE0762B, 0xFFE8B71A, 0xFF2FBF71, 0xFF22C7D6, 0xFF3AA0FF, 0xFFB04BE0, 0xFFEF5DA8).map { it.toInt() }
        internal val COLOR_NAMES = listOf(
            R.string.road_red, R.string.road_orange, R.string.road_gold, R.string.road_green, R.string.road_teal, R.string.road_blue, R.string.road_purple, R.string.road_pink
        )
        /** The icons that come with the app. The rest are in "More icons". */
        internal val ICONS = listOf(
            "starfighter", "rocket", "ufo", "ringed-planet", "portal", "alien-skull", "robot-helmet", "mecha-mask", "time-bomb",
            "mask", "domino-mask", "high-shot", "focused-lightning", "divided-spiral", "steelwing-emblem", "gargoyle", "crossed-swords", "crown",
            "ring", "dragon-head", "unicorn", "fluffy-swirl", "sparrow", "outback-hat", "revolver", "james-bond-aperture", "magnifying-glass",
            "steering-wheel", "jerrycan", "boxing-glove", "velociraptor-tracks", "footprint", "sitting-dog", "dna1", "bubbling-flask", "pill",
            "ghost", "holy-water", "skull-crack", "chainsaw", "cracked-glass", "hearts", "popcorn", "clapperboard", "tv",
            "wizard-staff", "castle", "viking-helmet", "samurai-helmet", "ninja-mask", "spartan-helmet", "pirate-flag", "treasure-map", "wolf-howl",
            "shark-jaws", "spider-web", "werewolf", "pumpkin-lantern", "crystal-ball", "submarine", "race-car", "handcuffs", "spy",
            "gamepad", "musical-notes", "drama-masks", "sunglasses", "snowflake-1", "palm-tree", "octopus", "hourglass", "brain"
        )
    }
}
