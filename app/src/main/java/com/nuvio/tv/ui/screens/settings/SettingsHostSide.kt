@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)

package com.nuvio.tv.ui.screens.settings

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.keepLtr
import kotlinx.coroutines.launch

internal const val SETTINGS_SLIDE_MS = 260

/** How far the page has moved over for something wide on the right, from 0 to 1. */
@Composable
internal fun settingsWideShare(host: SettingsHostState): androidx.compose.runtime.State<Float> = animateFloatAsState(
    if (host.wide) 1f else 0f, tween(SETTINGS_SLIDE_MS, easing = FastOutSlowInEasing), label = "settingsWide"
)

/** The right side while nothing is open there: what the highlighted setting does, and how it looks. */
@Composable
internal fun SettingsExplain(host: SettingsHostState, pageTitle: String, pageHelp: String, modifier: Modifier = Modifier) {
    val back = stringResource(R.string.settings_keys_back)
    val open = stringResource(R.string.settings_keys_open)
    Column(modifier) {
        when (host.zone) {
            SettingsZone.PAGES -> {
                SideTitle(pageTitle)
                SideText(pageHelp)
                SettingsHostKeys("OK" to open, back to stringResource(R.string.settings_keys_menu), modifier = Modifier.padding(top = 16.dp))
            }
            SettingsZone.SECTIONS -> {
                val section = host.sections.firstOrNull { it.id == host.sectionId }
                SideTitle(section?.title ?: pageTitle)
                section?.help?.let { SideText(it) }
                SettingsHostKeys("OK" to open, back to stringResource(R.string.settings_keys_pages), modifier = Modifier.padding(top = 16.dp))
            }
            SettingsZone.ROWS, SettingsZone.FIND -> {
                val row = host.focused
                val toLeft = stringResource(if (host.sections.size > 1) R.string.settings_keys_sections else R.string.settings_keys_pages)
                if (row == null) {
                    val section = host.sections.firstOrNull { it.id == host.sectionId }
                    SideTitle(section?.title ?: pageTitle)
                    (section?.help ?: pageHelp).let { SideText(it) }
                    SettingsHostKeys(back to toLeft, modifier = Modifier.padding(top = 16.dp))
                } else {
                    row.preview?.let { SettingsPreviewFrame(it) }
                    SideTitle(row.title)
                    row.help?.takeIf { it.isNotBlank() }?.let { SideText(it) }
                    val value = row.value
                    if (!value.isNullOrBlank()) Text(
                        text = stringResource(R.string.settings_now, value.keepLtr()),
                        color = ink(1f), fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp)
                    )
                    SettingsHostKeys(
                        "OK" to stringResource(
                            when (row.checked) {
                                true -> R.string.settings_keys_turn_off
                                false -> R.string.settings_keys_turn_on
                                null -> if (value.isNullOrBlank()) R.string.settings_keys_open else R.string.settings_keys_change
                            }
                        ),
                        back to toLeft,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SideTitle(text: String) = Text(
    text = text, color = ink(1f), fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold,
    maxLines = 3, overflow = TextOverflow.Ellipsis,
    style = MaterialTheme.typography.titleMedium.copy(textDirection = text.contentTextDirection())
)

@Composable
private fun SideText(text: String) = Text(
    text = text, color = ink(0.78f), fontSize = 13.sp, lineHeight = 18.5.sp,
    maxLines = 14, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)
)

@Composable
internal fun SettingsPreviewFrame(preview: SettingsPreview, modifier: Modifier = Modifier) {
    val palette = settingsPalette()
    val shape = RoundedCornerShape(settingsCorner())
    Box(
        modifier.padding(bottom = 13.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(shape)
            .background(palette.row).border(1.dp, palette.edge, shape),
        contentAlignment = Alignment.Center
    ) { preview() }
}

/**
 * Everything open on the right. All of it stays in place while something opens on top of it, since
 * what opens belongs to what is below; only the top one shows and takes the remote.
 */
@Composable
internal fun SettingsPanes(host: SettingsHostState, unit: Dp) {
    val scope = rememberCoroutineScope()
    val wide = host.wide
    val share by settingsWideShare(host)
    val palette = settingsPalette()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    // Back to where it was opened from.
    LaunchedEffect(host.returning) {
        val closed = host.returning ?: return@LaunchedEffect
        val under = host.panes.lastOrNull()
        repeat(24) { round ->
            // Something may have put the highlight where it belongs already, or opened the next step.
            if (host.panes.lastOrNull() !== under) return@LaunchedEffect
            val group = under?.group ?: host.rows
            val inPlace = if (under != null) under.hasFocus else host.focused != null && host.rowsHaveFocus
            if (inPlace) { host.returning = null; return@LaunchedEffect }
            val back = closed.opener
            val done = when {
                back != null && round < 16 -> host.move(back.requester)
                closed.saved && round < 16 -> {
                    host.moving = true
                    try { runCatching { group.restoreFocusedChild() }.getOrDefault(false) } finally { host.moving = false }
                }
                else -> host.move(group)
            }
            if (done) { host.returning = null; return@LaunchedEffect }
            withFrameNanos { }
        }
        host.returning = null
    }

    if (host.panes.isEmpty()) return
    val left = if (wide) unit * 1006f else unit * 1328f
    val size = if (wide) unit * 914f else unit * 536f
    Box(
        Modifier
            .offset(x = left)
            .width(size)
            .fillMaxHeight()
            .graphicsLayer {
                if (wide) {
                    alpha = (share * 1.6f).coerceAtMost(1f)
                    translationX = (1f - share) * this.size.width * 0.35f * (if (rtl) -1f else 1f)
                }
            }
            .then(if (wide) Modifier.background(palette.pane) else Modifier)
    ) {
        host.panes.toList().forEach { entry ->
            key(entry) {
                val top = host.panes.lastOrNull() === entry
                SettingsPaneBox(host, entry, top, wide, rtl) { scope.launch { it() } }
            }
        }
    }
}

@Composable
private fun SettingsPaneBox(
    host: SettingsHostState, entry: SettingsPaneEntry, top: Boolean, wide: Boolean, rtl: Boolean, launch: (suspend () -> Unit) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val palette = settingsPalette()
    BackHandler(enabled = top) { entry.onDismiss() }
    LaunchedEffect(entry) {
        // What it opens usually takes the highlight itself; if it doesn't, start at the top.
        repeat(8) { withFrameNanos { } }
        repeat(30) {
            if (entry.hasFocus || host.panes.lastOrNull() !== entry) return@LaunchedEffect
            if (host.move(entry.group)) return@LaunchedEffect
            withFrameNanos { }
        }
    }
    // Something wide shows its own picture.
    val preview = entry.opener?.preview?.takeIf { !wide && entry === host.panes.firstOrNull() && !entry.bare }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = if (top) 1f else 0f }
            .then(
                when {
                    entry.bare -> Modifier
                    wide -> Modifier.padding(start = 25.dp, end = 20.dp, top = 23.dp, bottom = 16.dp)
                    else -> Modifier.padding(top = 25.dp, bottom = 16.dp)
                }
            )
            .onFocusChanged { entry.hasFocus = it.hasFocus }
            .onPreviewKeyEvent { e -> !top && e.nativeKeyEvent.keyCode != KeyEvent.KEYCODE_BACK }
            .onKeyEvent { e ->
                val key = e.nativeKeyEvent
                val leftKey = if (rtl) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                if (key.action != KeyEvent.ACTION_DOWN || key.keyCode != leftKey) return@onKeyEvent false
                host.stopped = false
                val moved = focusManager.moveFocus(if (rtl) FocusDirection.Right else FocusDirection.Left)
                if ((host.stopped || !moved) && key.repeatCount == 0) launch { entry.onDismiss() }
                true
            }
            .focusRequester(entry.group)
            .focusProperties {
                onEnter = { if (host.panes.lastOrNull() !== entry) cancelFocusChange() }
                onExit = {
                    if (!host.moving && requestedFocusDirection.isArrow()) { host.stopped = true; cancelFocusChange() }
                }
            }
            .focusGroup()
    ) {
        if (preview != null) SettingsPreviewFrame(preview)
        if (!entry.bare && entry.title.isNotBlank()) Text(
            text = entry.title, color = ink(1f),
            fontSize = if (wide) 20.sp else 17.sp,
            lineHeight = if (wide) 25.sp else 22.sp,
            fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium.copy(textDirection = entry.title.contentTextDirection())
        )
        val subtitle = entry.subtitle ?: entry.opener?.help?.takeIf { !wide }
        if (!entry.bare && !subtitle.isNullOrBlank()) Text(
            text = subtitle, color = ink(0.78f), fontSize = 12.5.sp, lineHeight = 17.sp,
            maxLines = 10, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp)
        )
        Box(Modifier.fillMaxWidth().weight(1f).padding(top = if (entry.bare) 0.dp else 10.dp)) {
            val locals = entry.locals
            val body: @Composable () -> Unit = {
                CompositionLocalProvider(
                    LocalSettingsHost provides host,
                    LocalSettingsPane provides entry,
                    LocalSettingsAutoSections provides null,
                    LocalSettingsSection provides null,
                    LocalSettingsPreview provides null,
                    LocalBringIntoViewSpec provides SettingsScrollSpec,
                    androidx.tv.material3.LocalContentColor provides ink(1f),
                    content = entry.content
                )
            }
            if (locals != null) CompositionLocalProvider(locals, body) else body()
        }
    }
}
