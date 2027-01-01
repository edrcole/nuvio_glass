package com.nuvio.tv.link.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.nuvio.one.link.LINK_PORT
import com.nuvio.tv.R
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.link.WatchRemote
import com.nuvio.tv.link.WebRemote
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

/** This TV's address, followed for as long as it is shown: the Wi-Fi can come back meanwhile. */
@Composable
internal fun tvAddress(remote: WatchRemote): State<String?> = produceState<String?>(null, remote) {
    while (true) {
        value = remote.address()
        delay(3_000)
    }
}

/** The remote for a phone without the app. [home]: its page goes straight to setting up the Home button. */
@Composable
internal fun WatchQrDialog(remote: WatchRemote, home: Boolean = false, onDismiss: () -> Unit) {
    val offer = remember { remote.offerPage() }
    DisposableEffect(offer) { onDispose { remote.pageClosed(offer) } }
    val before = remember { remote.webJoined.value }
    val joined by remote.webJoined.collectAsStateWithLifecycle()
    LaunchedEffect(joined) { if (joined > before) onDismiss() }
    val address by tvAddress(remote)
    val taken by remote.portTaken.collectAsStateWithLifecycle()
    WatchQr(address.takeIf { !taken }, taken, offer, home, onDismiss)
}

@Composable
internal fun WatchQr(address: String?, taken: Boolean, offer: String, home: Boolean, onDismiss: () -> Unit) {
    val qr = remember(address, offer) {
        address?.let { runCatching { QrCodeGenerator.generate(WebRemote.link(it, offer, home), 440, margin = 2) }.getOrNull() }
    }
    val done = remember { FocusRequester() }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(if (home) R.string.launcher_setup_phone else R.string.watch_web_title), width = 640.dp) {
        LaunchedEffect(Unit) { done.requestFocusAfterFrames() }
        if (qr == null) Line(stringResource(if (taken) R.string.watch_link_taken_help else R.string.iptv_settings_connect_this_tv_to_your_home_wi_fi))
        else Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(qr.asImageBitmap(), stringResource(R.string.iptv_settings_qr_code), Modifier.size(210.dp).testTag("watch_qr"))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Line(stringResource(if (home) R.string.watch_web_home else R.string.watch_web_steps), strong = true)
                Line(stringResource(R.string.watch_web_app))
                Line(stringResource(R.string.watch_web_wifi))
                Text("$address:$LINK_PORT", color = NuvioTheme.colors.TextPrimary, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        SettingsDialogActionButton(stringResource(R.string.action_close), onDismiss, modifier = Modifier.focusRequester(done).testTag("watch_qr_close"))
    }
}

@Composable
private fun Line(text: String, strong: Boolean = false) = Text(
    text, color = if (strong) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary, fontSize = 14.sp, lineHeight = 20.sp
)
