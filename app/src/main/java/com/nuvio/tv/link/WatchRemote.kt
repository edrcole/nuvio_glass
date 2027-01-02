package com.nuvio.tv.link

import kotlinx.coroutines.flow.update
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.C
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.nuvio.one.link.*
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.repository.LibraryRepository
import com.nuvio.tv.livetv.data.LiveTvChannelStore
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.parental.ParentalControls
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.remote.RemoteAction
import com.nuvio.tv.remote.RemoteInputOwner
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.ui.screens.player.currentPlaybackDurationMs
import com.nuvio.tv.ui.screens.player.currentPlaybackPositionMs
import com.nuvio.tv.ui.screens.player.oneTubeVideoId
import com.nuvio.tv.ui.screens.player.onEvent
import com.nuvio.tv.ui.theme.NuvioColorScheme
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What the watch needs the app's window for. */
interface WatchHost {
    /** OneTube for the phone's pages, apart from the one on screen. */
    fun oneTubeForRemote(): com.nuvio.tv.youtube.YouTubeViewModel
    fun playFromRemote(video: com.nuvio.tv.youtube.YtPlayable)
    /** After its PIN was checked. */
    fun watchAsFromRemote(profileId: Int)
    fun openTitleFromWatch(intent: Intent)
    fun openLinkFromWatch(url: String)
    /** The video of the song that is on, in Music. */
    fun openMusicVideoFromRemote()
}

/**
 * Lets a watch on the home network control this TV while the app is open. Off until it is turned on.
 * Addresses of streams, add-ons and pictures never leave the TV: the watch only gets ids made here.
 */
@Singleton
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class WatchRemote @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val live: Lazy<LiveTvPlaybackController>,
    private val channels: Lazy<LiveTvChannelStore>,
    private val listings: Lazy<LiveTvRepository>,
    private val livePrefs: Lazy<LiveTvPreferences>,
    private val library: Lazy<LibraryRepository>,
    private val pages: RemotePages,
    private val curio: Lazy<com.nuvio.tv.core.curio.contract.CurioPicksSource>,
    private val profiles: Lazy<com.nuvio.tv.core.profile.ProfileManager>,
    private val locks: Lazy<com.nuvio.tv.data.local.ProfileLockStateDataStore>,
    private val profileSync: Lazy<com.nuvio.tv.core.sync.ProfileSyncService>,
    private val avatars: Lazy<com.nuvio.tv.data.remote.supabase.AvatarRepository>,
    private val sports: Lazy<com.nuvio.tv.livetv.sports.SportsRepository>,
    private val metas: Lazy<com.nuvio.tv.domain.repository.MetaRepository>,
    private val playerSettings: Lazy<com.nuvio.tv.data.local.PlayerSettingsDataStore>
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store by lazy { WatchRemoteStore(context) }
    private val link by lazy { WatchLink(store, ::tvName, ::answer, ::linesChanged, paired = { _justPaired.value = it; expectedLinked.value = true }, page = { WebRemote.file(context, it) }, fromWeb = ::fromWeb) }
    private var activity = WeakReference<Activity>(null)
    private var visible = false
    /** Past the profile and PIN screens. Until then the watch sees no titles and can't open any. */
    private var inside = false
    private var theme = Theme()
    private var updates: Job? = null
    private val keys = Mutex()

    data class Known(val id: String, val name: String, val kind: String, val connected: Boolean, val lastUsed: Long)

    private val _on = MutableStateFlow(false)
    val on: StateFlow<Boolean> = _on.asStateFlow()
    private val _known = MutableStateFlow<List<Known>>(emptyList())
    val known: StateFlow<List<Known>> = _known.asStateFlow()
    private val _portTaken = MutableStateFlow(false)
    /** Another app on this TV already listens where the watch looks. */
    val portTaken: StateFlow<Boolean> = _portTaken.asStateFlow()
    val ask: StateFlow<PairingAsk?> get() = link.ask
    private val _justPaired = MutableStateFlow<String?>(null)
    /** Name of the remote that just entered its code, until the notice about it has been shown. */
    val justPaired: StateFlow<String?> = _justPaired.asStateFlow()
    fun pairedShown() { _justPaired.value = null }

    /** This TV's address on the home network. Null without one. */
    suspend fun address(): String? = withContext(Dispatchers.IO) {
        runCatching {
            java.net.NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
                // A cable or Wi-Fi before anything an app made up.
                .sortedBy { n -> listOf("eth", "wlan").indexOfFirst { n.name.startsWith(it) }.let { if (it < 0) 9 else it } }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }?.hostAddress
        }.getOrNull()
    }

    fun refuse() = link.refuse()

    // ---------------------------------------------------------------- the remote in a browser

    /** Goes up each time a browser connects. */
    val webJoined: StateFlow<Int> get() = link.webJoined

    /** What a new QR code has to hold after the address. Remotes are turned on for it. */
    fun offerPage(): String {
        if (!_on.value) setOn(true)
        return link.offer()
    }
    fun pageClosed(offer: String) = link.offerShown(offer)

    private var homeSetup: Job? = null
    private val setupCodes = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.CONFLATED)
    /** The code for the Home button setup is being read from the TV's settings, so this goes on behind them. */
    private var staying = false
    private fun stay(on: Boolean) {
        if (staying == on) return
        staying = on
        com.nuvio.tv.launcher.HomeWatchService.stayUp(context, on)
        follow()
    }
    private fun fromWeb(from: LinkedRemote, text: String) {
        val m = runCatching { org.json.JSONObject(text) }.getOrNull() ?: return
        when (m.optString("t")) {
            "webBye" -> forget(from.remote.id)
            "webPlay" -> scope.launch { playSent(from, m) }
            "webSetupCode" -> m.optString("code").takeIf { it.length == 6 && it.all(Char::isDigit) }?.let { setupCodes.trySend(it) }
            "webSetupStop" -> scope.launch { homeSetup?.cancel() }
            // The TV asks on its own screen before anything changes.
            "webSetup" -> scope.launch {
                homeSetup?.cancel()
                homeSetup = launch {
                    com.nuvio.tv.link.home.OwnHomeSetup.run(context, m.optBoolean("undo"), setupCodes, { on -> scope.launch { stay(on) } }) { step ->
                        LinkLog.note("Home button setup: $step")
                        from.send(org.json.JSONObject().put("t", "webSetup").put("step", step).toString())
                    }
                    com.nuvio.tv.launcher.HomeButton.refresh(context)
                }
            }
        }
    }

    private var sending: Job? = null
    /**
     * Plays what somebody picked on the phone's own pages. The phone is told "on", "pick" (this TV shows its list of
     * sources), "choose" (its list of sources goes to the phone, as [PhonePick] says), "who" (nobody has been chosen on this TV yet) or "no". A kids profile's rules are asked when it opens.
     */
    private suspend fun playSent(from: LinkedRemote, m: org.json.JSONObject) {
        fun say(step: String) = from.send(org.json.JSONObject().put("t", "webPlay").put("step", step).toString())
        val sent = SentTitle.read(m) ?: return say("no")
        val host = activity.get()?.takeIf { visible } as? WatchHost ?: return say("no")
        if (!inside) return say("who")
        sending?.cancel()
        sending = scope.launch {
            val session = if (m.optBoolean("choose")) chooser(from, sent.video) else null
            val picks = runCatching { !com.nuvio.tv.core.player.StreamAutoPlayPolicy.isEffectivelyEnabled(playerSettings.get().playerSettings.first()) }.getOrDefault(false)
            say(if (session != null) "choose" else if (picks) "pick" else "on")
            val meta = withTimeoutOrNull(2_500) {
                runCatching { metas.get().getMetaFromAllAddons(sent.type, sent.id).first { it !is com.nuvio.tv.core.network.NetworkResult.Loading } }.getOrNull()
            }
            val intent = sent.intent((meta as? com.nuvio.tv.core.network.NetworkResult.Success)?.data)
            if (session != null) return@launch choose(host, session, intent)
            quiet()
            if (inside) host.openTitleFromWatch(intent)
        }
    }

    private fun chooser(from: LinkedRemote, video: String): PhonePick.Session {
        val id = from.remote.id
        // Looked up each time: it may have connected again since.
        return PhonePick.begin(id, video) { page -> link.remotes.firstOrNull { it.remote.id == id }?.send(page) }
    }

    /** Opens it with the sources for the remote to choose from. */
    private suspend fun choose(host: WatchHost, session: PhonePick.Session, intent: Intent) {
        if (!inside) return session.leave()
        if (PhonePick.now.value !== session) return
        quiet()
        host.openTitleFromWatch(intent.putExtra("manualSelection", true))
        delay(15_000)
        if (!session.opened) session.leave()
    }

    /** Set once the watch from [expect] has connected. */
    internal val expectedLinked = MutableStateFlow(false)
    /** The code for a watch the app was just put on. */
    internal fun expect(): String { expectedLinked.value = false; return link.expect() }

    fun onStart(host: Activity) {
        activity = WeakReference(host)
        visible = true
        scope.launch {
            _on.value = withContext(Dispatchers.IO) { store.on }
            linesChanged()
            follow()
        }
    }

    fun onStop(host: Activity) {
        if (activity.get() !== host) return
        visible = false
        follow()
    }

    fun setOn(value: Boolean) {
        _on.value = value
        store.on = value
        follow()
    }

    fun forget(id: String) { scope.launch(Dispatchers.IO) { link.remove(id) } }

    fun setInside(value: Boolean) {
        if (inside == value) return
        inside = value
        com.nuvio.tv.kids.KidsWatch.plays = ::forKids
        if (!value) targets.forget()
        scope.launch { sendAll() }
    }

    /** [gradient] is what the accent runs through, empty for a plain one. */
    fun setTheme(name: String, colors: NuvioColorScheme, gradient: List<Color>) {
        theme = Theme(
            colors.Secondary.hex(), colors.OnSecondary.hex(), name,
            colors.Background.hex(), colors.BackgroundElevated.hex(), colors.BackgroundCard.hex(), gradient.map { it.hex() }
        )
    }

    private fun follow() {
        val want = (visible || staying) && _on.value
        LinkLog.on = _on.value
        scope.launch(Dispatchers.IO) {
            synchronized(link) {
                if (want) link.start() else link.stop()
                _portTaken.value = link.status.value == WatchLink.Status.PORT_TAKEN
            }
        }
    }

    /** Called from the lines' own threads too. */
    private fun linesChanged() {
        scope.launch {
            val here = link.remotes.map { it.remote.id }.toSet()
            // Also those that just left: this is when they were last used.
            val touched = here + _known.value.filter { it.connected }.map { it.id }
            _known.value = withContext(Dispatchers.IO) {
                val all = store.all()
                all.filter { it.id in touched }.forEach { store.used(it.id) }
                all.map { Known(it.id, it.name, it.kind, it.id in here, store.lastUsed(it.id)) }
            }
            if (here.isEmpty()) {
                updates?.cancel()
                updates = null
            } else if (updates?.isActive != true) updates = scope.launch { keepTelling() }
        }
    }

    private suspend fun sendAll() {
        if (link.remotes.isEmpty()) return
        val now = state()
        link.tell(now)
        link.tell(picks())
        phones().forEach { it.send(can(it)) }
    }

    /** What is on, as soon as it changes. The watch moves the clock itself, so that alone isn't news. */
    private suspend fun keepTelling() {
        var last: State? = null
        var at = 0L
        var picksAt = 0L
        var lastPicks: Picks? = null
        var lastCan: Can? = null
        var lastField = Field(false)
        var turn = 0
        while (scope.isActive) {
            val now = state()
            val t = System.currentTimeMillis()
            if (isNews(last, now, t - at) || t - at > 30_000) {
                link.tell(now)
                last = now
                at = t
            }
            if (t - picksAt > 60_000) {
                picksAt = t
                val p = picks()
                if (p != lastPicks) link.tell(p)
                lastPicks = p
            }
            // Not told to watches: they have no use for these.
            if (phones().isNotEmpty() && turn++ % 2 == 0) {
                val able = able()
                if (able != lastCan) phones().forEach { it.send(can(it, able)) }
                lastCan = able
                val field = activity.get()?.takeIf { visible && inside }?.let(RemoteTyping::field) ?: Field(false)
                // What the phone typed itself isn't news to it.
                if (field != lastField && !(field.live && field.on == lastField.on && field.text == typed)) phones().forEach { it.send(field) }
                lastField = field
            }
            delay(700)
        }
    }

    private fun answer(from: LinkedRemote, m: Msg) {
        scope.launch {
            runCatching {
                when (m) {
                    is Open -> {
                        if (from.remote.kind == "web" || from.remote.kind == "phone") from.send(org.json.JSONObject().put("t", "webTv").put("play", true).put("choose", true).put("fire", com.nuvio.tv.launcher.HomeButton.kind(context) == com.nuvio.tv.launcher.TvKind.FIRE_TV).toString())
                        from.send(state())
                        from.send(picks())
                        PhonePick.of(from.remote.id)?.repeat()
                        if (showsPages(from)) {
                            from.send(can(from))
                            activity.get()?.takeIf { visible && inside }?.let(RemoteTyping::field)?.takeIf { it.on }?.let(from::send)
                        }
                    }
                    is Ping -> from.send(Pong)
                    is Key -> keys.withLock { key(m) }
                    is Volume -> volume(m)
                    is Play -> play(m.id)
                    is Channel -> action(if (m.step > 0) RemoteAction.NEXT_CHANNEL else RemoteAction.PREVIOUS_CHANNEL)
                    is Song -> if (m.step > 0) MusicPlayer.next() else MusicPlayer.previous()
                    is NextEpisode -> WatchPlayers.video?.onEvent(PlayerEvent.OnPlayNextEpisode)
                    is Track -> track(m)
                    is Stop -> stop()
                    is Find -> from.send(Found(m.q, if (inside) find(m.q.trim().take(80)) else emptyList()))
                    is Seek -> seek(m.ms)
                    is GoLive -> live.get().goLive()
                    is Browse -> browse(from, m)
                    is Do -> act(from, m)
                    is Type -> type(from, m)
                    is About -> about(from)
                    is WatchAs -> watchAs(from, m)
                    is GetGames -> games(from)
                    is GetGame -> gameInfo(from, m.id)
                    is GameDo -> gameDo(from, m)
                    is PanePick -> if (inside) com.nuvio.tv.livetv.multiview.MultiviewRemote.door?.focus(m.at, m.full)
                    is Art -> from.send(Picture(m.id, m.px, picture(m.id, m.px.coerceIn(48, 480))))
                    else -> Unit
                }
            }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                // No message text: it could hold an address.
                android.util.Log.w("WatchRemote", "${m::class.simpleName}: ${it.javaClass.simpleName}")
            }
        }
    }

    // ---------------------------------------------------------------- doing things

    private val router get() = (activity.get() as? RemoteInputOwner)?.remoteInputRouter
    private fun action(a: RemoteAction): Boolean = router?.perform(a) == true

    private suspend fun key(m: Key) {
        val host = activity.get()?.takeIf { visible } ?: return
        when (m.k) {
            "home" -> if (inside) com.nuvio.tv.launcher.HomeButton.goHome()
            "guide" -> if (inside && !action(RemoteAction.OPEN_GUIDE)) (host as? WatchHost)?.openLinkFromWatch("nuvio://livetv")
            else -> {
                val code = WatchKeys.codeOf(m.k) ?: return
                // The watch's buttons are what they say, whatever the real remote's were changed to.
                val plain = router?.suspendRemapping()
                val used = try { WatchKeys.press(host, code, m.hold) } finally { plain?.close() }
                if (!used && m.k == "pp" && !videoOrLive()) MusicPlayer.toggle()
            }
        }
    }

    private fun videoOrLive() = WatchPlayers.video != null || live.get().state.value.channelKey != null

    private fun stop() {
        when {
            videoOrLive() -> action(RemoteAction.STOP_PLAYBACK)
            else -> MusicPlayer.stop()
        }
    }

    private fun track(m: Track) {
        val video = WatchPlayers.video
        if (video != null) {
            if (m.kind == "quality") {
                val height = m.id.toIntOrNull()?.takeIf { h -> h == 0 || video.uiState.value.videoQualities.any { it.height == h } } ?: return
                video.onEvent(PlayerEvent.OnSelectVideoQuality(height))
                return
            }
            if (m.kind == "audio") {
                video.onEvent(PlayerEvent.OnSelectAudioTrack(m.id.toIntOrNull() ?: return))
                return
            }
            // The TV's own subtitle menu opens after a choice; picked on the watch, the picture stays clear.
            val menuOpen = video.uiState.value.showSubtitleOverlay
            val index = m.id.toIntOrNull()
            if (index == null) {
                val found = video.uiState.value.addonSubtitles.firstOrNull { subtitleId(it) == m.id } ?: return
                video.onEvent(PlayerEvent.OnSelectAddonSubtitle(found))
            } else if (index < 0) video.onEvent(PlayerEvent.OnDisableSubtitles)
            else video.onEvent(PlayerEvent.OnSelectSubtitleTrack(index))
            if (!menuOpen) video._uiState.update { it.copy(showSubtitleOverlay = false) }
            return
        }
        val c = live.get()
        val index = m.id.toIntOrNull() ?: return
        if (m.kind == "audio") c.audioTracks().getOrNull(index)?.let { c.selectTrack(C.TRACK_TYPE_AUDIO, it) }
        else c.pickSubtitle(c.subtitleTracks().getOrNull(index))
    }

    private fun volume(m: Volume) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (audio.isVolumeFixed) return
        val how = when {
            m.mute -> AudioManager.ADJUST_TOGGLE_MUTE
            m.step > 0 -> AudioManager.ADJUST_RAISE
            m.step < 0 -> AudioManager.ADJUST_LOWER
            else -> return
        }
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, how, AudioManager.FLAG_SHOW_UI)
    }

    private val targets = RemoteTargets()
    private fun idOf(what: String): String = targets.idOf(what)

    /** Not a number, so it can't be mistaken for one of the video's own; the link itself stays on the TV. */
    private fun subtitleId(subtitle: com.nuvio.tv.domain.model.Subtitle): String = "s" + idOf("subtitle" + subtitle.id + subtitle.url)

    private fun artOf(url: String?): String = targets.artOf(url)

    private suspend fun play(id: String) {
        if (!inside) return
        val host = activity.get() as? WatchHost ?: return
        when (val t = targets[id]) {
            is Target.Live -> host.openLinkFromWatch("nuvio://livetv/channel/" + Uri.encode(t.key))
            is Target.Title -> host.openTitleFromWatch(Intent(t.intent))
            is Target.Game -> {
                val channel = pages.channelOf(t.id, openChannels())
                if (channel != null) host.openLinkFromWatch("nuvio://livetv/channel/" + Uri.encode(channel.key))
                else if (pages.onAddon(t.id)) host.openLinkFromWatch("nuvio://livetv/game/" + Uri.encode(t.id))
            }
            is Target.Tube -> watch(host, t)
            is Target.Track -> {
                quiet()
                MusicPlayer.init(context)
                MusicPlayer.playQueue(t.list, t.at)
            }
            is Target.Queued -> MusicPlayer.state.value.queue.let { q ->
                val at = if (q.getOrNull(t.at)?.videoId == t.song.videoId) t.at else q.indexOfFirst { it.videoId == t.song.videoId }
                if (at >= 0) MusicPlayer.jumpTo(at)
            }
            is Target.Clip -> {
                val clip = pages.playable(t.channel)
                    ?: return phones().forEach { it.send(Notice(context.withAppLocale().getString(com.nuvio.tv.R.string.remote_video_not_played))) }
                live.get().play(clip)
                host.openLinkFromWatch("nuvio://livetv/playing")
            }
            is Target.Songs, is Target.Album, is Target.Actor, null -> Unit
        }
    }

    /** Plays a list from anywhere in it, mixed. */
    private suspend fun shuffled(songs: List<com.music.bitchord.data.model.Song>) {
        if (songs.isEmpty()) return
        quiet()
        MusicPlayer.init(context)
        MusicPlayer.setShuffle(true)
        MusicPlayer.playQueue(songs, songs.indices.random())
    }

    // ---------------------------------------------------------------- a watch's games

    private val watchGames by lazy { GamesForWatch(sports.get()) }
    private fun sportsHere() = inside && !com.nuvio.tv.kids.KidsProfiles.on
    private var viewing: Job? = null
    /** Scores stay fresh for as long as somebody keeps asking. */
    private fun lookAtGames() {
        val repo = sports.get()
        repo.start()
        val had = viewing?.isActive == true
        viewing?.cancel()
        if (!had) repo.setViewing(true)
        viewing = scope.launch { delay(45_000); repo.setViewing(false); viewing = null }
    }

    private suspend fun games(from: LinkedRemote) {
        if (!sportsHere()) return from.send(Sports())
        lookAtGames()
        val repo = sports.get()
        if (repo.events.value.isEmpty()) {
            from.send(Sports(part = true))
            withTimeoutOrNull(20_000) { repo.events.first { it.isNotEmpty() } }
        }
        val open = openChannels()
        from.send(Sports(withContext(Dispatchers.Default) { watchGames.list({ channelName(it, open) }) }))
    }
    private fun channelName(ev: com.nuvio.tv.livetv.sports.SportsEvent, open: List<LiveChannel>): String =
        if (ev.state == com.nuvio.tv.livetv.sports.GameState.POST) "" else pages.channelOf(ev.id, open)?.name
            ?: sports.get().matches.value[ev.id].orEmpty().firstOrNull { it.channel.sourceId == com.nuvio.tv.livetv.sports.SportsAddonSource.SOURCE_ID }?.channel?.name.orEmpty()

    private suspend fun gameInfo(from: LinkedRemote, id: String) {
        val ev = if (sportsHere()) sports.get().eventById(id) else null
        from.send(GameInfo(id, loading = ev != null))
        if (ev != null) from.send(withContext(Dispatchers.Default) { watchGames.info(ev) })
    }

    private suspend fun gameDo(from: LinkedRemote, m: GameDo) {
        if (!sportsHere()) return
        val repo = sports.get()
        repo.start()
        fun none(text: Int) = from.send(Notice(context.withAppLocale().getString(text)))
        val ev = repo.eventById(m.id) ?: withTimeoutOrNull(20_000) { repo.events.first { l -> l.any { it.id == m.id } }.first { it.id == m.id } } ?: return none(com.nuvio.tv.R.string.watch_no_channel)
        if (m.act !in setOf("watch", "multi", "clips")) return watchGames.change(ev, m.act)
        val host = activity.get() as? WatchHost ?: return
        if (m.act == "clips") {
            repo.openGame(ev)
            fun clips() = repo.settings.value.let { s ->
                com.nuvio.tv.livetv.sports.SportsVideos.merge(repo.vodMatches.value[ev.id].orEmpty(), repo.videoMatches.value[ev.id].orEmpty(), s.showHighlights, s.showCondensed)
            }
            // The highlights when there are any, else whatever was found of the game.
            fun best() = clips().let { l -> l.firstOrNull { it.how.contains("highlight", true) || it.channel.name.contains("highlight", true) } }
            withTimeoutOrNull(20_000) { while (best() == null && (ev.id !in repo.vodMatches.value || ev.id !in repo.videoMatches.value)) delay(400) }
            val clip = (best() ?: clips().firstOrNull())?.let { pages.playable(it.channel) } ?: return none(com.nuvio.tv.R.string.watch_no_highlights)
            live.get().play(clip)
            return host.openLinkFromWatch("nuvio://livetv/playing")
        }
        suspend fun find() = pages.channelOf(ev.id, openChannels())
        val channel = find() ?: if (pages.onAddon(ev.id)) null else withTimeoutOrNull(15_000) { repo.findChannelsNow(ev); repo.matches.first { it[ev.id].orEmpty().isNotEmpty() }; find() }
        if (channel == null && !pages.onAddon(ev.id)) return none(com.nuvio.tv.R.string.watch_no_channel)
        val multi = com.nuvio.tv.livetv.multiview.MultiviewRemote
        if (m.act == "watch") {
            if (channel == null) return host.openLinkFromWatch("nuvio://livetv/game/" + Uri.encode(ev.id))
            com.nuvio.tv.livetv.sports.SportsLaunch.pickGame(ev.id, channel.key)
            return host.openLinkFromWatch("nuvio://livetv/channel/" + Uri.encode(channel.key))
        }
        val key = channel?.key ?: repo.matches.value[ev.id].orEmpty().first().channel.key
        multi.door?.let { door -> if (!door.add(key, ev.id)) none(com.nuvio.tv.R.string.watch_multi_full); return }
        val playing = live.get().state.value.channelKey
        if (playing != null && playing != key) com.nuvio.tv.livetv.multiview.MultiviewQueue.preparePrimary(profiles.get().activeProfileId.value, playing)
        com.nuvio.tv.livetv.multiview.MultiviewQueue.add(key)
        host.openLinkFromWatch("nuvio://livetv/multiview")
    }

    /** The game a channel is showing, when Sports knows. */
    private fun gameOn(key: String, name: String, event: String? = null): Game? {
        if (!sportsHere()) return null
        val ev = event?.let { sports.get().eventById(it) } ?: com.nuvio.tv.livetv.sports.SportsLive.cardByChannel.value[key] ?: return null
        return if (ev.sides.size == 2 && ev.state == com.nuvio.tv.livetv.sports.GameState.LIVE) watchGames.game(ev, name) else null
    }
    private fun panes(): List<Pane> = if (!inside) emptyList() else
        com.nuvio.tv.livetv.multiview.MultiviewRemote.shown.value.map { Pane(it.name, gameOn(it.channelKey, it.name, it.eventId), it.on) }

    // ---------------------------------------------------------------- the phone's pages

    private fun phones() = link.remotes.filter { showsPages(it) }
    /** A watch has no use for sections, typing and profiles. */
    private fun showsPages(r: LinkedRemote) = r.remote.kind == PHONE || r.remote.kind == WatchLink.WEB

    private var videoError: Job? = null
    /** Looks the video up and opens it. Its lookup can fail long after the press, so the phone hears about that too. */
    private fun watch(host: WatchHost, t: Target.Tube) {
        val vm = host.oneTubeForRemote()
        vm.clearError()
        videoError?.cancel()
        videoError = scope.launch { vm.error.first { it != null }?.let { why -> phones().forEach { it.send(Notice(why)) } } }
        vm.activate(t.item, t.from) {
            videoError?.cancel()
            host.playFromRemote(it)
        }
    }

    /** Music and video don't play over each other. */
    private suspend fun quiet() {
        if (!videoOrLive()) return
        action(RemoteAction.STOP_PLAYBACK)
        withTimeoutOrNull(1_500) { while (videoOrLive()) delay(50) }
    }

    private suspend fun browse(from: LinkedRemote, m: Browse) {
        if (!inside) return
        (targets[m.id] as? Target.Title)?.let { return episodes(from, m, it) }
        pages.page(
            targets, m.id, m.tab.take(80), open = { openChannels() }, tube = { (activity.get() as? WatchHost)?.oneTubeForRemote() }, tell = { from.send(it) }
        )
    }

    /** The seasons and episodes of a show. */
    private suspend fun episodes(from: LinkedRemote, m: Browse, show: Target.Title) {
        val id = show.intent.getStringExtra("contentId") ?: return
        val type = show.intent.getStringExtra("contentType") ?: return
        val meta = metas.get().getCachedMeta(type, id) ?: run {
            from.send(Page(m.id, m.tab, loading = true))
            val found = withTimeoutOrNull(15_000) {
                runCatching { metas.get().getMetaFromAllAddons(type, id).first { it !is com.nuvio.tv.core.network.NetworkResult.Loading } }.getOrNull()
            }
            (found as? com.nuvio.tv.core.network.NetworkResult.Success)?.data
        }
        from.send(if (meta == null) Page(m.id) else pages.episodes(targets, m.id, show, meta, m.tab.toIntOrNull()))
    }

    private fun seek(ms: Long) {
        val video = WatchPlayers.video
        if (video != null) video.onEvent(PlayerEvent.OnSeekTo(ms.coerceIn(0L, video.currentPlaybackDurationMs().coerceAtLeast(0L))))
        else if (!videoOrLive()) MusicPlayer.seekTo(ms.coerceIn(0L, MusicPlayer.state.value.durationMs.coerceAtLeast(0L)))
    }

    private suspend fun about(from: LinkedRemote) {
        val video = WatchPlayers.video ?: return
        if (inside && video.oneTubeVideoId() == null) from.send(pages.details(targets, video()?.id ?: return, video))
    }

    private suspend fun act(from: LinkedRemote, m: Do) {
        if (!inside) return
        if (m.id.isEmpty()) return actOnPlaying(from, m.act)
        if (PhonePick.of(from.remote.id)?.let { session -> session.answer(m).also { if (it && m.act == "stop" && !session.opened) session.leave() } } == true) return
        if (m.act == "play") return play(m.id)
        val host = activity.get() as? WatchHost ?: return
        when (val t = targets[m.id]) {
            is Target.Title -> when (m.act) {
                "choose" -> t.intent.getStringExtra("videoId")?.let { video ->
                    sending?.cancel()
                    sending = scope.launch { choose(host, chooser(from, video), Intent(t.intent)) }
                }
                "start" -> host.openTitleFromWatch(Intent(t.intent).putExtra("startFromBeginning", true))
                "open" -> host.openTitleFromWatch(Intent(t.intent).apply { removeExtra("videoId") })
                else -> pages.rate(t.rated, m.act)
            }
            is Target.Game -> pages.change(t.id, m.act) { openChannels() }?.let { from.send(Notice(it)) }
            is Target.Tube -> pages.change(t.item, m.act, host.oneTubeForRemote())?.let { from.send(Notice(it)) }
            is Target.Songs -> if (m.act == "shuffle") shuffled(t.songs)
            is Target.Album -> if (m.act == "shuffle") shuffled(pages.songsOf(t))
            is Target.Track -> onSong(t.list[t.at], m.act)
            is Target.Queued -> when (m.act) {
                "remove" -> MusicPlayer.removeUpcoming(t.song.videoId)
                "up", "down" -> MusicPlayer.moveUpcoming(t.song.videoId, if (m.act == "up") -1 else 1)
                else -> onSong(t.song, m.act)
            }
            else -> Unit
        }
    }

    private fun onSong(song: com.music.bitchord.data.model.Song, act: String) {
        val library = com.nuvio.tv.music.MusicLibrary
        if (act.startsWith("to:")) {
            (targets[act.removePrefix("to:")] as? Target.Songs)?.own?.takeIf { it.isNotEmpty() }?.let { library.addToPlaylist(it, song) }
            return
        }
        when (act) {
            "queue" -> MusicPlayer.enqueue(song)
            "next" -> { MusicPlayer.enqueue(song); MusicPlayer.playUpcomingNext(song.videoId) }
            "radio" -> MusicPlayer.startRadio(song)
            "like", "unlike" -> if (library.isLiked(song.videoId) == (act == "unlike")) library.toggleLike(song)
        }
    }

    /** The TV says how it went, "Sign in first" included; the phone is told, and what is true now. */
    private fun onTube(from: LinkedRemote, page: TubeOnScreen, act: String) {
        when (act) {
            "previous" -> return page.previous()
            "following" -> return page.next()
            "skip" -> { com.nuvio.tv.youtube.SponsorBlockUi.accept(); return }
        }
        val vm = page.about
        val info = vm.state.value.info ?: return
        vm.clearMessage()
        scope.launch {
            val why = withTimeoutOrNull(12_000) { vm.state.first { it.message != null }.message }
            why?.let { from.send(Notice(it)) }
            from.send(state())
        }
        when (act) {
            "like", "unlike" -> if (info.liked == (act == "unlike")) vm.toggleLike()
            "dislike", "undislike" -> if (info.disliked == (act == "undislike")) vm.toggleDislike()
            "subscribe", "unsubscribe" -> if (info.subscribed == (act == "unsubscribe")) vm.toggleSubscribe()
            "later", "unlater" -> RemotePages.laterRow(vm.state.value.playlists)?.takeIf { it.contains == (act == "unlater") }?.let(vm::togglePlaylist)
        }
    }

    private suspend fun actOnPlaying(from: LinkedRemote, act: String) {
        val video = WatchPlayers.video
        if (video == null) {
            when (act) {
                "shuffle" -> MusicPlayer.setShuffle(!MusicPlayer.state.value.shuffle)
                "repeat" -> MusicPlayer.cycleRepeat()
                "clear" -> MusicPlayer.clearUpcoming()
                "video" -> if (hasVideo()) (activity.get() as? WatchHost)?.openMusicVideoFromRemote()
                else -> if (act.startsWith("line:")) act.removePrefix("line:").toLongOrNull()?.let(MusicPlayer::seekToSongPlace)
                else MusicPlayer.state.value.song?.let { onSong(it, act) }
            }
            return
        }
        if (video.oneTubeVideoId() != null) {
            if (act.startsWith("speed:")) act.removePrefix("speed:").toFloatOrNull()?.let { video.onEvent(PlayerEvent.OnSetPlaybackSpeed(it.coerceIn(.25f, 2f))) }
            else WatchPlayers.tube?.let { onTube(from, it, act) }
            return
        }
        val id = video.contentId ?: return
        val type = video.contentType ?: return
        if (act == "save" || act == "unsave") {
            if (isSaved(id, type) == (act == "unsave")) {
                val s = video.uiState.value
                val ids = com.nuvio.tv.data.repository.parseContentIds(id)
                library.get().toggleDefault(com.nuvio.tv.domain.model.LibraryEntryInput(
                    itemId = id, itemType = type, title = s.contentName?.takeIf { it.isNotBlank() } ?: s.title,
                    year = s.releaseYear?.take(4)?.toIntOrNull(), traktId = ids.trakt, simklId = ids.simkl, imdbId = ids.imdb, tmdbId = ids.tmdb,
                    background = s.backdrop, logo = s.logo, description = s.description, releaseInfo = s.releaseYear
                ))
            }
            saved = null
        } else pages.rate(ratedAs(id, type), act)
    }

    private fun ratedAs(id: String, type: String): String =
        if (!id.startsWith("tt")) "" else (if (type.equals("movie", true)) "movie:" else "series:") + id.substringBefore(':')

    private class Kept(val id: String, val saved: Boolean, val rating: com.nuvio.tv.core.curio.contract.CurioRating?, val at: Long)
    private var saved: Kept? = null
    private suspend fun isSaved(id: String, type: String) = withTimeoutOrNull(1_000) { library.get().isInLibrary(id, type).first() } == true
    private suspend fun kept(id: String, type: String): Kept {
        saved?.takeIf { it.id == id && System.currentTimeMillis() - it.at < 10_000 }?.let { return it }
        val rated = ratedAs(id, type).takeIf { it.isNotEmpty() }?.let { k -> withTimeoutOrNull(500) { curio.get().ratingOf(k).first() } }
        return Kept(id, isSaved(id, type), rated, System.currentTimeMillis()).also { saved = it }
    }

    // ---------------------------------------------------------------- typing and who is watching

    /** One each: whatever is sealed with it counts once. */
    private val once = java.util.concurrent.ConcurrentHashMap<String, String>()
    private var typed: String? = null

    private suspend fun able(): Can {
        val all = profiles.get().profiles.value
        val pins = locks.get().pinEnabled.first()
        val faces = if (all.any { it.avatarUrl.isNullOrBlank() && it.avatarId != null })
            withTimeoutOrNull(2_000) { runCatching { avatars.get().getAvatarCatalog() }.getOrNull() }.orEmpty() else emptyList()
        return Can(
            if (inside) pages.sections() else emptyList(),
            all.map { p ->
                val face = p.avatarUrl?.takeIf { it.isNotBlank() } ?: p.avatarId?.let { avatars.get().getAvatarImageUrl(it, faces) }
                Person("${p.id}", p.name, p.avatarColorHex, artOf(face), pins[p.id] == true)
            },
            if (inside) "${profiles.get().activeProfileId.value}" else ""
        )
    }
    private suspend fun can(to: LinkedRemote, able: Can? = null): Can =
        (able ?: able()).copy(once = Keys.nonce().also { once[to.remote.id] = it })

    /** What was sealed for the last one-time value, which is used up either way. */
    private suspend fun open(from: LinkedRemote, sealed: String): String? {
        val key = once.remove(from.remote.id)
        val words = key?.let { Keys.open(from.remote.key, it, sealed) }
        from.send(can(from))
        return words
    }

    private suspend fun type(from: LinkedRemote, m: Type) {
        val sealed = m.sealed.isNotEmpty()
        val words = if (sealed) open(from, m.sealed) ?: return else m.text
        val host = activity.get()?.takeIf { visible && inside } ?: return
        if (RemoteTyping.type(host, words, sealed, m.done) && !sealed) typed = words
    }

    private suspend fun watchAs(from: LinkedRemote, m: WatchAs) {
        val id = m.id.toIntOrNull()?.takeIf { wanted -> profiles.get().profiles.value.any { it.id == wanted } } ?: return
        if (inside && id == profiles.get().activeProfileId.value) return from.send(Pinned(true))
        // Leaving a kids profile takes the parent's PIN, on the TV.
        if (com.nuvio.tv.kids.KidsProfiles.on) return from.send(Notice(context.withAppLocale().getString(com.nuvio.tv.R.string.kids_remote_locked)))
        val host = activity.get() as? WatchHost ?: return
        // Asked again, in case the PIN was set on another device since.
        val now = withTimeoutOrNull(5_000) { profileSync.get().pullProfileLockStates().getOrNull() }
        if (now?.get(id) == true || locks.get().pinEnabled.first()[id] == true) {
            val pin = m.pin.takeIf { it.isNotEmpty() }?.let { open(from, it) } ?: return from.send(Pinned(false))
            val answer = profileSync.get().verifyProfilePin(id, pin).getOrNull()
                ?: return from.send(Notice(context.withAppLocale().getString(com.nuvio.tv.R.string.remote_pin_not_checked)))
            if (!answer.unlocked) return from.send(Pinned(false, answer.retryAfterSeconds))
        }
        quiet()
        MusicPlayer.pause()
        from.send(Pinned(true))
        host.watchAsFromRemote(id)
    }

    // ---------------------------------------------------------------- what is on

    private fun tvName(): String =
        runCatching { Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: Build.MODEL

    private suspend fun state(): State = State(tvName(), if (inside) playing() else null, sound(), theme, panes())

    private fun sound(): Sound {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // Sound that goes to a receiver untouched can only be turned up there.
        if (audio.isVolumeFixed) return Sound("none")
        return Sound(
            "tv", audio.getStreamVolume(AudioManager.STREAM_MUSIC), audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
            audio.isStreamMute(AudioManager.STREAM_MUSIC)
        )
    }

    private suspend fun playing(): Playing? = video() ?: pane() ?: channel() ?: song()

    /** What plays right now, for the time limit of a kids profile. Main thread. */
    private fun forKids(): String? {
        if (!inside) return null
        WatchPlayers.video?.uiState?.value?.let { s -> return (s.contentName?.takeIf { it.isNotBlank() } ?: s.title).takeIf { s.isPlaying && !s.isBuffering } }
        com.nuvio.tv.livetv.multiview.MultiviewRemote.shown.value.let { all -> (all.firstOrNull { it.on } ?: all.firstOrNull())?.let { return it.name } }
        com.nuvio.tv.smallwindow.SmallWindow.playing?.let { return it }
        val c = live.get()
        val s = c.state.value
        return if (s.channelKey == null || s.userPaused || s.isBuffering || s.error != null) null else s.catchupTitle ?: c.playingChannel?.name
    }

    /** Multiview: the one with the sound. */
    private fun pane(): Playing? = com.nuvio.tv.livetv.multiview.MultiviewRemote.shown.value.firstOrNull { it.on }?.let {
        Playing(targets.put("live${it.channelKey}", Target.Live(it.channelKey)), "live", it.name, channel = it.name, game = gameOn(it.channelKey, it.name, it.eventId))
    }

    private suspend fun video(): Playing? {
        val c = WatchPlayers.video ?: return null
        val s = c.uiState.value
        val tubeId = c.oneTubeVideoId()
        val tube = tubeId != null
        val page = WatchPlayers.tube?.takeIf { it.about.state.value.info?.videoId == tubeId }
        val about = page?.about?.state?.value
        val later = if (page == null) null else laterOf(page)
        val season = s.currentSeason
        val episode = s.currentEpisode
        val show = !tube && season != null && episode != null
        val name = s.contentName?.takeIf { it.isNotBlank() } ?: s.title
        val type = c.contentType?.takeIf { it.equals("movie", true) || it.equals("series", true) }
        val kept = c.contentId?.takeIf { !tube && type != null }?.let { kept(it, type.orEmpty()) }
        return Playing(
            id = if (tubeId != null) idOf("onetube$tubeId") else idOf("video$name$season$episode"),
            kind = if (tube) "video" else if (show) "show" else "movie",
            title = if (tube) s.title else name,
            sub = if (show) listOfNotNull("S$season E$episode", s.title.takeIf { it.isNotBlank() && it != name }).joinToString(" · ")
            else about?.info?.author ?: s.releaseYear.orEmpty(),
            art = artOf(s.backdrop),
            logo = artOf(s.logo),
            pos = (c.currentPlaybackPositionMs() ?: 0L).coerceAtLeast(0L),
            length = c.currentPlaybackDurationMs().coerceAtLeast(0L),
            speed = s.playbackSpeed,
            paused = !s.isPlaying && !s.isBuffering,
            loading = s.isBuffering,
            seek = !s.isLive && c.currentPlaybackDurationMs() > 0,
            saved = kept?.saved == true || later?.contains == true,
            acts = if (tube) tubeActs(about?.info, later) else if (kept == null) emptyList() else listOf(if (kept.saved) "unsave" else "save") + when {
                ratedAs(kept.id, type.orEmpty()).isEmpty() -> emptyList()
                else -> listOf(
                    if (kept.rating == com.nuvio.tv.core.curio.contract.CurioRating.Loved) "unlove" else "love",
                    if (kept.rating == com.nuvio.tv.core.curio.contract.CurioRating.Liked) "unlike" else "like",
                    if (kept.rating == com.nuvio.tv.core.curio.contract.CurioRating.NotForMe) "undislike" else "dislike"
                )
            },
            next = s.nextEpisode?.let { "S${it.season} E${it.episode} · ${it.title}" }.orEmpty(),
            audio = s.audioTracks.map { Choice("${it.index}", it.name, it.index == s.selectedAudioTrackIndex) },
            subtitles = watchSubtitles(
                s.subtitleTracks, s.selectedSubtitleTrackIndex, s.addonSubtitles, s.selectedAddonSubtitle,
                listOfNotNull(s.subtitleStyle.preferredLanguage, s.subtitleStyle.secondaryPreferredLanguage),
                context.getString(com.nuvio.tv.R.string.subtitle_none), ::subtitleId
            ),
            quality = if (!tube || s.videoQualities.isEmpty()) emptyList() else
                listOf(Choice("0", "Auto", s.selectedVideoQualityHeight == 0)) + s.videoQualities.map { Choice("${it.height}", it.label, it.height == s.selectedVideoQualityHeight) }
        )
    }

    private fun tubeActs(info: com.nuvio.tv.youtube.YtVideoInfo?, later: com.nuvio.tv.youtube.YtPlaylistRow?): List<String> = listOfNotNull(
        "skip".takeIf { com.nuvio.tv.youtube.SponsorBlockUi.isShowing }, "previous".takeIf { info?.isLive == false }, "following".takeIf { info?.isLive == false },
        info?.let { if (it.liked) "unlike" else "like" }, info?.let { if (it.disliked) "undislike" else "dislike" },
        info?.takeIf { it.channelId != null }?.let { if (it.subscribed) "unsubscribe" else "subscribe" },
        later?.let { if (it.contains) "unlater" else "later" }, "speed".takeIf { info?.isLive == false }
    )

    private var playlistsAskedFor: String? = null
    /** Whether it is in Watch later. The TV only looks that up when somebody wants to know, so once for a phone too. */
    private fun laterOf(page: TubeOnScreen): com.nuvio.tv.youtube.YtPlaylistRow? {
        val s = page.about.state.value
        val id = s.info?.videoId ?: return null
        if (s.playlists == null && !s.loading && playlistsAskedFor != id && phones().isNotEmpty()) {
            playlistsAskedFor = id
            page.about.loadPlaylists()
        }
        return RemotePages.laterRow(s.playlists)
    }

    private suspend fun channel(): Playing? {
        val c = live.get()
        val s = c.state.value
        val key = s.channelKey ?: return null
        val ch = c.playingChannel?.takeIf { it.key == key } ?: return null
        val now = System.currentTimeMillis()
        val show = if (s.catchupTitle != null) null else nowOn(key, now)
        val subtitles = c.subtitleTracks()
        return Playing(
            id = targetOf(ch),
            kind = "live",
            title = s.catchupTitle ?: show?.title ?: ch.name,
            sub = show?.episode.orEmpty(),
            channel = ch.name,
            art = artOf(show?.icon),
            logo = artOf(ch.logo),
            pos = show?.let { now - it.startMs } ?: 0L,
            length = show?.let { it.stopMs - it.startMs } ?: 0L,
            paused = s.userPaused,
            loading = s.isBuffering && !s.userPaused,
            behind = c.shiftIsBehind(),
            game = if (s.catchupTitle != null) null else gameOn(key, ch.name),
            audio = c.audioTracks().mapIndexed { i, t -> Choice("$i", t.label, t.selected) },
            subtitles = if (subtitles.isEmpty()) emptyList() else
                listOf(Choice("-1", context.getString(com.nuvio.tv.R.string.subtitle_none), subtitles.none { it.selected })) +
                    subtitles.mapIndexed { i, t -> Choice("$i", t.label, t.selected) }
        )
    }

    private fun hasVideo() = MusicPlayer.state.value.let { it.videoAvailable && it.videoSong != null && it.song?.localUri == null }

    private fun song(): Playing? {
        val s = MusicPlayer.state.value
        val song = s.song ?: return null
        val at = MusicPlayer.livePositionMs()
        return Playing(
            id = idOf("song${song.videoId}"), kind = "music", title = song.title, sub = song.artist,
            art = artOf(song.thumbnailUrl), pos = at, length = s.durationMs,
            paused = !s.isPlaying && !s.isBuffering, loading = s.isBuffering,
            seek = s.durationMs > 0, shuffle = s.shuffle, repeat = s.repeatMode.ordinal, saved = com.nuvio.tv.music.MusicLibrary.isLiked(song.videoId),
            acts = listOfNotNull(if (com.nuvio.tv.music.MusicLibrary.isLiked(song.videoId)) "unlike" else "like", "radio", "video".takeIf { hasVideo() }),
            // In steps, or every small stretch between the two would be news.
            shift = (MusicPlayer.songPlaceMs(at) - at) / 200 * 200
        )
    }

    private var shown: kotlin.Pair<String, EpgProgram?>? = null
    private var shownAt = 0L

    /** The guide is asked once a minute, or when the show ends. */
    private suspend fun nowOn(key: String, now: Long): EpgProgram? {
        val kept = shown
        if (kept != null && kept.first == key && now - shownAt < 60_000 && (kept.second?.stopMs ?: Long.MAX_VALUE) > now) return kept.second
        val found = listings.get().nowNextForChannels(listOf(key))[key]?.firstOrNull { it.startMs <= now && it.stopMs > now }
        shown = key to found
        shownAt = now
        return found
    }

    // ---------------------------------------------------------------- what to offer

    private fun targetOf(ch: LiveChannel): String = targets.put("live${ch.key}", Target.Live(ch.key))

    /** Channels this profile may open right now: nothing hidden, locked or for adults. */
    private suspend fun openChannels(): List<LiveChannel> {
        val user = livePrefs.get().userState.first()
        val settings = livePrefs.get().currentSettings()
        val all = channels.get().displayChannels.value
        return withContext(Dispatchers.Default) {
            all.filter {
                it.sourceId !in user.hiddenPlaylists && it.key !in user.hiddenChannels && it.groupId !in user.hiddenGroups &&
                    !ParentalControls.isLocked(it.groupId, it.group, settings, user.lockedGroups) &&
                    !ParentalControls.isAdult(it.group) && !ParentalControls.isAdult(it.name)
            }
        }
    }

    private suspend fun picks(): Picks {
        if (!inside) return Picks()
        val resume = pages.resuming().take(8).map(::itemOf)
        val open = openChannels().associateBy { it.key }
        val user = livePrefs.get().userState.first()
        return Picks(resume, itemsOf((user.favorites + user.recent).distinct().mapNotNull(open::get).take(12)))
    }

    private suspend fun itemsOf(list: List<LiveChannel>): List<Item> {
        val now = System.currentTimeMillis()
        val on = listings.get().nowNextForChannels(list.map { it.key })
        return list.map { ch ->
            Item(
                targetOf(ch), "live", ch.name,
                on[ch.key]?.firstOrNull { it.startMs <= now && it.stopMs > now }?.title.orEmpty(), artOf(ch.logo)
            )
        }
    }

    private fun itemOf(p: WatchProgress): Item {
        val show = p.season != null && p.episode != null
        return Item(
            targets.put("resume${p.contentId}${p.videoId}", Target.Title(pages.intentOf(p))), if (show) "show" else "movie", p.name,
            if (show) listOfNotNull("S${p.season} E${p.episode}", p.episodeTitle?.takeIf { it.isNotBlank() }).joinToString(" · ") else "",
            artOf(p.backdrop ?: p.poster)
        )
    }

    /** Channels by name, what is on now, and titles from Continue Watching and the Library. */
    private suspend fun find(q: String): List<Item> {
        if (q.length < 2) return emptyList()
        val open = openChannels()
        val now = System.currentTimeMillis()
        val named = open.filter { it.name.contains(q, true) }.sortedBy { !it.name.startsWith(q, true) }.take(5)
        val onNow = listings.get().searchListings(q, open.map { it.key }, now, now + 1).keys
        val showing = open.filter { it.key in onNow && it !in named }.take(4)
        val resume = pages.resuming().filter { it.name.contains(q, true) }.take(4)
        val saved = withTimeoutOrNull(3_000) { library.get().libraryItems.first() }.orEmpty()
            .filter { e -> e.name.contains(q, true) && resume.none { it.contentId == e.id } }.distinctBy { it.id }.take(5)
        return (resume.map(::itemOf) + saved.map { e ->
            Item(
                targets.put("saved${e.id}", Target.Title(Intent().putExtra("contentId", e.id).putExtra("contentType", e.type))),
                 if (e.type.equals("series", true)) "show" else "movie", e.name, e.releaseInfo.orEmpty(), artOf(e.background ?: e.poster))
        } + itemsOf(named + showing)).take(12)
    }

    private suspend fun picture(id: String, px: Int): String {
        val crest = id.startsWith("crest:")
        val url = (if (crest) watchGames.crest(id) else targets.picture(id)) ?: return ""
        return withContext(Dispatchers.IO) {
            val result = SingletonImageLoader.get(context)
                .execute(ImageRequest.Builder(context).data(url).size(px).allowHardware(false).build()) as? SuccessResult
                ?: return@withContext ""
            val full = result.image.toBitmap()
            if (crest) return@withContext crestPng(full, px.coerceAtMost(160)).takeIf { it.size <= MAX_PICTURE }?.let { LinkBytes.base64(it) }.orEmpty()
            val scale = px.toFloat() / maxOf(full.width, full.height)
            val small = if (scale >= 1f) full else Bitmap.createScaledBitmap(
                full, (full.width * scale).toInt().coerceAtLeast(1), (full.height * scale).toInt().coerceAtLeast(1), true
            )
            for (quality in listOf(82, 65, 45, 25)) {
                val out = ByteArrayOutputStream()
                small.compress(Bitmap.CompressFormat.JPEG, quality, out)
                if (out.size() <= MAX_PICTURE) return@withContext LinkBytes.base64(out.toByteArray())
            }
            ""
        }
    }

    private fun Color.hex(): String = String.format(java.util.Locale.ROOT, "#%06x", toArgb() and 0xffffff)

    internal companion object {
        private const val MAX_PICTURE = 60 * 1024
        private const val PHONE = "phone"

        /** Whether the watch would show something wrong if it kept [last] for [passed] ms more. */
        fun isNews(last: State?, now: State, passed: Long): Boolean {
            val a = last?.play
            val b = now.play
            if (last == null || last.copy(play = null) != now.copy(play = null) || (a == null) != (b == null)) return true
            if (a == null || b == null) return false
            if (a.copy(pos = 0) != b.copy(pos = 0)) return true
            val expected = a.pos + if (a.paused || a.loading) 0L else (passed * a.speed).toLong()
            return abs(expected - b.pos) > 2_500
        }
    }
}

/**
 * Every subtitle the TV's own menu has: the video's own first, then the ones the add-ons found, in the
 * viewer's languages first. Several from one add-on in one language are numbered.
 */
internal fun watchSubtitles(
    own: List<com.nuvio.tv.ui.screens.player.TrackInfo>,
    ownSelected: Int,
    found: List<com.nuvio.tv.domain.model.Subtitle>,
    foundSelected: com.nuvio.tv.domain.model.Subtitle?,
    languages: List<String>,
    off: String,
    idOf: (com.nuvio.tv.domain.model.Subtitle) -> String
): List<Choice> {
    if (own.isEmpty() && found.isEmpty()) return emptyList()
    val key = { code: String -> com.nuvio.tv.ui.screens.player.PlayerSubtitleUtils.normalizeLanguageCode(code) }
    val wanted = languages.map(key)
    val on = foundSelected?.let(idOf)
    val sorted = found.distinctBy(idOf).sortedWith(
        compareBy({ s -> wanted.indexOf(key(s.lang)).let { if (it < 0) Int.MAX_VALUE else it } }, { it.getDisplayLanguage() })
    )
    val named = sorted.map { s -> s to listOf(s.label?.takeIf(String::isNotBlank) ?: s.getDisplayLanguage(), s.addonName).filter { it.isNotBlank() }.joinToString(" · ") }
    val total = named.groupingBy { it.second }.eachCount()
    val counted = HashMap<String, Int>()
    return listOf(Choice("-1", off, on == null && ownSelected < 0)) +
        own.map { Choice("${it.index}", it.name, on == null && it.index == ownSelected) } +
        named.map { (s, name) ->
            val number = counted.merge(name, 1, Int::plus)
            Choice(idOf(s), if (total.getValue(name) > 1) "$name $number" else name, idOf(s) == on)
        }
}
