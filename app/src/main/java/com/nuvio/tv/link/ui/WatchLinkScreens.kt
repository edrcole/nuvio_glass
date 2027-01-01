package com.nuvio.tv.link.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.one.link.TvDoor
import com.nuvio.tv.R
import com.nuvio.tv.link.PairingAsk
import com.nuvio.tv.link.WatchRemote
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

/** What a phone or watch puts on the TV's screen while it connects, over whatever is there. */
@Composable
fun WatchLinkScreens(remote: WatchRemote) {
    val ask by remote.ask.collectAsStateWithLifecycle()
    val paired by remote.justPaired.collectAsStateWithLifecycle()
    ask?.let { WatchCodeDialog(it, remote::refuse) }
    paired?.let { name ->
        LaunchedEffect(name) {
            delay(4_000)
            remote.pairedShown()
        }
        Popup(alignment = Alignment.TopEnd) { WatchPairedNotice(name) }
    }
}

@Composable
internal fun WatchCodeDialog(ask: PairingAsk, onRefuse: () -> Unit) {
    NuvioDialog(
        onDismiss = onRefuse,
        title = stringResource(R.string.watch_link_ask, ask.name),
        width = 430.dp,
        titleTextAlign = TextAlign.Center,
        usePlatformDefaultWidth = false
    ) { WatchCode(ask, onRefuse) }
}

@Composable
private fun WatchCode(ask: PairingAsk, onRefuse: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocusAfterFrames() }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(R.string.watch_link_enter), color = NuvioTheme.colors.TextSecondary,
            fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center
        )
        // Digits read left to right in every language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                Modifier.padding(top = 18.dp, bottom = 8.dp).testTag("watch_code")
                    .clearAndSetSemantics { contentDescription = ask.code.toList().joinToString(" ") },
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                ask.code.forEach { digit ->
                    Box(
                        Modifier.size(62.dp, 78.dp).background(NuvioTheme.colors.BackgroundCard, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("$digit", color = NuvioTheme.colors.TextPrimary, fontSize = 48.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Box(Modifier.heightIn(min = 24.dp), contentAlignment = Alignment.Center) {
            if (ask.triesLeft < TvDoor.TRIES) Text(
                stringResource(R.string.watch_link_wrong, ask.triesLeft),
                Modifier.testTag("watch_wrong").semantics { liveRegion = LiveRegionMode.Polite },
                color = NuvioTheme.colors.Error, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center
            )
        }
        SettingsDialogActionButton(
            text = stringResource(R.string.watch_link_refuse), onClick = onRefuse,
            modifier = Modifier.padding(top = 12.dp).focusRequester(focus).testTag("watch_refuse")
        )
    }
}

@Composable
internal fun WatchPairedNotice(name: String) {
    Row(
        Modifier.padding(top = 27.dp, end = 30.dp, start = 30.dp).widthIn(max = 420.dp)
            .background(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(13.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag("watch_paired"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Default.SettingsRemote, null, Modifier.size(22.dp), tint = NuvioTheme.colors.Secondary)
        Column {
            Text(
                stringResource(R.string.watch_link_done, name), color = NuvioTheme.colors.TextPrimary, fontSize = 14.sp,
                lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(stringResource(R.string.watch_link_done_help), color = NuvioTheme.colors.TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}
