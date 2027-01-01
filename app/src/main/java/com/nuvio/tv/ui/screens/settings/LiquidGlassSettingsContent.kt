package com.nuvio.tv.ui.screens.settings

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.LocalInsideLiquidGlassBackdrop
import com.nuvio.tv.ui.components.LocalLiquidGlassBackdrop
import com.nuvio.tv.ui.components.LocalLiquidGlassHazeState
import com.nuvio.tv.ui.components.LocalLiquidGlassOpacity
import com.nuvio.tv.ui.components.LocalLiquidGlassTintColor
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioDialogActionButton
import com.nuvio.tv.ui.components.appleLiquidGlassSurface
import com.nuvio.tv.ui.components.isLiquidGlassPremiumSupported
import com.nuvio.tv.ui.components.recordLiquidGlassBackdrop
import com.nuvio.tv.ui.components.rememberKyantLiquidGlassBackdrop
import com.nuvio.tv.ui.theme.NuvioTheme
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.roundToInt

private data class LiquidGlassTintPreset(
    val label: String,
    val hex: String?,
    val previewColor: Color
)

private val liquidGlassTintPresets = listOf(
    LiquidGlassTintPreset("Neutro", null, Color(0xFFE5E9F0)),
    LiquidGlassTintPreset("Azzurro", "#3B82F6", Color(0xFF3B82F6)),
    LiquidGlassTintPreset("Blu Artico", "#3185F5", Color(0xFF3185F5)),
    LiquidGlassTintPreset("Rosso", "#EF4444", Color(0xFFEF4444)),
    LiquidGlassTintPreset("Viola", "#8B5CF6", Color(0xFF8B5CF6)),
    LiquidGlassTintPreset("Smeraldo", "#10B981", Color(0xFF10B981)),
    LiquidGlassTintPreset("Giada", "#22D37C", Color(0xFF22D37C)),
    LiquidGlassTintPreset("Ambra", "#F59E0B", Color(0xFFF59E0B)),
    LiquidGlassTintPreset("Oro", "#E8A91C", Color(0xFFE8A91C)),
    LiquidGlassTintPreset("Rosa", "#EC4899", Color(0xFFEC4899)),
    LiquidGlassTintPreset("Oro Rosa", "#EC70A9", Color(0xFFEC70A9)),
    LiquidGlassTintPreset("Grafite", "#AAB2BE", Color(0xFFAAB2BE))
)

@Composable
fun LiquidGlassSettingsContent(
    viewModel: LayoutSettingsViewModel = hiltViewModel(),
    initialFocusRequester: FocusRequester? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val premiumSupported = isLiquidGlassPremiumSupported()
    val activeGlassEnabled = if (premiumSupported) uiState.liquidGlassPremiumEnabled else uiState.liquidGlassUiEnabled
    val generalAllEnabled = uiState.liquidGlassTopBarEnabled &&
        uiState.appleTvCardStyleEnabled &&
        uiState.appleTvDepthEnabled &&
        uiState.liquidGlassButtonsEnabled &&
        uiState.liquidGlassDropdownsEnabled

    var effectSectionExpanded by remember { mutableStateOf(false) }
    var barSectionExpanded by remember { mutableStateOf(false) }
    var cardsSectionExpanded by remember { mutableStateOf(false) }
    var showCustomColorDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsDetailHeader(
            title = "Aspetto Liquid Glass",
            subtitle = "Personalizza lo stile Liquid Glass, la barra laterale, le locandine Apple TV, colore e opacità"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            SettingsGroupCard(modifier = Modifier.fillMaxSize()) {
                val listState = rememberLazyListState()
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                ) {
                    // 1. Attiva Liquid Glass (Premium on Android 13+, Base on < 13)
                    if (premiumSupported) {
                        item {
                            SettingsToggleRow(
                                title = "Attiva Liquid Glass (Premium Android 13+)",
                                subtitle = "Attiva o disattiva l'effetto Liquid Glass su pulsanti e finestre. Per togliere la barra laterale, usa Barra Liquid Glass dentro Effetto Liquid Glass.",
                                checked = uiState.liquidGlassPremiumEnabled,
                                onToggle = {
                                    viewModel.onEvent(LayoutSettingsEvent.SetLiquidGlassPremiumEnabled(!uiState.liquidGlassPremiumEnabled))
                                },
                                modifier = if (initialFocusRequester != null) {
                                    Modifier.focusRequester(initialFocusRequester)
                                } else {
                                    Modifier
                                }
                            )
                        }
                    } else {
                        item {
                            SettingsToggleRow(
                                title = "Attiva Liquid Glass (Base)",
                                subtitle = "Attiva o disattiva l'effetto Liquid Glass su pulsanti e finestre. Per togliere la barra laterale, usa Barra Liquid Glass dentro Effetto Liquid Glass.",
                                checked = uiState.liquidGlassUiEnabled,
                                onToggle = {
                                    viewModel.onEvent(LayoutSettingsEvent.SetLiquidGlassUiEnabled(!uiState.liquidGlassUiEnabled))
                                },
                                modifier = if (initialFocusRequester != null) {
                                    Modifier.focusRequester(initialFocusRequester)
                                } else {
                                    Modifier
                                }
                            )
                        }
                    }

                    // 2. Tendina principale: Effetto Liquid Glass (stile Nuvio nativo)
                    item {
                        SettingsCollapsibleSection(
                            title = "Effetto Liquid Glass",
                            description = "Generale, Barra Liquid Glass e Locandine Liquid Glass",
                            expanded = effectSectionExpanded,
                            onToggle = { effectSectionExpanded = !effectSectionExpanded }
                        ) {
                            // Generale (tutte le funzioni tranne Aggiungi contorno)
                            SettingsToggleRow(
                                title = "Generale (tutte le funzioni)",
                                subtitle = "Attiva o disattiva insieme Barra, Locandine, Profondità, Bottoni e Tendine. Disattivando una singola voce, Generale si disattiva automaticamente.",
                                checked = generalAllEnabled,
                                onToggle = {
                                    viewModel.onEvent(LayoutSettingsEvent.SetLiquidGlassGeneralEnabled(!generalAllEnabled))
                                }
                            )

                            SettingsToggleRow(
                                title = "Bottoni Liquid Glass",
                                subtitle = "Effetto Liquid Glass sui pulsanti dell'app (Riproduci, Trailer, Player, Sport, Cerca e Dialog)",
                                checked = uiState.liquidGlassButtonsEnabled,
                                onToggle = {
                                    viewModel.onEvent(LayoutSettingsEvent.SetLiquidGlassButtonsEnabled(!uiState.liquidGlassButtonsEnabled))
                                }
                            )

                            SettingsToggleRow(
                                title = "Tendine Liquid Glass",
                                subtitle = "Effetto Liquid Glass su tendine, filtri Esplora, pannelli e finestre di opzioni",
                                checked = uiState.liquidGlassDropdownsEnabled,
                                onToggle = {
                                    viewModel.onEvent(LayoutSettingsEvent.SetLiquidGlassDropdownsEnabled(!uiState.liquidGlassDropdownsEnabled))
                                }
                            )

                            // Tendina annidata: Barra Liquid Glass
                            SettingsCollapsibleSection(
                                title = "Barra Liquid Glass",
                                description = "Barra laterale, indicatore, opacità e colore del vetro",
                                expanded = barSectionExpanded,
                                onToggle = { barSectionExpanded = !barSectionExpanded }
                            ) {
                                SettingsToggleRow(
                                    title = "Barra Liquid Glass",
                                    subtitle = "Barra laterale sinistra stile Apple TV (disattivala per tornare alla barra classica/moderna)",
                                    checked = uiState.liquidGlassTopBarEnabled,
                                    onToggle = {
                                        viewModel.onEvent(LayoutSettingsEvent.SetLiquidGlassTopBarEnabled(!uiState.liquidGlassTopBarEnabled))
                                    }
                                )

                                SettingsToggleRow(
                                    title = stringResource(R.string.layout_hide_floating_pill),
                                    subtitle = stringResource(R.string.layout_hide_floating_pill_sub),
                                    checked = uiState.sidebarCollapsedByDefault,
                                    onToggle = {
                                        viewModel.onEvent(LayoutSettingsEvent.SetSidebarCollapsed(!uiState.sidebarCollapsedByDefault))
                                    }
                                )

                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    SettingsToggleRow(
                                        title = stringResource(R.string.layout_modern_sidebar_blur),
                                        subtitle = stringResource(R.string.layout_modern_sidebar_blur_sub),
                                        checked = uiState.modernSidebarBlurEnabled,
                                        onToggle = {
                                            viewModel.onEvent(LayoutSettingsEvent.SetModernSidebarBlurEnabled(!uiState.modernSidebarBlurEnabled))
                                        }
                                    )
                                }

                                LiquidGlassOpacityRow(
                                    opacity = uiState.liquidGlassOpacity,
                                    onOpacityChange = { newOpacity ->
                                        viewModel.onEvent(LayoutSettingsEvent.SetLiquidGlassOpacity(newOpacity))
                                    }
                                )

                                LiquidGlassTintRow(
                                    selectedHex = uiState.liquidGlassTintHex,
                                    onSelectHex = { hex ->
                                        viewModel.onEvent(LayoutSettingsEvent.SetLiquidGlassTintHex(hex))
                                    },
                                    onOpenCustomPicker = { showCustomColorDialog = true }
                                )

                                LiquidGlassLivePreviewCard(
                                    opacity = uiState.liquidGlassOpacity,
                                    tintHex = uiState.liquidGlassTintHex,
                                    activeGlassEnabled = activeGlassEnabled
                                )

                                Spacer(modifier = Modifier.height(12.dp))
                            }

                            // Tendina annidata: Locandine Liquid Glass
                            SettingsCollapsibleSection(
                                title = "Locandine Liquid Glass",
                                description = "Stile Apple TV, orientamento orizzontale/verticale, profondità e Top 10",
                                expanded = cardsSectionExpanded,
                                onToggle = { cardsSectionExpanded = !cardsSectionExpanded }
                            ) {
                                SettingsToggleRow(
                                    title = "Scheda locandine Liquid Glass (Stile Apple TV)",
                                    subtitle = "Caroselli in stile Apple TV: ingrandimento fluido al focus e angoli stondati",
                                    checked = uiState.appleTvCardStyleEnabled,
                                    onToggle = {
                                        viewModel.onEvent(LayoutSettingsEvent.SetAppleTvCardStyleEnabled(!uiState.appleTvCardStyleEnabled))
                                    }
                                )

                                SettingsToggleRow(
                                    title = stringResource(R.string.layout_landscape_posters),
                                    subtitle = "Scegli tra locandine orizzontali (16:9) o verticali (2:3) anche con stile Apple TV attivo",
                                    checked = uiState.modernLandscapePostersEnabled,
                                    onToggle = {
                                        viewModel.onEvent(LayoutSettingsEvent.SetModernLandscapePostersEnabled(!uiState.modernLandscapePostersEnabled))
                                    }
                                )

                                SettingsToggleRow(
                                    title = "Profondità Liquid Glass",
                                    subtitle = "Ombra e profondità stile Apple TV sulle locandine. Disattivalo se preferisci locandine piatte.",
                                    checked = uiState.appleTvDepthEnabled,
                                    onToggle = {
                                        viewModel.onEvent(LayoutSettingsEvent.SetAppleTvDepthEnabled(!uiState.appleTvDepthEnabled))
                                    }
                                )

                                SettingsToggleRow(
                                    title = "Top 10 stile Netflix",
                                    subtitle = "Mostra i numeri grandi 1–10 sulle righe Top 10",
                                    checked = uiState.top10NetflixStyleEnabled,
                                    onToggle = {
                                        viewModel.onEvent(LayoutSettingsEvent.SetTop10NetflixStyleEnabled(!uiState.top10NetflixStyleEnabled))
                                    }
                                )
                            }
                        }
                    }

                    // 3. Voce indipendente fuori dalle tendine: Aggiungi contorno
                    item {
                        SettingsToggleRow(
                            title = "Aggiungi contorno",
                            subtitle = "Mostra il contorno colorato del tema al focus su locandine, Cast, Produzione, player e barra laterale Liquid Glass",
                            checked = uiState.appleTvBorderEnabled,
                            onToggle = {
                                viewModel.onEvent(LayoutSettingsEvent.SetAppleTvBorderEnabled(!uiState.appleTvBorderEnabled))
                            }
                        )
                    }
                }
            }
        }
    }

    if (showCustomColorDialog) {
        LiquidGlassCustomColorDialog(
            initialHex = uiState.liquidGlassTintHex ?: "#3B82F6",
            onDismiss = { showCustomColorDialog = false },
            onApply = { hex ->
                viewModel.onEvent(LayoutSettingsEvent.SetLiquidGlassTintHex(hex))
                showCustomColorDialog = false
            }
        )
    }
}

@Composable
private fun LiquidGlassOpacityRow(
    opacity: Float,
    onOpacityChange: (Float) -> Unit
) {
    val percent = ((opacity.coerceIn(0.10f, 0.90f)) * 100f).roundToInt()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Opacizza Liquid Glass",
                    color = NuvioTheme.colors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Regola l'opacità delle bolle e dei pannelli Liquid Glass (${percent}%)",
                    color = NuvioTheme.colors.TextSecondary,
                    fontSize = 12.sp
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassStepIconButton(
                    icon = Icons.Rounded.Remove,
                    contentDescription = "Riduci opacità",
                    onClick = { onOpacityChange((opacity - 0.06f).coerceIn(0.10f, 0.90f)) }
                )
                Text(
                    text = "${percent}%",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                GlassStepIconButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = "Aumenta opacità",
                    onClick = { onOpacityChange((opacity + 0.06f).coerceIn(0.10f, 0.90f)) }
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.12f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction = ((opacity - 0.10f) / 0.80f).coerceIn(0.05f, 1f))
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(NuvioTheme.colors.Secondary)
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GlassStepIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.12f),
            focusedContainerColor = NuvioTheme.colors.Secondary,
            pressedContainerColor = NuvioTheme.colors.SecondaryVariant,
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)), shape = CircleShape),
            focusedBorder = Border(BorderStroke(2.dp, NuvioTheme.colors.FocusRing), shape = CircleShape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        modifier = Modifier.size(36.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun LiquidGlassTintRow(
    selectedHex: String?,
    onSelectHex: (String?) -> Unit,
    onOpenCustomPicker: () -> Unit
) {
    val isCustomSelected = selectedHex != null && liquidGlassTintPresets.none { it.hex.equals(selectedHex, ignoreCase = true) }
    val customColorPreview = remember(selectedHex) {
        selectedHex?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
            ?: Color(0xFF3B82F6)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Text(
                text = "Colora Liquid Glass",
                color = NuvioTheme.colors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Scegli un colore preimpostato o crea il tuo colore personalizzato per la bolla Liquid Glass",
                color = NuvioTheme.colors.TextSecondary,
                fontSize = 12.sp
            )
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)
        ) {
            items(liquidGlassTintPresets) { preset ->
                val selected = (preset.hex == null && selectedHex == null) ||
                    (preset.hex != null && preset.hex.equals(selectedHex, ignoreCase = true))
                TintSwatchChip(
                    label = preset.label,
                    color = preset.previewColor,
                    isSelected = selected,
                    onClick = { onSelectHex(preset.hex) }
                )
            }
            item {
                TintSwatchChip(
                    label = "Crea tu",
                    color = customColorPreview,
                    isSelected = isCustomSelected,
                    isCustomPen = true,
                    onClick = onOpenCustomPicker
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TintSwatchChip(
    label: String,
    color: Color,
    isSelected: Boolean,
    isCustomPen: Boolean = false,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.White.copy(alpha = 0.08f),
            pressedContainerColor = Color.White.copy(alpha = 0.12f),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        modifier = Modifier
            .width(68.dp)
            .onFocusChanged { isFocused = it.isFocused }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(color, CircleShape)
                    .border(
                        width = when {
                            isFocused -> 2.5.dp
                            isSelected -> 2.dp
                            else -> 1.dp
                        },
                        color = when {
                            isFocused -> NuvioTheme.colors.FocusRing
                            isSelected -> Color.White
                            else -> Color.White.copy(alpha = 0.28f)
                        },
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isCustomPen) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Crea colore",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                } else if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = if (color.luminanceCompat() > 0.65f) Color.Black else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = label,
                color = if (isFocused || isSelected) Color.White else NuvioTheme.colors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}

private fun Color.luminanceCompat(): Float =
    0.299f * red + 0.587f * green + 0.114f * blue

@Composable
private fun LiquidGlassLivePreviewCard(
    opacity: Float,
    tintHex: String?,
    activeGlassEnabled: Boolean
) {
    val previewBackdrop = rememberKyantLiquidGlassBackdrop()
    val previewHaze = rememberHazeState()
    val tintColor = remember(tintHex) {
        tintHex?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Anteprima in tempo reale",
            color = NuvioTheme.colors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .recordLiquidGlassBackdrop(previewBackdrop)
                    .hazeSource(previewHaze)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF0EA5E9),
                                Color(0xFF8B5CF6),
                                Color(0xFFEC4899),
                                Color(0xFFF59E0B)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(5) { idx ->
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    listOf(
                                        Color(0xFFFFFFFF).copy(alpha = 0.45f),
                                        Color(0xFF22D3EE).copy(alpha = 0.65f),
                                        Color(0xFFF43F5E).copy(alpha = 0.65f),
                                        Color(0xFFFACC15).copy(alpha = 0.65f),
                                        Color(0xFF34D399).copy(alpha = 0.65f)
                                    )[idx]
                                )
                        )
                    }
                }
            }

            if (activeGlassEnabled) {
                CompositionLocalProvider(
                    LocalLiquidGlassBackdrop provides previewBackdrop,
                    LocalInsideLiquidGlassBackdrop provides false,
                    LocalLiquidGlassHazeState provides previewHaze,
                    LocalLiquidGlassOpacity provides opacity,
                    LocalLiquidGlassTintColor provides tintColor
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .appleLiquidGlassSurface(
                                    shape = CircleShape,
                                    hazeState = previewHaze,
                                    blurEnabled = true,
                                    tintAlpha = 0.36f,
                                    isHighlighted = true
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${(opacity * 100).roundToInt()}%",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .height(58.dp)
                                .width(200.dp)
                                .appleLiquidGlassSurface(
                                    shape = RoundedCornerShape(999.dp),
                                    hazeState = previewHaze,
                                    blurEnabled = true,
                                    tintAlpha = 0.36f,
                                    isHighlighted = false
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Nuvio Glass",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "Attiva Liquid Glass per vedere l'anteprima",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun LiquidGlassCustomColorDialog(
    initialHex: String,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit
) {
    val parsed = remember(initialHex) {
        runCatching { Color(android.graphics.Color.parseColor(initialHex)) }.getOrDefault(Color(0xFF3B82F6))
    }
    var red by remember { mutableFloatStateOf(parsed.red) }
    var green by remember { mutableFloatStateOf(parsed.green) }
    var blue by remember { mutableFloatStateOf(parsed.blue) }
    val currentColor = Color(red = red, green = green, blue = blue, alpha = 1f)
    val hexString = remember(red, green, blue) {
        String.format("#%06X", 0xFFFFFF and currentColor.toArgb())
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = "Crea colore Liquid Glass",
        subtitle = "Regola i canali RGB per personalizzare il colore della bolla ($hexString)",
        width = 440.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(currentColor)
                .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
        )
        ChannelSliderRow("Rosso (R)", red) { red = it }
        ChannelSliderRow("Verde (G)", green) { green = it }
        ChannelSliderRow("Blu (B)", blue) { blue = it }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NuvioDialogActionButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f)
            ) {
                Text("Annulla")
            }
            NuvioDialogActionButton(
                onClick = { onApply(hexString) },
                modifier = Modifier.weight(1f)
            ) {
                Text("Applica")
            }
        }
    }
}

@Composable
private fun ChannelSliderRow(
    label: String,
    value: Float,
    onChange: (Float) -> Unit
) {
    val intVal = (value * 255f).roundToInt().coerceIn(0, 255)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$label: $intVal",
            color = NuvioTheme.colors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassStepIconButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "Riduci $label",
                onClick = { onChange((value - 0.08f).coerceIn(0f, 1f)) }
            )
            GlassStepIconButton(
                icon = Icons.Rounded.Add,
                contentDescription = "Aumenta $label",
                onClick = { onChange((value + 0.08f).coerceIn(0f, 1f)) }
            )
        }
    }
}
