package com.nuvio.one.wear.ui

import android.app.Activity
import android.app.RemoteInput
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.wear.compose.material3.Icon
import androidx.wear.input.RemoteInputIntentHelper
import com.nuvio.one.wear.R
import com.nuvio.one.wear.link.FoundTv
import com.nuvio.one.wear.link.Now
import com.nuvio.one.wear.link.PairStep
import com.nuvio.one.wear.store
import com.nuvio.one.wear.tvLink
import com.nuvio.one.wear.wifi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay

@Composable
fun VoiceScreen(now: Now, nav: Nav) {
    var said by rememberSaveable { mutableStateOf<String?>(null) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var none by remember { mutableStateOf(false) }
    val heard = { t: String? -> if (!t.isNullOrBlank()) { said = t.trim(); tvLink.find(t.trim()) } }
    val typing = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> heard(r.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence("q")?.toString() }) }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> if (r.resultCode == Activity.RESULT_OK) heard(r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()) }
    val say = stringResource(R.string.say)
    val listen = {
        asked = true
        try {
            speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, say))
        } catch (_: Exception) {
            // No speech app: the watch's own typing, which has a keyboard and usually a microphone.
            try {
                val i = RemoteInputIntentHelper.createActionRemoteInputIntent()
                RemoteInputIntentHelper.putRemoteInputsExtra(i, listOf(RemoteInput.Builder("q").setLabel(say).build())); typing.launch(i)
            } catch (_: Exception) { none = true }
        }
    }
    LaunchedEffect(Unit) { if (!asked) listen() }
    LaunchedEffect(said, now.via) { said?.let { if (now.via != null && now.found?.q != it) tvLink.find(it) } }
    val q = said; val f = now.found?.takeIf { it.q == q }
    var late by remember(q) { mutableStateOf(false) }
    LaunchedEffect(q) { delay(12_000); late = true }
    when {
        none -> Message(Ic.mic, stringResource(R.string.no_voice), main = stringResource(R.string.ok) to nav.back)
        q == null -> Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            Box(Modifier.size(62.dp).clip(CircleShape).background(LocalLook.current.accent).press(stringResource(R.string.voice)) { listen() }, Alignment.Center) { Icon(Ic.mic, null, Modifier.size(28.dp), tint = LocalLook.current.onAccent) }
            Spacer(Modifier.height(12.dp)); T(say, 15.sp, weight = FontWeight.SemiBold, lines = 2, modifier = Modifier.padding(horizontal = 30.dp))
        }
        f == null && !late -> Busy(stringResource(R.string.searching), stringResource(R.string.quoted, q))
        f == null || f.items.isEmpty() -> Message(Ic.find, stringResource(R.string.found_none), stringResource(R.string.found_none_for, q), stringResource(R.string.say_again) to listen)
        else -> Lines {
            item { Heading(stringResource(R.string.quoted, q)) }
            items(f.items.size) { n -> val i = f.items[n]; Thing(i, i.id == now.tv?.play?.id) { tvLink.play(i.id); nav.page(NOW) } }
            item { Line(stringResource(R.string.say_again), icon = Ic.mic) { listen() } }
        }
    }
}

/** Connecting to a TV over Wi-Fi: find it, then the code it shows. */
@Composable
fun SetupScreen(nav: Nav) {
    var round by remember { mutableIntStateOf(0) }
    var tvs by remember { mutableStateOf<List<FoundTv>?>(null) }
    var noWifi by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf<String?>(null) }
    var with by remember { mutableStateOf<FoundTv?>(null) }
    LaunchedEffect(round) {
        tvs = null; noWifi = false
        val l = wifi.find(); noWifi = l == null; tvs = l.orEmpty()
    }
    LaunchedEffect(typed) { typed?.let { a -> val t = wifi.look(a); typed = null; if (t != null) with = t else { typing = false; tvs = emptyList() } } }
    val again = { with = null; typing = false; round++; Unit }
    val list = tvs
    when {
        with != null -> PairScreen(with!!, nav, again)
        typed != null -> Busy(stringResource(R.string.connecting), typed!!)
        typing -> Pad(stringResource(R.string.address), 15, dot = true, wrong = false, start = wifi.beginning) { typed = it }
        // Typing doesn't have to wait for the search.
        list == null -> Message(Ic.find, stringResource(R.string.finding), stringResource(R.string.finding_about), stringResource(R.string.type_address) to { typing = true })
        noWifi -> Message(Ic.wifi, stringResource(R.string.no_wifi), stringResource(R.string.no_wifi_about), stringResource(R.string.look_again) to again)
        list.isEmpty() -> Message(Ic.tv, stringResource(R.string.none_found), stringResource(R.string.none_found_about), stringResource(R.string.look_again) to again, stringResource(R.string.type_address) to { typing = true })
        else -> Lines {
            item { Heading(stringResource(R.string.which_tv)) }
            items(list.size) { n -> Line(list[n].name, list[n].address.substringBefore(':'), icon = Ic.tv) { with = list[n] } }
            item { Line(stringResource(R.string.look_again), icon = Ic.find) { again() } }
            item { Line(stringResource(R.string.type_address), stringResource(R.string.type_address_about), icon = Ic.tune) { typing = true } }
        }
    }
}

@Composable
private fun PairScreen(tv: FoundTv, nav: Nav, again: () -> Unit) {
    val codes = remember(tv) { Channel<String>(Channel.CONFLATED) }
    var step by remember(tv) { mutableStateOf<PairStep?>(null) }
    var sent by remember(tv) { mutableStateOf(false) }
    LaunchedEffect(tv) {
        wifi.pair(tv, codes) { sent = false; step = it }
        (step as? PairStep.Done)?.let { store.tv = it.tv; store.phoneFirst = false; store.letGo = false; tvLink.restart(); delay(1_300); nav.page(REMOTE) }
    }
    when (val s = step) {
        null -> Busy(stringResource(R.string.connecting), tv.name)
        is PairStep.TypeCode -> if (sent) Busy(stringResource(R.string.connecting), tv.name) else Pad(stringResource(if (s.left != null) R.string.code_wrong else R.string.code), 4, dot = false, wrong = s.left != null) { sent = true; codes.trySend(it) }
        is PairStep.Done -> Message(Ic.check, stringResource(R.string.connected_to, s.tv.name))
        is PairStep.Failed -> Message(Ic.tv, stringResource(R.string.pair_failed), stringResource(if (s.wrongCode) R.string.pair_wrong_about else R.string.pair_failed_about), stringResource(R.string.again) to again)
    }
}

/** Numbers that fit a round screen: three, four, four, then the rest. A code is sent when its last digit is in. */
@Composable
private fun Pad(title: String, most: Int, dot: Boolean, wrong: Boolean, start: String = "", done: (String) -> Unit) {
    var t by remember { mutableStateOf(start) }
    val add = { c: String -> if (t.length < most) { t += c; if (!dot && t.length == most) done(t) } }
    Column(Modifier.fillMaxSize().padding(top = 17.s, bottom = 7.s), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
        T(title, 12.5.sp, if (wrong) Warn else Muted, FontWeight.SemiBold, modifier = Modifier.width(130.s).padding(top = 6.dp))
        if (dot) T(t.ifEmpty { "192.168." }, 17.sp, if (t.isEmpty()) Muted.copy(alpha = .5f) else Color.White, FontWeight.SemiBold, modifier = Modifier.height(24.s))
        else Row(Modifier.height(24.s), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { repeat(4) { i -> Box(Modifier.size(19.s, 22.s).clip(RoundedCornerShape(6.dp)).background(Button), Alignment.Center) { T(t.getOrNull(i)?.toString().orEmpty(), 15.sp, weight = FontWeight.Bold) } } }
        for (r in listOf("123", "4567", "890")) Row(horizontalArrangement = Arrangement.spacedBy(5.s)) {
            r.forEach { c -> PadKey(c.toString(), c.toString()) { add(c.toString()) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.s)) {
            PadKey(stringResource(R.string.erase), icon = Ic.erase) { t = t.dropLast(1) }
            if (dot) { PadKey(".", ".") { add(".") }; PadKey(stringResource(R.string.done), icon = Ic.check, main = true) { if (Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(t)) done(t) } }
        }
    }
}

@Composable
private fun PadKey(label: String, text: String? = null, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, main: Boolean = false, tap: () -> Unit) {
    val look = LocalLook.current; var down by remember { mutableStateOf(false) }; val on = down || main
    Box(Modifier.size(43.s, 33.s).clip(RoundedCornerShape(17.dp)).background(if (on) look.accent else Button).press(label, { down = it }, tap = tap), Alignment.Center) {
        if (text != null) T(text, 17.sp, if (on) look.onAccent else Color.White, FontWeight.SemiBold)
        if (icon != null) Icon(icon, null, Modifier.size(20.s), tint = if (on) look.onAccent else Color.White)
    }
}
