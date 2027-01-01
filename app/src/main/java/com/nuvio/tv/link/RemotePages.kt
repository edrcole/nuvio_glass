package com.nuvio.tv.link

import android.content.Context
import android.content.Intent
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.nuvio.one.link.Choice
import com.nuvio.one.link.Details
import com.nuvio.one.link.Fact
import com.nuvio.one.link.Item
import com.nuvio.one.link.Page
import com.nuvio.one.link.Shelf
import com.nuvio.one.link.Side
import com.nuvio.tv.kids.KidsProfiles
import com.nuvio.tv.kids.KidsRatings
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.curio.contract.CurioDiceFilter
import com.nuvio.tv.core.curio.contract.CurioDiceLength
import com.nuvio.tv.core.curio.contract.CurioMoodId
import com.nuvio.tv.core.curio.contract.CurioPick
import com.nuvio.tv.core.curio.contract.CurioPicksSource
import com.nuvio.tv.core.curio.contract.CurioRating
import com.nuvio.tv.core.curio.contract.CurioTitleKind
import com.nuvio.tv.core.curio.contract.CurioView
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tmdb.TmdbMetadataService
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.repository.LibraryRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.livetv.record.LiveTvRecordingScheduler
import com.nuvio.tv.livetv.sports.ChannelMatch
import com.nuvio.tv.livetv.sports.SportsLive
import com.nuvio.tv.livetv.sports.SportsRecordings
import com.nuvio.tv.livetv.sports.SportsVideos
import com.nuvio.tv.music.MusicLyricsRepository
import com.nuvio.tv.music.MusicSaved
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.SportsAddonSource
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.SportsRepository
import com.nuvio.tv.music.MusicLibrary
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.ui.screens.curio.moodLabelRes
import com.nuvio.tv.ui.screens.player.PlayerRuntimeController
import com.nuvio.tv.ui.screens.player.titleInfoCredits
import com.nuvio.tv.ui.screens.player.titleInfoPeople
import com.nuvio.tv.youtube.OneTubeLibrary
import com.nuvio.tv.youtube.YouTubeProgress
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtItemMenu
import com.nuvio.tv.youtube.YtKind
import com.nuvio.tv.youtube.YtPlaylistRow
import com.nuvio.tv.youtube.YtTab
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Home's rows as they are on the TV, for the phone remote's Movies page. */
object HomeShelves {
    val rows = MutableStateFlow<kotlin.Pair<Int, List<CatalogRow>>>(0 to emptyList())
}

/**
 * The pages of the phone remote: each section of the app as plain rows of titles, channels, games, videos and songs.
 * Headings that start with "@" are the remote's own words.
 */
@Singleton
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class RemotePages @Inject constructor(
    @ApplicationContext private val context: Context,
    private val live: Lazy<LiveTvPlaybackController>,
    private val listings: Lazy<LiveTvRepository>,
    private val livePrefs: Lazy<LiveTvPreferences>,
    private val progress: Lazy<WatchProgressRepository>,
    private val channelSync: Lazy<com.nuvio.tv.core.sync.androidtv.AndroidTvChannelSyncService>,
    private val library: Lazy<LibraryRepository>,
    private val sports: Lazy<SportsRepository>,
    private val curio: Lazy<CurioPicksSource>,
    private val profiles: Lazy<ProfileManager>,
    private val tmdb: Lazy<TmdbMetadataService>,
    private val tmdbApi: Lazy<TmdbApi>,
    private val tmdbSettings: Lazy<TmdbSettingsDataStore>,
    private val recorder: Lazy<LiveTvRecordingScheduler>
) {
    private val tubeTurn = Mutex()

    /** The sections this TV shows in its own menu, in the remote's order. */
    suspend fun sections(): List<String> {
        if (KidsProfiles.on) return listOfNotNull("movies", "library", "live".takeIf { KidsProfiles.now.live.isNotEmpty() })
        val settings = livePrefs.get().currentSettings()
        val hidden = SideMenuPages.hidden(settings.sideMenuHidden)
        return buildList {
            add("movies")
            if (SideMenuPages.LIBRARY !in hidden) add("library")
            add("live")
            if (sports.get().settings.value.showInSidebar) add("sports")
            if (SideMenuPages.YOUTUBE !in hidden) add("onetube")
            if (SideMenuPages.MUSIC !in hidden) add("music")
            if (SideMenuPages.CURIO !in hidden) add("curio")
        }
    }

    /** [open]: channels this profile may open. [tell] can be called more than once: rows that take longer come later. */
    suspend fun page(
        ids: RemoteTargets, id: String, tab: String, open: suspend () -> List<LiveChannel>, tube: () -> YouTubeViewModel?, tell: (Page) -> Unit
    ) {
        // Nothing outside the sections of a kids profile, whatever the phone still has open.
        if (KidsProfiles.on && (id in setOf("sports", "onetube", "music", "curio", "dice") || ids[id] is Target.Tube || ids[id] is Target.Game)) return tell(Page(id))
        when {
            id == "movies" -> tell(movies(ids))
            id == "library" -> tell(Page(id, rows = listOf(Shelf(look = "lines", items = saved(ids)))))
            id == "live" -> tell(channels(ids, tab, open()))
            id == "sports" -> tell(games(ids, tab))
            id == "onetube" -> videos(ids, tab, tube() ?: return, tell)
            id == "music" -> tell(music(ids, tab))
            id == "queue" -> tell(queue(ids))
            id == "curio" -> tell(picks(ids, tab))
            id == "dice" -> tell(roll(ids, tab))
            id.startsWith("lyrics:") -> lyrics(ids, id, tell)
            id.startsWith("comments:") -> comments(id, tab, tell)
            id.startsWith("related:") -> related(ids, id, tell)
            id.startsWith("search:") -> search(ids, id, open, tube, tell)
            else -> when (val t = ids[id]) {
                is Target.Songs -> tell(Page(id, title = t.name, rows = listOf(Shelf(look = "songs", items = songs(ids, t.songs)))))
                is Target.Album -> {
                    tell(Page(id, title = t.name, loading = true))
                    tell(Page(id, title = t.name, rows = listOf(Shelf(look = "songs", items = songs(ids, songsOf(t))))))
                }
                is Target.Tube -> tube()?.let { vm -> if (t.item.kind == YtKind.VIDEO) choices(ids, id, t.item, vm, tell) else inside(ids, id, t.item, vm, tell) }
                is Target.Actor -> tell(actor(ids, id, t))
                is Target.Game -> sports.get().eventById(t.id)?.let { ev -> game(ids, id, ev, open(), tell) }
                else -> tell(Page(id))
            }
        }
    }

    // ---------------------------------------------------------------- movies and shows

    /** As on Home: what was stopped halfway, and the next episode of a show whose last one was finished. */
    suspend fun resuming(): List<WatchProgress> {
        val halfway = withTimeoutOrNull(3_000) { progress.get().continueWatching.first() }.orEmpty()
        val next = withTimeoutOrNull(3_000) { runCatching { channelSync.get().nextEpisodes() }.getOrNull() }.orEmpty()
        return KidsRatings.keep(withNext(halfway, next)) { allows(it.contentId, it.contentType) }
    }

    fun intentOf(p: WatchProgress): Intent = Intent().apply {
        putExtra("contentId", p.contentId)
        putExtra("contentType", p.contentType)
        putExtra("videoId", p.videoId)
        putExtra("name", p.name)
        putExtra("poster", p.poster)
        putExtra("backdrop", p.backdrop)
        putExtra("logo", p.logo)
        p.season?.let { putExtra("season", it) }
        p.episode?.let { putExtra("episode", it) }
        p.episodeTitle?.let { putExtra("episodeTitle", it) }
    }

    /** One title. A show nobody has started has no episode to play, so the TV opens its page instead. */
    private fun title(
        ids: RemoteTargets, id: String, type: String, name: String, year: String?, poster: String?,
        started: WatchProgress?, rated: String = "", note: String = "", extra: List<String> = emptyList()
    ): Item {
        val show = !type.equals("movie", true)
        val playable = started != null || !show && !id.startsWith("tmdb")
        val intent = started?.let(::intentOf) ?: Intent().putExtra("contentId", id).putExtra("contentType", type)
            .apply { if (playable) putExtra("videoId", id).putExtra("name", name).putExtra("poster", poster) }
        val done = started?.let(::share) ?: 0f
        return Item(
            ids.put("title$id${started?.videoId.orEmpty()}$rated", Target.Title(intent, rated)),
            if (show) "show" else "movie", name,
            started?.season?.let { s -> "S$s E${started.episode}" } ?: year.orEmpty(),
            ids.artOf(poster ?: started?.poster),
            done = done, left = started?.let(::minutesLeft) ?: 0,
            acts = listOfNotNull("play".takeIf { playable }, "choose".takeIf { playable }, "start".takeIf { done > 0f }, "open", "episodes".takeIf { show }) + extra, note = note
        )
    }

    /**
     * One season of a show, [season] or the one to go on with. The episode to go on with comes first, under "@upnext".
     * [Item.done] is 1 for an episode that was watched.
     */
    suspend fun episodes(ids: RemoteTargets, id: String, show: Target.Title, meta: com.nuvio.tv.domain.model.Meta, season: Int?): Page {
        val all = EpisodeList.of(meta.videos)
        val contentId = show.intent.getStringExtra("contentId").orEmpty()
        val halfway = withTimeoutOrNull(3_000) { progress.get().getAllEpisodeProgress(contentId).first() }.orEmpty()
        val watched = withTimeoutOrNull(3_000) { runCatching { progress.get().getWatchedShowEpisodes() }.getOrNull() }?.get(contentId).orEmpty()
        fun item(v: com.nuvio.tv.domain.model.Video): Item {
            val at = (v.season ?: 0) to (v.episode ?: 0)
            val p = halfway[at]
            val done = if (at in watched || p?.isCompleted() == true) 1f else p?.let(::share) ?: 0f
            val intent = Intent().putExtra("contentId", contentId).putExtra("contentType", show.intent.getStringExtra("contentType"))
                .putExtra("videoId", v.id).putExtra("name", meta.name).putExtra("poster", meta.poster).putExtra("backdrop", meta.backdropUrl)
                .putExtra("logo", meta.logo).putExtra("season", at.first).putExtra("episode", at.second).putExtra("episodeTitle", v.title)
            return Item(
                ids.put("episode$contentId${v.id}", Target.Title(intent)), "episode", v.title, "S${at.first} E${at.second}", ids.artOf(v.thumbnail),
                done = done, acts = listOfNotNull("play", "choose", "start".takeIf { done > 0f && done < 1f })
            )
        }
        val goOn = (show.intent.getIntExtra("season", -1) to show.intent.getIntExtra("episode", -1))
            .let { on -> all.firstOrNull { (it.season ?: 0) to (it.episode ?: 0) == on } }
        val next = goOn ?: EpisodeList.next(all) { at -> at in watched || halfway[at]?.isCompleted() == true }
        val seasons = EpisodeList.seasons(all)
        val shown = season?.takeIf { it in seasons } ?: next?.season ?: seasons.firstOrNull() ?: 0
        return Page(
            id, "$shown", meta.name, seasons.map { Choice("$it", if (it == 0) "Specials" else "Season $it") },
            listOfNotNull(
                next?.let { Shelf("@upnext", "episodes", listOf(item(it))) },
                Shelf(look = "episodes", items = all.filter { (it.season ?: 0) == shown }.map(::item)).takeIf { it.items.isNotEmpty() }
            )
        )
    }

    private fun title(ids: RemoteTargets, m: MetaPreview, started: Map<String, WatchProgress>, note: String = ""): Item =
        title(ids, m.id, m.rawType, m.name, m.releaseInfo, m.poster, started[m.id], note = note)

    private suspend fun movies(ids: RemoteTargets): Page {
        val resume = resuming()
        val started = resume.associateBy { it.contentId }
        val (owner, rows) = HomeShelves.rows.value
        val home = if (owner == profiles.get().activeProfileId.value) rows.map { KidsRatings.row(it) } else emptyList()
        return withContext(Dispatchers.Default) {
            Page("movies", rows = listOfNotNull(
                resume.take(20).takeIf { it.isNotEmpty() }?.let { l ->
                    Shelf("@resume", "posters", l.map { title(ids, it.contentId, it.contentType, it.name, null, it.poster, it) })
                }
            ) + home.asSequence().filter { it.items.isNotEmpty() && it.type != ContentType.CHANNEL && it.type != ContentType.TV }.take(14).map { row ->
                Shelf(row.catalogName, "posters", row.items.distinctBy { it.id }.take(20).map { title(ids, it, started) })
            })
        }
    }

    /** The newest first; the phone sorts and filters them itself. */
    private suspend fun saved(ids: RemoteTargets): List<Item> {
        val started = resuming().associateBy { it.contentId }
        val all = KidsRatings.keep(withTimeoutOrNull(5_000) { library.get().libraryItems.first() }.orEmpty()) { allows(it.id, it.type) }
        return withContext(Dispatchers.Default) {
            all.distinctBy { it.type to it.id }.sortedByDescending { it.listedAt }.take(600)
                .map { e -> title(ids, e.id, e.type, e.name, e.releaseInfo, e.poster, started[e.id]) }
        }
    }

    private suspend fun actor(ids: RemoteTargets, id: String, t: Target.Actor): Page {
        val who = t.who.tmdbId ?: return Page(id, title = t.who.name)
        val detail = tmdb.get().fetchPersonDetail(who, language = tmdbSettings.get().settings.value.language) ?: return Page(id, title = t.who.name)
        return Page(id, title = t.who.name, rows = listOf(Shelf("@alsoin", "lines", KidsRatings.titles(titleInfoCredits(detail)).map { title(ids, it, emptyMap()) })))
    }

    fun details(ids: RemoteTargets, id: String, video: PlayerRuntimeController): Details {
        val s = video.uiState.value
        val f = s.titleInfoFacts
        val people = titleInfoPeople(s.castMembers, s.titleInfoCrew, s.titleInfoTmdbCast)
        return Details(
            id, s.description.orEmpty(), f.genres,
            listOfNotNull(
                f.year?.let { Fact("year", it) }, f.runtime?.let { Fact("length", it) },
                f.ageRating?.let { Fact("rated", it) }, f.rating?.let { Fact("score", "%.1f".format(it)) }
            ),
            people.take(40).map { p ->
                val at = ids.put("who${p.tmdbId ?: p.name}", Target.Actor(p))
                Item(at, "person", p.name, p.character.orEmpty(), ids.artOf(p.photo), page = if (p.tmdbId != null) at else "")
            }
        )
    }

    // ---------------------------------------------------------------- live TV and sports

    suspend fun lines(ids: RemoteTargets, list: List<LiveChannel>): List<Item> {
        val now = System.currentTimeMillis()
        val on = listings.get().nowNextForChannels(list.map { it.key })
        val watching = live.get().state.value.channelKey
        return list.map { ch ->
            val show = on[ch.key]?.firstOrNull { it.startMs <= now && it.stopMs > now }
            Item(
                ids.put("live${ch.key}", Target.Live(ch.key)), "live", ch.name, show?.title.orEmpty(), ids.artOf(ch.logo),
                done = show?.let { (now - it.startMs).toFloat() / (it.stopMs - it.startMs).coerceAtLeast(1) } ?: 0f,
                left = show?.let { ((it.stopMs - now) / 60_000).toInt() + 1 } ?: 0, on = ch.key == watching
            )
        }
    }

    private suspend fun channels(ids: RemoteTargets, tab: String, open: List<LiveChannel>): Page {
        val user = livePrefs.get().userState.first()
        val byKey = open.associateBy { it.key }
        val at = tab.ifEmpty { if (user.favorites.any { it in byKey }) "favorites" else if (user.recent.any { it in byKey }) "recent" else "all" }
        val list = when (at) {
            "favorites" -> user.favorites.mapNotNull(byKey::get)
            "recent" -> user.recent.mapNotNull(byKey::get)
            else -> open
        }
        return Page("live", at, rows = listOf(Shelf(look = "lines", items = lines(ids, list.take(MOST_CHANNELS)))))
    }

    private fun side(ids: RemoteTargets, s: com.nuvio.tv.livetv.sports.Side, scores: Boolean) = Side(
        s.team.name, s.score?.takeIf { scores }.orEmpty(), ids.artOf(s.team.logo),
        s.team.color?.let { "#%06x".format(java.util.Locale.ROOT, it and 0xffffff) }.orEmpty()
    )

    /** Whether the score of a game that is on can stay in a corner. */
    private fun canPin(ev: SportsEvent) = sports.get().settings.value.let { it.pinnedScores && !it.hideScores } &&
        ev.state == GameState.LIVE && ev.away != null && ev.home != null

    /** The channel a game would be recorded from: the first of the viewer's own, as on the TV. */
    private fun ownChannel(ev: SportsEvent, open: List<LiveChannel>): LiveChannel? {
        if (!ev.hasTime || ev.state == GameState.POST) return null
        val allowed = open.associateBy { it.key }
        return sports.get().matches.value[ev.id].orEmpty().filter { it.channel.sourceId != SportsAddonSource.SOURCE_ID }.firstNotNullOfOrNull { allowed[it.channel.key] }
    }
    private fun recording(ev: SportsEvent) = SportsRecordings.forEvent(ev, recorder.get().schedules.value)

    /** [open] is only needed on the game's own page, for recording it. */
    private fun game(ids: RemoteTargets, ev: SportsEvent, open: List<LiveChannel> = emptyList()): Item {
        val repo = sports.get()
        val shown = repo.matches.value[ev.id].orEmpty()
        val watching = live.get().state.value.channelKey
        val scores = !repo.settings.value.hideScores && ev.state != GameState.PRE
        val at = ids.put("game${ev.id}", Target.Game(ev.id))
        val soon = ev.state == GameState.PRE
        return Item(
            at, "game", ev.title, SportsCatalog.leagues.firstOrNull { it.id == ev.leagueId }?.name ?: ev.subtitle.orEmpty(),
            acts = listOfNotNull(
                "play".takeIf { ev.state == GameState.LIVE && shown.isNotEmpty() },
                (if (repo.isReminded(ev)) "unremind" else "remind").takeIf { soon },
                (if (repo.isReminded(ev) && repo.switchesFor(ev)) "unswitch" else "switch").takeIf { soon && ev.hasTime },
                (if (ev.id in SportsLive.pins.value) "unpin" else "pin").takeIf { canPin(ev) },
                (if (recording(ev) != null) "unrecord" else "record").takeIf { open.isNotEmpty() && (ownChannel(ev, open) != null || ev.state != GameState.POST && recording(ev) != null) },
                (if (repo.follows.value.alertGames.any { it.eventId == ev.id }) "unalert" else "alert").takeIf { soon || ev.state == GameState.LIVE }
            ),
            page = at, note = if (soon) "" else ev.status?.takeIf { scores || ev.state == GameState.POST }.orEmpty(),
            on = watching != null && ev.state == GameState.LIVE && shown.any { it.channel.key == watching },
            sides = listOfNotNull(ev.away, ev.home).map { side(ids, it, scores) },
            at = if (soon) ev.startMs else 0, live = ev.state == GameState.LIVE
        )
    }

    private suspend fun games(ids: RemoteTargets, tab: String): Page {
        val repo = sports.get()
        repo.start()
        if (System.currentTimeMillis() - repo.updatedAt.value > 120_000) repo.refreshNow()
        val all = withTimeoutOrNull(12_000) { repo.events.first { it.isNotEmpty() } }.orEmpty()
        val f = repo.follows.value
        val teams = f.teams.mapTo(HashSet()) { it.key }
        fun mine(ev: SportsEvent) = ev.leagueId in f.leagues || ev.word != null || listOfNotNull(ev.away, ev.home).any { it.team.key in teams }
        val at = tab.ifEmpty { if (f.isEmpty) "all" else "mine" }
        return withContext(Dispatchers.Default) {
            val list = if (at == "mine") all.filter(::mine) else all
            val today = System.currentTimeMillis()
            fun shelf(name: String, events: List<SportsEvent>) = events.takeIf { it.isNotEmpty() }?.let { l -> Shelf(name, "games", l.take(40).map { game(ids, it) }) }
            Page("sports", at, rows = listOfNotNull(
                shelf("@live", list.filter { it.state == GameState.LIVE }),
                shelf("@next", list.filter { it.state == GameState.PRE && it.startMs > today - 3 * HOUR && it.startMs < today + 48 * HOUR }.sortedBy { it.startMs }),
                shelf("@finished", list.filter { it.state == GameState.POST && it.startMs > today - 36 * HOUR }.sortedByDescending { it.startMs })
            ))
        }
    }

    private suspend fun game(ids: RemoteTargets, id: String, ev: SportsEvent, open: List<LiveChannel>, tell: (Page) -> Unit) {
        val repo = sports.get()
        val over = ev.state == GameState.POST
        // Its replays and highlights are only looked for once somebody opens it.
        if (over) repo.openGame(ev)
        fun clips() = repo.settings.value.let { s ->
            SportsVideos.merge(repo.vodMatches.value[ev.id].orEmpty(), repo.videoMatches.value[ev.id].orEmpty(), s.showHighlights, s.showCondensed)
        }.take(24)
        var plays = emptyList<Item>()
        suspend fun show(loading: Boolean) = tell(gamePage(ids, id, ev, open, clips(), plays, loading))
        show(loading = true)
        if (ev.state != GameState.PRE && !repo.settings.value.hideScores) {
            plays = withTimeoutOrNull(8_000) { repo.scoringPlays(ev) }.orEmpty().takeLast(12).asReversed()
                .mapIndexed { i, p -> Item("play$i", "play", p.text, listOfNotNull(p.clock.takeIf { it.isNotBlank() }, p.teamAbbr).joinToString(" · ")) }
        }
        if (over) {
            show(loading = true)
            var had = clips().size
            withTimeoutOrNull(20_000) {
                while (ev.id !in repo.vodMatches.value || ev.id !in repo.videoMatches.value) {
                    delay(500)
                    if (clips().size != had) { had = clips().size; show(loading = true) }
                }
            }
        }
        show(loading = false)
    }

    private suspend fun gamePage(
        ids: RemoteTargets, id: String, ev: SportsEvent, open: List<LiveChannel>, clips: List<ChannelMatch>, plays: List<Item>, loading: Boolean
    ): Page {
        val allowed = open.associateBy { it.key }
        val shown = sports.get().matches.value[ev.id].orEmpty().mapNotNull { allowed[it.channel.key] }.distinctBy { it.key }.take(12)
        return Page(id, title = ev.title, rows = listOfNotNull(
            Shelf(look = "games", items = listOf(game(ids, ev, open))),
            shown.takeIf { it.isNotEmpty() && ev.state != GameState.POST }?.let { Shelf("@channels", "lines", lines(ids, it)) },
            clips.takeIf { it.isNotEmpty() }?.let { l ->
                Shelf("@highlights", "lines", l.map { m -> Item(ids.put("clip${m.channel.key}", Target.Clip(m.channel)), "clip", m.channel.name, m.how, ids.artOf(m.channel.logo)) })
            },
            plays.takeIf { it.isNotEmpty() }?.let { Shelf("@scoring", "plays", it) }
        ), loading = loading)
    }

    /** The first of a game's channels this profile may open, or null when only a sports add-on has it. */
    fun channelOf(event: String, open: List<LiveChannel>): LiveChannel? {
        val allowed = open.associateBy { it.key }
        return sports.get().matches.value[event].orEmpty().firstNotNullOfOrNull { allowed[it.channel.key] }
    }
    fun onAddon(event: String): Boolean = sports.get().matches.value[event].orEmpty().any { it.channel.sourceId == SportsAddonSource.SOURCE_ID }

    /** A highlight ready to play, or null when it can't be. */
    suspend fun playable(clip: LiveChannel): LiveChannel? = runCatching { sports.get().playableVideo(clip) }.getOrNull()

    /** What the TV has to say about it, if anything. */
    suspend fun change(event: String, act: String, open: suspend () -> List<LiveChannel>): String? {
        val repo = sports.get()
        val ev = repo.eventById(event) ?: return null
        when (act) {
            "remind", "unremind" -> if (repo.isReminded(ev) == (act == "unremind")) repo.toggleReminder(ev)
            "alert", "unalert" -> if (repo.follows.value.alertGames.any { it.eventId == ev.id } == (act == "unalert")) repo.toggleGameAlerts(ev)
            "switch", "unswitch" -> repo.setAutoSwitch(ev, act == "switch")
            "pin", "unpin" -> if (canPin(ev) && (ev.id in SportsLive.pins.value) == (act == "unpin")) SportsLive.togglePin(ev.id)
            "record" -> if (recording(ev) == null) return ownChannel(ev, open())?.let { record(ev, it) }
            "unrecord" -> recording(ev)?.let { recorder.get().cancel(it.id) }
        }
        return null
    }

    /** From five minutes before it starts, for as long as its sport usually takes. */
    private suspend fun record(ev: SportsEvent, channel: LiveChannel): String {
        val early = (SportsRecordings.EARLY_MS - livePrefs.get().currentSettings().recordPreMinutes * 60_000L).coerceAtLeast(0L)
        return recorder.get().add(channel, EpgProgram(
            startMs = ev.startMs - early, stopMs = ev.startMs + SportsRecordings.defaultLength(ev) * 60_000L, title = ev.title,
            description = listOfNotNull(SportsCatalog.league(ev.leagueId)?.name, ev.subtitle).joinToString(" · ").ifBlank { null }
        ))
    }

    // ---------------------------------------------------------------- OneTube

    private fun video(ids: RemoteTargets, v: YtItem, from: List<YtItem>): Item {
        val id = ids.put("tube${v.kind}${v.videoId ?: v.channelId ?: v.title}", Target.Tube(v, from))
        return Item(
            id, "video", v.title, listOfNotNull(v.author, v.meta).filter { it.isNotBlank() }.joinToString(" · "), ids.artOf(v.thumbnail),
            done = v.percentWatched.coerceIn(0, 100) / 100f, page = if (v.kind == YtKind.VIDEO) "" else id,
            note = v.badge.orEmpty(), live = v.isLive, acts = if (v.kind == YtKind.VIDEO) listOf("play", "more") else emptyList()
        )
    }

    private fun shelves(ids: RemoteTargets, vm: YouTubeViewModel): List<Shelf> {
        val s = vm.state.value
        return s.rows.take(12).filter { it.items.isNotEmpty() }.map { r -> Shelf(r.title, "videos", r.items.take(14).map { video(ids, it, r.items) }) } +
            listOfNotNull(s.grid.takeIf { it.isNotEmpty() }?.let { g -> Shelf(look = "videos", items = g.take(80).map { video(ids, it, g) }) })
    }

    private suspend fun videos(ids: RemoteTargets, tab: String, vm: YouTubeViewModel, tell: (Page) -> Unit) {
        val tabs = listOf(YtTab.HOME, YtTab.SUBSCRIPTIONS, YtTab.PLAYLISTS, YtTab.HISTORY)
        val at = tabs.firstOrNull { it.name.equals(tab, true) } ?: YtTab.HOME
        val words = context.withAppLocale()
        val names = tabs.map { Choice(it.name.lowercase(java.util.Locale.ROOT), words.getString(it.titleRes), it == at) }
        val name = at.name.lowercase(java.util.Locale.ROOT)
        tell(Page("onetube", name, tabs = names, loading = true))
        val rows = tubeTurn.withLock {
            vm.startForPane(listOf(at))
            if (vm.state.value.tab != at || vm.state.value.subTitle != null) vm.selectTab(at, remember = false)
            withTimeoutOrNull(20_000) { vm.state.first { it.tab == at && it.subTitle == null && !it.loading } }
            shelves(ids, vm)
        }
        tell(Page("onetube", name, tabs = names, rows = rows))
    }

    private suspend fun inside(ids: RemoteTargets, id: String, item: YtItem, vm: YouTubeViewModel, tell: (Page) -> Unit) {
        tell(Page(id, title = item.title, loading = true))
        val rows = tubeTurn.withLock {
            vm.startForPane(listOf(YtTab.HOME))
            vm.open(item)
            withTimeoutOrNull(20_000) { vm.state.first { !it.loading } }
            shelves(ids, vm).also { vm.back() }
        }
        tell(Page(id, title = item.title, rows = rows))
    }

    /** One video with what can be done with it. Who made it and where it is saved have to be asked first. */
    private suspend fun choices(ids: RemoteTargets, id: String, item: YtItem, vm: YouTubeViewModel, tell: (Page) -> Unit) {
        val m = menuOf(item, vm)
        val plain = video(ids, item, (ids[id] as? Target.Tube)?.from ?: listOf(item))
        tell(Page(id, title = item.title, rows = listOf(Shelf(look = "videos", items = listOf(
            plain.copy(sub = m?.item?.author?.takeIf { it.isNotBlank() } ?: plain.sub, acts = listOfNotNull(
                "play", laterRow(m?.playlists)?.let { if (it.contains) "unlater" else "later" },
                m?.subscribed?.takeIf { m.item.channelId != null }?.let { if (it) "unsubscribe" else "subscribe" },
                "hide".takeIf { !item.source.feedbackToken.isNullOrBlank() }
            ))
        )))))
    }

    private suspend fun menuOf(item: YtItem, vm: YouTubeViewModel): YtItemMenu? {
        vm.openMenu(item)
        return withTimeoutOrNull(10_000) {
            vm.menu.first { m -> m != null && m.item.videoId == item.videoId && !m.loadingChannel && !m.loadingPlaylists && m.subscribed != null }
        } ?: vm.menu.value?.takeIf { it.item.videoId == item.videoId }
    }

    /** What the TV has to say about it, if anything. */
    suspend fun change(item: YtItem, act: String, vm: YouTubeViewModel): String? {
        val m = vm.menu.value?.takeIf { it.item.videoId == item.videoId && it.subscribed != null } ?: menuOf(item, vm) ?: return null
        when (act) {
            "subscribe", "unsubscribe" -> if (m.subscribed == (act == "unsubscribe")) vm.menuToggleSubscribe()
            "later", "unlater" -> laterRow(m.playlists)?.takeIf { it.contains == (act == "unlater") }?.let(vm::menuTogglePlaylist)
            "hide" -> vm.menuNotInterested()
            else -> return null
        }
        return withTimeoutOrNull(10_000) { vm.menu.first { it?.busy != true } }?.message
    }

    /** What the viewers wrote, in the order the TV has them. */
    private suspend fun comments(id: String, tab: String, tell: (Page) -> Unit) {
        val vm = WatchPlayers.tube?.about ?: return tell(Page(id))
        withTimeoutOrNull(12_000) { vm.state.first { !it.loading || it.info != null } }
        val info = vm.state.value.info
        if ((if (vm.state.value.commentsSort == 1) info?.newestCommentsKey else info?.commentsKey).isNullOrBlank()) return tell(Page(id))
        if (tab == "more") vm.loadMoreComments() else vm.loadComments()
        withTimeoutOrNull(15_000) { vm.state.first { !it.commentsLoading } }
        val s = vm.state.value
        if (s.info?.videoId != info?.videoId) return
        tell(Page(
            id, tabs = if (s.canLoadMoreComments) listOf(Choice("more", "")) else emptyList(),
            rows = listOf(Shelf(look = "comments", items = s.comments.take(MOST_COMMENTS).mapIndexed { i, c ->
                Item("comment$i", "comment", c.author, note = c.text, likes = c.likes.orEmpty(), replies = c.replyCount.orEmpty())
            }))
        ))
    }

    private suspend fun related(ids: RemoteTargets, id: String, tell: (Page) -> Unit) {
        val vm = WatchPlayers.tube?.about ?: return tell(Page(id))
        vm.loadRelated()
        withTimeoutOrNull(15_000) { vm.state.first { !it.relatedLoading } }
        val all = vm.state.value.related
        tell(Page(id, rows = listOf(Shelf(look = "videos", items = all.take(40).map { video(ids, it, all) }))))
    }

    // ---------------------------------------------------------------- Music

    /** The words of the song that is on. */
    private suspend fun lyrics(ids: RemoteTargets, id: String, tell: (Page) -> Unit) {
        val song = MusicPlayer.state.value.song?.takeIf { id == "lyrics:" + ids.idOf("song${it.videoId}") } ?: return
        val found = withTimeoutOrNull(20_000) { runCatching { MusicLyricsRepository.lyrics(song) }.getOrNull() }
        val lines = found?.lines.orEmpty().filter { it.text.isNotBlank() }
        tell(Page(id, rows = if (lines.isEmpty()) emptyList() else listOf(Shelf(
            look = if (found?.hasTiming == true) "lyrics" else "words",
            items = lines.mapIndexed { i, l -> Item("line$i", "line", l.text, at = l.timeMs) }
        ))))
    }

    private val albumSongs = android.util.LruCache<String, List<Song>>(20)
    suspend fun songsOf(album: Target.Album): List<Song> = albumSongs[album.browseId]
        ?: YtMusicRepository.browseSongs(album.browseId).getOrNull()?.songs.orEmpty().also { if (it.isNotEmpty()) albumSongs.put(album.browseId, it) }

    private fun songs(ids: RemoteTargets, list: List<Song>): List<Item> {
        val on = MusicPlayer.state.value.song?.videoId
        return list.take(300).mapIndexed { i, s -> song(ids, s, Target.Track(list, i), on) }
    }

    private fun song(ids: RemoteTargets, s: Song, target: Target, on: String?): Item = Item(
        ids.put("song${target.javaClass.simpleName}${s.videoId}${(target as? Target.Track)?.list?.size ?: (target as? Target.Queued)?.at}", target),
        "music", s.title, s.artist, ids.artOf(s.thumbnailUrl), note = s.durationText.orEmpty(), on = s.videoId == on,
        acts = when (target) {
            is Target.Queued -> listOf("play", "up", "down", "remove")
            else -> listOf("play", "next", "queue")
        } + listOf("radio", if (MusicLibrary.isLiked(s.videoId)) "unlike" else "like")
    )

    private fun ready() { MusicPlayer.init(context); MusicLibrary.init(context); MusicSaved.init(context) }

    private fun music(ids: RemoteTargets, tab: String): Page {
        ready()
        val at = tab.ifEmpty { "home" }
        fun playlists() = MusicLibrary.playlists.value.map { p ->
            val id = ids.put("songs${p.id}", Target.Songs(p.name, p.songs.map { it.toSong() }, p.id))
            Item(id, "playlist", p.name, "${p.songs.size}", ids.artOf(p.songs.firstNotNullOfOrNull { it.thumbnailUrl }), page = id)
        }
        fun albums() = MusicSaved.albums.value.sortedByDescending { it.savedAt }.map { a ->
            val id = ids.put("album${a.browseId}", Target.Album(a.browseId, a.title))
            Item(id, "album", a.title, a.artist, ids.artOf(a.thumbnailUrl), page = id)
        }
        return Page("music", at, rows = when (at) {
            "liked" -> listOf(Shelf(look = "songs", items = songs(ids, MusicLibrary.liked.value.map { it.toSong() })))
            "playlists" -> listOf(Shelf(look = "lines", items = playlists()))
            "albums" -> listOf(Shelf(look = "lines", items = albums()))
            else -> listOf(
                Shelf("@albums", "squares", albums().take(12)),
                Shelf("@playlists", "squares", playlists().filter { it.sub != "0" }.take(12)),
                Shelf("@again", "songs", songs(ids, MusicLibrary.recents.value.take(40).map { it.toSong() }))
            ).filter { it.items.isNotEmpty() }
        })
    }

    private fun queue(ids: RemoteTargets): Page {
        val s = MusicPlayer.state.value
        val from = s.index.coerceAtLeast(0)
        return Page("queue", rows = listOf(Shelf(look = "songs", items = s.queue.drop(from).take(60).mapIndexed { i, song ->
            val item = song(ids, song, Target.Queued(from + i, song), null)
            if (i == 0) item.copy(on = true, acts = item.acts - setOf("up", "down", "remove"))
            else item.copy(acts = item.acts - setOfNotNull("up".takeIf { i == 1 }, "down".takeIf { from + i == s.queue.lastIndex }))
        })))
    }

    // ---------------------------------------------------------------- Curio

    private fun mood(name: String) = CurioMoodId.entries.firstOrNull { it.name == name } ?: CurioMoodId.ForYou

    private suspend fun pick(ids: RemoteTargets, p: CurioPick, started: Map<String, WatchProgress>): Item {
        val rated = withTimeoutOrNull(500) { curio.get().ratingOf(p.key).first() }
        return title(
            ids, p.metaId, p.metaType, p.title, p.year?.toString(), p.poster, started[p.metaId], p.key, p.reason,
            listOf(
                if (rated == CurioRating.Loved) "unlove" else "love", if (rated == CurioRating.Liked) "unlike" else "like",
                if (rated == CurioRating.NotForMe) "undislike" else "dislike"
            )
        )
    }

    private suspend fun picks(ids: RemoteTargets, tab: String): Page {
        val at = mood(tab)
        val all = withTimeoutOrNull(4_000) { curio.get().picks.first { it != null } }
        val general = all?.shelves.orEmpty().filter { it.view == CurioView.General && it.picks.isNotEmpty() }
        val words = context.withAppLocale()
        val started = resuming().associateBy { it.contentId }
        return Page(
            "curio", at.name, tabs = general.mapNotNull { it.mood }.distinct().sorted().map { Choice(it.name, words.getString(moodLabelRes(it)), it == at) },
            rows = listOfNotNull(general.firstOrNull { it.mood == at }?.let { s -> Shelf(look = "lines", items = s.picks.take(40).map { pick(ids, it, started) }) })
        )
    }

    private val rolled = LinkedHashSet<String>()

    /** [answers]: kind:mood:length, each "any" or a name of the engine's own. */
    private suspend fun roll(ids: RemoteTargets, answers: String): Page {
        val (kind, mood, length) = (answers.split(':') + listOf("", "", "")).take(3)
        val filter = CurioDiceFilter(
            length = CurioDiceLength.entries.firstOrNull { it.name == length }, kind = CurioTitleKind.entries.firstOrNull { it.name == kind },
            mood = CurioMoodId.entries.firstOrNull { it.name == mood && it != CurioMoodId.ForYou }
        )
        var found = curio.get().roll(filter, rolled.toSet()).pick
        if (found == null && rolled.isNotEmpty()) {
            rolled.clear()
            found = curio.get().roll(filter, emptySet()).pick
        }
        val p = found ?: return Page("dice", answers)
        rolled += p.key
        return Page("dice", answers, rows = listOf(Shelf(look = "lines", items = listOf(pick(ids, p, resuming().associateBy { it.contentId })))))
    }

    /** Whether [act] was a rating. */
    suspend fun rate(key: String, act: String): Boolean {
        val rating = when (act) {
            "love" -> CurioRating.Loved
            "like" -> CurioRating.Liked
            "dislike" -> CurioRating.NotForMe
            "unlove", "unlike", "undislike" -> CurioRating.Cleared
            else -> return false
        }
        if (key.isEmpty()) return false
        curio.get().rate(key, rating)
        return true
    }

    // ---------------------------------------------------------------- search

    /** What is on this TV at once, then what has to be looked up elsewhere. */
    private suspend fun search(ids: RemoteTargets, id: String, open: suspend () -> List<LiveChannel>, tube: () -> YouTubeViewModel?, tell: (Page) -> Unit) {
        val q = id.removePrefix("search:").trim().take(80)
        if (q.length < 2) return tell(Page(id))
        val sections = sections()
        val resume = resuming()
        val started = resume.associateBy { it.contentId }
        val mine = LinkedHashMap<String, Item>()
        resume.filter { it.name.contains(q, true) }.forEach { mine[it.contentId] = title(ids, it.contentId, it.contentType, it.name, null, it.poster, it) }
        KidsRatings.keep(withTimeoutOrNull(3_000) { library.get().libraryItems.first() }.orEmpty().filter { it.name.contains(q, true) && it.id !in mine }) { allows(it.id, it.type) }
            .forEach { mine[it.id] = title(ids, it.id, it.type, it.name, it.releaseInfo, it.poster, started[it.id]) }
        val channels = open()
        val now = System.currentTimeMillis()
        val named = channels.filter { it.name.contains(q, true) }.sortedBy { !it.name.startsWith(q, true) }.take(12)
        val showing = listings.get().searchListings(q, channels.map { it.key }, now, now + 1).keys
        val tv = lines(ids, (named + channels.filter { it.key in showing && it !in named }).take(20))
        val games = if ("sports" in sections) sports.get().events.value.filter { ev ->
            ev.state != GameState.POST && (ev.title.contains(q, true) || listOfNotNull(ev.away, ev.home).any { it.team.fullName.contains(q, true) })
        }.take(10).map { game(ids, it) } else emptyList()
        coroutineScope {
            val titles = async { runCatching { lookUp(ids, q) }.getOrDefault(emptyList()) }
            val songs = async { if ("music" in sections) runCatching { findSongs(ids, q) }.getOrDefault(emptyList()) else emptyList() }
            val videos = async { if ("onetube" in sections) tube()?.let { vm -> runCatching { findVideos(ids, q, vm) }.getOrDefault(emptyList()) }.orEmpty() else emptyList() }
            fun rows(more: List<Item>, songs: List<Item>, videos: List<Item>): List<Shelf> {
                val names = mine.values.mapTo(HashSet()) { it.kind to it.title.lowercase() }
                return listOf(
                    Shelf("@titles", "lines", (mine.values + more.filter { (it.kind to it.title.lowercase()) !in names }).take(24)),
                    Shelf("@tv", "lines", tv), Shelf("@games", "games", games), Shelf("@songs", "songs", songs), Shelf("@videos", "videos", videos)
                ).filter { it.items.isNotEmpty() }
            }
            tell(Page(id, rows = rows(emptyList(), emptyList(), emptyList()), loading = true))
            val t = withTimeoutOrNull(8_000) { titles.await() }.orEmpty()
            val s = withTimeoutOrNull(8_000) { songs.await() }.orEmpty()
            tell(Page(id, rows = rows(t, s, emptyList()), loading = true))
            tell(Page(id, rows = rows(t, s, videos.await())))
        }
    }

    private suspend fun lookUp(ids: RemoteTargets, q: String): List<Item> = coroutineScope {
        val api = tmdbApi.get()
        val key = BuildConfig.TMDB_API_KEY
        val movies = async { api.searchMovies(key, q).body()?.results.orEmpty().map { "movie" to it } }
        val shows = async { api.searchTv(key, q).body()?.results.orEmpty().map { "series" to it } }
        val found = (movies.await() + shows.await()).filter { it.second.posterPath != null }.sortedByDescending { it.second.voteCount ?: 0 }.take(16)
        KidsRatings.keep(found) { allows("tmdb:${it.second.id}", it.first) }.map { (type, r) ->
            title(ids, "tmdb:${r.id}", type, r.title ?: r.name.orEmpty(), (r.releaseDate ?: r.firstAirDate)?.take(4), "https://image.tmdb.org/t/p/w342${r.posterPath}", null)
        }
    }

    private suspend fun findSongs(ids: RemoteTargets, q: String): List<Item> {
        ready()
        val found = YtMusicRepository.search(q, SearchFilter.SONGS).getOrDefault(emptyList())
            .mapNotNull { (it as? SearchResult.Track)?.song ?: (it as? SearchResult.TopTrack)?.song }.distinctBy { it.videoId }.take(12)
        return songs(ids, found)
    }

    private suspend fun findVideos(ids: RemoteTargets, q: String, vm: YouTubeViewModel): List<Item> = tubeTurn.withLock {
        vm.startForPane(listOf(YtTab.HOME))
        vm.searchForPane(q)
        withTimeoutOrNull(15_000) { vm.state.first { !it.loading } }
        val s = vm.state.value
        val all = (s.rows.flatMap { it.items } + s.grid).filter { it.kind != YtKind.CHANNEL }.distinctBy { it.videoId ?: it.title }
        vm.closeSearchForPane()
        all.take(16).map { video(ids, it, all) }
    }

    internal companion object {
        private const val HOUR = 3_600_000L
        private const val MOST_CHANNELS = 400
        private const val MOST_COMMENTS = 200

        /** Watch later among a video's playlists: the account's, or the one kept on this TV. */
        fun laterRow(rows: List<YtPlaylistRow>?): YtPlaylistRow? = rows?.firstOrNull { it.id == "WL" || it.id == OneTubeLibrary.WATCH_LATER }

        /** The latest first. A show that is halfway through an episode is there once, with that one. */
        fun withNext(halfway: List<WatchProgress>, next: List<WatchProgress>): List<WatchProgress> {
            val there = halfway.mapTo(HashSet()) { it.contentId }
            return (halfway + next.filter { it.contentId !in there }).sortedByDescending { it.lastWatched }
        }
        fun share(p: WatchProgress): Float =
            (p.progressPercent?.div(100f) ?: if (p.duration > 0) p.position.toFloat() / p.duration else 0f).coerceIn(0f, 1f)
        fun minutesLeft(p: WatchProgress): Int = if (p.duration <= 0) 0 else (p.duration * (1 - share(p)) / 60_000).toInt()
    }
}
