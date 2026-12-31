package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LocalMovies
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.CustomPageCategory
import com.nuvio.tv.domain.model.CustomPageConfig
import com.nuvio.tv.domain.model.CustomPageSubMode
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.screens.home.HomeRow
import com.nuvio.tv.ui.screens.home.HomeUiState
import com.nuvio.tv.ui.theme.NuvioTheme

val LocalCustomPages = androidx.compose.runtime.compositionLocalOf<List<CustomPageConfig>> { emptyList() }
val LocalIsSignedIn = androidx.compose.runtime.compositionLocalOf { true }

data class CustomPageIconOption(
    val key: String,
    val label: String,
    val icon: ImageVector
)

val CUSTOM_PAGE_ICONS: List<CustomPageIconOption> = listOf(
    CustomPageIconOption("movie", "Film", Icons.Default.Movie),
    CustomPageIconOption("tv", "Serie TV", Icons.Default.Tv),
    CustomPageIconOption("theaters", "Cinema", Icons.Default.Theaters),
    CustomPageIconOption("local_movies", "Pellicola", Icons.Default.LocalMovies),
    CustomPageIconOption("animation", "Anime", Icons.Default.Animation),
    CustomPageIconOption("child_care", "Cartoni", Icons.Default.ChildCare),
    CustomPageIconOption("auto_awesome", "Speciale", Icons.Default.AutoAwesome),
    CustomPageIconOption("star", "Stella", Icons.Default.Star),
    CustomPageIconOption("favorite", "Preferiti", Icons.Default.Favorite),
    CustomPageIconOption("whatshot", "Popolari", Icons.Default.Whatshot),
    CustomPageIconOption("bookmark", "Lista", Icons.Default.Bookmark),
    CustomPageIconOption("collections", "Raccolta", Icons.Default.CollectionsBookmark),
    CustomPageIconOption("folder", "Cartella", Icons.Default.Folder),
    CustomPageIconOption("explore", "Esplora", Icons.Default.Explore),
    CustomPageIconOption("smart_display", "Play", Icons.Default.SmartDisplay),
    CustomPageIconOption("rocket", "Novità", Icons.Default.RocketLaunch)
)

fun customPageIcon(key: String?): ImageVector =
    CUSTOM_PAGE_ICONS.firstOrNull { it.key == key }?.icon ?: Icons.Default.Movie

private fun isItemAnimation(item: MetaPreview, catalogName: String, rowApiType: String = ""): Boolean {
    val effectiveType = item.apiType.trim().lowercase().ifBlank { rowApiType.trim().lowercase() }
    if (effectiveType == "anime") return true
    val hasAnimationGenre = item.genres.any { genre ->
        genre.equals("animation", ignoreCase = true) ||
            genre.equals("animazione", ignoreCase = true) ||
            genre.contains("anime", ignoreCase = true) ||
            genre.contains("cartoon", ignoreCase = true) ||
            genre.equals("kids", ignoreCase = true)
    }
    if (hasAnimationGenre) return true
    return catalogName.contains("animaz", ignoreCase = true) ||
        catalogName.contains("animation", ignoreCase = true) ||
        catalogName.contains("anime", ignoreCase = true) ||
        catalogName.contains("animé", ignoreCase = true) ||
        catalogName.contains("carton", ignoreCase = true) ||
        catalogName.contains("cartoon", ignoreCase = true)
}

private fun matchesCustomPageFilter(
    item: MetaPreview,
    catalogName: String,
    rowApiType: String,
    page: CustomPageConfig
): Boolean {
    val itemTypeNormalized = item.apiType.trim().lowercase()
    val rowTypeNormalized = rowApiType.trim().lowercase()
    val effectiveType = when {
        itemTypeNormalized in setOf("movie", "series", "anime", "tv", "show", "film") -> itemTypeNormalized
        rowTypeNormalized.isNotBlank() -> rowTypeNormalized
        else -> itemTypeNormalized
    }
    val matchesCategory = when (page.category) {
        CustomPageCategory.ALL -> true
        CustomPageCategory.MOVIE -> effectiveType == "movie" || effectiveType == "film" ||
            (item.type == ContentType.MOVIE && effectiveType !in setOf("series", "anime", "tv", "show"))
        CustomPageCategory.SERIES -> effectiveType == "series" || effectiveType == "anime" ||
            effectiveType == "tv" || effectiveType == "show" ||
            item.type == ContentType.SERIES || item.type == ContentType.TV
    }
    if (!matchesCategory) return false

    if (page.subMode == CustomPageSubMode.ALL) {
        return true
    }

    val isAnimation = isItemAnimation(item, catalogName, rowApiType)
    return when (page.subMode) {
        CustomPageSubMode.ALL -> true
        CustomPageSubMode.ONLY -> isAnimation
        CustomPageSubMode.EXCLUDE -> !isAnimation
    }
}

private fun isCatalogAllowedOnCustomPage(
    addonId: String,
    apiType: String,
    catalogId: String,
    page: CustomPageConfig
): Boolean {
    val disableKey = com.nuvio.tv.core.sync.homeCatalogKey(addonId, apiType, catalogId)
    val directKey = catalogId.takeIf { it.isNotBlank() }
    if (disableKey in page.disabledCatalogKeys || (directKey != null && directKey in page.disabledCatalogKeys)) {
        return false
    }
    if (page.unlinkedFromHome) {
        return disableKey in page.pinnedCatalogKeys ||
            disableKey in page.enabledCatalogKeys ||
            (directKey != null && (directKey in page.pinnedCatalogKeys || directKey in page.enabledCatalogKeys))
    }
    return true
}

private fun filterCatalogRowForCustomPage(
    row: CatalogRow,
    page: CustomPageConfig
): CatalogRow? {
    if (!isCatalogAllowedOnCustomPage(row.addonId, row.apiType, row.catalogId, page)) {
        return null
    }
    val filteredItems = row.items.filter { item ->
        matchesCustomPageFilter(
            item = item,
            catalogName = row.catalogName,
            rowApiType = row.apiType,
            page = page
        )
    }
    if (filteredItems.isEmpty()) return null
    return row.copy(items = filteredItems)
}

private fun <T> sortByCustomCatalogOrder(
    items: List<T>,
    orderKeys: List<String>,
    keyOf: (T) -> String?
): List<T> {
    if (orderKeys.isEmpty()) return items
    val indexByKey = orderKeys.withIndex().associate { it.value to it.index }
    return items.sortedWith(
        compareBy { item ->
            keyOf(item)?.let { indexByKey[it] } ?: Int.MAX_VALUE
        }
    )
}

fun filterHomeUiStateForCustomPage(
    uiState: HomeUiState,
    page: CustomPageConfig
): HomeUiState {
    val rawFilteredCatalogRows = uiState.catalogRows.mapNotNull { row ->
        filterCatalogRowForCustomPage(row, page)
    }
    val filteredCatalogRows = sortByCustomCatalogOrder(rawFilteredCatalogRows, page.catalogOrderKeys) { row ->
        com.nuvio.tv.core.sync.homeCatalogKey(row.addonId, row.apiType, row.catalogId)
    }
    val filteredCatalogMap = filteredCatalogRows.associateBy {
        "${it.addonId}_${it.apiType}_${it.catalogId}"
    }
    val rawFilteredHomeRows = uiState.homeRows.mapNotNull { homeRow ->
        when (homeRow) {
            is HomeRow.Catalog -> {
                val updated = filteredCatalogMap["${homeRow.row.addonId}_${homeRow.row.apiType}_${homeRow.row.catalogId}"]
                    ?: filterCatalogRowForCustomPage(homeRow.row, page)
                updated?.let { HomeRow.Catalog(it) }
            }
            is HomeRow.PlaceholderCatalog -> {
                if (!isCatalogAllowedOnCustomPage(homeRow.addonId, homeRow.apiType, homeRow.catalogId, page)) {
                    null
                } else {
                    val pType = homeRow.apiType.trim().lowercase()
                    val keepPlaceholder = when (page.category) {
                        CustomPageCategory.ALL -> true
                        CustomPageCategory.MOVIE -> pType == "movie" || pType == "film"
                        CustomPageCategory.SERIES -> pType == "series" || pType == "anime" || pType == "tv" || pType == "show"
                    }
                    if (keepPlaceholder) homeRow else null
                }
            }
            is HomeRow.CollectionRow -> {
                val colKey = "collection_${homeRow.collection.id}"
                if (colKey in page.disabledCatalogKeys) {
                    null
                } else if (page.category == CustomPageCategory.ALL && page.subMode == CustomPageSubMode.ALL && !page.unlinkedFromHome) {
                    homeRow
                } else {
                    null
                }
            }
            is HomeRow.LiveRow -> {
                val liveKey = homeRow.key
                if (liveKey in page.disabledCatalogKeys) {
                    null
                } else if (page.category == CustomPageCategory.ALL && page.subMode == CustomPageSubMode.ALL && !page.unlinkedFromHome) {
                    homeRow
                } else {
                    null
                }
            }
        }
    }
    val filteredHomeRows = sortByCustomCatalogOrder(rawFilteredHomeRows, page.catalogOrderKeys) { homeRow ->
        when (homeRow) {
            is HomeRow.Catalog -> com.nuvio.tv.core.sync.homeCatalogKey(homeRow.row.addonId, homeRow.row.apiType, homeRow.row.catalogId)
            is HomeRow.PlaceholderCatalog -> com.nuvio.tv.core.sync.homeCatalogKey(homeRow.addonId, homeRow.apiType, homeRow.catalogId)
            is HomeRow.CollectionRow -> null
            is HomeRow.LiveRow -> null
        }
    }
    val filteredHeroItems = uiState.heroItems.filter { item ->
        matchesCustomPageFilter(item = item, catalogName = "", rowApiType = "", page = page)
    }.ifEmpty {
        filteredCatalogRows.flatMap { it.items }.distinctBy { "${it.apiType}:${it.id}" }.take(8)
    }

    return uiState.copy(
        catalogRows = filteredCatalogRows,
        homeRows = filteredHomeRows,
        heroItems = filteredHeroItems,
        continueWatchingItems = emptyList()
    )
}

@Composable
fun CustomPageEditorDialog(
    initialPage: CustomPageConfig?,
    onDismiss: () -> Unit,
    onSave: (CustomPageConfig) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val liquidGlassEnabled = LocalLiquidGlassModeEnabled.current
    val hazeState = LocalLiquidGlassHazeState.current
    var name by remember(initialPage) { mutableStateOf(initialPage?.name ?: "") }
    var description by remember(initialPage) { mutableStateOf(initialPage?.description ?: "") }
    var iconKey by remember(initialPage) { mutableStateOf(initialPage?.iconKey ?: "movie") }
    var category by remember(initialPage) { mutableStateOf(initialPage?.category ?: CustomPageCategory.ALL) }
    var subMode by remember(initialPage) { mutableStateOf(initialPage?.subMode ?: CustomPageSubMode.ALL) }

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    val panelShape = RoundedCornerShape(if (liquidGlassEnabled) 26.dp else 18.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 560.dp, max = 720.dp)
                    .then(
                        if (liquidGlassEnabled) {
                            Modifier.appleLiquidGlassSurface(
                                shape = panelShape,
                                hazeState = hazeState,
                                blurEnabled = hazeState != null,
                                tintAlpha = 0.46f,
                                isHighlighted = false
                            )
                        } else {
                            Modifier
                                .clip(panelShape)
                                .background(NuvioTheme.colors.BackgroundCard)
                                .border(1.dp, NuvioTheme.colors.Border, panelShape)
                        }
                    )
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = if (initialPage == null) "Add New Pages" else "Modifica Pagina",
                    color = NuvioTheme.colors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Scegli categoria",
                        color = NuvioTheme.colors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CustomPageCategory.entries.forEachIndexed { index, option ->
                            EditorChipButton(
                                label = option.label,
                                selected = category == option,
                                onClick = { category = option },
                                modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Scegli sottocategoria",
                        color = NuvioTheme.colors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CustomPageSubMode.entries.forEach { mode ->
                            EditorChipButton(
                                label = mode.label,
                                selected = subMode == mode,
                                onClick = { subMode = mode }
                            )
                        }
                    }
                }

                EditorTextField(
                    label = "Nome",
                    value = name,
                    placeholder = "Es. Film, Serie TV, Animazione...",
                    onValueChange = { name = it }
                )

                EditorTextField(
                    label = "Descrizione",
                    value = description,
                    placeholder = "Breve descrizione della pagina",
                    onValueChange = { description = it }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Scegli simbolo",
                            color = NuvioTheme.colors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        val rows = CUSTOM_PAGE_ICONS.chunked(8)
                        rows.forEach { rowIcons ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowIcons.forEach { option ->
                                    EditorIconTile(
                                        icon = option.icon,
                                        contentDescription = option.label,
                                        selected = iconKey == option.key,
                                        onClick = { iconKey = option.key }
                                    )
                                }
                            }
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        if (onDelete != null) {
                            EditorActionButton(
                                label = "Elimina",
                                isPrimary = false,
                                isDanger = true,
                                onClick = onDelete
                            )
                        }
                        EditorActionButton(
                            label = "Annulla",
                            isPrimary = false,
                            onClick = onDismiss
                        )
                        EditorActionButton(
                            label = "Salva",
                            isPrimary = true,
                            enabled = name.trim().isNotEmpty(),
                            onClick = {
                                val trimmedName = name.trim()
                                if (trimmedName.isNotEmpty()) {
                                    onSave(
                                        CustomPageConfig(
                                            id = initialPage?.id ?: "",
                                            name = trimmedName,
                                            description = description.trim(),
                                            iconKey = iconKey,
                                            category = category,
                                            subMode = subMode,
                                            animeSelected = false,
                                            cartoonsSelected = false,
                                            enabled = initialPage?.enabled ?: true,
                                            catalogOrderKeys = initialPage?.catalogOrderKeys ?: emptyList(),
                                            disabledCatalogKeys = initialPage?.disabledCatalogKeys ?: emptySet(),
                                            enabledCatalogKeys = initialPage?.enabledCatalogKeys ?: emptySet(),
                                            unlinkedFromHome = initialPage?.unlinkedFromHome ?: false,
                                            pinnedCatalogKeys = initialPage?.pinnedCatalogKeys ?: emptyList()
                                        )
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    val bg = when {
        focused -> NuvioTheme.colors.Primary
        selected -> NuvioTheme.colors.Secondary.copy(alpha = 0.25f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val borderColor = when {
        focused -> Color.White
        selected -> NuvioTheme.colors.Secondary
        else -> Color.White.copy(alpha = 0.16f)
    }
    val textColor = if (focused) NuvioTheme.colors.OnPrimary else NuvioTheme.colors.TextPrimary

    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.5.dp, borderColor, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                color = textColor,
                fontSize = 13.sp,
                fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EditorIconTile(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val bg = when {
        focused -> NuvioTheme.colors.Primary
        selected -> NuvioTheme.colors.Secondary.copy(alpha = 0.28f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val borderColor = when {
        focused -> Color.White
        selected -> NuvioTheme.colors.Secondary
        else -> Color.White.copy(alpha = 0.14f)
    }
    val tint = if (focused) NuvioTheme.colors.OnPrimary else Color.White

    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(shape)
            .background(bg)
            .border(1.5.dp, borderColor, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun EditorTextField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit
) {
    var boxFocused by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }
    var hasFocusedField by remember { mutableStateOf(false) }
    val boxFocusRequester = remember { FocusRequester() }
    val fieldFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val view = androidx.compose.ui.platform.LocalView.current
    val shape = RoundedCornerShape(12.dp)

    LaunchedEffect(isEditing) {
        if (isEditing) {
            hasFocusedField = false
            kotlinx.coroutines.delay(60)
            runCatching { fieldFocusRequester.requestFocus() }
            keyboardController?.show()
            runCatching {
                val imm = view.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                imm?.showSoftInput(view, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = label,
            color = NuvioTheme.colors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(
                    width = if (boxFocused || isEditing) 2.dp else 1.dp,
                    color = if (boxFocused || isEditing) Color.White else Color.White.copy(alpha = 0.18f),
                    shape = shape
                )
                .focusRequester(boxFocusRequester)
                .onFocusChanged { boxFocused = it.isFocused }
                .onPreviewKeyEvent { keyEvent ->
                    val native = keyEvent.nativeKeyEvent
                    if (!isEditing && native.action == android.view.KeyEvent.ACTION_UP &&
                        (native.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                            native.keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
                            native.keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)
                    ) {
                        isEditing = true
                        true
                    } else {
                        false
                    }
                }
                .focusable(!isEditing)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { isEditing = true }
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (isEditing) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            keyboardController?.hide()
                            isEditing = false
                            runCatching { boxFocusRequester.requestFocus() }
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(fieldFocusRequester)
                        .onFocusChanged {
                            if (it.isFocused) {
                                hasFocusedField = true
                                keyboardController?.show()
                            } else if (hasFocusedField && isEditing) {
                                keyboardController?.hide()
                                isEditing = false
                            }
                        }
                )
            } else {
                Text(
                    text = value.ifEmpty { placeholder },
                    color = if (value.isEmpty()) NuvioTheme.colors.TextTertiary else Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EditorActionButton(
    label: String,
    isPrimary: Boolean,
    enabled: Boolean = true,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    val bg = when {
        !enabled -> Color.White.copy(alpha = 0.06f)
        focused && isDanger -> Color(0xFFD32F2F)
        focused -> Color.White
        isDanger -> Color(0xFFD32F2F).copy(alpha = 0.25f)
        isPrimary -> NuvioTheme.colors.Secondary.copy(alpha = 0.32f)
        else -> Color.White.copy(alpha = 0.10f)
    }
    val textColor = when {
        !enabled -> Color.White.copy(alpha = 0.35f)
        focused && isDanger -> Color.White
        focused -> Color.Black
        else -> Color.White
    }

    Box(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Color.White else Color.White.copy(alpha = 0.20f),
                shape = shape
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
