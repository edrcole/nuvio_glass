package com.nuvio.tv.livetv.community

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.franchise.FranchiseRepository
import com.nuvio.tv.franchise.RoadShareException
import com.nuvio.tv.franchise.RoadShareJson
import com.nuvio.tv.franchise.ShareStatus
import com.nuvio.tv.franchise.RoadNames
import com.nuvio.tv.franchise.SharedCard
import com.nuvio.tv.livetv.data.CustomChannelDef
import com.nuvio.tv.livetv.data.CustomChannelEntry
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.studio.StudioFocus
import com.nuvio.tv.livetv.studio.StudioTitleLoader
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject

internal enum class CommunityTab { CHANNELS, MAPS, MINE }

/** What the community opens on: a tab, or the channels that have the title [with] (an IMDb id). */
@Immutable
data class CommunityStart(val maps: Boolean = false, val with: String? = null, val title: String = "")

internal sealed interface CommunityWindow {
    data object Add : CommunityWindow
    data object Report : CommunityWindow
    data class Own(val key: String) : CommunityWindow
    data class Stop(val key: String) : CommunityWindow
    data class Picked(val card: ChannelCard) : CommunityWindow
    data object SignIn : CommunityWindow
    data object Language : CommunityWindow
    data object Filters : CommunityWindow
}

/** A channel under Your channels: the one on this TV, what the service says about it, or both. */
@Immutable
internal data class OwnChannel(val def: CustomChannelDef?, val own: OwnShare?, /** It was shared, but how it is doing isn't known now. */ val unknown: Boolean) {
    val key: String get() = def?.id ?: own!!.id
    val name: String get() = def?.name ?: own!!.name
}

internal fun ownChannels(defs: List<CustomChannelDef>, me: CommunityMe?, account: String?): List<OwnChannel> {
    val theirs = me?.channels.orEmpty().associateBy { it.id }
    val here = defs.map { d ->
        val link = d.share?.takeIf { account == null || it.account == account }
        OwnChannel(d, link?.let { theirs[it.id] }, unknown = link != null && me == null)
    }
    val known = here.mapNotNullTo(HashSet()) { it.own?.id }
    // Shared from another TV, or deleted here since: it can still be taken down.
    return here + theirs.values.filter { it.id !in known }.map { OwnChannel(null, it, false) }
}

/** The community pages' state. Kept here, so opening a road map and coming back loses nothing. */
@HiltViewModel
class CommunityViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val service: CommunityService,
    private val repository: LiveTvRepository,
    private val roads: FranchiseRepository,
    private val loader: StudioTitleLoader,
    preferences: LiveTvPreferences
) : ViewModel() {
    val settings: StateFlow<LiveTvSettings> = preferences.settings.stateIn(viewModelScope, SharingStarted.Eagerly, LiveTvSettings())
    val maker: StateFlow<String> = roads.makerName.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val signedIn: StateFlow<Boolean> = service.signedIn.stateIn(viewModelScope, SharingStarted.Eagerly, service.isSignedIn)
    val canShare: Boolean get() = service.canShare
    fun emblem(name: String): String = roads.emblem(name)

    /** What titles are called in the viewer's language, as far as that is known. */
    internal var names by mutableStateOf(RoadNames())
        private set
    internal fun nameOf(c: SharedCard): String = names.of(c)
    private suspend fun someMaps(top: Boolean, page: Int = 0, only: String?) = service.maps(top, page, only).also { roads.wantNames(it.items + it.spot) }
    private suspend fun someChannels(top: Boolean, page: Int = 0, with: String? = null, only: String? = null) = service.channels(top, page, with, only).also { l -> (l.items + l.spot).groupBy { it.lang }.forEach { (lang, c) -> roads.wantNames(c.flatMap { it.pics }.map { it.first to null }, lang) } }
    init {
        viewModelScope.launch { roads.names.collect { names = it } }
        viewModelScope.launch { roads.addedRoads.collect { l -> added = l.mapTo(HashSet()) { it.id } } }
    }

    internal var s by mutableStateOf(StudioFocus())
        private set
    private var open: CommunityStart? = null
    internal var start by mutableStateOf(CommunityStart())
        private set
    internal var tab by mutableStateOf(CommunityTab.CHANNELS)
        private set
    internal var top by mutableStateOf(true)
        private set
    /** Every list that was asked for, by what it is of. */
    internal val channels = mutableStateMapOf<String, Listing<ChannelCard>>()
    internal val maps = mutableStateMapOf<String, Listing<SharedCard>>()
    /** The one language to show, or null for all of them. */
    internal var only by mutableStateOf<String?>(null)
        private set
    /** Every road map, to search and filter here. Null until it is there, or when the service has no such list: then they come in pages. */
    internal var finder by mutableStateOf<RoadFinder?>(null)
        private set
    private var finding: Job? = null
    /** The search field is in the header's place. */
    internal var searching by mutableStateOf(false)
        private set
    internal var query by mutableStateOf("")
        private set
    internal var filters by mutableStateOf(RoadFilters())
        private set
    internal var sort by mutableStateOf(RoadSort.POPULAR)
        private set
    /** Road maps from others that are on this TV already. */
    private var added by mutableStateOf<Set<String>>(emptySet())
    internal val search: RoadSearch? by derivedStateOf { finder?.takeIf { it.all.isNotEmpty() }?.let { RoadSearch(it, query, filters, sort, added, names) } }
    /** Something is being looked for, so the spotlight steps aside. */
    internal val looking: Boolean get() = tab == CommunityTab.MAPS && search != null && (searching || filters.picked.isNotEmpty())
    internal var me by mutableStateOf<CommunityMe?>(null)
        private set
    internal var defs by mutableStateOf<List<CustomChannelDef>>(emptyList())
        private set
    internal var refreshing by mutableStateOf(false)
        private set
    internal var spotAt by mutableIntStateOf(0)
        private set
    /** Counts up with each like, for the heart on item [beatOn]. */
    internal var beat by mutableIntStateOf(0)
        private set
    internal var beatOn = ""
        private set

    /** The channel that is open, its episodes once they are here, and the day looked at. */
    internal var card by mutableStateOf<ChannelCard?>(null)
        private set
    internal var pack by mutableStateOf<ChannelPack?>(null)
        private set
    internal var packFailed by mutableStateOf(false)
        private set
    internal var day by mutableIntStateOf(0)
    private var cameFrom: String? = null
    internal var window by mutableStateOf<CommunityWindow?>(null)
        private set
    private var windowFrom: String? = null
    internal var addName by mutableStateOf("")
    /** How many titles have been looked up while a channel is being added. */
    internal var adding by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    private var addJob: Job? = null

    private fun text(@StringRes id: Int, vararg args: Any): String = context.withAppLocale().getString(id, *args)
    private fun say(@StringRes id: Int, vararg args: Any) { s.notice = text(id, *args) }

    /** The page is on screen. One that was only covered carries on where it was. */
    internal fun begin(start: CommunityStart) {
        if (open == start) { s.focused?.let(s::focusOn); loadMine(); loadMe(); return }
        open = start
        this.start = start
        s = StudioFocus()
        tab = if (start.maps) CommunityTab.MAPS else CommunityTab.CHANNELS
        top = true
        only = null
        searching = false
        query = ""
        filters = RoadFilters()
        sort = RoadSort.POPULAR
        card = null
        window = null
        spotAt = 0
        s.focusOn(if (start.with != null) "first" else "tab-$tab")
        load()
        loadMine()
        loadMe()
    }

    internal fun end() {
        open = null
        addJob?.cancel()
        adding = null
    }

    // ------------------------------------------------------------------ the lists

    private fun keyOf(top: Boolean) = "${start.with.orEmpty()}:$top:${only.orEmpty()}"
    internal val shown: Listing<ChannelCard> get() = channels[keyOf(top)] ?: Listing()
    private val pagedMaps: Listing<SharedCard> get() = maps[keyOf(top)] ?: Listing()
    internal val shownMaps: Listing<SharedCard> by derivedStateOf {
        val l = pagedMaps
        val found = search
        // The spotlight comes with the first page, so everything shows up together.
        if (found == null || l.loading && l.spot.isEmpty() && l.items.isEmpty()) l
        else l.copy(items = found.cards, spot = if (looking) emptyList() else l.spot, more = false, loading = false, failed = false, langs = emptyMap())
    }
    internal val languages: Map<String, Int> get() = if (start.with != null) emptyMap() else if (tab == CommunityTab.MAPS) shownMaps.langs else shown.langs

    internal fun load() {
        val top = top
        val only = only
        val key = keyOf(top)
        if (tab == CommunityTab.MAPS && finder == null) viewModelScope.launch { findAll() }
        if (tab == CommunityTab.MAPS) fetch({ maps[key] }, { maps[key] = it }) { someMaps(top, only = only) }
        else {
            val with = start.with
            fetch({ channels[key] }, { channels[key] = it }) { someChannels(top, with = with, only = only) }
        }
    }

    private fun <T> fetch(now: () -> Listing<T>?, set: (Listing<T>) -> Unit, ask: suspend () -> Listing<T>) {
        set((now() ?: Listing()).copy(loading = true, failed = false))
        viewModelScope.launch {
            val r = attempt { ask() }
            val before = now() ?: Listing()
            set(r ?: before.copy(loading = false, failed = before.items.isEmpty()))
            noticePick()
        }
    }

    /** False when there was no answer. What was there before stays. */
    private suspend fun findAll(): Boolean {
        finding?.join()
        val job = viewModelScope.async { attempt { service.finder() ?: RoadFinder(emptyList()) } }
        finding = job
        val f = job.await() ?: return false
        finder = f
        roads.wantNames(f.all.take(NAMED).map { it.card })
        if (search != null && s.focused == "lang") s.focusOn("filters")
        return true
    }

    internal fun openSearch() { searching = true; s.focusOn("field") }
    internal fun lookFor(text: String) { query = text }
    internal fun filter(f: RoadFilters) { filters = f }
    internal fun nextSort() { sort = RoadSort.entries[(sort.ordinal + 1) % RoadSort.entries.size] }

    internal fun loadMore() {
        if (tab == CommunityTab.MAPS && search != null) return
        val top = top
        val key = keyOf(top)
        val with = start.with
        val only = only
        if (tab == CommunityTab.MAPS) more(maps[key], { maps[key] = it }, { it.id }) { someMaps(top, it, only) }
        else more(channels[key], { channels[key] = it }, { it.id }) { someChannels(top, it, with, only) }
    }

    private fun <T> more(now: Listing<T>?, set: (Listing<T>) -> Unit, id: (T) -> String, ask: suspend (Int) -> Listing<T>) {
        if (now == null || now.loading || !now.more) return
        set(now.copy(loading = true))
        viewModelScope.launch {
            val r = attempt { ask(now.items.size / PAGE) }
            set(if (r == null) now.copy(loading = false, more = false) else now.copy(items = (now.items + r.items).distinctBy(id), loading = false, more = r.more && r.items.isNotEmpty()))
        }
    }

    internal fun pickTab(t: CommunityTab) {
        tab = t
        spotAt = 0
        if (missing()) load()
        noticePick()
    }

    private fun missing() = when (tab) { CommunityTab.MAPS -> maps[keyOf(top)] == null; CommunityTab.CHANNELS -> channels[keyOf(top)] == null; else -> false }

    internal fun sortBy(top: Boolean) = change { this.top = top }

    /** Null shows every language again. */
    internal fun pickLanguage(l: String?) { closeWindow(); if (l != only) change { only = l } }

    /** The spotlight and the languages are the same for every choice, so they stay while the rest loads. */
    private fun change(what: () -> Unit) {
        val (c, m) = shown to pagedMaps
        what()
        if (!missing()) return
        if (tab == CommunityTab.MAPS) maps[keyOf(top)] = Listing(spot = m.spot, langs = m.langs) else channels[keyOf(top)] = Listing(spot = c.spot, langs = c.langs)
        load()
    }

    /** Asks for everything again. What is on screen stays there meanwhile. */
    internal fun refresh() {
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            val top = top
            val key = keyOf(top)
            val only = only
            val onMaps = tab == CommunityTab.MAPS
            val ok = attempt {
                if (onMaps) maps[key] = someMaps(top, only = only) else channels[key] = someChannels(top, only = only)
                (if (onMaps) maps else channels).keys.removeAll { it != key }
            } != null && (!onMaps || findAll())
            refreshing = false
            say(if (ok) R.string.community_up_to_date else R.string.community_no_answer)
        }
        loadMe()
    }

    internal fun turn(by: Int, of: Int) { if (of > 0) spotAt = (spotAt + by).mod(of) }

    private fun loadMine() { viewModelScope.launch { defs = withContext(Dispatchers.IO) { repository.customChannels() } } }

    internal fun loadMe() {
        if (!service.canShare || !service.isSignedIn) { me = null; return }
        viewModelScope.launch {
            me = attempt { service.me() } ?: return@launch
            noticePick()
        }
    }

    // ------------------------------------------------------------------ likes and the spotlight

    internal fun isLiked(id: String): Boolean = me?.liked?.contains(id) == true
    internal fun isMine(id: String): Boolean = me?.let { m -> (m.channels + m.maps).any { it.id == id } } == true
    internal fun copyOf(id: String): CustomChannelDef? = defs.firstOrNull { it.from == id }

    internal fun like(id: String, map: Boolean, on: String) {
        if (!service.canShare) return
        if (!service.isSignedIn) { openWindow(CommunityWindow.SignIn); return }
        if (isMine(id)) { say(R.string.community_like_own); return }
        val now = me ?: run { loadMe(); say(R.string.community_no_answer); return }
        val like = id !in now.liked
        fun set(liked: Boolean, count: (Int) -> Int) {
            me = me?.let { m -> m.copy(liked = if (liked) m.liked + id else m.liked - id) }
            channels.keys.toList().forEach { k -> channels[k] = channels.getValue(k).each { if (it.id == id) it.copy(likes = count(it.likes).coerceAtLeast(0)) else it } }
            maps.keys.toList().forEach { k -> maps[k] = maps.getValue(k).each { if (it.id == id) it.copy(likes = count(it.likes).coerceAtLeast(0)) else it } }
            card = card?.let { if (it.id == id) it.copy(likes = count(it.likes).coerceAtLeast(0)) else it }
            if (map) finder = finder?.each { if (it.id == id) it.copy(likes = count(it.likes).coerceAtLeast(0)) else it }
        }
        set(like) { it + if (like) 1 else -1 }
        if (like) { beatOn = on; beat++ }
        viewModelScope.launch {
            val n = attempt { service.like(id, map, like) }
            if (n != null) set(like) { n } else {
                set(!like) { it + if (like) -1 else 1 }
                say(R.string.community_no_answer)
            }
        }
    }

    private fun <T> Listing<T>.each(change: (T) -> T) = copy(items = items.map(change), spot = spot.map(change))

    /** Tells someone once that their channel was picked this week. */
    private fun noticePick() {
        val m = me ?: return
        if (open == null || start.with != null || tab != CommunityTab.CHANNELS || window != null || card != null) return
        val picked = shown.spot.firstOrNull { c -> m.channels.any { it.id == c.id && it.spot } } ?: return
        val seen = context.getSharedPreferences("community", Context.MODE_PRIVATE)
        val now = "${m.week}:${picked.id}"
        if (seen.getString(PICKED, null) == now) return
        seen.edit().putString(PICKED, now).apply()
        openWindow(CommunityWindow.Picked(picked), "pick-see")
    }

    internal fun seePick(c: ChannelCard) {
        window = null
        spotAt = shown.spot.indexOfFirst { it.id == c.id }.coerceAtLeast(0)
        s.focusOn("spot")
    }

    // ------------------------------------------------------------------ one channel

    internal fun openChannel(c: ChannelCard) {
        // Your own is looked after in its own window.
        if (isMine(c.id)) { openWindow(CommunityWindow.Own(defs.firstOrNull { it.share?.id == c.id }?.id ?: c.id)); return }
        cameFrom = s.focused
        card = c
        pack = null
        day = LocalDate.now().dayOfWeek.value - 1
        s.focusOn(if (copyOf(c.id) != null) "watch" else "add")
        loadPack()
    }

    internal fun loadPack() {
        val id = card?.id ?: return
        packFailed = false
        viewModelScope.launch {
            val r = attempt { service.channel(id) }
            if (card?.id != id) return@launch
            if (r == null) { packFailed = true; return@launch }
            card = r.first
            pack = r.second
            roads.wantNames(r.second.titles.map { it.imdb to it.show }, r.first.lang)
        }
    }

    internal fun openWindow(w: CommunityWindow, focus: String = "") {
        if (window == null) windowFrom = s.focused
        window = w
        s.focusOn(focus.ifEmpty { firstOf(w) })
        if (w == CommunityWindow.Add) addName = card?.let { names.of(it).name }.orEmpty()
    }

    private fun firstOf(w: CommunityWindow) = when (w) {
        CommunityWindow.Add -> "add-ok"
        CommunityWindow.Report -> "report-0"
        CommunityWindow.SignIn -> "signin-yes"
        CommunityWindow.Language -> "l-${only.orEmpty()}"
        CommunityWindow.Filters -> finder?.let { it.genres.firstOrNull() ?: it.kinds.firstOrNull() }?.let(::choiceId) ?: "p-go"
        is CommunityWindow.Own -> "own-first"
        is CommunityWindow.Stop -> "stop-no"
        is CommunityWindow.Picked -> "pick-see"
    }

    internal fun closeWindow() {
        if (window == CommunityWindow.Add && adding != null) { addJob?.cancel(); adding = null }
        window = null
        windowFrom?.let(s::focusOn)
    }

    /** Looks every title up through this TV's own add-ons, then saves the channel as one of the person's own. */
    internal fun add() {
        val c = card ?: return
        val p = pack
        if (p == null) { if (packFailed) loadPack(); say(R.string.community_still_loading); return }
        if (adding != null) return
        adding = 0 to p.titles.size
        addJob = viewModelScope.launch {
            var done = 0
            var poster: String? = null
            val found: Map<Int, List<CustomChannelEntry>> = coroutineScope {
                p.titles.mapIndexed { i, t ->
                    async {
                        val title = loader.title(if (t.show) "series" else "movie", t.imdb)
                        adding = ++done to p.titles.size
                        title?.let { if (poster == null || i == 0) poster = it.poster ?: poster; i to it.entries }
                    }
                }.awaitAll().filterNotNull().toMap()
            }
            val (entries, plan) = p.build(found)
            val missing = p.titles.indices.count { i -> found[i]?.any(p.titles[i]::plays) != true }
            val made = if (entries.isEmpty()) null else attempt {
                repository.createCustomChannel(addName.ifBlank { names.of(c).name }, poster, p.shuffle, entries, plan, language = p.language, from = c.id)
            }
            adding = null
            if (made == null) { say(if (entries.isEmpty()) R.string.community_add_none else R.string.community_add_failed); return@launch }
            defs = defs + made
            window = null
            s.focusOn("watch")
            s.notice = if (missing == 0) text(R.string.community_added, made.name)
            else context.withAppLocale().resources.getQuantityString(R.plurals.community_added_missing, missing, made.name, missing)
            if (service.canShare && service.isSignedIn) attempt { service.count(c.id, true) }?.let {
                if (card?.id == c.id) card = card?.let { x -> x.copy(adds = x.adds + 1) }
                channels.keys.toList().forEach { k -> channels[k] = channels.getValue(k).each { if (it.id == c.id) it.copy(adds = it.adds + 1) else it } }
            }
        }
    }

    internal fun report(reason: Int) {
        val id = card?.id ?: return
        closeWindow()
        viewModelScope.launch { say(if (attempt { service.report(id, reason) } != null) R.string.community_reported else R.string.community_no_answer) }
    }

    // ------------------------------------------------------------------ your channels

    internal val yours: List<OwnChannel> get() = ownChannels(defs, me, service.account)
    internal fun own(key: String): OwnChannel? = yours.firstOrNull { it.key == key }

    internal fun stopSharing(o: OwnChannel) {
        val id = o.own?.id ?: return
        viewModelScope.launch {
            if (attempt { service.stop(id) } == null) { say(R.string.community_no_answer); return@launch }
            o.def?.let { attempt { repository.linkCustomChannel(it.id, null) } }
            me = me?.let { m -> m.copy(channels = m.channels.filter { it.id != id }) }
            channels.keys.toList().forEach { k -> channels[k] = channels.getValue(k).let { l -> l.copy(items = l.items.filter { it.id != id }, spot = l.spot.filter { it.id != id }) } }
            spotAt = 0
            loadMine()
            closeWindow()
            say(R.string.community_stopped)
        }
    }

    /** The builder closed, or something was shared. */
    internal fun changed() { loadMine(); loadMe() }

    // ------------------------------------------------------------------ sharing one

    fun setMaker(name: String) { viewModelScope.launch { roads.setMakerName(name.trim().take(RoadShareJson.MAX_BY)) } }

    /** Null when it was sent, otherwise what went wrong. A blank answer means signing in comes first. */
    internal suspend fun send(def: CustomChannelDef): String? = try {
        val link = service.send(def, maker.value.ifBlank { ANONYMOUS })
        repository.linkCustomChannel(def.id, link)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: RoadShareException) {
        Log.w(TAG, "Not shared: ${e.code}")
        if (e.code == 401) "" else e.reason ?: text(R.string.community_share_failed)
    } catch (e: Exception) {
        Log.w(TAG, "Not shared: ${e.javaClass.simpleName}")
        text(R.string.community_share_failed)
    }

    /** Whether saving [def] is a moment to ask about sharing: a new one, or a shared one that changed. */
    internal fun asksAfterSave(def: CustomChannelDef, isNew: Boolean): Boolean {
        if (!service.canShare) return false
        val pack = ChannelPack.of(def).first ?: return false
        val link = def.share?.takeIf { it.account == service.account }
        return if (link != null) link.sent != pack.content() else isNew && def.from.isEmpty()
    }

    internal fun isShared(def: CustomChannelDef): Boolean = def.share?.let { it.account == service.account } == true && (me == null || own(def.id)?.own.let { it != null && it.status != ShareStatus.DENIED })

    /** How many shared channels have [imdb], for the line on a details page. */
    internal suspend fun countWith(imdb: String): Pair<Int, Boolean>? = attempt { service.channels(true, with = imdb) }?.let { it.items.size to it.more }

    /** One step back. False when the page closes. */
    internal fun back(): Boolean {
        if (s.changing != null) { s.changing = null; return true }
        when {
            window != null -> closeWindow()
            card != null -> { card = null; cameFrom?.let(s::focusOn) }
            searching && tab == CommunityTab.MAPS -> { searching = false; query = ""; s.focusOn("search") }
            else -> return false
        }
        return true
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Community: ${(e as? RoadShareException)?.code ?: e.javaClass.simpleName}")
        null
    }

    private companion object {
        const val TAG = "Community"
        const val PAGE = 48
        /** How many get their official names looked up right away. */
        const val NAMED = 150
        const val ANONYMOUS = "Anonymous"
        const val PICKED = "picked"
    }
}
