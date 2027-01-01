package com.nuvio.tv.discord

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.AppForeground
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.launcher.AppIconManager
import com.nuvio.tv.link.WatchPlayers
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.parental.ParentalControls
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.ui.screens.player.currentPlaybackDurationMs
import com.nuvio.tv.ui.screens.player.currentPlaybackPositionMs
import com.nuvio.tv.ui.screens.player.oneTubeVideoId
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shows on Discord what this profile is playing. Does nothing at all until a profile has connected. */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class DiscordPresence @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val live: Lazy<LiveTvPlaybackController>,
    private val listings: Lazy<LiveTvRepository>,
    private val livePrefs: Lazy<LiveTvPreferences>,
    private val metas: Lazy<MetaRepository>,
    private val profiles: Lazy<ProfileManager>,
    private val icons: Lazy<AppIconManager>
) {
    internal data class State(
        val connected: Boolean = false, val name: String = "", val choices: DiscordChoices = DiscordChoices(),
        val code: DiscordCode? = null, val asking: Boolean = false, val failed: Boolean = false
    )

    private val _state = MutableStateFlow(State())
    internal val state: StateFlow<State> = _state.asStateFlow()

    /** The connection's own thread; what is playing is read on the main one. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val api by lazy { DiscordApi() }
    private var store: DiscordStore? = null
    private var inside = false
    private var line: DiscordLine? = null
    private var work: Job? = null
    private var signIn: Job? = null
    private var retryAt = 0L
    private var tries = 0
    private var shown: DiscordItem? = null
    private var dirty = false

    init {
        scope.launch { profiles.get().activeProfileId.collect { open(it) } }
    }

    private fun open(id: Int) {
        signIn?.cancel()
        hangUp()
        val s = DiscordStore(context, id)
        store = s
        tries = 0
        retryAt = 0
        _state.value = State(s.token.isNotEmpty(), s.name, s.choices)
        follow()
    }

    /** Past the profile and PIN screens. */
    fun setInside(value: Boolean) { scope.launch { inside = value; follow() } }

    internal fun choose(change: (DiscordChoices) -> DiscordChoices) {
        _state.update { it.copy(choices = change(it.choices)) }
        val now = _state.value.choices
        scope.launch { store?.choices = now; dirty = true }
    }

    // ------------------------------------------------------------------ connecting

    internal fun connect() {
        scope.launch {
            signIn?.cancel()
            val mine = store ?: return@launch
            signIn = scope.launch {
                _state.update { it.copy(asking = true, failed = false, code = null) }
                val code = api.code()
                _state.update { it.copy(code = code, failed = code == null) }
                if (code == null) return@launch
                val tokens = api.approved(code)
                if (tokens == null) { _state.update { it.copy(code = null, failed = true) }; return@launch }
                if (mine !== store) { api.signOut(tokens.token); return@launch }
                mine.signedIn(tokens)
                tries = 0
                retryAt = 0
                _state.update { it.copy(connected = true, asking = false, code = null) }
                follow()
            }
        }
    }

    internal fun stopConnecting() {
        scope.launch { signIn?.cancel(); _state.update { it.copy(asking = false, code = null, failed = false) } }
    }

    internal fun disconnect() {
        scope.launch {
            val s = store ?: return@launch
            val token = s.token
            hangUp()
            s.signedOut()
            _state.update { it.copy(connected = false, name = "") }
            follow()
            if (token.isNotEmpty()) api.signOut(token)
        }
    }

    // ------------------------------------------------------------------ showing

    private fun follow() {
        val want = inside && _state.value.connected
        if (want && work?.isActive != true) work = scope.launch { watch() }
        else if (!want) { work?.cancel(); work = null; hangUp() }
    }

    private fun hangUp() {
        line?.close()
        line = null
        shown = null
    }

    private suspend fun watch() {
        var seen: DiscordItem? = null
        var seenAt = 0L
        var movedAt = System.currentTimeMillis()
        while (scope.isActive) {
            val t = System.currentTimeMillis()
            val now = (withContext(Dispatchers.Main) { playing(t) } ?: browsing())?.takeIf { _state.value.choices.shows(it.kind) }
            if (now?.kind != seen?.kind || now?.title != seen?.title) { seenAt = t; movedAt = t }
            // Paused and left: nobody is watching any more.
            val left = now?.paused == true && seen?.paused == true && t - movedAt > LEFT_MS
            if (now?.paused != true) movedAt = t
            seen = now
            val item = now?.takeIf { !left && !(it.paused && _state.value.choices.hidePaused) }
            if (item != null) goneAt = t
            // A line is opened for something to show, and once after connecting, for the name.
            if (line == null && t >= retryAt && (item != null || _state.value.name.isEmpty())) dial()
            val l = line
            if (l?.ready == true) {
                // Channels flipped past are not announced one by one.
                if (item != null && t - seenAt >= SETTLED_MS && (dirty || !item.sameAs(shown))) show(l, item)
                else if (item == null && shown != null) { l.show(null); shown = null }
                else if (item == null && t - goneAt > QUIET_MS) hangUp()
            }
            delay(EVERY_MS)
        }
    }
    private var goneAt = 0L

    private suspend fun show(l: DiscordLine, item: DiscordItem) {
        dirty = false
        val c = _state.value.choices
        val token = store?.token.orEmpty()
        val picture = if (c.picture) item.picture?.let { api.picture(it, token) } else null
        if (line !== l) return
        l.show(
            DiscordCard.activity(
                item, c, picture, DiscordCard.logo(c.logo, icons.get().state.value.selected), context.getString(R.string.discord_paused), context.getString(R.string.discord_live)
            )
        )
        shown = item
    }

    private suspend fun dial() {
        val s = store ?: return
        if (s.until - System.currentTimeMillis() < RENEW_MS && !renew(s)) return
        if (s !== store) return
        goneAt = System.currentTimeMillis()
        line = DiscordLine(api.http, s.token, scope, onReady = { name ->
            tries = 0
            shown = null
            if (s === store && name.isNotEmpty() && name != s.name) { s.name = name; _state.update { it.copy(name = name) } }
        }, onEnd = { code ->
            line = null
            shown = null
            backOff()
            // Discord no longer takes the sign-in: once more with a new one, or it has to be connected again.
            if (code == 4004) scope.launch { renew(s) }
        })
    }

    private fun backOff() { tries++; retryAt = System.currentTimeMillis() + (5_000L shl tries.coerceAtMost(6)) }

    private suspend fun renew(s: DiscordStore): Boolean {
        when (val r = api.renew(s.refresh)) {
            is DiscordRenewal.Done -> { if (s === store) s.signedIn(r.tokens); return s === store }
            DiscordRenewal.Refused -> { s.signedOut(); if (s === store) { _state.update { it.copy(connected = false, name = "") }; follow() } }
            DiscordRenewal.Later -> backOff()
        }
        return false
    }

    // ------------------------------------------------------------------ what is playing

    private suspend fun playing(now: Long): DiscordItem? = video(now) ?: channel(now) ?: song(now)

    /** The app is open on this TV and nothing plays. */
    private fun browsing(): DiscordItem? =
        if (AppForeground.isShowing) DiscordItem(DiscordItem.Kind.BROWSING, context.getString(R.string.discord_browsing), "", null) else null

    private fun video(now: Long): DiscordItem? {
        val c = WatchPlayers.video ?: return null
        // The viewer's own recordings stay their own.
        if (com.nuvio.tv.myfiles.HomeVideos.isHome(c.contentId)) return null
        val s = c.uiState.value
        val length = c.currentPlaybackDurationMs()
        val start = now - (c.currentPlaybackPositionMs() ?: 0L).coerceAtLeast(0L)
        val end = if (length > 0 && !s.isLive) start + length else 0L
        val paused = !s.isPlaying && !s.isBuffering
        val tubeId = c.oneTubeVideoId()
        if (tubeId != null) {
            val info = WatchPlayers.tube?.about?.state?.value?.info?.takeIf { it.videoId == tubeId }
            return s.title.takeIf { it.isNotBlank() }?.let { DiscordItem(DiscordItem.Kind.TUBE, it, info?.author.orEmpty(), "https://i.ytimg.com/vi/$tubeId/hqdefault.jpg", start, end, paused) }
        }
        val name = (s.contentName?.takeIf { it.isNotBlank() } ?: s.title).takeIf { it.isNotBlank() && !ParentalControls.isAdult(it) } ?: return null
        val season = s.currentSeason
        val episode = s.currentEpisode
        val meta = c.contentId?.let { id -> c.contentType?.let { runCatching { metas.get().getCachedMeta(it, id) }.getOrNull() } }
        val sub = if (season != null && episode != null) listOfNotNull("S$season E$episode", s.title.takeIf { it.isNotBlank() && it != name })
        else listOfNotNull(s.releaseYear?.takeIf { it.isNotBlank() } ?: meta?.releaseInfo?.take(4), meta?.genres?.take(2)?.joinToString(", ")?.takeIf { it.isNotBlank() })
        val picture = DiscordCard.posterOf(c.contentId) ?: DiscordCard.publicPicture(meta?.poster) ?: DiscordCard.publicPicture(c.poster) ?: DiscordCard.publicPicture(s.backdrop)
        return DiscordItem(DiscordItem.Kind.TITLE, name, sub.joinToString(" · "), picture, start, end, paused)
    }

    private suspend fun channel(now: Long): DiscordItem? {
        val c = live.get()
        val s = c.state.value
        val key = s.channelKey ?: return null
        val ch = c.playingChannel?.takeIf { it.key == key } ?: return null
        if (ParentalControls.isAdult(ch.group) || ParentalControls.isAdult(ch.name)) return null
        // Behind a PIN on this TV, so not for friends either, also while it is open.
        if (ch.groupId in livePrefs.get().userState.first().lockedGroups) return null
        val show = if (s.catchupTitle != null) null else nowOn(key, now)
        return DiscordItem(
            DiscordItem.Kind.LIVE, ch.name, s.catchupTitle ?: show?.title.orEmpty(), DiscordCard.publicPicture(show?.icon) ?: DiscordCard.publicPicture(ch.logo),
            show?.startMs ?: 0L, show?.stopMs ?: 0L, s.userPaused
        )
    }

    private var guide: Triple<String, EpgProgram?, Long>? = null
    private suspend fun nowOn(key: String, now: Long): EpgProgram? {
        guide?.takeIf { it.first == key && now - it.third < 60_000 && (it.second?.stopMs ?: Long.MAX_VALUE) > now }?.let { return it.second }
        val found = listings.get().nowNextForChannels(listOf(key))[key]?.firstOrNull { it.startMs <= now && it.stopMs > now }
        guide = Triple(key, found, now)
        return found
    }

    private fun song(now: Long): DiscordItem? {
        val s = MusicPlayer.state.value
        val song = s.song ?: return null
        val start = now - MusicPlayer.livePositionMs()
        return DiscordItem(
            DiscordItem.Kind.MUSIC, song.title, listOfNotNull(song.artist.takeIf { it.isNotBlank() }, song.albumName?.takeIf { it.isNotBlank() }).joinToString(" · "), DiscordCard.publicPicture(song.thumbnailUrl), start, if (s.durationMs > 0) start + s.durationMs else 0L,
            !s.isPlaying && !s.isBuffering
        )
    }

    private companion object {
        const val EVERY_MS = 4_000L
        const val SETTLED_MS = 7_000L
        const val QUIET_MS = 60_000L
        const val LEFT_MS = 15 * 60_000L
        const val RENEW_MS = 24 * 60 * 60_000L
    }
}
