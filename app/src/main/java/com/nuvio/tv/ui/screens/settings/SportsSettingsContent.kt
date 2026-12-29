package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.record.LiveTvNotice
import com.nuvio.tv.livetv.sports.ChannelLink
import com.nuvio.tv.livetv.sports.ChannelRegions
import com.nuvio.tv.livetv.sports.League
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsEntryPoint
import com.nuvio.tv.livetv.sports.SportsScoreDelay
import com.nuvio.tv.livetv.sports.SportsAutoplay
import com.nuvio.tv.livetv.sports.SportsAutoplayMode
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sports.SportsViewModel
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.uiText
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay

private val REMIND_TIMES = listOf(0, 5, 10, 15, 30, 60)

private fun remindLabel(m: Int): String = if (m <= 0) "When it starts" else "$m minutes before"

@Composable
private fun remindText(m: Int): String = if (m <= 0) uiText("When it starts") else uiText("%1\$d minutes before", m)

@Composable
private fun scoreDelayText(seconds: Int): String = when {
    seconds <= 0 -> uiText("Off")
    seconds < 60 -> uiText("%1\$d seconds", seconds)
    seconds == 60 -> uiText("1 minute")
    else -> uiText("%1\$d minutes", seconds / 60)
}

/** Sports, in Nuvio's settings (next to Live TV). */
@Composable
fun SportsSettingsContent(
    onOpenTeams: () -> Unit = {},
    initialFocusRequester: FocusRequester? = null
) {
    val context = LocalContext.current
    val store = remember {
        EntryPointAccessors.fromApplication(context.applicationContext, SportsEntryPoint::class.java).sportsSettingsStore()
    }
    val state by store.state.collectAsStateWithLifecycle()
    if (!state.loaded) {
        Box(Modifier.fillMaxSize())
        return
    }
    // The Sports page off with Scoring Alerts off too: nothing Sports is running, so this stays
    // a lightweight settings page (no SportsViewModel / SportsRepository). Scoring Alerts can
    // still be switched on by itself here; once on, the full page is shown (the alerts keep the
    // Sports score updates active even while the Sports page itself is off).
    if (!state.settings.showInSidebar && !state.settings.scoringAlerts) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            SettingsDetailHeader(
                title = uiText("Sports"),
                subtitle = uiText("Scores and schedules, and which of your channels show each game")
            )
            SettingsPageList(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                item(key = "off") {
                    SettingsGroupCard {
                        SettingsActionRow(
                            title = uiText("Sports Is Turned Off"),
                            subtitle = uiText("The Sports page, game reminders and scores on the info bar are off. It's switched on and off in Settings → Menu & Features."),
                            value = uiText("Turn On"),
                            onClick = { store.updateSettings { it.copy(showInSidebar = true) } },
                            modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
                        )
                    }
                }
                item(key = "alerts") {
                    SettingsGroupCard(title = uiText("Scoring Alerts")) {
                        SettingsToggleRow(
                            uiText("Scoring Alerts for My Teams"),
                            uiText("A small card in the corner when one of your teams scores, and the final score when the game ends, wherever you are in the app. Works with the Sports page off; on keeps Sports score updates running"),
                            false,
                            { store.updateSettings { it.copy(scoringAlerts = true) } }
                        )
                    }
                }
            }
        }
        return
    }
    SportsSettingsContentActive(onOpenTeams, initialFocusRequester, viewModel = hiltViewModel())
}

@Composable
private fun SportsSettingsContentActive(
    onOpenTeams: () -> Unit = {},
    initialFocusRequester: FocusRequester? = null,
    viewModel: SportsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val f by viewModel.follows.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<String?>(null) }
    fun update(t: (SportsSettings) -> SportsSettings) = viewModel.repo.updateSettings(t)
    val region = SportsCatalog.regionOf(s)
    val shownCount = SportsCatalog.all.count { SportsCatalog.shown(it, s) }
    val links = s.networkChannels.size + s.teamChannels.size + s.leagueChannels.size + s.eventChannels.size
    val fixes = links + s.blocked.size

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        SettingsDetailHeader(
            title = uiText("Sports"),
            subtitle = uiText("Scores and schedules, and which of your channels show each game")
        )
        SettingsPageList(
            sections = settingsParts(
                "teams" to SettingsPart(uiText("Your Teams")),
                "watching" to SettingsPart(uiText("Watching")),
                "reminders" to SettingsPart(uiText("Reminders")),
                "channels" to SettingsPart(uiText("Channels"))
            ),
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            if (!s.showInSidebar) item(key = "off") {
                SettingsGroupCard {
                    SettingsActionRow(
                        title = uiText("Sports Is Turned Off"),
                        subtitle = uiText("The Sports page, game reminders and scores on the info bar are off. It's switched on and off in Settings → Menu & Features."),
                        value = uiText("Turn On"),
                        onClick = { update { it.copy(showInSidebar = true) } }
                    )
                }
            }
            item(key = "teams") {
                SettingsGroupCard(title = uiText("Your Teams")) {
                    val names = (f.teams.map { it.name } + f.pins.mapNotNull { SportsCatalog.league(it)?.name } + f.words.map { "\"$it\"" })
                    SettingsActionRow(
                        title = uiText("Teams and Leagues I Follow"),
                        subtitle = if (names.isEmpty()) uiText("Nothing yet. Follow teams and leagues to see them on My Sports.")
                        else names.take(6).joinToString(", ") + if (names.size > 6) uiText(" and %1\$d more", names.size - 6) else "",
                        value = if (names.isEmpty()) null else names.size.toString(),
                        leadingIcon = Icons.Default.Star,
                        onClick = onOpenTeams,
                        modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
                    )
                    SettingsActionRow(
                        title = uiText("Arrange My Sports"),
                        subtitle = uiText("The order of your teams' and leagues' rows on My Sports"),
                        leadingIcon = Icons.Default.Tune,
                        onClick = { com.nuvio.tv.livetv.sports.SportsLaunch.openArrange(); onOpenTeams() }
                    )
                    SettingsActionRow(
                        title = uiText("Your Region"),
                        subtitle = uiText("All Events shows your region's leagues, plus anything you follow"),
                        value = uiText(SportsCatalog.regionName(region)) + if (s.region.isBlank()) uiText(" (this TV)") else "",
                        leadingIcon = Icons.Default.Public,
                        onClick = { dialog = "region" }
                    )
                }
            }
            item(key = "watching") {
                SettingsGroupCard(title = uiText("Watching")) {
                    SettingsToggleRow(
                        uiText("Hide Scores"),
                        uiText("For when you're watching on catch-up or later. Games show who's playing and when, but not the score"),
                        s.hideScores,
                        { update { it.copy(hideScores = !it.hideScores) } }
                    )
                    if (!s.hideScores) {
                        SettingsActionRow(
                            title = uiText("Score Delay"),
                            subtitle = uiText("IPTV runs behind the live game. Scores, game clocks, results and scoring alerts wait this long so they don't show before you see it"),
                            value = scoreDelayText(s.scoreDelaySeconds),
                            leadingIcon = Icons.Default.Timer,
                            onClick = { dialog = "scoreDelay" }
                        )
                    }
                    SettingsToggleRow(
                        uiText("Score on the Info Bar"),
                        uiText("Shows the live score on Live TV's info bar while you watch a game"),
                        s.scoreOnInfoBar,
                        { update { it.copy(scoreOnInfoBar = !it.scoreOnInfoBar) } }
                    )
                    if (s.scoreOnInfoBar) {
                        SettingsToggleRow(
                            uiText("Game Card on the Info Panel"),
                            uiText("Shows the game's card in the top right corner when you press OK while watching. Off: only the small score on the info bar"),
                            s.cornerCard,
                            { update { it.copy(cornerCard = !it.cornerCard) } }
                        )
                    }
                    SettingsToggleRow(
                        uiText("Pinned Scoreboards"),
                        uiText("Pin up to 3 live games (from the info bar or a game's page) and their scores stay in the top-left corner while you watch. Off: the pin button is hidden"),
                        s.pinnedScores,
                        { update { it.copy(pinnedScores = !it.pinnedScores) } }
                    )
                    SettingsToggleRow(
                        uiText("Video Window in Sports"),
                        uiText("Games play in a window on the Sports page while you browse. Off: games open full screen, and the page uses the whole width"),
                        s.videoWindow,
                        { update { it.copy(videoWindow = !it.videoWindow) } }
                    )
                    SettingsToggleRow(
                        uiText("Only Games on My Channels"),
                        uiText("Shows only games carried by a channel from your Live TV playlists (matched in the guide, not by stream source). Games of teams you follow always show"),
                        s.onlyOnMyChannels,
                        { update { it.copy(onlyOnMyChannels = !it.onlyOnMyChannels) } }
                    )
                    SettingsToggleRow(
                        uiText("Best Channel First"),
                        uiText("Puts 4K and FHD channels at the top of each game's list, then the rest"),
                        s.bestChannelFirst,
                        { update { it.copy(bestChannelFirst = !it.bestChannelFirst) } }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.iptv_sports_autoplay),
                        subtitle = stringResource(R.string.iptv_sports_autoplay_hint),
                        value = stringResource(s.gameAutoplay.titleResource()),
                        onClick = { dialog = "gameAutoplay" },
                    )
                    if (s.gameAutoplay == SportsAutoplayMode.CHECK) {
                        SettingsActionRow(
                            title = stringResource(R.string.iptv_sports_autoplay_limit),
                            subtitle = stringResource(R.string.iptv_sports_autoplay_limit_hint),
                            value = s.gameAutoplayChecks.toString(),
                            onClick = { dialog = "gameAutoplayChecks" },
                        )
                    }

                }
            }
            item(key = "reminders") {
                SettingsGroupCard(title = uiText("Reminders")) {
                    if ((f.teams.isNotEmpty() || f.leagues.isNotEmpty()) && !s.scoringAlerts) {
                        SettingsActionRow(
                            title = uiText("Goal Alerts Are Off"),
                            subtitle = uiText("You follow teams or leagues but won't get a card when they score."),
                            value = uiText("Turn On"),
                            leadingIcon = Icons.Default.Notifications,
                            onClick = { update { it.copy(scoringAlerts = true) } }
                        )
                    }
                    if (s.scoringAlerts && s.hideScores) {
                        SettingsActionRow(
                            title = uiText("Goal Cards Are Hidden"),
                            subtitle = uiText("Hide Scores is on, so scoring alerts can't appear."),
                            value = uiText("Show"),
                            leadingIcon = Icons.Default.Notifications,
                            onClick = { update { it.copy(hideScores = false) } }
                        )
                    }
                    SettingsToggleRow(
                        uiText("Remind Me About My Teams"),
                        uiText("A message before your teams play, with a button to watch. Games you set a reminder on are always reminded"),
                        s.remindMyTeams,
                        { update { it.copy(remindMyTeams = !it.remindMyTeams) } }
                    )
                    SettingsActionRow(
                        title = uiText("How Early"),
                        subtitle = uiText("When the reminder comes up"),
                        value = remindText(s.remindMinutes),
                        leadingIcon = Icons.Default.Notifications,
                        onClick = { dialog = "remind" }
                    )
                    SettingsToggleRow(
                        uiText("Switch to the Game Automatically"),
                        uiText("When a reminder goes off, Nuvio switches to the game a minute before it starts (with 10 seconds to cancel). Only while Nuvio is open. Each game's own choice on its page comes first"),
                        s.autoSwitch,
                        { update { it.copy(autoSwitch = !it.autoSwitch) } }
                    )
                    SettingsToggleRow(
                        uiText("Scoring Alerts for My Teams"),
                        uiText("A small card in the corner when one of your teams scores, and the final score when the game ends, wherever you are in the app"),
                        s.scoringAlerts,
                        { update { it.copy(scoringAlerts = !it.scoringAlerts) } }
                    )
                    SettingsToggleRow(
                        uiText("Tap a Game Opens Its Info"),
                        uiText("Tap (OK) a game to open its info page, hold OK to watch it in the video window. Off: tap watches, hold OK opens info"),
                        s.tapOpensGameInfo,
                        { update { it.copy(tapOpensGameInfo = !it.tapOpensGameInfo) } }
                    )
                }
            }
            item(key = "channels") {
                SettingsGroupCard(title = uiText("Channels")) {
                    SettingsActionRow(
                        title = uiText("Find Channels Again"),
                        subtitle = uiText("Looks through your channels and guide for today's games now"),
                        leadingIcon = Icons.Default.Refresh,
                        onClick = { viewModel.repo.refreshNow(); LiveTvNotice.show(uiText(context, "Updating Sports…")) }
                    )
                    SettingsActionRow(
                        title = uiText("Channels From"),
                        subtitle = uiText("Each game lists only this region's (or language's) channels, with the others one click away. " +
                            "Also on each game's page"),
                        value = uiText(ChannelRegions.shortName(s.channelRegion)),
                        leadingIcon = Icons.Default.Public,
                        onClick = { dialog = "channelRegion" }
                    )
                    SettingsActionRow(
                        title = uiText("Preferred Channel Groups"),
                        subtitle = uiText("Channels in these groups go to the top of every game's list (your UK sports channels, say). " +
                            "Without any, channels from your region come first"),
                        value = if (s.preferredGroups.isEmpty()) uiText("None") else s.preferredGroups.size.toString(),
                        leadingIcon = Icons.Default.Star,
                        onClick = { dialog = "groups" }
                    )
                    SettingsActionRow(
                        title = uiText("Your Channel Links"),
                        subtitle = uiText("Channels you picked with Fix Channel for a network, a team, a league or one game. See them, or remove one"),
                        value = if (links == 0) uiText("None") else links.toString(),
                        leadingIcon = Icons.Default.LiveTv,
                        onClick = { dialog = "links" }
                    )
                    SettingsActionRow(
                        title = uiText("Forget My Channel Fixes"),
                        subtitle = uiText("All channels you picked (or took off) with Fix Channel, including the ones used for whole networks"),
                        value = if (fixes == 0) uiText("None") else fixes.toString(),
                        leadingIcon = Icons.Default.Refresh,
                        enabled = fixes > 0,
                        onClick = { dialog = "clear" }
                    )
                }
            }
            item(key = "about") {
                Text(
                    text = uiText("Scores, schedules, team logos and colors come from ESPN's free public feed and FotMob's league data through our sports data service. " +
                        "Some event dates come from sporting-events.org" +
                        (if (SportsCatalog.SHARED_DATA_ENABLED) ", and wrestling/boxing schedules from WWE, AEW, TNA and boxing sources" else "") +
                        ". Darts, snooker, rugby and other sports they don't cover are found in your own TV guide."),
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextTertiary,
                    modifier = Modifier.padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.lg)
                )
            }
        }
    }

    val close: () -> Unit = { dialog = null }
    when (dialog) {
        "gameAutoplay" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.iptv_sports_autoplay),
            options = SportsAutoplayMode.entries.map { mode ->
                val description = when (mode) {
                    SportsAutoplayMode.OFF -> R.string.iptv_sports_autoplay_off_hint
                    SportsAutoplayMode.IMMEDIATE -> R.string.iptv_sports_autoplay_immediate_hint
                    SportsAutoplayMode.CHECK -> R.string.iptv_sports_autoplay_check_hint
                }
                SettingsPickerOption(mode, stringResource(mode.titleResource()), description = stringResource(description))
            },
            selectedValue = s.gameAutoplay,
            onOptionSelected = { mode -> update { it.copy(gameAutoplayChoice = mode) }; dialog = null },
            onDismiss = { dialog = null },
        )
        "gameAutoplayChecks" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.iptv_sports_autoplay_limit),
            options = SportsAutoplay.checkChoices.map { SettingsPickerOption(it, it.toString()) },
            selectedValue = s.gameAutoplayChecks,
            onOptionSelected = { count -> update { it.copy(gameAutoplayChecks = count) }; dialog = null },
            onDismiss = { dialog = null },
        )
        "region" -> SettingsSingleChoiceDialog(
            title = uiText("Your region"),
            options = listOf(SettingsPickerOption("", uiText("Same as this TV (%1\$s)", SportsCatalog.regionName(SportsCatalog.deviceRegion())))) +
                SportsCatalog.regions.map { SettingsPickerOption(it.first, uiText(it.second)) },
            selectedValue = s.region,
            onOptionSelected = { v -> update { it.copy(region = v) }; close() },
            onDismiss = close
        )
        "channelRegion" -> SettingsSingleChoiceDialog(
            title = uiText("Channels from"),
            options = ChannelRegions.all.map { SettingsPickerOption(it.first, uiText(it.second)) },
            selectedValue = s.channelRegion,
            onOptionSelected = { v -> update { it.copy(channelRegion = v) }; close() },
            onDismiss = close
        )
        "scoreDelay" -> SettingsSingleChoiceDialog(
            title = uiText("Score Delay"),
            options = SportsScoreDelay.CHOICES.map { SettingsPickerOption(it, scoreDelayText(it)) },
            selectedValue = s.scoreDelaySeconds,
            onOptionSelected = { v -> update { it.copy(scoreDelaySeconds = v) }; close() },
            onDismiss = close
        )
        "remind" -> SettingsSingleChoiceDialog(
            title = uiText("Remind me"),
            options = REMIND_TIMES.map { SettingsPickerOption(it, remindText(it)) },
            selectedValue = s.remindMinutes,
            onOptionSelected = { v -> update { it.copy(remindMinutes = v) }; close() },
            onDismiss = close
        )
        "groups" -> GroupsDialog(
            viewModel = viewModel,
            chosen = s.preferredGroups,
            onToggle = { g ->
                val key = g.lowercase().trim()
                update { cur -> cur.copy(preferredGroups = if (key in cur.preferredGroups) cur.preferredGroups - key else cur.preferredGroups + key) }
            },
            onDismiss = close
        )
        "leagues" -> LeaguesDialog(s, onToggle = { l -> update { cur -> SportsCatalog.toggleShown(l, cur) } }, onDismiss = close)
        "links" -> LinksDialog(s, viewModel, onForgetAll = { dialog = "clear" }, onDismiss = close)
        "clear" -> {
            val first = remember { FocusRequester() }
            NuvioDialog(
                onDismiss = close,
                title = uiText("Forget your channel fixes?"),
                subtitle = uiText("Sports goes back to finding channels by itself. Your teams and settings stay."),
                width = 480.dp,
                compact = true
            ) {
                SettingsDialogActionRow {
                    SettingsDialogActionButton(text = uiText("Cancel"), onClick = close, modifier = Modifier.focusRequester(first))
                    SettingsDialogActionButton(text = uiText("Forget Them"), onClick = { viewModel.repo.clearFixes(); close() })
                }
            }
            LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
        }
    }
}

@Composable
private fun LeaguesDialog(s: SportsSettings, onToggle: (League) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val leagues = remember(s.region) { SportsCatalog.ordered(s) }
    NuvioDialog(
        onDismiss = onDismiss,
        title = uiText("Leagues on the Sports page"),
        subtitle = uiText("OK turns one on or off. Leagues you follow a team in always show."),
        width = 620.dp
    ) {
        LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(leagues, key = { it.id }) { l ->
                SettingsToggleRow(
                    title = "${l.sport.icon}  ${l.name}",
                    subtitle = if (l.guideOnly) uiText("From your guide") else uiText(l.sport.label),
                    checked = SportsCatalog.shown(l, s),
                    onToggle = { onToggle(l) },
                    modifier = if (l == leagues.first()) Modifier.focusRequester(first) else Modifier
                )
            }
        }
    }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
}

/** Your channel groups (most channels first, sports-looking ones at the top); OK ticks one. */
@Composable
private fun GroupsDialog(viewModel: SportsViewModel, chosen: Set<String>, onToggle: (String) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val groups = remember {
        viewModel.repo.channelsForPicker()
            .filter { it.group.isNotBlank() }
            .groupingBy { it.group }.eachCount()
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.key.contains("sport", ignoreCase = true) }
                    .thenBy { it.key.lowercase() }
            )
            .map { it.key to it.value }
    }
    NuvioDialog(
        onDismiss = onDismiss,
        title = uiText("Preferred channel groups"),
        subtitle = uiText("OK ticks a group. Its channels go to the top of each game's list, above channels from elsewhere. Channels you picked with Fix Channel still come first."),
        width = 620.dp
    ) {
        if (groups.isEmpty()) LiveText(uiText("No channel groups yet. Add a playlist in Live TV first."), color = NuvioTheme.colors.TextSecondary, size = 13.sp)
        LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(groups, key = { it.first }) { (g, n) ->
                SettingsToggleRow(
                    title = g,
                    subtitle = if (n == 1) uiText("1 channel") else uiText("%1\$d channels", n),
                    checked = g.lowercase().trim() in chosen,
                    onToggle = { onToggle(g) },
                    modifier = if (g == groups.first().first) Modifier.focusRequester(first) else Modifier
                )
            }
        }
    }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
}

/** Your channel links, by kind; OK removes one. */
@Composable
private fun LinksDialog(s: SportsSettings, viewModel: SportsViewModel, onForgetAll: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val links = remember(s.networkChannels, s.teamChannels, s.leagueChannels, s.eventChannels) { viewModel.repo.channelLinks() }
    val requesters = remember(links) { links.map { FocusRequester() } }
    val forgetAll = remember { FocusRequester() }
    // Where focus goes after a removal (the row that took its place), or -1 on opening.
    var focusAt by remember { mutableStateOf(-1) }
    NuvioDialog(
        onDismiss = onDismiss,
        title = uiText("Your channel links"),
        subtitle = uiText("OK removes a link. Its games go back to finding their channel by themselves."),
        width = 620.dp
    ) {
        if (links.isEmpty()) LiveText(
            uiText("No links yet. On a game, hold OK → Fix Channel, pick the right channel, then choose a network or a team to keep using it."),
            color = NuvioTheme.colors.TextSecondary, size = 13.sp, maxLines = 3
        )
        LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            links.forEachIndexed { i, l ->
                if (i == 0 || links[i - 1].kind != l.kind) item(key = "h:" + l.kind.name) { SettingsHostHeading(uiText(l.kind.heading)) }
                item(key = l.kind.name + ":" + l.key) {
                    SettingsActionRow(
                        title = l.label,
                        subtitle = l.channelName ?: uiText("Channel no longer in your playlists"),
                        onClick = {
                            viewModel.repo.removeLink(l)
                            LiveTvNotice.show(uiText(context, "Removed: %1\$s", l.label))
                            focusAt = i
                        },
                        modifier = Modifier.focusRequester(requesters[i])
                    )
                }
            }
        }
        SettingsActionRow(
            title = uiText("Forget All Channel Fixes"), subtitle = null, onClick = onForgetAll,
            modifier = Modifier.focusRequester(forgetAll)
        )
    }
    LaunchedEffect(links) {
        delay(80)
        val target = when {
            links.isEmpty() -> forgetAll
            focusAt < 0 -> requesters.first()
            else -> requesters[focusAt.coerceAtMost(links.size - 1)]
        }
        runCatching { target.requestFocus() }
    }
}

private fun SportsAutoplayMode.titleResource(): Int = when (this) {
    SportsAutoplayMode.OFF -> R.string.iptv_sports_autoplay_off
    SportsAutoplayMode.IMMEDIATE -> R.string.iptv_sports_autoplay_immediate
    SportsAutoplayMode.CHECK -> R.string.iptv_sports_autoplay_check
}
