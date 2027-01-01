@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.nuvio.tv.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.theme.NuvioTheme

/** Where Home's rows start while the icons stay at the left. */
internal val SIDE_MENU_ROW_START = 67.dp

private val STRIP = 68.dp
private val FADE = 75.dp

/** How tall each icon's place is, so all of them fit however many pages the menu has. */
internal fun sideMenuStep(available: Dp, count: Int): Dp = (available / count.coerceAtLeast(1)).coerceAtMost(32.5.dp)

/**
 * The menu down the left side: the same icons as at the top. While it is in use a solid strip comes in
 * behind it, so nothing of the page shows through.
 */
@Composable
internal fun LauncherSideMenu(
    /** 0 resting, 1 in use. */
    progress: () -> Float,
    /** The icons are there while the menu rests, too. */
    stays: Boolean,
    menu: List<LauncherMenuItem>,
    shortcuts: List<BarItem>,
    currentRoute: String?,
    itemModifier: (LauncherMenuItem) -> Modifier,
    onPick: (LauncherMenuItem) -> Unit,
    onClose: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Left from the page asks for the menu here; null where only a request can bring the highlight. */
    onEnterFromPage: (() -> Unit)? = null
) {
    val page = NuvioTheme.colors.Background
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = progress() }.background(Color.Black.copy(alpha = 0.55f)))
        Box(
            Modifier.width(STRIP + FADE).fillMaxHeight()
                .graphicsLayer { alpha = if (progress() > 0f) 1f else 0f; translationX = -size.width * (1f - progress()) }
                .background(Brush.horizontalGradient(0f to page, (STRIP + FADE * 0.42f) / (STRIP + FADE) to page, 1f to page.copy(alpha = 0f)))
        )
        Column(
            Modifier
                .fillMaxHeight()
                .graphicsLayer {
                    if (!stays) { alpha = progress(); translationX = -STRIP.toPx() * (1f - progress()) }
                }
                .padding(start = 20.dp, top = 19.dp, bottom = 14.dp)
                .onFocusChanged { onFocusChange(it.hasFocus) }
                .onPreviewKeyEvent { e ->
                    when (e.key) {
                        Key.DirectionRight -> { if (e.type == KeyEventType.KeyDown) onClose(); true }
                        Key.DirectionLeft -> true
                        else -> false
                    }
                }
                .focusProperties {
                    onEnter = {
                        when (requestedFocusDirection) {
                            FocusDirection.Left -> if (onEnterFromPage != null) onEnterFromPage() else cancelFocusChange()
                            FocusDirection.Right, FocusDirection.Up, FocusDirection.Down -> cancelFocusChange()
                            else -> Unit
                        }
                    }
                    onExit = {
                        if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) cancelFocusChange()
                    }
                }
                .focusGroup()
        ) {
            AppMark()
            Spacer(Modifier.height(7.dp))
            BoxWithConstraints(Modifier.weight(1f)) {
                val step = sideMenuStep(maxHeight - if (shortcuts.isEmpty()) 0.dp else 8.dp, menu.size + shortcuts.size)
                Column(Modifier.fillMaxHeight()) {
                    menu.forEach { item ->
                        Box(Modifier.height(step), contentAlignment = Alignment.CenterStart) {
                            BarButton(
                                BarItem(item.route, item.label, item.badge, item.icon) { onPick(item) },
                                current = item.route == currentRoute, modifier = itemModifier(item), height = (step - 2.dp).coerceAtMost(30.dp)
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    shortcuts.forEach {
                        Box(Modifier.height(step), contentAlignment = Alignment.CenterStart) {
                            BarButton(it, current = false, height = (step - 2.dp).coerceAtMost(30.dp))
                        }
                    }
                }
            }
        }
    }
}
