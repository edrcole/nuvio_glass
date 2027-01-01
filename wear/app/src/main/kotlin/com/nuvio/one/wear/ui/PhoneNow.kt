package com.nuvio.one.wear.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import com.nuvio.one.link.Playing
import com.nuvio.one.wear.GameAlerts
import com.nuvio.one.wear.R
import com.nuvio.one.wear.WristMusic
import com.nuvio.one.wear.link.OnPhone
import com.nuvio.one.wear.link.positionAt
import com.nuvio.one.wear.phoneMusic
import com.nuvio.one.wear.store
import kotlinx.coroutines.delay

/** The screen is dimmed because nobody looks at it. */
@Composable
fun dimmed() = LocalAmbientModeManager.current?.currentAmbientMode is AmbientMode.Ambient

/** The song on a dimmed screen, where its page has it. Black as far as possible, and nothing that moves. */
@Composable
fun Still(p: Playing) {
    val sc = LocalScale.current
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.align(Alignment.TopCenter).padding(top = 25.s).fillMaxWidth(.66f).height(59.s), Arrangement.Bottom, Alignment.CenterHorizontally) {
            T(p.title, (15.5f * sc).sp, Color(0xFFB8B8B8), lines = 2)
            T(p.sub, (12.5f * sc).sp, Color(0xFF8A8A8A))
        }
    }
}

/** The music on the phone, over its cover. The crown turns the phone's volume. [toTv] is set while the TV plays something too. */
@Composable
fun PhoneNow(on: OnPhone, nav: Nav, toTv: (() -> Unit)?, /** There is a TV to be the remote of. */ remote: Boolean) {
    val p = on.state.play ?: return
    val sc = LocalScale.current
    var turned by remember { mutableIntStateOf(0) }
    LaunchedEffect(turned) { if (turned > 0) { delay(1_600); turned = 0 } }
    val dim = dimmed()
    val c = LocalContext.current; val may = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { WristMusic.refresh(c) }
    LaunchedEffect(Unit) { if ((store.musicIcon || store.musicStays) && !store.askedNotify && !GameAlerts.canNotify(c) && android.os.Build.VERSION.SDK_INT >= 33) { store.askedNotify = true; may.launch(android.Manifest.permission.POST_NOTIFICATIONS) } }
    val pos by produceState(p.positionAt(on.at, android.os.SystemClock.elapsedRealtime()), on, dim) {
        while (true) { value = p.positionAt(on.at, android.os.SystemClock.elapsedRealtime()); if (p.paused || p.loading || dim) break; delay(1_000 - value % 1_000) }
    }
    Box(Modifier.fillMaxSize().crown { turned++; phoneMusic.volume(-it) }) {
        val art = picture(p.art, 456)
        if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF2A2D33), Color.Black))))
        // Dark enough for white text over any cover, lighter toward the edge so the cover is seen.
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(0f to Color.Black.copy(alpha = .6f), .55f to Color.Black.copy(alpha = .56f), 1f to Color.Black.copy(alpha = .42f))))
        if (turned > 0) Ring(on.state.sound.share, -45f, 90f, 6f, Color.White, Color.White.copy(alpha = .28f))
        else if (p.length > 0) Ring(pos / p.length.toFloat(), 118f, 304f, 4f, LocalLook.current.accent, Color.White.copy(alpha = .28f))
        Column(Modifier.align(Alignment.TopCenter).padding(top = 25.s).fillMaxWidth(.66f).height(59.s), Arrangement.Bottom, Alignment.CenterHorizontally) {
            T(p.title, (15.5f * sc).sp, weight = FontWeight.SemiBold, lines = 2)
            T(p.sub, (12.5f * sc).sp, Color.White.copy(alpha = .85f))
        }
        RoundKey(stringResource(R.string.song_before), -66, 8, 50, Ic.prev) { phoneMusic.skip(-1) }
        RoundKey(stringResource(R.string.song_next), 66, 8, 50, Ic.next) { phoneMusic.skip(1) }
        RoundKey(stringResource(if (p.paused) R.string.play else R.string.pause), 0, 8, 64, if (p.paused) Ic.play else Ic.pause, tone = Tone.ACCENT, iconSize = 28) { phoneMusic.playPause() }
        RoundKey(stringResource(R.string.shuffle), if (toTv != null || remote) -31 else 0, 60, 44, Ic.shuffle, tone = Tone.PLAIN, lit = p.shuffle) { phoneMusic.shuffle() }
        if (toTv != null) RoundKey(stringResource(R.string.show_tv), 31, 60, 44, Ic.tv, tone = Tone.PLAIN, tap = toTv)
        else if (remote) RoundKey(stringResource(R.string.remote), 31, 60, 44, Ic.remote, tone = Tone.PLAIN) { nav.page(REMOTE) }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 17.s)) {
            if (turned > 0) T("${stringResource(R.string.volume)} ${(on.state.sound.share * 100).toInt()}%", 12.sp)
            else T(stringResource(R.string.on_phone), 12.sp, Color.White.copy(alpha = .85f))
        }
    }
}
