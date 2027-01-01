package com.nuvio.tv.kids

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.link.WatchPlayers
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.livetv.ui.LoadingEntryPoint
import com.nuvio.tv.smallwindow.SmallWindow
import com.nuvio.tv.smallwindow.WindowPlay
import com.nuvio.tv.ui.screens.player.setRemotePaused
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay

/** "2 h 15 min" */
@Composable
internal fun kidsLength(minutes: Int): String = when {
    minutes < 60 -> stringResource(R.string.kids_time_min, minutes)
    minutes % 60 == 0 -> stringResource(R.string.kids_time_h, minutes / 60)
    else -> stringResource(R.string.kids_time_h_min, minutes / 60, minutes % 60)
}

internal fun kidsClockTime(minute: Int, use24Hour: Boolean): String {
    val h = minute / 60 % 24
    val m = (minute % 60).toString().padStart(2, '0')
    return if (use24Hour) "${h.toString().padStart(2, '0')}:$m" else "${if (h % 12 == 0) 12 else h % 12}:$m ${if (h < 12) "AM" else "PM"}"
}

@Composable
private fun kidsClockTime(minute: Int): String = kidsClockTime(minute, KidsWatch.use24h.collectAsState().value)

@Composable
private fun kidsLimit(minutes: Int): String = if (minutes == 0) stringResource(R.string.kids_time_none) else kidsLength(minutes)

@Composable
private fun kidsMore(minutes: Int): String = if (minutes == KidsTime.REST) stringResource(R.string.kids_add_rest) else kidsLength(minutes)

/** What is left today, in a few words. */
@Composable
internal fun kidsToday(time: KidsTime, day: KidsDay, now: KidsMoment): String {
    val left = KidsClock.left(time, day, now)
    return when {
        day.free -> stringResource(R.string.kids_free_today)
        left == KidsClock.NO_LIMIT -> stringResource(R.string.kids_none_today)
        KidsClock.closed(time, day, now) -> stringResource(R.string.kids_closed_until, kidsClockTime(KidsClock.opens(time, now).first))
        left == 0 -> stringResource(R.string.kids_up)
        KidsClock.ofHours(time, day, now) < KidsClock.ofLimit(time, day, now) -> stringResource(R.string.kids_can_until, kidsClockTime((now.second + left) / 60))
        else -> stringResource(R.string.kids_left_today, kidsLength(KidsClock.shown(left)))
    }
}

/** The parent's page with a kids profile's limits and its day so far. */
@Composable
internal fun KidsTimes(profile: Int, name: String, time: KidsTime, onDone: () -> Unit, onChange: ((KidsTime) -> KidsTime) -> Unit) {
    val days by KidsWatch.days.collectAsState()
    val moment by KidsWatch.moment.collectAsState()
    val elsewhere by KidsWatch.elsewhere.collectAsState()
    val shared by KidsWatch.shared.collectAsState()
    var more by remember { mutableStateOf(false) }
    LaunchedEffect(profile) {
        while (true) {
            KidsWatch.look()
            KidsWatch.exchange(profile)
            delay(20_000)
        }
    }
    KidsTimesPage(name, time, (days[profile] ?: KidsWatch.day(profile)).at(moment), moment, elsewhere[profile], shared, onDone, { more = true }, onChange)
    if (more) KidsAddDialog(profile) { more = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KidsTimesPage(
    name: String, time: KidsTime, day: KidsDay, moment: KidsMoment, on: KidsOn?, shared: Boolean, onDone: () -> Unit, onAdd: () -> Unit, onChange: ((KidsTime) -> KidsTime) -> Unit
) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 48.dp, vertical = 28.dp)) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { repeat(2) { withFrameNanos { } }; runCatching { first.requestFocus() } }
    val inside = Modifier.padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 8.dp)
    Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        KidsHeading(stringResource(R.string.kids_time_for, name), Modifier.weight(1f))
        KidsButton(stringResource(R.string.kids_done), onClick = onDone)
    }
    KidsNote(stringResource(R.string.kids_time_about, name), Modifier.padding(bottom = 12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        KidsCard(null, Modifier.weight(1f)) {
            KidsRow(stringResource(R.string.kids_time), null, Modifier.focusRequester(first), end = { KidsSwitch(time.limit) }) { onChange { it.copy(limit = !it.limit) } }
            if (time.limit) listOf(false, true).forEach { weekend ->
                KidsNote(stringResource(if (weekend) R.string.kids_weekend else R.string.kids_week), Modifier.padding(start = 14.dp, top = 4.dp))
                FlowRow(inside, Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                    KidsTime.CHOICES.forEach { m -> KidsButton(kidsLimit(m), on = time.minutes(weekend) == m) { onChange { if (weekend) it.copy(weekend = m) else it.copy(week = m) } } }
                }
            }
        }
        KidsCard(null, Modifier.weight(1f)) {
            KidsRow(stringResource(R.string.kids_hours), null, end = { KidsSwitch(time.hours) }) { onChange { it.copy(hours = !it.hours) } }
            if (time.hours) listOf(false, true).forEach { weekend ->
                KidsNote(stringResource(if (weekend) R.string.kids_weekend else R.string.kids_week), Modifier.padding(start = 14.dp, top = 4.dp))
                Column(inside, Arrangement.spacedBy(6.dp)) {
                    KidsHour(stringResource(R.string.kids_from), kidsClockTime(time.from(weekend))) { by -> onChange { it.moved(weekend, true, by) } }
                    KidsHour(stringResource(R.string.kids_until), kidsClockTime(time.until(weekend))) { by -> onChange { it.moved(weekend, false, by) } }
                }
            }
        }
    }
    if (time.any) Box(Modifier.padding(top = 14.dp)) {
        KidsCard(stringResource(R.string.kids_today)) {
            val limit = time.minutes(moment.weekend).takeIf { it > 0 && !day.free }
            val used = kidsLength(day.seconds / 60)
            val line = when {
                limit == null -> stringResource(R.string.kids_used, used)
                day.extra > 0 -> stringResource(R.string.kids_used_extra, used, kidsLength(limit + day.extra), kidsLength(day.extra))
                else -> stringResource(R.string.kids_used_of, used, kidsLength(limit))
            }
            val limited = KidsClock.left(time, day, moment) != KidsClock.NO_LIMIT
            KidsRow(
                kidsToday(time, day, moment), if (on == null) line else line + ". " + stringResource(R.string.kids_watching, on.title, on.where),
                value = if (limited) stringResource(R.string.kids_add) else null
            ) { if (limited) onAdd() }
            if (limit != null) Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(9.dp)).background(KidsLook.Raised)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((day.seconds / 60f / (limit + day.extra)).coerceIn(0f, 1f)).background(Color.White))
            }
            if (!shared) KidsNote(stringResource(R.string.kids_time_here), inside)
        }
    }
}

@Composable
private fun KidsHour(name: String, value: String, onMove: (Int) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
    val earlier = "$name: " + stringResource(R.string.kids_earlier)
    val later = "$name: " + stringResource(R.string.kids_later)
    KidsNote(name, Modifier.width(64.dp))
    KidsButton("−", Modifier.semantics { contentDescription = earlier }) { onMove(-KidsTime.STEP) }
    Text(value, Modifier.width(84.dp), color = KidsLook.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
    KidsButton("+", Modifier.semantics { contentDescription = later }) { onMove(KidsTime.STEP) }
}

/** How long a parent adds. The PIN was asked for before this. */
@Composable
internal fun KidsAddDialog(profile: Int, onDone: () -> Unit) = Dialog(onDone, DialogProperties(usePlatformDefaultWidth = false)) {
    val moment by KidsWatch.moment.collectAsState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { repeat(2) { withFrameNanos { } }; runCatching { first.requestFocus() } }
    Column(Modifier.width(360.dp).background(KidsLook.Card, RoundedCornerShape(20.dp)).padding(22.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(stringResource(R.string.kids_add_title), color = KidsLook.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        KidsNote(kidsToday(KidsProfiles.rules(profile).time, KidsWatch.day(profile).at(moment), moment), Modifier.padding(bottom = 6.dp))
        KidsTime.MORE.forEach { m ->
            KidsRow(
                kidsMore(m), if (m == KidsTime.REST) stringResource(R.string.kids_add_rest_note) else null,
                if (m == KidsTime.MORE.first()) Modifier.focusRequester(first) else Modifier, raised = true
            ) { onDone(); KidsWatch.add(profile, m) }
        }
    }
}

/** Keeps everything that plays paused while the time is up, and lets it go on after. */
private class KidsHold(private val live: LiveTvPlaybackController) {
    private var on = false
    private var video = false
    private var window = false

    /** Asked for again and again: a player can start by itself, or from a phone. */
    fun hold() {
        WatchPlayers.video?.let { v ->
            val s = v.uiState.value
            if (s.isPlaying || s.isBuffering) video = true
            v.setRemotePaused(true)
        }
        // The same as the app leaving the screen: the line is free for another device.
        if (!on || live.player?.playWhenReady == true) live.onAppBackground()
        if (!window && SmallWindow.play is WindowPlay.Video) {
            window = true
            SmallWindow.covers++
        }
        on = true
    }

    fun release(goOn: Boolean) {
        if (!on) return
        on = false
        if (window) SmallWindow.covers--
        window = false
        if (goOn && video) WatchPlayers.video?.setRemotePaused(false)
        video = false
        if (!goOn) live.stop()
        live.onAppForeground()
    }
}

/** Over every page of a kids profile: the end of its time, the word that it is near, and on Home what is left. */
@Composable
internal fun KidsTimeHost(home: Boolean, onSwitch: () -> Unit) {
    val rules by KidsProfiles.active.collectAsState()
    if (!rules.on || !rules.time.any) return
    val context = LocalContext.current
    val over by KidsWatch.over.collectAsState()
    val parent by KidsProfiles.parentHere.collectAsState()
    val stop = over && !parent
    val note by KidsWatch.note.collectAsState()
    var shown by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(note) { note?.let { shown = it; KidsWatch.noted() } }
    LaunchedEffect(shown) { if (shown != null) { delay(6_000); shown = null } }
    val hold = remember { KidsHold(EntryPointAccessors.fromApplication(context.applicationContext, LoadingEntryPoint::class.java).liveTvPlayback()) }
    LaunchedEffect(stop) { if (stop) while (true) { hold.hold(); delay(1_000) } else hold.release(true) }
    // Goes on only when the limit itself was lifted, not when the profile is left.
    DisposableEffect(Unit) { onDispose { hold.release(KidsProfiles.on && !KidsWatch.halted) } }
    if (stop) return KidsTimeUp(onSwitch)
    shown?.let { m ->
        Popup(Alignment.BottomCenter, properties = PopupProperties(focusable = false)) {
            KidsPill(stringResource(R.string.kids_left, stringResource(R.string.kids_time_min, m)), Modifier.padding(bottom = 40.dp), light = true)
        }
    }
    if (home) {
        val days by KidsWatch.days.collectAsState()
        val moment by KidsWatch.moment.collectAsState()
        val day = (days[KidsProfiles.id] ?: KidsDay()).at(moment)
        if (KidsClock.left(rules.time, day, moment) != KidsClock.NO_LIMIT) Popup(Alignment.TopEnd, properties = PopupProperties(focusable = false)) {
            KidsPill(kidsToday(rules.time, day, moment), Modifier.padding(top = 58.dp, end = 35.dp))
        }
    }
}

@Composable
private fun KidsPill(text: String, modifier: Modifier, light: Boolean = false) = Text(
    text, modifier.background(if (light) Color.White else Color(0xCC0D0D0F), RoundedCornerShape(99.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
    color = if (light) Color(0xFF111111) else KidsLook.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1
)

@Composable
private fun KidsTimeUp(onSwitch: () -> Unit) = Dialog({}, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    BackHandler {}
    val rules by KidsProfiles.active.collectAsState()
    val days by KidsWatch.days.collectAsState()
    val moment by KidsWatch.moment.collectAsState()
    val profile = KidsProfiles.id
    var pin by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    // The page with the profiles asks for the PIN when another one is picked.
    KidsTimeUpPage(rules.time, (days[profile] ?: KidsDay()).at(moment), moment, KidsWatch.stopped, onAdd = { pin = true }, onSwitch = onSwitch)
    if (pin) KidsPinDialog(profile, stringResource(R.string.kids_add), onDismiss = { pin = false }) { pin = false; more = true }
    if (more) KidsAddDialog(profile) { more = false }
}

@Composable
internal fun KidsTimeUpPage(time: KidsTime, day: KidsDay, moment: KidsMoment, stopped: Boolean, onAdd: () -> Unit, onSwitch: () -> Unit) = KidsStage {
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { repeat(2) { withFrameNanos { } }; runCatching { first.requestFocus() } }
        val closed = KidsClock.closed(time, day, moment)
        Column(Modifier.widthIn(max = 620.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            val about = if (closed) {
                val (at, tomorrow) = KidsClock.opens(time, moment)
                stringResource(if (tomorrow) R.string.kids_opens_tomorrow else R.string.kids_opens_today, kidsClockTime(at))
            } else stringResource(R.string.kids_up_text, kidsLength(day.seconds / 60))
            Text(stringResource(if (closed) R.string.kids_closed_title else R.string.kids_up_title), color = KidsLook.Text, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(if (stopped) about + " " + stringResource(R.string.kids_up_saved) else about, color = KidsLook.Soft, fontSize = 15.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
            Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
                KidsButton(stringResource(R.string.kids_add), Modifier.focusRequester(first), onClick = onAdd)
                KidsButton(stringResource(R.string.kids_switch_profile), onClick = onSwitch)
            }
            KidsNote(stringResource(R.string.kids_up_pin))
        }
    }
}
