@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.ui.theme.NuvioTheme
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt

/**
 * Unified Liquid Glass icon button matching the pinned Search / Settings / Profile buttons
 * in [AppleTvLiquidGlassLeftSidebar]. Scales the whole button on focus instead of scaling inner text.
 */
@Composable
fun LiquidGlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    isSelected: Boolean = false,
    hazeState: HazeState? = LocalLiquidGlassHazeState.current,
    onFocused: (() -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val showBorder = LocalAppleTvBorderEnabled.current
    val focusBorderBrush = NuvioTheme.focusRing.brush()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.10f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "liquidGlassIconScale"
    )

    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .zIndex(if (isFocused) 2f else 1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(size)
            .appleLiquidGlassSurface(
                shape = CircleShape,
                hazeState = hazeState,
                blurEnabled = hazeState != null,
                tintAlpha = if (isSelected) 0.48f else 0.36f,
                isHighlighted = isFocused || isSelected
            )
            .then(
                if (showBorder && isFocused) {
                    Modifier.border(1.2.dp, focusBorderBrush, CircleShape)
                } else {
                    Modifier
                }
            )
            .onFocusChanged {
                isFocused = it.hasFocus
                if (it.hasFocus) onFocused?.invoke()
            }
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (isFocused || isSelected) Color.White else Color.White.copy(alpha = 0.78f),
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Unified Liquid Glass pill button (optional leading icon + label). Scales the whole button
 * uniformly on focus, matching the sidebar / Search button aesthetic.
 */
@Composable
fun LiquidGlassPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isSelected: Boolean = false,
    height: Dp = 44.dp,
    shape: Shape = RoundedCornerShape(999.dp),
    hazeState: HazeState? = LocalLiquidGlassHazeState.current,
    onFocused: (() -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val showBorder = LocalAppleTvBorderEnabled.current
    val focusBorderBrush = NuvioTheme.focusRing.brush()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.07f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "liquidGlassPillBtnScale"
    )

    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .zIndex(if (isFocused) 2f else 1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .height(height)
            .appleLiquidGlassSurface(
                shape = shape,
                hazeState = hazeState,
                blurEnabled = hazeState != null,
                tintAlpha = if (isSelected) 0.48f else 0.36f,
                isHighlighted = isFocused || isSelected
            )
            .then(
                if (showBorder && isFocused) {
                    Modifier.border(1.2.dp, focusBorderBrush, shape)
                } else {
                    Modifier
                }
            )
            .onFocusChanged {
                isFocused = it.hasFocus
                if (it.hasFocus) onFocused?.invoke()
            }
    ) {
        Box(
            modifier = Modifier
                .height(height)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isFocused || isSelected) Color.White else Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = label,
                    color = if (isFocused || isSelected) Color.White else Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    fontWeight = if (isSelected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

data class LiquidGlassTabItem<T>(
    val id: T,
    val label: String,
    val icon: ImageVector? = null
)

/**
 * Unified horizontal Liquid Glass segmented switcher bar, matching the vertical sidebar's
 * glass pill and smooth spring-animated inner bubble indicator.
 */
@Composable
fun <T> LiquidGlassSegmentedBar(
    items: List<LiquidGlassTabItem<T>>,
    selectedId: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    itemFocusRequesters: Map<T, FocusRequester> = emptyMap(),
    onItemFocused: ((T) -> Unit)? = null,
    height: Dp = 44.dp,
    hazeState: HazeState? = LocalLiquidGlassHazeState.current
) {
    val pillShape = RoundedCornerShape(999.dp)
    val density = LocalDensity.current
    val showBorder = LocalAppleTvBorderEnabled.current
    val focusBorderBrush = NuvioTheme.focusRing.brush()

    val itemBoundsPx = remember(items.map { it.id }) { mutableStateMapOf<T, Pair<Float, Float>>() }
    var focusedId by remember { mutableStateOf<T?>(null) }
    val activeId = focusedId ?: selectedId
    val activeBounds = itemBoundsPx[activeId]

    var hasInitBubble by remember { mutableStateOf(false) }
    LaunchedEffect(activeBounds) {
        if (activeBounds != null && !hasInitBubble) {
            hasInitBubble = true
        }
    }

    val bubbleOffsetXDp by animateDpAsState(
        targetValue = with(density) { (activeBounds?.first ?: 0f).toDp() },
        animationSpec = if (hasInitBubble) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            snap()
        },
        label = "segmentedGlassBubbleX"
    )
    val bubbleWidthDp by animateDpAsState(
        targetValue = with(density) { (activeBounds?.second ?: 0f).toDp() },
        animationSpec = if (hasInitBubble) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            snap()
        },
        label = "segmentedGlassBubbleW"
    )

    val barScale by animateFloatAsState(
        targetValue = if (focusedId != null) 1.02f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "segmentedGlassBarScale"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = barScale
                scaleY = barScale
            }
            .appleLiquidGlassSurface(
                shape = pillShape,
                hazeState = hazeState,
                blurEnabled = hazeState != null,
                tintAlpha = 0.34f,
                isHighlighted = focusedId != null
            )
            .then(
                if (showBorder && focusedId != null) {
                    Modifier.border(1.2.dp, focusBorderBrush, pillShape)
                } else {
                    Modifier
                }
            )
            .padding(4.dp)
            .focusGroup()
    ) {
        if (activeBounds != null && bubbleWidthDp > 0.dp) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(bubbleOffsetXDp.toPx().roundToInt(), 0) }
                    .width(bubbleWidthDp)
                    .height(height - 8.dp)
                    .clip(pillShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (focusedId != null) 0.32f else 0.18f),
                                Color.White.copy(alpha = if (focusedId != null) 0.14f else 0.08f)
                            )
                        )
                    )
                    .border(
                        width = if (showBorder && focusedId != null) 1.2.dp else 0.8.dp,
                        brush = if (showBorder && focusedId != null) {
                            focusBorderBrush
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (focusedId != null) 0.55f else 0.25f),
                                    Color.White.copy(alpha = 0.08f)
                                )
                            )
                        },
                        shape = pillShape
                    )
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items.forEach { item ->
                val isSelected = item.id == selectedId
                val isItemFocused = focusedId == item.id
                val contentColor = when {
                    isItemFocused -> Color.White
                    isSelected -> Color.White.copy(alpha = 0.96f)
                    else -> Color.White.copy(alpha = 0.68f)
                }
                val requester = itemFocusRequesters[item.id]

                Surface(
                    onClick = { onSelect(item.id) },
                    shape = ClickableSurfaceDefaults.shape(pillShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        pressedContainerColor = Color.Transparent
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                    modifier = Modifier
                        .height(height - 8.dp)
                        .onGloballyPositioned { coords ->
                            itemBoundsPx[item.id] = coords.positionInParent().x to coords.size.width.toFloat()
                        }
                        .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
                        .onFocusChanged { state ->
                            if (state.hasFocus) {
                                focusedId = item.id
                                onItemFocused?.invoke(item.id)
                            } else if (focusedId == item.id) {
                                focusedId = null
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .height(height - 8.dp)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (item.icon != null) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = item.label,
                            color = contentColor,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected || isItemFocused) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Unified rounded Liquid Glass dropdown trigger button matching Discover's filter pickers.
 */
@Composable
fun LiquidGlassDropdownTrigger(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalLiquidGlassHazeState.current
) {
    var isFocused by remember { mutableStateOf(false) }
    val showBorder = LocalAppleTvBorderEnabled.current
    val focusBorderBrush = NuvioTheme.focusRing.brush()
    val shape = RoundedCornerShape(999.dp)
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "dropdownTriggerScale"
    )

    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .height(48.dp)
            .appleLiquidGlassSurface(
                shape = shape,
                hazeState = hazeState,
                blurEnabled = hazeState != null,
                tintAlpha = 0.36f,
                isHighlighted = isFocused
            )
            .then(
                if (showBorder && isFocused) {
                    Modifier.border(1.2.dp, focusBorderBrush, shape)
                } else {
                    Modifier
                }
            )
            .onFocusChanged { isFocused = it.hasFocus }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

data class LiquidGlassOption<T>(
    val label: String,
    val value: T
)

/**
 * Unified rounded Liquid Glass dropdown popup window matching Discover's overlay picker
 * (`RoundedCornerShape(22.dp)`, smooth spring-animated inner bubble, and Back handling).
 */
@Composable
fun <T> LiquidGlassDropdownOverlay(
    options: List<LiquidGlassOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    minWidth: Dp = 240.dp,
    maxWidth: Dp = 360.dp,
    hazeState: HazeState? = LocalLiquidGlassHazeState.current
) {
    val density = LocalDensity.current
    val showBorder = LocalAppleTvBorderEnabled.current
    val focusBorderBrush = NuvioTheme.focusRing.brush()
    val optionBoundsPx = remember(options.map { it.value }) { mutableStateMapOf<T, Pair<Float, Float>>() }
    var focusedValue by remember { mutableStateOf<T?>(null) }
    val activeValue = focusedValue ?: selectedValue
    val activeBounds = optionBoundsPx[activeValue]
    val focusRequesters = remember(options.map { it.value }) {
        options.associate { it.value to FocusRequester() }
    }

    LaunchedEffect(Unit) {
        val target = focusRequesters[selectedValue] ?: focusRequesters.values.firstOrNull()
        runCatching { target?.requestFocus() }
    }

    var hasInitBubble by remember { mutableStateOf(false) }
    LaunchedEffect(activeBounds) {
        if (activeBounds != null && !hasInitBubble) {
            hasInitBubble = true
        }
    }

    val bubbleOffsetY by animateDpAsState(
        targetValue = with(density) { (activeBounds?.first ?: 0f).toDp() },
        animationSpec = if (hasInitBubble) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            snap()
        },
        label = "liquidDropdownBubbleY"
    )
    val bubbleHeight by animateDpAsState(
        targetValue = with(density) { (activeBounds?.second ?: 0f).toDp() },
        animationSpec = if (hasInitBubble) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            snap()
        },
        label = "liquidDropdownBubbleH"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.50f))
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action == android.view.KeyEvent.ACTION_UP &&
                    event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_BACK
                ) {
                    onDismiss()
                    true
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        val windowShape = RoundedCornerShape(22.dp)
        Box(
            modifier = Modifier
                .widthIn(min = minWidth, max = maxWidth)
                .heightIn(max = 360.dp)
                .appleLiquidGlassSurface(
                    shape = windowShape,
                    hazeState = hazeState,
                    blurEnabled = hazeState != null,
                    tintAlpha = 0.42f,
                    isHighlighted = true
                )
                .background(Color.Black.copy(alpha = 0.48f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .verticalScroll(rememberScrollState())
                .padding(vertical = 10.dp, horizontal = 8.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (activeBounds != null && bubbleHeight > 0.dp) {
                    val pillShape = RoundedCornerShape(999.dp)
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(0, bubbleOffsetY.toPx().roundToInt()) }
                            .fillMaxWidth()
                            .height(bubbleHeight)
                            .clip(pillShape)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = if (focusedValue != null) 0.30f else 0.16f),
                                        Color.White.copy(alpha = if (focusedValue != null) 0.14f else 0.08f)
                                    )
                                )
                            )
                            .border(
                                width = if (showBorder && focusedValue != null) 1.2.dp else 0.8.dp,
                                brush = if (showBorder && focusedValue != null) {
                                    focusBorderBrush
                                } else {
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = if (focusedValue != null) 0.55f else 0.25f),
                                            Color.White.copy(alpha = 0.08f)
                                        )
                                    )
                                },
                                shape = pillShape
                            )
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    options.forEach { option ->
                        val isSelected = option.value == selectedValue
                        val requester = focusRequesters[option.value]
                        Surface(
                            onClick = { onSelect(option.value) },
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
                                .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
                                .onFocusChanged { state ->
                                    if (state.hasFocus) {
                                        focusedValue = option.value
                                    } else if (focusedValue == option.value) {
                                        focusedValue = null
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = option.label,
                                    color = if (isSelected || focusedValue == option.value) Color.White else Color.White.copy(alpha = 0.80f),
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isSelected) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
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
