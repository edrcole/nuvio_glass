package com.nuvio.tv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.util.rememberRawSvgPainter
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val VerticalGlassPillShape = RoundedCornerShape(999.dp)
private const val HELD_VERTICAL_STEP_MS = 260L
private const val VERTICAL_SETTLE_DELAY_MS = 500L
private const val VERTICAL_LABEL_TIMEOUT_MS = 1000L

val LocalLiquidGlassModeEnabled = androidx.compose.runtime.compositionLocalOf { false }
val LocalLiquidGlassButtonsEnabled = androidx.compose.runtime.compositionLocalOf { false }
val LocalLiquidGlassDropdownsEnabled = androidx.compose.runtime.compositionLocalOf { false }
val LocalLiquidGlassHazeState = androidx.compose.runtime.compositionLocalOf<HazeState?> { null }

@Composable
internal fun Modifier.appleLiquidGlassSurface(
    shape: androidx.compose.ui.graphics.Shape,
    hazeState: HazeState?,
    blurEnabled: Boolean,
    tintAlpha: Float = 0.36f,
    isHighlighted: Boolean = false
): Modifier {
    if (LocalLiquidGlassPremiumEnabled.current && isLiquidGlassPremiumSupported()) {
        return appleLiquidGlassPremiumSurface(
            shape = shape,
            hazeState = hazeState,
            tintAlpha = tintAlpha,
            isHighlighted = isHighlighted
        )
    }
    val blurModifier = if (blurEnabled && hazeState != null) {
        val isLegacyAndroid = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU
        val isPreRenderEffect = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S
        Modifier.hazeEffect(state = hazeState) {
            blurRadius = if (isLegacyAndroid) 12.dp else 24.dp
            noiseFactor = if (isLegacyAndroid) 0f else 0.02f
            inputScale = HazeInputScale.Fixed(
                when {
                    isPreRenderEffect -> 0.25f
                    isLegacyAndroid -> 0.35f
                    else -> 0.55f
                }
            )
        }
    } else {
        Modifier
    }
    val userOpacity = LocalLiquidGlassOpacity.current
    val userTintColor = LocalLiquidGlassTintColor.current
    val opacityScale = (userOpacity / 0.36f).coerceIn(0.25f, 2.4f)
    val effectiveTintAlpha = (tintAlpha * opacityScale).coerceIn(0.12f, 0.92f)
    val topBase = userTintColor?.let { androidx.compose.ui.graphics.lerp(Color(0xFF343A46), it, 0.55f) } ?: Color(0xFF343A46)
    val bottomBase = userTintColor?.let { androidx.compose.ui.graphics.lerp(Color(0xFF151820), it, 0.40f) } ?: Color(0xFF151820)
    val glassBg = Brush.verticalGradient(
        colors = listOf(
            topBase.copy(alpha = if (blurEnabled) effectiveTintAlpha else (effectiveTintAlpha + 0.36f).coerceAtMost(0.92f)),
            bottomBase.copy(alpha = if (blurEnabled) (effectiveTintAlpha + 0.18f).coerceAtMost(0.94f) else (effectiveTintAlpha + 0.48f).coerceAtMost(0.95f))
        )
    )
    val rimBorder = Brush.verticalGradient(
        colors = if (isHighlighted) {
            listOf(
                Color.White.copy(alpha = 0.44f),
                Color.White.copy(alpha = 0.10f),
                Color.White.copy(alpha = 0.24f)
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.05f),
                Color.White.copy(alpha = 0.12f)
            )
        }
    )
    return this
        .shadow(
            elevation = if (isHighlighted) 8.dp else 4.dp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.35f),
            spotColor = Color.Black.copy(alpha = 0.42f)
        )
        .clip(shape)
        .then(blurModifier)
        .background(brush = glassBg, shape = shape)
        .border(width = 0.9.dp, brush = rimBorder, shape = shape)
}

/**
 * Shared Liquid Glass surface for action buttons (Hero detail buttons & Player overlay controls).
 * On Android 14+ (API 34+), adds shadow, inner specular sheen, crisp 0.9.dp rim border, and
 * when [videoActive] is true (playing over a hardware SurfaceView video), adds a subtle frosted
 * dark-glass backing so buttons remain crisp instead of turning into empty transparent outlines.
 * Android < 14 is left unchanged.
 */
@Composable
internal fun Modifier.appleLiquidGlassActionButtonSurface(
    shape: androidx.compose.ui.graphics.Shape,
    hazeState: HazeState?,
    isFocused: Boolean,
    isSelected: Boolean,
    showBorder: Boolean,
    videoActive: Boolean,
    unfocusedAlpha: Float = 0.34f,
    focusedAlpha: Float = 0.50f
): Modifier {
    val highlighted = isFocused || isSelected
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        return this
            .appleLiquidGlassSurface(
                shape = shape,
                hazeState = hazeState,
                blurEnabled = hazeState != null || videoActive,
                tintAlpha = if (highlighted) focusedAlpha else unfocusedAlpha,
                isHighlighted = highlighted
            )
            .then(
                if (showBorder && isFocused) {
                    Modifier.border(
                        APPLE_TV_FOCUS_BORDER_WIDTH,
                        com.nuvio.tv.ui.theme.NuvioTheme.focusRing.brush(),
                        shape
                    )
                } else {
                    Modifier
                }
            )
    }

    val specularSheen = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (highlighted) 0.26f else 0.07f),
            Color.White.copy(alpha = if (highlighted) 0.08f else 0.01f)
        )
    )
    val videoFrostBacking = if (videoActive) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF282D3A).copy(alpha = if (highlighted) 0.56f else 0.42f),
                Color(0xFF13161E).copy(alpha = if (highlighted) 0.66f else 0.52f)
            )
        )
    } else {
        null
    }
    val rimBorder = if (showBorder && isFocused) {
        com.nuvio.tv.ui.theme.NuvioTheme.focusRing.brush()
    } else {
        Brush.verticalGradient(
            colors = if (highlighted) {
                listOf(
                    Color.White.copy(alpha = 0.55f),
                    Color.White.copy(alpha = 0.08f),
                    Color.White.copy(alpha = 0.24f)
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.24f),
                    Color.White.copy(alpha = 0.06f),
                    Color.White.copy(alpha = 0.12f)
                )
            }
        )
    }
    return this
        .shadow(
            elevation = if (highlighted) 12.dp else 5.dp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.38f),
            spotColor = Color.Black.copy(alpha = 0.45f)
        )
        .clip(shape)
        .appleLiquidGlassSurface(
            shape = shape,
            hazeState = hazeState,
            blurEnabled = hazeState != null || videoActive,
            tintAlpha = if (highlighted) focusedAlpha else unfocusedAlpha,
            isHighlighted = highlighted
        )
        .then(
            if (videoFrostBacking != null) {
                Modifier.background(brush = videoFrostBacking, shape = shape)
            } else {
                Modifier
            }
        )
        .background(brush = specularSheen, shape = shape)
        .border(
            width = if (showBorder && isFocused) APPLE_TV_FOCUS_BORDER_WIDTH else 0.9.dp,
            brush = rimBorder,
            shape = shape
        )
}

/**
 * Left vertical 3-part Apple TV Liquid Glass sidebar:
 * 1) Separate Profile pill (expands on focus with name + "Cambia profilo" + 2nd account quick circle; OK opens profile picker)
 * 2) Separate Center Liquid Glass pill with sliding vertical bubble + 500ms settle auto-nav
 * 3) Separate Settings Liquid Glass circle at bottom-left
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun AppleTvLiquidGlassLeftSidebar(
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    lastVisitedTabRoute: String?,
    onLastVisitedTabRouteChange: (String) -> Unit,
    expandProgress: Float,
    isExpanded: Boolean,
    blurEnabled: Boolean,
    hazeState: HazeState,
    pinSearchToTop: Boolean = true,
    profiles: List<UserProfile>,
    activeProfile: UserProfile?,
    activeProfileAvatarImageUrl: String?,
    profileAvatarUrls: Map<Int, String> = emptyMap(),
    drawerItemFocusRequesters: Map<String, FocusRequester>,
    onDrawerItemFocused: (Int) -> Unit,
    onSelectRouteImmediate: (String) -> Unit,
    onSettleRoute: (String) -> Unit,
    onSelectProfile: (Int) -> Unit,
    onOpenProfileManager: () -> Unit,
    isSignedIn: Boolean = true,
    onOpenSignIn: () -> Unit = {},
    onCollapseToContent: () -> Unit,
    onProfileFocusStateChanged: (canMoveRightInsideProfile: Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val pinnedSearchItem = remember(drawerItems, pinSearchToTop) {
        if (pinSearchToTop) drawerItems.firstOrNull { it.route == Screen.Search.route } else null
    }
    val navTabs = remember(drawerItems, pinnedSearchItem) {
        drawerItems.filter {
            it.route != Screen.Settings.route &&
                !it.isGroup &&
                (pinnedSearchItem == null || it.route != Screen.Search.route)
        }
    }
    val settingsItem = remember(drawerItems) {
        drawerItems.firstOrNull { it.route == Screen.Settings.route }
    }

    val profileButtonRequester = remember { FocusRequester() }
    val secondaryProfileRequester = remember { FocusRequester() }
    val pinnedSearchRequester = pinnedSearchItem?.route?.let { drawerItemFocusRequesters[it] } ?: remember { FocusRequester() }
    val settingsRequester = settingsItem?.route?.let { drawerItemFocusRequesters[it] } ?: remember { FocusRequester() }

    var isProfileFocused by remember { mutableStateOf(false) }
    var isSecondaryProfileFocused by remember { mutableStateOf(false) }
    var isPinnedSearchFocused by remember { mutableStateOf(false) }
    var isSettingsFocused by remember { mutableStateOf(false) }
    var focusedTabRoute by remember { mutableStateOf<String?>(null) }
    var lastStepMoveAtMs by remember { mutableLongStateOf(0L) }
    var hasInitializedBubble by remember { mutableStateOf(false) }

    LaunchedEffect(isPinnedSearchFocused, isExpanded) {
        if (!isExpanded || !isPinnedSearchFocused) return@LaunchedEffect
        val target = pinnedSearchItem?.route ?: return@LaunchedEffect
        if (target == selectedDrawerRoute) return@LaunchedEffect
        delay(VERTICAL_SETTLE_DELAY_MS)
        if (isExpanded && isPinnedSearchFocused) {
            onLastVisitedTabRouteChange(target)
            onSettleRoute(target)
        }
    }

    // Return to the currently active/settled section (selectedDrawerRoute), never an intermediate tab passed through!
    val returnTabRoute = selectedDrawerRoute
        ?.takeIf { route -> navTabs.any { it.route == route } }
        ?: lastVisitedTabRoute?.takeIf { route -> navTabs.any { it.route == route } }
        ?: navTabs.firstOrNull()?.route

    LaunchedEffect(selectedDrawerRoute) {
        if (selectedDrawerRoute != null && navTabs.any { it.route == selectedDrawerRoute }) {
            onLastVisitedTabRouteChange(selectedDrawerRoute)
        }
    }

    LaunchedEffect(isExpanded) {
        if (!isExpanded) {
            focusedTabRoute = null
            hasInitializedBubble = false
        }
    }

    // Settle auto-navigation: moving Up/Down fast never loads intermediate pages;
    // stopping for 500ms loads that section while keeping focus in the sidebar.
    LaunchedEffect(focusedTabRoute, isExpanded) {
        if (!isExpanded) return@LaunchedEffect
        val target = focusedTabRoute ?: return@LaunchedEffect
        if (target == selectedDrawerRoute) return@LaunchedEffect
        delay(VERTICAL_SETTLE_DELAY_MS)
        if (isExpanded && focusedTabRoute == target) {
            onLastVisitedTabRouteChange(target)
            onSettleRoute(target)
        }
    }

    val density = LocalDensity.current
    val tabBoundsPx = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    val profileActive = isProfileFocused || isSecondaryProfileFocused
    val tabRoutes = remember(navTabs) { navTabs.mapTo(mutableSetOf()) { it.route } }
    val fallbackTabRoute = lastVisitedTabRoute?.takeIf { it in tabRoutes }
        ?: selectedDrawerRoute?.takeIf { it in tabRoutes }
        ?: navTabs.firstOrNull()?.route
    val activeBubbleRoute = when {
        focusedTabRoute != null && focusedTabRoute in tabRoutes -> focusedTabRoute
        else -> fallbackTabRoute
    }
    var frozenBubbleRoute by remember { mutableStateOf(activeBubbleRoute) }
    LaunchedEffect(isExpanded, selectedDrawerRoute) {
        if (!isExpanded || focusedTabRoute == null) {
            val settled = selectedDrawerRoute?.takeIf { it in tabRoutes } ?: fallbackTabRoute
            if (settled != null) {
                frozenBubbleRoute = settled
            }
        }
    }
    if (!profileActive && !isSettingsFocused && focusedTabRoute != null && focusedTabRoute in tabRoutes) {
        frozenBubbleRoute = focusedTabRoute
    }
    val resolvedBubbleRoute = frozenBubbleRoute ?: activeBubbleRoute
    val activeBounds = resolvedBubbleRoute?.let { tabBoundsPx[it] }

    LaunchedEffect(activeBounds, isExpanded) {
        if (isExpanded && activeBounds != null && !hasInitializedBubble) {
            hasInitializedBubble = true
        }
    }

    val targetOffsetDp = with(density) { (activeBounds?.first ?: 0f).toDp() }
    val targetHeightDp = with(density) { (activeBounds?.second ?: 0f).toDp() }
    val bubbleOffsetDp by animateDpAsState(
        targetValue = targetOffsetDp,
        animationSpec = if (hasInitializedBubble) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            androidx.compose.animation.core.snap()
        },
        label = "verticalLiquidBubbleOffset"
    )
    val bubbleHeightDp by animateDpAsState(
        targetValue = targetHeightDp,
        animationSpec = if (hasInitializedBubble) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            androidx.compose.animation.core.snap()
        },
        label = "verticalLiquidBubbleHeight"
    )

    val profileScale by animateFloatAsState(
        targetValue = if (profileActive) 1.06f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "leftProfileScale"
    )
    val pinnedSearchScale by animateFloatAsState(
        targetValue = if (isPinnedSearchFocused) 1.12f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "leftPinnedSearchScale"
    )
    val centerBarScale by animateFloatAsState(
        targetValue = if (focusedTabRoute != null) 1.035f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "leftCenterScale"
    )
    val settingsScale by animateFloatAsState(
        targetValue = if (isSettingsFocused) 1.12f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "leftSettingsScale"
    )

    val focusedLabel = remember(focusedTabRoute, isSettingsFocused, navTabs, settingsItem) {
        when {
            focusedTabRoute != null -> navTabs.firstOrNull { it.route == focusedTabRoute }?.label
            isSettingsFocused -> settingsItem?.label
            else -> null
        }
    }
    var showFloatingLabel by remember { mutableStateOf(false) }
    LaunchedEffect(focusedLabel) {
        if (focusedLabel != null) {
            showFloatingLabel = true
            delay(VERTICAL_LABEL_TIMEOUT_MS)
            showFloatingLabel = false
        } else {
            showFloatingLabel = false
        }
    }

    val showCenterBubble = !profileActive && !isSettingsFocused
    val bubbleAlpha by animateFloatAsState(
        targetValue = if (showCenterBubble) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "verticalBubbleAlpha"
    )
    val isLegacyAndroid = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU
    val showBorder = LocalAppleTvBorderEnabled.current
    val focusBorderBrush = com.nuvio.tv.ui.theme.NuvioTheme.focusRing.brush()
    val secondaryProfile = remember(profiles, activeProfile) {
        profiles.firstOrNull { it.id != activeProfile?.id }
    }

    LaunchedEffect(isProfileFocused, secondaryProfile) {
        onProfileFocusStateChanged(isProfileFocused && secondaryProfile != null)
    }

    Row(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                alpha = expandProgress
                val s = 0.94f + (0.06f * expandProgress)
                scaleX = s
                scaleY = s
                translationX = -20f * (1f - expandProgress)
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .padding(start = 20.dp, top = 22.dp, bottom = 22.dp)
            .onPreviewKeyEvent { keyEvent ->
                if (!isExpanded || keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.Back -> {
                        // Pressing Back while in the sidebar (e.g. on Profile) closes back to content
                        // instead of exiting the app!
                        onCollapseToContent()
                        true
                    }
                    Key.DirectionUp, Key.DirectionDown -> {
                        if (keyEvent.key == Key.DirectionDown && profileActive) {
                            returnTabRoute?.let { route ->
                                runCatching { drawerItemFocusRequesters[route]?.requestFocus() }
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (keyEvent.key == Key.DirectionUp && isSettingsFocused) {
                            returnTabRoute?.let { route ->
                                runCatching { drawerItemFocusRequesters[route]?.requestFocus() }
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (keyEvent.key == Key.DirectionDown && isSettingsFocused) {
                            return@onPreviewKeyEvent true
                        }
                        val isRepeat = keyEvent.nativeKeyEvent.repeatCount > 0
                        val now = System.currentTimeMillis()
                        if (isRepeat) {
                            if (now - lastStepMoveAtMs < HELD_VERTICAL_STEP_MS) {
                                return@onPreviewKeyEvent true
                            }
                            if (keyEvent.key == Key.DirectionUp && profileActive) {
                                return@onPreviewKeyEvent true
                            }
                            if (keyEvent.key == Key.DirectionDown && isSettingsFocused) {
                                return@onPreviewKeyEvent true
                            }
                        }
                        lastStepMoveAtMs = now
                        false
                    }
                    else -> false
                }
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start
        ) {
            // 1. TOP-LEFT SEPARATE PROFILE PILL (+ PINNED SEARCH CIRCLE BELOW IT)
            // Unfocused: 44.dp circle. Focused: expands to show Name + "Cambia profilo" + 2nd account quick circle!
            // Pressing OK on primary opens Nuvio's Profile Selection screen.
            val profileName = activeProfile?.name?.takeIf { it.isNotBlank() } ?: "Profilo"
            val profileColor = activeProfile?.avatarColorHex ?: "#1E88E5"

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.Start
            ) {
            Box(
                modifier = Modifier
                    .zIndex(3f)
                    .graphicsLayer {
                        scaleX = profileScale
                        scaleY = profileScale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                    .appleLiquidGlassSurface(
                        shape = VerticalGlassPillShape,
                        hazeState = hazeState,
                        blurEnabled = blurEnabled && !isLegacyAndroid,
                        tintAlpha = 0.36f,
                        isHighlighted = profileActive
                    )
                    .then(
                        if (showBorder && profileActive) {
                            Modifier.border(1.2.dp, focusBorderBrush, VerticalGlassPillShape)
                        } else {
                            Modifier
                        }
                    )
            ) {
                val profileBoundsMap = remember { mutableStateMapOf<String, Triple<Float, Float, Float>>() }
                val profileGapPx = with(density) { 4.dp.toPx() }
                val activeProfileKey = when {
                    isSecondaryProfileFocused && secondaryProfile != null -> "secondary"
                    isProfileFocused -> "primary"
                    else -> null
                }
                val activeProfileBounds = activeProfileKey?.let { profileBoundsMap[it] }
                var hasInitProfileBubble by remember { mutableStateOf(false) }
                LaunchedEffect(profileActive, activeProfileBounds) {
                    if (!profileActive) {
                        hasInitProfileBubble = false
                    } else if (activeProfileBounds != null && !hasInitProfileBubble) {
                        hasInitProfileBubble = true
                    }
                }
                val profileBubbleOffsetX by animateDpAsState(
                    targetValue = with(density) { (activeProfileBounds?.first ?: 0f).toDp() },
                    animationSpec = if (hasInitProfileBubble) {
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                    } else {
                        androidx.compose.animation.core.snap()
                    },
                    label = "profileBubbleOffsetX"
                )
                val profileBubbleWidth by animateDpAsState(
                    targetValue = with(density) { (activeProfileBounds?.second ?: 0f).toDp() },
                    animationSpec = if (hasInitProfileBubble) {
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                    } else {
                        androidx.compose.animation.core.snap()
                    },
                    label = "profileBubbleWidth"
                )
                val profileBubbleHeight = 40.dp

                Box(
                    modifier = Modifier
                        .then(
                            if (isLegacyAndroid) {
                                Modifier
                            } else {
                                Modifier.animateContentSize(
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        )
                        .padding(4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (profileActive && activeProfileBounds != null && profileBubbleWidth > 0.dp) {
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(profileBubbleOffsetX.toPx().roundToInt(), 0) }
                                .width(profileBubbleWidth)
                                .height(profileBubbleHeight)
                                .clip(VerticalGlassPillShape)
                                .background(Color(0xFF14161C).copy(alpha = 0.44f))
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.46f),
                                            Color.White.copy(alpha = 0.24f)
                                        )
                                    )
                                )
                                .border(
                                    width = if (showBorder) 1.2.dp else 0.8.dp,
                                    brush = if (showBorder) {
                                        focusBorderBrush
                                    } else {
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color.White.copy(alpha = 0.55f),
                                                Color.White.copy(alpha = 0.10f)
                                            )
                                        )
                                    },
                                    shape = VerticalGlassPillShape
                                )
                        )
                    }
                    Row(
                        modifier = Modifier.focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                Surface(
                    onClick = { if (isSignedIn) onOpenProfileManager() else onOpenSignIn() },
                    shape = ClickableSurfaceDefaults.shape(VerticalGlassPillShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        pressedContainerColor = Color.White.copy(alpha = 0.20f)
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                    modifier = Modifier
                        .height(profileBubbleHeight)
                        .onGloballyPositioned { coords ->
                            profileBoundsMap["primary"] = Triple(
                                0f,
                                coords.size.width.toFloat(),
                                coords.size.height.toFloat()
                            )
                        }
                        .focusRequester(profileButtonRequester)
                        .focusProperties {
                            canFocus = isExpanded
                            down = if (pinnedSearchItem != null) pinnedSearchRequester else (returnTabRoute?.let { drawerItemFocusRequesters[it] } ?: settingsRequester)
                            if (secondaryProfile != null) right = secondaryProfileRequester
                        }
                        .onFocusChanged {
                            isProfileFocused = it.hasFocus
                            if (it.hasFocus) onDrawerItemFocused(drawerItems.size)
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .height(profileBubbleHeight)
                            .padding(horizontal = if (profileActive) 6.dp else 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProfileAvatarCircle(
                            name = profileName,
                            colorHex = profileColor,
                            size = 32.dp,
                            avatarImageUrl = activeProfileAvatarImageUrl
                        )
                        AnimatedVisibility(
                            visible = profileActive,
                            enter = fadeIn(animationSpec = tween(140)),
                            exit = fadeOut(animationSpec = tween(90))
                        ) {
                            Column(
                                modifier = Modifier.padding(start = 8.dp, end = 6.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = profileName,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 120.dp)
                                )
                                Text(
                                    text = if (isSignedIn) "Cambia profilo" else "Accedi",
                                    color = Color.White.copy(alpha = 0.68f),
                                    fontSize = 9.5.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Quick 2nd-account circle right next to the active profile when focused
                if (secondaryProfile != null) {
                    AnimatedVisibility(
                        visible = profileActive,
                        enter = fadeIn(animationSpec = tween(140)),
                        exit = fadeOut(animationSpec = tween(90))
                    ) {
                        Surface(
                            onClick = { onSelectProfile(secondaryProfile.id) },
                            shape = ClickableSurfaceDefaults.shape(VerticalGlassPillShape),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                pressedContainerColor = Color.White.copy(alpha = 0.20f)
                            ),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                            modifier = Modifier
                                .height(profileBubbleHeight)
                                .onGloballyPositioned { coords ->
                                    val primaryWidth = profileBoundsMap["primary"]?.second ?: 0f
                                    profileBoundsMap["secondary"] = Triple(
                                        primaryWidth + profileGapPx,
                                        coords.size.width.toFloat(),
                                        coords.size.height.toFloat()
                                    )
                                }
                                .focusRequester(secondaryProfileRequester)
                                .focusProperties {
                                    canFocus = isExpanded
                                    left = profileButtonRequester
                                    down = if (pinnedSearchItem != null) pinnedSearchRequester else (returnTabRoute?.let { drawerItemFocusRequesters[it] } ?: settingsRequester)
                                }
                                .onFocusChanged { isSecondaryProfileFocused = it.hasFocus }
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(profileBubbleHeight)
                                    .animateContentSize(
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                    .padding(horizontal = if (isSecondaryProfileFocused) 6.dp else 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ProfileAvatarCircle(
                                    name = secondaryProfile.name,
                                    colorHex = secondaryProfile.avatarColorHex,
                                    size = 32.dp,
                                    avatarImageUrl = profileAvatarUrls[secondaryProfile.id]
                                )
                                AnimatedVisibility(
                                    visible = isSecondaryProfileFocused,
                                    enter = fadeIn(animationSpec = tween(140)),
                                    exit = fadeOut(animationSpec = tween(90))
                                ) {
                                    Text(
                                        text = secondaryProfile.name,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .padding(start = 8.dp, end = 6.dp)
                                            .widthIn(max = 100.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
            }
            if (pinnedSearchItem != null) {
                val isSearchSelected = selectedDrawerRoute == Screen.Search.route
                Surface(
                    onClick = { onSelectRouteImmediate(Screen.Search.route) },
                    shape = ClickableSurfaceDefaults.shape(CircleShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        pressedContainerColor = Color.Transparent
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                    modifier = Modifier
                        .zIndex(2f)
                        .graphicsLayer {
                            scaleX = pinnedSearchScale
                            scaleY = pinnedSearchScale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .size(44.dp)
                        .appleLiquidGlassSurface(
                            shape = CircleShape,
                            hazeState = hazeState,
                            blurEnabled = blurEnabled && !isLegacyAndroid,
                            tintAlpha = if (isSearchSelected) 0.48f else 0.36f,
                            isHighlighted = isPinnedSearchFocused || isSearchSelected
                        )
                        .then(
                            if (showBorder && isPinnedSearchFocused) {
                                Modifier.border(1.2.dp, focusBorderBrush, CircleShape)
                            } else {
                                Modifier
                            }
                        )
                        .focusRequester(pinnedSearchRequester)
                        .focusProperties {
                            canFocus = isExpanded
                            up = profileButtonRequester
                            down = returnTabRoute?.let { drawerItemFocusRequesters[it] } ?: settingsRequester
                        }
                        .onFocusChanged { isPinnedSearchFocused = it.hasFocus }
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = pinnedSearchItem.icon ?: Icons.Default.Search,
                            contentDescription = pinnedSearchItem.label,
                            tint = if (isPinnedSearchFocused || isSearchSelected) Color.White else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            }

            // 2. CENTER SEPARATE LIQUID GLASS VERTICAL NAVIGATION PILL
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(vertical = 10.dp)
                    .graphicsLayer {
                        scaleX = centerBarScale
                        scaleY = centerBarScale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .appleLiquidGlassSurface(
                        shape = VerticalGlassPillShape,
                        hazeState = hazeState,
                        blurEnabled = blurEnabled && (!isLegacyAndroid || expandProgress <= 0.01f || expandProgress >= 0.99f),
                        tintAlpha = 0.34f,
                        isHighlighted = false
                    )
                    .then(
                        if (showBorder && focusedTabRoute != null) {
                            Modifier.border(1.2.dp, focusBorderBrush, VerticalGlassPillShape)
                        } else {
                            Modifier
                        }
                    )
                    .padding(4.dp)
                    .verticalScroll(rememberScrollState())
                    .focusGroup()
            ) {
                if (activeBounds != null && bubbleHeightDp > 0.dp) {
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(0, bubbleOffsetDp.toPx().roundToInt()) }
                            .width(40.dp)
                            .height(bubbleHeightDp)
                            .graphicsLayer { alpha = bubbleAlpha }
                            .clip(VerticalGlassPillShape)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = if (focusedTabRoute != null) 0.32f else 0.18f),
                                        Color.White.copy(alpha = if (focusedTabRoute != null) 0.14f else 0.08f)
                                    )
                                )
                            )
                            .border(
                                width = if (showBorder) 1.2.dp else 0.8.dp,
                                brush = if (showBorder) {
                                    focusBorderBrush
                                } else {
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = if (focusedTabRoute != null) 0.55f else 0.25f),
                                            Color.White.copy(alpha = 0.08f)
                                        )
                                    )
                                },
                                shape = VerticalGlassPillShape
                            )
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    navTabs.forEachIndexed { index, item ->
                        val requester = drawerItemFocusRequesters[item.route] ?: remember(item.route) { FocusRequester() }
                        var isItemFocused by remember(item.route) { mutableStateOf(false) }
                        val isSelected = item.route == selectedDrawerRoute
                        val tabIconColor = when {
                            isItemFocused -> Color.White
                            isSelected -> Color.White.copy(alpha = 0.96f)
                            else -> Color.White.copy(alpha = 0.65f)
                        }

                        Surface(
                            onClick = { onSelectRouteImmediate(item.route) },
                            shape = ClickableSurfaceDefaults.shape(VerticalGlassPillShape),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                pressedContainerColor = Color.Transparent
                            ),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                            modifier = Modifier
                                .width(40.dp)
                                .height(40.dp)
                                .onGloballyPositioned { coords ->
                                    tabBoundsPx[item.route] = coords.positionInParent().y to coords.size.height.toFloat()
                                }
                                .focusRequester(requester)
                                .focusProperties {
                                    canFocus = isExpanded
                                    if (index == 0) up = if (pinnedSearchItem != null) pinnedSearchRequester else profileButtonRequester
                                    if (index == navTabs.lastIndex && settingsItem != null) down = settingsRequester
                                }
                                .onFocusChanged { state ->
                                    isItemFocused = state.hasFocus
                                    if (state.hasFocus) {
                                        focusedTabRoute = item.route
                                        val fullIdx = drawerItems.indexOfFirst { it.route == item.route }
                                        if (fullIdx >= 0) onDrawerItemFocused(fullIdx)
                                    } else if (focusedTabRoute == item.route) {
                                        focusedTabRoute = null
                                    }
                                }
                        ) {
                            Box(
                                modifier = Modifier.size(40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val iconRes = item.iconRes
                                val iconVec = item.icon
                                if (iconRes != null) {
                                    Icon(
                                        painter = rememberRawSvgPainter(iconRes),
                                        contentDescription = item.label,
                                        tint = tabIconColor,
                                        modifier = Modifier.size(19.dp)
                                    )
                                } else if (iconVec != null) {
                                    Icon(
                                        imageVector = iconVec,
                                        contentDescription = item.label,
                                        tint = tabIconColor,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. BOTTOM-LEFT SEPARATE SETTINGS LIQUID GLASS CIRCLE
            if (settingsItem != null) {
                val isSettingsSelected = selectedDrawerRoute == Screen.Settings.route
                Surface(
                    onClick = { onSelectRouteImmediate(Screen.Settings.route) },
                    shape = ClickableSurfaceDefaults.shape(CircleShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        pressedContainerColor = Color.Transparent
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                    modifier = Modifier
                        .zIndex(2f)
                        .graphicsLayer {
                            scaleX = settingsScale
                            scaleY = settingsScale
                            transformOrigin = TransformOrigin(0f, 1f)
                        }
                        .size(44.dp)
                        .appleLiquidGlassSurface(
                            shape = CircleShape,
                            hazeState = hazeState,
                            blurEnabled = blurEnabled && !isLegacyAndroid,
                            tintAlpha = if (isSettingsSelected) 0.48f else 0.36f,
                            isHighlighted = isSettingsFocused || isSettingsSelected
                        )
                        .then(
                            if (showBorder && isSettingsFocused) {
                                Modifier.border(1.2.dp, focusBorderBrush, CircleShape)
                            } else {
                                Modifier
                            }
                        )
                        .focusRequester(settingsRequester)
                        .focusProperties {
                            canFocus = isExpanded
                            up = returnTabRoute?.let { drawerItemFocusRequesters[it] } ?: profileButtonRequester
                        }
                        .onFocusChanged {
                            isSettingsFocused = it.hasFocus
                            if (it.hasFocus) {
                                val fullIdx = drawerItems.indexOfFirst { d -> d.route == settingsItem.route }
                                if (fullIdx >= 0) onDrawerItemFocused(fullIdx)
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier.size(44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val settingsIconRes = settingsItem.iconRes
                        if (settingsIconRes != null) {
                            Icon(
                                painter = rememberRawSvgPainter(settingsIconRes),
                                contentDescription = settingsItem.label,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = settingsItem.label,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(1.dp))
            }
        }

        // Subtle floating label to the right of the active icon (3s timeout)
        AnimatedVisibility(
            visible = showFloatingLabel && focusedLabel != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 12.dp)
                    .appleLiquidGlassSurface(
                        shape = VerticalGlassPillShape,
                        hazeState = hazeState,
                        blurEnabled = blurEnabled && !isLegacyAndroid,
                        tintAlpha = 0.44f,
                        isHighlighted = false
                    )
                    .padding(horizontal = 13.dp, vertical = 6.dp)
            ) {
                Text(
                    text = focusedLabel.orEmpty(),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}
