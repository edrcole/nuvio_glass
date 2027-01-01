package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.discord.DiscordChoices
import com.nuvio.tv.discord.DiscordPresence
import com.nuvio.tv.domain.model.AppIconOption
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class DiscordSettingsViewModel @Inject internal constructor(internal val discord: DiscordPresence) : ViewModel()

/** Settings › Integrations › Discord. */
@Composable
fun DiscordSettingsContent(initialFocusRequester: FocusRequester? = null, viewModel: DiscordSettingsViewModel = hiltViewModel()) {
    val discord = viewModel.discord
    val state by discord.state.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf(false) }
    DisposableEffect(discord) { onDispose { discord.stopConnecting() } }
    DiscordRows(state, initialFocusRequester, onConnect = discord::connect, onDisconnect = { leaving = true }, onChoose = discord::choose)
    if (state.asking) DiscordCodeDialog(state, onRetry = discord::connect, onDismiss = discord::stopConnecting)
    if (leaving) DiscordLeaveDialog(onLeave = { leaving = false; discord.disconnect() }, onStay = { leaving = false })
}

@Composable
internal fun DiscordRows(
    state: DiscordPresence.State, first: FocusRequester?, onConnect: () -> Unit, onDisconnect: () -> Unit, onChoose: ((DiscordChoices) -> DiscordChoices) -> Unit
) = Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
    SettingsDetailHeader(title = "Discord", subtitle = stringResource(R.string.discord_help))
    SettingsGroupCard(modifier = Modifier.fillMaxWidth().weight(1f)) {
        val start = if (first != null) Modifier.focusRequester(first) else Modifier
        val c = state.choices
        SettingsPageList(
            state = rememberLazyListState(), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = NuvioTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!state.connected) {
                item(key = "discord_connect") {
                    SettingsActionRow(stringResource(R.string.discord_connect), stringResource(R.string.discord_connect_help), onClick = onConnect, modifier = start.testTag("discord_connect"))
                }
                return@SettingsPageList
            }
            item(key = "discord_account") {
                SettingsActionRow(
                    if (state.name.isEmpty()) stringResource(R.string.discord_connected) else stringResource(R.string.discord_connected_as, state.name),
                    stringResource(R.string.discord_disconnect_help), onClick = onDisconnect, modifier = start.testTag("discord_account")
                )
            }
            item(key = "discord_all") {
                SettingsToggleRow(stringResource(R.string.discord_show), stringResource(R.string.discord_show_help), c.all, { onChoose { it.copy(all = !it.all) } }, Modifier.testTag("discord_all"))
            }
            fun switch(key: String, title: Int, help: Int?, on: Boolean, change: (DiscordChoices) -> DiscordChoices) = item(key = "discord_$key") {
                SettingsToggleRow(stringResource(title), help?.let { stringResource(it) }, on, { onChoose(change) }, Modifier.testTag("discord_$key"), enabled = c.all)
            }
            switch("movies", R.string.discord_movies, null, c.movies) { it.copy(movies = !it.movies) }
            switch("live", R.string.iptv_settings_live_tv, null, c.live) { it.copy(live = !it.live) }
            switch("tube", R.string.discord_onetube, null, c.tube) { it.copy(tube = !it.tube) }
            switch("music", R.string.music_nav_label, null, c.music) { it.copy(music = !it.music) }
            switch("browsing", R.string.discord_browsing_title, R.string.discord_browsing_help, c.browsing) { it.copy(browsing = !it.browsing) }
            switch("picture", R.string.discord_picture, R.string.discord_picture_help, c.picture) { it.copy(picture = !it.picture) }
            item(key = "discord_logo") { LogoRow(c, onChoose) }
            switch("time", R.string.discord_time, null, c.time) { it.copy(time = !it.time) }
            switch("paused", R.string.discord_hide_paused, null, c.hidePaused) { it.copy(hidePaused = !it.hidePaused) }
            switch("button", R.string.discord_button, R.string.discord_button_help, c.button) { it.copy(button = !it.button) }
        }
    }
}

@Composable
private fun LogoRow(c: DiscordChoices, onChoose: ((DiscordChoices) -> DiscordChoices) -> Unit) {
    val match = stringResource(R.string.discord_logo_match)
    val options = listOf(SettingsPickerOption("", match, stringResource(R.string.discord_logo_match_help))) +
        AppIconOption.entries.map { SettingsPickerOption(it.name, it.localizedName()) }
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(
        stringResource(R.string.discord_logo), stringResource(R.string.discord_logo_help), options.firstOrNull { it.value == c.logo }?.title ?: match,
        onClick = { open = true }, modifier = Modifier.testTag("discord_logo"), enabled = c.all
    )
    if (open) SettingsSingleChoiceDialog(
        title = stringResource(R.string.discord_logo), subtitle = stringResource(R.string.discord_logo_help), options = options, selectedValue = c.logo,
        onOptionSelected = { picked -> onChoose { it.copy(logo = picked) }; open = false }, onDismiss = { open = false }
    )
}

@Composable
internal fun DiscordCodeDialog(state: DiscordPresence.State, onRetry: () -> Unit, onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(state.failed) { focus.requestFocusAfterFrames() }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.discord_connect), width = 560.dp) {
        val code = state.code
        when {
            state.failed -> ServerSignInStatus(stringResource(R.string.discord_failed), error = true)
            code == null -> ServerSignInStatus(stringResource(R.string.discord_getting_code), loading = true)
            else -> ServerSignInCode(
                instructions = stringResource(R.string.discord_scan), link = code.link, code = code.code, page = stringResource(R.string.discord_type_code, "discord.com/activate"),
                waiting = stringResource(R.string.discord_waiting)
            )
        }
        SettingsDialogActionRow {
            SettingsDialogActionButton(stringResource(R.string.action_cancel), onDismiss, modifier = if (state.failed) Modifier else Modifier.focusRequester(focus))
            if (state.failed) SettingsDialogActionButton(stringResource(R.string.action_retry), onRetry, modifier = Modifier.focusRequester(focus), primary = true)
        }
    }
}

@Composable
private fun DiscordLeaveDialog(onLeave: () -> Unit, onStay: () -> Unit) {
    val stay = remember { FocusRequester() }
    LaunchedEffect(Unit) { stay.requestFocusAfterFrames() }
    NuvioDialog(onDismiss = onStay, title = stringResource(R.string.discord_leave_title), subtitle = stringResource(R.string.discord_leave_text), compact = true) {
        SettingsDialogActionRow {
            SettingsDialogActionButton(stringResource(R.string.action_cancel), onStay, modifier = Modifier.focusRequester(stay))
            SettingsDialogActionButton(stringResource(R.string.trakt_disconnect), onLeave, modifier = Modifier.testTag("discord_leave"))
        }
    }
}
