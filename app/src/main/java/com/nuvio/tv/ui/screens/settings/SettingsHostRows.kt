@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)

package com.nuvio.tv.ui.screens.settings

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.liveCorner
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.keepLtr

internal val SettingsRowGap = 5.dp

/** The corner rounding chosen in Layout, used by every box on the page. */
@Composable
internal fun settingsCorner(): Dp = liveCorner().coerceAtMost(20.dp)

@Composable
internal fun ink(share: Float): Color = NuvioTheme.colors.TextPrimary.copy(alpha = share)

/** The highlight: a ring just outside the box, in the theme's own ring colors. */
@Composable
internal fun Modifier.settingsRing(on: Boolean, corner: Dp): Modifier {
    if (!on) return this
    val brush = NuvioTheme.focusRing.border(2.dp).brush
    return drawWithContent {
        drawContent()
        val gap = 2.5.dp.toPx()
        drawRoundRect(
            brush = brush,
            topLeft = Offset(-gap, -gap),
            size = Size(size.width + gap * 2, size.height + gap * 2),
            cornerRadius = CornerRadius(corner.toPx() + gap),
            style = Stroke(2.dp.toPx())
        )
    }
}

@Composable
internal fun SettingsHostHeading(title: String, modifier: Modifier = Modifier) {
    val host = middleSettingsHost()
    Text(
        text = title,
        color = NuvioTheme.colors.TextPrimary,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .graphicsLayer { alpha = if (host?.wide == true) 0.5f else 1f }
            .padding(start = 6.dp, top = 17.dp, bottom = 7.dp)
    )
}

/**
 * One setting in its own box: the name and what it is set to. What it does shows on the right while
 * it is highlighted, or under the name when the row is already on the right side.
 */
@Composable
internal fun SettingsHostRow(
    title: String,
    help: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    checked: Boolean? = null,
    color: Color? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    valueColor: Color? = null,
    titleFontFamily: FontFamily? = null,
    onFocused: () -> Unit = {},
    leading: (@Composable () -> Unit)? = null,
    titleEnd: (@Composable () -> Unit)? = null,
    rowRole: Role = Role.Button,
    below: (@Composable ColumnScope.() -> Unit)? = null
) {
    val host = LocalSettingsHost.current
    val pane = LocalSettingsPane.current
    val section = LocalSettingsSection.current
    val info = remember { SettingsRowInfo() }
    info.title = title
    info.section = section
    val preview = LocalSettingsPreview.current?.invoke(info)
    SideEffect {
        info.help = help
        info.value = value
        info.checked = checked
        info.color = color
        info.enabled = enabled
        info.preview = preview
        info.open = if (checked == null && !value.isNullOrBlank() && enabled) onClick else null
        if (pane == null && host != null && host.wanted == title) host.found = info
    }
    var focused by remember { mutableStateOf(false) }
    val focusedNow by rememberUpdatedState(onFocused)
    DisposableEffect(host, pane) {
        onDispose {
            if (pane != null) { if (pane.focused === info) pane.focused = null }
            else if (host?.focused === info) host.focused = null
        }
    }
    val palette = settingsPalette()
    val corner = settingsCorner()
    val shape = RoundedCornerShape(corner)
    val fade = if (enabled) 1f else 0.4f
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (host != null && pane == null && host.wide && host.opener !== info) 0.5f else 1f }
            .settingsRing(focused, corner)
            .clip(shape)
            .background(if (focused) palette.focus else if (pane != null || host == null) palette.paneRow else palette.row)
            .border(1.dp, palette.edge, shape)
            .focusRequester(info.requester)
            .onFocusChanged { state ->
                val now = state.isFocused
                if (now != focused) {
                    focused = now
                    if (pane != null) {
                        if (now) pane.focused = info
                    } else if (host != null) {
                        if (now) {
                            host.focused = info
                            section?.let { host.sectionId = it }
                        } else if (host.focused === info && host.panes.isEmpty()) host.focused = null
                    }
                    if (now) focusedNow()
                }
            }
            .focusProperties { canFocus = enabled }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = rowRole,
                onClick = { if (enabled) onClick() }
            )
            .semantics {
                if (!enabled) disabled()
                role = rowRole
                if (checked != null) toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
                if (rowRole == Role.RadioButton) this.selected = selected
            }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            leading?.invoke()
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = title,
                        color = ink(fade),
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = titleFontFamily,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge.copy(textDirection = title.contentTextDirection()),
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    titleEnd?.invoke()
                }
                if ((pane != null || host == null) && !help.isNullOrBlank()) Text(
                    text = help,
                    color = ink(0.62f * fade),
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
            if (!value.isNullOrBlank()) Text(
                text = value,
                color = (valueColor ?: ink(0.78f)).let { it.copy(alpha = it.alpha * fade) },
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp)
            )
            if (color != null) Box(
                Modifier.size(20.dp).clip(CircleShape).background(if (color.alpha == 0f) Color.Gray else color)
                    .border(1.dp, ink(0.3f), CircleShape)
            )
            if (checked != null) SettingsSwitch(checked, enabled)
            if (selected) Icon(
                Icons.Default.Check, null, tint = ink(fade), modifier = Modifier.size(16.dp)
            )
        }
        below?.invoke(this)
        info.inline?.invoke()
    }
}

@Composable
internal fun SettingsSwitch(checked: Boolean, enabled: Boolean = true) {
    val fade = if (enabled) 1f else 0.4f
    val colors = NuvioTheme.colors
    Box(
        modifier = Modifier
            .width(38.dp).height(21.dp).clip(CircleShape)
            .background(if (checked) colors.Secondary.copy(alpha = fade) else ink(0.24f * fade))
            .padding(2.5.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(Modifier.size(16.dp).clip(CircleShape).background((if (checked) colors.OnSecondary else Color.White).copy(alpha = fade)))
    }
}

/** The options of a setting, on the right side; the one in use is marked and highlighted first. */
@Composable
internal fun <T> SettingsHostChoices(
    options: List<SettingsPickerOption<T>>,
    selectedValue: T,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val start = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    val first = remember { FocusRequester() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (start - 3).coerceAtLeast(0))
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        state = list,
        contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        itemsIndexed(options, key = { i, o -> "$i-${o.value}" }) { i, o ->
            SettingsHostRow(
                title = o.title,
                help = o.description,
                value = o.trailing,
                selected = o.value == selectedValue,
                titleFontFamily = o.titleFontFamily,
                rowRole = Role.RadioButton,
                onClick = { onOptionSelected(o.value) },
                modifier = if (i == start) Modifier.focusRequester(first) else Modifier
            )
        }
    }
}

@Composable
internal fun <T> SettingsHostMultiChoices(
    options: List<SettingsPickerOption<T>>,
    selectedValues: List<T>,
    onValuesSelected: (List<T>) -> Unit,
    maxSelections: Int?,
    showSelectAll: Boolean,
    modifier: Modifier = Modifier
) {
    val picked = remember(selectedValues) { mutableStateListOf<T>().also { it.addAll(selectedValues) } }
    val start = options.indexOfFirst { it.value in selectedValues }.coerceAtLeast(0)
    val first = remember { FocusRequester() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (start - 3).coerceAtLeast(0))
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsDialogActionRow {
            SettingsDialogActionButton(
                text = stringResource(R.string.action_save),
                onClick = { onValuesSelected(options.map { it.value }.filter { it in picked }) },
                primary = true
            )
            if (showSelectAll) SettingsDialogActionButton(
                text = stringResource(R.string.action_select_all),
                onClick = { picked.clear(); picked.addAll(options.map { it.value }) }
            )
            SettingsDialogActionButton(text = stringResource(R.string.action_clear), onClick = { picked.clear() })
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            state = list,
            contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            itemsIndexed(options, key = { i, o -> "$i-${o.value}" }) { i, o ->
                val on = o.value in picked
                SettingsHostRow(
                    title = o.title,
                    help = o.description,
                    value = o.trailing,
                    checked = on,
                    titleFontFamily = o.titleFontFamily,
                    rowRole = Role.Checkbox,
                    onClick = {
                        if (on) picked.remove(o.value)
                        else if (maxSelections == null || picked.size < maxSelections) picked.add(o.value)
                    },
                    modifier = if (i == start) Modifier.focusRequester(first) else Modifier
                )
            }
        }
    }
}

/** A short list of options, opened right under a row that is already on the right side. */
@Composable
internal fun <T> SettingsInlineChoices(
    row: SettingsRowInfo,
    options: List<SettingsPickerOption<T>>,
    selectedValue: T,
    onOptionSelected: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val host = LocalSettingsHost.current ?: return
    val pickedNow by rememberUpdatedState(onOptionSelected)
    val closeNow by rememberUpdatedState(onDismiss)
    val optionsNow by rememberUpdatedState(options)
    val selectedNow by rememberUpdatedState(selectedValue)
    DisposableEffect(row) {
        val strip: @Composable () -> Unit = {
            val first = remember { FocusRequester() }
            BackHandler { closeNow() }
            LaunchedEffect(Unit) { host.moveWhenReady(first) }
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 13.dp, end = 13.dp, top = 6.dp, bottom = 10.dp)
                    .focusProperties {
                        onExit = { if (!host.moving && requestedFocusDirection.isArrow()) cancelFocusChange() }
                    }
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val start = optionsNow.indexOfFirst { it.value == selectedNow }.coerceAtLeast(0)
                optionsNow.forEachIndexed { i, o ->
                    SettingsPill(
                        label = o.title,
                        selected = o.value == selectedNow,
                        onClick = { pickedNow(o.value) },
                        modifier = if (i == start) Modifier.focusRequester(first) else Modifier
                    )
                }
            }
        }
        row.inline = strip
        onDispose {
            row.inline = null
            host.move(row.requester)
        }
    }
}

/** A small button or option with its own box. */
@Composable
internal fun SettingsPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    primary: Boolean = false,
    pillRole: Role = Role.RadioButton,
    onFocused: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    val palette = settingsPalette()
    val corner = settingsCorner().coerceAtMost(17.dp)
    val shape = RoundedCornerShape(corner)
    val colors = NuvioTheme.colors
    val fade = if (enabled) 1f else 0.4f
    Row(
        modifier = modifier
            .settingsRing(focused, corner)
            .clip(shape)
            .background(if (focused) palette.focus else if (primary || selected) palette.raised else palette.paneRow)
            .border(1.dp, if (selected && !focused) colors.Secondary.copy(alpha = 0.7f) else palette.edge, shape)
            .onFocusChanged { if (it.isFocused != focused) { focused = it.isFocused; if (focused) onFocused() } }
            .clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                enabled = enabled, role = pillRole, onClick = onClick
            )
            .semantics {
                if (pillRole == Role.Checkbox) toggleableState = if (selected) ToggleableState.On else ToggleableState.Off
                else if (pillRole == Role.RadioButton) this.selected = selected
            }
            .heightIn(min = 34.dp)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label, color = ink(fade), fontSize = 13.sp, lineHeight = 17.sp,
            fontWeight = if (primary || selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge.copy(textDirection = label.contentTextDirection())
        )
        if (selected) Icon(Icons.Default.Check, null, tint = ink(1f), modifier = Modifier.size(14.dp))
    }
}

/**
 * A setting with a range. In the middle OK opens the slider on the right; on the right it is changed
 * in place. Left and Right move it and it applies as it moves, OK keeps it, Back puts it back.
 */
@Composable
internal fun SettingsHostSlider(
    title: String,
    help: String?,
    valueText: String,
    share: Float,
    current: Float,
    enabled: Boolean,
    onSet: (Float) -> Unit,
    onLess: () -> Unit,
    onMore: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier
) {
    val inPane = LocalSettingsPane.current != null || LocalSettingsHost.current == null
    var editing by remember { mutableStateOf(false) }
    var before by remember { mutableStateOf(0f) }
    val setNow by rememberUpdatedState(onSet)
    val open = { before = current; editing = true }
    val cancel = { setNow(before); editing = false }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun Modifier.sliderKeys(on: Boolean, stay: Boolean = on): Modifier = onKeyEvent { e ->
        val key = e.nativeKeyEvent
        if (!on || !enabled || key.action != KeyEvent.ACTION_DOWN) return@onKeyEvent false
        when (key.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> { if (rtl) onMore() else onLess(); true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { if (rtl) onLess() else onMore(); true }
            // Stay on the slider while it is being moved.
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> stay
            else -> false
        }
    }
    if (inPane) {
        if (editing) BackHandler { cancel() }
        SettingsHostRow(
            title = title, help = help, value = valueText.keepLtr(), enabled = enabled, onFocused = onFocused,
            onClick = { if (editing) editing = false else open() },
            modifier = modifier.onFocusChanged { if (!it.hasFocus) editing = false }.sliderKeys(editing || LocalSettingsHost.current == null, editing),
            below = {
                SettingsTrack(share, Modifier.padding(start = 13.dp, end = 13.dp, bottom = 11.dp), strong = editing)
            }
        )
        return
    }
    SettingsHostRow(
        title = title, help = help, value = valueText.keepLtr(), enabled = enabled, onFocused = onFocused,
        onClick = open,
        modifier = modifier.onKeyEvent { e ->
            val right = if (rtl) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            if (enabled && e.nativeKeyEvent.keyCode == right && e.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) { open(); true } else false
        }
    )
    if (editing) SettingsPane(title = title, onDismiss = cancel, wide = false, subtitle = help) {
        val slider = remember { FocusRequester() }
        LaunchedEffect(Unit) { slider.requestFocusAfterFrames() }
        val palette = settingsPalette()
        val corner = settingsCorner()
        Column {
            Column(
                Modifier.fillMaxWidth().padding(top = 6.dp)
                    .settingsRing(true, corner)
                    .clip(RoundedCornerShape(corner)).background(palette.focus)
                    .sliderKeys(true)
                    .focusRequester(slider)
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { editing = false }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(valueText.keepLtr(), color = ink(1f), fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
                SettingsTrack(share, strong = true)
            }
            SettingsHostKeys(
                "◀ ▶" to stringResource(R.string.settings_keys_change),
                "OK" to stringResource(R.string.settings_keys_keep),
                stringResource(R.string.settings_keys_back) to stringResource(R.string.settings_keys_undo),
                modifier = Modifier.padding(top = 14.dp)
            )
        }
    }
}

@Composable
private fun SettingsTrack(share: Float, modifier: Modifier = Modifier, strong: Boolean) {
    Box(modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(ink(0.2f))) {
        Box(
            Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).height(7.dp).clip(CircleShape)
                .background(if (strong) NuvioTheme.colors.Secondary else ink(0.62f))
        )
    }
}

/** What the remote's buttons do here, in plain words. */
@Composable
internal fun SettingsHostKeys(vararg keys: Pair<String, String>, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        keys.forEach { (key, does) ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(key, color = ink(0.9f), fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold)
                Text(does, color = ink(0.62f), fontSize = 12.sp, lineHeight = 15.sp)
            }
        }
    }
}
