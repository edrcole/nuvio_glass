@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.nuvio.tv.launcher

import android.media.tv.TvInputInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * The menu outside Home: the same icons, on a solid strip that comes down from the top so nothing of
 * the page shows through them. It is not there at all while closed.
 */
@Composable
internal fun LauncherSectionMenu(
    /** 0 closed, 1 open. */
    progress: () -> Float,
    selectedRoute: String?,
    requesters: Map<String, FocusRequester>,
    use24h: Boolean,
    onPick: (LauncherMenuItem) -> Unit,
    onClose: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val choices by LauncherSettings.state.collectAsStateNow()
    val menu = LocalLauncherMenu.current
    var inputsOpen by remember { mutableStateOf<List<TvInputInfo>?>(null) }
    val shortcuts = rememberShortcuts(choices.shortcuts) { inputsOpen = it }
    val page = NuvioTheme.colors.Background

    if (choices.sideMenu) {
        LauncherSideMenu(
            progress = progress, stays = false, menu = menu, shortcuts = shortcuts, currentRoute = selectedRoute,
            itemModifier = { item -> requesters[item.route]?.let { Modifier.focusRequester(it) } ?: Modifier },
            onPick = onPick, onClose = onClose, onFocusChange = onFocusChange, modifier = modifier
        )
        inputsOpen?.let { inputs -> InputsDialog(inputs) { inputsOpen = null } }
        return
    }

    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = progress() }.background(Color.Black.copy(alpha = 0.55f)))
        Box(
            Modifier.fillMaxWidth().graphicsLayer {
                alpha = progress()
                translationY = -24.dp.toPx() * (1f - progress())
            }
        ) {
            // Solid behind the icons, then fading into the page.
            Box(Modifier.fillMaxWidth().height(68.dp).background(page))
            Box(Modifier.padding(top = 68.dp).fillMaxWidth().height(65.dp).background(Brush.verticalGradient(listOf(page, page.copy(alpha = 0f)))))
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .padding(horizontal = 35.dp)
                    .onFocusChanged { onFocusChange(it.hasFocus) }
                    .onPreviewKeyEvent { e ->
                        when (e.key) {
                            Key.DirectionDown -> { if (e.type == KeyEventType.KeyDown) onClose(); true }
                            Key.DirectionUp -> true
                            else -> false
                        }
                    }
                    .focusProperties {
                        onExit = {
                            if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange()
                        }
                    }
                    .focusGroup(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppMark()
                Spacer(Modifier.width(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    menu.forEach { item ->
                        if (item.route == PROFILE_ITEM) return@forEach
                        BarButton(
                            BarItem(item.route, item.label, item.badge, item.icon) { onPick(item) },
                            current = item.route == selectedRoute,
                            modifier = requesters[item.route]?.let { Modifier.focusRequester(it) } ?: Modifier
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { shortcuts.forEach { BarButton(it, current = false) } }
                Spacer(Modifier.width(12.dp))
                LauncherText(rememberClock(use24h), size = 16f, weight = FontWeight.SemiBold)
                menu.firstOrNull { it.route == PROFILE_ITEM }?.let { ProfileButton(it) { onPick(it) } }
            }
        }
    }
    inputsOpen?.let { inputs -> InputsDialog(inputs) { inputsOpen = null } }
}
