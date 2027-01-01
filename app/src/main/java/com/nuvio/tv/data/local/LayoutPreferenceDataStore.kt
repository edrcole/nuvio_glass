package com.nuvio.tv.data.local

import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.LocalHomeCatalogSettingsState
import com.nuvio.tv.core.sync.SyncHomeCatalogPayload
import com.nuvio.tv.core.sync.buildHomeCatalogSyncPayload
import com.nuvio.tv.core.sync.homeCatalogKey
import com.nuvio.tv.core.sync.homeCollectionKey
import com.nuvio.tv.core.sync.isLocalOnlyHomeKey
import com.nuvio.tv.core.sync.withLocalOnlyKeys
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CardDepthStyle
import com.nuvio.tv.domain.model.CardDepthSurface
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle
import com.nuvio.tv.domain.model.ContinueWatchingClickAction
import com.nuvio.tv.domain.model.ContinueWatchingSortMode
import com.nuvio.tv.domain.model.DEFAULT_CARD_DEPTH_EDGE_COVERAGE
import com.nuvio.tv.domain.model.DEFAULT_CARD_DEPTH_EDGE_STRENGTH
import com.nuvio.tv.domain.model.DEFAULT_CARD_DEPTH_SHEEN_STRENGTH
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.domain.model.EpisodeOptionsOverlayStyle
import com.nuvio.tv.domain.model.FocusedPosterTrailerPlaybackTarget
import com.nuvio.tv.domain.model.DetailImdbRatingsVisibility
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.domain.model.HomeImdbRatingsVisibility
import com.nuvio.tv.domain.model.SectionScale
import com.nuvio.tv.domain.model.SectionScales
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LayoutPreferenceDataStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    companion object {
        private const val TAG = "LayoutPreferenceDS"
        private const val FEATURE = "layout_settings"
        private const val DEFAULT_POSTER_CARD_WIDTH_DP = 126
        private const val DEFAULT_POSTER_CARD_HEIGHT_DP = 189
        private const val DEFAULT_POSTER_CARD_CORNER_RADIUS_DP = 12
        private const val DEFAULT_FOCUSED_POSTER_BACKDROP_EXPAND_DELAY_SECONDS = 3
        private const val MIN_FOCUSED_POSTER_BACKDROP_EXPAND_DELAY_SECONDS = 0
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun store(profileId: Int = profileManager.activeProfileId.value) =
        factory.get(profileId, FEATURE)

    private val gson = Gson()

    private val layoutKey = stringPreferencesKey("selected_layout")
    /**
     * Nuvio One's own Home. It is on until another layout is picked, and kept apart from the layout
     * chosen before, which is what Home goes back to and what older versions of the app still read.
     */
    private val nuvioOneHomeKey = booleanPreferencesKey("nuvio_one_home")
    private val hasChosenKey = booleanPreferencesKey("has_chosen_layout")
    private val heroCatalogKey = stringPreferencesKey("hero_catalog_key")
    private val heroCatalogKeysKey = stringPreferencesKey("hero_catalog_keys")
    private val homeCatalogOrderKeysKey = stringPreferencesKey("home_catalog_order_keys")
    private val disabledHomeCatalogKeysKey = stringPreferencesKey("disabled_home_catalog_keys")
    private val customCatalogTitlesKey = stringPreferencesKey("custom_catalog_titles")
    private val sidebarCollapsedKey = booleanPreferencesKey("sidebar_collapsed_by_default")
    private val modernSidebarEnabledKey = booleanPreferencesKey("modern_sidebar_enabled")
    private val legacyModernSidebarEnabledKey = booleanPreferencesKey("glass_sidepanel_enabled")
    private val modernSidebarBlurEnabledKey = booleanPreferencesKey("modern_sidebar_blur_enabled")
    private val liquidGlassUiEnabledKey = booleanPreferencesKey("liquid_glass_ui_enabled")
    private val liquidGlassPremiumEnabledKey = booleanPreferencesKey("liquid_glass_premium_enabled")
    private val liquidGlassTopBarEnabledKey = booleanPreferencesKey("liquid_glass_top_bar_enabled")
    private val liquidGlassButtonsEnabledKey = booleanPreferencesKey("liquid_glass_buttons_enabled")
    private val liquidGlassDropdownsEnabledKey = booleanPreferencesKey("liquid_glass_dropdowns_enabled")
    private val liquidGlassOpacityKey = floatPreferencesKey("liquid_glass_opacity")
    private val liquidGlassTintHexKey = stringPreferencesKey("liquid_glass_tint_hex")
    private val customPagesJsonKey = stringPreferencesKey("custom_pages_json")
    private val pinSearchToTopKey = booleanPreferencesKey("pin_search_to_top")
    private val top10NetflixStyleEnabledKey = booleanPreferencesKey("top10_netflix_style_enabled")
    private val appleTvCardStyleEnabledKey = booleanPreferencesKey("apple_tv_card_style_enabled")
    private val appleTvDepthEnabledKey = booleanPreferencesKey("apple_tv_depth_enabled")
    private val appleTvBorderEnabledKey = booleanPreferencesKey("apple_tv_border_enabled")
    private val modernLandscapePostersEnabledKey = booleanPreferencesKey("modern_landscape_posters_enabled")
    private val heroSectionEnabledKey = booleanPreferencesKey("hero_section_enabled")
    private val posterLabelsEnabledKey = booleanPreferencesKey("poster_labels_enabled")
    private val modernPosterLabelsEnabledKey = booleanPreferencesKey("modern_poster_labels_enabled")
    private val catalogAddonNameEnabledKey = booleanPreferencesKey("catalog_addon_name_enabled")
    private val catalogTypeSuffixEnabledKey = booleanPreferencesKey("catalog_type_suffix_enabled")
    private val classicFocusGradientEnabledKey = booleanPreferencesKey("classic_focus_gradient_enabled")
    private val focusedPosterBackdropExpandEnabledKey = booleanPreferencesKey("focused_poster_backdrop_expand_enabled")
    private val focusedPosterBackdropExpandDelaySecondsKey = intPreferencesKey("focused_poster_backdrop_expand_delay_seconds")
    private val focusedPosterBackdropTrailerEnabledKey = booleanPreferencesKey("focused_poster_backdrop_trailer_enabled")
    private val focusedPosterBackdropTrailerMutedKey = booleanPreferencesKey("focused_poster_backdrop_trailer_muted")
    private val focusedPosterTrailerContinueInDetailsKey = booleanPreferencesKey("focused_poster_trailer_continue_in_details")
    private val focusedPosterBackdropTrailerPlaybackTargetKey =
        stringPreferencesKey("focused_poster_backdrop_trailer_playback_target")
    private val posterCardWidthDpKey = intPreferencesKey("poster_card_width_dp")
    private val homeTileWidthDpKey = intPreferencesKey("home_tile_width_dp")
    private val liveTvRowWidthDpKey = intPreferencesKey("live_tv_home_row_width_dp")
    private val upcomingRowWidthDpKey = intPreferencesKey("upcoming_home_row_width_dp")
    // A row's own size and style; 0 and an unknown name mean as the other rows. The widths above are from before.
    private val liveTvRowSizeKey = intPreferencesKey("live_tv_home_row_size")
    private val upcomingRowSizeKey = intPreferencesKey("upcoming_home_row_size")
    private val liveTvRowStyleKey = stringPreferencesKey("live_tv_home_row_style")
    private val upcomingRowStyleKey = stringPreferencesKey("upcoming_home_row_style")
    private val upcomingRowEnabledKey = booleanPreferencesKey("upcoming_home_row_enabled")
    private val posterCardHeightDpKey = intPreferencesKey("poster_card_height_dp")
    private val posterCardCornerRadiusDpKey = intPreferencesKey("poster_card_corner_radius_dp")
    // Live TV fork: one text and one interface percentage for each top-level section.
    private val sectionTextScaleKeys = SectionScales.ALL.associateWith {
        intPreferencesKey("section_text_scale_$it")
    }
    private val sectionUiScaleKeys = SectionScales.ALL.associateWith {
        intPreferencesKey("section_ui_scale_$it")
    }
    private val cardDepthEnabledKey = booleanPreferencesKey("card_depth_enabled")
    private val cardDepthEdgeStrengthKey = intPreferencesKey("card_depth_edge_strength")
    private val cardDepthSheenStrengthKey = intPreferencesKey("card_depth_sheen_strength")
    private val cardDepthEdgeCoverageKey = intPreferencesKey("card_depth_edge_coverage")
    private val cardDepthPostersEnabledKey = booleanPreferencesKey("card_depth_posters_enabled")
    private val cardDepthContinueWatchingEnabledKey = booleanPreferencesKey("card_depth_continue_watching_enabled")
    private val cardDepthEpisodeCardsEnabledKey = booleanPreferencesKey("card_depth_episode_cards_enabled")
    private val cardDepthCastEnabledKey = booleanPreferencesKey("card_depth_cast_enabled")
    private val cardDepthTrailersEnabledKey = booleanPreferencesKey("card_depth_trailers_enabled")
    private val blurUnwatchedEpisodesKey = booleanPreferencesKey("blur_unwatched_episodes")
    private val detailSeasonPostersEnabledKey = booleanPreferencesKey("detail_season_posters_enabled")
    private val randomEpisodeEnabledKey = booleanPreferencesKey("random_episode_enabled")
    private val startupSplashEnabledKey = booleanPreferencesKey("startup_splash_enabled")
    private val alwaysShowLandscapeClearlogoKey = booleanPreferencesKey("always_show_landscape_clearlogo")
    private val heroDescriptionAutoScrollEnabledKey = booleanPreferencesKey("hero_description_auto_scroll_enabled")
    private val episodeOptionsOverlayStyleKey = stringPreferencesKey("episode_options_overlay_style")
    private val homeImdbRatingsVisibilityKey = stringPreferencesKey("home_imdb_ratings_visibility")
    private val detailImdbRatingsVisibilityKey = stringPreferencesKey("detail_imdb_ratings_visibility")
    private val useEpisodeThumbnailsInCwKey = booleanPreferencesKey("use_episode_thumbnails_in_cw")
    private val showContinueWatchingEpisodeCountKey = booleanPreferencesKey("show_continue_watching_episode_count")
    private val continueWatchingEnabledKey = booleanPreferencesKey("continue_watching_enabled")
    private val continueWatchingCardStyleKey = stringPreferencesKey("continue_watching_card_style")
    private val showUnairedNextUpKey = booleanPreferencesKey("show_unaired_next_up")
    private val nextUpFromFurthestEpisodeKey = booleanPreferencesKey("next_up_from_furthest_episode")
    private val blurContinueWatchingNextUpKey = booleanPreferencesKey("blur_continue_watching_next_up")
    private val continueWatchingSortModeKey = stringPreferencesKey("continue_watching_sort_mode")
    private val continueWatchingClickActionKey = stringPreferencesKey("continue_watching_click_action")
    private val detailPageTrailerButtonEnabledKey = booleanPreferencesKey("detail_page_trailer_button_enabled")
    private val preferExternalMetaAddonDetailKey = booleanPreferencesKey("prefer_external_meta_addon_detail")
    private val modernHeroFullScreenBackdropKey = booleanPreferencesKey("modern_hero_full_screen_backdrop")
    private val hideUnreleasedContentKey = booleanPreferencesKey("hide_unreleased_content")
    private val showFullReleaseDateKey = booleanPreferencesKey("show_full_release_date")
    private val memoryOnlyVerticalScrollKey = booleanPreferencesKey("memory_only_vertical_scroll")
    private val smoothBringIntoViewEnabledKey = booleanPreferencesKey("smooth_bring_into_view_enabled")
    private val fastHorizontalNavigationEnabledKey = booleanPreferencesKey("fast_horizontal_navigation_enabled")
    private val followAddonsOrderKey = booleanPreferencesKey("follow_addons_order")
    /** The catalogs turned off on Home are listed on the reorder page too. */
    private val showDisabledCatalogsKey = booleanPreferencesKey("catalog_order_show_disabled")
    private val composeHighlighterEnabledKey = booleanPreferencesKey("compose_highlighter_enabled")

    /** Navigation sound: off by default, so nothing changes for people who never asked for it. */
    private val uiSoundsEnabledKey = booleanPreferencesKey("ui_sounds_enabled")
    /** Which sound: one of [com.nuvio.tv.core.sound.UiSound]. */
    private val uiSoundChoiceKey = stringPreferencesKey("ui_sound_choice")
    /** 0-100, applied to the chosen sound. */
    private val uiSoundVolumeKey = intPreferencesKey("ui_sound_volume")

    private val customPosterUrlPatternKey = stringPreferencesKey("custom_poster_url_pattern")
    private val customPosterEnabledScreensKey = stringPreferencesKey("custom_poster_enabled_screens")

    private fun <T> profileFlow(extract: (prefs: androidx.datastore.preferences.core.Preferences) -> T): Flow<T> =
        profileManager.activeProfileId.flatMapLatest { pid ->
            factory.get(pid, FEATURE).data.map { prefs -> extract(prefs) }
        }

    private fun Preferences.getStringOrMigrateSet(key: Preferences.Key<String>): String? {
        return try {
            this[key]
        } catch (e: ClassCastException) {
            val setKey = stringSetPreferencesKey(key.name)
            val legacySet = try { this[setKey] } catch (_: Exception) { null }
            if (legacySet != null) {
                Log.w(TAG, "Key '${key.name}' stored as Set instead of String (${legacySet.size} items), converting")
                gson.toJson(legacySet.toList())
            } else {
                Log.e(TAG, "ClassCastException for key '${key.name}' but no Set value found", e)
                null
            }
        }
    }

    private fun positiveOrDefault(value: Int?, defaultValue: Int): Int =
        value?.takeIf { it > 0 } ?: defaultValue

    val nuvioOneHome: Flow<Boolean> = profileFlow { prefs -> prefs[nuvioOneHomeKey] ?: false }

    /** What Home is built from. Nuvio One's Home is drawn by the Modern layout. */
    val selectedLayout: Flow<HomeLayout> = profileFlow { prefs ->
        if (prefs[nuvioOneHomeKey] ?: false) return@profileFlow HomeLayout.MODERN
        val layoutName = prefs[layoutKey] ?: HomeLayout.MODERN.name
        try {
            HomeLayout.valueOf(layoutName)
        } catch (e: IllegalArgumentException) {
            HomeLayout.MODERN
        }
    }

    val continueWatchingEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[continueWatchingEnabledKey] ?: true
    }

    val continueWatchingCardStyle: Flow<ContinueWatchingCardStyle> = profileFlow { prefs ->
        val styleName = prefs[continueWatchingCardStyleKey] ?: ContinueWatchingCardStyle.CARD.name
        try {
            ContinueWatchingCardStyle.valueOf(styleName)
        } catch (e: IllegalArgumentException) {
            ContinueWatchingCardStyle.CARD
        }
    }

    val hasChosenLayout: Flow<Boolean> = profileFlow { prefs ->
        prefs[hasChosenKey] ?: false
    }

    val heroCatalogSelections: Flow<List<String>> = profileFlow { prefs ->
        val multiSelection = parseCatalogKeys(prefs.getStringOrMigrateSet(heroCatalogKeysKey))
        if (multiSelection.isNotEmpty()) {
            multiSelection
        } else {
            prefs.getStringOrMigrateSet(heroCatalogKey)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let(::listOf)
                .orEmpty()
        }
    }

    val heroCatalogSelection: Flow<String?> = heroCatalogSelections.map { selections ->
        selections.firstOrNull()
    }

    val homeCatalogOrderKeys: Flow<List<String>> = profileManager.activeProfileId.flatMapLatest { pid ->
        val profile = profileManager.profiles.value.find { it.id == pid }
        val usePrimary = profile != null && !profile.isPrimary && profile.usesPrimaryAddons
        val effectivePid = if (usePrimary) 1 else pid
        factory.get(effectivePid, FEATURE).data.map { prefs ->
            parseCatalogKeys(prefs.getStringOrMigrateSet(homeCatalogOrderKeysKey))
        }
    }

    val disabledHomeCatalogKeys: Flow<List<String>> = profileManager.activeProfileId.flatMapLatest { pid ->
        val profile = profileManager.profiles.value.find { it.id == pid }
        val usePrimary = profile != null && !profile.isPrimary && profile.usesPrimaryAddons
        val effectivePid = if (usePrimary) 1 else pid
        factory.get(effectivePid, FEATURE).data.map { prefs ->
            parseCatalogKeys(prefs.getStringOrMigrateSet(disabledHomeCatalogKeysKey))
        }
    }

    val customCatalogTitles: Flow<Map<String, String>> = profileManager.activeProfileId.flatMapLatest { pid ->
        val profile = profileManager.profiles.value.find { it.id == pid }
        val usePrimary = profile != null && !profile.isPrimary && profile.usesPrimaryAddons
        val effectivePid = if (usePrimary) 1 else pid
        factory.get(effectivePid, FEATURE).data.map { prefs ->
            parseCustomTitles(prefs.getStringOrMigrateSet(customCatalogTitlesKey))
        }
    }

    val sidebarCollapsedByDefault: Flow<Boolean> = profileFlow { prefs ->
        prefs[sidebarCollapsedKey] ?: false
    }

    val modernSidebarEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[modernSidebarEnabledKey] ?: prefs[legacyModernSidebarEnabledKey] ?: false
    }

    val modernSidebarBlurEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[modernSidebarBlurEnabledKey] ?: false
    }

    val liquidGlassUiEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[liquidGlassUiEnabledKey] ?: true
    }

    val liquidGlassPremiumEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[liquidGlassPremiumEnabledKey] ?: true
    }

    val liquidGlassTopBarEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[liquidGlassTopBarEnabledKey] ?: true
    }

    val liquidGlassButtonsEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[liquidGlassButtonsEnabledKey] ?: true
    }

    val liquidGlassDropdownsEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[liquidGlassDropdownsEnabledKey] ?: true
    }

    val liquidGlassOpacity: Flow<Float> = profileFlow { prefs ->
        (prefs[liquidGlassOpacityKey] ?: 0.36f).coerceIn(0.10f, 0.90f)
    }

    val liquidGlassTintHex: Flow<String?> = profileFlow { prefs ->
        prefs[liquidGlassTintHexKey]?.takeIf { it.isNotBlank() }
    }

    val customPages: Flow<List<com.nuvio.tv.domain.model.CustomPageConfig>> = profileFlow { prefs ->
        com.nuvio.tv.domain.model.decodeCustomPages(prefs[customPagesJsonKey])
    }

    val top10NetflixStyleEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[top10NetflixStyleEnabledKey] ?: true
    }

    val appleTvCardStyleEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[appleTvCardStyleEnabledKey] ?: true
    }

    val pinSearchToTop: Flow<Boolean> = profileFlow { prefs ->
        prefs[pinSearchToTopKey] ?: true
    }

    val appleTvDepthEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[appleTvDepthEnabledKey] ?: true
    }

    val appleTvBorderEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[appleTvBorderEnabledKey] ?: false
    }

    val modernLandscapePostersEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[modernLandscapePostersEnabledKey] ?: false
    }

    val modernHeroFullScreenBackdropEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[modernHeroFullScreenBackdropKey] ?: false
    }

    val heroSectionEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[heroSectionEnabledKey] ?: true
    }

    val discoverLocation: Flow<DiscoverLocation> = profileFlow { prefs ->
        val stored = prefs[discoverLocationKey] ?: DiscoverLocation.IN_SEARCH.name
        runCatching { DiscoverLocation.valueOf(stored) }
            .getOrDefault(DiscoverLocation.IN_SEARCH)
    }

    val lastNonOffDiscoverLocation: Flow<DiscoverLocation> = profileFlow { prefs ->
        val stored = prefs[lastNonOffDiscoverLocationKey]
            ?.takeIf { it != DiscoverLocation.OFF.name }
        val fallback = prefs[discoverLocationKey]
            ?.takeIf { it != DiscoverLocation.OFF.name }
        val source = stored ?: fallback ?: DiscoverLocation.IN_SEARCH.name
        runCatching { DiscoverLocation.valueOf(source) }
            .getOrDefault(DiscoverLocation.IN_SEARCH)
    }

    val posterLabelsEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[posterLabelsEnabledKey] ?: true
    }

    val modernPosterLabelsEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[modernPosterLabelsEnabledKey] ?: false
    }

    val catalogAddonNameEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[catalogAddonNameEnabledKey] ?: true
    }

    val catalogTypeSuffixEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[catalogTypeSuffixEnabledKey] ?: true
    }

    val classicFocusGradientEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[classicFocusGradientEnabledKey] ?: false
    }

    val focusedPosterBackdropExpandEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[focusedPosterBackdropExpandEnabledKey] ?: true
    }

    val focusedPosterBackdropExpandDelaySeconds: Flow<Int> = profileFlow { prefs ->
        (prefs[focusedPosterBackdropExpandDelaySecondsKey]
            ?: DEFAULT_FOCUSED_POSTER_BACKDROP_EXPAND_DELAY_SECONDS)
            .coerceAtLeast(MIN_FOCUSED_POSTER_BACKDROP_EXPAND_DELAY_SECONDS)
    }

    val focusedPosterBackdropTrailerEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[focusedPosterBackdropTrailerEnabledKey] ?: false
    }

    val focusedPosterBackdropTrailerMuted: Flow<Boolean> = profileFlow { prefs ->
        prefs[focusedPosterBackdropTrailerMutedKey] ?: true
    }

    val focusedPosterTrailerContinueInDetails: Flow<Boolean> = profileFlow { prefs ->
        prefs[focusedPosterTrailerContinueInDetailsKey] ?: false
    }

    val focusedPosterBackdropTrailerPlaybackTarget: Flow<FocusedPosterTrailerPlaybackTarget> =
        profileFlow { prefs ->
            val stored = prefs[focusedPosterBackdropTrailerPlaybackTargetKey]
                ?: FocusedPosterTrailerPlaybackTarget.HERO_MEDIA.name
            runCatching { FocusedPosterTrailerPlaybackTarget.valueOf(stored) }
                .getOrDefault(FocusedPosterTrailerPlaybackTarget.HERO_MEDIA)
        }

    val posterCardWidthDp: Flow<Int> = profileFlow { prefs ->
        positiveOrDefault(prefs[posterCardWidthDpKey], DEFAULT_POSTER_CARD_WIDTH_DP)
    }

    /**
     * Live TV fork: the Home tile size as a poster-width preset (104–140). A tile is the size of a
     * landscape poster at that preset. Null follows the poster Width setting, exactly as before.
     */
    val homeTileWidthDp: Flow<Int?> = profileFlow { prefs ->
        prefs[homeTileWidthDpKey]?.takeIf { it > 0 }
    }

    private fun homeCardChoice(
        prefs: Preferences, size: Preferences.Key<Int>, before: Preferences.Key<Int>, style: Preferences.Key<String>
    ) = com.nuvio.tv.ui.components.HomeCardChoice(
        style = prefs[style]?.let { name -> ContinueWatchingCardStyle.entries.firstOrNull { it.name == name } },
        size = if (size in prefs) prefs[size]?.takeIf { it > 0 } else com.nuvio.tv.ui.components.HomeCardChoices.carriedOver(
            prefs[before], prefs[homeTileWidthDpKey]?.takeIf { it > 0 } ?: positiveOrDefault(prefs[posterCardWidthDpKey], DEFAULT_POSTER_CARD_WIDTH_DP)
        )
    )

    /** What the Live TV row on Home is set to. */
    val liveTvRowCard: Flow<com.nuvio.tv.ui.components.HomeCardChoice> = profileFlow { prefs ->
        homeCardChoice(prefs, liveTvRowSizeKey, liveTvRowWidthDpKey, liveTvRowStyleKey)
    }

    /** What the Upcoming row on Home is set to. */
    val upcomingRowCard: Flow<com.nuvio.tv.ui.components.HomeCardChoice> = profileFlow { prefs ->
        homeCardChoice(prefs, upcomingRowSizeKey, upcomingRowWidthDpKey, upcomingRowStyleKey)
    }

    // Has to stay below everything it reads: on a slow device a value further down does not exist yet when this starts.
    init {
        // The Home layouts publish their cards; these say which of them a row uses and how big.
        scope.launch {
            kotlinx.coroutines.flow.combine(continueWatchingCardStyle, posterCardWidthDp, homeTileWidthDp, liveTvRowCard, upcomingRowCard) { style, poster, tile, live, upcoming ->
                com.nuvio.tv.ui.components.HomeCardChoices(style, poster, tile, live, upcoming)
            }.collect { com.nuvio.tv.ui.components.HomeTiles.choose(it) }
        }
    }

    val upcomingRowEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[upcomingRowEnabledKey] ?: true
    }

    val posterCardHeightDp: Flow<Int> = profileFlow { prefs ->
        positiveOrDefault(prefs[posterCardHeightDpKey], DEFAULT_POSTER_CARD_HEIGHT_DP)
    }

    val posterCardCornerRadiusDp: Flow<Int> = profileFlow { prefs ->
        prefs[posterCardCornerRadiusDpKey] ?: DEFAULT_POSTER_CARD_CORNER_RADIUS_DP
    }

    // Live TV fork: per-section text and interface size for the current profile.
    val sectionScales: Flow<Map<String, SectionScale>> = profileFlow { prefs ->
        SectionScales.ALL.associateWith { key ->
            val default = SectionScales.defaultFor(key)
            SectionScale(
                textPercent = SectionScales.clamp(
                    prefs[sectionTextScaleKeys.getValue(key)] ?: default.textPercent
                ),
                uiPercent = SectionScales.clamp(
                    prefs[sectionUiScaleKeys.getValue(key)] ?: default.uiPercent
                )
            )
        }
    }

    val cardDepthStyle: Flow<CardDepthStyle> = profileFlow { prefs ->
        CardDepthStyle(
            enabled = prefs[cardDepthEnabledKey] ?: false,
            edgeStrength = (prefs[cardDepthEdgeStrengthKey]
                ?: DEFAULT_CARD_DEPTH_EDGE_STRENGTH).coerceIn(0, 100),
            sheenStrength = (prefs[cardDepthSheenStrengthKey]
                ?: DEFAULT_CARD_DEPTH_SHEEN_STRENGTH).coerceIn(0, 100),
            edgeCoverage = (prefs[cardDepthEdgeCoverageKey]
                ?: DEFAULT_CARD_DEPTH_EDGE_COVERAGE).coerceIn(0, 100),
            postersEnabled = prefs[cardDepthPostersEnabledKey] ?: true,
            continueWatchingEnabled = prefs[cardDepthContinueWatchingEnabledKey] ?: true,
            episodeCardsEnabled = prefs[cardDepthEpisodeCardsEnabledKey] ?: true,
            castEnabled = prefs[cardDepthCastEnabledKey] ?: true,
            trailersEnabled = prefs[cardDepthTrailersEnabledKey] ?: true
        )
    }

    val blurUnwatchedEpisodes: Flow<Boolean> = profileFlow { prefs ->
        prefs[blurUnwatchedEpisodesKey] ?: false
    }

    val detailSeasonPostersEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[detailSeasonPostersEnabledKey] ?: false
    }

    val randomEpisodeEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[randomEpisodeEnabledKey] ?: false
    }

    fun randomEpisodeEnabledForProfile(profileId: Int): Flow<Boolean> =
        factory.get(profileId, FEATURE).data.map { it[randomEpisodeEnabledKey] ?: false }

    val startupSplashEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[startupSplashEnabledKey] ?: true
    }

    val alwaysShowLandscapeClearlogo: Flow<Boolean> = profileFlow { prefs ->
        prefs[alwaysShowLandscapeClearlogoKey] ?: false
    }

    val heroDescriptionAutoScrollEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[heroDescriptionAutoScrollEnabledKey] ?: false
    }

    val episodeOptionsOverlayStyle: Flow<EpisodeOptionsOverlayStyle> = profileFlow { prefs ->
        val stored = prefs[episodeOptionsOverlayStyleKey] ?: EpisodeOptionsOverlayStyle.BLUR.name
        runCatching { EpisodeOptionsOverlayStyle.valueOf(stored) }
            .getOrDefault(EpisodeOptionsOverlayStyle.BLUR)
    }

    val homeImdbRatingsVisibility: Flow<HomeImdbRatingsVisibility> = profileFlow { prefs ->
        val stored = prefs[homeImdbRatingsVisibilityKey] ?: HomeImdbRatingsVisibility.SHOW_ALL.name
        runCatching { HomeImdbRatingsVisibility.valueOf(stored) }
            .getOrDefault(HomeImdbRatingsVisibility.SHOW_ALL)
    }

    val detailImdbRatingsVisibility: Flow<DetailImdbRatingsVisibility> = profileFlow { prefs ->
        val stored = prefs[detailImdbRatingsVisibilityKey] ?: DetailImdbRatingsVisibility.SHOW_ALL.name
        runCatching { DetailImdbRatingsVisibility.valueOf(stored) }
            .getOrDefault(DetailImdbRatingsVisibility.SHOW_ALL)
            .asEpisodeVisibility()
    }

    val useEpisodeThumbnailsInCw: Flow<Boolean> = profileFlow { prefs ->
        prefs[useEpisodeThumbnailsInCwKey] ?: true
    }

    val showContinueWatchingEpisodeCount: Flow<Boolean> = profileFlow { prefs ->
        prefs[showContinueWatchingEpisodeCountKey] ?: true
    }

    val showUnairedNextUp: Flow<Boolean> = profileFlow { prefs ->
        prefs[showUnairedNextUpKey] ?: true
    }

    val nextUpFromFurthestEpisode: StateFlow<Boolean> = profileFlow { prefs ->
        prefs[nextUpFromFurthestEpisodeKey] ?: true
    }.stateIn(scope, SharingStarted.Eagerly, true)

    val blurContinueWatchingNextUp: Flow<Boolean> = profileFlow { prefs ->
        prefs[blurContinueWatchingNextUpKey] ?: false
    }

    val continueWatchingSortMode: Flow<ContinueWatchingSortMode> = profileFlow { prefs ->
        val stored = prefs[continueWatchingSortModeKey] ?: ContinueWatchingSortMode.DEFAULT.name
        runCatching { ContinueWatchingSortMode.valueOf(stored) }
            .getOrDefault(ContinueWatchingSortMode.DEFAULT)
    }

    val continueWatchingClickAction: Flow<ContinueWatchingClickAction> = profileFlow { prefs ->
        val stored = prefs[continueWatchingClickActionKey] ?: ContinueWatchingClickAction.STREAM.name
        runCatching { ContinueWatchingClickAction.valueOf(stored) }
            .getOrDefault(ContinueWatchingClickAction.STREAM)
    }

    val detailPageTrailerButtonEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[detailPageTrailerButtonEnabledKey] ?: true
    }

    val preferExternalMetaAddonDetail: StateFlow<Boolean> = profileFlow { prefs ->
        prefs[preferExternalMetaAddonDetailKey] ?: true
    }.stateIn(scope, SharingStarted.Eagerly, true)

    val hideUnreleasedContent: Flow<Boolean> = profileFlow { prefs ->
        prefs[hideUnreleasedContentKey] ?: false
    }

    val showFullReleaseDate: Flow<Boolean> = profileFlow { prefs ->
        prefs[showFullReleaseDateKey] ?: true
    }

    val memoryOnlyVerticalScroll: Flow<Boolean> = profileFlow { prefs ->
        prefs[memoryOnlyVerticalScrollKey] ?: true
    }

    val smoothBringIntoViewEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[smoothBringIntoViewEnabledKey] ?: true
    }

    val fastHorizontalNavigationEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[fastHorizontalNavigationEnabledKey] ?: false
    }

    val followAddonsOrder: Flow<Boolean> = profileFlow { prefs ->
        prefs[followAddonsOrderKey] ?: false
    }

    val showDisabledCatalogs: Flow<Boolean> = profileFlow { prefs ->
        prefs[showDisabledCatalogsKey] ?: false
    }

    val composeHighlighterEnabled: Flow<Boolean> = profileFlow { prefs ->
        prefs[composeHighlighterEnabledKey] ?: false
    }

    // ---------------------------------------------------------------- navigation sound

    val uiSoundsEnabled: Flow<Boolean> = profileFlow { prefs -> prefs[uiSoundsEnabledKey] ?: false }

    val uiSoundChoice: Flow<String> = profileFlow { prefs ->
        prefs[uiSoundChoiceKey] ?: com.nuvio.tv.core.sound.UiSound.DEFAULT.id
    }

    val uiSoundVolume: Flow<Int> = profileFlow { prefs ->
        (prefs[uiSoundVolumeKey] ?: 70).coerceIn(0, 100)
    }

    suspend fun setUiSoundsEnabled(enabled: Boolean) = store().edit { it[uiSoundsEnabledKey] = enabled }

    suspend fun setUiSoundChoice(id: String) = store().edit { it[uiSoundChoiceKey] = id }

    suspend fun setUiSoundVolume(percent: Int) = store().edit { it[uiSoundVolumeKey] = percent.coerceIn(0, 100) }

    /** Custom poster URL pattern with `{placeholder}` tokens. Empty string means disabled. */
    val customPosterUrlPattern: Flow<String> = profileFlow { prefs ->
        prefs[customPosterUrlPatternKey] ?: ""
    }

    val customPosterEnabledScreens: Flow<Set<com.nuvio.tv.core.poster.CustomPosterScreen>> = profileFlow { prefs ->
        com.nuvio.tv.core.poster.CustomPosterScreen.fromStorageValue(prefs[customPosterEnabledScreensKey])
    }

    suspend fun setMemoryOnlyVerticalScroll(enabled: Boolean) {
        store().edit { prefs ->
            prefs[memoryOnlyVerticalScrollKey] = enabled
        }
    }

    suspend fun setSmoothBringIntoViewEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[smoothBringIntoViewEnabledKey] = enabled
        }
    }

    suspend fun setFastHorizontalNavigationEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[fastHorizontalNavigationEnabledKey] = enabled
        }
    }

    suspend fun setFollowAddonsOrder(enabled: Boolean) {
        store().edit { prefs ->
            prefs[followAddonsOrderKey] = enabled
        }
    }

    suspend fun setShowDisabledCatalogs(show: Boolean) {
        store().edit { prefs ->
            prefs[showDisabledCatalogsKey] = show
        }
    }

    suspend fun setComposeHighlighterEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[composeHighlighterEnabledKey] = enabled
        }
    }

    suspend fun setCustomPosterUrlPattern(pattern: String) {
        store().edit { prefs ->
            if (pattern.isBlank()) {
                prefs.remove(customPosterUrlPatternKey)
            } else {
                prefs[customPosterUrlPatternKey] = pattern.trim()
            }
        }
    }

    suspend fun clearCustomPosterSettings() {
        store().edit { prefs ->
            prefs.remove(customPosterUrlPatternKey)
            prefs.remove(customPosterEnabledScreensKey)
        }
    }

    suspend fun setCustomPosterEnabledScreens(screens: Set<com.nuvio.tv.core.poster.CustomPosterScreen>) {
        store().edit { prefs ->
            val stored = com.nuvio.tv.core.poster.CustomPosterScreen.toStorageValue(screens)
            if (stored == null) {
                prefs.remove(customPosterEnabledScreensKey)
            } else {
                prefs[customPosterEnabledScreensKey] = stored
            }
        }
    }

    suspend fun setLayout(layout: HomeLayout, nuvioOne: Boolean = false) {
        store().edit { prefs ->
            val hadChosenLayout = prefs[hasChosenKey] ?: false
            prefs[nuvioOneHomeKey] = nuvioOne
            // The layout from before stays as it was, for going back to it.
            if (!nuvioOne || prefs[layoutKey] == null) prefs[layoutKey] = layout.name
            if (
                layout == HomeLayout.MODERN &&
                !hadChosenLayout &&
                prefs[focusedPosterBackdropTrailerPlaybackTargetKey] == null
            ) {
                prefs[focusedPosterBackdropTrailerPlaybackTargetKey] =
                    FocusedPosterTrailerPlaybackTarget.HERO_MEDIA.name
            }
            prefs[hasChosenKey] = true
        }
    }

    /** The layout of a profile that may not be the one in use. */
    fun layoutOf(profileId: Int): Flow<HomeLayout> = store(profileId).data.map { prefs ->
        if (prefs[nuvioOneHomeKey] ?: false) HomeLayout.MODERN
        else HomeLayout.entries.firstOrNull { it.name == prefs[layoutKey] } ?: HomeLayout.MODERN
    }

    suspend fun setLayoutOf(profileId: Int, layout: HomeLayout) {
        store(profileId).edit { prefs ->
            prefs[nuvioOneHomeKey] = false
            prefs[layoutKey] = layout.name
            prefs[hasChosenKey] = true
        }
    }

    /** Counts as chosen, so [profileId] isn't asked for a layout. One that was chosen stays. */
    suspend fun chooseLayoutOf(profileId: Int) {
        store(profileId).edit { it[hasChosenKey] = true }
    }

    suspend fun setHeroCatalogKeys(catalogKeys: List<String>) {
        val normalizedKeys = normalizeCatalogOrderKeys(catalogKeys)
        store().edit { prefs ->
            if (normalizedKeys.isEmpty()) {
                prefs.remove(heroCatalogKeysKey)
                prefs.remove(heroCatalogKey)
            } else {
                prefs[heroCatalogKeysKey] = gson.toJson(normalizedKeys)
                prefs[heroCatalogKey] = normalizedKeys.first()
            }
        }
    }

    suspend fun setHeroCatalogKey(catalogKey: String) {
        setHeroCatalogKeys(listOf(catalogKey))
    }

    suspend fun setHomeCatalogOrderKeys(keys: List<String>) {
        val normalizedKeys = normalizeCatalogOrderKeys(keys)
        store().edit { prefs ->
            if (normalizedKeys.isEmpty()) {
                prefs.remove(homeCatalogOrderKeysKey)
            } else {
                prefs[homeCatalogOrderKeysKey] = gson.toJson(normalizedKeys)
            }
        }
    }

    suspend fun setDisabledHomeCatalogKeys(keys: List<String>) {
        val normalizedKeys = normalizeCatalogOrderKeys(keys)
        store().edit { prefs ->
            if (normalizedKeys.isEmpty()) {
                prefs.remove(disabledHomeCatalogKeysKey)
            } else {
                prefs[disabledHomeCatalogKeysKey] = gson.toJson(normalizedKeys)
            }
        }
    }

    suspend fun setSidebarCollapsedByDefault(collapsed: Boolean) {
        store().edit { prefs ->
            prefs[sidebarCollapsedKey] = collapsed
        }
    }

    suspend fun setModernSidebarEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[modernSidebarEnabledKey] = enabled
            prefs.remove(legacyModernSidebarEnabledKey)
        }
    }

    suspend fun setModernSidebarBlurEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[modernSidebarBlurEnabledKey] = enabled
        }
    }

    suspend fun setLiquidGlassUiEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[liquidGlassUiEnabledKey] = enabled
        }
    }

    suspend fun setLiquidGlassPremiumEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[liquidGlassPremiumEnabledKey] = enabled
        }
    }

    suspend fun setLiquidGlassTopBarEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[liquidGlassTopBarEnabledKey] = enabled
        }
    }

    suspend fun setLiquidGlassButtonsEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[liquidGlassButtonsEnabledKey] = enabled
        }
    }

    suspend fun setLiquidGlassDropdownsEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[liquidGlassDropdownsEnabledKey] = enabled
        }
    }

    suspend fun setLiquidGlassOpacity(opacity: Float) {
        store().edit { prefs ->
            prefs[liquidGlassOpacityKey] = opacity.coerceIn(0.10f, 0.90f)
        }
    }

    suspend fun setCustomPages(pages: List<com.nuvio.tv.domain.model.CustomPageConfig>) {
        val encoded = com.nuvio.tv.domain.model.encodeCustomPages(pages)
        store().edit { prefs ->
            prefs[customPagesJsonKey] = encoded
        }
    }

    suspend fun setLiquidGlassTintHex(hex: String?) {
        store().edit { prefs ->
            if (hex.isNullOrBlank()) {
                prefs.remove(liquidGlassTintHexKey)
            } else {
                prefs[liquidGlassTintHexKey] = hex
            }
        }
    }

    suspend fun setTop10NetflixStyleEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[top10NetflixStyleEnabledKey] = enabled
        }
    }

    suspend fun setAppleTvCardStyleEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[appleTvCardStyleEnabledKey] = enabled
        }
    }

    suspend fun setPinSearchToTop(enabled: Boolean) {
        store().edit { prefs ->
            prefs[pinSearchToTopKey] = enabled
        }
    }

    suspend fun setAppleTvDepthEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[appleTvDepthEnabledKey] = enabled
        }
    }

    suspend fun setAppleTvBorderEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[appleTvBorderEnabledKey] = enabled
        }
    }

    suspend fun setModernLandscapePostersEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[modernLandscapePostersEnabledKey] = enabled
        }
    }

    suspend fun setModernHeroFullScreenBackdropEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[modernHeroFullScreenBackdropKey] = enabled
        }
    }

    suspend fun setHeroSectionEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[heroSectionEnabledKey] = enabled
        }
    }

    suspend fun setDiscoverLocation(location: DiscoverLocation) {
        store().edit { prefs ->
            prefs[discoverLocationKey] = location.name
            if (location != DiscoverLocation.OFF) {
                prefs[lastNonOffDiscoverLocationKey] = location.name
            }
            prefs.remove(legacySearchDiscoverEnabledKey)
        }
    }

    suspend fun setPosterLabelsEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[posterLabelsEnabledKey] = enabled
        }
    }

    suspend fun setModernPosterLabelsEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[modernPosterLabelsEnabledKey] = enabled
        }
    }

    suspend fun setCatalogAddonNameEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[catalogAddonNameEnabledKey] = enabled
        }
    }

    suspend fun setCatalogTypeSuffixEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[catalogTypeSuffixEnabledKey] = enabled
        }
    }

    suspend fun setClassicFocusGradientEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[classicFocusGradientEnabledKey] = enabled
        }
    }

    suspend fun setFocusedPosterBackdropExpandEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[focusedPosterBackdropExpandEnabledKey] = enabled
            if (!enabled) {
                prefs[focusedPosterBackdropTrailerEnabledKey] = false
                prefs[focusedPosterBackdropTrailerMutedKey] = true
            }
        }
    }

    suspend fun setFocusedPosterBackdropExpandDelaySeconds(seconds: Int) {
        store().edit { prefs ->
            prefs[focusedPosterBackdropExpandDelaySecondsKey] =
                seconds.coerceAtLeast(MIN_FOCUSED_POSTER_BACKDROP_EXPAND_DELAY_SECONDS)
        }
    }

    suspend fun setFocusedPosterBackdropTrailerEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[focusedPosterBackdropTrailerEnabledKey] = enabled
            if (!enabled) {
                prefs[focusedPosterBackdropTrailerMutedKey] = true
            }
        }
    }

    suspend fun setFocusedPosterBackdropTrailerMuted(muted: Boolean) {
        store().edit { prefs ->
            prefs[focusedPosterBackdropTrailerMutedKey] = muted
        }
    }

    suspend fun setFocusedPosterTrailerContinueInDetails(enabled: Boolean) {
        store().edit { prefs ->
            prefs[focusedPosterTrailerContinueInDetailsKey] = enabled
        }
    }

    suspend fun setFocusedPosterBackdropTrailerPlaybackTarget(
        target: FocusedPosterTrailerPlaybackTarget
    ) {
        store().edit { prefs ->
            prefs[focusedPosterBackdropTrailerPlaybackTargetKey] = target.name
        }
    }

    suspend fun setPosterCardWidthDp(widthDp: Int) {
        store().edit { prefs ->
            prefs[posterCardWidthDpKey] = positiveOrDefault(widthDp, DEFAULT_POSTER_CARD_WIDTH_DP)
        }
    }

    /** Live TV fork: the shared Home tile size, or null to follow the poster Width setting. */
    suspend fun setHomeTileWidthDp(widthDp: Int?) {
        store().edit { prefs ->
            if (widthDp == null) {
                prefs.remove(homeTileWidthDpKey)
            } else {
                prefs[homeTileWidthDpKey] = widthDp.coerceIn(104, 140)
            }
        }
    }

    suspend fun setLiveTvRowCard(choice: com.nuvio.tv.ui.components.HomeCardChoice) {
        store().edit { prefs ->
            prefs[liveTvRowSizeKey] = choice.size ?: 0
            prefs[liveTvRowStyleKey] = choice.style?.name.orEmpty()
        }
    }

    suspend fun setUpcomingRowCard(choice: com.nuvio.tv.ui.components.HomeCardChoice) {
        store().edit { prefs ->
            prefs[upcomingRowSizeKey] = choice.size ?: 0
            prefs[upcomingRowStyleKey] = choice.style?.name.orEmpty()
        }
    }

    suspend fun setUpcomingRowEnabled(enabled: Boolean) {
        store().edit { prefs -> prefs[upcomingRowEnabledKey] = enabled }
    }

    suspend fun setPosterCardHeightDp(heightDp: Int) {
        store().edit { prefs ->
            prefs[posterCardHeightDpKey] = positiveOrDefault(heightDp, DEFAULT_POSTER_CARD_HEIGHT_DP)
        }
    }

    suspend fun setPosterCardCornerRadiusDp(cornerRadiusDp: Int) {
        store().edit { prefs ->
            prefs[posterCardCornerRadiusDpKey] = cornerRadiusDp
        }
    }

    /** Live TV fork: one section's text size, as a percentage (see [SectionScales]). */
    suspend fun setSectionTextScale(section: String, percent: Int) {
        val key = sectionTextScaleKeys[section] ?: return
        store().edit { prefs ->
            prefs[key] = SectionScales.clamp(percent)
        }
    }

    /** Live TV fork: one section's whole-interface size, as a percentage. */
    suspend fun setSectionUiScale(section: String, percent: Int) {
        val key = sectionUiScaleKeys[section] ?: return
        store().edit { prefs ->
            prefs[key] = SectionScales.clamp(percent)
        }
    }

    /** Live TV fork: every section goes back to its first-run size. */
    suspend fun resetSectionScales() {
        store().edit { prefs ->
            sectionTextScaleKeys.values.forEach { prefs.remove(it) }
            sectionUiScaleKeys.values.forEach { prefs.remove(it) }
        }
    }

    suspend fun setCardDepthEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[cardDepthEnabledKey] = enabled
        }
    }

    suspend fun setCardDepthEdgeStrength(strength: Int) {
        store().edit { prefs ->
            prefs[cardDepthEdgeStrengthKey] = strength.coerceIn(0, 100)
        }
    }

    suspend fun setCardDepthSheenStrength(strength: Int) {
        store().edit { prefs ->
            prefs[cardDepthSheenStrengthKey] = strength.coerceIn(0, 100)
        }
    }

    suspend fun setCardDepthEdgeCoverage(coverage: Int) {
        store().edit { prefs ->
            prefs[cardDepthEdgeCoverageKey] = coverage.coerceIn(0, 100)
        }
    }

    suspend fun setCardDepthSurfaceEnabled(surface: CardDepthSurface, enabled: Boolean) {
        store().edit { prefs ->
            val key = when (surface) {
                CardDepthSurface.POSTERS -> cardDepthPostersEnabledKey
                CardDepthSurface.CONTINUE_WATCHING -> cardDepthContinueWatchingEnabledKey
                CardDepthSurface.EPISODE_CARDS -> cardDepthEpisodeCardsEnabledKey
                CardDepthSurface.CAST -> cardDepthCastEnabledKey
                CardDepthSurface.TRAILERS -> cardDepthTrailersEnabledKey
            }
            prefs[key] = enabled
        }
    }

    suspend fun resetCardDepthStyle() {
        store().edit { prefs ->
            prefs.remove(cardDepthEnabledKey)
            prefs.remove(cardDepthEdgeStrengthKey)
            prefs.remove(cardDepthSheenStrengthKey)
            prefs.remove(cardDepthEdgeCoverageKey)
            prefs.remove(cardDepthPostersEnabledKey)
            prefs.remove(cardDepthContinueWatchingEnabledKey)
            prefs.remove(cardDepthEpisodeCardsEnabledKey)
            prefs.remove(cardDepthCastEnabledKey)
            prefs.remove(cardDepthTrailersEnabledKey)
        }
    }

    suspend fun setBlurUnwatchedEpisodes(enabled: Boolean) {
        store().edit { prefs ->
            prefs[blurUnwatchedEpisodesKey] = enabled
        }
    }

    suspend fun setDetailSeasonPostersEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[detailSeasonPostersEnabledKey] = enabled
        }
    }

    suspend fun setRandomEpisodeEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[randomEpisodeEnabledKey] = enabled
        }
    }

    suspend fun setStartupSplashEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[startupSplashEnabledKey] = enabled
        }
    }

    suspend fun setAlwaysShowLandscapeClearlogo(enabled: Boolean) {
        store().edit { prefs ->
            prefs[alwaysShowLandscapeClearlogoKey] = enabled
        }
    }

    suspend fun setHeroDescriptionAutoScrollEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[heroDescriptionAutoScrollEnabledKey] = enabled
        }
    }

    suspend fun setEpisodeOptionsOverlayStyle(style: EpisodeOptionsOverlayStyle) {
        store().edit { prefs ->
            prefs[episodeOptionsOverlayStyleKey] = style.name
        }
    }

    suspend fun setHomeImdbRatingsVisibility(visibility: HomeImdbRatingsVisibility) {
        store().edit { prefs ->
            prefs[homeImdbRatingsVisibilityKey] = visibility.name
        }
    }

    suspend fun setDetailImdbRatingsVisibility(visibility: DetailImdbRatingsVisibility) {
        store().edit { prefs ->
            prefs[detailImdbRatingsVisibilityKey] = visibility.asEpisodeVisibility().name
        }
    }

    suspend fun setUseEpisodeThumbnailsInCw(enabled: Boolean) {
        store().edit { prefs ->
            prefs[useEpisodeThumbnailsInCwKey] = enabled
        }
    }

    suspend fun setShowContinueWatchingEpisodeCount(enabled: Boolean) {
        store().edit { prefs ->
            prefs[showContinueWatchingEpisodeCountKey] = enabled
        }
    }

    suspend fun setContinueWatchingEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[continueWatchingEnabledKey] = enabled
        }
    }

    suspend fun setContinueWatchingCardStyle(style: ContinueWatchingCardStyle) {
        store().edit { prefs ->
            prefs[continueWatchingCardStyleKey] = style.name
        }
    }

    suspend fun setShowUnairedNextUp(enabled: Boolean) {
        store().edit { prefs ->
            prefs[showUnairedNextUpKey] = enabled
        }
    }

    suspend fun setNextUpFromFurthestEpisode(enabled: Boolean) {
        store().edit { prefs ->
            prefs[nextUpFromFurthestEpisodeKey] = enabled
        }
    }

    suspend fun setBlurContinueWatchingNextUp(enabled: Boolean) {
        store().edit { prefs ->
            prefs[blurContinueWatchingNextUpKey] = enabled
        }
    }

    suspend fun setContinueWatchingSortMode(mode: ContinueWatchingSortMode) {
        store().edit { prefs ->
            prefs[continueWatchingSortModeKey] = mode.name
        }
    }

    suspend fun setContinueWatchingClickAction(action: ContinueWatchingClickAction) {
        store().edit { prefs ->
            prefs[continueWatchingClickActionKey] = action.name
        }
    }

    suspend fun setDetailPageTrailerButtonEnabled(enabled: Boolean) {
        store().edit { prefs ->
            prefs[detailPageTrailerButtonEnabledKey] = enabled
        }
    }

    suspend fun setPreferExternalMetaAddonDetail(enabled: Boolean) {
        store().edit { prefs ->
            prefs[preferExternalMetaAddonDetailKey] = enabled
        }
    }

    suspend fun setHideUnreleasedContent(enabled: Boolean) {
        store().edit { prefs ->
            prefs[hideUnreleasedContentKey] = enabled
        }
    }

    suspend fun setShowFullReleaseDate(enabled: Boolean) {
        store().edit { prefs ->
            prefs[showFullReleaseDateKey] = enabled
        }
    }

    private fun parseCatalogKeys(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val type = object : TypeToken<List<String>>() {}.type
            val parsed = gson.fromJson<List<String>>(json, type).orEmpty()
            normalizeCatalogOrderKeys(parsed)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun normalizeCatalogOrderKeys(keys: List<String>): List<String> {
        return keys.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
    }

    private fun parseCustomTitles(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val type = object : TypeToken<Map<String, String>>() {}.type
            gson.fromJson<Map<String, String>>(json, type).orEmpty()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun setCustomCatalogTitles(titles: Map<String, String>) {
        store().edit { prefs ->
            val filtered = titles.filterValues { it.isNotBlank() }
            if (filtered.isEmpty()) {
                prefs.remove(customCatalogTitlesKey)
            } else {
                prefs[customCatalogTitlesKey] = gson.toJson(filtered)
            }
        }
    }

    internal suspend fun getHomeCatalogSettingsState(): LocalHomeCatalogSettingsState {
        return readHomeCatalogSettingsState(store().data.first())
    }

    internal suspend fun exportCatalogSettingsToSyncPayload(
        addons: List<Addon>,
        collections: List<Collection>
    ): SyncHomeCatalogPayload {
        return buildHomeCatalogSyncPayload(
            addons = addons,
            collections = collections,
            localState = getHomeCatalogSettingsState()
        )
    }

    suspend fun applyCatalogSettingsFromRemote(payload: SyncHomeCatalogPayload) {
        val sortedItems = payload.items.sortedBy { it.order }
        val remoteOrderKeys = sortedItems.map { item ->
            if (item.isCollection) homeCollectionKey(item.collectionId)
            else homeCatalogKey(item.addonId, item.type, item.catalogId)
        }
        val remoteDisabledKeys = sortedItems.filter { !it.enabled }.map { item ->
            if (item.isCollection) homeCollectionKey(item.collectionId)
            else homeCatalogKey(item.addonId, item.type, item.catalogId)
        }
        val remoteTitles = sortedItems.associate { item ->
            val key = if (item.isCollection) homeCollectionKey(item.collectionId)
            else homeCatalogKey(item.addonId, item.type, item.catalogId)
            key to item.customTitle
        }.filterValues { it.isNotBlank() }

        store().edit { prefs ->
            val local = readHomeCatalogSettingsState(prefs)
            val orderKeys = remoteOrderKeys.withLocalOnlyKeys(local.orderKeys)
            val disabledKeys = remoteDisabledKeys + local.disabledKeys.filter(::isLocalOnlyHomeKey)
            val titles = remoteTitles + local.customTitles.filterKeys(::isLocalOnlyHomeKey)
            prefs[hideUnreleasedContentKey] = payload.hideUnreleasedContent
            if (orderKeys.isNotEmpty()) {
                prefs[homeCatalogOrderKeysKey] = gson.toJson(orderKeys)
            } else {
                prefs.remove(homeCatalogOrderKeysKey)
            }
            if (disabledKeys.isNotEmpty()) {
                prefs[disabledHomeCatalogKeysKey] = gson.toJson(disabledKeys)
            } else {
                prefs.remove(disabledHomeCatalogKeysKey)
            }
            if (titles.isNotEmpty()) {
                prefs[customCatalogTitlesKey] = gson.toJson(titles)
            } else {
                prefs.remove(customCatalogTitlesKey)
            }
        }
    }

    private fun readHomeCatalogSettingsState(prefs: Preferences): LocalHomeCatalogSettingsState {
        return LocalHomeCatalogSettingsState(
            orderKeys = parseCatalogKeys(prefs.getStringOrMigrateSet(homeCatalogOrderKeysKey)),
            disabledKeys = parseCatalogKeys(prefs.getStringOrMigrateSet(disabledHomeCatalogKeysKey)).toSet(),
            customTitles = parseCustomTitles(prefs.getStringOrMigrateSet(customCatalogTitlesKey)),
            hideUnreleasedContent = prefs[hideUnreleasedContentKey] ?: false
        )
    }
}

internal val legacySearchDiscoverEnabledKey = booleanPreferencesKey("search_discover_enabled")
internal val discoverLocationKey = stringPreferencesKey("discover_location")
internal val lastNonOffDiscoverLocationKey = stringPreferencesKey("last_non_off_discover_location")
