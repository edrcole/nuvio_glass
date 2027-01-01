@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    kotlinx.coroutines.FlowPreview::class
)

package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import com.nuvio.tv.core.player.LocalBackgroundTrailerController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.metrics.performance.PerformanceMetricsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import coil3.request.CachePolicy
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import kotlin.math.abs
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nuvio.tv.R
import com.nuvio.tv.launcher.asHero
import com.nuvio.tv.launcher.isLauncherRowKey
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle
import com.nuvio.tv.domain.model.FocusedPosterTrailerPlaybackTarget
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.homeRowSavedUntouched
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.ContinueWatchingOptionsDialog
import com.nuvio.tv.LocalSidebarExpanded
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.ui.util.LocalRecompositionHighlighterEnabled
import com.nuvio.tv.ui.util.StableList
import com.nuvio.tv.ui.util.StableRef
import com.nuvio.tv.ui.util.asStable
import com.nuvio.tv.ui.util.formatHeroRuntime
import com.nuvio.tv.ui.util.recompositionHighlighter
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// Height of the wide card as a fraction of its width, matching the 2.5:1 shape of the mobile card.
private const val WIDE_CARD_HEIGHT_RATIO = 0.4f

private class ItemIdentitySnapshot(
    var byRow: Map<String, StableList<String>> = emptyMap()
)

internal fun findRelocatedItemIndex(
    previousIdentities: List<String>?,
    currentIdentities: List<String>,
    storedIndex: Int?
): Int? {
    if (storedIndex == null) return null
    val previousIdentity = previousIdentities?.getOrNull(storedIndex) ?: return null
    return currentIdentities.indexOf(previousIdentity).takeIf { it >= 0 }
}

@Composable
fun ModernHomeContent(
    uiState: HomeUiState,
    modernPresentation: ModernHomePresentationState = ModernHomePresentationState(),
    focusState: HomeScreenFocusState,
    // Taken as State: enrichment changes on most focus moves, and taking the values as
    // parameters recomposed all of the home content each time instead of only the hero state.
    enrichingItemId: State<String?>,
    enrichedPreviews: State<Map<String, MetaPreview>>,
    failedEnrichmentIds: State<Set<String>>,
    trailerPreviewUrls: Map<String, String> = emptyMap(),
    trailerPreviewAudioUrls: Map<String, String> = emptyMap(),
    onNavigateToDetail: (String, String, String) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onContinueWatchingStartFromBeginning: (ContinueWatchingItem) -> Unit = {},
    onContinueWatchingPlayManually: (ContinueWatchingItem) -> Unit = {},
    showContinueWatchingManualPlayOption: Boolean = false,
    onRequestTrailerPreview: (String, String, String?, String) -> Unit,
    onLoadMoreCatalog: (String, String, String) -> Unit,
    /** Set when long rows should end with See all; null keeps them loading on. */
    onSeeAllCatalog: ((String, String, String) -> Unit)? = null,
    onRemoveContinueWatching: (String, Int?, Int?, Boolean) -> Unit,
    onMarkContinueWatchingWatched: (ContinueWatchingItem) -> Unit = {},
    isCatalogItemWatched: (MetaPreview) -> Boolean = { false },
    onCatalogItemLongPress: (MetaPreview, String) -> Unit = { _, _ -> },
    onNavigateToFolderDetail: (String, String) -> Unit = { _, _ -> },
    onItemFocus: (MetaPreview) -> Unit = {},
    onPreloadAdjacentItem: (MetaPreview) -> Unit = {},
    onSaveFocusState: (Int, Int, String?, Map<String, String>, Map<String, Int>, Map<String, String>, Int, Int) -> Unit,
    onFocusedRowKeyChanged: (String?) -> Unit = {},
    scrollToTopTrigger: Int = 0,
    onRequestLazyCatalogLoad: (String) -> Unit = {},
    onRowItemFocusedCallback: (String, Int, Boolean) -> Unit = { _, _, _ -> },
    blockLeftOnFirstExpandedItem: Boolean = false,
    onPrefetchCatalogs: suspend (List<String>) -> Unit = {}
) {
    val onRowItemFocusedPassedDown = rememberUpdatedState(onRowItemFocusedCallback)
    val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current
    val sidebarExpanded = LocalSidebarExpanded.current
    // The launcher's look: its banner, bar and rows. Null keeps Home as it was.
    val launcher = com.nuvio.tv.launcher.rememberLauncherHome(modernPresentation)
    // Its bar and banner count as the menu here: no card may grow or start a trailer meanwhile.
    val isSidebarExpanded = remember(sidebarExpanded, launcher) {
        derivedStateOf { sidebarExpanded || launcher?.state?.let { it.awayFromRows || it.wantsBanner || it.movingRow != null } == true }
    }
    val menuOpen = rememberUpdatedState(sidebarExpanded)
    val lifecycleOwner = LocalLifecycleOwner.current
    val useLandscapePosters = uiState.modernLandscapePostersEnabled
    val alwaysShowLandscapeClearlogo = uiState.alwaysShowLandscapeClearlogo
    val fullScreenBackdrop = uiState.modernHeroFullScreenBackdropEnabled
    val trailerPlaybackTarget = uiState.focusedPosterBackdropTrailerPlaybackTarget
    val effectiveAutoplayEnabled =
        uiState.focusedPosterBackdropTrailerEnabled &&
            (useLandscapePosters || uiState.focusedPosterBackdropExpandEnabled)
    val landscapeExpandedCardMode =
        useLandscapePosters &&
            effectiveAutoplayEnabled &&
            trailerPlaybackTarget == FocusedPosterTrailerPlaybackTarget.EXPANDED_CARD
    val effectiveExpandEnabled =
        (uiState.focusedPosterBackdropExpandEnabled && !useLandscapePosters) ||
            landscapeExpandedCardMode
    val shouldActivateFocusedPosterFlow =
        effectiveExpandEnabled ||
            (effectiveAutoplayEnabled &&
                trailerPlaybackTarget != FocusedPosterTrailerPlaybackTarget.EXPANDED_CARD)
    // The rows of the profile that was open before, for the moment until these are arranged.
    if (launcher != null && launcher.presentation.kidsRules != modernPresentation.kidsRules) return
    val presentation = launcher?.presentation ?: modernPresentation
    val carouselRows = presentation.rows

    val hasCollections = remember(uiState.homeRows) {
        uiState.homeRows.any { it is HomeRow.CollectionRow }
    }
    val hasCatalogs = uiState.catalogRows.isNotEmpty()
    if (hasCollections && !hasCatalogs && uiState.installedAddonsCount > 0 && uiState.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LoadingIndicator()
        }
        return
    }

    if (carouselRows.list.isEmpty()) {
        if (uiState.heroSectionEnabled && uiState.heroItems.isNotEmpty()) {
            Box(modifier = Modifier.fillMaxSize()) {
                com.nuvio.tv.ui.components.HeroCarousel(
                    items = uiState.heroItems.asStable(),
                    showImdbRatings = uiState.homeImdbRatingsVisibility.showRatings,
                    descriptionAutoScrollEnabled = uiState.heroDescriptionAutoScrollEnabled,
                    onItemClick = { item ->
                        onNavigateToDetail(item.id, item.apiType, "")
                    },
                    onItemFocus = { item -> onItemFocus(item) }
                )
            }
        }
        return
    }

    val carouselLookups = presentation.lookups
    val rowIndexByKey = carouselLookups.rowIndexByKey
    val rowByKey = carouselLookups.rowByKey
    val rowKeyByGlobalRowIndex = carouselLookups.rowKeyByGlobalRowIndex
    val activeRowKeys = carouselLookups.activeRowKeys
    val activeCatalogItemIds = carouselLookups.activeCatalogItemIds

    val verticalRowListState = rememberLazyListState(
        initialFirstVisibleItemIndex = focusState.verticalScrollIndex,
        initialFirstVisibleItemScrollOffset = focusState.verticalScrollOffset
    )
    val isVerticalRowsScrollingState = remember(verticalRowListState) {
        derivedStateOf { verticalRowListState.isScrollInProgress }
    }

    val rowListStates = remember { mutableStateMapOf<String, LazyListState>() }
    val loadMoreRequestedTotals = remember { mutableStateMapOf<String, Int>() }

    val focusedItemByRow = remember { mutableStateMapOf<String, Int>() }
    val itemIdentitySnapshot = remember { ItemIdentitySnapshot() }
    val stableFocusedItemByRow = remember { StableRef<MutableMap<String, Int>>(focusedItemByRow) }
    val stableRowListStates = remember { StableRef<MutableMap<String, LazyListState>>(rowListStates) }
    val stableLoadMoreRequestedTotals = remember { StableRef<MutableMap<String, Int>>(loadMoreRequestedTotals) }
    // Every focus move writes focusedItemByRow, so reading it observably here recomposed this
    // whole composable on each D-pad press. The restore below only cares whether the map is still
    // empty when this runs, and the map is never cleared, so the read does not need observing.
    if (focusState.hasSavedFocus && Snapshot.withoutReadObservation { focusedItemByRow.isEmpty() }) {
        // Every row is saved, so restore every row, not only the one that held focus.
        val rowsByKey = carouselRows.list.associateBy { it.key }
        focusState.focusedItemKeyByRow.forEach { (rowKey, savedItemKey) ->
            if (savedItemKey.isBlank()) return@forEach
            val row = rowsByKey[rowKey] ?: return@forEach
            val untouched = rowKey != focusState.focusedRowKey && homeRowSavedUntouched(
                focusState.catalogRowScrollStates[rowKey] ?: 0, focusState.catalogRowScrollAnchors[rowKey], savedItemKey
            )
            val itemIndex = if (untouched) 0 else row.items.list.indexOfFirst { it.key == savedItemKey }
            if (itemIndex >= 0) focusedItemByRow[rowKey] = itemIndex
        }
    }

    val focusHolder = remember {
        object {
            var activeRowKey: String? = null
            var activeItemIndex: Int = 0
        }
    }
    val activeRowKey = remember { mutableStateOf<String?>(null) }
    val activeItemIndex = remember { mutableIntStateOf(0) }
    var initialAutoSelectedKey by remember { mutableStateOf<String?>(null) }
    val pendingRowFocusKey = remember { mutableStateOf<String?>(null) }
    val pendingRowFocusIndex = remember { mutableStateOf<Int?>(null) }
    val pendingRowFocusNonce = remember { mutableIntStateOf(0) }
    val restoredFromSavedState = remember { mutableStateOf(false) }
    val heroItem = remember {
        val initialHero = carouselRows.list.firstOrNull()?.items?.list?.firstOrNull()?.heroPreview
        mutableStateOf<HeroPreview?>(initialHero)
    }
    val optionsItem = remember { mutableStateOf<ContinueWatchingItem?>(null) }
    val lastFocusedContinueWatchingIndex = remember { mutableIntStateOf(-1) }
    val lastHeroNavigationAtMs = remember { mutableLongStateOf(0L) }
    val heroFocusSettleDelayMs = remember { mutableLongStateOf(MODERN_HERO_FOCUS_DEBOUNCE_MS) }
    val isFastScrolling = remember { mutableStateOf(false) }
    val isRapidHorizontalNav = remember { mutableStateOf(false) }
    val focusedCatalogSelection = remember { mutableStateOf<FocusedCatalogSelection?>(null) }
    var lastRequestedTrailerFocusKey by remember { mutableStateOf<String?>(null) }
    val expandedCatalogFocusKey = remember { mutableStateOf<String?>(null) }
    val focusedHeroMediaNonce = remember { mutableIntStateOf(0) }
    var endedCollectionHeroVideoPlaybackKey by remember { mutableStateOf<String?>(null) }
    var endedHeroTrailerFocusKey by remember { mutableStateOf<String?>(null) }
    val expansionInteractionNonce = remember { mutableIntStateOf(0) }

    // Improved Back navigation: when focused item is not the first in a row,
    // scroll the row to the start and focus the first item instead of opening the sidebar.
    // Disabled when the sidebar owns focus (expanded) so Back can exit the app.
    val backScrollScope = rememberCoroutineScope()
    val contentHasFocus = remember { mutableStateOf(false) }
    val fullscreenHeroTrailerPlaying = remember { mutableStateOf(false) }
    val stopHeroTrailer = remember { mutableStateOf<(() -> Unit)?>(null) }
    val shouldInterceptBack = remember {
        derivedStateOf {
            if (!contentHasFocus.value) return@derivedStateOf false
            if (fullscreenHeroTrailerPlaying.value) return@derivedStateOf true
            val rowKey = activeRowKey.value ?: return@derivedStateOf false
            val itemIndex = focusedItemByRow[rowKey] ?: 0
            itemIndex > 0
        }
    }
    IsolatedReadScope {
        BackHandler(enabled = shouldInterceptBack.value) {
            if (fullscreenHeroTrailerPlaying.value) {
                stopHeroTrailer.value?.invoke()
                return@BackHandler
            }
            val rowKey = activeRowKey.value ?: return@BackHandler
            com.nuvio.tv.launcher.LauncherRowMemory.clear(rowKey)
            val listState = rowListStates[rowKey]
            focusedItemByRow[rowKey] = 0
            pendingRowFocusKey.value = rowKey
            pendingRowFocusIndex.value = 0
            pendingRowFocusNonce.intValue++
            backScrollScope.launch {
                listState?.scrollToItem(0, 0)
            }
        }
    }

    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) {
            com.nuvio.tv.launcher.LauncherRowMemory.clear()
            verticalRowListState.scrollToItem(0, 0)
        }
    }

    val currentView = LocalView.current
    val metricsHolder = PerformanceMetricsState.getHolderForHierarchy(currentView)
    LaunchedEffect(verticalRowListState) {
        snapshotFlow { verticalRowListState.isScrollInProgress }
            .collect { scrolling ->
                metricsHolder.state?.putState("HomeScrolling", scrolling.toString())
            }
    }
    val currentEnrichingItemId by rememberUpdatedState(enrichingItemId)
    LaunchedEffect(Unit) {
        snapshotFlow { currentEnrichingItemId.value != null }
            .collect { enriching ->
                metricsHolder.state?.putState("HeroEnriching", enriching.toString())
            }
    }

    // Both effects restart when the settled selection or scroll state changes. Hosting them in their
    // own scope keeps those changes from recomposing the whole home content on every focus move.
    IsolatedReadScope {
        LaunchedEffect(
            focusedCatalogSelection.value?.focusKey,
            expansionInteractionNonce.intValue,
            shouldActivateFocusedPosterFlow,
            trailerPlaybackTarget,
            uiState.focusedPosterBackdropExpandDelaySeconds,
            verticalRowListState.isScrollInProgress,
            // Re-run when the sidebar takes/returns focus so a pending expand cannot
            // complete while the user is on the Home button (#2815).
            isSidebarExpanded.value
        ) {
            // Always clear first so sidebar open / selection change collapses immediately.
            expandedCatalogFocusKey.value = null
            endedHeroTrailerFocusKey = null
            if (!shouldActivateFocusedPosterFlow) return@LaunchedEffect
            if (isSidebarExpanded.value) return@LaunchedEffect
            if (verticalRowListState.isScrollInProgress) return@LaunchedEffect
            val selection = focusedCatalogSelection.value ?: return@LaunchedEffect
            if (selection.payload !is ModernPayload.Catalog) return@LaunchedEffect
            val expansionDelayMs = (uiState.focusedPosterBackdropExpandDelaySeconds.coerceAtLeast(0) * 1000L).coerceAtLeast(150L)
            delay(expansionDelayMs)
            if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
            if (shouldActivateFocusedPosterFlow &&
                !isSidebarExpanded.value &&
                !verticalRowListState.isScrollInProgress &&
                focusedCatalogSelection.value?.focusKey == selection.focusKey
            ) {
                expandedCatalogFocusKey.value = selection.focusKey
            }
        }

        LaunchedEffect(
            focusedCatalogSelection.value?.focusKey,
            effectiveAutoplayEnabled,
            verticalRowListState.isScrollInProgress
        ) {
            if (!effectiveAutoplayEnabled) {
                lastRequestedTrailerFocusKey = null
                return@LaunchedEffect
            }
            if (verticalRowListState.isScrollInProgress) return@LaunchedEffect
            val selection = focusedCatalogSelection.value ?: run {
                lastRequestedTrailerFocusKey = null
                return@LaunchedEffect
            }
            val payload = selection.payload as? ModernPayload.Catalog ?: run {
                lastRequestedTrailerFocusKey = null
                return@LaunchedEffect
            }
            if (selection.focusKey == lastRequestedTrailerFocusKey) return@LaunchedEffect
            delay(150)
            if (focusedCatalogSelection.value?.focusKey != selection.focusKey) return@LaunchedEffect
            onRequestTrailerPreview(
                payload.itemId,
                payload.trailerTitle,
                payload.trailerReleaseInfo,
                payload.trailerApiType
            )
            lastRequestedTrailerFocusKey = selection.focusKey
        }
    }

    val currentItemIdentitiesByRow = carouselLookups.itemIdentitiesByRow.map
    if (itemIdentitySnapshot.byRow !== currentItemIdentitiesByRow) {
        // Runs when the rows change, not when focus does: reading focusedItemByRow observably here
        // would subscribe this whole composable to every focus move.
        Snapshot.withoutReadObservation {
            currentItemIdentitiesByRow.forEach { (rowKey, currentIdentities) ->
                val storedIndex = focusedItemByRow[rowKey]
                // A row waiting at its first card stays there when new cards land in front (issue #91).
                // Only the row the highlight is in, or is about to be in, follows its card.
                if (storedIndex == 0 && rowKey != activeRowKey.value && rowKey != pendingRowFocusKey.value) return@forEach
                val relocatedIndex = findRelocatedItemIndex(
                    previousIdentities = itemIdentitySnapshot.byRow[rowKey]?.list,
                    currentIdentities = currentIdentities.list,
                    storedIndex = storedIndex
                )
                if (relocatedIndex != null && relocatedIndex != storedIndex) {
                    focusedItemByRow[rowKey] = relocatedIndex
                    // The hero reads its own index, synced by an effect keyed on the row size, so it
                    // would land a frame late and show whatever took the old index meanwhile.
                    if (rowKey == activeRowKey.value) {
                        focusHolder.activeItemIndex = relocatedIndex
                        activeItemIndex.intValue = relocatedIndex
                    }
                    // Focus restored on return can still be waiting for its card, as when playback
                    // returns to Home before Continue Watching moves the watched card to the front.
                    if (pendingRowFocusKey.value == rowKey && pendingRowFocusIndex.value == storedIndex) {
                        pendingRowFocusIndex.value = relocatedIndex
                        pendingRowFocusNonce.intValue++
                    }
                }
            }
        }
        itemIdentitySnapshot.byRow = currentItemIdentitiesByRow
    }

    LaunchedEffect(carouselRows, focusState.hasSavedFocus) {
        rowListStates.keys.retainAll(activeRowKeys)
        loadMoreRequestedTotals.keys.retainAll(activeRowKeys)
        val staleSelection = focusedCatalogSelection.value?.let { selection ->
            when (val payload = selection.payload) {
                is ModernPayload.Catalog -> !payload.itemId.startsWith("__placeholder_") && payload.itemId !in activeCatalogItemIds.set
                is ModernPayload.CollectionFolder -> carouselRows.list.none { row ->
                    row.items.list.any { item ->
                        (item.payload as? ModernPayload.CollectionFolder)?.focusKey == selection.focusKey
                    }
                }
                is ModernPayload.ContinueWatching -> true
            }
        } ?: false
        if (staleSelection) {
            focusedCatalogSelection.value = null
            expandedCatalogFocusKey.value = null
        }
        val currentSelection = focusedCatalogSelection.value
        val currentCatalogPayload = currentSelection?.payload as? ModernPayload.Catalog
        if (currentSelection != null && currentCatalogPayload != null && currentCatalogPayload.itemId.startsWith("__placeholder_")) {
            val activeKey = focusHolder.activeRowKey
            val activeIdx = focusHolder.activeItemIndex
            val activeRow = activeKey?.let { rowByKey.map[it] }
            val realItem = activeRow?.items?.list?.getOrNull(activeIdx)
            val realPayload = realItem?.payload as? ModernPayload.Catalog
            if (realPayload != null && !realPayload.itemId.startsWith("__placeholder_")) {
                focusedCatalogSelection.value = FocusedCatalogSelection(
                    focusKey = realPayload.focusKey,
                    payload = realPayload
                )
                lastRequestedTrailerFocusKey = null
                expandedCatalogFocusKey.value = null
            }
        }

        carouselRows.list.forEach { row ->
            if (row.items.list.isNotEmpty() && row.key !in focusedItemByRow) {
                focusedItemByRow[row.key] = 0
            }
        }

        if (!restoredFromSavedState.value && focusState.hasSavedFocus) {
            val savedRowKey = focusState.focusedRowKey ?: when {
                focusState.focusedRowIndex == -1 && uiState.continueWatchingEnabled && uiState.continueWatchingItems.isNotEmpty() -> "continue_watching"
                focusState.focusedRowIndex >= 0 -> rowKeyByGlobalRowIndex.map[focusState.focusedRowIndex]
                else -> null
            }

            val resolvedRow = savedRowKey?.let { rowByKey.map[it] } ?: carouselRows.list.firstOrNull()
            if (resolvedRow != null) {
                val savedItemKey = focusState.focusedItemKeyByRow[resolvedRow.key]
                val resolvedIndex = if (savedItemKey != null) {
                    resolvedRow.items.list.indexOfFirst { it.key == savedItemKey }.coerceAtLeast(0)
                } else {
                    focusState.focusedItemIndex
                        .coerceAtLeast(0)
                        .coerceAtMost((resolvedRow.items.list.size - 1).coerceAtLeast(0))
                }

                focusHolder.activeRowKey = resolvedRow.key
                focusHolder.activeItemIndex = resolvedIndex
                activeRowKey.value = resolvedRow.key
                activeItemIndex.intValue = resolvedIndex
                focusedItemByRow[resolvedRow.key] = resolvedIndex
                heroItem.value = resolvedRow.items.getOrNull(resolvedIndex)?.heroPreview
                    ?: resolvedRow.items.firstOrNull()?.heroPreview
                pendingRowFocusKey.value = resolvedRow.key
                pendingRowFocusIndex.value = resolvedIndex
                pendingRowFocusNonce.intValue++
                restoredFromSavedState.value = true
                return@LaunchedEffect
            }
        }

        val hadActiveRow = focusHolder.activeRowKey != null
        val existingActive = focusHolder.activeRowKey?.let { rowByKey[it] }
        val firstRow = carouselRows.list.firstOrNull()

        val resolvedActive = when {
            existingActive != null -> existingActive
            hadActiveRow -> null // Wait for data to reappear
            else -> firstRow     // Initial state
        }

        if (resolvedActive != null) {
            val resolvedIndex = focusedItemByRow[resolvedActive.key]
                ?.coerceIn(0, (resolvedActive.items.size - 1).coerceAtLeast(0))
                ?: 0
            focusHolder.activeRowKey = resolvedActive.key
            focusHolder.activeItemIndex = resolvedIndex
            activeRowKey.value = resolvedActive.key
            activeItemIndex.intValue = resolvedIndex
            focusedItemByRow[resolvedActive.key] = resolvedIndex
            heroItem.value = resolvedActive.items.getOrNull(resolvedIndex)?.heroPreview
                ?: resolvedActive.items.firstOrNull()?.heroPreview

            if (!focusState.hasSavedFocus && !hadActiveRow) {
                initialAutoSelectedKey = resolvedActive.key
                pendingRowFocusKey.value = resolvedActive.key
                pendingRowFocusIndex.value = resolvedIndex
                pendingRowFocusNonce.intValue++
            }
        }

        if (!restoredFromSavedState.value && carouselRows.list.isNotEmpty()) {
            restoredFromSavedState.value = true
        }
    }

    LaunchedEffect(focusState.verticalScrollIndex, focusState.verticalScrollOffset) {
        val targetIndex = focusState.verticalScrollIndex
        val targetOffset = focusState.verticalScrollOffset
        if (verticalRowListState.firstVisibleItemIndex == targetIndex &&
            verticalRowListState.firstVisibleItemScrollOffset == targetOffset
        ) {
            return@LaunchedEffect
        }
        if (targetIndex > 0 || targetOffset > 0) {
            verticalRowListState.scrollToItem(targetIndex, targetOffset)
        }
    }

    // These derive from each other inside the derivations instead of through remember keys, so
    // nothing here reads them during composition of this whole function. The focused row and item
    // change on every D-pad press, and reading them here used to recompose all of the home content.
    val activeRowState = remember(carouselRows, rowByKey) {
        derivedStateOf {
            val activeKey = activeRowKey.value
            if (activeKey == null) null
            else rowByKey[activeKey]
        }
    }
    val clampedActiveItemIndexState = remember(activeRowState) {
        derivedStateOf {
            activeRowState.value?.let { row ->
                activeItemIndex.intValue.coerceIn(0, (row.items.size - 1).coerceAtLeast(0))
            } ?: 0
        }
    }
    val activeHeroItemKeyState = remember(activeRowState, clampedActiveItemIndexState) {
        derivedStateOf {
            val row = activeRowState.value ?: return@derivedStateOf null
            row.items.getOrNull(clampedActiveItemIndexState.value)?.key ?: row.items.firstOrNull()?.key
        }
    }

    // Detect rapid horizontal navigation (holding DPAD left/right).
    // Activates after two successive item changes within the SAME row within 300ms.
    val lastRapidNavRowKey = remember { mutableStateOf<String?>(null) }
    // Written from the scope below the same way rememberUpdatedState would be, for the dispose save.
    val latestActiveRowHolder = remember { mutableStateOf<HeroCarouselRow?>(null) }

    IsolatedReadScope {
        val activeRow = activeRowState.value
        val clampedActiveItemIndex = clampedActiveItemIndexState.value
        val activeHeroItemKey = activeHeroItemKeyState.value

        LaunchedEffect(activeRow?.key, activeRow?.items?.size) {
            val row = activeRow ?: return@LaunchedEffect
            val savedIdx = focusedItemByRow[row.key] ?: 0
            val clampedIndex = savedIdx.coerceIn(0, (row.items.size - 1).coerceAtLeast(0))
            if (focusHolder.activeItemIndex != clampedIndex) {
                focusHolder.activeItemIndex = clampedIndex
                activeItemIndex.intValue = clampedIndex
            }
            focusedItemByRow[row.key] = clampedIndex
        }

        LaunchedEffect(activeHeroItemKey) {
            if (activeHeroItemKey == null) return@LaunchedEffect
            val currentRowKey = activeRowKey.value
            val timeSinceLast = System.currentTimeMillis() - lastHeroNavigationAtMs.longValue
            // Only activate rapid nav if we're in the same row as last navigation
            if (timeSinceLast in 1..300 && lastRapidNavRowKey.value == currentRowKey) {
                isRapidHorizontalNav.value = true
            }
            lastRapidNavRowKey.value = currentRowKey
            delay(heroFocusSettleDelayMs.longValue)
            isRapidHorizontalNav.value = false
        }

        val latestHeroRow by rememberUpdatedState(activeRow)
        val latestHeroIndex by rememberUpdatedState(clampedActiveItemIndex)
        LaunchedEffect(activeHeroItemKey, verticalRowListState) {
            if (verticalRowListState.isScrollInProgress) return@LaunchedEffect
            val targetHeroKey = activeHeroItemKey ?: return@LaunchedEffect
            val settleDelayMs = heroFocusSettleDelayMs.longValue
            delay(settleDelayMs)
            if (verticalRowListState.isScrollInProgress) return@LaunchedEffect
            if (System.currentTimeMillis() - lastHeroNavigationAtMs.longValue < settleDelayMs) return@LaunchedEffect
            val row = latestHeroRow ?: return@LaunchedEffect
            val latestKey = row.items.getOrNull(latestHeroIndex)?.key ?: row.items.firstOrNull()?.key
            if (latestKey != targetHeroKey) return@LaunchedEffect
            val latestHero =
                row.items.getOrNull(latestHeroIndex)?.heroPreview ?: row.items.firstOrNull()?.heroPreview
            if (latestHero != null && heroItem.value != latestHero) {
                heroItem.value = latestHero
            }
        }

        latestActiveRowHolder.value = activeRow
    }

    val latestCarouselRows by rememberUpdatedState(carouselRows)
    val latestVerticalRowListState by rememberUpdatedState(verticalRowListState)
    val latestRowIndexByKey = rememberUpdatedState(rowIndexByKey)
    val latestSavedScrollAnchors by rememberUpdatedState(focusState.catalogRowScrollAnchors)
    DisposableEffect(Unit) {
        onDispose {
            val row = latestActiveRowHolder.value
            val focusedRowKey = row?.key
            // Only save focus state if home screen actually had focus (focusedRowKey is not null)
            // This prevents saving invalid state like row -1 when sidebar was open
            if (focusedRowKey == null) {
                // Home screen didn't have focus, don't overwrite the saved state
                return@onDispose
            }
            
            val focusedRowIndex = focusedRowKey?.let { latestRowIndexByKey.value.map[it] } ?: -1
            val focusedItemIndex = activeItemIndex.intValue
            
            val focusedItemKeyByRow = latestCarouselRows
                .associate { rowState ->
                    val focusedIdx = focusedItemByRow[rowState.key] ?: 0
                    val itemKey = rowState.items.list.getOrNull(focusedIdx)?.key ?: ""
                    rowState.key to itemKey
                }

            val catalogRowScrollStates = latestCarouselRows
                .associate { rowState ->
                    val scrollIndex = rowListStates[rowState.key]?.firstVisibleItemIndex
                        ?: (focusedItemByRow[rowState.key] ?: 0)
                    rowState.key to scrollIndex
                }

            // A row not composed since the return has no state: keep the anchor it came back with.
            val liveRowKeys = latestCarouselRows.map { it.key }.toSet()
            val catalogRowScrollAnchors = latestSavedScrollAnchors.filterKeys { it in liveRowKeys } + latestCarouselRows
                .mapNotNull { rowState ->
                    val state = rowListStates[rowState.key] ?: return@mapNotNull null
                    // Waiting at its first card: whichever card that is now.
                    if (state.firstVisibleItemIndex == 0 && (focusedItemByRow[rowState.key] ?: 0) == 0) {
                        return@mapNotNull rowState.items.list.firstOrNull()?.let { rowState.key to it.key }
                    }
                    // The card last measured there: an off-screen row is not re-measured when items land in front.
                    val anchorKey = (state.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.index == state.firstVisibleItemIndex }?.key as? String)
                        ?.takeIf { key -> rowState.items.list.any { it.key == key } }
                        ?: rowState.items.list.getOrNull(state.firstVisibleItemIndex)?.key
                        ?: return@mapNotNull null
                    rowState.key to anchorKey
                }
                .toMap()

            onSaveFocusState(
                latestVerticalRowListState.firstVisibleItemIndex,
                latestVerticalRowListState.firstVisibleItemScrollOffset,
                focusedRowKey,
                focusedItemKeyByRow,
                catalogRowScrollStates,
                catalogRowScrollAnchors,
                focusedRowIndex,
                focusedItemIndex
            )
        }
    }

    val portraitBaseWidth = uiState.posterCardWidthDp.dp
    val portraitBaseHeight = uiState.posterCardHeightDp.dp
    val portraitModernPosterScale = 1.08f
    val landscapeModernPosterScale = 1.34f
    val portraitCatalogCardWidth = portraitBaseWidth * 0.84f * portraitModernPosterScale
    val portraitCatalogCardHeight = portraitBaseHeight * 0.84f * portraitModernPosterScale
    val landscapeCatalogCardWidth = portraitBaseWidth * 1.24f * landscapeModernPosterScale
    val landscapeCatalogCardHeight = landscapeCatalogCardWidth / 1.77f
    // Poster style reuses the portrait catalog dimensions so its artwork matches the catalogs below it.
    val modernTileGap = NuvioTheme.spacing.md
    val cardSizes = remember(uiState.posterCardWidthDp, uiState.posterCardHeightDp, modernTileGap) {
        val card = portraitBaseWidth * 1.24f * 1.34f
        val wide = portraitBaseWidth * 2.1f
        com.nuvio.tv.ui.components.HomeCardSizes(
            card = androidx.compose.ui.unit.DpSize(card, card / 1.77f),
            wide = androidx.compose.ui.unit.DpSize(wide, wide * WIDE_CARD_HEIGHT_RATIO),
            poster = androidx.compose.ui.unit.DpSize(portraitCatalogCardWidth, portraitCatalogCardHeight),
            gap = modernTileGap,
            posterAt = uiState.posterCardWidthDp
        )
    }
    val homeCardChoices by com.nuvio.tv.ui.components.HomeTiles.choices.collectAsState()
    val continueWatchingCard = cardSizes.of(com.nuvio.tv.ui.components.HomeCardChoice(uiState.continueWatchingCardStyle), homeCardChoices)
    val continueWatchingCardWidth = continueWatchingCard.width
    val continueWatchingCardHeight = continueWatchingCard.height
    androidx.compose.runtime.SideEffect { com.nuvio.tv.ui.components.HomeTiles.publish(cardSizes) }

    val localConfiguration = LocalConfiguration.current
    val screenWidth = localConfiguration.screenWidthDp.dp
    val screenHeight = localConfiguration.screenHeightDp.dp

    val backgroundTrailerController = LocalBackgroundTrailerController.current
    val rootBackgroundColor = NuvioTheme.colors.Background
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                if (backgroundTrailerController?.isRenderingFor(HOME_HERO_TRAILER_OWNER) != true) drawRect(rootBackgroundColor)
            }
    ) {
            val posterCardCornerRadius = remember(uiState.posterCardCornerRadiusDp) { uiState.posterCardCornerRadiusDp.dp }
            val rowHorizontalPadding = (launcher?.rowStart ?: 52.dp) + LocalLiquidGlassSidebarInset.current

            val activeCarouselItemState = remember(carouselRows, rowByKey) {
                derivedStateOf {
                    val activeKey = activeRowKey.value
                    val row = if (activeKey == null) null
                    else rowByKey[activeKey]
                    
                    val index = activeItemIndex.intValue
                    val clampedIdx = row?.let {
                        index.coerceIn(0, (it.items.size - 1).coerceAtLeast(0))
                    } ?: 0
                    row?.items?.getOrNull(clampedIdx)
                }
            }

            val resolvedHeroState = remember(activeCarouselItemState, enrichedPreviews, enrichingItemId, heroItem, uiState.heroEnrichmentEnabled, uiState.homeImdbRatingsVisibility, failedEnrichmentIds) {
                derivedStateOf {
                    val activeCarouselItem = activeCarouselItemState.value
                    val activeItemId = activeCarouselItem?.metaPreview?.id
                    val enrichingId = enrichingItemId.value
                    val enrichmentActive = enrichingId != null && enrichingId == activeItemId

                    val enrichedItem = activeItemId?.let { enrichedPreviews.value[it] }
                    val enrichedHero = if (enrichedItem != null) {
                        HeroPreview(
                            title = enrichedItem.name,
                            logo = enrichedItem.logo,
                            description = enrichedItem.description,
                            contentTypeText = activeCarouselItem?.heroPreview?.contentTypeText,
                            isSeries = isSeriesType(enrichedItem.apiType),
                            yearText = extractYearText(enrichedItem.type, enrichedItem.releaseInfo, enrichedItem.released)
                                ?: activeCarouselItem?.heroPreview?.yearText,
                            runtimeText = formatHeroRuntime(enrichedItem.runtime)
                                ?: activeCarouselItem?.heroPreview?.runtimeText,
                            imdbText = enrichedItem.imdbRating
                                ?.let { String.format(java.util.Locale.US, "%.1f", it) },
                            ageRatingText = enrichedItem.ageRating,
                            statusText = enrichedItem.status,
                            countryText = enrichedItem.country,
                            languageText = enrichedItem.language?.uppercase(),
                            genres = enrichedItem.genres.take(3).asStable(),
                            poster = enrichedItem.poster,
                            backdrop = enrichedItem.backdropUrl,
                            imageUrl = activeCarouselItem?.heroPreview?.imageUrl,
                            mdbListRatings = enrichedItem.mdbListRatings,
                            mdbListRatingOrder = enrichedItem.mdbListRatingOrder,
                            frozenBackdropUrl = activeCarouselItem?.heroPreview?.frozenBackdropUrl,
                            frozenLogoUrl = activeCarouselItem?.heroPreview?.frozenLogoUrl
                        )
                    } else null

                    val resolvedHero = when {
                        activeCarouselItem == null -> null
                        enrichmentActive -> activeCarouselItem.heroPreview
                        enrichedHero != null -> enrichedHero
                        else -> activeCarouselItem.heroPreview
                    }
                    
                    // Only use the real enrichmentActive flag from the ViewModel.
                    // Additionally, if enrichment is enabled but no enriched data exists yet
                    // for this item, treat as pending to avoid showing un-enriched addon data.
                    // Exception: if enrichment already failed for this item, show addon data.
                    // Also treat as pending when activeCarouselItem is null (row not yet resolved).
                    val heroEnrichmentEnabled = uiState.heroEnrichmentEnabled
                    val enrichmentFailed = activeItemId != null && activeItemId in failedEnrichmentIds.value
                    val effectiveEnrichmentActive = activeCarouselItem == null || enrichmentActive ||
                        (enrichedHero == null && activeItemId != null && heroEnrichmentEnabled && !enrichmentFailed)
                    
                    val activeRowKeyVal = activeRowKey.value
                    val activeRow = activeRowKeyVal?.let { rowByKey[it] }
                    val activeRowFallbackBackdrop = activeRow?.items?.list?.firstNotNullOfOrNull { item ->
                        item.heroPreview.backdrop?.takeIf { it.isNotBlank() }
                    }
                    
                    val heroBackdrop = firstNonBlank(
                        resolvedHero?.backdrop,
                        resolvedHero?.imageUrl,
                        resolvedHero?.poster,
                        activeRowFallbackBackdrop
                    )
                    
                    Triple(heroBackdrop, resolvedHero, effectiveEnrichmentActive)
                }
            }

            val expandedFocusedSelectionState = remember {
                derivedStateOf {
                    focusedCatalogSelection.value
                        ?.takeIf { it.focusKey == expandedCatalogFocusKey.value }
                        ?.takeIf { it.payload is ModernPayload.Catalog }
                }
            }

            val heroTrailerUrlsState = remember(trailerPreviewUrls, trailerPreviewAudioUrls) {
                derivedStateOf {
                    val expandedFocusedSelection = expandedFocusedSelectionState.value
                        ?.takeIf { it.focusKey != endedHeroTrailerFocusKey }
                    val itemId = (expandedFocusedSelection?.payload as? ModernPayload.Catalog)?.itemId
                    val url = itemId?.let { trailerPreviewUrls[it] }
                    val audioUrl = itemId?.let { trailerPreviewAudioUrls[it] }
                    url to audioUrl
                }
            }
            // Derived so that this composable only recomposes when the collection video actually
            // changes. Reading focusedCatalogSelection directly here recomposed all of the home
            // content each time a catalog card settled focus, where both values stay null.
            val collectionHeroVideoUrlState = remember {
                derivedStateOf {
                    (focusedCatalogSelection.value?.payload as? ModernPayload.CollectionFolder)?.heroVideoUrl
                }
            }
            val collectionHeroVideoPlaybackKeyState = remember {
                derivedStateOf {
                    val focusKey = focusedCatalogSelection.value?.focusKey
                    val url = collectionHeroVideoUrlState.value?.takeIf { it.isNotBlank() }
                    if (focusKey != null && url != null) "$focusKey::${focusedHeroMediaNonce.intValue}::$url" else null
                }
            }
            val collectionHeroVideoUrl = collectionHeroVideoUrlState.value
            val collectionHeroVideoPlaybackKey = collectionHeroVideoPlaybackKeyState.value
            val isScrollStoppedState = remember(verticalRowListState) {
                derivedStateOf { !verticalRowListState.isScrollInProgress }
            }
            val shouldPlayCatalogHeroTrailerState = remember(
                isScrollStoppedState,
                effectiveAutoplayEnabled,
                trailerPlaybackTarget,
                heroTrailerUrlsState,
                isSidebarExpanded,
                isRapidHorizontalNav
            ) {
                derivedStateOf {
                    isScrollStoppedState.value &&
                        effectiveAutoplayEnabled &&
                        !isSidebarExpanded.value &&
                        !isRapidHorizontalNav.value &&
                        trailerPlaybackTarget != FocusedPosterTrailerPlaybackTarget.EXPANDED_CARD &&
                        !heroTrailerUrlsState.value.first.isNullOrBlank()
                }
            }
            val shouldPlayCollectionHeroVideoState = remember(
                isScrollStoppedState,
                collectionHeroVideoUrl,
                collectionHeroVideoPlaybackKey,
                endedCollectionHeroVideoPlaybackKey,
                isSidebarExpanded
            ) {
                derivedStateOf {
                    isScrollStoppedState.value &&
                        !isSidebarExpanded.value &&
                        !collectionHeroVideoUrl.isNullOrBlank() &&
                        collectionHeroVideoPlaybackKey != null &&
                        endedCollectionHeroVideoPlaybackKey != collectionHeroVideoPlaybackKey
                }
            }
            val heroMediaDataState = remember(shouldPlayCollectionHeroVideoState, collectionHeroVideoUrl, heroTrailerUrlsState, collectionHeroVideoPlaybackKey) {
                derivedStateOf {
                    val shouldPlayCollectionHeroVideo = shouldPlayCollectionHeroVideoState.value
                    val (heroTrailerUrl, heroTrailerAudioUrl) = heroTrailerUrlsState.value
                    val url = if (shouldPlayCollectionHeroVideo) collectionHeroVideoUrl else heroTrailerUrl
                    val audioUrl = if (shouldPlayCollectionHeroVideo) null else heroTrailerAudioUrl
                    val playbackKey = if (shouldPlayCollectionHeroVideo) collectionHeroVideoPlaybackKey else heroTrailerUrl
                    Triple(url, audioUrl, playbackKey)
                }
            }
            val shouldPlayHeroTrailerState = remember(shouldPlayCatalogHeroTrailerState, shouldPlayCollectionHeroVideoState) {
                derivedStateOf { shouldPlayCatalogHeroTrailerState.value || shouldPlayCollectionHeroVideoState.value }
            }
            val heroMediaMutedState = remember(uiState.focusedPosterBackdropTrailerMuted) {
                derivedStateOf { uiState.focusedPosterBackdropTrailerMuted }
            }
            var heroTrailerFirstFrameRendered by remember { mutableStateOf(false) }
            LaunchedEffect(heroMediaDataState.value.third) {
                heroTrailerFirstFrameRendered = false
            }

            val liveHeroSceneState = remember(
                resolvedHeroState,
                shouldPlayHeroTrailerState,
                heroMediaDataState,
                heroMediaMutedState,
                fullScreenBackdrop
            ) {
                derivedStateOf {
                    val (heroBackdrop, resolvedHero, enrichmentActive) = resolvedHeroState.value
                    val (heroMediaUrl, heroMediaAudioUrl, heroMediaPlaybackKey) = heroMediaDataState.value
                    val preview = if (enrichmentActive) null else resolvedHero
                    ModernHeroSceneState(
                        heroBackdrop = heroBackdrop,
                        preview = preview,
                        enrichmentActive = enrichmentActive,
                        shouldPlayTrailer = shouldPlayHeroTrailerState.value,
                        trailerFirstFrameRendered = heroTrailerFirstFrameRendered,
                        trailerUrl = heroMediaUrl,
                        trailerAudioUrl = heroMediaAudioUrl,
                        trailerPlaybackKey = heroMediaPlaybackKey,
                        trailerMuted = heroMediaMutedState.value,
                        fullScreenBackdrop = fullScreenBackdrop
                    )
                }
            }
            val stableHeroSceneStateRef = remember { mutableStateOf<ModernHeroSceneState?>(null) }

            LaunchedEffect(Unit) {
                snapshotFlow {
                    val currentLive = liveHeroSceneState.value
                    val isScrolling = verticalRowListState.isScrollInProgress
                    val isRapidNav = isRapidHorizontalNav.value
                    val stable = stableHeroSceneStateRef.value
                    val stableHasPreview = stable?.preview?.title?.isNotBlank() == true
                    val liveHasPreview = currentLive.preview?.title?.isNotBlank() == true
                    when {
                        isScrolling && stableHasPreview -> stable
                        isScrolling && !stableHasPreview && liveHasPreview -> currentLive
                        isRapidNav -> currentLive.copy(preview = null, enrichmentActive = false)
                        else -> currentLive
                    }
                }.collectLatest { currentStable ->
                    if (
                        android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU &&
                        stableHeroSceneStateRef.value != null &&
                        currentStable.heroBackdrop != stableHeroSceneStateRef.value?.heroBackdrop
                    ) {
                        kotlinx.coroutines.delay(120L)
                    }
                    if (stableHeroSceneStateRef.value != currentStable) {
                        // Skip updates where preview is blank (transient empty state from row transitions).
                        val incomingPreview = currentStable.preview
                        if (incomingPreview != null && incomingPreview.title.isBlank()) {
                            return@collectLatest
                        }
                        // If incoming has null preview (enrichment pending) and we're scrolling,
                        // don't overwrite a good stable preview.
                        val existingStable = stableHeroSceneStateRef.value
                        if (incomingPreview == null && existingStable?.preview?.title?.isNotBlank() == true) {
                            if (verticalRowListState.isScrollInProgress) {
                                return@collectLatest
                            }
                        }
                        val displayedBackdrop = HeroBackdropState.lastDisplayedUrl
                        val corrected = if (!displayedBackdrop.isNullOrBlank() &&
                            displayedBackdrop != currentStable.heroBackdrop
                        ) {
                            currentStable.copy(heroBackdrop = displayedBackdrop)
                        } else {
                            currentStable
                        }
                        stableHeroSceneStateRef.value = corrected
                    }
                }
            }

            // Latest values of the hero inputs, kept current by the isolated block below the same
            // way rememberUpdatedState would. They change on every focus move, so reading them in
            // this composable recomposed all of the home content for each D-pad press.
            val currentLiveHeroSceneStateHolder = remember {
                mutableStateOf(Snapshot.withoutReadObservation { liveHeroSceneState.value })
            }
            val isScrollInProgressHolder = remember {
                mutableStateOf(Snapshot.withoutReadObservation { verticalRowListState.isScrollInProgress })
            }
            val isRapidHorizontalNavHolder = remember {
                mutableStateOf(Snapshot.withoutReadObservation { isRapidHorizontalNav.value })
            }

            // A highlighted franchise: its next title's picture and its own words, instead of a movie's.
            val franchiseHeroState = com.nuvio.tv.franchise.FranchiseHomeFocus.hero.collectAsState()
            val franchiseHeroNow = remember {
                {
                    franchiseHeroState.value?.takeIf {
                        activeRowKey.value == com.nuvio.tv.livetv.home.HomeLiveRow.FRANCHISES.key
                    }?.let { hero ->
                        HeroPreview(
                            title = hero.title, logo = hero.logo, description = hero.line, contentTypeText = null,
                            yearText = hero.meta, imdbText = null, genres = emptyList<String>().asStable(),
                            poster = null, backdrop = hero.backdrop, imageUrl = hero.backdrop
                        )
                    }
                }
            }
            // The launcher's banner, while it has the top of the page. With the banner switched off,
            // its own rows (channels, apps) borrow the first title on Home, so the top isn't bare.
            val bannerShowing = launcher?.let {
                com.nuvio.tv.launcher.rememberBannerShowing(it, activeRowKey, shouldPlayHeroTrailerState)
            }
            val firstHeroOnHome = remember(carouselRows) {
                carouselRows.list.firstNotNullOfOrNull { row -> row.items.list.firstOrNull()?.heroPreview?.takeIf { it.title.isNotBlank() } }
            }
            val launcherHeroNow = remember(launcher, bannerShowing, firstHeroOnHome) {
                {
                    if (launcher == null || bannerShowing == null) null
                    else if (bannerShowing.value) launcher.title?.asHero()
                    else firstHeroOnHome?.takeIf { activeRowKey.value?.let { isLauncherRowKey(it) } == true }
                }
            }
            if (launcher != null && bannerShowing != null) {
                val holdForTrailer = remember(effectiveAutoplayEnabled, isSidebarExpanded, heroTrailerUrlsState) {
                    derivedStateOf {
                        val selection = focusedCatalogSelection.value
                        effectiveAutoplayEnabled && !isSidebarExpanded.value && selection != null &&
                            (expandedCatalogFocusKey.value != selection.focusKey || !heroTrailerUrlsState.value.first.isNullOrBlank())
                    }
                }
                com.nuvio.tv.launcher.RunBanner(launcher, bannerShowing, holdForTrailer, menuOpen)
            }
            val heroSceneStateLambda = remember(fullScreenBackdrop, launcherHeroNow) {
                franchise@{
                    (launcherHeroNow() ?: franchiseHeroNow())?.let { preview ->
                        return@franchise ModernHeroSceneState(
                            heroBackdrop = preview.backdrop, preview = preview, enrichmentActive = false,
                            shouldPlayTrailer = false, trailerFirstFrameRendered = false, trailerUrl = null,
                            trailerAudioUrl = null, trailerPlaybackKey = null, trailerMuted = true,
                            fullScreenBackdrop = fullScreenBackdrop
                        )
                    }
                    val currentLive = currentLiveHeroSceneStateHolder.value
                    val isScrolling = isScrollInProgressHolder.value
                    val isRapidNav = isRapidHorizontalNavHolder.value
                    val stable = stableHeroSceneStateRef.value
                    val stableHasPreview = stable?.preview?.title?.isNotBlank() == true

                    when {
                        // During vertical scroll: freeze stable to avoid flashing
                        // transient addon data before enrichment completes
                        isScrolling && stableHasPreview -> stable!!
                        // During rapid horizontal nav: freeze to avoid backdrop flashing
                        isRapidNav && stable != null -> stable
                        // Normal: show live state
                        else -> currentLive
                    }
                }
            }

            IsolatedReadScope {
                currentLiveHeroSceneStateHolder.value = liveHeroSceneState.value
                isScrollInProgressHolder.value = verticalRowListState.isScrollInProgress
                isRapidHorizontalNavHolder.value = isRapidHorizontalNav.value

                // Update stableRef from composition context (not inside lambda/read-only snapshot).
                // This runs on every recomposition and captures the latest live state with real content.
                // Only update when NOT scrolling - after scroll stops, the enrichment mechanism
                // will gate the preview through enrichmentActive in previewProvider.
                val latestLiveForStable = liveHeroSceneState.value
                if (!verticalRowListState.isScrollInProgress &&
                    !isRapidHorizontalNav.value &&
                    !latestLiveForStable.enrichmentActive
                ) {
                    val hasNewPreview = latestLiveForStable.preview?.title?.isNotBlank() == true &&
                        stableHeroSceneStateRef.value?.preview != latestLiveForStable.preview
                    val hasNewBackdrop = latestLiveForStable.heroBackdrop != null &&
                        stableHeroSceneStateRef.value?.heroBackdrop != latestLiveForStable.heroBackdrop
                    if (hasNewPreview || hasNewBackdrop) {
                        stableHeroSceneStateRef.value = latestLiveForStable
                    }
                }
            }

            val isFullScreenState = remember {
                derivedStateOf { liveHeroSceneState.value.fullScreenBackdrop }
            }
            val isFullScreenLambda = remember {
                { isFullScreenState.value }
            }

            val localDensity = LocalDensity.current
            // The hero background stack (image, gradient, trailer bounds) stays at 100% while
            // the section interface scale sizes everything else: it is measured and laid out at
            // the base density, so its pixels never move when the scale changes under it.
            val baseDensity = com.nuvio.tv.ui.scale.LocalSectionBaseDensity.current ?: localDensity
            val rowsViewportHeightFraction = if (launcher != null) 0.476f else if (useLandscapePosters) 0.49f else 0.52f
            val rowsViewportHeight = remember(screenHeight, rowsViewportHeightFraction) { screenHeight * rowsViewportHeightFraction }
            // The rows viewport keeps a constant pixel height at every interface scale: its
            // height is the base-density rows height re-expressed in scaled dp. The hero media
            // is pinned at base density, so a scaled-px viewport would move the first row into
            // the hero (scale up) or leave a gap under it (scale down); a constant-px viewport
            // keeps the rows' top edge where the hero and title block expect it, bottom-anchored
            // to the screen at every scale.
            val rowsViewportHeightBaseDp = remember(rowsViewportHeight, localDensity, baseDensity) {
                with(localDensity) { with(baseDensity) { rowsViewportHeight.toPx() }.toDp() }
            }
            val rowTitleLineHeight = MaterialTheme.typography.titleMedium.lineHeight
            val rowTitleHeight = remember(rowTitleLineHeight, baseDensity) {
                with(baseDensity) {
                    runCatching { rowTitleLineHeight.toDp() }
                        .getOrDefault(NuvioTheme.spacing.xl)
                }
            }
            val heroBackdropHeight = remember(screenHeight, rowsViewportHeight, rowTitleHeight) { (screenHeight - rowsViewportHeight + rowTitleHeight + 14.dp).coerceAtMost(screenHeight) }
            val latestLauncherRows = rememberUpdatedState(carouselRows)
            val verticalRowBringIntoViewSpec = remember(localDensity, defaultBringIntoViewSpec, launcher) {
                val topInsetPx = with(localDensity) { MODERN_ROW_HEADER_FOCUS_INSET.toPx() }
                @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
                object : BringIntoViewSpec {
                    override val scrollAnimationSpec: AnimationSpec<Float> = defaultBringIntoViewSpec.scrollAnimationSpec
                    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                        val currentLeadingEdge = offset
                        if (launcher != null) firstPageDistance(
                            launcher.rowHeights, latestLauncherRows.value.list, verticalRowListState, offset, size
                        )?.let { return it }
                        if (abs(currentLeadingEdge - topInsetPx) < 1f) return 0f
                        val distance = currentLeadingEdge - topInsetPx
                        if (distance < 0f && !verticalRowListState.canScrollBackward) return 0f
                        return distance
                    }
                }
            }
            val contentFocusRequester = LocalContentFocusRequester.current
            val heroMediaWidthPx = remember(screenWidth, baseDensity, fullScreenBackdrop, launcher != null) {
                with(baseDensity) {
                    if (fullScreenBackdrop) screenWidth.roundToPx()
                    else (screenWidth * if (launcher != null) LAUNCHER_HERO_WIDTH else MODERN_HERO_MEDIA_WIDTH_FRACTION).roundToPx()
                }.coerceAtLeast(1)
            }
            val heroMediaHeightPx = remember(heroBackdropHeight, screenHeight, baseDensity, fullScreenBackdrop, launcher != null) {
                with(baseDensity) {
                    if (fullScreenBackdrop) screenHeight.roundToPx()
                    else if (launcher != null) (screenHeight * LAUNCHER_HERO_WIDTH).roundToPx()
                    else heroBackdropHeight.roundToPx()
                }.coerceAtLeast(1)
            }

            val heroMediaModifier = remember(heroBackdropHeight, screenHeight, fullScreenBackdrop, launcher != null) {
                if (fullScreenBackdrop) {
                    Modifier.align(Alignment.TopStart).fillMaxWidth().height(screenHeight)
                } else if (launcher != null) {
                    Modifier.align(Alignment.TopEnd).fillMaxWidth(LAUNCHER_HERO_WIDTH).height(screenHeight * LAUNCHER_HERO_WIDTH)
                } else {
                    Modifier.align(Alignment.TopEnd).offset(x = NuvioTheme.spacing.huge).fillMaxWidth(MODERN_HERO_MEDIA_WIDTH_FRACTION).height(heroBackdropHeight)
                }
            }

            val onTrailerEndedLambda = remember(shouldPlayCollectionHeroVideoState, collectionHeroVideoPlaybackKey) {
                {
                    if (shouldPlayCollectionHeroVideoState.value && collectionHeroVideoPlaybackKey != null) {
                        endedCollectionHeroVideoPlaybackKey = collectionHeroVideoPlaybackKey
                    } else {
                        endedHeroTrailerFocusKey = expandedCatalogFocusKey.value
                    }
                }
            }
            val onFirstFrameRenderedLambda = remember { { heroTrailerFirstFrameRendered = true } }
            val isHeroTrailerPlayingFullscreenState = remember(
                fullScreenBackdrop,
                shouldPlayCatalogHeroTrailerState,
                shouldPlayCollectionHeroVideoState
            ) {
                derivedStateOf {
                    fullScreenBackdrop &&
                        (shouldPlayCatalogHeroTrailerState.value || shouldPlayCollectionHeroVideoState.value) &&
                        heroTrailerFirstFrameRendered
                }
            }
            fullscreenHeroTrailerPlaying.value = isHeroTrailerPlayingFullscreenState.value
            stopHeroTrailer.value = onTrailerEndedLambda

            // Only the hero *media* (art + trailer bounds) is pinned at base density — it is
            // rendered at fixed pixel sizes above. The title block and the hero box stay in the
            // section's scaled space, anchored to the rows viewport by their paddings, so text
            // and row headers keep their designed relationship at every scale. (Pinning the
            // whole hero area shifted the title block onto the first row — reverted.)
            CompositionLocalProvider(LocalDensity provides baseDensity) {
                ModernHeroSection(
                    heroSceneState = heroSceneStateLambda,
                    isFullScreen = isFullScreenLambda,
                    heroMediaWidthPx = heroMediaWidthPx,
                    heroMediaHeightPx = heroMediaHeightPx,
                    modifier = heroMediaModifier,
                    onTrailerEnded = onTrailerEndedLambda,
                    onFirstFrameRendered = onFirstFrameRenderedLambda
                )
                com.nuvio.tv.season.NewYearHome(
                    if (fullScreenBackdrop) com.nuvio.tv.season.NewYearPlace.Wide else com.nuvio.tv.season.NewYearPlace.Side,
                    if (fullScreenBackdrop) Modifier.align(Alignment.TopStart).fillMaxWidth().height(heroBackdropHeight) else heroMediaModifier
                )
            }

            val heroMetadataModifier = remember(rowHorizontalPadding, rowsViewportHeightBaseDp) {
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = rowHorizontalPadding, end = NuvioTheme.spacing.xxxl, bottom = NuvioTheme.spacing.none + rowsViewportHeightBaseDp + NuvioTheme.spacing.lg)
                    .fillMaxWidth(MODERN_HERO_TEXT_WIDTH_FRACTION)
            }

            // Its own scope: the banner coming and going must not redraw all of Home.
            if (launcher != null && bannerShowing != null) IsolatedReadScope {
                val bannerTitle = launcher.title
                if (bannerShowing.value && bannerTitle != null) {
                    val bannerActions = com.nuvio.tv.livetv.home.LocalLiveTvHomeActions.current
                    com.nuvio.tv.launcher.LauncherBannerBlock(
                        state = launcher.state,
                        title = bannerTitle,
                        count = launcher.titles.size,
                        onPlay = { bannerActions.openTitle(it.id, it.type, true) },
                        onDetails = { bannerActions.openTitle(it.id, it.type, false) },
                        onDown = { runCatching { contentFocusRequester.requestFocus() } },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = rowHorizontalPadding, bottom = rowsViewportHeightBaseDp + 14.dp)
                    )
                    com.nuvio.tv.launcher.LauncherBannerDots(
                        launcher.titles.size,
                        Math.floorMod(launcher.state.bannerIndex, launcher.titles.size.coerceAtLeast(1)),
                        Modifier.align(Alignment.BottomEnd).padding(end = rowHorizontalPadding, bottom = rowsViewportHeightBaseDp - 10.dp)
                    )
                }
            }
            HeroTitleBlock(
                compact = launcher != null,
                hidden = { bannerShowing?.value == true },
                previewProvider = {
                    val state = heroSceneStateLambda()
                    val franchise = launcherHeroNow() ?: franchiseHeroNow()
                    if (franchise != null) franchise
                    else if (isRapidHorizontalNav.value || state.enrichmentActive) null
                    else state.preview
                },
                enrichmentActive = {
                    if (isRapidHorizontalNav.value || launcherHeroNow() != null || franchiseHeroNow() != null) false
                    else heroSceneStateLambda().enrichmentActive
                },
                portraitMode = !useLandscapePosters,
                showImdbRatings = uiState.homeImdbRatingsVisibility.showRatings,
                mdbListShowOnHero = uiState.mdbListShowOnHero,
                mdbListRatingOrder = uiState.mdbListRatingOrder,
                descriptionAutoScrollEnabled = uiState.heroDescriptionAutoScrollEnabled,
                modifier = heroMetadataModifier
            )

            val latestOnFocusedRowKeyChanged by rememberUpdatedState(onFocusedRowKeyChanged)
            val onActiveRowKeyChangeLambda = remember {
                { key: String? ->
                    focusHolder.activeRowKey = key
                    activeRowKey.value = key
                    // saveFocusState only runs on dispose, which a system Home press never
                    // triggers, so report the focused row as it changes instead.
                    latestOnFocusedRowKeyChanged(key)
                }
            }
            val onActiveItemIndexChangeLambda = remember { { index: Int -> focusHolder.activeItemIndex = index; activeItemIndex.intValue = index } }
            val onLastHeroNavigationAtMsChangeLambda = remember { { ms: Long -> lastHeroNavigationAtMs.longValue = ms } }
            val onHeroFocusSettleDelayChangeLambda = remember { { delay: Long -> heroFocusSettleDelayMs.longValue = delay } }
            val onLastFocusedContinueWatchingIndexChangeLambda = remember { { index: Int -> lastFocusedContinueWatchingIndex.intValue = index } }
            val onFocusedCatalogSelectionChangeLambda = remember { { selection: FocusedCatalogSelection? -> focusedCatalogSelection.value = selection } }
            val onFocusedHeroMediaNonceChangeLambda = remember { { nonce: Int -> focusedHeroMediaNonce.intValue = nonce } }
            val onExpansionInteractionNonceChangeLambda = remember { { nonce: Int -> expansionInteractionNonce.intValue = nonce } }
            val onFastScrollingChangedLambda = remember { { scrolling: Boolean -> isFastScrolling.value = scrolling } }
            val onExpandedCatalogFocusKeyChangeLambda = remember { { key: String? -> expandedCatalogFocusKey.value = key } }
            val onBackdropInteractionLambda = remember { { expansionInteractionNonce.intValue++; Unit } }
            val onContinueWatchingOptionsLambda = remember { { item: ContinueWatchingItem -> optionsItem.value = item } }
            val onPendingRowFocusClearedLambda = remember {
                {
                    pendingRowFocusKey.value = null
                    pendingRowFocusIndex.value = null
                }
            }
            val onRowItemFocusedInternalLambda = remember(onRowItemFocusedPassedDown) {
                { rowKey: String, index: Int, isCw: Boolean ->
                    onRowItemFocusedPassedDown.value.invoke(rowKey, index, isCw)
                }
            }
            val stableExpandedTrailerPreviewUrl = remember(heroTrailerUrlsState) { { heroTrailerUrlsState.value.first } }
            val stableExpandedTrailerPreviewAudioUrl = remember(heroTrailerUrlsState) { { heroTrailerUrlsState.value.second } }
            val stableEnrichedPreviews = remember(enrichedPreviews) { derivedStateOf { enrichedPreviews.value.asStable() } }
            val stableTrailerPreviewUrls = remember(trailerPreviewUrls) { trailerPreviewUrls.asStable() }
            val stableTrailerPreviewAudioUrls = remember(trailerPreviewAudioUrls) { trailerPreviewAudioUrls.asStable() }

            val stableOnRequestLazyCatalogLoad = remember(onRequestLazyCatalogLoad) {
                { catalogKey: String -> onRequestLazyCatalogLoad(catalogKey) }
            }
            val stableOnItemFocus = remember(onItemFocus) { { item: MetaPreview -> onItemFocus(item) } }
            val stableOnPreloadAdjacentItem = remember(onPreloadAdjacentItem) { { item: MetaPreview -> onPreloadAdjacentItem(item) } }

            if (launcher != null) {
                // Rows that arrive above the highlight before any button was pressed are brought into view.
                LaunchedEffect(carouselRows.list.firstOrNull()?.key) {
                    if (launcher.state.moves == 0 && !focusState.hasSavedFocus) verticalRowListState.scrollToItem(0, 0)
                }
            }
            CompositionLocalProvider(com.nuvio.tv.launcher.LocalHomeRowStart provides rowHorizontalPadding) {
            ModernHomeRowsList(
                launcher = launcher,
                carouselRows = carouselRows,
                verticalRowListState = verticalRowListState,
                focusedItemByRow = stableFocusedItemByRow,
                rowListStates = stableRowListStates,
                loadMoreRequestedTotals = stableLoadMoreRequestedTotals,
                focusState = focusState,
                activeRowKey = activeRowKey,
                activeItemIndex = activeItemIndex,
                isFastScrolling = isFastScrolling,
                onFastScrollingChanged = onFastScrollingChangedLambda,
                contentFocusRequester = contentFocusRequester,
                rowsViewportHeight = rowsViewportHeightBaseDp,
                catalogBottomPadding = NuvioTheme.spacing.none,
                verticalRowBringIntoViewSpec = verticalRowBringIntoViewSpec,
                onRowItemFocusedInternal = onRowItemFocusedInternalLambda,
                onNavigateToDetail = onNavigateToDetail,
                onNavigateToFolderDetail = onNavigateToFolderDetail,
                onLoadMoreCatalog = onLoadMoreCatalog,
                onSeeAllCatalog = onSeeAllCatalog,
                onContinueWatchingClick = onContinueWatchingClick,
                onContinueWatchingOptions = onContinueWatchingOptionsLambda,
                onRequestLazyCatalogLoad = stableOnRequestLazyCatalogLoad,
                onPrefetchCatalogs = onPrefetchCatalogs,
                onBackdropInteraction = onBackdropInteractionLambda,
                onItemFocus = stableOnItemFocus,
                onPreloadAdjacentItem = stableOnPreloadAdjacentItem,
                onExpandedCatalogFocusKeyChange = onExpandedCatalogFocusKeyChangeLambda,
                isCatalogItemWatched = isCatalogItemWatched,
                onCatalogItemLongPress = onCatalogItemLongPress,
                enrichedPreviews = stableEnrichedPreviews,
                trailerPreviewUrls = stableTrailerPreviewUrls,
                trailerPreviewAudioUrls = stableTrailerPreviewAudioUrls,
                useLandscapePosters = useLandscapePosters,
                alwaysShowLandscapeClearlogo = alwaysShowLandscapeClearlogo,
                showLabels = uiState.posterLabelsEnabled,
                posterCardCornerRadius = posterCardCornerRadius,
                focusedPosterBackdropTrailerMuted = uiState.focusedPosterBackdropTrailerMuted,
                effectiveExpandEnabled = effectiveExpandEnabled,
                effectiveAutoplayEnabled = effectiveAutoplayEnabled,
                trailerPlaybackTarget = trailerPlaybackTarget,
                expandedCatalogFocusKey = expandedCatalogFocusKey,
                expandedTrailerPreviewUrl = stableExpandedTrailerPreviewUrl,
                expandedTrailerPreviewAudioUrl = stableExpandedTrailerPreviewAudioUrl,
                portraitCatalogCardWidth = portraitCatalogCardWidth,
                portraitCatalogCardHeight = portraitCatalogCardHeight,
                landscapeCatalogCardWidth = landscapeCatalogCardWidth,
                landscapeCatalogCardHeight = landscapeCatalogCardHeight,
                continueWatchingCardWidth = continueWatchingCardWidth,
                continueWatchingCardHeight = continueWatchingCardHeight,
                blurUnwatchedEpisodes = uiState.blurUnwatchedEpisodes,
                useEpisodeThumbnails = uiState.useEpisodeThumbnailsInCw,
                continueWatchingCardStyle = continueWatchingCard.style,
                continueWatchingCornerRadius = uiState.posterCardCornerRadiusDp.dp,
                pendingRowFocusKey = pendingRowFocusKey,
                pendingRowFocusIndex = pendingRowFocusIndex,
                pendingRowFocusNonce = pendingRowFocusNonce,
                onPendingRowFocusCleared = onPendingRowFocusClearedLambda,
                onActiveRowKeyChange = onActiveRowKeyChangeLambda,
                onActiveItemIndexChange = onActiveItemIndexChangeLambda,
                lastHeroNavigationAtMs = lastHeroNavigationAtMs,
                onLastHeroNavigationAtMsChange = onLastHeroNavigationAtMsChangeLambda,
                onHeroFocusSettleDelayChange = onHeroFocusSettleDelayChangeLambda,
                lastFocusedContinueWatchingIndex = lastFocusedContinueWatchingIndex,
                onLastFocusedContinueWatchingIndexChange = onLastFocusedContinueWatchingIndexChangeLambda,
                focusedCatalogSelection = focusedCatalogSelection,
                onFocusedCatalogSelectionChange = onFocusedCatalogSelectionChangeLambda,
                focusedHeroMediaNonce = focusedHeroMediaNonce,
                onFocusedHeroMediaNonceChange = onFocusedHeroMediaNonceChangeLambda,
                onExpansionInteractionNonceChange = onExpansionInteractionNonceChangeLambda,
                blockLeftOnFirstExpandedItem = blockLeftOnFirstExpandedItem,
                isVerticalRowsScrollingState = isVerticalRowsScrollingState,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .onFocusChanged { contentHasFocus.value = it.hasFocus }
            )
            }
            if (launcher != null) com.nuvio.tv.launcher.LauncherTopBar(
                state = launcher.state,
                currentRoute = com.nuvio.tv.ui.navigation.Screen.Home.route,
                use24h = launcher.use24h,
                onDown = {
                    if (launcher.state.cameFromBanner && launcher.title != null) launcher.state.openBanner()
                    else runCatching { contentFocusRequester.requestFocus() }
                },
                modifier = Modifier.align(Alignment.TopStart),
                trailerOn = { shouldPlayHeroTrailerState.value }
            )
            if (launcher != null) IsolatedReadScope {
                val launcherChoices by com.nuvio.tv.launcher.LauncherSettings.state.collectAsState()
                if (launcherChoices.arrangesRows) {
                    val rowMenuOpen = remember { mutableStateOf(false) }
                    val hintContext = LocalContext.current
                    val rowMenu = remember(launcher) {
                        com.nuvio.tv.launcher.LauncherRowMenu(
                            title = {
                                val key = activeRowKey.value
                                if (key == com.nuvio.tv.launcher.LAUNCHER_LIVE_ROW_KEY) launcher.liveTitle
                                else launcher.presentation.rows.list.firstOrNull { it.key == key }?.title.orEmpty()
                            },
                            move = { launcher.state.movingRow = activeRowKey.value },
                            hide = hide@{
                                val rows = launcher.presentation.rows.list
                                val at = rows.indexOfFirst { it.key == activeRowKey.value }
                                if (at < 0) return@hide
                                if (rows.size < 2) {
                                    com.nuvio.tv.launcher.toast(hintContext, com.nuvio.tv.R.string.launcher_row_keep_one)
                                    return@hide
                                }
                                val gone = rows[at]
                                val name = if (gone.key == com.nuvio.tv.launcher.LAUNCHER_LIVE_ROW_KEY) launcher.liveTitle else gone.title
                                // The highlight goes to the row that takes its place.
                                val next = rows.getOrNull(at + 1) ?: rows[at - 1]
                                pendingRowFocusKey.value = next.key
                                pendingRowFocusIndex.value = focusedItemByRow[next.key] ?: 0
                                pendingRowFocusNonce.intValue++
                                com.nuvio.tv.launcher.LauncherSettings.update { it.copy(hiddenRows = it.hiddenRows + gone.key) }
                                android.widget.Toast.makeText(
                                    hintContext, hintContext.getString(com.nuvio.tv.R.string.launcher_row_hidden, name), android.widget.Toast.LENGTH_LONG
                                ).show()
                            },
                            open = { rowMenuOpen.value = true }
                        )
                    }
                    androidx.compose.runtime.DisposableEffect(rowMenu) {
                        com.nuvio.tv.launcher.LauncherRowActions.current = rowMenu
                        onDispose {
                            if (com.nuvio.tv.launcher.LauncherRowActions.current === rowMenu) com.nuvio.tv.launcher.LauncherRowActions.current = null
                            launcher.state.movingRow = null
                        }
                    }
                    if (rowMenuOpen.value) com.nuvio.tv.launcher.LauncherMenu(rowMenu.title(), com.nuvio.tv.launcher.launcherRowChoices()) {
                        rowMenuOpen.value = false
                    }
                    val moving = launcher.state.movingRow
                    BackHandler(moving != null) { launcher.state.movingRow = null }
                    // The row being moved stays on screen, with the rows above it when they fit.
                    val rowsNow = launcher.presentation.rows.list
                    LaunchedEffect(moving, rowsNow) {
                        val at = rowsNow.indexOfFirst { it.key == moving }
                        if (at < 0) return@LaunchedEffect
                        val info = verticalRowListState.layoutInfo
                        val upTo = (0..at).sumOf { (launcher.rowHeights[rowsNow[it].key] ?: info.viewportSize.height) + info.mainAxisItemSpacing }
                        verticalRowListState.scrollToItem(if (upTo <= info.viewportSize.height * 1.05f) 0 else at)
                    }
                    if (moving != null) com.nuvio.tv.launcher.MovingRowHint(Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp))
                }
            }
    }

    val selectedOptionsItem = optionsItem.value
    if (selectedOptionsItem != null) {
        val optionsContentId = selectedOptionsItem.contentId()
        val fromYoutubeRow = com.nuvio.tv.youtube.YouTubeProgress.isYouTubeId(optionsContentId)
        val fromOnDemandRow =
            com.nuvio.tv.livetv.ondemand.VodHomeIds.isOnDemandContentId(optionsContentId)
        val optionsHomeVodActions = com.nuvio.tv.livetv.home.LocalHomeVodActions.current
        fun optionsRowKey(): String? = when {
            fromYoutubeRow -> MODERN_YOUTUBE_ROW_KEY
            fromOnDemandRow -> MODERN_ON_DEMAND_ROW_KEY
            else -> "continue_watching"
        }
        fun optionsRowItems(): List<ContinueWatchingItem> = when {
            fromYoutubeRow -> uiState.youtubeContinueWatchingItems
            fromOnDemandRow -> uiState.onDemandContinueWatchingItems
            else -> uiState.continueWatchingItems
        }
        ContinueWatchingOptionsDialog(
            item = selectedOptionsItem,
            onDismiss = { optionsItem.value = null },
            onRemove = {
                val rowItems = optionsRowItems()
                val targetIndex = if (rowItems.size <= 1) null
                else (lastFocusedContinueWatchingIndex.intValue).coerceAtMost(rowItems.size - 2).coerceAtLeast(0)
                pendingRowFocusKey.value = if (targetIndex != null) optionsRowKey() else null
                pendingRowFocusIndex.value = targetIndex
                pendingRowFocusNonce.intValue++
                onRemoveContinueWatching(
                    optionsContentId,
                    selectedOptionsItem.season(),
                    selectedOptionsItem.episode(),
                    selectedOptionsItem is ContinueWatchingItem.NextUp
                )
                optionsItem.value = null
            },
            onDetails = {
                if (fromOnDemandRow) {
                    optionsHomeVodActions.openProviderDetails(optionsContentId)
                } else {
                    onNavigateToDetail(optionsContentId, selectedOptionsItem.contentType(), "")
                }
                optionsItem.value = null
            },
            onStartFromBeginning = {
                onContinueWatchingStartFromBeginning(selectedOptionsItem)
                optionsItem.value = null
            },
            showPlayManually = showContinueWatchingManualPlayOption,
            onPlayManually = {
                onContinueWatchingPlayManually(selectedOptionsItem)
                optionsItem.value = null
            },
            onMarkWatched = {
                val rowItems = optionsRowItems()
                val targetIndex = if (rowItems.size <= 1) null
                else lastFocusedContinueWatchingIndex.intValue.coerceAtMost(rowItems.lastIndex)
                pendingRowFocusKey.value = if (targetIndex != null) optionsRowKey() else null
                pendingRowFocusIndex.value = targetIndex
                pendingRowFocusNonce.intValue++
                onMarkContinueWatchingWatched(selectedOptionsItem)
                optionsItem.value = null
            },
            // A YouTube video has no details page; On Demand opens the provider's episode browser.
            showDetails = !fromYoutubeRow
        )
    }
}
@Composable
private fun ModernHeroSection(
    heroSceneState: () -> ModernHeroSceneState,
    isFullScreen: () -> Boolean,
    heroMediaWidthPx: Int,
    heroMediaHeightPx: Int,
    modifier: Modifier,
    onTrailerEnded: () -> Unit,
    onFirstFrameRendered: () -> Unit
) {
    val highlighterEnabled = LocalRecompositionHighlighterEnabled.current
    val bgColor = NuvioTheme.colors.Background
    ModernHeroScene(
        state = heroSceneState,
        isFullScreen = isFullScreen,
        bgColor = bgColor,
        modifier = modifier.then(if (highlighterEnabled) Modifier.recompositionHighlighter() else Modifier),
        requestWidthPx = heroMediaWidthPx,
        requestHeightPx = heroMediaHeightPx,
        onTrailerEnded = onTrailerEnded,
        onFirstFrameRendered = onFirstFrameRendered,
    )
}

/** How much of the screen the picture at the top takes in the launcher's look, 16:9. */
private const val LAUNCHER_HERO_WIDTH = 0.78f

/**
 * For the launcher's look: how far to scroll when the highlighted row belongs to Home's first page,
 * which then shows from its top. Null for a row further down, which lines up as it always has.
 */
private fun firstPageDistance(
    heights: Map<String, Int>, rows: List<HeroCarouselRow>, list: LazyListState, offset: Float, size: Float
): Float? {
    val info = list.layoutInfo
    val middle = offset + size / 2f
    val item = info.visibleItemsInfo.firstOrNull { middle >= it.offset && middle < it.offset + it.size } ?: return null
    var above = 0
    for (index in 0 until item.index) above += (heights[rows.getOrNull(index)?.key] ?: return null) + info.mainAxisItemSpacing
    // A row that misses by a sliver still counts: the page slides up by that much.
    val over = (above + item.size - info.viewportSize.height).toFloat()
    if (over > item.size * 0.2f) return null
    return item.offset - above + over.coerceAtLeast(0f)
}

/**
 * Runs [content] in its own recompose scope. Snapshot state read inside it recomposes only this
 * block when it changes, instead of the composable that calls it. ModernHomeContent is large, and
 * several of its effects key on focus state that changes on every D-pad press.
 */
@Composable
private fun IsolatedReadScope(content: @Composable () -> Unit) {
    content()
}
