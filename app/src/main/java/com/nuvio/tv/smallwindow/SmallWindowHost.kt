package com.nuvio.tv.smallwindow

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.ui.KeepScreenAwake
import com.nuvio.tv.livetv.ui.LivePlayerSurface
import com.nuvio.tv.livetv.ui.LoadingEntryPoint
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.player.HeldVideoFrame
import com.nuvio.tv.youtube.OneTubePreviewHandoff
import com.nuvio.tv.youtube.YouTubeSettings
import com.nuvio.tv.youtube.YtPlayable
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Pages that show video over the whole screen: the window makes way for them. */
private fun isVideoPage(route: String?) = route != null && (route.startsWith("player/") ||
    route == Screen.LiveTvMultiview.route || route == Screen.SportsMultiview.route)

/** Draws the small window over every page, and plays what is in it. */
@Composable
internal fun SmallWindowHost(
    navController: NavController,
    openLive: () -> Unit,
    openVideo: (YtPlayable) -> Unit,
    /** What plays after a OneTube video: calls the first when there is one, else the second. */
    nextVideo: (String, (YtPlayable) -> Unit, () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    remember { SmallWindow.load(context) }
    val play = SmallWindow.play ?: return
    val entry = remember {
        runCatching { EntryPointAccessors.fromApplication(context.applicationContext, LoadingEntryPoint::class.java) }.getOrNull()
    } ?: return
    val route = navController.currentBackStackEntryAsState().value?.destination?.route
    val profile by entry.profileManager().activeProfileId.collectAsState()
    val openedAs = remember { profile }
    val live = entry.liveTvPlayback()

    fun stopIt() {
        val was = SmallWindow.play
        SmallWindow.end()
        // The video's own player is let go with the window; a channel's is shared, so it is stopped.
        if (was is WindowPlay.Live) live.stop()
    }

    LaunchedEffect(route, profile) {
        if (profile != openedAs) stopIt()
        else if (!SmallWindow.growing && isVideoPage(route) && isVideoPage(navController.currentDestination?.route)) stopIt()
    }
    // Another app, or the TV's own Home: it doesn't wait behind them.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val watcher = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) stopIt() }
        owner.lifecycle.addObserver(watcher)
        onDispose { owner.lifecycle.removeObserver(watcher) }
    }

    var hint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(6_000); hint = false }

    val page = when (route) {
        Screen.Home.route -> WindowPage.HOME
        Screen.Settings.route -> WindowPage.SETTINGS
        else -> WindowPage.OTHER
    }
    SmallWindow.restingCorner = restingCorner(page)
    val area = remember { mutableStateOf(Rect.Zero) }
    val highlight = highlightOnPage(route, area.value)
    val where = Modifier.fillMaxSize().onGloballyPositioned {
        area.value = Rect(it.positionInWindow(), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat()))
    }

    when (play) {
        is WindowPlay.Live -> LiveWindow(play, entry, page, highlight, hint, where, ::stopIt, openLive)
        is WindowPlay.Video -> key(play) {
            VideoWindow(play, route, page, highlight, hint, where, ::stopIt, openVideo, nextVideo)
        }
    }
}

/** Pauses the window when a song starts, and the song when the window opens or goes on. */
@Composable
private fun TakeTurnsWithMusic(play: WindowPlay, paused: Boolean, setPaused: (Boolean) -> Unit) {
    val pause = rememberUpdatedState(setPaused)
    LaunchedEffect(play, paused) {
        if (paused) return@LaunchedEffect
        MusicPlayer.pauseForVideo()
        MusicPlayer.state.map { it.isPlaying }.distinctUntilChanged().dropWhile { it }.first { it }
        pause.value(true)
    }
}

/** Waits, paused, while a trailer or a Short plays in front; goes on after it if it was playing. */
@Composable
private fun WaitWhileCovered(paused: Boolean, setPaused: (Boolean) -> Unit) {
    val covered = SmallWindow.covers > 0
    val wasPaused = rememberUpdatedState(paused)
    val pause = rememberUpdatedState(setPaused)
    var goOn by remember { mutableStateOf(false) }
    LaunchedEffect(covered) {
        if (covered) {
            goOn = !wasPaused.value
            if (goOn) pause.value(true)
        } else if (goOn) {
            goOn = false
            pause.value(false)
        }
    }
}

@Composable
private fun LiveWindow(
    play: WindowPlay.Live,
    entry: LoadingEntryPoint,
    page: WindowPage,
    highlight: Rect?,
    hint: Boolean,
    modifier: Modifier,
    stopIt: () -> Unit,
    openLive: () -> Unit,
) {
    val playback = entry.liveTvPlayback()
    // Held on to before the guide lets go, so the channel goes on without connecting again.
    DisposableEffect(play) {
        playback.attach()
        onDispose { playback.detach() }
    }
    val state by playback.state.collectAsState()
    val settings by remember { entry.liveTvPreferences().settings }.collectAsState(null)
    var index by remember(play) { mutableIntStateOf(play.index) }
    val scope = rememberCoroutineScope()

    // Another screen took the player over (the guide, Sports), or the channel was stopped somewhere else.
    LaunchedEffect(play) {
        playback.attached.first { it <= 1 }
        playback.attached.first { it > 1 }
        // Until that screen has the picture.
        if (SmallWindow.growing) delay(350)
        SmallWindow.end(play)
    }
    LaunchedEffect(play) {
        playback.state.first { it.channelKey == null }
        SmallWindow.end(play)
    }

    val paused = state.userPaused
    val setPaused: (Boolean) -> Unit = { playback.setPaused(it) }
    TakeTurnsWithMusic(play, paused, setPaused)
    WaitWhileCovered(paused, setPaused)
    KeepScreenAwake(!paused)

    val latestStop = rememberUpdatedState(stopIt)
    val latestOpen = rememberUpdatedState(openLive)
    DisposableEffect(play) {
        val actions = object : WindowActions {
            override fun togglePause() { playback.togglePause() }
            override fun step(direction: Int) {
                val list = play.channels
                if (list.size < 2) return
                index = nextChannel(index, if (play.reversed) -direction else direction, list.size)
                val to = list[index]
                playback.play(to)
                scope.launch { entry.liveTvPreferences().recordWatched(to.key, addToRecent = !isAdult(to)) }
            }
            override fun fullScreen() {
                SmallWindow.leave()
                SmallWindow.growing = true
                latestOpen.value()
                // If the guide never took it, it goes back to its corner.
                scope.launch { delay(6_000); SmallWindow.growing = false }
            }
            override fun close() = latestStop.value()
        }
        SmallWindow.actions = actions
        onDispose { if (SmallWindow.actions === actions) SmallWindow.actions = null }
    }

    val channel = play.channels.getOrNull(index)?.takeIf { it.key == state.channelKey } ?: playback.playingChannel
    val show by produceState("", channel?.key) {
        val on = channel ?: return@produceState
        value = ""
        while (true) {
            val now = System.currentTimeMillis()
            value = runCatching {
                val repo = entry.liveTvRepository()
                (repo.programs.value[on.key]?.takeIf { it.isNotEmpty() } ?: repo.listingsBetween(on.key, now - 6 * 3_600_000L, now + 60_000L))
                    .firstOrNull { now >= it.startMs && now < it.stopMs }?.title
            }.getOrNull().orEmpty()
            delay(30_000)
        }
    }
    // A protected or 4K picture needs a real video layer; the rest can be drawn with round corners.
    val square = channel?.drm != null || state.videoHeight > 1_100
    SmallWindowView(
        info = WindowInfo(
            title = channel?.name.orEmpty(), subtitle = show, paused = paused, live = true, canStep = play.channels.size > 1,
            problem = if (state.error != null) stringResource(R.string.small_window_problem) else null
        ),
        page = page, highlight = highlight, hint = hint, square = square, progress = { null }, modifier = modifier
    ) {
        key(square) {
            LivePlayerSurface(
                player = playback.player,
                subtitleAppearance = (settings ?: com.nuvio.tv.livetv.model.LiveTvSettings()).subtitleAppearance,
                modifier = Modifier.fillMaxSize(),
                useSurfaceView = square,
                onAttached = { playback.onSurfaceAttached() }
            )
        }
    }
}

/** Round the list in both directions. */
internal fun nextChannel(index: Int, direction: Int, count: Int): Int = Math.floorMod(index + direction, count)

private fun isAdult(channel: LiveChannel) = com.nuvio.tv.livetv.parental.ParentalControls.isAdult(channel.group) ||
    com.nuvio.tv.livetv.parental.ParentalControls.isAdult(channel.name)

@Composable
private fun VideoWindow(
    play: WindowPlay.Video,
    route: String?,
    page: WindowPage,
    highlight: Rect?,
    hint: Boolean,
    modifier: Modifier,
    stopIt: () -> Unit,
    openVideo: (YtPlayable) -> Unit,
    nextVideo: (String, (YtPlayable) -> Unit, () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val latestStop = rememberUpdatedState(stopIt)
    val latestNext = rememberUpdatedState(nextVideo)
    val latestOpen = rememberUpdatedState(openVideo)
    val video = remember(play) {
        SmallWindowVideo(context, play) {
            if (!YouTubeSettings.autoplayNext(context)) latestStop.value()
            else latestNext.value(
                play.video.videoId,
                { next -> if (SmallWindow.play === play && !SmallWindow.growing) SmallWindow.replace(WindowPlay.Video(next, 0L, 0L, null)) },
                { if (SmallWindow.play === play) latestStop.value() }
            )
        }
    }
    DisposableEffect(video) {
        video.start()
        onDispose { video.release() }
    }
    LaunchedEffect(video) {
        var n = 0
        while (true) {
            delay(500)
            video.tick()
            if (++n % 20 == 0) video.save()
        }
    }
    // A channel started (the guide, Sports): that is what you're watching now.
    val entry = remember { EntryPointAccessors.fromApplication(context.applicationContext, LoadingEntryPoint::class.java) }
    LaunchedEffect(play) {
        entry.liveTvPlayback().state.first { it.channelKey != null }
        latestStop.value()
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, video) {
        var goOn = false
        val watcher = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) { goOn = !video.paused; video.pause(true) }
            if (event == Lifecycle.Event.ON_RESUME && goOn) { goOn = false; video.pause(false) }
        }
        owner.lifecycle.addObserver(watcher)
        onDispose { owner.lifecycle.removeObserver(watcher) }
    }
    val setPaused: (Boolean) -> Unit = { video.pause(it) }
    TakeTurnsWithMusic(play, video.paused, setPaused)
    WaitWhileCovered(video.paused, setPaused)
    KeepScreenAwake(!video.paused)
    DisposableEffect(play, video.paused) {
        SmallWindow.playing = play.video.title.takeIf { !video.paused }
        onDispose { SmallWindow.playing = null }
    }

    var frame by remember(play) { mutableStateOf<HeldVideoFrame?>(null) }
    DisposableEffect(video) {
        val actions = object : WindowActions {
            override fun togglePause() = video.pause(!video.paused)
            override fun step(direction: Int) = Unit
            override fun fullScreen() {
                SmallWindow.leave()
                // Its player goes first: many TVs can only decode one video at a time.
                video.handOver()
                frame = OneTubePreviewHandoff.frame(play.video.videoId)
                SmallWindow.growing = true
                latestOpen.value(play.video)
            }
            override fun close() = latestStop.value()
        }
        SmallWindow.actions = actions
        onDispose { if (SmallWindow.actions === actions) SmallWindow.actions = null }
    }
    val growing = SmallWindow.growing
    LaunchedEffect(growing, route) {
        if (!growing) return@LaunchedEffect
        // Gone once the player is there; or after a while if it never opened.
        delay(if (isVideoPage(route)) 350 else 5_000)
        SmallWindow.end(play)
    }

    SmallWindowView(
        info = WindowInfo(
            title = play.video.title, subtitle = play.channel.orEmpty(), paused = video.paused, live = play.video.isLive,
            problem = if (video.failed) stringResource(R.string.small_window_problem) else null
        ),
        page = page, highlight = highlight, hint = hint, square = false,
        progress = { video.progress.takeIf { !play.video.isLive } }, modifier = modifier
    ) {
        AsyncImage(play.video.poster, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        val held = frame
        if (held != null) Image(held.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else if (!growing) video.Picture()
    }
}

/** What the page has highlighted, on a 1920 wide screen. Looked up shortly after each press, once things stopped moving. */
@Composable
private fun highlightOnPage(route: String?, area: Rect): Rect? {
    val view = LocalView.current
    var found by remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(route, SmallWindow.pageKeys, SmallWindow.focused, area) {
        if (SmallWindow.focused || area.width <= 0f) return@LaunchedEffect
        for (wait in longArrayOf(120, 380)) {
            delay(wait)
            found = highlightedRect(view)?.let {
                val u = 1920f / area.width
                Rect((it.topLeft - area.topLeft) * u, it.size * u)
            }
        }
    }
    return found
}

/** The highlighted item's place in the window, or null. */
internal fun highlightedRect(view: android.view.View): Rect? {
    val on = view.rootView?.findFocus() ?: return null
    val r = android.graphics.Rect()
    on.getFocusedRect(r)
    if (r.isEmpty) return null
    val at = IntArray(2)
    on.getLocationInWindow(at)
    return Rect(Offset((at[0] + r.left).toFloat(), (at[1] + r.top).toFloat()), androidx.compose.ui.geometry.Size(r.width().toFloat(), r.height().toFloat()))
}
