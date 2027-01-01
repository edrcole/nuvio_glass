package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.nuvio.tv.R
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.ui.screens.account.AccountSettingsRows
import com.nuvio.tv.ui.screens.account.AccountViewModel
import com.nuvio.tv.ui.screens.account.AuthQrSignInScreen
import com.nuvio.tv.ui.screens.addon.AddonManagerScreen
import com.nuvio.tv.ui.screens.addon.CatalogOrderScreen
import com.nuvio.tv.ui.screens.collection.CollectionManagementScreen
import com.nuvio.tv.ui.screens.party.PartySettingsContent
import com.nuvio.tv.ui.screens.plugin.PluginScreen
import com.nuvio.tv.ui.screens.profile.ProfileSelectionMode
import com.nuvio.tv.ui.screens.profile.ProfileSelectionScreen
import com.nuvio.tv.ui.screens.curio.WatchStatsScreen

/** Pages of their own that open on the right of the one they belong to. */
private enum class SettingsSide { PROFILES, STATS, ADDONS, PLUGINS, CATALOG_ORDER, COLLECTIONS, SIGN_IN, SUPPORTERS, LICENSES }

/** What's in the middle for each page. */
@Composable
internal fun NewSettingsPage(
    page: SettingsCategory,
    host: SettingsHostState,
    essential: Boolean,
    mainProfile: Boolean,
    addonsReadOnly: Boolean,
    links: SettingsLinks,
    modes: ExperienceModeSettingsViewModel
) {
    var side by remember { mutableStateOf<SettingsSide?>(null) }
    var catalogOrderPageId by remember { mutableStateOf<String?>(null) }
    when (page) {
        SettingsCategory.ACCOUNT -> AccountPage(mainProfile) { side = SettingsSide.SIGN_IN }
        SettingsCategory.PROFILES -> ProfileSettingsContent(
            onManageProfiles = { side = SettingsSide.PROFILES }, onOpenStats = { side = SettingsSide.STATS }
        )
        SettingsCategory.WATCH_PARTY -> PartySettingsContent(onOpen = links.watchParty)
        SettingsCategory.APPEARANCE -> ThemeSettingsContent()
        SettingsCategory.LIQUID_GLASS -> LiquidGlassSettingsContent()
        SettingsCategory.LAYOUT -> LayoutSettingsContent(essentialMode = essential)
        SettingsCategory.PLAYBACK -> if (essential) EssentialPlaybackSettingsContent() else PlaybackSettingsContent(initialFocusRequester = null)
        SettingsCategory.EXPERIENCE -> EssentialAdvancedSettingsContent(modes, null)
        SettingsCategory.ADVANCED ->
            if (essential) EssentialAdvancedSettingsContent(modes, null) else AdvancedSettingsContent(experienceModeViewModel = modes)
        SettingsCategory.INTEGRATION -> IntegrationsPage(host)
        SettingsCategory.CONTENT_DISCOVERY -> ContentDiscoverySettingsContent(
            onNavigateToAddons = { side = SettingsSide.ADDONS },
            onNavigateToPlugins = { side = SettingsSide.PLUGINS },
            onNavigateToCatalogOrder = {
                catalogOrderPageId = null
                com.nuvio.tv.ui.screens.addon.CatalogOrderViewModel.pendingCustomPageId = null
                side = SettingsSide.CATALOG_ORDER
            },
            onNavigateToCatalogOrderPage = { pageId ->
                catalogOrderPageId = pageId
                com.nuvio.tv.ui.screens.addon.CatalogOrderViewModel.pendingCustomPageId = pageId
                side = SettingsSide.CATALOG_ORDER
            },
            onNavigateToCollections = { side = SettingsSide.COLLECTIONS },
            showPlugins = AppFeaturePolicy.pluginsEnabled && !essential,
            showCatalogOrder = !addonsReadOnly && !essential,
            showCollections = !essential,
            initialFocusRequester = null
        )
        SettingsCategory.TRACKING -> TrackingSettingsContent()
        SettingsCategory.LIVE_TV -> LiveTvSettingsContent(page = LiveTvPage.ALL, only = LIVE_TV_SECTIONS)
        SettingsCategory.ON_DEMAND -> LiveTvSettingsContent(page = LiveTvPage.ON_DEMAND)
        SettingsCategory.LIBRARY -> LibrarySettingsContent()
        SettingsCategory.YOUTUBE -> YouTubeSettingsContent()
        SettingsCategory.SIDE_MENU -> SideMenuSettingsContent()
        SettingsCategory.LAUNCHER -> LauncherSettingsContent()
        SettingsCategory.CALENDAR -> CalendarSettingsContent()
        SettingsCategory.CURIO -> CurioSettingsContent()
        SettingsCategory.REMOTE_BUTTONS -> com.nuvio.tv.remote.ui.RemoteButtonsSettingsContent()
        SettingsCategory.SPORTS -> SportsSettingsContent(onOpenTeams = links.sportsTeams)
        SettingsCategory.VPN -> VpnSettingsContent(initialFocusRequester = null)
        SettingsCategory.ABOUT -> AboutSettingsContent(
            onNavigateToSupportersContributors = { side = SettingsSide.SUPPORTERS },
            onNavigateToLicensesAttributions = { side = SettingsSide.LICENSES }
        )
        SettingsCategory.DEBUG -> DebugSettingsContent()
    }
    val open = side ?: return
    val close = { side = null }
    SettingsPane(title = "", onDismiss = close, wide = true, bare = true) {
        OwnViewModels {
            when (open) {
                SettingsSide.PROFILES -> ProfileSelectionScreen(
                    onProfileSelected = {}, screenMode = ProfileSelectionMode.Management, onBackPress = close
                )
                SettingsSide.STATS -> WatchStatsScreen(onClose = close, standalone = true)
                SettingsSide.ADDONS -> AddonManagerScreen(onBackPress = close)
                SettingsSide.PLUGINS -> PluginScreen(onBackPress = close)
                SettingsSide.CATALOG_ORDER -> CatalogOrderScreen(
                    customPageId = catalogOrderPageId,
                    onBackPress = close
                )
                SettingsSide.COLLECTIONS -> CollectionManagementScreen(onNavigateToEditor = links.collectionEditor, onBack = close)
                SettingsSide.SIGN_IN -> AuthQrSignInScreen(onBackPress = close)
                SettingsSide.SUPPORTERS -> SupportersContributorsScreen(onBackPress = close)
                SettingsSide.LICENSES -> LicensesAttributionsScreen(onBackPress = close)
            }
        }
    }
}

/** A page's own edge: small on the right side of Settings, where it only has half the screen. */
@Composable
internal fun settingsSideEdge(usual: Dp): Dp = if (LocalSettingsPane.current != null) minOf(usual, 22.dp) else usual

/** Starts whatever opens on the right from scratch each time, the way a page of its own would. */
@Composable
private fun OwnViewModels(content: @Composable () -> Unit) {
    val parent = checkNotNull(LocalViewModelStoreOwner.current)
    if (parent !is HasDefaultViewModelProviderFactory) return content()
    val owner = remember(parent) { SettingsSideOwner(parent) }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
}

private class SettingsSideOwner(parent: HasDefaultViewModelProviderFactory) :
    ViewModelStoreOwner, HasDefaultViewModelProviderFactory by parent {
    override val viewModelStore = ViewModelStore()
}

private val ACCOUNT_SECTIONS = setOf("cloud", "drive", "backup-file", "profile-transfer")
private val LIVE_TV_SECTIONS = setOf(
    "sources", "channels", "groups", "look", "layout", "watching", "picture", "listings",
    "nuvio", "search_streams", "parental", "reminders", "recordings", "help"
)

/** Signing in (the main profile's), and every profile's own sync and backups. */
@Composable
private fun AccountPage(mainProfile: Boolean, onSignIn: () -> Unit) {
    val accounts: AccountViewModel = hiltViewModel()
    val state by accounts.uiState.collectAsStateWithLifecycle()
    LiveTvSettingsContent(
        page = LiveTvPage.ALL,
        only = ACCOUNT_SECTIONS,
        leadParts = settingsParts(
            "account" to SettingsPart(stringResource(R.string.settings_account), stringResource(R.string.settings_account_section_subtitle), heading = true)
        ),
        lead = { if (mainProfile) item(key = "account") { AccountSettingsRows(state, accounts, onSignIn) } }
    )
}

/** Each service is a section, and picking it changes what's in the middle. */
@Composable
private fun IntegrationsPage(host: SettingsHostState) {
    var current by remember { mutableStateOf(IntegrationSettingsSection.Debrid) }
    val focus = remember { FocusRequester() }
    val names = listOf(
        IntegrationSettingsSection.Debrid to SettingsPart(stringResource(R.string.debrid_title), stringResource(R.string.debrid_subtitle)),
        IntegrationSettingsSection.Usenet to SettingsPart(stringResource(R.string.usenet_title), stringResource(R.string.settings_usenet_subtitle)),
        IntegrationSettingsSection.Tmdb to SettingsPart(stringResource(R.string.tmdb_title), stringResource(R.string.tmdb_subtitle)),
        IntegrationSettingsSection.MdbList to SettingsPart(stringResource(R.string.mdblist_title), stringResource(R.string.mdblist_subtitle)),
        IntegrationSettingsSection.AnimeSkip to SettingsPart(stringResource(R.string.animeskip_title), stringResource(R.string.animeskip_subtitle)),
        IntegrationSettingsSection.Discord to SettingsPart("Discord", stringResource(R.string.discord_help))
    )
    val logos = remember {
        mapOf(
            IntegrationSettingsSection.Debrid to SettingsLogo(icon = Icons.Default.Link),
            IntegrationSettingsSection.Usenet to SettingsLogo(icon = Icons.AutoMirrored.Filled.Article),
            IntegrationSettingsSection.Tmdb to SettingsLogo(svg = R.raw.mdblist_tmdb),
            IntegrationSettingsSection.MdbList to SettingsLogo(svg = R.raw.mdblist_logo),
            IntegrationSettingsSection.AnimeSkip to SettingsLogo(icon = Icons.Default.SkipNext),
            IntegrationSettingsSection.Discord to SettingsLogo(drawable = R.drawable.discord_logo)
        )
    }
    SideEffect {
        host.updateSections(names.map { (section, part) ->
            SettingsPageSection(section.name, part.title, part.help, focus, logos[section]) { current = section }
        })
    }
    CompositionLocalProvider(LocalSettingsFixedSections provides true, LocalSettingsSection provides current.name) {
        key(current) {
            Column(Modifier.fillMaxSize().focusRequester(focus).focusGroup()) {
                SettingsLogoHeading(names.first { it.first == current }.second.title, logos.getValue(current))
                when (current) {
                    IntegrationSettingsSection.Usenet -> UsenetSettingsContent(remember { FocusRequester() })
                    IntegrationSettingsSection.Tmdb -> TmdbSettingsContent()
                    IntegrationSettingsSection.MdbList -> MDBListSettingsContent()
                    IntegrationSettingsSection.AnimeSkip -> AnimeSkipSettingsContent()
                    IntegrationSettingsSection.Discord -> DiscordSettingsContent()
                    else -> DebridSettingsContent()
                }
            }
        }
    }
}

/** What each page is for, on the right while its name is highlighted. */
@Composable
internal fun settingsPageHelp(page: SettingsCategory): String = stringResource(
    when (page) {
        SettingsCategory.ACCOUNT -> R.string.settings_about_account
        SettingsCategory.PROFILES -> R.string.settings_about_profiles
        SettingsCategory.WATCH_PARTY -> R.string.settings_about_watch_party
        SettingsCategory.APPEARANCE -> R.string.settings_about_appearance
        SettingsCategory.LIQUID_GLASS -> R.string.settings_about_appearance
        SettingsCategory.LAYOUT -> R.string.settings_about_layout
        SettingsCategory.SIDE_MENU -> R.string.settings_about_side_menu
        SettingsCategory.LAUNCHER -> R.string.settings_about_launcher
        SettingsCategory.CONTENT_DISCOVERY -> R.string.settings_about_content_discovery
        SettingsCategory.PLAYBACK -> R.string.settings_about_playback
        SettingsCategory.REMOTE_BUTTONS -> R.string.settings_about_remote_buttons
        SettingsCategory.LIBRARY -> R.string.settings_about_library
        SettingsCategory.LIVE_TV -> R.string.settings_about_live_tv
        SettingsCategory.ON_DEMAND -> R.string.settings_about_on_demand
        SettingsCategory.SPORTS -> R.string.settings_about_sports
        SettingsCategory.YOUTUBE -> R.string.settings_about_youtube
        SettingsCategory.CALENDAR -> R.string.settings_about_calendar
        SettingsCategory.CURIO -> R.string.settings_about_curio
        SettingsCategory.VPN -> R.string.settings_about_vpn
        SettingsCategory.INTEGRATION -> R.string.settings_about_integration
        SettingsCategory.TRACKING -> R.string.settings_about_tracking
        SettingsCategory.ADVANCED -> R.string.settings_about_advanced
        SettingsCategory.ABOUT -> R.string.settings_about_about
        SettingsCategory.DEBUG -> R.string.settings_about_debug
        SettingsCategory.EXPERIENCE -> R.string.settings_about_experience
    }
)
