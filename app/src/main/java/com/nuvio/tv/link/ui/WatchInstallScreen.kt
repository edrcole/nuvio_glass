package com.nuvio.tv.link.ui

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.link.install.WatchFailure
import com.nuvio.tv.link.install.WatchInstallState
import com.nuvio.tv.link.install.WatchInstaller
import com.nuvio.tv.link.install.WatchKind
import com.nuvio.tv.link.install.WatchStep
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.theme.NuvioTheme

/** What the pages ask for. */
internal class WatchInstallActions(
    val go: (WatchStep) -> Unit, val pick: (WatchKind) -> Unit, val digit: (Char) -> Unit, val type: (Char) -> Unit,
    val erase: () -> Unit, val useAddress: () -> Unit, val again: () -> Unit, val close: () -> Unit
)

/** Putting the watch app on a Wear OS watch, step by step, over the whole screen. */
@Composable
internal fun WatchInstallDialog(installer: WatchInstaller, onClose: () -> Unit) {
    val state by installer.state.collectAsStateWithLifecycle()
    DisposableEffect(installer) { onDispose { installer.stop() } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        WatchInstallPages(state, remember(installer) {
            WatchInstallActions(installer::go, installer::pick, installer::digit, installer::type, installer::erase, { installer.useAddress() }, installer::again, onClose)
        })
    }
}

@Composable
internal fun WatchInstallPages(s: WatchInstallState, act: WatchInstallActions) {
    val back = {
        when (s.step) {
            WatchStep.DEVELOPER -> act.go(WatchStep.START)
            WatchStep.WIRELESS -> act.go(WatchStep.DEVELOPER)
            WatchStep.SEARCHING, WatchStep.NOT_FOUND, WatchStep.CODE -> act.go(WatchStep.WIRELESS)
            WatchStep.ADDRESS -> act.go(WatchStep.SEARCHING)
            else -> act.close()
        }
    }
    BackHandler(onBack = back)
    val focus = remember(s.step) { FocusRequester() }
    LaunchedEffect(s.step) { focus.requestFocusAfterFrames() }
    Row(
        Modifier.fillMaxSize().background(NuvioTheme.colors.Background).padding(horizontal = 48.dp, vertical = 27.dp)
            .onPreviewKeyEvent {
                val n = it.nativeKeyEvent
                val d = when (n.keyCode) {
                    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> '0' + (n.keyCode - KeyEvent.KEYCODE_0)
                    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> '0' + (n.keyCode - KeyEvent.KEYCODE_NUMPAD_0)
                    else -> null
                }
                if (d == null || s.step != WatchStep.CODE && s.step != WatchStep.ADDRESS) return@onPreviewKeyEvent false
                if (n.action == KeyEvent.ACTION_DOWN) { if (s.step == WatchStep.CODE) act.digit(d) else act.type(d) }
                true
            }.testTag("watch_install_" + s.step.name.lowercase()),
        horizontalArrangement = Arrangement.spacedBy(48.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) { Page(s, act, back, focus) }
        Column(Modifier.width(230.dp), horizontalAlignment = Alignment.CenterHorizontally) { Watch(s) }
    }
}

@Composable
private fun Page(s: WatchInstallState, act: WatchInstallActions, back: () -> Unit, focus: FocusRequester) {
    @Composable fun main(text: Int, onClick: () -> Unit) =
        SettingsDialogActionButton(stringResource(text), onClick, primary = true, modifier = Modifier.focusRequester(focus).testTag("watch_install_main"))
    @Composable fun other(text: Int, first: Boolean = false, onClick: () -> Unit) =
        SettingsDialogActionButton(stringResource(text), onClick, modifier = if (first) Modifier.focusRequester(focus) else Modifier)
    when (s.step) {
        WatchStep.START -> {
            Head(null, R.string.watch_install_start)
            Say(R.string.watch_install_start_help)
            Point(null, R.string.watch_install_needs, R.string.watch_install_needs_help)
            Point(null, R.string.watch_install_time, R.string.watch_install_time_help)
            Buttons { main(R.string.watch_install_go) { act.go(WatchStep.DEVELOPER) }; other(R.string.watch_install_not_now) { act.close() } }
        }
        WatchStep.DEVELOPER -> {
            Head(1, R.string.watch_install_dev)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WatchKind.entries.forEach { k -> SettingsDialogActionButton(stringResource(k.title()), { act.pick(k) }, primary = k == s.kind) }
            }
            Point(1, stringResource(R.string.watch_install_open, stringResource(s.kind.where())))
            Point(2, stringResource(R.string.watch_install_tap, stringResource(s.kind.what())), stringResource(R.string.watch_install_tap_help))
            Buttons { main(R.string.watch_install_next) { act.go(WatchStep.WIRELESS) }; other(R.string.watch_install_back, onClick = back) }
        }
        WatchStep.WIRELESS -> {
            Head(2, R.string.watch_install_wifi)
            Point(1, R.string.watch_install_wifi_1, R.string.watch_install_wifi_1_help)
            Point(2, R.string.watch_install_wifi_2, null)
            Point(3, R.string.watch_install_wifi_3, R.string.watch_install_wifi_3_help)
            Point(4, R.string.watch_install_wifi_4, R.string.watch_install_wifi_4_help)
            Buttons { main(R.string.watch_install_shows) { act.go(WatchStep.SEARCHING) }; other(R.string.watch_install_back, onClick = back) }
        }
        WatchStep.SEARCHING -> {
            Head(3, R.string.watch_install_search)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = NuvioTheme.colors.Secondary)
                Say(R.string.watch_install_searching)
            }
            Say(R.string.watch_install_search_help)
            Buttons { other(R.string.watch_install_type, first = true) { act.go(WatchStep.ADDRESS) }; other(R.string.watch_install_back, onClick = back) }
        }
        WatchStep.NOT_FOUND -> {
            Head(3, R.string.watch_install_none)
            Point(null, R.string.watch_install_none_1, R.string.watch_install_none_1_help)
            Point(null, R.string.watch_install_none_2, R.string.watch_install_none_2_help)
            Point(null, R.string.watch_install_none_3, R.string.watch_install_none_3_help)
            Buttons { main(R.string.watch_install_search_again) { act.go(WatchStep.SEARCHING) }; other(R.string.watch_install_type) { act.go(WatchStep.ADDRESS) } }
        }
        WatchStep.CODE -> {
            Head(3, R.string.watch_install_code)
            if (s.wrongCode) Text(
                stringResource(R.string.watch_install_wrong), Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("watch_install_wrong"),
                color = NuvioTheme.colors.Error, fontSize = 15.sp, lineHeight = 21.sp
            ) else Say(R.string.watch_install_code_help)
            LeftToRight {
                Row(
                    Modifier.clearAndSetSemantics { contentDescription = s.code.toList().joinToString(" ") }.testTag("watch_install_digits"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    repeat(WatchInstaller.CODE_LENGTH) { i ->
                        val edge = when { s.wrongCode -> NuvioTheme.colors.Error; i == s.code.length -> NuvioTheme.colors.Secondary; else -> Color.Transparent }
                        Box(
                            Modifier.size(44.dp, 54.dp).background(NuvioTheme.colors.BackgroundCard, RoundedCornerShape(10.dp)).border(2.dp, edge, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) { Words(s.code.getOrNull(i)?.toString().orEmpty(), 28.sp, bold = true) }
                    }
                }
                Pad("1234567890", focus, act.digit, act.erase)
            }
            Buttons { other(R.string.watch_install_back, onClick = back) }
        }
        WatchStep.ADDRESS -> {
            Head(3, R.string.watch_install_type_title)
            Say(R.string.watch_install_type_help)
            LeftToRight {
                Box(
                    Modifier.width(330.dp).height(46.dp).background(NuvioTheme.colors.BackgroundCard, RoundedCornerShape(10.dp)).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart
                ) { Words(s.address.ifEmpty { "192.168.1.42:37615" }, 22.sp, bold = s.address.isNotEmpty(), dim = s.address.isEmpty()) }
                Pad("1234567890.:", focus, act.type, act.erase)
            }
            Buttons {
                SettingsDialogActionButton(
                    stringResource(R.string.watch_install_next), act.useAddress, primary = true,
                    enabled = WatchInstaller.parseAddress(s.address) != null, modifier = Modifier.testTag("watch_install_address_next")
                )
                other(R.string.watch_install_back, onClick = back)
            }
        }
        WatchStep.INSTALLING -> {
            Head(null, when { s.progress < 0.4f -> R.string.watch_install_get; s.progress < 0.9f -> R.string.watch_install_send; else -> R.string.watch_install_put })
            Box(Modifier.fillMaxWidth(0.8f).height(6.dp).clip(CircleShape).background(NuvioTheme.colors.BackgroundCard)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(s.progress.coerceIn(0.02f, 1f)).background(NuvioTheme.colors.Secondary))
            }
            Say(R.string.watch_install_keep_close)
            Buttons { other(R.string.watch_install_cancel, first = true) { act.close() } }
        }
        WatchStep.FAILED -> {
            Head(null, R.string.watch_install_failed)
            Say(
                when (s.failure) {
                    WatchFailure.NO_FILE -> R.string.watch_install_fail_none
                    WatchFailure.DOWNLOAD -> R.string.watch_install_fail_download
                    WatchFailure.OTHER_BUILD -> R.string.watch_install_fail_other
                    WatchFailure.NOT_SUPPORTED -> R.string.watch_install_fail_old
                    WatchFailure.REFUSED -> R.string.watch_install_fail_refused
                    else -> R.string.watch_install_fail_gone
                }
            )
            Buttons { main(R.string.watch_install_retry) { act.again() }; other(R.string.watch_install_close) { act.close() } }
        }
        WatchStep.DONE -> {
            Head(null, if (s.updating) R.string.watch_install_updated else R.string.watch_install_done)
            if (!s.updating) Say(if (s.linked) R.string.watch_install_done_linked else R.string.watch_install_done_open)
            Point(null, R.string.watch_install_off, R.string.watch_install_off_help)
            Buttons { main(R.string.watch_install_finish) { act.close() } }
        }
    }
}

private fun WatchKind.title() = when (this) { WatchKind.PIXEL -> R.string.watch_install_pixel; WatchKind.GALAXY -> R.string.watch_install_galaxy; WatchKind.OTHER -> R.string.watch_install_other }
private fun WatchKind.where() = when (this) { WatchKind.PIXEL -> R.string.watch_install_pixel_where; WatchKind.GALAXY -> R.string.watch_install_galaxy_where; WatchKind.OTHER -> R.string.watch_install_other_where }
private fun WatchKind.what() = if (this == WatchKind.GALAXY) R.string.watch_install_software else R.string.watch_install_build

@Composable
private fun LeftToRight(content: @Composable () -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

@Composable
private fun Words(text: String, size: TextUnit, bold: Boolean = false, dim: Boolean = false, align: TextAlign? = null) = Text(
    text, color = if (dim) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextPrimary, fontSize = size, lineHeight = size * 1.35f,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = align
)

@Composable
private fun Head(step: Int?, title: Int) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    if (step != null) Words(stringResource(R.string.watch_install_step, step, 3), 13.sp, dim = true)
    Words(stringResource(title), 28.sp, bold = true)
}

@Composable
private fun Say(text: Int) = Words(stringResource(text), 15.sp, dim = true)

@Composable
private fun Point(number: Int?, title: Int, help: Int?) = Point(number, stringResource(title), help?.let { stringResource(it) })

@Composable
private fun Point(number: Int?, title: String, help: String? = null) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    if (number != null) Box(Modifier.size(24.dp).background(NuvioTheme.colors.BackgroundCard, CircleShape), contentAlignment = Alignment.Center) { Words("$number", 13.sp, bold = true) }
    Column {
        Words(title, 16.sp, bold = true)
        if (help != null) Words(help, 13.sp, dim = true)
    }
}

@Composable
private fun Buttons(content: @Composable RowScope.() -> Unit) = Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)

/** The keys in rows of six, with Erase at the end. */
@Composable
private fun Pad(keys: String, focus: FocusRequester, press: (Char) -> Unit, erase: () -> Unit) = Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val rows = keys.toList().chunked(6)
    rows.forEachIndexed { r, row ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEachIndexed { i, c ->
                SettingsDialogActionButton("$c", { press(c) }, modifier = (if (r == 0 && i == 0) Modifier.focusRequester(focus) else Modifier).testTag("watch_key_$c"))
            }
            if (r == rows.lastIndex) SettingsDialogActionButton(stringResource(R.string.watch_install_erase), erase)
        }
    }
}

/** The watch with what it shows at this step. */
@Composable
private fun Watch(s: WatchInstallState) {
    val name = stringResource(R.string.app_name)
    val face: List<Pair<String, Boolean>> = when (s.step) {
        WatchStep.DEVELOPER -> listOf(stringResource(s.kind.what()) to true)
        WatchStep.WIRELESS -> listOf(
            stringResource(R.string.watch_install_face_adb) to false, stringResource(R.string.watch_install_face_wifi) to false, stringResource(R.string.watch_install_face_pair) to true
        )
        WatchStep.SEARCHING, WatchStep.NOT_FOUND, WatchStep.CODE, WatchStep.ADDRESS -> listOf(
            stringResource(R.string.watch_install_face_code) to false, "482913" to true, "192.168.1.42:37615" to false
        )
        else -> listOf(name to true)
    }
    Column(
        Modifier.size(200.dp).background(Color.Black, CircleShape).border(8.dp, NuvioTheme.colors.BackgroundCard, CircleShape).padding(26.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically)
    ) {
        face.forEach { (text, main) ->
            if (main) Box(Modifier.background(NuvioTheme.colors.Secondary, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 7.dp)) {
                Text(text, color = NuvioTheme.colors.OnSecondary, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            } else Text(text, color = Color(0xFFC9CBD2), fontSize = 11.sp, lineHeight = 15.sp, textAlign = TextAlign.Center)
        }
    }
    Spacer(Modifier.height(12.dp))
    Words(
        stringResource(if (s.step in listOf(WatchStep.SEARCHING, WatchStep.NOT_FOUND, WatchStep.CODE, WatchStep.ADDRESS)) R.string.watch_install_example else R.string.watch_install_shown),
        12.sp, dim = true, align = TextAlign.Center
    )
}
