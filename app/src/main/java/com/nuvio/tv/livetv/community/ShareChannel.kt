package com.nuvio.tv.livetv.community

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.SectionScales
import com.nuvio.tv.franchise.RoadShareJson
import com.nuvio.tv.livetv.data.CustomChannelDef
import com.nuvio.tv.livetv.studio.StudioButton
import com.nuvio.tv.livetv.studio.StudioFocus
import com.nuvio.tv.livetv.studio.StudioHint
import com.nuvio.tv.livetv.studio.StudioIcon
import com.nuvio.tv.livetv.studio.StudioRow
import com.nuvio.tv.livetv.ui.LiveDialog
import com.nuvio.tv.livetv.ui.LiveLookHost
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.TextInputDialog
import com.nuvio.tv.livetv.ui.guideSurface
import com.nuvio.tv.ui.scale.LocalSectionScales
import com.nuvio.tv.ui.scale.SectionScaleHost
import com.nuvio.tv.ui.screens.account.AuthQrSignInScreen
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.launch

private enum class ShareStep { SIGN_IN, ASK, SENDING, SENT }

private val SharedGreen = Color(0xFF8FE0B0)
private val WarningYellow = Color(0xFFF4B13E)

/** A window with a channel's card on the left. */
@Composable
internal fun ShareFrame(onDismiss: () -> Unit, card: ChannelCard, sub: String, use24h: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val factor = LocalSectionScales.current[SectionScales.LIVE_TV]?.uiFactor ?: 1f
    LiveDialog(onDismiss = onDismiss, width = 620.dp * factor, pad = 22.dp) {
        SectionScaleHost(SectionScales.LIVE_TV) {
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(225.dp).clip(RoundedCornerShape(13.dp)).background(guideSurface())) { ChannelCardFace(card, sub, use24h, focused = false) }
                Column(Modifier.weight(1f), content = content)
            }
        }
    }
}

internal fun ChannelPack.card(): ChannelCard {
    val main = slots.sortedWith(compareByDescending<PackSlot> { it.days.size }.thenByDescending { it.atMinute }).firstOrNull()
    return ChannelCard(
        "", name, "", 0, 0, 0L, shuffle, shows, titles.size - shows, videos, titles.take(4).map { it.imdb to it.title },
        main?.let { MainTime(titles.getOrNull(it.title)?.title.orEmpty(), it.atMinute, it.days) }
    )
}

/** Asks whether to share [def], or to update it where it is shared already. */
@Composable
internal fun ShareChannelWindow(def: CustomChannelDef, /** It was only just saved. */ saved: Boolean, vm: CommunityViewModel = hiltViewModel(), onClose: () -> Unit) {
    val (pack, left) = remember(def) { ChannelPack.of(def) }
    val settings by vm.settings.collectAsState()
    val signedIn by vm.signedIn.collectAsState()
    val maker by vm.maker.collectAsState()
    val s = remember { StudioFocus().apply { focusOn("sh-yes") } }
    var step by remember { mutableStateOf(if (signedIn) ShareStep.ASK else ShareStep.SIGN_IN) }
    var error by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf(false) }
    var signing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val failed = stringResource(R.string.community_share_failed)
    val update = remember(def) { vm.isShared(def) }
    LaunchedEffect(signedIn) { if (signedIn && step == ShareStep.SIGN_IN) { step = ShareStep.ASK; s.focusOn("sh-yes") } }
    val dismiss = { if (step != ShareStep.SENDING) onClose() }

    LiveLookHost(settings) {
        if (pack == null) {
            com.nuvio.tv.livetv.studio.StudioDialog(def.name, stringResource(R.string.community_nothing_to_share), onClose) { StudioRow(s, "sh-yes", stringResource(R.string.community_close)) { onClose() } }
            return@LiveLookHost
        }
        val card = remember(pack) { pack.card() }
        ShareFrame(dismiss, card, makeupWords(card.shows, card.movies), settings.use24HourClock) {
            @Composable fun Say(title: Int, line: Int) {
                LiveText(stringResource(title), size = 20.sp, weight = FontWeight.SemiBold, maxLines = 3, lineHeight = 24.sp)
                LiveText(stringResource(line), Modifier.padding(top = 6.dp, bottom = 10.dp), color = NuvioTheme.colors.TextSecondary, size = 14.sp, maxLines = 6)
            }
            if (saved && step != ShareStep.SENT) Row(Modifier.padding(bottom = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioIcon(Icons.Default.Check, SharedGreen, 16.dp)
                LiveText(stringResource(R.string.community_saved), color = SharedGreen, size = 14.sp, weight = FontWeight.SemiBold)
            }
            when (step) {
                ShareStep.SIGN_IN -> {
                    Say(R.string.community_signin_title, R.string.community_signin_line)
                    Buttons {
                        StudioButton(s, "sh-yes", stringResource(R.string.community_signin)) { signing = true }
                        StudioButton(s, "sh-no", stringResource(R.string.community_not_now)) { onClose() }
                    }
                }
                ShareStep.SENT -> {
                    Say(R.string.community_sent, R.string.community_sent_line)
                    Buttons { StudioButton(s, "sh-done", stringResource(R.string.community_done)) { onClose() } }
                }
                else -> {
                    val busy = step == ShareStep.SENDING
                    if (update) Say(R.string.community_update_ask, R.string.community_update_line) else Say(R.string.community_share_ask, R.string.community_share_line)
                    if (left.isNotEmpty()) Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudioIcon(Icons.Default.Warning, WarningYellow, 16.dp)
                        LiveText(pluralStringResource(R.plurals.community_left, left.size, left.size, left.take(5).joinToString(", ") + if (left.size > 5) "\u2026" else ""), color = WarningYellow, size = 12.sp, maxLines = 4)
                    }
                    error?.let { LiveText(it, Modifier.padding(bottom = 8.dp), color = WarningYellow, size = 13.sp, maxLines = 3) }
                    StudioRow(s, "sh-as", stringResource(R.string.community_shown_as), value = maker.ifBlank { stringResource(R.string.community_anonymous) }, opens = true) { if (!busy) naming = true }
                    Buttons {
                        StudioButton(s, "sh-yes", stringResource(if (busy) R.string.community_sending else if (update) R.string.community_update_yes else R.string.community_share_yes)) {
                            if (busy) return@StudioButton
                            step = ShareStep.SENDING
                            error = null
                            scope.launch {
                                val wrong = vm.send(def)
                                // Turned away while still signed in here: signing in again wouldn't open.
                                step = when { wrong == null -> ShareStep.SENT; wrong.isEmpty() && !vm.signedIn.value -> ShareStep.SIGN_IN; else -> ShareStep.ASK }
                                error = wrong?.ifEmpty { failed }
                                s.focusOn(if (wrong == null) "sh-done" else "sh-yes")
                            }
                        }
                        StudioButton(s, "sh-no", stringResource(R.string.community_not_now)) { dismiss() }
                    }
                }
            }
        }
        if (naming) TextInputDialog(
            title = stringResource(R.string.community_shown_as), initial = maker, hint = stringResource(R.string.community_anonymous), confirmLabel = stringResource(R.string.community_done),
            onDismiss = { naming = false; s.focusOn("sh-as") }, onConfirm = { vm.setMaker(it.take(RoadShareJson.MAX_BY)); naming = false; s.focusOn("sh-yes") }
        )
    }
    if (signing) SignInPage(vm) { signing = false; s.focusOn("sh-yes") }
}

@Composable
private fun Buttons(content: @Composable () -> Unit) = Row(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** The usual sign-in page over this one, so nothing here is lost. It goes away once someone is signed in. */
@Composable
internal fun SignInPage(vm: CommunityViewModel, onClose: () -> Unit) {
    val signedIn by vm.signedIn.collectAsState()
    LaunchedEffect(signedIn) { if (signedIn) onClose() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { AuthQrSignInScreen(onBackPress = onClose) }
    }
}
