package com.nuvio.one.wear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import com.nuvio.one.link.Channel
import com.nuvio.one.link.Item
import com.nuvio.one.link.NextEpisode
import com.nuvio.one.link.Playing
import com.nuvio.one.link.Song
import com.nuvio.one.link.Sound
import com.nuvio.one.link.Stop
import com.nuvio.one.wear.BuildConfig
import com.nuvio.one.wear.R
import com.nuvio.one.wear.link.Now
import com.nuvio.one.wear.link.Status
import com.nuvio.one.wear.link.Via
import com.nuvio.one.wear.link.positionAt
import com.nuvio.one.wear.sportsHub
import com.nuvio.one.wear.store
import com.nuvio.one.wear.tvLink
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot

/** One call for each notch or so of the crown: 1 is turned down or away, -1 is up. */
@Composable
fun Modifier.crown(turn: (Int) -> Unit): Modifier {
    val focus = remember { FocusRequester() }
    val step = with(LocalDensity.current) { 32.dp.toPx() }
    val t by rememberUpdatedState(turn)
    val haptic = LocalHapticFeedback.current
    var acc by remember { mutableFloatStateOf(0f) }
    var last by remember { mutableLongStateOf(0) }
    return this.onRotaryScrollEvent { e ->
        if (e.uptimeMillis - last > 400 || acc * e.verticalScrollPixels < 0) acc = 0f
        last = e.uptimeMillis; acc += e.verticalScrollPixels
        while (abs(acc) >= step) { val d = if (acc > 0) 1 else -1; acc -= d * step; haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick); t(d) }
        true
    }.requestFocusOnHierarchyActive().focusRequester(focus).focusable()
}

private class KeySpot(val name: String, val x: Int, val y: Int, val size: Int)

@Composable
fun RemoteScreen(now: Now, nav: Nav) {
    val haptic = LocalHapticFeedback.current
    val s = LocalScale.current * LocalDensity.current.density
    var lit by remember { mutableStateOf("") }
    LaunchedEffect(lit) { if (lit.isNotEmpty()) { delay(140); lit = "" } }
    val key = { k: String -> lit = k; tvLink.key(k) }
    val spots = remember { listOf(KeySpot("up", 0, -70, 48), KeySpot("down", 0, 70, 48), KeySpot("left", -80, 0, 50), KeySpot("right", 80, 0, 50), KeySpot("ok", 0, 0, 78), KeySpot("voice", -59, -59, 42), KeySpot("pp", 59, -59, 42), KeySpot("back", -59, 59, 42), KeySpot("home", 59, 59, 42)) }
    // A tap that lands between two buttons counts for the nearest one.
    Box(Modifier.fillMaxSize().crown { key(if (it > 0) "down" else "up") }.pointerInput(s) {
        detectTapGestures { p ->
            val k = spots.minBy { hypot(p.x - size.width / 2f - it.x * s, p.y - size.height / 2f - it.y * s) - it.size * s / 2 }
            haptic.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            if (k.name == "voice") nav.open(Screen.VOICE) else key(k.name)
        }
    }) {
        val playing = now.tv?.play?.let { !it.paused } == true
        RoundKey(stringResource(R.string.up), 0, -70, 48, Ic.up, repeat = true, lit = lit == "up") { key("up") }
        RoundKey(stringResource(R.string.down), 0, 70, 48, Ic.down, repeat = true, lit = lit == "down") { key("down") }
        RoundKey(stringResource(R.string.left), -80, 0, 50, Ic.left, repeat = true, lit = lit == "left") { key("left") }
        RoundKey(stringResource(R.string.right), 80, 0, 50, Ic.right, repeat = true, lit = lit == "right") { key("right") }
        RoundKey(stringResource(R.string.ok_about), 0, 0, 78, text = stringResource(R.string.ok), tone = Tone.ACCENT, hold = { tvLink.key("ok", true) }, lit = lit == "ok") { key("ok") }
        RoundKey(stringResource(R.string.voice), -59, -59, 42, Ic.mic, tone = Tone.PLAIN) { nav.open(Screen.VOICE) }
        RoundKey(stringResource(R.string.play_pause), 59, -59, 42, if (playing) Ic.pause else Ic.play, tone = Tone.PLAIN, lit = lit == "pp") { key("pp") }
        RoundKey(stringResource(R.string.back), -59, 59, 42, Ic.back, tone = Tone.PLAIN, lit = lit == "back") { key("back") }
        RoundKey(stringResource(R.string.home), 59, 59, 42, Ic.home, tone = Tone.PLAIN, lit = lit == "home") { key("home") }
        if (now.status != Status.ON) Dots()
    }
}

/** Still connecting, over a screen that is already there. */
@Composable
private fun Dots() = Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.fillMaxSize().padding(1.dp), strokeWidth = 3.dp, colors = ringColors()) }

fun clock(ms: Long): String { val t = (ms / 1000).coerceAtLeast(0); val h = t / 3600; val m = t / 60 % 60; val x = "%02d".format(t % 60); return if (h > 0) "$h:${"%02d".format(m)}:$x" else "$m:$x" }
fun Sound.amount(off: String) = if (muted) off else if (mode == "app") "${(share * 100).toInt()}%" else "$level"
@Composable fun Sound.label() = stringResource(if (mode == "app") R.string.app_volume else R.string.volume)

@Composable
internal fun Ring(share: Float, from: Float, span: Float, width: Float, color: Color, under: Color) = Canvas(Modifier.fillMaxSize()) {
    val w = width.dp.toPx(); val pad = w / 2 + 2.dp.toPx(); val box = Size(size.width - pad * 2, size.height - pad * 2); val st = Stroke(w, cap = StrokeCap.Round)
    drawArc(under, from, span, false, Offset(pad, pad), box, style = st)
    if (share > .002f) drawArc(color, from, span * share.coerceIn(0f, 1f), false, Offset(pad, pad), box, style = st)
}

@Composable
fun NowScreen(now: Now, nav: Nav, /** Set while the phone has music of its own. */ toPhone: (() -> Unit)? = null) {
    val p = now.tv?.play
    if (p == null) return Message(Ic.tv, stringResource(R.string.nothing_on), stringResource(R.string.nothing_on_about), stringResource(R.string.pick) to { nav.page(PICKS) })
    val sound = now.tv.sound; val live = p.kind == "live"; val sc = LocalScale.current
    var turned by remember { mutableIntStateOf(0) }
    LaunchedEffect(turned) { if (turned > 0) { delay(1_600); turned = 0 } }
    val pos by produceState(p.positionAt(now.at, android.os.SystemClock.elapsedRealtime()), now.at, p) {
        while (true) { value = p.positionAt(now.at, android.os.SystemClock.elapsedRealtime()); if (p.paused) break; delay(1_000 - value % 1_000) }
    }
    Box(Modifier.fillMaxSize().crown { if (sound.mode == "none") nav.open(Screen.VOLUME) else { turned++; tvLink.volume(-it) } }) {
        val art = picture(p.art, 456); val game = p.game?.takeIf { it.sides.size == 2 }
        if (game != null) GameNow(game, p.channel, nav)
        else if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = .62f)
        else Box(Modifier.fillMaxSize().background((hex(p.color) ?: Color(0xFF2A2D33)).let { Brush.radialGradient(listOf(it, it.copy(alpha = .3f).compositeOver(Color.Black))) }))
        if (game == null) Box(Modifier.fillMaxSize().background(Brush.radialGradient(0f to Color.Black.copy(alpha = .66f), .4f to Color.Black.copy(alpha = .66f), .72f to Color.Black.copy(alpha = .5f), 1f to Color.Black.copy(alpha = .8f))))
        if (turned > 0) Ring(sound.share, -45f, 90f, 6f, Color.White, Color.White.copy(alpha = .28f))
        else if (p.length > 0 && game == null) Ring(pos / p.length.toFloat(), 118f, 304f, 4f, LocalLook.current.accent, Color.White.copy(alpha = .22f))
        if (game == null) Column(Modifier.align(Alignment.TopCenter).padding(top = 25.s).fillMaxWidth(.66f).height(59.s), Arrangement.Bottom, Alignment.CenterHorizontally) {
            if (live && art == null) { Logo(p.channel.ifBlank { p.title }, p.logo, p.color, 22.s); Spacer(Modifier.height(1.dp)) }
            T(p.title, (15.5f * sc).sp, weight = FontWeight.SemiBold, lines = if (live && art == null) 1 else 2)
            T(if (p.loading) stringResource(R.string.starting) else if (live) p.channel else p.sub, (12.5f * sc).sp, Muted)
        }
        when (p.kind) {
            "live" -> { RoundKey(stringResource(R.string.channel_down), -66, 8, 50, Ic.down) { tvLink.send(Channel(-1)) }; RoundKey(stringResource(R.string.channel_up), 66, 8, 50, Ic.up) { tvLink.send(Channel(1)) } }
            "music" -> { RoundKey(stringResource(R.string.song_before), -66, 8, 50, Ic.prev) { tvLink.send(Song(-1)) }; RoundKey(stringResource(R.string.song_next), 66, 8, 50, Ic.next) { tvLink.send(Song(1)) } }
            else -> { RoundKey(stringResource(R.string.back10), -66, 8, 50, Ic.rew, repeat = true, inside = "10", iconSize = 28) { tvLink.key("rew") }; RoundKey(stringResource(R.string.on10), 66, 8, 50, Ic.ff, repeat = true, inside = "10", iconSize = 28) { tvLink.key("ff") } }
        }
        RoundKey(stringResource(if (p.paused) R.string.play else R.string.pause), 0, 8, 64, if (p.paused) Ic.play else Ic.pause, tone = Tone.ACCENT, iconSize = 28) { tvLink.key("pp") }
        if (toPhone != null) RoundKey(stringResource(R.string.show_phone), -31, 60, 44, Ic.phone, tone = Tone.PLAIN, tap = toPhone)
        else RoundKey(stringResource(R.string.remote), -31, 60, 44, Ic.remote, tone = Tone.PLAIN) { nav.page(REMOTE) }
        RoundKey(stringResource(R.string.more), 31, 60, 44, Ic.more, tone = Tone.PLAIN) { nav.open(Screen.MORE) }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 17.s)) {
            val off = stringResource(R.string.volume_off)
            if (turned > 0) T("${sound.label()} ${sound.amount(off)}", 12.sp, Color.White)
            else if (sound.low) Row(Modifier.clip(RoundedCornerShape(14.dp)).background(Warn).clickable { nav.open(Screen.VOLUME) }.padding(horizontal = 10.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Ic.warn, null, Modifier.size(14.dp), tint = OnWarn); Spacer(Modifier.width(4.dp)); T(stringResource(R.string.volume_low, sound.amount(off)), 12.sp, OnWarn, FontWeight.SemiBold)
            } else if (game == null) T(left(p, pos), 12.sp, Muted)
        }
        if (now.status != Status.ON) Dots()
    }
}

@Composable
private fun left(p: Playing, pos: Long): String = when {
    p.length <= 0 -> if (p.kind == "live") stringResource(R.string.live) else clock(pos)
    p.kind == "live" -> ((p.length - pos + 59_999) / 60_000).toInt().let { pluralStringResource(R.plurals.min_left, it, it) }
    else -> stringResource(R.string.time_left, clock(p.length - pos))
}

@Composable
fun PicksScreen(now: Now, nav: Nav) {
    val on = now.tv?.play?.id
    val start = { i: Item -> tvLink.play(i.id); nav.page(NOW) }
    val resume = stringResource(R.string.resume); val favorites = stringResource(R.string.favorites); val more = stringResource(R.string.more)
    Lines {
        if (now.picks.resume.isNotEmpty()) { item { Heading(resume) }; items(now.picks.resume.size, { "r$it" + now.picks.resume[it].id }) { n -> val i = now.picks.resume[n]; Thing(i, i.id == on) { start(i) } } }
        if (now.picks.channels.isNotEmpty()) { item { Heading(favorites) }; items(now.picks.channels.size, { "c$it" + now.picks.channels[it].id }) { n -> val i = now.picks.channels[n]; Thing(i, i.id == on) { start(i) } } }
        item { Heading(more) }
        item { Line(stringResource(R.string.open_guide), stringResource(R.string.on_tv), icon = Ic.guide) { tvLink.key("guide"); nav.page(REMOTE) } }
    }
}

@Composable
fun MoreScreen(now: Now, nav: Nav) {
    val tv = now.tv; val p = tv?.play
    if (p == null) { LaunchedEffect(Unit) { nav.back() }; return }
    var list by remember { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler(list != null) { list = null }
    val choices = if (list == "audio") p.audio else p.subtitles
    if (list != null) return Lines {
        item { Heading(stringResource(if (list == "audio") R.string.audio else R.string.subtitles)) }
        items(choices.size) { n -> val c = choices[n]; Line(c.name, on = c.on, icon = if (c.on) Ic.check else if (list == "audio") Ic.audio else Ic.sub) { tvLink.track(list!!, c); list = null } }
    }
    Lines {
        item { Heading(p.title) }
        if (tv.panes.isNotEmpty()) item { Line(stringResource(R.string.multiview), stringResource(R.string.multiview_about), icon = Ic.grid) { nav.open(Screen.MULTI) } }
        if (p.next.isNotBlank()) item { Line(stringResource(R.string.next_episode), p.next, icon = Ic.next) { tvLink.send(NextEpisode); nav.page(NOW) } }
        if (p.subtitles.isNotEmpty()) item { Line(stringResource(R.string.subtitles), p.subtitles.firstOrNull { it.on }?.name ?: stringResource(R.string.off), icon = Ic.sub) { list = "subtitles" } }
        if (p.audio.isNotEmpty()) item { Line(stringResource(R.string.audio), p.audio.firstOrNull { it.on }?.name.orEmpty(), icon = Ic.audio) { list = "audio" } }
        item { val s = tv.sound; Line(s.label(), if (s.mode == "none") stringResource(R.string.tv_remote_short) else s.amount(stringResource(R.string.off)), icon = Ic.sound) { nav.open(Screen.VOLUME) } }
        item { Line(stringResource(R.string.stop), icon = Ic.stop) { tvLink.send(Stop); nav.page(NOW) } }
        item { Line(stringResource(R.string.settings), icon = Ic.tune) { nav.open(Screen.SETTINGS) } }
    }
}

@Composable
fun VolumeScreen(now: Now, nav: Nav) {
    val s = now.tv?.sound ?: Sound()
    if (s.mode == "none") return Message(Ic.sound, stringResource(R.string.tv_remote_only), stringResource(R.string.tv_remote_only_about), stringResource(R.string.ok) to nav.back)
    val sc = LocalScale.current
    Box(Modifier.fillMaxSize().crown { tvLink.volume(-it) }) {
        Ring(s.share, 118f, 304f, 6f, Color.White, Color.White.copy(alpha = .28f))
        Column(Modifier.align(Alignment.TopCenter).padding(top = 28.s), horizontalAlignment = Alignment.CenterHorizontally) {
            T(s.label(), 13.sp, Muted); T(s.amount(stringResource(R.string.off)), (34 * sc).sp, weight = FontWeight.SemiBold)
        }
        RoundKey(stringResource(R.string.quieter), -58, 14, 60, Ic.minus, repeat = true) { tvLink.volume(-1) }
        RoundKey(stringResource(R.string.louder), 58, 14, 60, Ic.plus, repeat = true) { tvLink.volume(1) }
        RoundKey(stringResource(if (s.muted) R.string.sound_on else R.string.mute), if (s.low) -28 else 0, 68, 46, if (s.muted) Ic.sound else Ic.mute, tone = if (s.muted) Tone.ACCENT else Tone.PLAIN) { tvLink.mute() }
        // App volume is Nuvio One's own sound: low is easy to forget, so getting back to full takes one tap.
        if (s.low) RoundKey("100%", 28, 68, 46, text = null, tone = Tone.BUTTON, inside = null, icon = null) { tvLink.full() }
        if (s.low) T("100%", 11.sp, Warn, FontWeight.Bold, modifier = Modifier.align(Alignment.Center).offset(28.s, 68.s))
    }
}

/** How the watch is connected right now, in a few words. */
@Composable
private fun Now.how() = stringResource(when {
    via == Via.PHONE -> R.string.connected_phone; via == Via.WIFI -> R.string.connected_wifi
    status == Status.LET_GO -> R.string.disconnected; status == Status.CONNECTING -> R.string.connecting; else -> R.string.not_connected })

/** Whether the watch and Nuvio One on the phone can reach each other. It looks again every few seconds, and on a tap. */
@Composable
private fun PhoneLine() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val link = remember { com.nuvio.one.wear.link.PhoneTransport(context, store) }
    var known by remember { mutableStateOf(false) }
    var phone by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var look by remember { mutableIntStateOf(0) }
    LaunchedEffect(look) { while (true) { phone = link.phone(); known = true; kotlinx.coroutines.delay(5_000) } }
    val p = phone
    Line(p?.first ?: stringResource(R.string.phone), stringResource(when { !known -> R.string.phone_checking; p == null -> R.string.phone_none; p.second -> R.string.phone_ok; else -> R.string.phone_no_app }), icon = Ic.phone) { known = false; look++ }
}

@Composable
private fun MusicSwitch(name: Int, about: Int, get: () -> Boolean, set: (Boolean) -> Unit) {
    val c = androidx.compose.ui.platform.LocalContext.current
    var on by remember { mutableStateOf(get()) }
    Line(stringResource(name), stringResource(if (on) about else R.string.off), on = on, icon = Ic.music) { on = !on; set(on); com.nuvio.one.wear.WristMusic.refresh(c) }
}

@Composable
fun SettingsScreen(now: Now, nav: Nav, match: Boolean, search: Boolean = false, setMatch: (Boolean) -> Unit) {
    val tv = store.tv
    val name = now.tv?.name ?: tv?.name
    Lines {
        if (search) { item { Heading(stringResource(R.string.search)) }; item { Line(stringResource(R.string.voice), icon = Ic.mic) { nav.open(Screen.VOICE) } } }
        item { Heading(stringResource(R.string.settings)) }
        if (name != null) item { Line(name, now.how(), icon = Ic.tv) { nav.open(Screen.TV) } }
        else item { Line(stringResource(R.string.not_connected), stringResource(R.string.again), icon = Ic.tv) { tvLink.retry() } }
        item { PhoneLine() }
        item { var on by remember { mutableStateOf(store.gameAlerts) }; Line(stringResource(R.string.game_alerts), stringResource(if (on) R.string.game_alerts_on else R.string.off), on = on, icon = Ic.bell) { on = !on; store.gameAlerts = on; sportsHub.refresh() } }
        item { Heading(stringResource(R.string.music)) }
        item { MusicSwitch(R.string.music_opens, R.string.music_opens_on, { store.musicOpens }) { store.musicOpens = it } }
        item { MusicSwitch(R.string.music_icon, R.string.music_icon_on, { store.musicIcon }) { store.musicIcon = it } }
        item { MusicSwitch(R.string.music_stays, R.string.music_stays_on, { store.musicStays }) { store.musicStays = it } }
        item { Heading(stringResource(R.string.more)) }
        item { Line(stringResource(R.string.match), stringResource(if (match) R.string.on else R.string.off), on = match, icon = Ic.palette) { setMatch(!match) } }
        item { Line(stringResource(R.string.find_tv), stringResource(R.string.find_tv_about), icon = Ic.find) { nav.open(Screen.SETUP) } }
        if (tv != null) item { var first by remember { mutableStateOf(store.phoneFirst) }
            Line(stringResource(R.string.phone_first), if (first) stringResource(R.string.phone_first_on) else stringResource(R.string.phone_first_off, tv.name), on = first, icon = Ic.phone) { first = !first; store.phoneFirst = first; tvLink.restart() } }
        item { T(stringResource(R.string.version, BuildConfig.VERSION_NAME), 12.sp, Muted, modifier = Modifier.padding(top = 6.dp)) }
    }
}

/** The TV this watch is connected to. Disconnect keeps it, Remove forgets it. */
@Composable
fun TvScreen(now: Now, nav: Nav) {
    var sure by remember { mutableStateOf(false) }
    val name = now.tv?.name ?: store.tv?.name ?: return LaunchedEffect(Unit) { nav.back() }
    if (sure) {
        Message(Ic.tv, stringResource(R.string.remove_sure, name), stringResource(R.string.remove_about), stringResource(R.string.remove) to { tvLink.remove() }, stringResource(R.string.cancel) to { sure = false })
        return androidx.activity.compose.BackHandler { sure = false }
    }
    Lines {
        item { Heading(name) }
        item { T(now.how(), 12.5.sp, if (now.via != null) Color(0xFF7FE0A2) else Muted) }
        if (now.status == Status.LET_GO) item { Pill(stringResource(R.string.connect)) { tvLink.connect() } }
        else item { Line(stringResource(R.string.disconnect), icon = Ic.stop) { tvLink.letGo() } }
        if (now.via == null && now.status != Status.LET_GO) item { Line(stringResource(R.string.again), icon = Ic.wifi) { tvLink.retry() } }
        item { Line(stringResource(R.string.remove_tv), icon = Ic.erase) { sure = true } }
        item { Line(stringResource(R.string.find_other), icon = Ic.find) { nav.open(Screen.SETUP) } }
    }
}

@Composable
private fun ringColors() = androidx.wear.compose.material3.ProgressIndicatorDefaults.colors(indicatorColor = LocalLook.current.accent, trackColor = Button)

@Composable
fun Busy(t: String, about: String = "") = Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    CircularProgressIndicator(Modifier.size(38.dp), strokeWidth = 4.dp, colors = ringColors()); Spacer(Modifier.height(10.dp)); T(t, 15.sp, weight = FontWeight.SemiBold, lines = 2); if (about.isNotBlank()) T(about, 12.5.sp, Muted, lines = 2, modifier = Modifier.padding(top = 3.dp))
}
