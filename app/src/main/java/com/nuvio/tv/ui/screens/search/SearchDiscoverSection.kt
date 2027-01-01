package com.nuvio.tv.ui.screens.search

import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.screens.home.HeroBackdropState

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.nuvio.tv.ui.components.LocalAppleTvCardStyleEnabled
import com.nuvio.tv.ui.components.LocalInsideLiquidGlassBackdrop
import com.nuvio.tv.ui.components.LocalLiquidGlassBackdrop
import com.nuvio.tv.ui.components.LocalLiquidGlassHazeState
import com.nuvio.tv.ui.components.LocalLiquidGlassDropdownsEnabled
import com.nuvio.tv.ui.components.LocalLiquidGlassModeEnabled
import com.nuvio.tv.ui.components.LocalLiquidGlassPremiumEnabled
import com.nuvio.tv.ui.components.appleLiquidGlassSurface
import com.nuvio.tv.ui.components.isLiquidGlassPremiumSupported
import com.nuvio.tv.ui.components.recordLiquidGlassBackdrop
import com.nuvio.tv.ui.components.rememberKyantLiquidGlassBackdrop
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import com.nuvio.tv.ui.util.RtlKeyUtils
import com.nuvio.tv.ui.util.contentTextDirection
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.EmptyScreenState
import com.nuvio.tv.ui.components.GridContentCard
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.LocalCardDepthStyle
import com.nuvio.tv.ui.components.PosterCardStyle
import com.nuvio.tv.ui.components.nuvioCardDepth
import com.nuvio.tv.domain.model.CardDepthSurface
import com.nuvio.tv.ui.util.dpadVerticalFastScroll
import com.nuvio.tv.ui.util.formatAddonTypeLabel
import com.nuvio.tv.ui.util.localizedContentType
import com.nuvio.tv.ui.util.localizedGenreLabel

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun DiscoverSection(
    uiState: SearchUiState,
    posterCardStyle: PosterCardStyle,
    watchedMovieIds: Set<String> = emptySet(),
    watchedSeriesIds: Set<String> = emptySet(),
    focusResults: Boolean,
    showBuiltInHeader: Boolean = true,
    firstItemFocusRequester: FocusRequester,
    focusedItemIndex: Int,
    shouldRestoreFocusedItem: Boolean,
    blockFilterFocus: Boolean = false,
    onRestoreFocusedItemHandled: () -> Unit,
    onNavigateToDetail: (String, String, String) -> Unit,
    onDiscoverItemFocused: (Int) -> Unit,
    onSelectType: (String) -> Unit,
    onSelectCatalog: (String) -> Unit,
    onSelectGenre: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onItemLongPress: (MetaPreview, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val selectedCatalog = uiState.discoverCatalogs.firstOrNull { it.key == uiState.selectedDiscoverCatalogKey }
    val filteredCatalogs = uiState.discoverCatalogs.filter { it.type == uiState.selectedDiscoverType }
    val genres = selectedCatalog?.genres.orEmpty()
    var expandedPicker by remember { mutableStateOf<String?>(null) }
    val filterFocusRequester = remember { FocusRequester() }
    var gridHasFocus by remember { mutableStateOf(false) }

    androidx.activity.compose.BackHandler(enabled = gridHasFocus) {
        try { filterFocusRequester.requestFocus() } catch (_: Exception) {}
    }

    val localContext = LocalContext.current
    fun localizedTypeLabel(type: String): String = localizedContentType(localContext, type)

    val availableTypes = remember(uiState.discoverCatalogs) {
        uiState.discoverCatalogs.map { it.type }.distinct()
    }
    val selectedTypeLabel = localizedTypeLabel(uiState.selectedDiscoverType)
    val selectedCatalogLabel = selectedCatalog?.catalogName ?: stringResource(R.string.discover_select_catalog)
    val selectedGenreLabel = uiState.selectedDiscoverGenre?.let { localizedGenreLabel(it) } ?: stringResource(R.string.discover_genre_default)

    val liquidGlassEnabled = LocalLiquidGlassDropdownsEnabled.current
    val discoverHazeState = remember { HazeState() }
    var rootOriginPx by remember { mutableStateOf(IntOffset.Zero) }
    val pickerAnchors = remember { androidx.compose.runtime.mutableStateMapOf<String, Pair<IntOffset, IntSize>>() }
    val typePickerFocusRequester = filterFocusRequester
    val catalogPickerFocusRequester = remember { FocusRequester() }
    val genrePickerFocusRequester = remember { FocusRequester() }

    androidx.activity.compose.BackHandler(enabled = liquidGlassEnabled && expandedPicker != null) {
        val prev = expandedPicker
        expandedPicker = null
        when (prev) {
            "type" -> runCatching { typePickerFocusRequester.requestFocus() }
            "catalog" -> runCatching { catalogPickerFocusRequester.requestFocus() }
            "genre" -> runCatching { genrePickerFocusRequester.requestFocus() }
        }
    }

    val typeOptions = remember(availableTypes, localContext) {
        availableTypes.map { type -> DiscoverOption(localizedTypeLabel(type), type) }
    }
    val catalogOptions = remember(filteredCatalogs) {
        filteredCatalogs.map { DiscoverOption(it.catalogName, it.key) }
    }
    val defaultGenreLabel = stringResource(R.string.discover_genre_default)
    val genreOptions = buildList {
        add(DiscoverOption(defaultGenreLabel, "__default__"))
        addAll(genres.map { DiscoverOption(localizedGenreLabel(it), it) })
    }

    var lastOpenPickerKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(expandedPicker) {
        val current = expandedPicker
        if (current != null) {
            lastOpenPickerKey = current
        } else {
            val closed = lastOpenPickerKey
            if (closed != null) {
                lastOpenPickerKey = null
                val target = when (closed) {
                    "type" -> typePickerFocusRequester
                    "catalog" -> catalogPickerFocusRequester
                    else -> genrePickerFocusRequester
                }
                repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                runCatching { target.requestFocus() }
            }
        }
    }

    val discoverBackdrop = if (LocalLiquidGlassPremiumEnabled.current && isLiquidGlassPremiumSupported()) {
        rememberKyantLiquidGlassBackdrop()
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                rootOriginPx = IntOffset(pos.x.roundToInt(), pos.y.roundToInt())
            }
    ) {
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (discoverBackdrop != null) Modifier.recordLiquidGlassBackdrop(discoverBackdrop)
                    else Modifier
                )
                .padding(horizontal = NuvioTheme.spacing.xxxl)
        ) {
            when {
                uiState.discoverLoading && uiState.discoverResults.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 180.dp, bottom = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LoadingIndicator()
                    }
                }

                uiState.discoverResults.isNotEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onFocusChanged { gridHasFocus = it.hasFocus }
                            .hazeSource(state = discoverHazeState)
                    ) {
                        DiscoverGrid(
                            items = uiState.discoverResults,
                            posterCardStyle = posterCardStyle,
                            watchedMovieIds = watchedMovieIds,
                            watchedSeriesIds = watchedSeriesIds,
                            focusResults = focusResults,
                            firstItemFocusRequester = firstItemFocusRequester,
                            focusedItemIndex = focusedItemIndex,
                            shouldRestoreFocusedItem = shouldRestoreFocusedItem,
                            onRestoreFocusedItemHandled = onRestoreFocusedItemHandled,
                            onItemFocused = onDiscoverItemFocused,
                            pendingCount = uiState.pendingDiscoverResults.size,
                            canLoadMore = uiState.discoverHasMore,
                            isLoadingMore = uiState.discoverLoadingMore,
                            onLoadMore = onLoadMore,
                            onItemClick = { _, item ->
                                HeroBackdropState.update(item.backdropUrl)
                                onNavigateToDetail(
                                    item.id,
                                    item.apiType,
                                    selectedCatalog?.addonBaseUrl ?: ""
                                )
                            },
                            onItemLongPress = { item ->
                                onItemLongPress(item, selectedCatalog?.addonBaseUrl ?: "")
                            },
                            filterKey = "${uiState.selectedDiscoverType}|${uiState.selectedDiscoverCatalogKey}|${uiState.selectedDiscoverGenre}",
                            contentTopPadding = if (showBuiltInHeader) 152.dp else 112.dp
                        )
                    }
                }

                uiState.discoverInitialized && selectedCatalog == null -> {
                    Box(modifier = Modifier.fillMaxSize().padding(top = 140.dp)) {
                        EmptyScreenState(
                            title = stringResource(R.string.discover_empty_no_catalog_title),
                            subtitle = stringResource(R.string.discover_empty_no_catalog_subtitle),
                            icon = Icons.Default.Search
                        )
                    }
                }

                uiState.discoverInitialized && !uiState.discoverLoading && selectedCatalog != null -> {
                    Box(modifier = Modifier.fillMaxSize().padding(top = 140.dp)) {
                        EmptyScreenState(
                            title = stringResource(R.string.discover_empty_no_content_title),
                            subtitle = stringResource(R.string.discover_empty_no_content_subtitle),
                            icon = Icons.Default.Search
                        )
                    }
                }
            }
        }

        androidx.compose.runtime.CompositionLocalProvider(
            LocalLiquidGlassBackdrop provides discoverBackdrop,
            LocalInsideLiquidGlassBackdrop provides false
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = NuvioTheme.spacing.xxxl, end = NuvioTheme.spacing.xxxl, top = NuvioTheme.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                if (showBuiltInHeader) {
                    Text(
                        text = stringResource(R.string.discover_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = NuvioTheme.colors.TextPrimary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                ) {
                    DiscoverDropdownPicker(
                        modifier = Modifier.weight(1f)
                            .focusRequester(typePickerFocusRequester)
                            .onGloballyPositioned { coords ->
                                val pos = coords.positionInRoot()
                                pickerAnchors["type"] = IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) to coords.size
                            },
                        title = stringResource(R.string.discover_filter_type),
                        value = selectedTypeLabel,
                        selectedValue = uiState.selectedDiscoverType,
                        expanded = expandedPicker == "type",
                        options = typeOptions,
                        onExpandedChange = { shouldExpand ->
                            expandedPicker = if (shouldExpand) "type" else null
                        },
                        onSelect = { option ->
                            onSelectType(option.value)
                            expandedPicker = null
                        },
                        blockFocus = blockFilterFocus || (liquidGlassEnabled && expandedPicker != null),
                        useInlineGlassOverlay = liquidGlassEnabled
                    )

                    DiscoverDropdownPicker(
                        modifier = Modifier.weight(1f)
                            .focusRequester(catalogPickerFocusRequester)
                            .onGloballyPositioned { coords ->
                                val pos = coords.positionInRoot()
                                pickerAnchors["catalog"] = IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) to coords.size
                            },
                        title = stringResource(R.string.discover_filter_catalog),
                        value = selectedCatalogLabel,
                        selectedValue = uiState.selectedDiscoverCatalogKey,
                        expanded = expandedPicker == "catalog",
                        options = catalogOptions,
                        onExpandedChange = { shouldExpand ->
                            expandedPicker = if (shouldExpand) "catalog" else null
                        },
                        onSelect = { option ->
                            onSelectCatalog(option.value)
                            expandedPicker = null
                        },
                        blockFocus = blockFilterFocus || (liquidGlassEnabled && expandedPicker != null),
                        useInlineGlassOverlay = liquidGlassEnabled
                    )

                    DiscoverDropdownPicker(
                        modifier = Modifier.weight(1f)
                            .focusRequester(genrePickerFocusRequester)
                            .onGloballyPositioned { coords ->
                                val pos = coords.positionInRoot()
                                pickerAnchors["genre"] = IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) to coords.size
                            },
                        title = stringResource(R.string.discover_filter_genre),
                        value = selectedGenreLabel,
                        selectedValue = uiState.selectedDiscoverGenre ?: "__default__",
                        expanded = expandedPicker == "genre",
                        options = genreOptions,
                        onExpandedChange = { shouldExpand ->
                            expandedPicker = if (shouldExpand) "genre" else null
                        },
                        onSelect = { option ->
                            onSelectGenre(option.value.takeUnless { it == "__default__" })
                            expandedPicker = null
                        },
                        blockFocus = blockFilterFocus || (liquidGlassEnabled && expandedPicker != null),
                        useInlineGlassOverlay = liquidGlassEnabled
                    )
                }

                selectedCatalog?.let { catalog ->
                    val metadataSegments = buildList {
                        add(catalog.addonName)
                        if (uiState.catalogTypeSuffixEnabled) {
                            localizedTypeLabel(catalog.type)
                                .takeIf { it.isNotEmpty() }
                                ?.let(::add)
                        }
                        uiState.selectedDiscoverGenre?.let { add(localizedGenreLabel(it)) }
                    }
                    Text(
                        text = metadataSegments.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = NuvioTheme.colors.TextSecondary
                    )
                }
            }
        }
    }

    val activePickerKey = if (liquidGlassEnabled) expandedPicker else null
    val activeAnchor = activePickerKey?.let { pickerAnchors[it] }
    if (activePickerKey != null && activeAnchor != null) {
        val (overlayOptions, overlaySelected, overlayReturnRequester) = when (activePickerKey) {
            "type" -> Triple(typeOptions, uiState.selectedDiscoverType, typePickerFocusRequester)
            "catalog" -> Triple(catalogOptions, uiState.selectedDiscoverCatalogKey, catalogPickerFocusRequester)
            else -> Triple(genreOptions, uiState.selectedDiscoverGenre ?: "__default__", genrePickerFocusRequester)
        }
        val (anchorPos, anchorPxSize) = activeAnchor
        val density = LocalDensity.current
        val gapPx = with(density) { 8.dp.roundToPx() }
        val offsetX = anchorPos.x - rootOriginPx.x
        val offsetY = (anchorPos.y - rootOriginPx.y) + anchorPxSize.height + gapPx
        val widthDp = with(density) { anchorPxSize.width.toDp() }
        val selectedItemFocusRequester = remember(activePickerKey) { FocusRequester() }
        var focusedOptionValue by remember(activePickerKey) { mutableStateOf<String?>(overlaySelected) }

        androidx.activity.compose.BackHandler(enabled = true) {
            expandedPicker = null
        }

        LaunchedEffect(activePickerKey, overlaySelected) {
            var focused = selectedItemFocusRequester.requestFocusAfterFrames(frames = 2)
            var attempt = 0
            while (!focused && attempt < 5) {
                delay(24)
                focused = runCatching { selectedItemFocusRequester.requestFocus() }.getOrDefault(false)
                attempt++
            }
        }

        androidx.compose.runtime.CompositionLocalProvider(
            LocalLiquidGlassBackdrop provides discoverBackdrop,
            LocalInsideLiquidGlassBackdrop provides false
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(20f)
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_BACK) {
                        if (keyEvent.nativeKeyEvent.action == AndroidKeyEvent.ACTION_UP) {
                            expandedPicker = null
                        }
                        true
                    } else {
                        false
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    expandedPicker = null
                }
        ) {
            val dropdownDensity = LocalDensity.current
            val optionBoundsPx = remember(activePickerKey) { mutableStateMapOf<String, Pair<Float, Float>>() }
            val activeOptionKey = focusedOptionValue ?: overlaySelected
            val activeOptionBounds = activeOptionKey?.let { optionBoundsPx[it] }
            var hasInitDropdownBubble by remember(activePickerKey) { mutableStateOf(false) }
            LaunchedEffect(activeOptionBounds) {
                if (activeOptionBounds != null && !hasInitDropdownBubble) {
                    hasInitDropdownBubble = true
                }
            }
            val bubbleOffsetY by animateDpAsState(
                targetValue = with(dropdownDensity) { (activeOptionBounds?.first ?: 0f).toDp() },
                animationSpec = if (hasInitDropdownBubble) {
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                } else {
                    androidx.compose.animation.core.snap()
                },
                label = "discoverDropdownBubbleY"
            )
            val bubbleHeight by animateDpAsState(
                targetValue = with(dropdownDensity) { (activeOptionBounds?.second ?: 0f).toDp() },
                animationSpec = if (hasInitDropdownBubble) {
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                } else {
                    androidx.compose.animation.core.snap()
                },
                label = "discoverDropdownBubbleH"
            )
            val dropdownBorderBrush = NuvioTheme.focusRing.brush()
            val showDropdownBorder = com.nuvio.tv.ui.components.LocalAppleTvBorderEnabled.current

            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetX, offsetY) }
                    .width(widthDp)
                    .heightIn(max = 320.dp)
                    .appleLiquidGlassSurface(
                        shape = RoundedCornerShape(22.dp),
                        hazeState = discoverHazeState,
                        blurEnabled = true,
                        tintAlpha = 0.42f,
                        isHighlighted = true
                    )
                    .background(Color.Black.copy(alpha = 0.48f))
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp, horizontal = 6.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                if (activeOptionBounds != null && bubbleHeight > 0.dp) {
                    val pillShape = RoundedCornerShape(999.dp)
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(0, bubbleOffsetY.toPx().roundToInt()) }
                            .fillMaxWidth()
                            .height(bubbleHeight)
                            .clip(pillShape)
                            .background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = if (focusedOptionValue != null) 0.30f else 0.16f),
                                        Color.White.copy(alpha = if (focusedOptionValue != null) 0.14f else 0.08f)
                                    )
                                )
                            )
                            .border(
                                width = if (showDropdownBorder && focusedOptionValue != null) 1.2.dp else 0.8.dp,
                                brush = if (showDropdownBorder && focusedOptionValue != null) {
                                    dropdownBorderBrush
                                } else {
                                    androidx.compose.ui.graphics.Brush.verticalGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = if (focusedOptionValue != null) 0.55f else 0.25f),
                                            Color.White.copy(alpha = 0.08f)
                                        )
                                    )
                                },
                                shape = pillShape
                            )
                    )
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    overlayOptions.forEach { option ->
                        val isSelected = option.value == overlaySelected
                        Surface(
                            onClick = {
                                when (activePickerKey) {
                                    "type" -> onSelectType(option.value)
                                    "catalog" -> onSelectCatalog(option.value)
                                    "genre" -> onSelectGenre(option.value.takeUnless { it == "__default__" })
                                }
                                expandedPicker = null
                                runCatching { overlayReturnRequester.requestFocus() }
                            },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                pressedContainerColor = Color.White.copy(alpha = 0.18f)
                            ),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    optionBoundsPx[option.value] = coords.positionInParent().y to coords.size.height.toFloat()
                                }
                                .then(
                                    if (isSelected) Modifier.focusRequester(selectedItemFocusRequester)
                                    else Modifier
                                )
                                .onFocusChanged { state ->
                                val hasFocus = state.isFocused || state.hasFocus
                                focusedOptionValue = when {
                                    hasFocus -> option.value
                                    focusedOptionValue == option.value -> null
                                    else -> focusedOptionValue
                                }
                            }
                    ) {
                        Text(
                            text = option.label,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(textDirection = option.label.contentTextDirection()),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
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
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun DiscoverDropdownPicker(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    selectedValue: String?,
    expanded: Boolean,
    options: List<DiscoverOption>,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (DiscoverOption) -> Unit,
    blockFocus: Boolean = false,
    useInlineGlassOverlay: Boolean = false
) {
    var isFocused by remember { mutableStateOf(false) }
    var anchorSize by remember { mutableStateOf(IntSize.Zero) }
    val liquidGlassEnabled = LocalLiquidGlassDropdownsEnabled.current
    val hazeState = LocalLiquidGlassHazeState.current
    val pickerShape = remember(liquidGlassEnabled) {
        if (liquidGlassEnabled) RoundedCornerShape(999.dp) else RoundedCornerShape(14.dp)
    }
    val pickerScale by animateFloatAsState(
        targetValue = if (liquidGlassEnabled && isFocused) 1.03f else 1f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "discoverPickerScale"
    )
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

    Box(modifier = modifier) {
        Card(
            onClick = { onExpandedChange(!expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { anchorSize = it }
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                }
                .then(
                    if (blockFocus) Modifier.focusProperties { canFocus = false }
                    else Modifier
                )
                .then(
                    if (liquidGlassEnabled) {
                        Modifier
                            .graphicsLayer {
                                scaleX = pickerScale
                                scaleY = pickerScale
                            }
                            .appleLiquidGlassSurface(
                                shape = pickerShape,
                                hazeState = hazeState,
                                blurEnabled = hazeState != null,
                                tintAlpha = if (isFocused) 0.48f else 0.34f,
                                isHighlighted = isFocused
                            )
                            .then(
                                if (com.nuvio.tv.ui.components.LocalAppleTvBorderEnabled.current && isFocused) {
                                    Modifier.border(
                                        com.nuvio.tv.ui.components.APPLE_TV_FOCUS_BORDER_WIDTH,
                                        NuvioTheme.focusRing.brush(),
                                        pickerShape
                                    )
                                } else {
                                    Modifier
                                }
                            )
                    } else {
                        Modifier
                    }
                ),
            shape = CardDefaults.shape(shape = pickerShape),
            colors = if (liquidGlassEnabled) {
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
            border = if (liquidGlassEnabled) {
                CardDefaults.border(
                    border = Border.None,
                    focusedBorder = Border.None
                )
            } else {
                CardDefaults.border(
                    border = Border(
                        border = BorderStroke(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border),
                        shape = pickerShape
                    ),
                    focusedBorder = Border(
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
                    .padding(horizontal = if (liquidGlassEnabled) 18.dp else 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (liquidGlassEnabled) Color.White.copy(alpha = 0.72f) else NuvioTheme.colors.TextTertiary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleMedium.copy(
                            textDirection = value.contentTextDirection()
                        ),
                        color = if (liquidGlassEnabled) Color.White else NuvioTheme.colors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) stringResource(R.string.cd_collapse, title) else stringResource(R.string.cd_expand, title),
                        modifier = Modifier.size(20.dp),
                        tint = if (liquidGlassEnabled) {
                            if (isFocused) Color.White else Color.White.copy(alpha = 0.78f)
                        } else {
                            if (isFocused) NuvioTheme.colors.FocusRing else NuvioTheme.colors.TextSecondary
                        }
                    )
                }
            }
        }

        if (!useInlineGlassOverlay) {
            DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                focusedOptionValue = null
                onExpandedChange(false)
            },
            modifier = Modifier
                .width(with(LocalDensity.current) { anchorSize.width.toDp() })
                .heightIn(max = 320.dp),
            shape = if (liquidGlassEnabled) RoundedCornerShape(22.dp) else RoundedCornerShape(14.dp),
            containerColor = if (liquidGlassEnabled) Color(0xFF1A1E28).copy(alpha = 0.92f) else NuvioTheme.colors.BackgroundCard,
            tonalElevation = NuvioTheme.spacing.none,
            shadowElevation = if (liquidGlassEnabled) 16.dp else NuvioTheme.spacing.sm,
            border = if (liquidGlassEnabled) {
                BorderStroke(0.9.dp, Color.White.copy(alpha = 0.24f))
            } else {
                BorderStroke(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border)
            }
        ) {
            options.forEach { option ->
                val isSelected = option.value == selectedValue
                val isOptionFocused = option.value == focusedOptionValue
                val itemTextColor = if (liquidGlassEnabled) {
                    Color.White
                } else {
                    when {
                        isOptionFocused -> NuvioTheme.colors.OnSecondary
                        isSelected -> NuvioTheme.colors.TextPrimary
                        else -> NuvioTheme.colors.TextPrimary
                    }
                }
                val itemBackgroundColor = if (liquidGlassEnabled) {
                    when {
                        isOptionFocused -> Color.White.copy(alpha = 0.22f)
                        isSelected -> Color.White.copy(alpha = 0.10f)
                        else -> Color.Transparent
                    }
                } else {
                    when {
                        isOptionFocused -> NuvioTheme.colors.Secondary
                        isSelected -> NuvioTheme.colors.FocusBackground
                        else -> Color.Transparent
                    }
                }
                val itemShape = if (liquidGlassEnabled) RoundedCornerShape(999.dp) else RoundedCornerShape(10.dp)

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
                            shape = itemShape
                        )
                        .then(
                            if (liquidGlassEnabled && isOptionFocused) {
                                Modifier.border(0.8.dp, Color.White.copy(alpha = 0.42f), itemShape)
                            } else {
                                Modifier
                            }
                        )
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
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                textDirection = option.label.contentTextDirection()
                            )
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
}

private data class DiscoverOption(
    val label: String,
    val value: String
)

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun DiscoverGrid(
    items: List<MetaPreview>,
    posterCardStyle: PosterCardStyle,
    watchedMovieIds: Set<String> = emptySet(),
    watchedSeriesIds: Set<String> = emptySet(),
    focusResults: Boolean,
    firstItemFocusRequester: FocusRequester,
    focusedItemIndex: Int,
    shouldRestoreFocusedItem: Boolean,
    onRestoreFocusedItemHandled: () -> Unit,
    onItemFocused: (Int) -> Unit,
    pendingCount: Int,
    canLoadMore: Boolean,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    onItemClick: (Int, MetaPreview) -> Unit,
    onItemLongPress: (MetaPreview) -> Unit = {},
    filterKey: String = "",
    contentTopPadding: Dp = 0.dp
) {
    val restoreFocusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    var pendingFocusOnNewItemIndex by remember { mutableStateOf<Int?>(null) }

    // Scroll to top only when the filter combination actually changes (not on initial composition / back navigation).
    var previousFilterKey by remember { mutableStateOf(filterKey) }
    LaunchedEffect(filterKey) {
        if (filterKey != previousFilterKey) {
            gridState.scrollToItem(0, 0)
            previousFilterKey = filterKey
        }
    }
    var localRestoreFocusedItemIndex by remember { mutableStateOf(-1) }
    var localShouldRestoreFocusedItem by remember { mutableStateOf(false) }
    val effectiveFocusedItemIndex = if (localShouldRestoreFocusedItem) {
        localRestoreFocusedItemIndex
    } else {
        focusedItemIndex
    }
    val effectiveShouldRestoreFocusedItem = shouldRestoreFocusedItem || localShouldRestoreFocusedItem
    val actionType = when {
        pendingCount > 0 -> DiscoverGridAction.ShowMore
        isLoadingMore -> DiscoverGridAction.Loading
        canLoadMore -> DiscoverGridAction.LoadMore
        else -> DiscoverGridAction.None
    }
    val totalCells = items.size + if (actionType != DiscoverGridAction.None) 1 else 0
    val hasActionCell = actionType != DiscoverGridAction.None

    val globalLandscape = com.nuvio.tv.ui.components.LocalLandscapePosterMode.current
    val adaptiveStyle = remember(posterCardStyle) {
        val cardWidth = posterCardStyle.width
        posterCardStyle.copy(
            width = cardWidth,
            height = cardWidth * 1.5f
        )
    }

    LaunchedEffect(effectiveShouldRestoreFocusedItem, effectiveFocusedItemIndex, totalCells) {
        if (!effectiveShouldRestoreFocusedItem) return@LaunchedEffect
        if (effectiveFocusedItemIndex !in 0 until totalCells) {
            if (localShouldRestoreFocusedItem) {
                localShouldRestoreFocusedItem = false
                localRestoreFocusedItemIndex = -1
            } else {
                onRestoreFocusedItemHandled()
            }
            return@LaunchedEffect
        }
        try {
            restoreFocusRequester.requestFocus()
        } catch (_: Exception) {
        }
        repeat(2) { withFrameNanos { } }
        try {
            restoreFocusRequester.requestFocus()
        } catch (_: Exception) {
        }
        if (localShouldRestoreFocusedItem) {
            localShouldRestoreFocusedItem = false
            localRestoreFocusedItemIndex = -1
        } else {
            onRestoreFocusedItemHandled()
        }
    }

    LaunchedEffect(items.size, pendingFocusOnNewItemIndex) {
        val targetIndex = pendingFocusOnNewItemIndex ?: return@LaunchedEffect
        if (items.size <= targetIndex) return@LaunchedEffect
        pendingFocusOnNewItemIndex = null
        localRestoreFocusedItemIndex = targetIndex
        localShouldRestoreFocusedItem = true
    }

    // Infinite scroll: auto-load more when the user scrolls near the end.
    val shouldAutoLoad = canLoadMore && !isLoadingMore && items.isNotEmpty()
    LaunchedEffect(gridState.firstVisibleItemIndex, items.size, shouldAutoLoad) {
        if (!shouldAutoLoad) return@LaunchedEffect
        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return@LaunchedEffect
        if (lastVisible >= items.size - 6) {
            onLoadMore()
        }
    }

    // Per-item FocusRequesters for focusRestorer on the grid.
    // Pre-create the requester for the focused item so focusRestorer can use it
    // even before the grid items are composed (first return from navigation).
    val itemFocusRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    val focusedItemRequester = remember(focusedItemIndex) {
        itemFocusRequesters.getOrPut(focusedItemIndex) { FocusRequester() }
    }

    // Column the user was navigating in at the moment fast-scroll engaged.
    // Captured on drag-start (see onFastScrollingChanged below) because the
    // originally-focused card will have scrolled out of visibleItemsInfo by
    // the time landing runs — looking it up at landing time is unreliable
    // and was causing focus to jump to a different column after long drags.
    var fastScrollStartColumn by remember { mutableStateOf<Int?>(null) }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(
            minSize = if (globalLandscape) posterCardStyle.height else adaptiveStyle.width
        ),
        modifier = Modifier.fillMaxSize()
            .focusRestorer { focusedItemRequester }
            .dpadVerticalFastScroll(
                scrollableState = gridState,
                onFastScrollingChanged = { active ->
                    // Only snapshot on drag-start. The modifier fires
                    // active=false BEFORE it calls resolveVerticalLanding,
                    // so clearing here would wipe the column right before
                    // landing reads it. Next drag-start will overwrite.
                    if (active) {
                        fastScrollStartColumn = gridState.layoutInfo
                            .visibleItemsInfo
                            .firstOrNull { it.index == focusedItemIndex }
                            ?.column
                    }
                },
                resolveVerticalLanding = { sign ->
                    // Keep the user on the column they were navigating in
                    // so fast-scroll feels like a single vertical strip,
                    // not a teleport to an arbitrary cell in the viewport.
                    // Exclude the action (Load More / Loading) cell up front
                    // — it lives at index == items.size and when items.size
                    // % columns == 0 it lands at column 0 of a brand-new
                    // tail row, which would otherwise hijack every column-0
                    // landing and bounce focus to the last content cell.
                    val contentVisible = gridState.layoutInfo.visibleItemsInfo
                        .filter { it.index < items.size }
                    if (contentVisible.isEmpty()) {
                        null
                    } else {
                        val col = fastScrollStartColumn
                        val sameColumn = if (col != null) {
                            contentVisible.filter { it.column == col }
                        } else {
                            emptyList()
                        }
                        val target = when {
                            sameColumn.isNotEmpty() && sign > 0 -> sameColumn.last()
                            sameColumn.isNotEmpty() && sign < 0 -> sameColumn.first()
                            sign > 0 -> contentVisible.last()
                            else -> contentVisible.first()
                        }
                        val requester = itemFocusRequesters[target.index]
                        runCatching { requester?.requestFocus() }
                        null // Discover uses imperative requestFocus for now
                    }
                }
            ),
        contentPadding = PaddingValues(
            start = if (LocalAppleTvCardStyleEnabled.current) 10.dp else 0.dp,
            end = if (LocalAppleTvCardStyleEnabled.current) 10.dp else 0.dp,
            top = contentTopPadding + if (LocalAppleTvCardStyleEnabled.current) 10.dp else 0.dp,
            bottom = NuvioTheme.spacing.xxl
        ),
        horizontalArrangement = Arrangement.spacedBy(if (LocalAppleTvCardStyleEnabled.current) 22.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (LocalAppleTvCardStyleEnabled.current) 26.dp else NuvioTheme.spacing.lg)
    ) {
        itemsIndexed(
            items = items,
            key = { index, item -> item.id.ifEmpty { "discover_$index" } },
            contentType = { _, _ -> "content_card" }
        ) { index, item ->
            val itemFocusReq = remember(index) { itemFocusRequesters.getOrPut(index) { FocusRequester() } }
            val focusReq = when {
                effectiveShouldRestoreFocusedItem && index == effectiveFocusedItemIndex -> restoreFocusRequester
                focusResults && index == 0 -> firstItemFocusRequester
                else -> itemFocusReq
            }
            GridContentCard(
                item = item,
                onClick = { onItemClick(index, item) },
                onLongPress = { onItemLongPress(item) },
                posterCardStyle = adaptiveStyle,
                isWatched = run {
                    val isSeries = item.apiType.equals("series", ignoreCase = true) || item.apiType.equals("tv", ignoreCase = true)
                    if (isSeries) item.id in watchedSeriesIds else item.id in watchedMovieIds
                },
                modifier = Modifier
                    .padding(top = 3.dp)
                    .width(adaptiveStyle.width),
                focusRequester = focusReq,
                onFocused = {
                    onItemFocused(index)
                }
            )
        }

        if (hasActionCell) {
            item(
                key = "discover_action",
                contentType = "action_card"
            ) {
                val actionIndex = items.size
                val focusReq = when {
                    effectiveShouldRestoreFocusedItem && actionIndex == effectiveFocusedItemIndex -> restoreFocusRequester
                    focusResults && items.isEmpty() -> firstItemFocusRequester
                    else -> null
                }
                DiscoverActionCard(
                    actionType = actionType,
                    posterCardStyle = adaptiveStyle,
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .width(adaptiveStyle.width),
                    focusRequester = focusReq,
                    onFocused = { onItemFocused(actionIndex) },
                    onClick = {
                        when (actionType) {
                            DiscoverGridAction.ShowMore -> {
                                pendingFocusOnNewItemIndex = items.size
                                onLoadMore()
                            }
                            DiscoverGridAction.LoadMore -> {
                                pendingFocusOnNewItemIndex = items.size
                                onLoadMore()
                            }
                            DiscoverGridAction.Loading -> Unit
                            DiscoverGridAction.None -> Unit
                        }
                    }
                )
            }
        }
    }
}

private sealed class DiscoverGridAction {
    object None : DiscoverGridAction()
    object ShowMore : DiscoverGridAction()
    object LoadMore : DiscoverGridAction()
    object Loading : DiscoverGridAction()
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DiscoverActionCard(
    actionType: DiscoverGridAction,
    posterCardStyle: PosterCardStyle,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(posterCardStyle.cornerRadius)
    val title = when (actionType) {
        DiscoverGridAction.ShowMore -> stringResource(R.string.discover_load_more)
        DiscoverGridAction.LoadMore -> stringResource(R.string.discover_load_more)
        DiscoverGridAction.Loading -> stringResource(R.string.discover_loading)
        DiscoverGridAction.None -> ""
    }
    val cardDepthStyle = LocalCardDepthStyle.current
    val globalLandscape = com.nuvio.tv.ui.components.LocalLandscapePosterMode.current
    val endKey = RtlKeyUtils.endDpadKey(
        androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    )

    Column(
        modifier = modifier.then(if (globalLandscape) Modifier.fillMaxWidth() else Modifier.width(posterCardStyle.width))
    ) {
        Card(
            onClick = onClick,
            modifier = Modifier
                .then(
                    if (globalLandscape) Modifier.fillMaxWidth().aspectRatio(com.nuvio.tv.domain.model.PosterShape.LANDSCAPE.aspectRatio())
                    else Modifier.width(posterCardStyle.width).height(posterCardStyle.height)
                )
                .focusProperties { canFocus = actionType != DiscoverGridAction.Loading }
                .onPreviewKeyEvent { event ->
                    actionType != DiscoverGridAction.None &&
                        event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN &&
                        event.nativeKeyEvent.keyCode == endKey
                }
                .onFocusChanged { state -> if (state.isFocused) onFocused() }
                .then(
                    if (focusRequester != null) Modifier.focusRequester(focusRequester)
                    else Modifier
                ),
            shape = CardDefaults.shape(shape = cardShape),
            colors = CardDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundCard,
                focusedContainerColor = NuvioTheme.colors.FocusBackground
            ),
            border = CardDefaults.border(
                focusedBorder = Border(
                    border = NuvioTheme.focusRing.border(posterCardStyle.focusedBorderWidth),
                    shape = cardShape
                )
            ),
            scale = CardDefaults.scale(focusedScale = posterCardStyle.focusedScale)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(cardShape)
                    .nuvioCardDepth(
                        shape = cardShape,
                        surface = CardDepthSurface.POSTERS,
                        style = cardDepthStyle
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (actionType == DiscoverGridAction.Loading) {
                    LoadingIndicator()
                } else {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = NuvioTheme.colors.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        // Reserve space for label to match GridContentCard height
        Spacer(
            modifier = Modifier
                .then(if (globalLandscape) Modifier.fillMaxWidth() else Modifier.width(posterCardStyle.width))
                .padding(top = NuvioTheme.spacing.sm)
                .height(MaterialTheme.typography.titleMedium.lineHeight.value.dp)
        )
    }
}
