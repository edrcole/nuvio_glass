@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.nuvio.tv.launcher

import kotlinx.coroutines.awaitCancellation
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.pillContent
import com.nuvio.tv.ui.theme.pillControl
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Whether Music should open on the song that is playing. It asks once, as it opens. */
object MusicOpening {
    private var onSong = false
    fun askForSong() { onSong = true }
    fun take(): Boolean = onSong.also { onSong = false }

    /** Its video was asked for; Music opens it, whether it was on screen already or not. */
    val video = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/** The song playing in Music, at the top of Home. Nothing at all while there isn't one. */
@Composable
internal fun LauncherNowPlaying(state: LauncherHomeState, onLeave: () -> Unit, modifier: Modifier = Modifier) {
    val music by MusicPlayer.stableState.collectAsStateNow()
    val menu = LocalLauncherMenu.current
    // The last song is remembered between visits to the app. Only one that has played since then counts.
    val playing = music.isPlaying || music.isBuffering
    val minutes = LauncherSettings.state.collectAsStateNow().value.songMinutes
    val left = songLeaves(playing, state.musicFocused, minutes) { MusicPlayer.quietSinceMs }
    val song = music.song?.takeIf { MusicPlayer.playedThisRun && !left }
    LauncherSongStrip(
        state = state, song = song, playing = playing, durationMs = music.durationMs,
        position = MusicPlayer::livePositionMs, onPrevious = MusicPlayer::previous, onToggle = MusicPlayer::toggle,
        onNext = { MusicPlayer.next() },
        onOpen = menu.firstOrNull { it.route == Screen.Music.route }?.let { page -> { MusicOpening.askForSong(); page.onClick() } },
        onLeave = onLeave, modifier = modifier
    )
}

/**
 * Whether the song has been quiet for [minutes] and should leave Home (0 keeps it). Time spent on its
 * buttons doesn't count, and it never leaves while they have the highlight. [quietSince] is kept by the
 * player, so the time also passes on other pages.
 */
@Composable
internal fun songLeaves(playing: Boolean, focused: Boolean, minutes: Int, quietSince: () -> Long): Boolean {
    var usedAt by remember { mutableStateOf(0L) }
    fun remaining(): Long {
        if (playing || focused || minutes == 0) return Long.MAX_VALUE
        val now = SystemClock.elapsedRealtime()
        return maxOf(quietSince().takeIf { it > 0L } ?: now, usedAt) + minutes * 60_000L - now
    }
    var left by remember { mutableStateOf(remaining() <= 0L) }
    LaunchedEffect(playing, focused, minutes) {
        left = remaining() <= 0L
        if (focused) try { awaitCancellation() } finally { usedAt = SystemClock.elapsedRealtime() }
        while (!left) {
            val wait = remaining()
            if (wait == Long.MAX_VALUE) return@LaunchedEffect
            // Asked again afterwards: the TV may have slept meanwhile.
            if (wait > 0L) delay(wait) else left = true
        }
    }
    return left
}

@Composable
internal fun LauncherSongStrip(
    state: LauncherHomeState,
    song: Song?,
    playing: Boolean,
    durationMs: Long,
    position: () -> Long,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onOpen: (() -> Unit)?,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The music ended while its buttons had the highlight, which then has to go somewhere.
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(song == null) {
        if (song == null && held) {
            held = false
            state.musicFocused = false
            onLeave()
        }
    }
    val current by androidx.compose.runtime.rememberUpdatedState(song)
    if (song == null) return
    DisposableEffect(state) {
        state.musicShown = true
        onDispose { state.musicShown = false }
    }
    BackHandler(enabled = state.musicFocused) { onLeave() }

    // Between the menu and the shortcuts: narrower after a long menu, and out of the way of a name that opens this far.
    val top = !LauncherSettings.state.collectAsStateNow().value.sideMenu
    val density = androidx.compose.ui.platform.LocalDensity.current
    val screen = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    val width by remember(state, top, density, screen) {
        derivedStateOf {
            val room = screen - SONG_END - SONG_GAP - with(density) { state.menuEnd.toDp() }
            if (top) room.coerceIn(SONG_MIN, SONG_WIDTH) else SONG_WIDTH
        }
    }
    val covered by remember(state, top, density, screen) {
        derivedStateOf {
            val right = with(density) { (screen - SONG_END).toPx() }
            top && state.barFocused && (state.menuEnd > right - with(density) { width.toPx() } || state.shortcutsStart < right)
        }
    }
    val shown by animateFloatAsState(if (covered) 0f else 1f, tween(160), label = "launcherSong")
    Column(
        modifier
            .graphicsLayer { alpha = shown }
            .width(width)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xDB0C0C0F))
            .onFocusChanged {
                state.musicFocused = it.hasFocus
                if (it.hasFocus) held = true else if (current != null) held = false
            }
            .onPreviewKeyEvent { e ->
                when (e.key) {
                    Key.DirectionDown -> { if (e.type == KeyEventType.KeyDown) onLeave(); true }
                    Key.DirectionUp -> {
                        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 && !LauncherSettings.state.value.sideMenu) state.openBar()
                        true
                    }
                    else -> false
                }
            }
            // Reached only on purpose, from the banner's buttons or the first row.
            .focusProperties {
                onEnter = { if (!state.wantsMusic) cancelFocusChange() }
                onExit = { if (!state.barFocused && requestedFocusDirection in SIDEWAYS) cancelFocusChange() }
            }
            .focusGroup()
    ) {
        Row(Modifier.height(24.dp).padding(start = 3.dp, end = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            SongCover(song)
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(song.title) }
                    append("  ")
                    withStyle(SpanStyle(color = NuvioTheme.colors.TextSecondary)) { append(song.artist) }
                },
                Modifier.weight(1f).padding(start = 6.dp).graphicsLayer { alpha = if (playing) 1f else 0.72f }
                    // Only words that don't fit move.
                    .basicMarquee(iterations = Int.MAX_VALUE, repeatDelayMillis = 3_000, initialDelayMillis = 2_000, velocity = 24.dp),
                color = NuvioTheme.colors.TextPrimary, maxLines = 1, softWrap = false,
                style = MaterialTheme.typography.bodyMedium.merge(TextStyle(fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.sp))
            )
        }
        SongProgress(song.videoId, playing, durationMs, position)
        // The buttons are there for the highlight to land on before they are seen.
        AnimatedVisibility(
            state.musicFocused || state.wantsMusic,
            enter = expandVertically(tween(180)) + fadeIn(tween(180)), exit = shrinkVertically(tween(140)) + fadeOut(tween(90))
        ) {
            var name by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                // Once they are on screen, the highlight goes to the middle one.
                androidx.compose.runtime.withFrameNanos { }
                runCatching { state.musicFocus.requestFocus() }
                state.wantsMusic = false
            }
            Column(Modifier.fillMaxWidth().padding(start = 7.dp, end = 7.dp, top = 8.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SongButton(Icons.Default.SkipPrevious, stringResource(R.string.launcher_song_previous), { name = it }, Modifier.weight(1f), onPrevious)
                    SongButton(
                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        stringResource(if (playing) R.string.launcher_song_pause else R.string.launcher_song_play), { name = it },
                        Modifier.weight(1f).focusRequester(state.musicFocus), onToggle
                    )
                    SongButton(Icons.Default.SkipNext, stringResource(R.string.launcher_song_next), { name = it }, Modifier.weight(1f), onNext)
                    if (onOpen != null) SongButton(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.launcher_song_open), { name = it }, Modifier.weight(1f), onOpen)
                }
                LauncherText(name, Modifier.padding(top = 5.dp), size = 11f, color = NuvioTheme.colors.TextSecondary)
            }
        }
    }
}

/** The song's own cover, or its artist's picture when there is none. */
@Composable
private fun SongCover(song: Song) {
    val cover = song.artworkAt(COVER_PX)
    var coverFailed by remember(cover) { mutableStateOf(cover.isNullOrBlank()) }
    val artist by produceState<String?>(null, song.artistId, coverFailed) {
        value = null
        val id = song.artistId?.takeIf { coverFailed && it.isNotBlank() } ?: return@produceState
        value = YtMusicRepository.artistPage(id).getOrNull()?.thumbnailUrl.artworkAt(COVER_PX)
    }
    Box(Modifier.size(18.dp).clip(CircleShape).background(Color(0xFF2A2A30)), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.MusicNote, null, Modifier.size(11.dp), tint = NuvioTheme.colors.TextSecondary)
        val picture = if (coverFailed) artist else cover
        if (picture != null) AsyncImage(
            picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            onError = { if (picture == cover) coverFailed = true }
        )
    }
}

/** A hairline that only redraws itself, once a second. */
@Composable
private fun SongProgress(songId: String, playing: Boolean, durationMs: Long, position: () -> Long) {
    val part = remember(songId) { mutableFloatStateOf(0f) }
    LaunchedEffect(songId, playing, durationMs) {
        while (isActive) {
            part.floatValue = if (durationMs > 0) (position().toFloat() / durationMs).coerceIn(0f, 1f) else 0f
            if (!playing) break
            delay(1_000)
        }
    }
    val color = NuvioTheme.colors.Secondary
    Box(
        Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(1.5.dp).drawBehind {
            val round = CornerRadius(size.height / 2)
            drawRoundRect(Color.White.copy(alpha = 0.18f), cornerRadius = round)
            drawRoundRect(color, size = Size(size.width * part.floatValue, size.height), cornerRadius = round)
        }
    )
}

@Composable
private fun SongButton(icon: ImageVector, label: String, onNamed: (String) -> Unit, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // Pause turns into Play while you are on it.
    LaunchedEffect(focused, label) { if (focused) onNamed(label) }
    Box(
        modifier
            .height(26.dp)
            .pillControl(focused)
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, Modifier.size(15.dp), tint = pillContent(focused)) }
}

private const val COVER_PX = 96
/** From the right edge: clear of the first shortcut with its name open. */
internal val SONG_END = 278.dp
private val SONG_WIDTH = 170.dp
private val SONG_MIN = 96.dp
private val SONG_GAP = 10.dp
private val SIDEWAYS = setOf(androidx.compose.ui.focus.FocusDirection.Left, androidx.compose.ui.focus.FocusDirection.Right)
