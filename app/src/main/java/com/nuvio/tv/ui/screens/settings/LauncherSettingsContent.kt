package com.nuvio.tv.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.launcher.BannerSource
import com.nuvio.tv.launcher.HomeButton
import com.nuvio.tv.launcher.HomeButtonStatus
import com.nuvio.tv.launcher.HomeButtonTest
import com.nuvio.tv.launcher.HomeTest
import com.nuvio.tv.launcher.InstalledApps
import com.nuvio.tv.launcher.LAUNCHER_LIVE_ROW_KEY
import com.nuvio.tv.launcher.LauncherEntryPoint
import com.nuvio.tv.launcher.LauncherSettings
import com.nuvio.tv.launcher.LauncherText
import com.nuvio.tv.launcher.LauncherWeather
import com.nuvio.tv.launcher.LiveLookPreview
import com.nuvio.tv.launcher.LiveRowLook
import com.nuvio.tv.launcher.TvKind
import com.nuvio.tv.launcher.WeatherCity
import com.nuvio.tv.launcher.homeApps
import com.nuvio.tv.launcher.moved
import com.nuvio.tv.launcher.rememberAppIcon
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint
import com.nuvio.tv.livetv.ui.TextInputDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** What is open on the right side of the page. */
private enum class LauncherPane { LAYOUT, MENU, APPS, ROWS, LOOK, LIVE_SOURCE, BANNER_SOURCES, INTERVAL, SONG, CITY, CITY_RESULTS, TEMPERATURE, PICKER, OVER, ACCESS, GRAY, PHONE, PHONE_QR, ADDRESS_QR, LEAVE, DONE }

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Settings, Launcher: the Home button, and everything the launcher's look adds to Home. */
@Composable
fun LauncherSettingsContent(initialFocusRequester: FocusRequester? = null) {
    val context = LocalContext.current
    val s by LauncherSettings.state.collectAsState()
    val status by HomeButton.status.collectAsState()
    val test by HomeButton.test.collectAsState()
    val scope = rememberCoroutineScope()
    val kind = remember { HomeButton.kind(context) }
    val liveTv = remember { EntryPointAccessors.fromApplication(context.applicationContext, LiveTvStartupEntryPoint::class.java) }
    val prefs = remember { liveTv.liveTvPreferences() }
    val live by prefs.settings.collectAsStateWithLifecycle(initialValue = null)
    val choices = remember { EntryPointAccessors.fromApplication(context.applicationContext, LauncherEntryPoint::class.java).homeRowChoices() }
    val remote = remember { EntryPointAccessors.fromApplication(context.applicationContext, LauncherEntryPoint::class.java).watchRemote() }
    val address by com.nuvio.tv.link.ui.tvAddress(remote)
    val installed by InstalledApps.apps.collectAsState()
    val profileId by liveTv.profileManager().activeProfileId.collectAsState()
    var pane by remember { mutableStateOf<LauncherPane?>(null) }
    var askedPicker by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<WeatherCity>?>(null) }
    var searching by remember { mutableStateOf(false) }
    val close = { pane = null }
    val byHand = if (HomeButton.overAppsHelps) LauncherPane.OVER else LauncherPane.ACCESS
    val setupPane = when (kind) {
        TvKind.ANDROID_TV -> LauncherPane.PICKER
        TvKind.GOOGLE_TV -> LauncherPane.PHONE
        TvKind.FIRE_TV -> LauncherPane.PHONE
    }

    LaunchedEffect(Unit) {
        InstalledApps.start(context)
        HomeButton.refresh(context)
    }
    // Coming back from the TV's own pages: see what was chosen there, and say what is left to do.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val watch = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            HomeButton.refresh(context)
            val settingUp = pane == LauncherPane.PICKER || pane == LauncherPane.OVER || pane == LauncherPane.ACCESS || pane == LauncherPane.GRAY
            if (settingUp && HomeButton.status.value == HomeButtonStatus.READY) pane = LauncherPane.DONE
            else if (pane == LauncherPane.PICKER && askedPicker) pane = LauncherPane.PHONE
            askedPicker = false
        }
        lifecycle.addObserver(watch)
        onDispose { lifecycle.removeObserver(watch) }
    }

    // The TV can be a moment late in telling that the switch is on.
    LaunchedEffect(status) { if ((pane == LauncherPane.OVER || pane == LauncherPane.PHONE_QR) && kind != TvKind.FIRE_TV && status == HomeButtonStatus.READY) pane = LauncherPane.DONE }

    val layouts = remember {
        EntryPointAccessors.fromApplication(context.applicationContext, com.nuvio.tv.livetv.ui.LiveCornerEntryPoint::class.java).layoutPreferences()
    }
    val layout by layouts.selectedLayout.collectAsStateWithLifecycle(initialValue = com.nuvio.tv.domain.model.HomeLayout.MODERN)
    val liveShown = live?.let { it.showInSidebar && profileId !in it.homeRowHiddenProfiles } == true && !(s.arrangesRows && LAUNCHER_LIVE_ROW_KEY in s.hiddenRows)
    val groups by remember(liveShown) { if (liveShown) choices.groups else flowOf(emptyList()) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val favorites = stringResource(R.string.iptv_settings_favorites)
    val recent = stringResource(R.string.iptv_settings_recently_watched)
    val source = live?.homeRowSource.orEmpty().ifBlank { "favorites" }
    val onHome = remember(installed, s.homeApps) { homeApps(installed.orEmpty(), s.homeApps) }
    val curioOn = live?.let { SideMenuPages.CURIO !in SideMenuPages.hidden(it.sideMenuHidden) } != false

    SettingsPageColumn {
        SettingsGroupCard(title = stringResource(R.string.launcher_group_home)) {
            SettingsToggleRow(
                title = stringResource(R.string.launcher_use),
                subtitle = stringResource(R.string.launcher_use_help),
                checked = s.useAsHome,
                onToggle = {
                    if (s.useAsHome) pane = LauncherPane.LEAVE else {
                        HomeButton.turnOn(context)
                        pane = if (HomeButton.status.value == HomeButtonStatus.READY) LauncherPane.DONE else setupPane
                    }
                },
                modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
            )
            if (s.useAsHome) {
                SettingsActionRow(
                    title = stringResource(R.string.launcher_button),
                    subtitle = stringResource(
                        when (status) {
                            HomeButtonStatus.READY -> R.string.launcher_button_ready_help
                            HomeButtonStatus.NEEDS_SETUP -> R.string.launcher_button_needs_help
                            HomeButtonStatus.STOPPED -> R.string.launcher_button_stopped_help
                        }
                    ),
                    value = stringResource(
                        when (status) {
                            HomeButtonStatus.READY -> R.string.launcher_button_ready
                            HomeButtonStatus.NEEDS_SETUP -> R.string.launcher_button_needs
                            HomeButtonStatus.STOPPED -> R.string.launcher_button_stopped
                        }
                    ),
                    valueColor = if (status == HomeButtonStatus.STOPPED) NuvioTheme.colors.Error else NuvioTheme.colors.TextSecondary,
                    onClick = { pane = setupPane }
                )
                SettingsActionRow(
                    title = stringResource(R.string.launcher_test),
                    subtitle = stringResource(R.string.launcher_test_help),
                    onClick = { HomeButton.startTest() }
                )
                SettingsToggleRow(
                    title = stringResource(R.string.launcher_boot),
                    subtitle = stringResource(R.string.launcher_boot_help),
                    checked = s.openOnBoot,
                    onToggle = { LauncherSettings.update { it.copy(openOnBoot = !it.openOnBoot) } }
                )
            }
            SettingsActionRow(
                title = stringResource(R.string.watch_link_address),
                subtitle = stringResource(R.string.watch_web_address_help),
                value = address ?: stringResource(R.string.watch_link_unavailable),
                onClick = { pane = LauncherPane.ADDRESS_QR }
            )
        }
        SettingsGroupCard(title = stringResource(R.string.launcher_group_rows)) {
            SettingsActionRow(
                title = stringResource(R.string.launcher_layout),
                subtitle = stringResource(R.string.launcher_layout_help),
                value = stringResource(HomeLayoutChoice.of(layout, s.newHome).title),
                onClick = { pane = LauncherPane.LAYOUT }
            )
            if (s.newHome) {
                SettingsToggleRow(
                    title = stringResource(R.string.launcher_show_apps),
                    subtitle = stringResource(R.string.launcher_show_apps_help),
                    checked = s.showApps,
                    onToggle = { LauncherSettings.update { it.copy(showApps = !it.showApps) } }
                )
                if (s.showApps) SettingsActionRow(
                    title = stringResource(R.string.launcher_pick_apps),
                    subtitle = stringResource(R.string.launcher_pick_apps_help),
                    value = stringResource(R.string.launcher_on_home, onHome.size),
                    onClick = { pane = LauncherPane.APPS }
                )
                if (liveShown) {
                    SettingsActionRow(
                        title = stringResource(R.string.launcher_live_look),
                        subtitle = stringResource(lookText(s.liveLook).second),
                        value = stringResource(lookText(s.liveLook).first),
                        onClick = { pane = LauncherPane.LOOK }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.launcher_live_source),
                        subtitle = stringResource(R.string.launcher_live_source_help),
                        value = when (source) {
                            "favorites" -> favorites
                            "recent" -> recent
                            else -> groups.firstOrNull { it.id == source }?.name.orEmpty()
                        },
                        onClick = { pane = LauncherPane.LIVE_SOURCE }
                    )
                }
                if (s.arrangesRows) SettingsActionRow(
                    title = stringResource(R.string.launcher_rows),
                    subtitle = stringResource(R.string.launcher_rows_help),
                    value = stringResource(R.string.launcher_rows_count, s.knownRows.count { it.first !in s.hiddenRows }),
                    onClick = { pane = LauncherPane.ROWS }
                )
            }
        }
        if (s.newHome) {
            SettingsGroupCard(title = stringResource(R.string.launcher_group_banner)) {
                SettingsToggleRow(
                    title = stringResource(R.string.launcher_banner),
                    subtitle = stringResource(R.string.launcher_banner_help),
                    checked = s.rotatingBanner,
                    onToggle = { LauncherSettings.update { it.copy(rotatingBanner = !it.rotatingBanner) } }
                )
                if (s.rotatingBanner) {
                    SettingsActionRow(
                        title = stringResource(R.string.launcher_banner_sources),
                        subtitle = stringResource(R.string.launcher_banner_sources_help),
                        value = BannerSource.entries.filter { it in s.bannerSources && (it != BannerSource.CURIO || curioOn) }
                            .map { stringResource(sourceText(it)) }.joinToString(", "),
                        onClick = { pane = LauncherPane.BANNER_SOURCES }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.launcher_banner_interval),
                        subtitle = stringResource(R.string.launcher_banner_interval_help),
                        value = stringResource(R.string.launcher_seconds, s.bannerSeconds),
                        onClick = { pane = LauncherPane.INTERVAL }
                    )
                }
            }
            SettingsGroupCard(title = stringResource(R.string.launcher_group_bar)) {
                SettingsActionRow(
                    title = stringResource(R.string.launcher_menu_place),
                    subtitle = stringResource(if (s.sideMenu) R.string.launcher_menu_side_help else R.string.launcher_menu_top_help),
                    value = stringResource(if (s.sideMenu) R.string.launcher_menu_side else R.string.launcher_menu_top),
                    onClick = { pane = LauncherPane.MENU }
                )
                SettingsToggleRow(
                    title = stringResource(R.string.launcher_collapse),
                    subtitle = stringResource(
                        if (s.sideMenu) { if (s.collapseBar) R.string.launcher_collapse_side_on else R.string.launcher_collapse_side_off }
                        else if (s.collapseBar) R.string.launcher_collapse_on else R.string.launcher_collapse_off
                    ),
                    checked = s.collapseBar,
                    onToggle = { LauncherSettings.update { it.copy(collapseBar = !it.collapseBar) } }
                )
            }
            SettingsGroupCard(title = stringResource(R.string.launcher_group_clock)) {
                SettingsToggleRow(
                    title = stringResource(R.string.launcher_weather),
                    subtitle = stringResource(R.string.launcher_weather_help),
                    checked = s.weather,
                    onToggle = { LauncherSettings.update { it.copy(weather = !it.weather) } }
                )
                if (s.weather) {
                    SettingsActionRow(
                        title = stringResource(R.string.launcher_city),
                        subtitle = stringResource(R.string.launcher_city_help),
                        value = s.city?.name?.substringBefore(',') ?: stringResource(R.string.launcher_city_none),
                        onClick = { pane = LauncherPane.CITY }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.launcher_temperature),
                        subtitle = stringResource(R.string.launcher_temperature_help),
                        value = if (s.fahrenheit) "°F" else "°C",
                        onClick = { pane = LauncherPane.TEMPERATURE }
                    )
                }
                SettingsToggleRow(
                    title = stringResource(R.string.launcher_song),
                    subtitle = stringResource(R.string.launcher_song_help),
                    checked = s.nowPlaying,
                    onToggle = { LauncherSettings.update { it.copy(nowPlaying = !it.nowPlaying) } }
                )
                if (s.nowPlaying) SettingsActionRow(
                    title = stringResource(R.string.launcher_song_time),
                    subtitle = stringResource(R.string.launcher_song_time_help),
                    value = songTime(s.songMinutes),
                    onClick = { pane = LauncherPane.SONG }
                )
                SettingsToggleRow(
                    title = stringResource(R.string.launcher_shortcuts),
                    subtitle = stringResource(if (kind == TvKind.FIRE_TV) R.string.launcher_shortcuts_fire else R.string.launcher_shortcuts_help),
                    checked = s.shortcuts,
                    onToggle = { LauncherSettings.update { it.copy(shortcuts = !it.shortcuts) } }
                )
            }
        }
        if (s.useAsHome) SettingsGroupCard(title = stringResource(R.string.launcher_group_back)) {
            SettingsActionRow(
                title = stringResource(R.string.launcher_back),
                subtitle = stringResource(R.string.launcher_back_help),
                onClick = { pane = LauncherPane.LEAVE }
            )
        }
    }

    val later = {
        pane = null
        Toast.makeText(context, context.getString(R.string.launcher_later_note), Toast.LENGTH_SHORT).show()
    }
    fun open(worked: Boolean) {
        if (!worked) Toast.makeText(context, context.getString(R.string.launcher_cannot_open), Toast.LENGTH_SHORT).show()
    }
    when (pane) {
        null -> Unit
        LauncherPane.LAYOUT -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.launcher_layout),
            options = HomeLayoutChoice.entries.map { SettingsPickerOption(it, stringResource(it.title), description = stringResource(it.description)) },
            selectedValue = HomeLayoutChoice.of(layout, s.newHome),
            onOptionSelected = { picked ->
                scope.launch { layouts.setLayout(picked.layout, nuvioOne = picked == HomeLayoutChoice.NUVIO_ONE) }
                close()
            },
            onDismiss = close
        )
        LauncherPane.APPS -> SettingsPane(stringResource(R.string.launcher_pick_apps), close, wide = true, subtitle = stringResource(R.string.launcher_pick_apps_keys)) {
            val names = onHome.map { it.packageName }
            val rest = installed.orEmpty().filter { it.packageName !in names }
            OrderList(
                items = onHome.map { OrderItem(it.packageName, it.name, true) } + rest.map { OrderItem(it.packageName, it.name, false) },
                leading = { AppPicture(it) },
                onToggle = { item -> LauncherSettings.update { it.copy(homeApps = if (item.on) names - item.key else names + item.key) } },
                onMove = { item, by -> LauncherSettings.update { it.copy(homeApps = moved(names, names.indexOf(item.key), by)) } },
                canMove = { item ->
                    item.on.also { if (!it) Toast.makeText(context, context.getString(R.string.launcher_turn_on_first), Toast.LENGTH_SHORT).show() }
                }
            )
        }
        LauncherPane.ROWS -> SettingsPane(stringResource(R.string.launcher_rows), close, wide = true, subtitle = stringResource(R.string.launcher_rows_keys)) {
            if (s.knownRows.isEmpty()) LauncherText(stringResource(R.string.launcher_rows_empty), maxLines = 3, color = NuvioTheme.colors.TextSecondary)
            else OrderList(
                items = s.rowsInOrder.map { (key, title) -> OrderItem(key, title, key !in s.hiddenRows) },
                leading = null,
                onToggle = { item ->
                    LauncherSettings.update { now ->
                        val hidden = if (item.on) now.hiddenRows + item.key else now.hiddenRows - item.key
                        // Home always keeps a row to be on.
                        if (now.knownRows.all { it.first in hidden }) now else now.copy(hiddenRows = hidden)
                    }
                },
                onMove = { item, by ->
                    LauncherSettings.update { now ->
                        val rows = now.rowsInOrder.let { all -> moved(all, all.indexOfFirst { it.first == item.key }, by) }
                        // A row that isn't on Home right now (its add-on is off, say) keeps its place in the order.
                        val names = rows.map { it.first }
                        now.copy(knownRows = rows, rowOrder = names + now.rowOrder.filter { it !in names })
                    }
                },
                canMove = { true }
            )
        }
        LauncherPane.LOOK -> SettingsPane(stringResource(R.string.launcher_live_look), close, wide = true) {
            var shown by remember { mutableStateOf(s.liveLook) }
            val here = remember { FocusRequester() }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LiveLookPreview(shown, Modifier.fillMaxWidth().height(118.dp).padding(bottom = 4.dp))
                LiveRowLook.entries.forEach { look ->
                    val (name, help) = lookText(look)
                    SettingsHostRow(
                        title = stringResource(name), help = stringResource(help), selected = look == s.liveLook,
                        value = if (look == s.liveLook) "✓" else null,
                        onFocused = { shown = look },
                        modifier = if (look == s.liveLook) Modifier.focusRequester(here) else Modifier,
                        onClick = { LauncherSettings.update { it.copy(liveLook = look) }; close() }
                    )
                }
            }
            LaunchedEffect(Unit) { here.requestFocusAfterFrames() }
        }
        LauncherPane.LIVE_SOURCE -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.launcher_live_source),
            options = listOf(SettingsPickerOption("favorites", favorites), SettingsPickerOption("recent", recent)) +
                groups.map { SettingsPickerOption(it.id, it.name, description = it.playlist) },
            selectedValue = source,
            onOptionSelected = { picked -> scope.launch { prefs.updateSettings { it.copy(homeRowSource = picked) } }; close() },
            onDismiss = close
        )
        LauncherPane.BANNER_SOURCES -> SettingsPane(
            stringResource(R.string.launcher_banner_sources), close, wide = true, subtitle = stringResource(R.string.launcher_source_keep_one)
        ) {
            val first = remember { FocusRequester() }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BannerSource.entries.forEach { item ->
                    val usable = item != BannerSource.CURIO || curioOn
                    SettingsHostRow(
                        title = stringResource(sourceText(item)),
                        help = if (usable) null else stringResource(R.string.launcher_source_curio_off),
                        checked = usable && item in s.bannerSources,
                        enabled = usable,
                        modifier = if (item == BannerSource.TRENDING) Modifier.focusRequester(first) else Modifier,
                        onClick = {
                            val next = if (item in s.bannerSources) s.bannerSources - item else s.bannerSources + item
                            if (next.any { it != BannerSource.CURIO || curioOn }) LauncherSettings.update { it.copy(bannerSources = next) }
                            else Toast.makeText(context, context.getString(R.string.launcher_source_keep_one), Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
            LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
        }
        LauncherPane.INTERVAL -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.launcher_banner_interval),
            options = LauncherSettings.BANNER_SECONDS.map { SettingsPickerOption(it, stringResource(R.string.launcher_seconds, it)) },
            selectedValue = s.bannerSeconds,
            onOptionSelected = { picked -> LauncherSettings.update { it.copy(bannerSeconds = picked) }; close() },
            onDismiss = close
        )
        LauncherPane.SONG -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.launcher_song_time),
            options = LauncherSettings.SONG_MINUTES.map { SettingsPickerOption(it, songTime(it)) },
            selectedValue = s.songMinutes,
            onOptionSelected = { picked -> LauncherSettings.update { it.copy(songMinutes = picked) }; close() },
            onDismiss = close
        )
        LauncherPane.MENU -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.launcher_menu_place),
            options = listOf(
                SettingsPickerOption(false, stringResource(R.string.launcher_menu_top), description = stringResource(R.string.launcher_menu_top_help)),
                SettingsPickerOption(true, stringResource(R.string.launcher_menu_side), description = stringResource(R.string.launcher_menu_side_help))
            ),
            selectedValue = s.sideMenu,
            onOptionSelected = { picked -> LauncherSettings.update { it.copy(sideMenu = picked) }; close() },
            onDismiss = close
        )
        LauncherPane.TEMPERATURE -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.launcher_temperature),
            options = listOf(SettingsPickerOption(true, "°F"), SettingsPickerOption(false, "°C")),
            selectedValue = s.fahrenheit,
            onOptionSelected = { picked -> LauncherSettings.update { it.copy(fahrenheit = picked) }; close() },
            onDismiss = close
        )
        LauncherPane.CITY -> TextInputDialog(
            title = stringResource(R.string.launcher_city),
            initial = s.city?.name?.substringBefore(',').orEmpty(),
            hint = stringResource(R.string.launcher_city_hint),
            confirmLabel = stringResource(R.string.launcher_city_search),
            onDismiss = close,
            onConfirm = { typed ->
                if (typed.isBlank()) {
                    LauncherSettings.update { it.copy(city = null) }
                    close()
                } else {
                    searching = true
                    found = null
                    pane = LauncherPane.CITY_RESULTS
                    scope.launch {
                        found = LauncherWeather.search(typed, java.util.Locale.getDefault().language)
                        searching = false
                    }
                }
            }
        )
        LauncherPane.CITY_RESULTS -> SettingsPane(stringResource(R.string.launcher_city), close, wide = true) {
            val first = remember { FocusRequester() }
            val cities = found
            when {
                searching -> LauncherText(stringResource(R.string.launcher_city_searching), color = NuvioTheme.colors.TextSecondary)
                cities.isNullOrEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LauncherText(
                        stringResource(if (cities == null) R.string.launcher_city_failed else R.string.launcher_city_no_match),
                        maxLines = 3, color = NuvioTheme.colors.TextSecondary
                    )
                    SettingsDialogActionButton(
                        stringResource(R.string.launcher_city_search), { pane = LauncherPane.CITY }, primary = true, modifier = Modifier.focusRequester(first)
                    )
                }
                else -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    cities.forEachIndexed { index, city ->
                        SettingsHostRow(
                            title = city.name.substringBefore(','), help = city.name.substringAfter(", ", ""),
                            modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                            onClick = { LauncherSettings.update { it.copy(city = city) }; close() }
                        )
                    }
                }
            }
            LaunchedEffect(searching, cities) { if (!searching) first.requestFocusAfterFrames() }
        }
        LauncherPane.PICKER -> SetupPane(
            R.string.launcher_setup_picker, R.string.launcher_setup_picker_text, onBack = later,
            buttons = buildList {
                add(R.string.launcher_continue to {
                    askedPicker = true
                    open(context.findActivity()?.let(HomeButton::openPicker) == true)
                })
                // It was tried and the TV still opens its own Home.
                if (status == HomeButtonStatus.STOPPED || test == HomeTest.FAILED) add(R.string.launcher_notice_instead to { pane = LauncherPane.PHONE })
                add(R.string.launcher_not_now to later)
            }
        )
        LauncherPane.OVER -> SetupPane(
            R.string.launcher_setup_access, R.string.launcher_setup_over_text, onBack = later,
            facts = listOf(R.string.launcher_setup_over_fact, R.string.launcher_setup_fact_2, R.string.launcher_setup_fact_3),
            buttons = listOf(
                R.string.launcher_open_over to { open(HomeButton.openOverApps(context)) },
                R.string.launcher_use_accessibility to { pane = LauncherPane.ACCESS },
                R.string.launcher_not_now to later
            )
        )
        LauncherPane.ACCESS -> SetupPane(
            R.string.launcher_setup_access, R.string.launcher_setup_access_text, onBack = later,
            facts = listOf(R.string.launcher_setup_fact_1, R.string.launcher_setup_fact_2, R.string.launcher_setup_fact_3),
            buttons = listOf(
                R.string.launcher_open_accessibility to { open(HomeButton.openAccessibility(context)) },
                R.string.launcher_grayed_out to { pane = LauncherPane.GRAY },
                R.string.launcher_not_now to later
            )
        )
        LauncherPane.GRAY -> SetupPane(
            R.string.launcher_setup_gray, R.string.launcher_setup_gray_text, onBack = { pane = LauncherPane.ACCESS },
            buttons = listOf(
                R.string.launcher_open_app_info to { open(HomeButton.openAppInfo(context)) },
                R.string.action_back to { pane = LauncherPane.ACCESS }
            )
        )
        LauncherPane.PHONE -> SetupPane(
            R.string.launcher_setup_phone, if (kind == TvKind.FIRE_TV) R.string.launcher_setup_phone_text else R.string.launcher_setup_phone_text_google, onBack = later, numbered = true,
            facts = listOf(if (kind == TvKind.FIRE_TV) R.string.launcher_setup_phone_1 else R.string.launcher_setup_phone_1_google, R.string.launcher_setup_phone_2, R.string.launcher_setup_phone_3),
            note = address?.let { stringResource(R.string.watch_link_address) + ": " + it },
            buttons = buildList {
                add(R.string.watch_web_show to { pane = LauncherPane.PHONE_QR })
                if (kind != TvKind.FIRE_TV) add(R.string.launcher_without_phone to { pane = byHand })
                add(R.string.launcher_not_now to later)
            }
        )
        LauncherPane.PHONE_QR -> com.nuvio.tv.link.ui.WatchQrDialog(remote, home = true) { pane = LauncherPane.PHONE }
        LauncherPane.ADDRESS_QR -> com.nuvio.tv.link.ui.WatchQrDialog(remote, onDismiss = close)
        LauncherPane.LEAVE -> SetupPane(
            R.string.launcher_back_title, R.string.launcher_back_text, onBack = close,
            buttons = listOf(
                R.string.launcher_back_yes to { HomeButton.turnOff(context); close() },
                R.string.launcher_back_no to close
            )
        )
        LauncherPane.DONE -> SetupPane(
            R.string.launcher_setup_done, R.string.launcher_setup_done_text, onBack = close,
            buttons = listOf(
                R.string.launcher_test to { close(); HomeButton.startTest() },
                R.string.launcher_done to close
            )
        )
    }

    if (test != HomeTest.OFF) HomeButtonTest(
        kind = kind, test = test,
        onGoHome = { HomeButton.endTest(); HomeButton.goHome() },
        onSetUp = { pane = setupPane; HomeButton.endTest() },
        onClose = { HomeButton.endTest() }
    )
}

private fun lookText(look: LiveRowLook): Pair<Int, Int> = when (look) {
    LiveRowLook.LOGOS -> R.string.launcher_look_logos to R.string.launcher_look_logos_help
    LiveRowLook.SLIM -> R.string.launcher_look_slim to R.string.launcher_look_slim_help
    LiveRowLook.PICTURES -> R.string.launcher_look_pictures to R.string.launcher_look_pictures_help
    LiveRowLook.NEXT -> R.string.launcher_look_next to R.string.launcher_look_next_help
}

private fun sourceText(source: BannerSource): Int = when (source) {
    BannerSource.TRENDING -> R.string.launcher_source_trending
    BannerSource.TOP -> R.string.launcher_source_top
    BannerSource.CURIO -> R.string.launcher_source_curio
}

/** One step of the Home button setup, with what it means and what can be done. */
@Composable
private fun SetupPane(
    title: Int, text: Int, onBack: () -> Unit, buttons: List<Pair<Int, () -> Unit>>,
    facts: List<Int> = emptyList(), numbered: Boolean = false, note: String? = null
) = SettingsPane(stringResource(title), onBack, wide = true) {
    val first = remember(title) { FocusRequester() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LauncherText(stringResource(text), size = 14f, maxLines = 6, color = NuvioTheme.colors.TextSecondary)
        facts.forEachIndexed { index, fact ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LauncherText(if (numbered) "${index + 1}" else "✓", weight = FontWeight.Bold, color = NuvioTheme.colors.Secondary)
                LauncherText(stringResource(fact), maxLines = 3)
            }
        }
        note?.let { LauncherText(it, weight = FontWeight.Bold) }
        Spacer(Modifier.height(4.dp))
        buttons.forEachIndexed { index, (label, act) ->
            SettingsDialogActionButton(stringResource(label), act, primary = index == 0, modifier = if (index == 0) Modifier.focusRequester(first) else Modifier)
        }
    }
    LaunchedEffect(title) { first.requestFocusAfterFrames() }
}

internal data class OrderItem(val key: String, val name: String, val on: Boolean)

@Composable
private fun AppPicture(packageName: String) {
    val icon = rememberAppIcon(packageName)
    Box(Modifier.size(26.dp).clip(CircleShape).background(NuvioTheme.colors.BackgroundElevated)) {
        if (icon != null) Image(icon.asImageBitmap(), null, Modifier.size(26.dp))
    }
}

/** A list where OK switches an item and holding OK picks it up, to be moved with Up and Down. */
@Composable
internal fun OrderList(
    items: List<OrderItem>, leading: (@Composable (String) -> Unit)?,
    onToggle: (OrderItem) -> Unit, onMove: (OrderItem, Int) -> Unit, canMove: (OrderItem) -> Boolean
) {
    val list = rememberLazyListState()
    val first = remember { FocusRequester() }
    var moving by remember { mutableStateOf<String?>(null) }
    // The release that ends a hold must not switch the item as well.
    var held by remember { mutableStateOf(false) }
    val focus = remember { HashMap<String, FocusRequester>() }
    LaunchedEffect(items, moving) {
        val at = items.indexOfFirst { it.key == moving }
        if (at < 0) return@LaunchedEffect
        val seen = list.layoutInfo.visibleItemsInfo
        if (seen.isNotEmpty() && (at <= seen.first().index || at >= seen.last().index)) list.scrollToItem((at - 3).coerceAtLeast(0))
        focus[moving]?.requestFocusAfterFrames(1)
    }
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(items, key = { it.key }) { item ->
            val here = moving == item.key
            SettingsHostRow(
                title = item.name, help = null, checked = if (here) null else item.on, selected = here,
                value = if (here) stringResource(R.string.launcher_move_keys) else null,
                valueColor = NuvioTheme.colors.Secondary,
                leading = leading?.let { draw -> { draw(item.key) } },
                modifier = Modifier
                    .focusRequester(focus.getOrPut(item.key) { FocusRequester() })
                    .then(if (item.key == items.firstOrNull()?.key) Modifier.focusRequester(first) else Modifier)
                    .onPreviewKeyEvent { e ->
                        val down = e.type == KeyEventType.KeyDown
                        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                        when {
                            ok && down && e.nativeKeyEvent.repeatCount > 0 -> {
                                if (!held && moving == null && e.nativeKeyEvent.isLongPress) { held = true; if (canMove(item)) moving = item.key }
                                true
                            }
                            ok && !down && held -> { held = false; true }
                            ok && moving != null -> { if (!down) moving = null; true }
                            moving != null && (e.key == Key.DirectionUp || e.key == Key.DirectionDown) -> {
                                if (down) onMove(item, if (e.key == Key.DirectionUp) -1 else 1)
                                true
                            }
                            moving != null && (e.key == Key.DirectionLeft || e.key == Key.DirectionRight) -> true
                            moving != null && e.key == Key.Back -> { if (!down) moving = null; true }
                            else -> false
                        }
                    },
                onClick = { onToggle(item) }
            )
        }
    }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
}

@Composable
private fun songTime(minutes: Int): String =
    if (minutes == 0) stringResource(R.string.launcher_song_always) else stringResource(R.string.launcher_minutes, minutes)
