package com.nuvio.tv.youtube

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.music.mpx
import com.nuvio.tv.ui.screens.search.Listening
import com.nuvio.tv.music.msp
import kotlinx.coroutines.delay

/*
 * The mockup's Search page: the words you have typed on top, a grid of keys under them, and on the
 * right either your recent searches or what YouTube suggests for what you have typed. Pressing OK
 * on a suggestion, or on Search, runs the search and shows the results on the usual page. The TV's
 * own keyboard (with voice and typing from a phone) is one press away.
 */

private val KeyRows: List<List<Char>> = "abcdefghijklmnopqrstuvwxyz1234567890".toList().chunked(10)

/** The arrow that would leave a row of keys goes to [target] instead. */
private fun Modifier.otKeyEdge(arrow: Key, target: FocusRequester?): Modifier =
    if (target == null) this else onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == arrow) {
            runCatching { target.requestFocus() }
            true
        } else {
            false
        }
    }

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun OtSearchPage(
    viewModel: YouTubeViewModel,
    suggestions: List<String>,
    onSearch: (String) -> Unit,
    onUseTvKeyboard: () -> Unit,
    keyboardFocus: FocusRequester,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    // Each row of keys loops: past its start is its end. Past the end are the searches on the right,
    // or the start again when there are none. The last row is Space to Search.
    val rowStarts = remember { List(KeyRows.size + 1) { FocusRequester() } }
    val rowEnds = remember { List(KeyRows.size + 1) { FocusRequester() } }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val backArrow = if (rtl) Key.DirectionRight else Key.DirectionLeft
    val onArrow = if (rtl) Key.DirectionLeft else Key.DirectionRight
    fun startKey(row: Int) = Modifier.focusRequester(rowStarts[row]).otKeyEdge(backArrow, rowEnds[row])
    fun endKey(row: Int) = Modifier.focusRequester(rowEnds[row])
        .otKeyEdge(onArrow, if (suggestions.isEmpty()) rowStarts[row] else null)
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { rowStarts[0].requestFocus() }
    }
    // Ask for suggestions once typing pauses, so a quick word does not make a request per letter.
    LaunchedEffect(query) {
        delay(if (query.isEmpty()) 0 else 220)
        viewModel.suggest(query)
    }

    val voice = com.nuvio.tv.ui.screens.search.rememberVoiceSearch(onKeyboard = onUseTvKeyboard, onHeard = onSearch)
    androidx.activity.compose.BackHandler(voice.listening) { voice.cancel() }
    // The phone and the watch write here as in any search box.
    val phone = remember {
        object : com.nuvio.tv.link.RemoteTyping.Page {
            override val text get() = query
            var search: (String) -> Unit = {}
            override fun type(text: String) { query = text }
            override fun done() { if (query.isNotBlank()) search(query.trim()) }
        }
    }
    phone.search = onSearch
    androidx.compose.runtime.DisposableEffect(phone) {
        com.nuvio.tv.link.RemoteTyping.page = phone
        onDispose { if (com.nuvio.tv.link.RemoteTyping.page === phone) com.nuvio.tv.link.RemoteTyping.page = null }
    }

    Box(modifier) {
    Row(
        Modifier.fillMaxSize().padding(top = 8.mpx),
        horizontalArrangement = Arrangement.spacedBy(48.mpx)
    ) {
        // Coming back from the tabs lands on the key you left.
        Column(
            Modifier
                .width(870.mpx)
                .focusRequester(keyboardFocus)
                .focusRestorer { rowStarts[0] }
                .focusGroup()
        ) {
            // What you have typed.
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(86.mpx)
                    .otDepth(CircleShape, false, elevation = 6.dp)
                    .clip(CircleShape)
                    .background(OtSoft)
                    .otRim(CircleShape)
                    .padding(horizontal = 30.mpx),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.mpx)
            ) {
                Icon(Icons.Default.Search, contentDescription = null, tint = OtInk2, modifier = Modifier.size(38.mpx))
                if (query.isEmpty()) {
                    Text(stringResource(R.string.onetube_search_hint), color = OtInk3, fontSize = 32.msp, maxLines = 1)
                } else {
                    Text(
                        query,
                        color = OtInk,
                        fontSize = 32.msp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                    Box(Modifier.width(3.mpx).height(40.mpx).background(OtInk))
                }
            }
            Spacer(Modifier.height(26.mpx))
            Column(verticalArrangement = Arrangement.spacedBy(10.mpx)) {
                KeyRows.forEachIndexed { rowIndex, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.mpx)) {
                        row.forEachIndexed { colIndex, ch ->
                            OtKey(
                                label = ch.uppercaseChar().toString(),
                                width = 80.mpx,
                                modifier = when (colIndex) {
                                    0 -> startKey(rowIndex)
                                    row.lastIndex -> endKey(rowIndex)
                                    else -> Modifier
                                }
                            ) { query += ch }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.mpx)) {
                    OtKey(label = stringResource(R.string.onetube_key_space), width = 170.mpx, modifier = startKey(KeyRows.size)) { query += " " }
                    OtKey(icon = Icons.AutoMirrored.Filled.Backspace, width = 170.mpx) { query = query.dropLast(1) }
                    OtKey(label = stringResource(R.string.onetube_key_clear), width = 170.mpx) { query = "" }
                    OtKey(icon = Icons.Default.Mic, name = stringResource(R.string.cd_voice_search), width = 110.mpx) { voice.start() }
                    OtKey(label = stringResource(R.string.onetube_search), width = 190.mpx, modifier = endKey(KeyRows.size), primary = true) {
                        if (query.isNotBlank()) onSearch(query.trim())
                    }
                }
            }
            Spacer(Modifier.height(22.mpx))
            Row(horizontalArrangement = Arrangement.spacedBy(14.mpx)) {
                OtChip(label = stringResource(R.string.onetube_use_tv_keyboard), selected = false, onClick = onUseTvKeyboard)
            }
        }
        // Recent searches, or suggestions for what is typed.
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Text(
                if (query.isBlank()) stringResource(R.string.onetube_recent_searches) else stringResource(R.string.onetube_suggestions),
                color = OtInk2,
                fontSize = 30.msp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.mpx)
            )
            if (suggestions.isEmpty()) {
                Text(
                    stringResource(if (query.isBlank()) R.string.onetube_no_recent_searches else R.string.onetube_no_suggestions),
                    color = OtInk3,
                    fontSize = 25.msp
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.mpx)) {
                    itemsIndexed(suggestions) { _, text ->
                        OtSuggestionRow(
                            text = text,
                            icon = if (query.isBlank()) Icons.Default.History else Icons.Default.Search
                        ) { onSearch(text) }
                    }
                    if (query.isBlank()) {
                        item {
                            Spacer(Modifier.height(10.mpx))
                            OtChip(
                                label = stringResource(R.string.onetube_clear_search_history),
                                selected = false,
                                onClick = { viewModel.clearSearchHistory() }
                            )
                        }
                    }
                }
            }
        }
    }
    if (voice.listening) Listening { voice.level }
    }
}

@Composable
private fun OtKey(
    width: Dp,
    modifier: Modifier = Modifier,
    label: String? = null,
    icon: ImageVector? = null,
    name: String? = null,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.mpx)
    Box(
        modifier
            .graphicsLayer { scaleX = if (focused) 1.06f else 1f; scaleY = if (focused) 1.06f else 1f }
            .width(width)
            .height(78.mpx)
            .otDepth(shape, focused)
            .clip(shape)
            .background(if (focused) OtFocusFill else if (primary) OtCur else OtSoft)
            .otRim(shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = name, tint = if (focused) OtFocusInk else OtInk, modifier = Modifier.size(34.mpx))
        } else if (label != null) {
            Text(
                label,
                color = if (focused) OtFocusInk else OtInk,
                fontSize = if (label.length > 1) 24.msp else 28.msp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun OtSuggestionRow(text: String, icon: ImageVector, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.mpx)
    Row(
        Modifier
            .fillMaxWidth()
            .height(68.mpx)
            .otDepth(shape, focused)
            .clip(shape)
            .background(if (focused) OtFocusFill else OtSoft)
            .otRim(shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 24.mpx),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.mpx)
    ) {
        Icon(icon, contentDescription = null, tint = if (focused) OtFocusInk else OtInk3, modifier = Modifier.size(30.mpx))
        Text(
            text,
            color = if (focused) OtFocusInk else OtInk,
            fontSize = 26.msp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
