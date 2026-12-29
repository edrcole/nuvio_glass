package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.LiveLook
import kotlinx.coroutines.delay

/** A strip button's icon. */
internal fun stripIcon(id: String): ImageVector = when (id) {
    "multiview" -> Icons.Default.GridView
    "recordings" -> Icons.Default.RadioButtonChecked
    "builder" -> Icons.Default.AddToQueue
    "options" -> Icons.Default.MoreHoriz
    LiveLook.SEARCH -> Icons.Default.Search
    LiveLook.NOW -> Icons.Default.Schedule
    else -> Icons.Default.Tune
}

internal fun stripLabel(id: String): Int = when (id) {
    "multiview" -> R.string.iptv_gg_multiview
    "recordings" -> R.string.iptv_guide_recordings
    "builder" -> R.string.iptv_gg_builder
    "options" -> R.string.iptv_gg_options
    LiveLook.SEARCH -> R.string.iptv_gg_search
    LiveLook.NOW -> R.string.iptv_gg_jump_now
    else -> R.string.iptv_gg_settings
}

/**
 * The buttons down the left side. The highlighted one opens up to show its name, over whatever is
 * beside it. Up and Down stay on the strip; [onLeft] and [onRight] lead off it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun StageStrip(
    ids: List<String>,
    /** The highlight may come here (the group list is open). */
    active: Boolean,
    /** Each new number brings the highlight here, to the button it was last on. */
    focusTick: Int,
    onPick: (String) -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    modifier: Modifier = Modifier
) {
    val requesters = remember { HashMap<String, FocusRequester>() }
    var last by remember { mutableStateOf<String?>(null) }
    fun focus(id: String?) = requesters[id]?.take() == true
    LaunchedEffect(focusTick) {
        if (focusTick <= 0) return@LaunchedEffect
        for (attempt in 0 until 4) {
            val id = last?.takeIf { it in ids } ?: ids.firstOrNull()
            if (requesters[id] != null && focus(id)) break
            delay(30)
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ids.forEachIndexed { i, id ->
            var focused by remember(id) { mutableStateOf(false) }
            val palette = stagePalette()
            val tints = guideTints(LocalLiveLook.current)
            val clear = !focused && tints.buttons == Color.Transparent
            val cell = liveCellColors(focused, tints.buttons ?: palette.cell)
            val shape = RoundedCornerShape(15.dp)
            val label = stringResource(stripLabel(id))
            Row(
                Modifier.height(30.dp).clip(shape)
                    // Nothing shows through the opened button, whatever the highlight style.
                    .background(if (clear) Color.Transparent else NuvioBackground()).background(cell.background)
                    .border(if (focused) 2.dp else 1.dp, if (focused) cell.border else if (clear) Color.Transparent else palette.edge, shape)
                    .semantics { contentDescription = label }
                    .focusRequester(requesters.getOrPut(id) { FocusRequester() })
                    .focusProperties { canFocus = active }
                    .onFocusChanged { focused = it.isFocused; if (it.isFocused) last = id }
                    .onPreviewKeyEvent { e ->
                        val down = e.type == KeyEventType.KeyDown
                        when (e.key) {
                            Key.DirectionUp -> { if (down) ids.getOrNull(i - 1)?.let(::focus); true }
                            Key.DirectionDown -> { if (down) ids.getOrNull(i + 1)?.let(::focus); true }
                            Key.DirectionLeft -> { if (down && e.nativeKeyEvent.repeatCount == 0) onLeft(); true }
                            Key.DirectionRight -> { if (down) onRight(); true }
                            else -> false
                        }
                    }
                    .combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = { onPick(id) })
                    .padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    stripIcon(id), contentDescription = null, modifier = Modifier.size(16.dp),
                    tint = if (id == "recordings" && recordingNow()) LIVE_RED else tints.textOnButton().takeIf { !focused } ?: focusedTextColor(focused)
                )
                if (focused) LiveText(
                    label, color = focusedTextColor(true), size = 12.sp, weight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 7.dp, end = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun NuvioBackground(): Color = com.nuvio.tv.ui.theme.NuvioTheme.colors.Background

/** Picks a group's icon and color; the guide behind it changes as you go. */
@Composable
internal fun GroupLookDialog(id: String, title: String, look: LiveLook, onChange: (LiveLook) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val usual = usualGroupIcon(id, title)
    val icon = look.groupIcons[id] ?: usual
    val start = remember { icon }
    val color = look.groupColors[id]
    val quiet = com.nuvio.tv.ui.theme.NuvioTheme.colors.TextSecondary
    LiveDialog(onDismiss = onDismiss, width = 440.dp) {
        LiveText(title, size = 20.sp, weight = FontWeight.Bold)
        LiveText(stringResource(R.string.iptv_look_group_icon_color), size = 13.sp, color = quiet)
        Spacer(Modifier.height(12.dp))
        LiveText(stringResource(R.string.iptv_look_icon), size = 12.sp, weight = FontWeight.Bold, color = quiet)
        Spacer(Modifier.height(6.dp))
        LiveLook.ICONS.chunked(7).forEach { line ->
            Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { name ->
                    PickTile(name, name == icon, if (name == start) Modifier.focusRequester(first) else Modifier, {
                        onChange(look.withGroupIcon(id, name.takeIf { it != usual }))
                    }) { focused ->
                        Icon(groupIconOf(name), contentDescription = null, tint = if (focused) focusedTextColor(true) else color?.let(GroupPickColors::get) ?: focusedTextColor(false), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        LiveText(stringResource(R.string.iptv_look_color), size = 12.sp, weight = FontWeight.Bold, color = quiet)
        Spacer(Modifier.height(6.dp))
        (listOf<String?>(null) + LiveLook.COLORS).chunked(7).forEach { line ->
            Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { name ->
                    PickTile(name ?: "none", name == color, Modifier, { onChange(look.withGroupColor(id, name)) }) { focused ->
                        if (name == null) Icon(Icons.Default.Close, contentDescription = null, tint = focusedTextColor(focused), modifier = Modifier.size(16.dp))
                        else Box(Modifier.size(18.dp).clip(CircleShape).background(GroupPickColors.getValue(name)))
                    }
                }
            }
        }
        LiveText(stringResource(R.string.iptv_look_group_note), size = 12.sp, color = quiet, maxLines = 2)
        Spacer(Modifier.height(8.dp))
        MenuItem(stringResource(R.string.iptv_look_group_reset), Modifier.fillMaxWidth()) {
            onChange(look.withGroupIcon(id, null).withGroupColor(id, null))
        }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PickTile(name: String, picked: Boolean, modifier: Modifier, onClick: () -> Unit, content: @Composable (Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val palette = stagePalette()
    val cell = liveCellColors(focused, if (picked) palette.onNow else palette.cell)
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.size(width = 48.dp, height = 40.dp).clip(shape).background(cell.background)
            .border(2.dp, if (focused) cell.border else if (picked) com.nuvio.tv.ui.theme.NuvioTheme.colors.Secondary else palette.edge, shape)
            .semantics { contentDescription = name }
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content(focused)
        if (picked) Icon(
            Icons.Default.Check, contentDescription = null, modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(10.dp),
            tint = focusedTextColor(focused)
        )
    }
}
