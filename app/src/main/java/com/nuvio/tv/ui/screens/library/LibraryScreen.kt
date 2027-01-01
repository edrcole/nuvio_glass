package com.nuvio.tv.ui.screens.library

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.focusable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import com.nuvio.tv.ui.components.LocalAppleTvBorderEnabled
import com.nuvio.tv.ui.components.LocalAppleTvCardStyleEnabled
import com.nuvio.tv.ui.components.LocalAppleTvDepthEnabled
import com.nuvio.tv.ui.components.LocalLiquidGlassButtonsEnabled
import com.nuvio.tv.ui.components.LocalLiquidGlassDropdownsEnabled
import com.nuvio.tv.ui.components.LocalLiquidGlassHazeState
import com.nuvio.tv.ui.components.appleLiquidGlassActionButtonSurface
import com.nuvio.tv.ui.components.appleLiquidGlassSurface
import com.nuvio.tv.ui.components.appleTvFocusBorderOverlay
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.core.cloud.CloudLibraryFile
import com.nuvio.tv.core.cloud.CloudLibraryItem
import com.nuvio.tv.core.cloud.CloudLibraryItemType
import com.nuvio.tv.core.cloud.CloudLibraryPlaybackInfo
import com.nuvio.tv.domain.model.LibraryListTab
import com.nuvio.tv.domain.model.LibrarySourceMode
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.ui.components.EmptyScreenState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyRowItems
import com.nuvio.tv.ui.components.recordLiquidGlassBackdrop
import com.nuvio.tv.ui.components.LocalLiquidGlassBackdrop
import com.nuvio.tv.ui.components.LocalInsideLiquidGlassBackdrop
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.data.local.LibraryCollectionsStore
import com.nuvio.tv.ui.screens.home.LocalLiquidGlassSidebarInset
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.ui.components.GridContentCard
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.home.HeroBackdropState
import com.nuvio.tv.ui.screens.stream.PlayerChoiceDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.nuvio.tv.ui.components.PosterCardDefaults
import com.nuvio.tv.domain.model.localizedTitle
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.localizedContentType
import com.nuvio.tv.ui.util.localizedGenreLabel
import kotlinx.coroutines.delay
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.TextStyle
import com.nuvio.tv.R

private const val KEY_REPEAT_THROTTLE_MS = 80L

private enum class LibraryViewMode {
    Saved,
    /** Titles saved to this device for offline watching. */
    Downloads,
    Cloud,
    Servers
}

@Composable
private fun localizedTypeLabel(key: String): String = when (key.lowercase()) {
    LibraryTypeTab.ALL_KEY -> stringResource(R.string.library_type_all)
    else -> localizedContentType(key)
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel = hiltViewModel(),
    serversViewModel: LibraryServersViewModel = hiltViewModel(),
    showBuiltInHeader: Boolean = true,
    onNavigateToDetail: (String, String, String?) -> Unit,
    onNavigateToCatalogSeeAll: (String, String, String) -> Unit = { _, _, _ -> },
    onCloudPlaybackResolved: (CloudLibraryPlaybackInfo) -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onPlayFile: (file: com.nuvio.tv.myfiles.MyFile, startOver: Boolean, wholeFolder: Boolean) -> Unit = { _, _, _ -> },
    /** A downloaded title was pressed: play it from the file on this device. */
    onPlayDownload: (com.nuvio.tv.core.downloads.VodDownloads.Item) -> Unit = {},
    /** A downloaded title was held: remove it. */
    onDeleteDownload: (com.nuvio.tv.core.downloads.VodDownloads.Item) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val watchedMovieIds by viewModel.watchedMovieIds.collectAsState()
    val watchedSeriesIds by viewModel.watchedSeriesIds.collectAsState()
    // Finished downloads, newest first: the Downloads view's whole content.
    val downloads by com.nuvio.tv.core.downloads.VodDownloads.state.collectAsState()
    // Load the saved list when the Library opens. Without this the Downloads view stayed empty
    // until the old downloads screen had been visited, because that was the only place that did it.
    val libraryContext = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.nuvio.tv.core.downloads.VodDownloads.init(libraryContext)
    }
    val finishedDownloads = downloads.completed.sortedByDescending { it.startedAtMs }
    // The grid's cards: one per film, one per show with its episodes together. A card that is
    // still saving comes first so progress stays at the top where it can be seen.
    val downloadCards = remember(downloads.items) {
        downloads.cards.sortedWith(
            compareByDescending<com.nuvio.tv.core.downloads.VodDownloads.State.Card> { it.anyDownloading }
                .thenByDescending { it.items.maxOfOrNull { item -> item.startedAtMs } ?: 0L }
        )
    }
    // What a press on a downloads card asked for, when it needs a question answered first.
    var cancelTarget by remember { mutableStateOf<com.nuvio.tv.core.downloads.VodDownloads.State.Card?>(null) }
    var deleteTarget by remember { mutableStateOf<com.nuvio.tv.core.downloads.VodDownloads.State.Card?>(null) }
    var episodeListCard by remember { mutableStateOf<com.nuvio.tv.core.downloads.VodDownloads.State.Card?>(null) }
    var episodeDeleteTarget by remember { mutableStateOf<com.nuvio.tv.core.downloads.VodDownloads.Item?>(null) }
    val activityContext = LocalContext.current
    val scope = rememberCoroutineScope()
    var showDeleteConfirm by remember(uiState.showManageDialog) { mutableStateOf(false) }
    var expandedPicker by remember { mutableStateOf<String?>(null) }
    var selectedViewMode by rememberSaveable { mutableStateOf(LibraryViewMode.Saved) }
    val servers by serversViewModel.servers.collectAsState()
    val serverShelves by serversViewModel.shelves.collectAsState()
    val hasServers = servers.enabledConnections.isNotEmpty()
    val viewModes = LibraryViewMode.entries.filter { it != LibraryViewMode.Servers || hasServers }
    val viewMode = selectedViewMode.takeIf { it in viewModes } ?: LibraryViewMode.Saved
    var activeCloudItem by remember { mutableStateOf<CloudLibraryItem?>(null) }
    var pendingCloudPlayback by remember { mutableStateOf<CloudLibraryPlaybackInfo?>(null) }
    var showCloudPlayerChoice by remember { mutableStateOf(false) }
    val primaryFocusRequester = remember { FocusRequester() }
    val selectorFocusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    var pendingPrimaryFocus by remember { mutableStateOf(true) }
    var serverFocusTarget by remember {
        mutableStateOf(serversViewModel.focusedShelfKey?.let { key -> serversViewModel.focusedIndexes[key]?.let { key to it } })
    }
    var lastFocusedPosterKey by rememberSaveable { mutableStateOf<String?>(null) }
    val visibleItemKeys = remember(uiState.visibleItems) {
        uiState.visibleItems.map { "${it.type}:${it.id}" }
    }
    val visibleItemIndexByKey = remember(visibleItemKeys) {
        visibleItemKeys.withIndex().associate { (index, key) -> key to index }
    }
    val posterFocusRequesters = remember(visibleItemKeys) {
        visibleItemKeys.associateWith { FocusRequester() }
    }
    val layoutDirection = LocalLayoutDirection.current
    val firstVisiblePosterKey = visibleItemKeys.firstOrNull()
    val firstVisibleCardKey = visibleItemKeys.let { keys ->
        if (layoutDirection == LayoutDirection.Rtl) {
            keys.lastOrNull()  // Last in logical order = rightmost in RTL
        } else {
            keys.firstOrNull() // First in logical order = leftmost in LTR
        }
    }
    val posterCardStyle = PosterCardDefaults.Style.copy(
        width = uiState.posterCardWidthDp.dp,
        height = (uiState.posterCardWidthDp * 3 / 2).dp,
        cornerRadius = uiState.posterCardCornerRadiusDp.dp
    )

    val routeCloudPlayback: (CloudLibraryPlaybackInfo) -> Unit = { info ->
        scope.launch {
            when (viewModel.getPlayerPreference()) {
                PlayerPreference.INTERNAL -> onCloudPlaybackResolved(info)
                PlayerPreference.EXTERNAL -> {
                    viewModel.launchCloudPlaybackExternally(info, activityContext)
                }
                PlayerPreference.ASK_EVERY_TIME -> {
                    pendingCloudPlayback = info
                    showCloudPlayerChoice = true
                }
            }
        }
    }

    LaunchedEffect(viewMode, uiState.cloudLibrary.isEnabled, uiState.cloudLibrary.isLoaded, uiState.cloudLibrarySettingsVersion) {
        if (viewMode == LibraryViewMode.Cloud) {
            viewModel.ensureCloudLibraryLoaded()
        }
    }

    LaunchedEffect(viewMode, servers.revision) {
        if (viewMode == LibraryViewMode.Servers) serversViewModel.load()
    }

    LaunchedEffect(uiState.isLoading) {
        if (uiState.isLoading) {
            pendingPrimaryFocus = true
        }
    }

    LaunchedEffect(uiState.isLoading, uiState.sourceMode, uiState.listTabs.size) {
        if (!uiState.isLoading && pendingPrimaryFocus && viewMode == LibraryViewMode.Servers && serverFocusTarget != null) {
            pendingPrimaryFocus = false
        }
        if (!uiState.isLoading && pendingPrimaryFocus) {
            val restoreKey = lastFocusedPosterKey
            val restoreIndex = restoreKey?.let { visibleItemIndexByKey[it] }
            val restoreRequester = restoreKey?.let { posterFocusRequesters[it] }

            var focused = false
            if (restoreIndex != null && restoreRequester != null) {
                if (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0) {
                    runCatching { gridState.scrollToItem(restoreIndex) }
                }
                focused = runCatching { restoreRequester.requestFocus() }.isSuccess
                if (!focused) {
                    delay(16)
                    focused = runCatching { restoreRequester.requestFocus() }.isSuccess
                }
            }

            if (!focused) {
                focused = runCatching { primaryFocusRequester.requestFocus() }.isSuccess
            }
            if (!focused) {
                delay(16)
                runCatching { primaryFocusRequester.requestFocus() }
            }
            pendingPrimaryFocus = false
        }
    }

    LaunchedEffect(uiState.sortSelectionVersion, firstVisiblePosterKey) {
        if (uiState.sortSelectionVersion <= 0L) return@LaunchedEffect
        val targetKey = firstVisiblePosterKey ?: return@LaunchedEffect
        runCatching { gridState.scrollToItem(0) }
        var focused = false
        repeat(6) {
            focused = posterFocusRequesters[targetKey]
                ?.let { requester -> runCatching { requester.requestFocus() }.isSuccess }
                ?: false
            if (focused) return@LaunchedEffect
            delay(24)
        }
    }

    if (uiState.isLoading) {
        val loadingFocusRequester = remember { FocusRequester() }
        val loadingLabel = stringResource(R.string.library_syncing_library)
        LaunchedEffect(uiState.isLoading) {
            loadingFocusRequester.requestFocus()
        }

        Box(
            modifier = Modifier
                .fillMaxSize(),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(loadingFocusRequester)
                    .semantics { contentDescription = loadingLabel }
                    .focusable()
            )
            Column(
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                LoadingIndicator()
                Text(
                    text = stringResource(R.string.library_syncing_library),
                    style = MaterialTheme.typography.bodyMedium,
                    color = NuvioTheme.colors.TextSecondary
                )
            }
        }
        return
    }

    val lastKeyRepeatTime = remember { longArrayOf(0L) }

    val globalLandscape = com.nuvio.tv.ui.components.LocalLandscapePosterMode.current
    val homeLayout by viewModel.homeLayout.collectAsState(initial = HomeLayout.MODERN)
    val activeProfileId by viewModel.activeProfileId.collectAsState()
    LaunchedEffect(activeProfileId) {
        LibraryCollectionsStore.ensureLoaded(activityContext, activeProfileId)
    }
    val customCollections by LibraryCollectionsStore.collections.collectAsState()
    var focusedSavedItem by remember { mutableStateOf<LibraryEntry?>(null) }
    val libraryBackdrop = com.nuvio.tv.ui.components.rememberKyantLiquidGlassBackdrop()
    val sidebarInset = LocalLiquidGlassSidebarInset.current
    var isSwitcherFocused by remember { mutableStateOf(false) }
    var activeSavedRowState by remember { mutableStateOf<androidx.compose.foundation.lazy.LazyListState?>(null) }
    var activeSavedRowFirstRequester by remember { mutableStateOf<FocusRequester?>(null) }
    var activeSavedColIndex by remember { mutableStateOf(0) }
    val sidebarExpanded = com.nuvio.tv.LocalSidebarExpanded.current

    androidx.activity.compose.BackHandler(enabled = !isSwitcherFocused && !sidebarExpanded) {
        val rowState = activeSavedRowState
        val firstReq = activeSavedRowFirstRequester
        if (viewMode == LibraryViewMode.Saved && homeLayout != HomeLayout.GRID && rowState != null &&
            (activeSavedColIndex > 0 || rowState.firstVisibleItemIndex > 0)
        ) {
            scope.launch {
                runCatching { rowState.scrollToItem(0) }
                activeSavedColIndex = 0
                if (firstReq != null) runCatching { firstReq.requestFocus() }
            }
        } else {
            runCatching { primaryFocusRequester.requestFocus() }
        }
    }

    val renderTopBar: @Composable () -> Unit = {
        val liquidGlassButtons = LocalLiquidGlassButtonsEnabled.current
        var dlFocused by remember { mutableStateOf(false) }
        LibraryViewModeRow(
            modes = viewModes,
            selectedMode = viewMode,
            primaryFocusRequester = primaryFocusRequester,
            onSwitcherFocusChanged = { isSwitcherFocused = it },
            onSelected = { mode ->
                selectedViewMode = mode
                expandedPicker = null
            },
            trailing = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (viewMode == LibraryViewMode.Saved) {
                        LibraryCompactFiltersBar(
                            sourceMode = uiState.sourceMode,
                            listTabs = uiState.listTabs,
                            typeTabs = uiState.availableTypeTabs,
                            sortOptions = uiState.availableSortOptions,
                            genres = uiState.availableGenres,
                            years = uiState.availableYears,
                            selectedListKey = uiState.selectedListKey,
                            selectedTypeTab = uiState.selectedTypeTab,
                            selectedSortOption = uiState.selectedSortOption,
                            selectedGenre = uiState.selectedGenre,
                            selectedYear = uiState.selectedYear,
                            selectedWatchedFilter = uiState.selectedWatchedFilter,
                            primaryFocusRequester = selectorFocusRequester,
                            upFocusRequester = primaryFocusRequester,
                            onSelectList = { key -> viewModel.onSelectListTab(key) },
                            onSelectType = { type -> viewModel.onSelectTypeTab(type) },
                            onSelectSort = { sort -> viewModel.onSelectSortOption(sort) },
                            onSelectGenre = { genre -> viewModel.onSelectGenre(genre) },
                            onSelectYear = { year -> viewModel.onSelectYear(year) },
                            onSelectWatchedFilter = { filter -> viewModel.onSelectWatchedFilter(filter) }
                        )
                    }
                    if (liquidGlassButtons) {
                        com.nuvio.tv.ui.components.LiquidGlassIconButton(
                            icon = Icons.Default.Download,
                            contentDescription = stringResource(R.string.vod_downloads_title),
                            onClick = onOpenDownloads,
                            size = 44.dp
                        )
                    } else {
                        IconButton(
                            onClick = onOpenDownloads,
                            modifier = Modifier
                                .size(44.dp)
                                .onFocusChanged { dlFocused = it.isFocused },
                            colors = IconButtonDefaults.colors(
                                containerColor = NuvioTheme.colors.BackgroundCard,
                                contentColor = NuvioTheme.colors.TextPrimary
                            )
                        ) {
                            Icon(
                                Icons.Default.Download,
                                contentDescription = stringResource(R.string.vod_downloads_title)
                            )
                        }
                    }
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (com.nuvio.tv.ui.components.LocalLiquidGlassPremiumEnabled.current &&
                        com.nuvio.tv.ui.components.isLiquidGlassPremiumSupported()
                    ) {
                        Modifier.recordLiquidGlassBackdrop(libraryBackdrop)
                    } else {
                        Modifier
                    }
                )
        ) {
            if (viewMode == LibraryViewMode.Saved && homeLayout != HomeLayout.GRID) {
                LibrarySavedHomeStyleContent(
                    uiState = uiState,
                    customCollections = customCollections,
                    focusedSavedItem = focusedSavedItem ?: uiState.visibleItems.firstOrNull(),
                    posterCardStyle = posterCardStyle,
                    watchedMovieIds = watchedMovieIds,
                    watchedSeriesIds = watchedSeriesIds,
                    sidebarInset = sidebarInset,
                    posterFocusRequesters = posterFocusRequesters,
                    onItemFocused = { item ->
                        val focusKey = "${item.type}:${item.id}"
                        lastFocusedPosterKey = focusKey
                        focusedSavedItem = item
                        viewModel.prefetchMetaOnFocus(item.id, item.type)
                    },
                    onRowItemFocused = { colIdx, listState, firstReq ->
                        activeSavedColIndex = colIdx
                        activeSavedRowState = listState
                        activeSavedRowFirstRequester = firstReq
                    },
                    onItemClick = { item ->
                        val focusKey = "${item.type}:${item.id}"
                        lastFocusedPosterKey = focusKey
                        val backdrop = viewModel.getCachedBackdrop(item.id, item.type)
                        HeroBackdropState.update(backdrop)
                        onNavigateToDetail(item.id, item.type, item.addonBaseUrl)
                    },
                    onItemLongPress = { item ->
                        val focusKey = "${item.type}:${item.id}"
                        lastFocusedPosterKey = focusKey
                        val preview = item.toMetaPreview().copy(posterShape = PosterShape.POSTER)
                        viewModel.posterOptions.show(preview, item.addonBaseUrl)
                    },
                    onManageLists = viewModel::onOpenManageLists,
                    onRefresh = viewModel::onRefresh
                )
            } else {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(
            minSize = if (globalLandscape) posterCardStyle.height else posterCardStyle.width
        ),
        state = gridState,
        modifier = Modifier
            .fillMaxSize()
            .focusRestorer {
                val lastKey = lastFocusedPosterKey
                (if (lastKey != null && lastKey in posterFocusRequesters) {
                    posterFocusRequesters[lastKey]
                } else {
                    posterFocusRequesters[firstVisibleCardKey]
                }) ?: FocusRequester()
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount > 0) {
                    val now = System.currentTimeMillis()
                    if (now - lastKeyRepeatTime[0] < KEY_REPEAT_THROTTLE_MS) {
                        return@onPreviewKeyEvent true
                    }
                    lastKeyRepeatTime[0] = now
                }
                false
            },
        contentPadding = PaddingValues(start = NuvioTheme.spacing.xxxl + sidebarInset, end = NuvioTheme.spacing.xxxl, top = 84.dp, bottom = NuvioTheme.spacing.xxl),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        if (viewMode == LibraryViewMode.Saved) {
            if (uiState.listManagement != null && uiState.isTrackingAuthenticated) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LibraryActionsRow(
                        pending = uiState.pendingOperation,
                        isSyncing = uiState.isSyncing,
                        showManageLists = uiState.listManagement != null,
                        onManageLists = viewModel::onOpenManageLists,
                        onRefresh = viewModel::onRefresh
                    )
                }
            }

            if (uiState.visibleItems.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val title = when {
                        uiState.sourceMode == LibrarySourceMode.TRAKT && !uiState.isTrackingAuthenticated -> stringResource(R.string.library_empty_trakt_not_auth_title)
                        uiState.sourceMode == LibrarySourceMode.SIMKL && !uiState.isTrackingAuthenticated -> stringResource(R.string.library_empty_simkl_not_auth_title)
                        else -> stringResource(R.string.library_empty_title)
                    }
                    val subtitle = when {
                        uiState.sourceMode == LibrarySourceMode.TRAKT && !uiState.isTrackingAuthenticated -> stringResource(R.string.library_empty_trakt_not_auth_subtitle)
                        uiState.sourceMode == LibrarySourceMode.SIMKL && !uiState.isTrackingAuthenticated -> stringResource(R.string.library_empty_simkl_not_auth_subtitle)
                        uiState.sourceMode == LibrarySourceMode.TRAKT || uiState.sourceMode == LibrarySourceMode.MDBLIST ||
                            uiState.sourceMode == LibrarySourceMode.WETRAKR || uiState.sourceMode == LibrarySourceMode.ANILIST -> stringResource(R.string.library_empty_trakt_hint)
                        uiState.sourceMode == LibrarySourceMode.SIMKL -> stringResource(R.string.library_empty_simkl_hint)
                        else -> stringResource(R.string.library_empty_local_hint)
                    }
                    EmptyScreenState(
                        title = title,
                        subtitle = subtitle,
                        icon = Icons.Default.BookmarkBorder,
                        modifier = Modifier.padding(vertical = NuvioTheme.spacing.xl),
                        height = Dp.Unspecified
                    )
                }
            }

            if (uiState.visibleItems.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "Generale",
                        style = MaterialTheme.typography.headlineMedium,
                        color = NuvioTheme.colors.TextPrimary,
                        modifier = Modifier.padding(top = NuvioTheme.spacing.xs)
                    )
                }
            }

            items(uiState.visibleItems, key = { "gen:${it.type}:${it.id}" }) { item ->
                val focusKey = "${item.type}:${item.id}"
                val isSeries = item.type.equals("series", ignoreCase = true) || item.type.equals("tv", ignoreCase = true)
                val previewForLongPress = remember(item) {
                    item.toMetaPreview().copy(posterShape = PosterShape.POSTER)
                }
                GridContentCard(
                    item = previewForLongPress,
                    posterCardStyle = posterCardStyle,
                    isWatched = if (isSeries) item.id in watchedSeriesIds else item.id in watchedMovieIds,
                    focusRequester = posterFocusRequesters[focusKey],
                    showLabel = true,
                    onFocused = {
                        lastFocusedPosterKey = focusKey
                        focusedSavedItem = item
                        viewModel.prefetchMetaOnFocus(item.id, item.type)
                    },
                    onClick = {
                        lastFocusedPosterKey = focusKey
                        val backdrop = viewModel.getCachedBackdrop(item.id, item.type)
                        HeroBackdropState.update(backdrop)
                        onNavigateToDetail(item.id, item.type, item.addonBaseUrl)
                    },
                    onLongPress = {
                        lastFocusedPosterKey = focusKey
                        viewModel.posterOptions.show(previewForLongPress, item.addonBaseUrl)
                    }
                )
            }

            customCollections.forEach { collection ->
                val collectionItems = uiState.visibleItems.filter {
                    LibraryCollectionsStore.itemKey(it.type, it.id) in collection.itemKeys
                }
                if (collectionItems.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "col_hdr_${collection.id}") {
                        Text(
                            text = collection.name,
                            style = MaterialTheme.typography.headlineMedium,
                            color = NuvioTheme.colors.TextPrimary,
                            modifier = Modifier.padding(top = NuvioTheme.spacing.md)
                        )
                    }
                    items(collectionItems, key = { "col:${collection.id}:${it.type}:${it.id}" }) { item ->
                        val isSeries = item.type.equals("series", ignoreCase = true) || item.type.equals("tv", ignoreCase = true)
                        val previewForLongPress = remember(item) {
                            item.toMetaPreview().copy(posterShape = PosterShape.POSTER)
                        }
                        GridContentCard(
                            item = previewForLongPress,
                            posterCardStyle = posterCardStyle,
                            isWatched = if (isSeries) item.id in watchedSeriesIds else item.id in watchedMovieIds,
                            showLabel = true,
                            onFocused = {
                                focusedSavedItem = item
                                viewModel.prefetchMetaOnFocus(item.id, item.type)
                            },
                            onClick = {
                                val backdrop = viewModel.getCachedBackdrop(item.id, item.type)
                                HeroBackdropState.update(backdrop)
                                onNavigateToDetail(item.id, item.type, item.addonBaseUrl)
                            },
                            onLongPress = {
                                viewModel.posterOptions.show(previewForLongPress, item.addonBaseUrl)
                            }
                        )
                    }
                }
            }
        } else if (viewMode == LibraryViewMode.Downloads) {
            // Saving and saved, as posters. A title still downloading shows its progress on the
            // card, so there is nothing to go and check in another screen.
            item(span = { GridItemSpan(maxLineSpan) }) {
                LibraryDownloadsHeader(
                    count = finishedDownloads.size,
                    activeCount = downloads.active.size
                )
            }
            // The header itself says "Titles you download appear here" when there is nothing, so
            // this block is only for the gap above the first poster being drawn.
            items(downloadCards, key = { it.key }) { card ->
                LibraryDownloadCard(
                    card = card,
                    onClick = {
                        when {
                            // A show always opens its episodes, even while one is still saving:
                            // otherwise a card with something downloading had no way to reach the
                            // episodes already saved on it. Each row decides what it can do.
                            card.isSeries -> episodeListCard = card
                            card.anyDownloading -> cancelTarget = card
                            else -> card.items.firstOrNull()?.let(onPlayDownload)
                        }
                    },
                    onLongClick = {
                        when {
                            card.anyDownloading -> cancelTarget = card
                            // A film or a show asks before anything is deleted.
                            else -> deleteTarget = card
                        }
                    }
                )
            }
        } else if (viewMode == LibraryViewMode.Servers) {
            libraryServerContent(
                shelves = serverShelves,
                posterCardStyle = posterCardStyle,
                rowInset = NuvioTheme.spacing.xxxl,
                focusTarget = serverFocusTarget,
                focusedIndexes = serversViewModel.focusedIndexes,
                onItemFocused = { shelfKey, index ->
                    val target = serverFocusTarget
                    if (target == null || target == shelfKey to index) {
                        serverFocusTarget = null
                        serversViewModel.onItemFocused(shelfKey, index)
                    }
                },
                isWatched = { item ->
                    val isSeries = item.apiType.equals("series", ignoreCase = true) || item.apiType.equals("tv", ignoreCase = true)
                    if (isSeries) item.id in watchedSeriesIds else item.id in watchedMovieIds
                },
                onItemClick = { itemId, itemType, addonBaseUrl -> onNavigateToDetail(itemId, itemType, addonBaseUrl) },
                onSeeAll = { row -> onNavigateToCatalogSeeAll(row.catalogId, row.addonId, row.apiType) },
                onItemLongPress = { item, addonBaseUrl -> viewModel.posterOptions.show(item, addonBaseUrl) }
            )
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) {
                var showCloudSearch by rememberSaveable { mutableStateOf(false) }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CloudLibrarySelectorsRow(
                        providerOptions = uiState.availableCloudProviders,
                        typeOptions = uiState.availableCloudTypes,
                        selectedProviderId = uiState.selectedCloudProviderId,
                        selectedType = uiState.selectedCloudType,
                        isRefreshing = uiState.cloudLibrary.isRefreshing,
                        searchOpen = showCloudSearch || uiState.cloudSearchQuery.isNotBlank(),
                        upFocusRequester = primaryFocusRequester,
                        expandedPicker = expandedPicker,
                        onExpandedChange = { picker, shouldExpand ->
                            expandedPicker = if (shouldExpand) picker else null
                        },
                        onSelectProvider = { providerId ->
                            viewModel.onSelectCloudProvider(providerId)
                            expandedPicker = null
                        },
                        onSelectType = { type ->
                            viewModel.onSelectCloudType(type)
                            expandedPicker = null
                        },
                        onToggleSearch = { showCloudSearch = !showCloudSearch },
                        onRefresh = viewModel::refreshCloudLibrary
                    )
                    if (showCloudSearch || uiState.cloudSearchQuery.isNotBlank()) {
                        CloudLibrarySearchRow(
                            query = uiState.cloudSearchQuery,
                            onQueryChange = viewModel::onCloudSearchQueryChange
                        )
                    }
                }
            }

            if (uiState.cloudLibrary.isRefreshing && uiState.visibleCloudItems.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    CloudLibraryLoadingState()
                }
            } else if (!uiState.cloudLibrary.isEnabled) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.cloud_library_disabled_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = NuvioTheme.colors.TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.cloud_library_disabled_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = NuvioTheme.colors.TextSecondary
                        )
                    }
                }
            } else if (!uiState.cloudLibrary.hasConnectedProvider) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.cloud_library_connect_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = NuvioTheme.colors.TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.cloud_library_connect_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = NuvioTheme.colors.TextSecondary
                        )
                    }
                }
            } else if (uiState.visibleCloudItems.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.cloud_library_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = NuvioTheme.colors.TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.cloud_library_empty_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = NuvioTheme.colors.TextSecondary
                        )
                    }
                }
            }

            items(
                items = uiState.visibleCloudItems,
                key = { it.stableKey },
                span = { GridItemSpan(maxLineSpan) }
            ) { item ->
                CloudLibraryCard(
                    item = item,
                    isResolving = uiState.resolvingCloudFileKey?.startsWith(item.stableKey) == true,
                    onClick = {
                        val playableFiles = item.playableFiles
                        when (playableFiles.size) {
                            0 -> viewModel.onCloudItemHasNoPlayableFiles()
                            1 -> viewModel.resolveCloudPlayback(item, playableFiles.first(), routeCloudPlayback)
                            else -> activeCloudItem = item
                        }
                    }
                )
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(modifier = Modifier.height(NuvioTheme.spacing.sm)) }
    }
            }
        }

        androidx.compose.runtime.CompositionLocalProvider(
            LocalLiquidGlassBackdrop provides libraryBackdrop,
            LocalInsideLiquidGlassBackdrop provides false
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = NuvioTheme.spacing.xxxl + sidebarInset,
                        end = NuvioTheme.spacing.xxxl,
                        top = 22.dp
                    )
            ) {
                renderTopBar()
            }
        }
    }

    if (uiState.showManageDialog && uiState.listManagement != null) {
        ManageListsDialog(
            capabilities = requireNotNull(uiState.listManagement),
            tabs = uiState.listTabs,
            selectedKey = uiState.manageSelectedListKey,
            errorMessage = uiState.errorMessage,
            pending = uiState.pendingOperation,
            onSelect = viewModel::onSelectManageList,
            onCreate = viewModel::onStartCreateList,
            onEdit = viewModel::onStartEditList,
            onMoveUp = viewModel::onMoveSelectedListUp,
            onMoveDown = viewModel::onMoveSelectedListDown,
            onDelete = { showDeleteConfirm = true },
            onDismiss = viewModel::onCloseManageLists
        )
    }

    if (showDeleteConfirm && uiState.showManageDialog) {
        ConfirmDeleteDialog(
            pending = uiState.pendingOperation,
            onConfirm = {
                showDeleteConfirm = false
                viewModel.onDeleteSelectedList()
            },
            onCancel = { showDeleteConfirm = false }
        )
    }

    // A downloads card that needs a question answered before it acts.
    cancelTarget?.let { target ->
        DownloadCancelDialog(
            card = target,
            onDismiss = { cancelTarget = null },
            onConfirm = {
                target.downloading.forEach { com.nuvio.tv.core.downloads.VodDownloads.cancel(it.id) }
                cancelTarget = null
            }
        )
    }
    deleteTarget?.let { target ->
        DownloadDeleteShowDialog(
            card = target,
            subtitle = if (target.isSeries) null else stringResource(R.string.library_downloads_delete_movie),
            onDismiss = { deleteTarget = null },
            onConfirm = {
                target.items.forEach { onDeleteDownload(it) }
                deleteTarget = null
            }
        )
    }
    episodeDeleteTarget?.let { item ->
        DownloadDeleteEpisodeDialog(
            item = item,
            onDismiss = { episodeDeleteTarget = null },
            onConfirm = {
                onDeleteDownload(item)
                episodeDeleteTarget = null
            }
        )
    }
    episodeListCard?.let { target ->
        DownloadEpisodesDialog(
            card = target,
            onDismiss = { episodeListCard = null },
            onPlay = { item ->
                episodeListCard = null
                onPlayDownload(item)
            },
            onDelete = { item -> episodeDeleteTarget = item },
            onCancel = { item ->
                episodeListCard = null
                com.nuvio.tv.core.downloads.VodDownloads.cancel(item.id)
            }
        )
    }

    val listEditor = uiState.listEditorState
    if (listEditor != null && uiState.showManageDialog && uiState.listManagement != null) {
        ListEditorDialog(
            capabilities = requireNotNull(uiState.listManagement),
            state = listEditor,
            pending = uiState.pendingOperation,
            onNameChanged = viewModel::onUpdateEditorName,
            onDescriptionChanged = viewModel::onUpdateEditorDescription,
            onPrivacyChanged = viewModel::onUpdateEditorPrivacy,
            onSave = viewModel::onSubmitEditor,
            onCancel = viewModel::onCancelEditor
        )
    }

    activeCloudItem?.let { item ->
        CloudFilePickerDialog(
            item = item,
            resolvingFileKey = uiState.resolvingCloudFileKey,
            onPlay = { file ->
                viewModel.resolveCloudPlayback(item, file) { info ->
                    activeCloudItem = null
                    routeCloudPlayback(info)
                }
            },
            onDismiss = { activeCloudItem = null }
        )
    }

    if (showCloudPlayerChoice && pendingCloudPlayback != null) {
        PlayerChoiceDialog(
            onInternalSelected = {
                showCloudPlayerChoice = false
                pendingCloudPlayback?.let(onCloudPlaybackResolved)
                pendingCloudPlayback = null
            },
            onExternalSelected = {
                showCloudPlayerChoice = false
                val info = pendingCloudPlayback
                pendingCloudPlayback = null
                if (info != null) {
                    scope.launch { viewModel.launchCloudPlaybackExternally(info, activityContext) }
                }
            },
            onDismiss = {
                showCloudPlayerChoice = false
                pendingCloudPlayback = null
            }
        )
    }

    val transientMessage = uiState.transientMessage
    if (!transientMessage.isNullOrBlank()) {
        Box(
            modifier = Modifier
                .fillMaxSize(),
            contentAlignment = androidx.compose.ui.Alignment.TopCenter
        ) {
            Text(
                text = transientMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = NuvioTheme.colors.TextPrimary,
                modifier = Modifier
                    .padding(top = NuvioTheme.spacing.xl)
                    .background(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(10.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }
    }

    val posterOptionsState by viewModel.posterOptions.state.collectAsState()
    com.nuvio.tv.ui.components.posteroptions.PosterOptionsHost(
        state = posterOptionsState,
        controller = viewModel.posterOptions,
        onNavigateToDetail = { id, type, addonBaseUrl ->
            onNavigateToDetail(id, type, addonBaseUrl.takeIf { it.isNotBlank() })
        }
    )
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun LibraryViewModeRow(
    modes: List<LibraryViewMode>,
    selectedMode: LibraryViewMode,
    primaryFocusRequester: FocusRequester,
    onSwitcherFocusChanged: (Boolean) -> Unit = {},
    onSelected: (LibraryViewMode) -> Unit,
    /** Optional action pinned to the right of the tabs. */
    trailing: (@Composable () -> Unit)? = null
) {
    val liquidGlassButtons = LocalLiquidGlassButtonsEnabled.current
    val hazeState = LocalLiquidGlassHazeState.current
    val showBorder = LocalAppleTvBorderEnabled.current
    val pillShape = RoundedCornerShape(999.dp)
    var focusedMode by remember { mutableStateOf<LibraryViewMode?>(null) }

    // Same 500ms settle behavior as the sidebar: fast D-pad scrolling never preloads intermediate tabs.
    LaunchedEffect(focusedMode) {
        val target = focusedMode ?: return@LaunchedEffect
        if (target == selectedMode) return@LaunchedEffect
        delay(500L)
        if (focusedMode == target) onSelected(target)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        if (liquidGlassButtons) {
            val tabItems = modes.map { mode ->
                val label = when (mode) {
                    LibraryViewMode.Saved -> stringResource(R.string.library_source_saved)
                    LibraryViewMode.Downloads -> stringResource(R.string.vod_downloads_title)
                    LibraryViewMode.Cloud -> stringResource(R.string.library_source_cloud)
                    LibraryViewMode.Servers -> stringResource(R.string.library_source_servers)
                }
                com.nuvio.tv.ui.components.LiquidGlassTabItem(id = mode, label = label)
            }
            com.nuvio.tv.ui.components.LiquidGlassSegmentedBar(
                items = tabItems,
                selectedId = selectedMode,
                onSelect = onSelected,
                modifier = Modifier.onFocusChanged { onSwitcherFocusChanged(it.hasFocus) },
                itemFocusRequesters = mapOf(selectedMode to primaryFocusRequester),
                onItemFocused = { focusedMode = it },
                height = 44.dp
            )
        } else {
            Row(
                modifier = Modifier.onFocusChanged { onSwitcherFocusChanged(it.hasFocus) },
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                modes.forEach { mode ->
                    val selected = mode == selectedMode
                    val label = when (mode) {
                        LibraryViewMode.Saved -> stringResource(R.string.library_source_saved)
                        LibraryViewMode.Downloads -> stringResource(R.string.vod_downloads_title)
                        LibraryViewMode.Cloud -> stringResource(R.string.library_source_cloud)
                        LibraryViewMode.Servers -> stringResource(R.string.library_source_servers)
                    }
                    Button(
                        onClick = { onSelected(mode) },
                        modifier = Modifier
                            .then(if (selected) Modifier.focusRequester(primaryFocusRequester) else Modifier)
                            .semantics {
                                role = Role.Tab
                                this.selected = selected
                            },
                        colors = ButtonDefaults.colors(
                            containerColor = if (selected) NuvioTheme.colors.FocusBackground else NuvioTheme.colors.BackgroundCard,
                            contentColor = NuvioTheme.colors.TextPrimary
                        )
                    ) {
                        Text(text = label)
                    }
                }
            }
        }
        trailing?.invoke()
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LibraryCompactFiltersBar(
    sourceMode: LibrarySourceMode,
    listTabs: List<LibraryListTab>,
    typeTabs: List<LibraryTypeTab>,
    sortOptions: List<LibrarySortOption>,
    genres: List<FilterOption>,
    years: List<FilterOption>,
    selectedListKey: String?,
    selectedTypeTab: LibraryTypeTab?,
    selectedSortOption: LibrarySortOption,
    selectedGenre: String?,
    selectedYear: String?,
    selectedWatchedFilter: LibraryWatchedFilter,
    primaryFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    onSelectList: (String) -> Unit,
    onSelectType: (LibraryTypeTab) -> Unit,
    onSelectSort: (LibrarySortOption) -> Unit,
    onSelectGenre: (String?) -> Unit,
    onSelectYear: (String?) -> Unit,
    onSelectWatchedFilter: (LibraryWatchedFilter) -> Unit
) {
    val liquidGlassButtons = LocalLiquidGlassButtonsEnabled.current
    val hazeState = LocalLiquidGlassHazeState.current
    val showBorder = LocalAppleTvBorderEnabled.current
    var showFilterModal by remember { mutableStateOf(false) }
    var showSortModal by remember { mutableStateOf(false) }
    var filterFocused by remember { mutableStateOf(false) }
    var sortFocused by remember { mutableStateOf(false) }
    val pillShape = RoundedCornerShape(999.dp)

    val activeFilterCount = listOfNotNull(
        selectedTypeTab?.takeIf { it.key != LibraryTypeTab.ALL_KEY },
        selectedGenre,
        selectedYear,
        selectedWatchedFilter.takeIf { it != LibraryWatchedFilter.ALL }
    ).size

    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        if (liquidGlassButtons) {
            com.nuvio.tv.ui.components.LiquidGlassPillButton(
                label = if (activeFilterCount > 0) "Filtra ($activeFilterCount)" else "Filtra",
                icon = Icons.Default.FilterList,
                isSelected = activeFilterCount > 0,
                onClick = { showFilterModal = true },
                modifier = Modifier
                    .focusRequester(primaryFocusRequester)
                    .focusProperties { up = upFocusRequester }
            )
            com.nuvio.tv.ui.components.LiquidGlassPillButton(
                label = stringResource(selectedSortOption.labelResId),
                icon = Icons.Default.SwapVert,
                isSelected = false,
                onClick = { showSortModal = true },
                modifier = Modifier.focusProperties { up = upFocusRequester }
            )
        } else {
            Button(
                onClick = { showFilterModal = true },
                modifier = Modifier
                    .focusRequester(primaryFocusRequester)
                    .focusProperties { up = upFocusRequester }
                    .onFocusChanged { filterFocused = it.isFocused },
                colors = ButtonDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundCard,
                    contentColor = NuvioTheme.colors.TextPrimary
                )
            ) {
                Icon(Icons.Default.FilterList, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (activeFilterCount > 0) "Filtra ($activeFilterCount)" else "Filtra")
            }

            Button(
                onClick = { showSortModal = true },
                modifier = Modifier
                    .focusProperties { up = upFocusRequester }
                    .onFocusChanged { sortFocused = it.isFocused },
                colors = ButtonDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundCard,
                    contentColor = NuvioTheme.colors.TextPrimary
                )
            ) {
                Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(selectedSortOption.labelResId))
            }
        }
    }

    if (showFilterModal) {
        NuvioDialog(
            onDismiss = { showFilterModal = false },
            title = "Filtra libreria",
            width = 640.dp
        ) {
            LazyColumn(
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Text("Tipo", style = MaterialTheme.typography.labelLarge, color = NuvioTheme.colors.TextSecondary)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        typeTabs.forEach { tab ->
                            val isSel = tab.key == selectedTypeTab?.key
                            LibraryModalChip(
                                label = localizedTypeLabel(tab.key),
                                selected = isSel,
                                onClick = { onSelectType(tab) }
                            )
                        }
                    }
                }
                if (genres.isNotEmpty()) {
                    item {
                        Text("Genere", style = MaterialTheme.typography.labelLarge, color = NuvioTheme.colors.TextSecondary)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LibraryModalChip(
                                label = stringResource(R.string.library_type_all),
                                selected = selectedGenre == null,
                                onClick = { onSelectGenre(null) }
                            )
                            genres.take(8).forEach { g ->
                                LibraryModalChip(
                                    label = "${localizedGenreLabel(g.label)} (${g.count})",
                                    selected = selectedGenre == g.key,
                                    onClick = { onSelectGenre(g.key) }
                                )
                            }
                        }
                    }
                }
                if (years.isNotEmpty()) {
                    item {
                        Text("Anno", style = MaterialTheme.typography.labelLarge, color = NuvioTheme.colors.TextSecondary)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LibraryModalChip(
                                label = stringResource(R.string.library_type_all),
                                selected = selectedYear == null,
                                onClick = { onSelectYear(null) }
                            )
                            years.take(8).forEach { y ->
                                LibraryModalChip(
                                    label = "${y.label} (${y.count})",
                                    selected = selectedYear == y.key,
                                    onClick = { onSelectYear(y.key) }
                                )
                            }
                        }
                    }
                }
                item {
                    Text("Visti", style = MaterialTheme.typography.labelLarge, color = NuvioTheme.colors.TextSecondary)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LibraryWatchedFilter.entries.forEach { wf ->
                            val label = when (wf) {
                                LibraryWatchedFilter.ALL -> "Tutti"
                                LibraryWatchedFilter.WATCHED -> "Guardati"
                                LibraryWatchedFilter.UNWATCHED -> "Non guardati"
                            }
                            LibraryModalChip(
                                label = label,
                                selected = selectedWatchedFilter == wf,
                                onClick = { onSelectWatchedFilter(wf) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSortModal) {
        NuvioDialog(
            onDismiss = { showSortModal = false },
            title = "Ordina libreria",
            width = 420.dp
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sortOptions.forEach { option ->
                    LibraryModalChip(
                        label = stringResource(option.labelResId),
                        selected = option == selectedSortOption,
                        onClick = {
                            onSelectSort(option)
                            showSortModal = false
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LibraryModalChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val liquidGlassButtons = LocalLiquidGlassButtonsEnabled.current
    val hazeState = LocalLiquidGlassHazeState.current
    val showBorder = LocalAppleTvBorderEnabled.current
    var focused by remember { mutableStateOf(false) }
    val pillShape = RoundedCornerShape(999.dp)
    Button(
        onClick = onClick,
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .then(
                if (liquidGlassButtons) {
                    Modifier.appleLiquidGlassActionButtonSurface(
                        shape = pillShape,
                        hazeState = hazeState,
                        isFocused = focused,
                        isSelected = selected,
                        showBorder = showBorder,
                        videoActive = false
                    )
                } else {
                    Modifier
                }
            ),
        shape = if (liquidGlassButtons) ButtonDefaults.shape(pillShape) else ButtonDefaults.shape(),
        colors = if (liquidGlassButtons) {
            ButtonDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                contentColor = Color.White,
                focusedContentColor = Color.White
            )
        } else {
            ButtonDefaults.colors(
                containerColor = if (selected) NuvioTheme.colors.Secondary else NuvioTheme.colors.BackgroundCard,
                contentColor = if (selected) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextPrimary
            )
        }
    ) {
        Text(label)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CloudLibrarySelectorsRow(
    providerOptions: List<FilterOption>,
    typeOptions: List<FilterOption>,
    selectedProviderId: String?,
    selectedType: CloudLibraryItemType?,
    isRefreshing: Boolean,
    searchOpen: Boolean,
    upFocusRequester: FocusRequester,
    expandedPicker: String?,
    onExpandedChange: (String, Boolean) -> Unit,
    onSelectProvider: (String?) -> Unit,
    onSelectType: (CloudLibraryItemType?) -> Unit,
    onToggleSearch: () -> Unit,
    onRefresh: () -> Unit
) {
    val allLabel = stringResource(R.string.cloud_library_provider_all)
    val typeAllLabel = stringResource(R.string.cloud_library_type_all)
    val selectedProviderLabel = providerOptions.firstOrNull { it.key == selectedProviderId }?.label ?: allLabel
    val selectedTypeLabel = selectedType?.localizedLabel() ?: typeAllLabel
    val liquidGlassButtons = LocalLiquidGlassButtonsEnabled.current
    val hazeState = LocalLiquidGlassHazeState.current
    val showBorder = LocalAppleTvBorderEnabled.current
    val pillShape = RoundedCornerShape(999.dp)
    var searchFocused by remember { mutableStateOf(false) }
    var refreshFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        LibraryDropdownPicker(
            modifier = Modifier.weight(1f),
            upFocusRequester = upFocusRequester,
            title = stringResource(R.string.cloud_library_select_provider),
            value = selectedProviderLabel,
            selectedValue = selectedProviderId ?: "__all__",
            expanded = expandedPicker == "cloud_provider",
            options = listOf(LibraryOption(allLabel, "__all__")) + providerOptions.map {
                LibraryOption("${it.label} (${it.count})", it.key)
            },
            onExpandedChange = { onExpandedChange("cloud_provider", it) },
            onSelect = { option ->
                onSelectProvider(if (option.value == "__all__") null else option.value)
            }
        )

        LibraryDropdownPicker(
            modifier = Modifier.weight(1f),
            upFocusRequester = upFocusRequester,
            title = stringResource(R.string.cloud_library_select_type),
            value = selectedTypeLabel,
            selectedValue = selectedType?.name ?: "__all__",
            expanded = expandedPicker == "cloud_type",
            options = listOf(LibraryOption(typeAllLabel, "__all__")) + typeOptions.map {
                LibraryOption("${it.label} (${it.count})", it.key)
            },
            onExpandedChange = { onExpandedChange("cloud_type", it) },
            onSelect = { option ->
                onSelectType(CloudLibraryItemType.entries.firstOrNull { it.name == option.value })
            }
        )

        if (liquidGlassButtons) {
            com.nuvio.tv.ui.components.LiquidGlassIconButton(
                icon = Icons.Default.Search,
                contentDescription = "Cerca",
                isSelected = searchOpen,
                onClick = onToggleSearch,
                modifier = Modifier.focusProperties { up = upFocusRequester }
            )
            com.nuvio.tv.ui.components.LiquidGlassIconButton(
                icon = Icons.Default.Refresh,
                contentDescription = stringResource(R.string.cloud_library_refresh),
                onClick = { if (!isRefreshing) onRefresh() },
                modifier = Modifier.focusProperties { up = upFocusRequester }
            )
        } else {
            IconButton(
                onClick = onToggleSearch,
                modifier = Modifier
                    .size(44.dp)
                    .focusProperties { up = upFocusRequester },
                colors = IconButtonDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundCard,
                    contentColor = NuvioTheme.colors.TextPrimary
                )
            ) {
                Icon(Icons.Default.Search, contentDescription = "Cerca")
            }

            IconButton(
                onClick = onRefresh,
                enabled = !isRefreshing,
                modifier = Modifier
                    .size(44.dp)
                    .focusProperties { up = upFocusRequester },
                colors = IconButtonDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundCard,
                    contentColor = NuvioTheme.colors.TextPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.cloud_library_refresh)
                )
            }
        }
    }
}

@Composable
private fun CloudLibraryItemType.localizedLabel(): String =
    when (this) {
        CloudLibraryItemType.Torrent -> stringResource(R.string.cloud_library_type_torrents)
        CloudLibraryItemType.Usenet -> stringResource(R.string.cloud_library_type_usenet)
        CloudLibraryItemType.WebDownload -> stringResource(R.string.cloud_library_type_web)
        CloudLibraryItemType.File -> stringResource(R.string.cloud_library_type_files)
    }

/**
 * Free-text filter over the already-loaded cloud library. Purely local: it never triggers a
 * provider request, it just narrows [LibraryUiState.visibleCloudItems]. Filtering is applied on
 * every keystroke, so results narrow live as you type.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CloudLibrarySearchRow(
    query: String,
    onQueryChange: (String) -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val fieldFocusRequester = remember { FocusRequester() }
    val editorFocusRequester = remember { FocusRequester() }

    LaunchedEffect(editing) {
        if (editing) {
            editorFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Surface(
            onClick = { editing = true },
            modifier = Modifier
                .weight(1f)
                .focusRequester(fieldFocusRequester),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundCard,
                focusedContainerColor = NuvioTheme.colors.BackgroundCard
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border),
                    shape = RoundedCornerShape(NuvioTheme.radii.md)
                ),
                focusedBorder = Border(
                    border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                    shape = RoundedCornerShape(NuvioTheme.radii.md)
                )
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
        ) {
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NuvioTheme.spacing.lg, vertical = 14.dp)
                    .focusRequester(editorFocusRequester)
                    .focusProperties { canFocus = editing }
                    .onFocusChanged {
                        if (!it.isFocused && editing) {
                            editing = false
                            keyboardController?.hide()
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        val native = event.nativeKeyEvent
                        if (native.action != AndroidKeyEvent.ACTION_DOWN) {
                            return@onPreviewKeyEvent false
                        }
                        val direction = when (native.keyCode) {
                            AndroidKeyEvent.KEYCODE_DPAD_UP -> FocusDirection.Up
                            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> FocusDirection.Down
                            else -> return@onPreviewKeyEvent false
                        }
                        editing = false
                        keyboardController?.hide()
                        focusManager.moveFocus(direction)
                        true
                    },
                readOnly = !editing,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        editing = false
                        keyboardController?.hide()
                        fieldFocusRequester.requestFocus()
                    }
                ),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = NuvioTheme.colors.TextPrimary,
                                            textDirection = TextDirection.Content
                ),
                cursorBrush = SolidColor(
                    if (editing) NuvioTheme.colors.FocusRing else Color.Transparent
                ),
                decorationBox = { innerTextField ->
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.cloud_library_search_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = NuvioTheme.colors.TextTertiary
                        )
                    }
                    innerTextField()
                }
            )
        }

        if (query.isNotEmpty()) {
            Button(
                onClick = {
                    onQueryChange("")
                    editing = false
                },
                colors = ButtonDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundCard,
                    contentColor = NuvioTheme.colors.TextPrimary
                )
            ) {
                Text(stringResource(R.string.cloud_library_search_clear))
            }
        }
    }
}

@Composable
private fun CloudLibraryLoadingState() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        LoadingIndicator()
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.library_syncing_library),
            style = MaterialTheme.typography.bodyMedium,
            color = NuvioTheme.colors.TextSecondary
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CloudLibraryCard(
    item: CloudLibraryItem,
    isResolving: Boolean,
    onClick: () -> Unit
) {
    val fileLine = cloudLibraryFileLine(item)
    val liquidGlassButtons = LocalLiquidGlassButtonsEnabled.current
    val appleTvStyle = LocalAppleTvCardStyleEnabled.current
    val appleTvDepth = LocalAppleTvDepthEnabled.current
    val showBorder = LocalAppleTvBorderEnabled.current
    val hazeState = LocalLiquidGlassHazeState.current
    var isFocused by remember { mutableStateOf(false) }
    val cardRadius = if (appleTvStyle || liquidGlassButtons) 16.dp else 10.dp
    val cardShape = RoundedCornerShape(cardRadius)
    val cardScale by animateFloatAsState(
        targetValue = if (appleTvStyle && isFocused) 1.05f else if (isFocused) 1.02f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "cloudCardScale"
    )
    Card(
        onClick = { if (!isResolving) onClick() },
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer { scaleX = cardScale; scaleY = cardScale }
            .onFocusChanged { isFocused = it.isFocused }
            .then(
                if (appleTvStyle && appleTvDepth && isFocused) {
                    Modifier.shadow(
                        elevation = 22.dp,
                        shape = cardShape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.8f),
                        spotColor = Color.Black.copy(alpha = 0.8f)
                    )
                } else {
                    Modifier
                }
            )
            .then(
                if (liquidGlassButtons) {
                    Modifier.appleLiquidGlassActionButtonSurface(
                        shape = cardShape,
                        hazeState = hazeState,
                        isFocused = isFocused,
                        isSelected = false,
                        showBorder = showBorder,
                        videoActive = false
                    )
                } else {
                    Modifier
                }
            ),
        shape = CardDefaults.shape(cardShape),
        colors = if (liquidGlassButtons) {
            CardDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent
            )
        } else {
            CardDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundCard,
                focusedContainerColor = NuvioTheme.colors.FocusBackground
            )
        },
        border = if (liquidGlassButtons) {
            CardDefaults.border(border = Border.None, focusedBorder = Border.None)
        } else {
            CardDefaults.border(
                border = Border(border = BorderStroke(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border), shape = cardShape),
                focusedBorder = Border(border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = cardShape)
            )
        },
        scale = CardDefaults.scale(focusedScale = 1f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleSmall,
                color = NuvioTheme.colors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            fileLine?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NuvioTheme.colors.TextSecondary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = cloudLibraryMetadata(item),
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextTertiary
                )
                Text(
                    text = if (isResolving) {
                        stringResource(R.string.cloud_library_opening)
                    } else {
                        cloudLibraryPlayableLabel(item)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (item.playableFiles.isEmpty()) NuvioTheme.colors.TextTertiary else NuvioTheme.colors.Primary
                )
            }
        }
    }
}

@Composable
private fun cloudLibraryFileLine(item: CloudLibraryItem): String? =
    when (val count = item.playableFiles.size) {
        0 -> stringResource(R.string.cloud_library_no_playable_files)
        1 -> item.playableFiles.first().name.takeIf { it != item.name }
        else -> stringResource(R.string.cloud_library_playable_file_count, count)
    }

@Composable
private fun cloudLibraryPlayableLabel(item: CloudLibraryItem): String =
    when (val count = item.playableFiles.size) {
        0 -> stringResource(R.string.cloud_library_no_playable_files)
        1 -> stringResource(R.string.cloud_library_one_playable_file)
        else -> stringResource(R.string.cloud_library_playable_file_count, count)
    }

@Composable
private fun cloudLibraryMetadata(item: CloudLibraryItem): String {
    val parts = listOfNotNull(
        item.providerName.takeIf { it.isNotBlank() },
        item.type.localizedLabel(),
        item.status?.takeIf { it.isNotBlank() } ?: stringResource(R.string.cloud_library_status_ready),
        formatCloudSize(item.sizeBytes)
    )
    return parts.joinToString(" • ")
}

private fun formatCloudSize(sizeBytes: Long?): String? {
    val bytes = sizeBytes ?: return null
    if (bytes <= 0L) return null
    val gb = bytes / 1_000_000_000.0
    return if (gb >= 1.0) {
        String.format(java.util.Locale.US, "%.1f GB", gb)
    } else {
        val mb = bytes / 1_000_000.0
        String.format(java.util.Locale.US, "%.0f MB", mb)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CloudFilePickerDialog(
    item: CloudLibraryItem,
    resolvingFileKey: String?,
    onPlay: (CloudLibraryFile) -> Unit,
    onDismiss: () -> Unit
) {
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.cloud_library_file_picker_title),
        subtitle = item.name,
        width = 860.dp,
        suppressFirstKeyUp = false
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            items(item.playableFiles, key = { it.stableKey }) { file ->
                val resolving = resolvingFileKey == "${item.stableKey}:${file.stableKey}"
                Card(
                    onClick = { if (!resolving) onPlay(file) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.colors(
                        containerColor = NuvioTheme.colors.BackgroundCard,
                        focusedContainerColor = NuvioTheme.colors.FocusBackground
                    ),
                    shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
                    scale = CardDefaults.scale(focusedScale = 1f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                    ) {
                        Text(
                            text = file.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = NuvioTheme.colors.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        formatCloudSize(file.sizeBytes)?.let { size ->
                            Text(
                                text = size,
                                style = MaterialTheme.typography.bodySmall,
                                color = NuvioTheme.colors.TextSecondary
                            )
                        }
                        Text(
                            text = stringResource(R.string.cloud_library_play_file),
                            style = MaterialTheme.typography.labelMedium,
                            color = NuvioTheme.colors.Primary
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LibrarySelectorsRow(
    sourceMode: LibrarySourceMode,
    listTabs: List<LibraryListTab>,
    typeTabs: List<LibraryTypeTab>,
    sortOptions: List<LibrarySortOption>,
    genres: List<FilterOption>,
    years: List<FilterOption>,
    selectedListKey: String?,
    selectedTypeTab: LibraryTypeTab?,
    selectedSortOption: LibrarySortOption,
    selectedGenre: String?,
    selectedYear: String?,
    selectedWatchedFilter: LibraryWatchedFilter,
    primaryFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    expandedPicker: String?,
    onExpandedChange: (String, Boolean) -> Unit,
    onSelectList: (String) -> Unit,
    onSelectType: (LibraryTypeTab) -> Unit,
    onSelectSort: (LibrarySortOption) -> Unit,
    onSelectGenre: (String?) -> Unit,
    onSelectYear: (String?) -> Unit,
    onSelectWatchedFilter: (LibraryWatchedFilter) -> Unit
) {
    val selectedListLabel = listTabs.firstOrNull { it.key == selectedListKey }?.localizedTitle()
        ?: stringResource(R.string.action_select)
    val selectedTypeLabel = selectedTypeTab?.let {
        if (it.key == LibraryTypeTab.ALL_KEY) stringResource(R.string.library_type_all) else localizedTypeLabel(it.key)
    } ?: stringResource(R.string.library_type_all)
    val selectedSortLabel = stringResource(selectedSortOption.labelResId)
    val allLabel = stringResource(R.string.library_type_all)
    val selectedGenreLabel = selectedGenre?.let { localizedGenreLabel(it) } ?: allLabel
    val selectedYearLabel = selectedYear ?: allLabel

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            if (sourceMode != LibrarySourceMode.LOCAL) {
                LibraryDropdownPicker(
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(primaryFocusRequester),
                    upFocusRequester = upFocusRequester,
                    title = stringResource(R.string.library_filter_list),
                    value = selectedListLabel,
                    selectedValue = selectedListKey,
                    expanded = expandedPicker == "list",
                    options = listTabs.map { LibraryOption(it.localizedTitle(), it.key) },
                    onExpandedChange = { onExpandedChange("list", it) },
                    onSelect = { onSelectList(it.value) }
                )
            }

            LibraryDropdownPicker(
                modifier = if (sourceMode != LibrarySourceMode.LOCAL) {
                    Modifier.weight(1f)
                } else {
                    Modifier
                        .weight(1f)
                        .focusRequester(primaryFocusRequester)
                },
                upFocusRequester = upFocusRequester,
                title = stringResource(R.string.library_filter_type),
                value = selectedTypeLabel,
                selectedValue = selectedTypeTab?.key,
                expanded = expandedPicker == "type",
                options = typeTabs.map {
                    val label = if (it.key == LibraryTypeTab.ALL_KEY) it.label else {
                        val countPart = it.label.substringAfterLast("(", "").removeSuffix(")")
                        val localizedName = localizedTypeLabel(it.key)
                        if (countPart.isNotBlank()) "$localizedName ($countPart)" else localizedName
                    }
                    LibraryOption(label, it.key)
                },
                onExpandedChange = { onExpandedChange("type", it) },
                onSelect = { option ->
                    typeTabs.firstOrNull { it.key == option.value }?.let(onSelectType)
                }
            )

            if (sortOptions.isNotEmpty()) {
                LibraryDropdownPicker(
                    modifier = Modifier.weight(1f),
                    upFocusRequester = upFocusRequester,
                    title = stringResource(R.string.library_filter_sort),
                    value = selectedSortLabel,
                    selectedValue = selectedSortOption.key,
                    expanded = expandedPicker == "sort",
                    options = sortOptions.map { LibraryOption(stringResource(it.labelResId), it.key) },
                    onExpandedChange = { onExpandedChange("sort", it) },
                    onSelect = { option ->
                        sortOptions.firstOrNull { it.key == option.value }?.let(onSelectSort)
                    }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            if (genres.isNotEmpty()) {
                val genreAllOption = LibraryOption(allLabel, "__all__")
                LibraryDropdownPicker(
                    modifier = Modifier.weight(1f),
                    title = stringResource(R.string.library_filter_genre),
                    value = selectedGenreLabel,
                    selectedValue = selectedGenre ?: "__all__",
                    expanded = expandedPicker == "genre",
                    options = listOf(genreAllOption) + genres.map {
                        LibraryOption("${localizedGenreLabel(it.label)} (${it.count})", it.key)
                    },
                    onExpandedChange = { onExpandedChange("genre", it) },
                    onSelect = { option ->
                        onSelectGenre(if (option.value == "__all__") null else option.value)
                    }
                )
            }

            if (years.isNotEmpty()) {
                val yearAllOption = LibraryOption(allLabel, "__all__")
                LibraryDropdownPicker(
                    modifier = Modifier.weight(1f),
                    title = stringResource(R.string.library_filter_year),
                    value = selectedYearLabel,
                    selectedValue = selectedYear ?: "__all__",
                    expanded = expandedPicker == "year",
                    options = listOf(yearAllOption) + years.map {
                        LibraryOption("${it.label} (${it.count})", it.key)
                    },
                    onExpandedChange = { onExpandedChange("year", it) },
                    onSelect = { option ->
                        onSelectYear(if (option.value == "__all__") null else option.value)
                    }
                )
            }

            val watchedFilterLabel = stringResource(selectedWatchedFilter.labelResId)
            LibraryDropdownPicker(
                modifier = Modifier.weight(1f),
                title = stringResource(R.string.library_filter_watched),
                value = watchedFilterLabel,
                selectedValue = selectedWatchedFilter.key,
                expanded = expandedPicker == "watched",
                options = LibraryWatchedFilter.entries.map {
                    LibraryOption(stringResource(it.labelResId), it.key)
                },
                onExpandedChange = { onExpandedChange("watched", it) },
                onSelect = { option ->
                    LibraryWatchedFilter.entries.firstOrNull { it.key == option.value }
                        ?.let(onSelectWatchedFilter)
                }
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun LibraryDropdownPicker(
    modifier: Modifier = Modifier,
    upFocusRequester: FocusRequester? = null,
    title: String,
    value: String,
    selectedValue: String?,
    expanded: Boolean,
    options: List<LibraryOption>,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (LibraryOption) -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    var anchorSize by remember { mutableStateOf(IntSize.Zero) }
    // Seed focused option with the current selection so reopen highlights the right row
    // even before focus lands (fixes #2848 / incomplete #2507 race on TV).
    var focusedOptionValue by remember(expanded) {
        mutableStateOf(if (expanded) selectedValue else null)
    }
    val selectedItemFocusRequester = remember { FocusRequester() }
    val selectedBringIntoViewRequester = remember { BringIntoViewRequester() }

    // Popup content attaches focus targets a few frames after expand. A fixed 50ms
    // delay was flaky on TV and left focus on the first item for non-top selections.
    LaunchedEffect(expanded, selectedValue) {
        if (!expanded || selectedValue == null) return@LaunchedEffect
        var focused = selectedItemFocusRequester.requestFocusAfterFrames(frames = 3)
        var attempt = 0
        while (!focused && attempt < 6) {
            delay(32)
            focused = runCatching { selectedItemFocusRequester.requestFocus() }.getOrDefault(false)
            attempt++
        }
        if (!focused) return@LaunchedEffect
        runCatching { selectedBringIntoViewRequester.bringIntoView() }
        // Material DropdownMenu may still move initial focus to the first item after
        // the popup settles; re-assert once so long lists keep the real selection.
        delay(48)
        if (runCatching { selectedItemFocusRequester.requestFocus() }.getOrDefault(false)) {
            runCatching { selectedBringIntoViewRequester.bringIntoView() }
        }
    }

    val liquidGlassDropdowns = LocalLiquidGlassDropdownsEnabled.current || LocalLiquidGlassButtonsEnabled.current
    if (liquidGlassDropdowns) {
        val triggerFocus = remember { FocusRequester() }
        var wasExpanded by remember { mutableStateOf(false) }
        LaunchedEffect(expanded) {
            if (expanded) {
                wasExpanded = true
            } else if (wasExpanded) {
                wasExpanded = false
                runCatching { triggerFocus.requestFocus() }
            }
        }
        com.nuvio.tv.ui.components.LiquidGlassDropdownTrigger(
            title = title,
            value = value,
            onClick = { onExpandedChange(!expanded) },
            modifier = modifier
                .focusRequester(triggerFocus)
                .then(
                    if (upFocusRequester != null) {
                        Modifier.focusProperties { up = upFocusRequester }
                    } else {
                        Modifier
                    }
                )
        )
        if (expanded) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { onExpandedChange(false) },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                com.nuvio.tv.ui.components.LiquidGlassDropdownOverlay(
                    options = options.map { com.nuvio.tv.ui.components.LiquidGlassOption(it.label, it.value) },
                    selectedValue = selectedValue ?: options.firstOrNull()?.value.orEmpty(),
                    onSelect = { selected ->
                        options.firstOrNull { it.value == selected }?.let(onSelect)
                        onExpandedChange(false)
                    },
                    onDismiss = { onExpandedChange(false) }
                )
            }
        }
        return
    }
    val hazeState = LocalLiquidGlassHazeState.current
    val showBorder = LocalAppleTvBorderEnabled.current
    val pickerShape = RoundedCornerShape(if (liquidGlassDropdowns) 16.dp else 14.dp)
    Box(modifier = modifier) {
        Card(
            onClick = { onExpandedChange(!expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (upFocusRequester != null) {
                        Modifier.focusProperties { up = upFocusRequester }
                    } else {
                        Modifier
                    }
                )
                .onSizeChanged { anchorSize = it }
                .onFocusChanged { isFocused = it.isFocused }
                .then(
                    if (liquidGlassDropdowns) {
                        Modifier.appleLiquidGlassActionButtonSurface(
                            shape = pickerShape,
                            hazeState = hazeState,
                            isFocused = isFocused,
                            isSelected = expanded,
                            showBorder = showBorder,
                            videoActive = false
                        )
                    } else {
                        Modifier
                    }
                ),
            shape = CardDefaults.shape(shape = pickerShape),
            colors = if (liquidGlassDropdowns) {
                CardDefaults.colors(
                    containerColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent
                )
            } else {
                CardDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundCard,
                    focusedContainerColor = NuvioTheme.colors.FocusBackground
                )
            },
            border = if (liquidGlassDropdowns) {
                CardDefaults.border(
                    border = Border.None,
                    focusedBorder = Border.None
                )
            } else {
                CardDefaults.border(
                    border = androidx.tv.material3.Border(
                        border = BorderStroke(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border),
                        shape = pickerShape
                    ),
                    focusedBorder = androidx.tv.material3.Border(
                        border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                        shape = pickerShape
                    )
                )
            },
            scale = CardDefaults.scale(
                focusedScale = 1.0f,
                pressedScale = 1.0f
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (liquidGlassDropdowns) Color.White.copy(alpha = 0.70f) else NuvioTheme.colors.TextTertiary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (liquidGlassDropdowns) Color.White else NuvioTheme.colors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) stringResource(R.string.cd_collapse, title) else stringResource(R.string.cd_expand, title),
                        tint = when {
                            liquidGlassDropdowns -> Color.White
                            isFocused -> NuvioTheme.colors.FocusRing
                            else -> NuvioTheme.colors.TextSecondary
                        }
                    )
                }
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                focusedOptionValue = null
                onExpandedChange(false)
            },
            modifier = Modifier
                .width(with(LocalDensity.current) { anchorSize.width.toDp() })
                .heightIn(max = 320.dp)
                .then(
                    if (liquidGlassDropdowns) {
                        Modifier.appleLiquidGlassSurface(
                            shape = pickerShape,
                            hazeState = hazeState,
                            blurEnabled = hazeState != null,
                            tintAlpha = 0.72f,
                            isHighlighted = true
                        )
                    } else {
                        Modifier
                    }
                ),
            shape = pickerShape,
            containerColor = if (liquidGlassDropdowns) Color(0xFF181B24).copy(alpha = 0.88f) else NuvioTheme.colors.BackgroundCard,
            tonalElevation = NuvioTheme.spacing.none,
            shadowElevation = NuvioTheme.spacing.sm,
            border = BorderStroke(
                NuvioTheme.spacing.hairline,
                if (liquidGlassDropdowns) Color.White.copy(alpha = 0.24f) else NuvioTheme.colors.Border
            )
        ) {
            options.forEach { option ->
                val isSelected = option.value == selectedValue
                val isOptionFocused = option.value == focusedOptionValue
                val itemTextColor = when {
                    liquidGlassDropdowns -> Color.White
                    isOptionFocused -> NuvioTheme.colors.OnSecondary
                    else -> NuvioTheme.colors.TextPrimary
                }
                val itemBackgroundColor = when {
                    liquidGlassDropdowns && isOptionFocused -> Color.White.copy(alpha = 0.24f)
                    liquidGlassDropdowns && isSelected -> Color.White.copy(alpha = 0.12f)
                    isOptionFocused -> NuvioTheme.colors.Secondary
                    isSelected -> NuvioTheme.colors.FocusBackground
                    else -> Color.Transparent
                }

                DropdownMenuItem(
                    modifier = Modifier
                        .then(
                            if (isSelected) {
                                Modifier
                                    .focusRequester(selectedItemFocusRequester)
                                    .bringIntoViewRequester(selectedBringIntoViewRequester)
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 6.dp, vertical = NuvioTheme.spacing.xxs)
                        .background(
                            color = itemBackgroundColor,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .semantics {
                            // The current option is only distinguished by a background tint,
                            // so expose the selection state explicitly.
                            role = Role.RadioButton
                            this.selected = isSelected
                        }
                        .onFocusChanged { state ->
                            val hasFocus = state.isFocused || state.hasFocus
                            focusedOptionValue = when {
                                hasFocus -> option.value
                                focusedOptionValue == option.value -> null
                                else -> focusedOptionValue
                            }
                        },
                    text = {
                        Text(
                            text = option.label,
                            color = itemTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    onClick = { onSelect(option) },
                    colors = MenuDefaults.itemColors(
                        textColor = itemTextColor,
                        disabledTextColor = NuvioTheme.colors.TextDisabled
                    )
                )
            }
        }
    }
}

private data class LibraryOption(
    val label: String,
    val value: String
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LibraryActionsRow(
    pending: Boolean,
    isSyncing: Boolean,
    showManageLists: Boolean,
    onManageLists: () -> Unit,
    onRefresh: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        if (showManageLists) {
            Button(
                onClick = onManageLists,
                enabled = !pending && !isSyncing,
                colors = ButtonDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundCard,
                    contentColor = NuvioTheme.colors.TextPrimary
                )
            ) {
                Text(stringResource(R.string.library_manage_lists))
            }
        }
        Button(
            onClick = onRefresh,
            enabled = !pending && !isSyncing,
            colors = ButtonDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundCard,
                contentColor = NuvioTheme.colors.TextPrimary
            )
        ) {
            Text(if (isSyncing) stringResource(R.string.library_syncing_btn) else stringResource(R.string.library_sync_btn))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ConfirmDeleteDialog(
    pending: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    NuvioDialog(
        onDismiss = onCancel,
        title = stringResource(R.string.library_delete_title),
        subtitle = stringResource(R.string.library_delete_subtitle),
        width = 420.dp
    ) {
        Button(
            onClick = onConfirm,
            enabled = !pending,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.colors(
                containerColor = Color(0xFF4A2323),
                contentColor = NuvioTheme.colors.TextPrimary
            )
        ) {
            Text(stringResource(R.string.library_list_delete))
        }
    }
}

@Composable
private fun LibrarySavedHomeStyleContent(
    uiState: LibraryUiState,
    customCollections: List<com.nuvio.tv.data.local.CustomLibraryCollection>,
    focusedSavedItem: LibraryEntry?,
    posterCardStyle: com.nuvio.tv.ui.components.PosterCardStyle,
    watchedMovieIds: Set<String>,
    watchedSeriesIds: Set<String>,
    sidebarInset: Dp,
    posterFocusRequesters: Map<String, FocusRequester>,
    onItemFocused: (LibraryEntry) -> Unit,
    onRowItemFocused: (Int, androidx.compose.foundation.lazy.LazyListState, FocusRequester) -> Unit = { _, _, _ -> },
    onItemClick: (LibraryEntry) -> Unit,
    onItemLongPress: (LibraryEntry) -> Unit,
    onManageLists: () -> Unit,
    onRefresh: () -> Unit
) {
    val heroArt = focusedSavedItem?.background ?: focusedSavedItem?.poster
    val heroTitle = focusedSavedItem?.name.orEmpty()
    val heroLogo = focusedSavedItem?.logo
    val heroMeta = listOfNotNull(
        focusedSavedItem?.releaseInfo?.takeIf { it.isNotBlank() },
        focusedSavedItem?.genres?.take(2)?.joinToString(" • ")?.takeIf { it.isNotBlank() }
    ).joinToString("  •  ")
    val heroDesc = focusedSavedItem?.description.orEmpty()

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-bleed Hero backdrop behind top bar & carousels
        if (!heroArt.isNullOrBlank()) {
            coil3.compose.AsyncImage(
                model = heroArt,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0.0f to NuvioTheme.colors.Background.copy(alpha = 0.25f),
                            0.42f to NuvioTheme.colors.Background.copy(alpha = 0.72f),
                            0.68f to NuvioTheme.colors.Background.copy(alpha = 0.96f),
                            1.0f to NuvioTheme.colors.Background
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                            0.0f to NuvioTheme.colors.Background.copy(alpha = 0.92f),
                            0.45f to NuvioTheme.colors.Background.copy(alpha = 0.45f),
                            1.0f to Color.Transparent
                        )
                    )
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Hero metadata shifted down below the floating Salvati/Downloads/Cloud + Filtra/Ordina/Download top bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = NuvioTheme.spacing.xxxl + sidebarInset,
                        end = NuvioTheme.spacing.xxxl,
                        top = 92.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!heroLogo.isNullOrBlank()) {
                    coil3.compose.AsyncImage(
                        model = heroLogo,
                        contentDescription = heroTitle,
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier
                            .heightIn(max = 64.dp)
                            .widthIn(max = 320.dp)
                    )
                } else if (heroTitle.isNotBlank()) {
                    Text(
                        text = heroTitle,
                        style = MaterialTheme.typography.headlineLarge,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (heroMeta.isNotBlank()) {
                    Text(
                        text = heroMeta,
                        style = MaterialTheme.typography.labelLarge,
                        color = NuvioTheme.colors.TextSecondary,
                        maxLines = 1
                    )
                }
                if (heroDesc.isNotBlank()) {
                    Text(
                        text = heroDesc,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextPrimary.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 560.dp)
                    )
                }
            }

            if (uiState.listManagement != null && uiState.isTrackingAuthenticated) {
                Box(
                    modifier = Modifier.padding(
                        start = NuvioTheme.spacing.xxxl + sidebarInset,
                        top = 12.dp
                    )
                ) {
                    LibraryActionsRow(
                        pending = uiState.pendingOperation,
                        isSyncing = uiState.isSyncing,
                        showManageLists = uiState.listManagement != null,
                        onManageLists = onManageLists,
                        onRefresh = onRefresh
                    )
                }
            }

            if (uiState.visibleItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = NuvioTheme.spacing.xxxl + sidebarInset),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyScreenState(
                        title = stringResource(R.string.library_empty_title),
                        subtitle = stringResource(R.string.library_empty_local_hint),
                        icon = Icons.Default.BookmarkBorder,
                        height = Dp.Unspecified
                    )
                }
            } else {
                val rows: List<Pair<String, List<LibraryEntry>>> = buildList {
                    add("Generale" to uiState.visibleItems)
                    customCollections.forEach { col ->
                        val colItems = uiState.visibleItems.filter {
                            LibraryCollectionsStore.itemKey(it.type, it.id) in col.itemKeys
                        }
                        if (colItems.isNotEmpty()) {
                            add(col.name to colItems)
                        }
                    }
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 16.dp),
                    contentPadding = PaddingValues(bottom = NuvioTheme.spacing.xxl),
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl)
                ) {
                    items(rows.size, key = { idx -> "lib_row_${idx}_${rows[idx].first}" }) { idx ->
                        val (rowTitle, rowItems) = rows[idx]
                        val rowListState = androidx.compose.foundation.lazy.rememberLazyListState()
                        val firstRowItemRequester = remember(rowTitle) { FocusRequester() }
                        Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                            Text(
                                text = rowTitle,
                                style = MaterialTheme.typography.headlineMedium,
                                color = NuvioTheme.colors.TextPrimary,
                                modifier = Modifier.padding(start = NuvioTheme.spacing.xxxl + sidebarInset)
                            )
                            LazyRow(
                                state = rowListState,
                                contentPadding = PaddingValues(
                                    start = NuvioTheme.spacing.xxxl + sidebarInset,
                                    end = NuvioTheme.spacing.xxxl
                                ),
                                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                            ) {
                                items(
                                    count = rowItems.size,
                                    key = { itemIdx ->
                                        val entry = rowItems[itemIdx]
                                        "${rowTitle}_${entry.type}_${entry.id}"
                                    }
                                ) { itemIdx ->
                                    val entry = rowItems[itemIdx]
                                    val isSeries = entry.type.equals("series", ignoreCase = true) ||
                                        entry.type.equals("tv", ignoreCase = true)
                                    val preview = remember(entry) {
                                        entry.toMetaPreview().copy(posterShape = PosterShape.POSTER)
                                    }
                                    val itemReq = when {
                                        itemIdx == 0 -> firstRowItemRequester
                                        idx == 0 -> posterFocusRequesters["${entry.type}:${entry.id}"]
                                        else -> null
                                    }
                                    GridContentCard(
                                        item = preview,
                                        posterCardStyle = posterCardStyle,
                                        isWatched = if (isSeries) entry.id in watchedSeriesIds else entry.id in watchedMovieIds,
                                        focusRequester = itemReq,
                                        showLabel = true,
                                        onFocused = {
                                            onItemFocused(entry)
                                            onRowItemFocused(itemIdx, rowListState, firstRowItemRequester)
                                        },
                                        onClick = { onItemClick(entry) },
                                        onLongPress = { onItemLongPress(entry) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
