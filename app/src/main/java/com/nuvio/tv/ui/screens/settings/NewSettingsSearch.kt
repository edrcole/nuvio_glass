@file:OptIn(ExperimentalComposeUiApi::class)

package com.nuvio.tv.ui.screens.settings

import android.content.Context
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.util.uiText
import kotlinx.coroutines.launch

/** What the search opens: a page, one of its sections, or one setting. */
internal data class SettingsFound(val page: SettingsCategory, val section: String?, val rowTitle: String?, val within: String? = null)

private class SettingsHit(val found: SettingsFound, val title: String, val where: String, val help: String?) {
    val name = title.lowercase()
    val more = (help.orEmpty() + " " + where).lowercase()
}

/** Best first: names that start with it, names with a word that does, names with it inside, then what they do. */
private fun List<SettingsHit>.matching(query: String): List<SettingsHit> {
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    val whole = words.joinToString(" ")
    return mapNotNull { hit ->
        if (words.any { it !in hit.name && it !in hit.more }) return@mapNotNull null
        val rank = when {
            hit.name.startsWith(whole) -> 0
            words.all { w -> hit.name.split(' ').any { it.startsWith(w) } } -> 1
            words.all { it in hit.name } -> 2
            words.any { it in hit.name } -> 3
            else -> 4
        }
        rank to hit
    }.sortedBy { it.first }.map { it.second }.take(80)
}

private fun Context.textOf(text: Any?): String? = when (text) {
    is Int -> getString(text)
    is String -> text
    else -> null
}

private const val LETTERS = "abcdefghijklmnopqrstuvwxyz0123456789"
private const val ACROSS = 6

/** Search over every setting: letters on the left, what matches on the right. */
@Composable
internal fun SettingsFind(
    host: SettingsHostState, pages: List<SettingsSectionSpec>, unit: Dp,
    onOpen: (SettingsFound) -> Unit, onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val all = remember(pages.map { it.category }) {
        val names = pages.associate { it.category to it.title }
        pages.map { SettingsHit(SettingsFound(it.category, null, null), it.title, context.getString(R.string.nav_settings), null) } +
            settingsEntries.mapNotNull { e ->
                val page = names[e.page] ?: return@mapNotNull null
                val title = context.textOf(e.title) ?: return@mapNotNull null
                val section = context.textOf(e.section)
                SettingsHit(
                    SettingsFound(e.page, section, title, context.textOf(e.within)), title,
                    if (section == null || section == page) page else "$page · $section",
                    // Texts with a gap in them are filled in on the page itself.
                    context.textOf(e.help)?.takeIf { '%' !in it }
                )
            }
    }
    val hits = remember(query, all) { all.matching(query) }
    val keys = remember { FocusRequester() }
    val results = remember { FocusRequester() }
    var inResults by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { host.moveWhenReady(keys) }
    LaunchedEffect(query) { list.scrollToItem(0) }
    BackHandler { if (inResults) scope.launch { host.moveWhenReady(keys) } else onDismiss() }
    fun type(c: Char) { if (query.length < 40) query += c }

    // Rows here explain themselves, since there is no side to do it.
    CompositionLocalProvider(LocalSettingsHost provides null) {
        Box(
            Modifier.fillMaxSize()
                .focusProperties { onExit = { if (!host.moving && requestedFocusDirection.isArrow()) cancelFocusChange() } }
                .focusGroup()
                // A keyboard, or typing on a phone remote.
                .onPreviewKeyEvent { e ->
                    if (e.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                    if (e.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DEL) { query = query.dropLast(1); return@onPreviewKeyEvent true }
                    val c = e.nativeKeyEvent.unicodeChar.takeIf { it > 32 }?.toChar()
                    if (c != null) { type(c.lowercaseChar()); true } else false
                }
        ) {
            Column(
                Modifier.offset(x = unit * 96f).width(unit * 560f).padding(top = 25.dp).focusGroup(),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    stringResource(R.string.settings_search_title), color = ink(1f), fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold
                )
                val palette = settingsPalette()
                Box(
                    Modifier.padding(top = 8.dp, bottom = 8.dp).fillMaxWidth().height(40.dp)
                        .clip(RoundedCornerShape(settingsCorner())).background(palette.row).padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        "$query▏", color = ink(1f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis
                    )
                }
                LETTERS.chunked(ACROSS).forEachIndexed { row, line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        line.forEachIndexed { i, c ->
                            FindKey(
                                c.uppercase(), Modifier.weight(1f).then(if (row == 0 && i == 0) Modifier.focusRequester(keys) else Modifier)
                            ) { type(c) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    FindKey(stringResource(R.string.settings_search_space), Modifier.weight(1f)) { if (query.isNotEmpty()) type(' ') }
                    FindKey(stringResource(R.string.settings_search_delete), Modifier.weight(1f)) { query = query.dropLast(1) }
                    FindKey(stringResource(R.string.settings_search_clear), Modifier.weight(1f)) { query = "" }
                }
            }
            Box(Modifier.offset(x = unit * 730f).width(unit * 1110f).fillMaxHeight()) {
                if (hits.isEmpty()) Text(
                    if (query.isBlank()) stringResource(R.string.settings_search_start) else stringResource(R.string.settings_search_none, query.trim()),
                    color = ink(0.78f), fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 70.dp)
                ) else LazyColumn(
                    modifier = Modifier.fillMaxSize().onFocusChanged { inResults = it.hasFocus }.focusRequester(results).focusGroup(),
                    state = list,
                    contentPadding = PaddingValues(top = 66.dp, bottom = 120.dp, start = 4.dp, end = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(SettingsRowGap)
                ) {
                    itemsIndexed(hits) { _, hit ->
                        SettingsHostRow(
                            title = uiText(hit.title),
                            help = hit.help?.let { uiText(it) },
                            value = uiText(hit.where),
                            onClick = { onOpen(hit.found) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FindKey(label: String, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val palette = settingsPalette()
    val corner = settingsCorner().coerceAtMost(14.dp)
    Box(
        modifier.height(36.dp).settingsRing(focused, corner).clip(RoundedCornerShape(corner))
            .background(if (focused) palette.focus else palette.row)
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = ink(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}
