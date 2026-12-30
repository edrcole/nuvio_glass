package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.record.LiveTvNotice
import com.nuvio.tv.livetv.sports.SportsEntryPoint
import com.nuvio.tv.livetv.ui.focusedTextColor
import com.nuvio.tv.livetv.ui.liveCellColors
import com.nuvio.tv.ui.util.uiText
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

/** One page's row in Menu & Features: a switch, or a choice when [value] is set. */
private data class PageRow(val title: String, val subtitle: String, val on: Boolean, val value: String? = null, val onClick: () -> Unit)

/**
 * Settings → Menu & Features: the one place that decides which pages are in the app (each
 * switch turns its whole feature on or off, not just its menu entry), their order in the side
 * menu, and the page the app opens on. Settings is always there, at the bottom.
 */
@Composable
fun SideMenuSettingsContent(initialFocusRequester: FocusRequester? = null) {
    val context = LocalContext.current
    val musicLabel = stringResource(R.string.music_nav_label)
    val entry = remember { EntryPointAccessors.fromApplication(context.applicationContext, CalendarEntryPoint::class.java) }
    val prefs = remember { entry.liveTvPreferences() }
    val sports = remember {
        EntryPointAccessors.fromApplication(context.applicationContext, SportsEntryPoint::class.java).sportsSettingsStore()
    }
    val calendar = remember { entry.calendarRepository() }
    val layout = remember { entry.layoutPreferences() }
    val onDemand = remember { entry.onDemandRepository() }
    val s by prefs.settings.collectAsStateWithLifecycle(initialValue = LiveTvSettings())
    val sportsSettings by sports.settings.collectAsStateWithLifecycle()
    val follows by calendar.follows.collectAsStateWithLifecycle()
    val discover by layout.discoverLocation.collectAsStateWithLifecycle(initialValue = DiscoverLocation.IN_SEARCH)
    val pinSearchToTop by layout.pinSearchToTop.collectAsStateWithLifecycle(initialValue = true)
    val customPages by layout.customPages.collectAsStateWithLifecycle(initialValue = emptyList())
    val onDemandHas by onDemand.hasContent.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun update(t: (LiveTvSettings) -> LiveTvSettings) = scope.launch { prefs.updateSettings(t) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var editingCustomPage by remember { mutableStateOf<com.nuvio.tv.domain.model.CustomPageConfig?>(null) }
    var showCreateCustomPage by remember { mutableStateOf(false) }

    val order = SideMenuPages.orderWithCustom(s.sideMenuOrder, customPages.map { it.id })
    val hidden = SideMenuPages.hidden(s.sideMenuHidden)
    val startRoute = com.nuvio.tv.livetv.startup.StartPage.routeFor(s, sportsSettings.showInSidebar)
    fun move(id: String, by: Int) {
        val list = order.toMutableList()
        val i = list.indexOf(id)
        val j = i + by
        if (i < 0 || j !in list.indices) return
        list.removeAt(i)
        list.add(j, id)
        update { it.copy(sideMenuOrder = list.joinToString(",")) }
    }
    fun setHidden(id: String, off: Boolean) = update {
        val now = SideMenuPages.hidden(it.sideMenuHidden)
        it.copy(sideMenuHidden = (if (off) now + id else now - id).joinToString(","))
    }

    // What each page's row says and does.
    fun rowFor(id: String): PageRow = when (id) {
        SideMenuPages.HOME -> {
            val off = id in hidden && startRoute != null
            PageRow("Home", if (startRoute == null) "Continue Watching, new-episode cards and your rows. To take Home off the menu, open the app on another page first (above)."
                else "Continue Watching, new-episode cards and your rows. Off: Home leaves the menu, and anything that would go back to Home goes to the page the app opens on.",
                !off) {
                if (!off && startRoute == null) {
                    LiveTvNotice.show(uiText(context, "Pick another page in Open the App On first"))
                    dialog = "start"
                } else setHidden(id, !off)
            }
        }
        SideMenuPages.CURIO -> PageRow(
            "Curio", "Picks and moods ranked by what you watch and rate. Off: the Curio page leaves the menu",
            id !in hidden
        ) { setHidden(id, id !in hidden) }
        SideMenuPages.SEARCH -> PageRow("Search", "Search movies, shows, channels and On Demand", id !in hidden) { setHidden(id, id !in hidden) }
        SideMenuPages.LIBRARY -> PageRow("Library", "Your saved movies and shows", id !in hidden) { setHidden(id, id !in hidden) }
        SideMenuPages.DISCOVER -> PageRow(
            "Discover", "Browse by genre, network and more", discover != DiscoverLocation.OFF,
            value = when (discover) { DiscoverLocation.IN_SIDEBAR -> "In the menu"; DiscoverLocation.IN_SEARCH -> "Inside Search"; DiscoverLocation.OFF -> "Off" }
        ) { dialog = "discover" }
        SideMenuPages.CALENDAR -> {
            val mode = when { id in hidden -> "OFF"; s.calendarInMenu -> "ALWAYS"; else -> "BELL" }
            PageRow(
                "Calendar",
                when (mode) {
                    "OFF" -> "Off: no bells on show pages, no new-episode cards on Home"
                    "ALWAYS" -> "Release dates of your shows and movies, bells on show pages and new-episode cards on Home"
                    else -> "Shows up in the menu by itself once your shows (watch history, Library or a bell) have episodes coming"
                },
                mode != "OFF",
                value = when (mode) { "OFF" -> "Off"; "ALWAYS" -> "Always in the menu"; else -> "Automatic" }
            ) { dialog = "calendar" }
        }
        SideMenuPages.LIVE_TV -> PageRow("Live TV", "The guide, Recordings, the Live TV row on Home and channels in Search", s.showInSidebar) {
            update { it.copy(showInSidebar = !it.showInSidebar) }
        }
        SideMenuPages.SPORTS -> PageRow("Sports", "The Sports page, game reminders and scores on the info bar", sportsSettings.showInSidebar) {
            sports.updateSettings { it.copy(showInSidebar = !it.showInSidebar) }
        }
        SideMenuPages.ON_DEMAND -> {
            val mode = when { !s.onDemandEnabled -> "OFF"; s.onDemandInSidebar -> "ON"; else -> "NO_MENU" }
            PageRow(
                "On Demand",
                when {
                    mode == "OFF" -> "Off: no On Demand page, no On Demand in Search or in the stream list"
                    mode == "NO_MENU" -> "Not in the menu. Your provider's movies and series still show in Search and in the stream list"
                    onDemandHas -> "Your provider's movies and series: the page, in Search and in the stream list"
                    else -> "Your provider's movies and series. Shows up once they're imported (Settings → Live TV → On Demand)"
                },
                mode != "OFF",
                value = when (mode) { "OFF" -> "Off"; "NO_MENU" -> "Off the menu only"; else -> "On" }
            ) { dialog = "on_demand" }
        }
        SideMenuPages.RECORDINGS -> PageRow(
            "Recordings",
            if (s.recordingsInSidebar) "In the menu once anything is recorded or set to record. Always in Live TV too (● by the guide's ⚙)"
            else "Off the menu only: recording still works, and Recordings is always in Live TV (● by the guide's ⚙)",
            s.recordingsInSidebar
        ) { update { it.copy(recordingsInSidebar = !it.recordingsInSidebar) } }
        SideMenuPages.YOUTUBE -> PageRow(
            "OneTube",
            "The OneTube YouTube section: Home, subscriptions, search, playlists and playback",
            id !in hidden
        ) { setHidden(id, id !in hidden) }
        SideMenuPages.MUSIC -> PageRow(
            musicLabel,
            "YouTube Music browsing, playback, lyrics, downloads, library and party",
            id !in hidden
        ) { setHidden(id, id !in hidden) }
        else -> PageRow(id, "", true) {}
    }

    val startChoices = buildList {
        add("HOME" to "Home")
        if (SideMenuPages.YOUTUBE !in hidden) add("YOUTUBE" to "OneTube")
        if (SideMenuPages.MUSIC !in hidden) add("MUSIC" to musicLabel)
        if (s.showInSidebar) add("LIVE_TV" to "Live TV")
        if (sportsSettings.showInSidebar) add("SPORTS" to "Sports")
        if (s.onDemandEnabled && s.onDemandInSidebar && onDemandHas) add("ON_DEMAND" to "On Demand")
        if (SideMenuPages.CALENDAR !in hidden) add("CALENDAR" to "Calendar")
        if (SideMenuPages.LIBRARY !in hidden) add("LIBRARY" to "Library")
        if (SideMenuPages.SEARCH !in hidden) add("SEARCH" to "Search")
    }
    val startLabel = if (startRoute == null) "Home" else startChoices.firstOrNull { it.first == s.openOn }?.second ?: "Home"

    val first = initialFocusRequester ?: remember { FocusRequester() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SettingsDetailHeader(
            title = uiText("Menu & Features"),
            subtitle = uiText("What's in the app, its order in the side menu, and the page it opens on. A page that's off is off everywhere.")
        )
        SettingsPageList(
            sections = settingsParts(
                "start" to SettingsPart(uiText("When the App Starts")),
                "pages" to SettingsPart(uiText("Pages"), uiText("OK turns a page on or off. The arrows move it up or down the menu. Settings always stays at the bottom.")),
                "look" to SettingsPart(uiText("How the Menu Looks"))
            ),
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            item(key = "start") {
                SettingsGroupCard(title = uiText("When the App Starts")) {
                    SettingsActionRow(
                        title = uiText("Open the App On"),
                        subtitle = uiText("The app opens straight on this page; Back opens the menu as usual. Takes effect the next time the app starts."),
                        value = uiText(startLabel),
                        onClick = { dialog = "start" },
                        modifier = Modifier.focusRequester(first)
                    )
                }
            }
            item(key = "pages") {
                SettingsGroupCard(title = uiText("Pages"), subtitle = uiText("OK turns a page on or off. The arrows move it up or down the menu. Settings always stays at the bottom.")) {
                    order.forEachIndexed { index, id ->
                        val customPage = customPages.firstOrNull { it.id == id }
                        if (customPage != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SettingsToggleRow(
                                    title = customPage.name,
                                    subtitle = listOfNotNull(
                                        customPage.description.takeIf { it.isNotBlank() },
                                        customPage.filterSummary()
                                    ).joinToString(" · "),
                                    checked = customPage.enabled,
                                    onToggle = {
                                        scope.launch {
                                            layout.setCustomPages(
                                                customPages.map {
                                                    if (it.id == customPage.id) it.copy(enabled = !it.enabled) else it
                                                }
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                EditPenButton { editingCustomPage = customPage }
                                ArrowButton(up = true, enabled = index > 0) { move(id, -1) }
                                ArrowButton(up = false, enabled = index < order.lastIndex) { move(id, 1) }
                            }
                        } else {
                            val r = rowFor(id)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (r.value != null) {
                                    SettingsActionRow(
                                        title = uiText(r.title),
                                        subtitle = uiText(r.subtitle),
                                        value = r.value?.let { uiText(it) },
                                        onClick = r.onClick,
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    SettingsToggleRow(
                                        title = uiText(r.title),
                                        subtitle = uiText(r.subtitle),
                                        checked = r.on,
                                        onToggle = r.onClick,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                val arrowsAllowed = !(id == SideMenuPages.SEARCH && pinSearchToTop)
                                ArrowButton(up = true, enabled = arrowsAllowed && index > 0) { move(id, -1) }
                                ArrowButton(up = false, enabled = arrowsAllowed && index < order.lastIndex) { move(id, 1) }
                            }
                            if (id == SideMenuPages.SEARCH && r.on) {
                                SettingsToggleRow(
                                    title = uiText("Fissa in alto"),
                                    subtitle = uiText(if (pinSearchToTop) "Attivo: separato sotto il profilo (frecce disabilitate)" else "Disattivo: nella barra laterale delle sezioni"),
                                    checked = pinSearchToTop,
                                    onToggle = { scope.launch { layout.setPinSearchToTop(!pinSearchToTop) } }
                                )
                            }
                        }
                    }

                    if (customPages.size < com.nuvio.tv.domain.model.MAX_CUSTOM_PAGES) {
                        SettingsActionRow(
                            title = "+ Add New Pages",
                            subtitle = "Crea una pagina personalizzata stile Home (${customPages.size}/${com.nuvio.tv.domain.model.MAX_CUSTOM_PAGES})",
                            value = "${customPages.size}/${com.nuvio.tv.domain.model.MAX_CUSTOM_PAGES}",
                            onClick = { showCreateCustomPage = true }
                        )
                    } else {
                        SettingsActionRow(
                            title = "Add New Pages",
                            subtitle = "Hai raggiunto il limite massimo di ${com.nuvio.tv.domain.model.MAX_CUSTOM_PAGES} pagine personalizzate",
                            value = "${customPages.size}/${com.nuvio.tv.domain.model.MAX_CUSTOM_PAGES}",
                            onClick = { LiveTvNotice.show("Massimo 2 pagine personalizzate") }
                        )
                    }
                }
            }
            item(key = "look") {
                SettingsGroupCard(title = uiText("How the Menu Looks")) {
                    SettingsToggleRow(
                        title = uiText("Line Above Live TV"),
                        subtitle = uiText("The thin line between Nuvio's pages and the Live TV pages. Off: the pages sit a little closer together."),
                        checked = s.sideMenuLine,
                        onToggle = { update { it.copy(sideMenuLine = !it.sideMenuLine) } }
                    )
                    SettingsToggleRow(
                        title = uiText("Shrink the Menu to Fit"),
                        subtitle = uiText("When there are more pages than fit on screen, the menu gets a little smaller so everything shows without scrolling. Off: the menu scrolls."),
                        checked = s.sideMenuFit,
                        onToggle = { update { it.copy(sideMenuFit = !it.sideMenuFit) } }
                    )
                }
            }
            item(key = "reset") {
                SettingsGroupCard {
                    SettingsActionRow(
                        title = uiText("Put Back the Usual Order"),
                        subtitle = uiText("Home, Discover, Search, Library, Calendar, Live TV, Sports, On Demand, Recordings"),
                        onClick = {
                            update { it.copy(sideMenuOrder = "") }
                            LiveTvNotice.show(uiText(context, "Menu order put back"))
                        }
                    )
                }
            }
        }
    }

    if (showCreateCustomPage || editingCustomPage != null) {
        val target = editingCustomPage
        com.nuvio.tv.ui.components.CustomPageEditorDialog(
            initialPage = target,
            onDismiss = {
                showCreateCustomPage = false
                editingCustomPage = null
            },
            onSave = { saved ->
                scope.launch {
                    val updated = if (target != null) {
                        customPages.map { if (it.id == target.id) saved.copy(id = target.id) else it }
                    } else {
                        val nextId = com.nuvio.tv.domain.model.nextAvailableCustomPageId(customPages)
                        if (nextId != null) {
                            customPages + saved.copy(id = nextId)
                        } else {
                            customPages
                        }
                    }
                    layout.setCustomPages(updated)
                }
                showCreateCustomPage = false
                editingCustomPage = null
            },
            onDelete = if (target != null) {
                {
                    scope.launch {
                        layout.setCustomPages(customPages.filterNot { it.id == target.id })
                    }
                    showCreateCustomPage = false
                    editingCustomPage = null
                }
            } else null
        )
    }

    when (dialog) {
        "start" -> SettingsSingleChoiceDialog(
            title = uiText("Open the App On"),
            options = startChoices.map { SettingsPickerOption(it.first, uiText(context, it.second)) },
            selectedValue = if (startRoute == null) "HOME" else s.openOn,
            onOptionSelected = { v ->
                update {
                    // Back to Home: Home goes back in the menu too.
                    if (v == "HOME") it.copy(openOn = v, sideMenuHidden = (SideMenuPages.hidden(it.sideMenuHidden) - SideMenuPages.HOME).joinToString(","))
                    else it.copy(openOn = v)
                }
                dialog = null
            },
            onDismiss = { dialog = null }
        )
        "discover" -> SettingsSingleChoiceDialog(
            title = uiText("Discover"),
            options = listOf(
                SettingsPickerOption(DiscoverLocation.IN_SIDEBAR, uiText("In the menu"), uiText("Its own page in the side menu")),
                SettingsPickerOption(DiscoverLocation.IN_SEARCH, uiText("Inside Search"), uiText("A tab on the Search page")),
                SettingsPickerOption(DiscoverLocation.OFF, uiText("Off"), null)
            ),
            selectedValue = discover,
            onOptionSelected = { v -> scope.launch { layout.setDiscoverLocation(v) }; dialog = null },
            onDismiss = { dialog = null }
        )
        "on_demand" -> SettingsSingleChoiceDialog(
            title = uiText("On Demand"),
            options = listOf(
                SettingsPickerOption("ON", uiText("On"), uiText("In the menu, in Search and in the stream list")),
                SettingsPickerOption("NO_MENU", uiText("Off the menu only"), uiText("No page in the menu; still in Search and in the stream list")),
                SettingsPickerOption("OFF", uiText("Off"), uiText("Nowhere: no page, no Search results, not in the stream list"))
            ),
            selectedValue = when { !s.onDemandEnabled -> "OFF"; s.onDemandInSidebar -> "ON"; else -> "NO_MENU" },
            onOptionSelected = { v ->
                update { it.copy(onDemandEnabled = v != "OFF", onDemandInSidebar = v == "ON") }
                dialog = null
            },
            onDismiss = { dialog = null }
        )
        "calendar" -> SettingsSingleChoiceDialog(
            title = uiText("Calendar"),
            options = listOf(
                SettingsPickerOption("BELL", uiText("Automatic"), uiText("In the menu once your shows have episodes coming")),
                SettingsPickerOption("ALWAYS", uiText("Always in the menu"), uiText("Including Airing Today, before you follow anything")),
                SettingsPickerOption("OFF", uiText("Off"), uiText("No Calendar, no bells, no new-episode cards on Home"))
            ),
            selectedValue = when { SideMenuPages.CALENDAR in hidden -> "OFF"; s.calendarInMenu -> "ALWAYS"; else -> "BELL" },
            onOptionSelected = { v ->
                update {
                    val h = SideMenuPages.hidden(it.sideMenuHidden)
                    it.copy(
                        calendarInMenu = v == "ALWAYS",
                        sideMenuHidden = (if (v == "OFF") h + SideMenuPages.CALENDAR else h - SideMenuPages.CALENDAR).joinToString(",")
                    )
                }
                dialog = null
            },
            onDismiss = { dialog = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditPenButton(onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = liveCellColors(focused, Color.White.copy(alpha = 0.08f))
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(46.dp)
            .clip(shape)
            .background(colors.background)
            .border(if (focused) 2.dp else 0.dp, colors.border, shape)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        androidx.tv.material3.Icon(
            Icons.Default.Edit,
            contentDescription = "Modifica pagina",
            tint = focusedTextColor(focused),
            modifier = Modifier.size(20.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ArrowButton(up: Boolean, enabled: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = liveCellColors(focused, Color.White.copy(alpha = 0.08f))
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(46.dp)
            .clip(shape)
            .background(colors.background)
            .border(if (focused) 2.dp else 0.dp, colors.border, shape)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        androidx.tv.material3.Icon(
            if (up) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = androidx.compose.ui.res.stringResource(if (up) com.nuvio.tv.R.string.iptv_settings_move_up else com.nuvio.tv.R.string.iptv_settings_move_down),
            tint = focusedTextColor(focused).copy(alpha = if (enabled) 1f else 0.3f),
            modifier = Modifier.size(22.dp)
        )
    }
}

/** Settings → Calendar. */
@Composable
fun CalendarSettingsContent(initialFocusRequester: FocusRequester? = null) {
    val context = LocalContext.current
    val entry = remember { EntryPointAccessors.fromApplication(context.applicationContext, CalendarEntryPoint::class.java) }
    val prefs = remember { entry.liveTvPreferences() }
    val calendar = remember { entry.calendarRepository() }
    val s by prefs.settings.collectAsStateWithLifecycle(initialValue = LiveTvSettings())
    val follows by calendar.follows.collectAsStateWithLifecycle()
    val hiddenShows by calendar.hiddenShows.collectAsStateWithLifecycle()
    val state by calendar.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun update(t: (LiveTvSettings) -> LiveTvSettings) = scope.launch { prefs.updateSettings(t) }
    val countries = listOf(
        "US" to "United States", "CA" to "Canada", "GB" to "United Kingdom", "IE" to "Ireland", "AU" to "Australia",
        "NZ" to "New Zealand", "DE" to "Germany", "FR" to "France", "ES" to "Spain", "IT" to "Italy", "NL" to "Netherlands",
        "BE" to "Belgium", "SE" to "Sweden", "NO" to "Norway", "DK" to "Denmark", "FI" to "Finland", "BR" to "Brazil",
        "MX" to "Mexico", "AR" to "Argentina", "IN" to "India", "JP" to "Japan", "KR" to "South Korea", "ZA" to "South Africa"
    )
    val first = initialFocusRequester ?: remember { FocusRequester() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SettingsDetailHeader(
            title = uiText("Calendar"),
            subtitle = uiText("When your shows' new episodes and your movies come out (shows whose bell you rang, your Library, and what you're watching)")
        )
        SettingsPageList(
            sections = settingsParts(
                "home" to SettingsPart(uiText("On Home")),
                "detail_pages" to SettingsPart(uiText("Show and Movie Pages")),
                "page" to SettingsPart(uiText("The Calendar")),
                "data" to SettingsPart(uiText("Your Shows"))
            ),
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            item(key = "home") {
                SettingsGroupCard(title = uiText("On Home")) {
                    SettingsToggleRow(
                        uiText("New Episode Cards"),
                        uiText("A card in Continue Watching when a new episode of a show whose bell you rang is out. OK finds its sources."),
                        s.calendarNewEpisodeCards,
                        { update { it.copy(calendarNewEpisodeCards = !it.calendarNewEpisodeCards) } },
                        modifier = Modifier.focusRequester(first)
                    )
                    SettingsToggleRow(
                        uiText("Your Shows in the Upcoming Row"),
                        uiText("The next episodes of your shows in the coming week, in Home's Upcoming row"),
                        s.calendarUpcomingRow,
                        { update { it.copy(calendarUpcomingRow = !it.calendarUpcomingRow) } }
                    )
                    SettingsToggleRow(
                        uiText("New Upcoming Row"),
                        uiText("Wide schedule cards and every show with an episode in the next 7 days. Off: the previous cards and filtering."),
                        s.calendarUpcomingNewRow,
                        { update { it.copy(calendarUpcomingNewRow = !it.calendarUpcomingNewRow) } }
                    )
                }
            }
            item(key = "detail_pages") {
                SettingsGroupCard(title = uiText("Show and Movie Pages")) {
                    SettingsToggleRow(
                        uiText("Live TV Options Button"),
                        uiText("The Live TV button under the buttons on a show or movie page (record, remind, channel). Off hides it; recordings and reminders you already set stay."),
                        s.pageLiveTvOptions,
                        { update { it.copy(pageLiveTvOptions = !it.pageLiveTvOptions) } }
                    )
                }
            }
            item(key = "page") {
                SettingsGroupCard(title = uiText("The Calendar")) {
                    SettingsToggleRow(
                        uiText("Games for Teams You Follow"),
                        uiText("Your Sports teams' games, with the channel showing them (not whole leagues). Scores follow Hide Scores in Sports settings"),
                        s.calendarSports,
                        { update { it.copy(calendarSports = !it.calendarSports) } }
                    )
                    SettingsToggleRow(
                        uiText("Hide Spoilers"),
                        uiText("Episodes past the next one you'd watch don't show their titles or pictures"),
                        s.calendarHideSpoilers,
                        { update { it.copy(calendarHideSpoilers = !it.calendarHideSpoilers) } }
                    )
                    SettingsActionRow(
                        title = uiText("Opens In"),
                        subtitle = uiText("The list by day, a week, or a month at a time"),
                        value = when (s.calendarView) { "MONTH" -> uiText("Month"); "WEEK" -> uiText("Week"); else -> uiText("List") },
                        onClick = {
                            update {
                                it.copy(calendarView = when (it.calendarView) { "MONTH" -> "LIST"; "WEEK" -> "MONTH"; else -> "WEEK" })
                            }
                        }
                    )
                    SettingsActionRow(
                        title = uiText("Picking an Episode in Your Guide"),
                        subtitle = uiText("OK on an episode that's in your Live TV guide opens its Live TV options (watch, record, remind) or the show's page"),
                        value = if (s.calendarOkAction == "PAGE") uiText("Show page") else uiText("Live TV options"),
                        onClick = { update { it.copy(calendarOkAction = if (it.calendarOkAction == "PAGE") "LIVE" else "PAGE") } }
                    )
                    var savedOpen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    SettingsActionRow(
                        title = uiText("Saved Channels"),
                        subtitle = uiText("Channels you told the Calendar to use, for a network or for one show: change or forget them"),
                        value = uiText("Open"),
                        onClick = { savedOpen = true }
                    )
                    if (savedOpen) com.nuvio.tv.livetv.calendar.CalendarSavedChannelsDialog(onDismiss = { savedOpen = false })
                    SettingsActionRow(
                        title = uiText("Your Country"),
                        subtitle = uiText("For Airing Today and movie release dates"),
                        value = countries.firstOrNull { it.first == s.calendarCountry }?.second?.let { uiText(context, it) } ?: s.calendarCountry,
                        onClick = {
                            val i = countries.indexOfFirst { it.first == s.calendarCountry }
                            update { it.copy(calendarCountry = countries[(i + 1) % countries.size].first) }
                        }
                    )
                    SettingsToggleRow(
                        uiText("Airing Today: Leave Out News and Talk Shows"),
                        uiText("Also sports and panel shows"),
                        s.calendarSkipNewsTalk,
                        { update { it.copy(calendarSkipNewsTalk = !it.calendarSkipNewsTalk) } }
                    )
                    SettingsToggleRow(
                        uiText("Airing Today: Include Japanese Anime"),
                        uiText(
                            "Anime that airs first in Japan is in neither the country list nor the " +
                                "streaming list, so it never appears without this"
                        ),
                        s.calendarJapanAnime,
                        { update { it.copy(calendarJapanAnime = !it.calendarJapanAnime) } }
                    )
                }
            }
            item(key = "data") {
                SettingsGroupCard(title = uiText("Your Shows")) {
                    SettingsActionRow(
                        title = uiText("Look Up All Shows Again"),
                        subtitle = if (state.loading) uiText("Looking up…") else
                            (if (follows.size == 1) uiText("%1\$d shows and movies on your Calendar · %2\$d bell rung", state.showCount, follows.size)
                            else uiText("%1\$d shows and movies on your Calendar · %2\$d bells rung", state.showCount, follows.size)) +
                                if (hiddenShows.isNotEmpty()) uiText(" · %1\$d hidden", hiddenShows.size) else "",
                        onClick = {
                            calendar.refresh(force = true)
                            LiveTvNotice.show(uiText(context, "Looking up your shows again"))
                        }
                    )
                }
            }
        }
    }
}
