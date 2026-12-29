package com.nuvio.tv.core.performance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.data.BackgroundWork
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

private const val SETTLE_MS = 20_000L
private const val CHECK_MS = 200L
private const val QUIET_CHECKS = 15

/**
 * Offers Performance mode once, on a box with little memory or where browsing kept stuttering. It waits for
 * a quiet moment on Home, so it never lands on a press meant for something else or on top of another window.
 */
@Composable
fun PerformanceOffer(onHome: Boolean) {
    val state by DevicePerformance.state.collectAsState()
    val view = LocalView.current
    var showing by remember { mutableStateOf(false) }
    LaunchedEffect(onHome, state.shouldOffer) {
        if (!onHome || !state.shouldOffer) return@LaunchedEffect
        // Home is still filling when it opens; that is no time to ask.
        delay(SETTLE_MS)
        var quiet = 0
        while (quiet < QUIET_CHECKS) {
            delay(CHECK_MS)
            quiet = if (BackgroundWork.remoteInputActive() || !view.hasWindowFocus()) 0 else quiet + 1
        }
        showing = true
        DevicePerformance.markOffered()
    }
    if (showing) {
        PerformanceOfferDialog(
            onAccept = {
                showing = false
                DevicePerformance.setLighter(true)
            },
            onDismiss = { showing = false }
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PerformanceOfferDialog(onAccept: () -> Unit, onDismiss: () -> Unit) {
    val accept = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { accept.requestFocus() } }
    val colors = ButtonDefaults.colors(
        containerColor = NuvioTheme.colors.BackgroundCard,
        contentColor = NuvioTheme.colors.TextPrimary
    )
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.performance_offer_title),
        subtitle = stringResource(R.string.performance_offer_text)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            Button(onClick = onAccept, modifier = Modifier.weight(1f).focusRequester(accept), colors = colors) {
                Text(stringResource(R.string.performance_offer_yes))
            }
            Button(onClick = onDismiss, modifier = Modifier.weight(1f), colors = colors) {
                Text(stringResource(R.string.performance_offer_no))
            }
        }
    }
}
