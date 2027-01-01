package com.nuvio.one.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.rememberAmbientModeManager
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.material3.MaterialTheme
import com.nuvio.one.link.Theme
import com.nuvio.one.wear.EarService
import com.nuvio.one.wear.GameAlerts
import com.nuvio.one.wear.R
import com.nuvio.one.wear.link.Now
import com.nuvio.one.wear.link.Status
import com.nuvio.one.wear.phoneMusic
import com.nuvio.one.wear.sportsHub
import com.nuvio.one.wear.store
import com.nuvio.one.wear.tvLink
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What can be asked for from any screen. */
class Nav(val page: (Int) -> Unit, val open: (Screen) -> Unit, val back: () -> Unit, val game: (String) -> Unit, val say: (String) -> Unit)
enum class Screen { MORE, VOLUME, VOICE, SETTINGS, SETUP, GAME, TABLE, LISTEN, MULTI, TV }
const val REMOTE = 0; const val NOW = 1; const val PICKS = 2; const val SPORTS = 3; const val TOOLS = 4

/**
 * The pages to swipe through. Those for the TV are only there with a TV, or while it is being looked for. Without one
 * and without music on the phone, the first page says how to connect, as long as no TV was ever there.
 */
internal fun pagesFor(status: Status, known: Boolean, music: Boolean): List<Int> = when {
    status == Status.ON || status == Status.CONNECTING -> listOf(REMOTE, NOW, PICKS, SPORTS, TOOLS)
    music -> listOf(NOW, SPORTS, TOOLS)
    !known || status == Status.REFUSED -> listOf(REMOTE, SPORTS, TOOLS)
    else -> listOf(SPORTS, TOOLS)
}

@Composable
fun Root(goTo: String?, asked: String?, went: () -> Unit) {
    val now by tvLink.now.collectAsState()
    var match by remember { mutableStateOf(store.matchColors) }
    val look = (if (match) now.tv?.theme ?: store.theme else Theme()).look()
    MaterialTheme {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            CompositionLocalProvider(LocalAmbientModeManager provides rememberAmbientModeManager(), LocalLook provides look, LocalScale provides (minOf(maxWidth, maxHeight).value / 228f).coerceIn(.7f, 1.3f)) {
                AppScaffold {
                    val music by phoneMusic.now.collectAsState()
                    val pages = pagesFor(now.status, now.tv != null || store.tv != null, music != null)
                    val shown by rememberUpdatedState(pages)
                    val pager = rememberPagerState(initialPage = pages.indexOf(if (now.tv?.play != null) NOW else REMOTE).coerceAtLeast(0)) { shown.size }
                    // The page being looked at stays when others come or go. When it went itself, the music or the first one is next.
                    var on by rememberSaveable { mutableStateOf(pages.getOrElse(pager.currentPage) { pages[0] }) }
                    LaunchedEffect(pages) {
                        val to = pages.indexOf(if (on in pages) on else if (NOW in pages) NOW else pages[0])
                        if (to != pager.currentPage) pager.scrollToPage(to)
                        on = pages[to]
                        snapshotFlow { pager.currentPage }.collect { p -> pages.getOrNull(p)?.let { on = it } }
                    }
                    val scope = rememberCoroutineScope()
                    val stack = rememberSaveable(saver = listSaver(save = { l -> l.map { it.name } }, restore = { l -> mutableStateListOf<Screen>().apply { addAll(l.map(Screen::valueOf)) } })) { mutableStateListOf<Screen>() }
                    var game by rememberSaveable { mutableStateOf("") }
                    val news by GameAlerts.shown.collectAsState()
                    val said = remember { mutableStateOf<String?>(null) }
                    val nav = remember {
                        Nav({ p -> stack.clear(); val to = shown.indexOf(p); if (to >= 0) scope.launch { pager.animateScrollToPage(to) } }, { s -> if (stack.lastOrNull() != s) stack.add(s) }, { stack.removeLastOrNull() },
                            { g -> game = g; stack.remove(Screen.GAME); stack.add(Screen.GAME) }, { t -> said.value = null; said.value = t })
                    }
                    var pick by remember { mutableStateOf<Boolean?>(null) }
                    val off = stringResource(R.string.tv_off); val starting = stringResource(R.string.starting)
                    LaunchedEffect(goTo, asked) {
                        when (goTo) { "remote" -> nav.page(REMOTE); "now" -> nav.page(NOW); "picks" -> nav.page(PICKS); "voice" -> { stack.clear(); stack.add(Screen.VOICE) }; "sports" -> nav.page(SPORTS)
                            "game" -> { stack.clear(); nav.game(asked.orEmpty()) }; "news" -> GameAlerts.shown.value = store.news
                            "music" -> { stack.clear(); scope.launch {
                                // The phone is asked only now, and its page comes with the answer.
                                withTimeoutOrNull(8_000) { phoneMusic.now.first { it != null }; snapshotFlow { shown }.first { NOW in it } } ?: return@launch
                                pick = true; nav.page(NOW)
                            } }
                            "listen" -> { stack.clear(); EarService.now.value?.let { nav.game(it.game); stack.add(Screen.LISTEN) } }
                            "watch" -> { val id = asked.orEmpty(); nav.page(NOW); scope.launch { nav.say(starting); if (!sportsHub.onTvOnce(id, "watch")) nav.say(off) } }
                            else -> return@LaunchedEffect }
                        went()
                    }
                    // Now Playing opens by itself when something starts, unless the remote is being used.
                    val id = now.tv?.play?.id
                    var seen by rememberSaveable { mutableStateOf(id) }
                    var known by rememberSaveable { mutableStateOf(false) }
                    LaunchedEffect(id, now.via) {
                        if (now.via == null) { known = false; return@LaunchedEffect }
                        if (known && id != null && id != seen && stack.isEmpty() && on == PICKS) nav.page(NOW)
                        seen = id; if (now.tv != null) known = true
                    }

                    val ready = now.status == Status.ON || now.status == Status.CONNECTING && now.tv != null
                    // The phone's own music has the page when the TV has nothing going. With both, a button changes over.
                    val tvPlay = now.tv?.play?.takeIf { ready }
                    val onPhone = tvPlay == null || (pick ?: (tvPlay.paused && music?.state?.play?.paused == false))
                    LaunchedEffect(Unit) {
                        if (goTo != null) return@LaunchedEffect
                        // Only on opening: later on the remote may be in use.
                        val found = withTimeoutOrNull(4_000) { phoneMusic.now.first { it?.state?.play?.paused == false } } != null
                        if (found && stack.isEmpty() && on == REMOTE && tvLink.now.value.tv?.play == null) nav.page(NOW)
                    }
                    if (stack.isEmpty()) {
                        HorizontalPagerScaffold(pager) {
                            HorizontalPager(pager, key = { shown.getOrElse(it) { _ -> -1 - it } }) { at ->
                                val p = pages.getOrNull(at) ?: return@HorizontalPager
                                Box(Modifier.fillMaxSize().hierarchicalFocusGroup(pager.currentPage == at)) {
                                    // Games come from the phone, so they don't need the TV.
                                    if (p == SPORTS) SportsScreen(now, nav)
                                    // Finding a TV and the settings are there without one too.
                                    else if (p == TOOLS) SettingsScreen(now, nav, match, search = true) { match = it; store.matchColors = it }
                                    else if (p == NOW && music != null && onPhone) PhoneNow(music!!, nav, if (tvPlay != null) ({ pick = false }) else null, remote = REMOTE in pages)
                                    else if (!ready) Trouble(now, nav)
                                    else when (p) { REMOTE -> RemoteScreen(now, nav); NOW -> NowScreen(now, nav, if (music != null) ({ pick = true }) else null); else -> PicksScreen(now, nav) }
                                }
                            }
                        }
                    } else BasicSwipeToDismissBox(onDismissed = nav.back, state = androidx.wear.compose.foundation.rememberSwipeToDismissBoxState(), backgroundKey = "under", contentKey = stack.last()) { under ->
                        if (under) Box(Modifier.fillMaxSize().background(Color.Black))
                        else Box(Modifier.fillMaxSize().background(Color.Black)) {
                            when (stack.last()) {
                                Screen.MORE -> MoreScreen(now, nav)
                                Screen.VOLUME -> VolumeScreen(now, nav)
                                Screen.VOICE -> VoiceScreen(now, nav)
                                Screen.SETTINGS -> SettingsScreen(now, nav, match) { match = it; store.matchColors = it }
                                Screen.TV -> TvScreen(now, nav)
                                Screen.SETUP -> SetupScreen(nav)
                                Screen.GAME -> GameScreen(game, now, nav)
                                Screen.TABLE -> TableScreen(game, nav)
                                Screen.LISTEN -> ListenScreen(game, nav)
                                Screen.MULTI -> MultiScreen(now, nav)
                            }
                        }
                    }
                    androidx.activity.compose.BackHandler(stack.isNotEmpty()) { nav.back() }
                    news?.let { n -> NewsScreen(n, now, nav) { GameAlerts.shown.value = null }; androidx.activity.compose.BackHandler { GameAlerts.shown.value = null } }
                    Notices(said)
                    val dim = dimmed()
                    LaunchedEffect(dim) { phoneMusic.calm(dim) }
                    if (dim && store.musicStays) music?.state?.play?.takeIf { !it.paused }?.let { Still(it) }
                }
            }
        }
    }
}

/** What is missing, and what to do about it. */
@Composable
private fun Trouble(now: Now, nav: Nav) {
    val s = now.status
    val again = stringResource(R.string.again) to { tvLink.retry() }
    val wifi = stringResource(R.string.find_tv) to { nav.open(Screen.SETUP) }
    when (s) {
        Status.CONNECTING, Status.ON -> Busy(stringResource(R.string.connecting))
        Status.LET_GO -> (now.tv?.name ?: store.tv?.name).let { n ->
            if (n == null) Message(Ic.tv, stringResource(R.string.not_connected), stringResource(R.string.removed_about), wifi, stringResource(R.string.phone_first) to { tvLink.connect() })
            else Message(Ic.tv, n, stringResource(R.string.disconnected), stringResource(R.string.connect) to { tvLink.connect() }, stringResource(R.string.settings) to { nav.open(Screen.SETTINGS) }) }
        Status.NO_TV -> Message(Ic.tv, stringResource(R.string.connect_first), stringResource(R.string.connect_first_about), wifi, again)
        Status.PHONE_AWAY -> Message(Ic.phone, stringResource(R.string.phone_away), stringResource(R.string.phone_away_about), again, wifi)
        Status.TV_OFF -> Message(Ic.tv, stringResource(R.string.tv_off), (now.tv?.name ?: store.tv?.name)?.let { stringResource(R.string.tv_off_named, it) } ?: stringResource(R.string.tv_off_about), again, wifi)
        Status.REFUSED -> Message(Ic.tv, stringResource(R.string.refused), stringResource(R.string.refused_about), wifi)
    }
}

@Composable
private fun Notices(said: androidx.compose.runtime.MutableState<String?>) {
    var t by said
    LaunchedEffect(Unit) { tvLink.notices.collect { t = it } }
    LaunchedEffect(t) { if (t != null) { delay(2_500); t = null } }
    t?.let { Box(Modifier.fillMaxSize().padding(bottom = 26.dp), Alignment.BottomCenter) {
        Box(Modifier.widthIn(max = 160.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(horizontal = 14.dp, vertical = 8.dp)) { T(it, 12.5.sp, Color(0xFF111111), FontWeight.SemiBold, 3) }
    } }
}
