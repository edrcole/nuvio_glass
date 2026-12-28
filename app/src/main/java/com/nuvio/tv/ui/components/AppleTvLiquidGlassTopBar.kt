package com.nuvio.tv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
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
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.util.rememberRawSvgPainter
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal val LocalTopBarOwnsFocus = compositionLocalOf { false }

private val LiquidGlassPillShape = RoundedCornerShape(999.dp)
private val LiquidGlassCardShape = RoundedCornerShape(22.dp)
private const val HELD_DPAD_STEP_INTERVAL_MS = 260L
// True Netflix-style settle: only load a section once the cursor pauses on it for 550ms.
private const val ROUTE_SWITCH_SETTLE_DELAY_MS = 550L
private const val FLOATING_LABEL_TIMEOUT_MS = 3000L

@Composable
private fun Modifier.appleLiquidGlass(
    shape: androidx.compose.ui.graphics.Shape,
    hazeState: HazeState?,
    blurEnabled: Boolean,
    tintAlpha: Float = 0.34f,
    isHighlighted: Boolean = false
): Modifier {
    val blurModifier = if (blurEnabled && hazeState != null) {
        Modifier.hazeEffect(state = hazeState) {
            blurRadius = 28.dp
            noiseFactor = 0.025f
            inputScale = HazeInputScale.Fixed(0.66f)
        }
    } else {
        Modifier
    }
    val glassBg = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF343A46).copy(alpha = if (blurEnabled) tintAlpha else 0.78f),
            Color(0xFF151820).copy(alpha = if (blurEnabled) (tintAlpha + 0.18f) else 0.88f)
        )
    )
    val rimBorder = Brush.verticalGradient(
        colors = if (isHighlighted) {
            listOf(
                Color.White.copy(alpha = 0.42f),
                Color.White.copy(alpha = 0.10f),
                Color.White.copy(alpha = 0.24f)
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.05f),
                Color.White.copy(alpha = 0.11f)
            )
        }
    )
    return this
        .shadow(
            elevation = if (isHighlighted) 16.dp else 8.dp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.40f),
            spotColor = Color.Black.copy(alpha = 0.50f)
        )
        .clip(shape)
        .then(blurModifier)
        .background(brush = glassBg, shape = shape)
        .border(width = 0.9.dp, brush = rimBorder, shape = shape)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun AppleTvLiquidGlassTopBar(
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    blurEnabled: Boolean,
    hazeState: HazeState,
    profiles: List<UserProfile>,
    activeProfile: UserProfile?,
    activeProfileAvatarImageUrl: String?,
    tabFocusRequesters: Map<String, FocusRequester>,
    onSelectRoute: (String) -> Unit,
    onSelectProfile: (Int) -> Unit,
    onOpenSignIn: () -> Unit,
    onOpenProfileManager: () -> Unit,
    isSignedIn: Boolean = true,
    onExitApp: () -> Unit,
    onMoveFocusDownToContent: () -> Unit,
    onTopBarFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val navTabs = remember(drawerItems) {
        drawerItems.filter { it.route != Screen.Settings.route && !it.isGroup }
    }
    val settingsItem = remember(drawerItems) {
        drawerItems.firstOrNull { it.route == Screen.Settings.route }
    }

    val profileButtonRequester = remember { FocusRequester() }
    val settingsButtonRequester = remember { FocusRequester() }
    val firstDropdownRequester = remember { FocusRequester() }

    var isProfileMenuOpen by remember { mutableStateOf(false) }
    var isProfileFocused by remember { mutableStateOf(false) }
    var isSettingsFocused by remember { mutableStateOf(false) }
    var focusedTabRoute by remember { mutableStateOf<String?>(null) }
    var lastVisitedTabRoute by remember { mutableStateOf<String?>(null) }
    var lastStepMoveAtMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(selectedDrawerRoute) {
        if (selectedDrawerRoute != null && navTabs.any { it.route == selectedDrawerRoute }) {
            lastVisitedTabRoute = selectedDrawerRoute
        }
    }

    // True Netflix-style settle: only navigate once the cursor stops on a tab for 550ms.
    // Moving quickly across tabs or straight to Profile/Settings cancels this immediately,
    // so intermediate pages are never loaded.
    LaunchedEffect(focusedTabRoute) {
        val target = focusedTabRoute ?: return@LaunchedEffect
        lastVisitedTabRoute = target
        if (target == selectedDrawerRoute) return@LaunchedEffect
        delay(ROUTE_SWITCH_SETTLE_DELAY_MS)
        onSelectRoute(target)
    }

    val density = LocalDensity.current
    val tabBoundsPx = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    val activeBubbleRoute = focusedTabRoute ?: selectedDrawerRoute ?: navTabs.firstOrNull()?.route
    val activeBounds = activeBubbleRoute?.let { tabBoundsPx[it] }

    val bubbleOffsetDp by animateDpAsState(
        targetValue = with(density) { (activeBounds?.first ?: 0f).toDp() },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "liquidBubbleOffset"
    )
    val bubbleWidthDp by animateDpAsState(
        targetValue = with(density) { (activeBounds?.second ?: 0f).toDp() },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "liquidBubbleWidth"
    )

    val profileScale by animateFloatAsState(
        targetValue = if (isProfileFocused || isProfileMenuOpen) 1.08f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "profileScale"
    )
    val centerBarScale by animateFloatAsState(
        targetValue = if (focusedTabRoute != null) 1.035f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "centerBarScale"
    )
    val settingsScale by animateFloatAsState(
        targetValue = if (isSettingsFocused) 1.12f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "settingsScale"
    )

    val returnTabRoute = lastVisitedTabRoute
        ?.takeIf { route -> navTabs.any { it.route == route } }
        ?: selectedDrawerRoute?.takeIf { route -> navTabs.any { it.route == route } }
        ?: navTabs.firstOrNull()?.route

    val focusedTabLabel = remember(focusedTabRoute, isSettingsFocused, navTabs, settingsItem) {
        when {
            focusedTabRoute != null -> navTabs.firstOrNull { it.route == focusedTabRoute }?.label
            isSettingsFocused -> settingsItem?.label
            else -> null
        }
    }

    var showFloatingLabel by remember { mutableStateOf(false) }
    LaunchedEffect(focusedTabLabel) {
        if (focusedTabLabel != null) {
            showFloatingLabel = true
            delay(FLOATING_LABEL_TIMEOUT_MS)
            showFloatingLabel = false
        } else {
            showFloatingLabel = false
        }
    }

    val showCenterBubble = !isProfileFocused && !isProfileMenuOpen && !isSettingsFocused

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 18.dp, start = 36.dp, end = 36.dp)
            .onFocusChanged { state ->
                onTopBarFocusChanged(state.hasFocus)
                if (!state.hasFocus) {
                    focusedTabRoute = null
                }
            }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.Back -> {
                        if (isProfileMenuOpen) {
                            isProfileMenuOpen = false
                            runCatching { profileButtonRequester.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionDown -> {
                        if (!isProfileMenuOpen) {
                            onMoveFocusDownToContent()
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionLeft, Key.DirectionRight -> {
                        if (isProfileMenuOpen) return@onPreviewKeyEvent true
                        val isRepeat = keyEvent.nativeKeyEvent.repeatCount > 0
                        val now = System.currentTimeMillis()
                        if (isRepeat) {
                            if (now - lastStepMoveAtMs < HELD_DPAD_STEP_INTERVAL_MS) {
                                return@onPreviewKeyEvent true
                            }
                            // Stop at Profile on the far left and Settings on the far right,
                            // while allowing held D-pad to reach Profile and Settings smoothly.
                            if (keyEvent.key == Key.DirectionLeft && isProfileFocused) {
                                return@onPreviewKeyEvent true
                            }
                            if (keyEvent.key == Key.DirectionRight && isSettingsFocused) {
                                return@onPreviewKeyEvent true
                            }
                        }
                        lastStepMoveAtMs = now
                        false
                    }
                    else -> false
                }
            }
    ) {
        // TOP-LEFT: Unified Netflix-style Liquid Glass Profile Card
        // - Unfocused: compact 44.dp circle with avatar photo
        // - Focused: expands smoothly to show avatar + profile name + "Cambia profilo"
        // - Clicked: same Liquid Glass container expands downward with profiles, Accedi, Aggiungi, Esci da Nuvio One
        val profileName = activeProfile?.name?.takeIf { it.isNotBlank() } ?: "Profilo"
        val profileColor = activeProfile?.avatarColorHex ?: "#1E88E5"
        val profileContainerShape = if (isProfileMenuOpen) LiquidGlassCardShape else LiquidGlassPillShape

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .zIndex(3f)
                .graphicsLayer {
                    scaleX = profileScale
                    scaleY = profileScale
                }
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
                .appleLiquidGlass(
                    shape = profileContainerShape,
                    hazeState = hazeState,
                    blurEnabled = blurEnabled,
                    tintAlpha = if (isProfileMenuOpen) 0.56f else 0.36f,
                    isHighlighted = isProfileFocused || isProfileMenuOpen
                )
                .padding(4.dp)
                .focusGroup(),
            horizontalAlignment = Alignment.Start
        ) {
            Surface(
                onClick = { if (isSignedIn) isProfileMenuOpen = !isProfileMenuOpen else onOpenSignIn() },
                shape = ClickableSurfaceDefaults.shape(LiquidGlassPillShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    focusedContainerColor = Color.White.copy(alpha = 0.14f),
                    pressedContainerColor = Color.White.copy(alpha = 0.22f)
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                modifier = Modifier
                    .focusRequester(profileButtonRequester)
                    .focusProperties {
                        right = returnTabRoute?.let { tabFocusRequesters[it] } ?: settingsButtonRequester
                    }
                    .onFocusChanged { isProfileFocused = it.hasFocus }
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = if (isProfileFocused || isProfileMenuOpen) 6.dp else 1.dp,
                        vertical = 1.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProfileAvatarCircle(
                        name = profileName,
                        colorHex = profileColor,
                        size = 34.dp,
                        avatarImageUrl = activeProfileAvatarImageUrl
                    )
                    AnimatedVisibility(
                        visible = isProfileFocused || isProfileMenuOpen,
                        enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
                        exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start)
                    ) {
                        Column(
                            modifier = Modifier.padding(start = 8.dp, end = 6.dp)
                        ) {
                            Text(
                                text = profileName,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 130.dp)
                            )
                            Text(
                                text = if (isSignedIn) "Cambia profilo" else "Accedi",
                                color = Color.White.copy(alpha = 0.68f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (isProfileMenuOpen) {
                LaunchedEffect(Unit) {
                    delay(60L)
                    runCatching { firstDropdownRequester.requestFocus() }
                }

                Column(
                    modifier = Modifier
                        .padding(top = 6.dp, start = 2.dp, end = 2.dp, bottom = 2.dp)
                        .widthIn(min = 215.dp, max = 250.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val otherProfiles = profiles.filter { it.id != activeProfile?.id }
                    val canAddMoreProfiles = profiles.size < ProfileManager.MAX_PROFILES

                    otherProfiles.forEachIndexed { idx, profile ->
                        LiquidGlassDropdownItem(
                            onClick = {
                                isProfileMenuOpen = false
                                onSelectProfile(profile.id)
                            },
                            modifier = if (idx == 0) Modifier.focusRequester(firstDropdownRequester) else Modifier
                        ) {
                            ProfileAvatarCircle(
                                name = profile.name,
                                colorHex = profile.avatarColorHex,
                                size = 26.dp,
                                avatarImageUrl = null
                            )
                            Text(
                                text = profile.name,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    LiquidGlassDropdownItem(
                        onClick = {
                            isProfileMenuOpen = false
                            onOpenSignIn()
                        },
                        modifier = if (otherProfiles.isEmpty()) Modifier.focusRequester(firstDropdownRequester) else Modifier
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = "Accedi",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Accedi / Account",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    if (canAddMoreProfiles) {
                        LiquidGlassDropdownItem(
                            onClick = {
                                isProfileMenuOpen = false
                                onOpenProfileManager()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Aggiungi profilo",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Aggiungi profilo",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.14f))
                    )

                    LiquidGlassDropdownItem(
                        onClick = {
                            isProfileMenuOpen = false
                            onExitApp()
                        },
                        focusedBg = Color(0xFFE53935).copy(alpha = 0.35f)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = "Esci da Nuvio One",
                            tint = Color(0xFFFF8A80),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Esci da Nuvio One",
                            color = Color(0xFFFFB4AB),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // CENTER: Fixed-size icon-only Apple TV Liquid Glass Pill + floating label below when focused
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(2f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = centerBarScale
                        scaleY = centerBarScale
                    }
                    .appleLiquidGlass(
                        shape = LiquidGlassPillShape,
                        hazeState = hazeState,
                        blurEnabled = blurEnabled,
                        tintAlpha = 0.34f,
                        isHighlighted = focusedTabRoute != null
                    )
                    .padding(4.dp)
                    .focusGroup()
            ) {
                if (showCenterBubble && activeBounds != null && bubbleWidthDp > 0.dp) {
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(bubbleOffsetDp.toPx().roundToInt(), 0) }
                            .width(bubbleWidthDp)
                            .height(36.dp)
                            .clip(LiquidGlassPillShape)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = if (focusedTabRoute != null) 0.30f else 0.18f),
                                        Color.White.copy(alpha = if (focusedTabRoute != null) 0.14f else 0.08f)
                                    )
                                )
                            )
                            .border(
                                width = 0.8.dp,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = if (focusedTabRoute != null) 0.55f else 0.25f),
                                        Color.White.copy(alpha = 0.08f)
                                    )
                                ),
                                shape = LiquidGlassPillShape
                            )
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    navTabs.forEachIndexed { index, item ->
                        val requester = tabFocusRequesters[item.route] ?: remember(item.route) { FocusRequester() }
                        var isItemFocused by remember(item.route) { mutableStateOf(false) }
                        val isSelected = item.route == selectedDrawerRoute
                        val tabIconColor = when {
                            isItemFocused -> Color.White
                            isSelected -> Color.White.copy(alpha = 0.96f)
                            else -> Color.White.copy(alpha = 0.65f)
                        }

                        Surface(
                            onClick = { onSelectRoute(item.route) },
                            shape = ClickableSurfaceDefaults.shape(LiquidGlassPillShape),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                pressedContainerColor = Color.Transparent
                            ),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                            modifier = Modifier
                                .width(44.dp)
                                .height(36.dp)
                                .onGloballyPositioned { coords ->
                                    tabBoundsPx[item.route] = coords.positionInParent().x to coords.size.width.toFloat()
                                }
                                .focusRequester(requester)
                                .focusProperties {
                                    if (index == 0) left = profileButtonRequester
                                    if (index == navTabs.lastIndex && settingsItem != null) right = settingsButtonRequester
                                }
                                .onFocusChanged { state ->
                                    isItemFocused = state.hasFocus
                                    if (state.hasFocus) {
                                        focusedTabRoute = item.route
                                    } else if (focusedTabRoute == item.route) {
                                        focusedTabRoute = null
                                    }
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(44.dp)
                                    .height(36.dp),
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

            AnimatedVisibility(
                visible = showFloatingLabel && focusedTabLabel != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .appleLiquidGlass(
                            shape = LiquidGlassPillShape,
                            hazeState = hazeState,
                            blurEnabled = blurEnabled,
                            tintAlpha = 0.42f,
                            isHighlighted = false
                        )
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = focusedTabLabel.orEmpty(),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        // TOP-RIGHT: Separate Settings Apple TV Liquid Glass circle
        if (settingsItem != null) {
            val isSettingsSelected = selectedDrawerRoute == Screen.Settings.route
            Surface(
                onClick = { onSelectRoute(Screen.Settings.route) },
                shape = ClickableSurfaceDefaults.shape(CircleShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    pressedContainerColor = Color.Transparent
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .zIndex(2f)
                    .graphicsLayer {
                        scaleX = settingsScale
                        scaleY = settingsScale
                    }
                    .size(44.dp)
                    .appleLiquidGlass(
                        shape = CircleShape,
                        hazeState = hazeState,
                        blurEnabled = blurEnabled,
                        tintAlpha = if (isSettingsSelected) 0.48f else 0.36f,
                        isHighlighted = isSettingsFocused || isSettingsSelected
                    )
                    .focusRequester(settingsButtonRequester)
                    .focusProperties {
                        left = returnTabRoute?.let { tabFocusRequesters[it] } ?: profileButtonRequester
                    }
                    .onFocusChanged { isSettingsFocused = it.hasFocus }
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
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiquidGlassDropdownItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusedBg: Color = Color.White.copy(alpha = 0.22f),
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = focusedBg,
            pressedContainerColor = focusedBg
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}
