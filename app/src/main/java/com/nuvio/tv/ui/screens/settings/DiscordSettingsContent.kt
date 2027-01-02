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
import androidx.compose.ui.platform.LocalContext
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
import kotlinx.coroutines.delay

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
            item(key = "discord_break") { BreakRow(c, onChoose) }
            fun switch(key: String, title: Int, help: Int?, on: Boolean, change: (DiscordChoices) -> DiscordChoices) = item(key = "discord_$key") {
                SettingsToggleRow(stringResource(title), help?.let { stringResource(it) }, on, { onChoose(change) }, Modifier.testTag("discord_$key"), enabled = c.all)
            }
            switch("movies", R.string.discord_movies, null, c.movies) { it.copy(movies = !it.movies) }
            switch("live", R.string.iptv_settings_live_tv, null, c.live) { it.copy(live = !it.live) }
            switch("tube", R.string.discord_onetube, null, c.tube) { it.copy(tube = !it.tube) }
            switch("music", R.string.music_nav_label, null, c.music) { it.copy(music = !it.music) }
            item(key = "discord_hidden") { HiddenRow(c, onChoose) }
            switch("browsing", R.string.discord_browsing_title, R.string.discord_browsing_help, c.browsing) { it.copy(browsing = !it.browsing) }
            item(key = "discord_line") {
                ChoiceRow(
                    "line", R.string.discord_line, null, c.all, c.line, listOf(DiscordChoices.TITLE to (R.string.discord_line_title to null), DiscordChoices.APP to (R.string.discord_line_app to R.string.discord_line_app_help))
                ) { v -> onChoose { it.copy(line = v) } }
            }
            item(key = "discord_episode") {
                ChoiceRow(
                    "episode", R.string.discord_episode, null, c.all, c.episode,
                    listOf(DiscordChoices.FULL to (R.string.discord_episode_full to null), DiscordChoices.NUMBER to (R.string.discord_episode_number to R.string.discord_episode_number_help), DiscordChoices.NONE to (R.string.discord_episode_none to null))
                ) { v -> onChoose { it.copy(episode = v) } }
            }
            switch("picture", R.string.discord_picture, R.string.discord_picture_help, c.picture) { it.copy(picture = !it.picture) }
            item(key = "discord_logo") { LogoRow(c, onChoose) }
            switch("time", R.string.discord_time, null, c.time) { it.copy(time = !it.time) }
            switch("road", R.string.discord_road_title, R.string.discord_road_help, c.road) { it.copy(road = !it.road) }
            switch("paused", R.string.discord_hide_paused, null, c.hidePaused) { it.copy(hidePaused = !it.hidePaused) }
            val buttons = listOf(
                DiscordChoices.GET to (R.string.discord_button_get to null), DiscordChoices.ABOUT to (R.string.discord_button_about to R.string.discord_button_about_help),
                DiscordChoices.PARTY to (R.string.discord_button_party to R.string.discord_button_party_help), DiscordChoices.NONE to (R.string.discord_button_none to null)
            )
            item(key = "discord_button1") { ChoiceRow("button1", R.string.discord_button1, R.string.discord_button_help, c.all, c.button1, buttons) { v -> onChoose { it.copy(button1 = v) } } }
            item(key = "discord_button2") { ChoiceRow("button2", R.string.discord_button2, null, c.all, c.button2, buttons) { v -> onChoose { it.copy(button2 = v) } } }
            item(key = "discord_type") {
                ChoiceRow(
                    "type", R.string.discord_type, null, c.all, c.type,
                    listOf(DiscordChoices.AUTO to (R.string.discord_type_auto to R.string.discord_type_auto_help), DiscordChoices.PLAY to (R.string.discord_type_play to R.string.discord_type_play_help))
                ) { v -> onChoose { it.copy(type = v) } }
            }
            item(key = "discord_status") {
                ChoiceRow(
                    "status", R.string.discord_status, null, c.all, c.status,
                    listOf("online" to (R.string.discord_status_online to null), "idle" to (R.string.discord_status_idle to null), "dnd" to (R.string.discord_status_dnd to null))
                ) { v -> onChoose { it.copy(status = v) } }
            }
            item(key = "discord_same") {
                SettingsToggleRow(stringResource(R.string.discord_same), stringResource(R.string.discord_same_help), c.same, { onChoose { it.copy(same = !it.same) } }, Modifier.testTag("discord_same"))
            }
        }
    }
}

/** Nothing is shown for an hour. */
@Composable
private fun BreakRow(c: DiscordChoices, onChoose: ((DiscordChoices) -> DiscordChoices) -> Unit) {
    var now by remember(c.until) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(c.until) { val left = c.until - now; if (left > 0) { delay(left + 200); now = c.until + 1 } }
    val resting = c.until > now
    val time = android.text.format.DateFormat.getTimeFormat(LocalContext.current).format(java.util.Date(c.until))
    SettingsToggleRow(
        stringResource(R.string.discord_break), if (resting) stringResource(R.string.discord_break_until, time) else stringResource(R.string.discord_break_help), resting,
        { onChoose { it.copy(until = if (resting) 0L else System.currentTimeMillis() + 3_600_000L) } }, Modifier.testTag("discord_break"), enabled = c.all
    )
}

/** A setting with a list of answers: each with its name and a line of help. */
@Composable
private fun ChoiceRow(key: String, title: Int, help: Int?, enabled: Boolean, now: String, answers: List<Pair<String, Pair<Int, Int?>>>, onPick: (String) -> Unit) {
    val options = answers.map { (v, t) -> SettingsPickerOption(v, stringResource(t.first), t.second?.let { stringResource(it) }) }
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(
        stringResource(title), help?.let { stringResource(it) }, (options.firstOrNull { it.value == now } ?: options.first()).title,
        onClick = { open = true }, modifier = Modifier.testTag("discord_$key"), enabled = enabled
    )
    if (open) SettingsSingleChoiceDialog(
        title = stringResource(title), options = options, selectedValue = now, onOptionSelected = { onPick(it); open = false }, onDismiss = { open = false }
    )
}

@Composable
private fun HiddenRow(c: DiscordChoices, onChoose: ((DiscordChoices) -> DiscordChoices) -> Unit) {
    val again = stringResource(R.string.discord_hidden_remove)
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(
        stringResource(R.string.discord_hidden), stringResource(R.string.discord_hidden_how), if (c.hidden.isEmpty()) stringResource(R.string.discord_hidden_none) else c.hidden.size.toString(),
        onClick = { open = c.hidden.isNotEmpty() }, modifier = Modifier.testTag("discord_hidden")
    )
    if (open) SettingsSingleChoiceDialog(
        title = stringResource(R.string.discord_hidden), subtitle = stringResource(R.string.discord_hidden_help), options = c.hidden.map { (id, name) -> SettingsPickerOption(id, name, again) },
        selectedValue = "", onOptionSelected = { id -> onChoose { it.copy(hidden = it.hidden - id) }; open = false }, onDismiss = { open = false }
    )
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
