package com.nuvio.tv.ui.screens.search

import android.view.KeyEvent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SpaceBar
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.pillContent
import com.nuvio.tv.ui.theme.pillControl
import kotlinx.coroutines.delay

internal const val MAX_QUERY = 60
private const val FIRST_KEY = "g"
private val KEY_ROWS = "abcdefghijklmnopqrstuvwxyz1234567890".chunked(6)

/** What the search box says after a key. A space only counts after something has been typed. */
internal fun typeInto(query: String, key: String): String = (query + key).trimStart().take(MAX_QUERY)

/** The letter of a key on a real keyboard, or null for a key that writes nothing. */
internal fun letterOf(unicode: Int): String? =
    unicode.takeIf { it > 0 && it and android.view.KeyCharacterMap.COMBINING_ACCENT == 0 }
        ?.let { String(Character.toChars(it)) }?.takeIf { !Character.isISOControl(it[0]) }

/** Where the highlight was on the keyboard, so coming back lands on the same key. */
internal class SearchKeySpot {
    private val requesters = HashMap<String, FocusRequester>()
    var last: String = FIRST_KEY
    fun of(id: String): FocusRequester = requesters.getOrPut(id) { FocusRequester() }
    private fun ask(id: String) = runCatching { of(id).requestFocus() }.getOrDefault(false)
    fun focus(id: String = last): Boolean = ask(id) || ask(FIRST_KEY)
}

/** Moving on from the last thing in a line calls [go] instead of looking for the nearest thing on the page. */
@Composable
internal fun Modifier.onward(go: () -> Unit): Modifier {
    val code = if (LocalLayoutDirection.current == LayoutDirection.Rtl) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
    return onPreviewKeyEvent { e ->
        val hit = e.nativeKeyEvent.keyCode == code
        if (hit && e.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) go()
        hit
    }
}

/** A line of the results: leaving it on the keyboard's side goes to the keyboard. */
@Composable
internal fun Modifier.nextToKeyboard(go: () -> Unit): Modifier {
    val side = if (LocalLayoutDirection.current == LayoutDirection.Rtl) FocusDirection.Right else FocusDirection.Left
    return focusProperties { onExit = { if (requestedFocusDirection == side) go() } }.focusGroup()
}

@Composable
private fun Key(id: String, spot: SearchKeySpot, name: String, modifier: Modifier, icon: ImageVector? = null, onPress: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .height(30.dp)
            .focusRequester(spot.of(id))
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) spot.last = id }
            .pillControl(focused, RoundedCornerShape(8.dp), idle = NuvioTheme.colors.BackgroundCard)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onPress)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = pillContent(focused))
        else Text(id, color = pillContent(focused), fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * The search box, the page's own keyboard, and under it what was searched before or what the letters so far may become.
 * OK on the box opens the TV's keyboard, for other alphabets.
 */
@Composable
internal fun SearchKeyboard(
    query: String,
    lines: List<String>,
    /** [lines] are earlier searches rather than suggestions. */
    recent: Boolean,
    spot: SearchKeySpot,
    editing: Boolean,
    onEditing: (Boolean) -> Unit,
    onFieldFocus: (Boolean) -> Unit,
    onQuery: (String) -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
    onVoice: (() -> Unit)?,
    onPick: (String) -> Unit,
    onForget: (String) -> Unit,
    onForgetAll: () -> Unit,
    onward: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.width(210.dp)) {
        SearchBox(query, spot, editing, onEditing, onFieldFocus, onQuery, onSubmit, onward)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Key("space", spot, stringResource(R.string.search_key_space), Modifier.weight(1f), Icons.Default.SpaceBar) { onQuery(typeInto(query, " ")) }
            Key("delete", spot, stringResource(R.string.search_key_delete), Modifier.weight(1f), Icons.AutoMirrored.Filled.Backspace) { if (query.isNotEmpty()) onQuery(query.dropLast(1)) }
            Key("clear", spot, stringResource(R.string.search_key_clear), Modifier.weight(1f).then(if (onVoice == null) Modifier.onward(onward) else Modifier), Icons.Default.Close) { onClear() }
            if (onVoice != null) Key("voice", spot, stringResource(R.string.cd_voice_search), Modifier.weight(1f).onward(onward), Icons.Default.Mic, onVoice)
        }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            KEY_ROWS.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    row.forEachIndexed { i, c ->
                        val key = c.toString()
                        Key(key, spot, key, Modifier.weight(1f).then(if (i == row.lastIndex) Modifier.onward(onward) else Modifier)) { onQuery(typeInto(query, key)) }
                    }
                }
            }
        }
        if (lines.isNotEmpty()) Lines(lines, recent, spot, onPick, onForget, onForgetAll, onward)
    }
}

@Composable
private fun SearchBox(
    query: String,
    spot: SearchKeySpot,
    editing: Boolean,
    onEditing: (Boolean) -> Unit,
    onFieldFocus: (Boolean) -> Unit,
    onQuery: (String) -> Unit,
    onSubmit: () -> Unit,
    onward: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val name = stringResource(R.string.search_box_keyboard)
    Row(
        Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(shape)
            .background(NuvioTheme.colors.BackgroundCard)
            .border(if (focused || editing) NuvioTheme.focusRing.border(2.dp) else androidx.compose.foundation.BorderStroke(1.dp, NuvioTheme.colors.Border), shape)
            .then(
                if (editing) Modifier else Modifier
                    .focusRequester(spot.of("box"))
                    .onFocusChanged { focused = it.isFocused; if (it.isFocused) spot.last = "box" }
                    .onward(onward)
                    .clickable(remember { MutableInteractionSource() }, indication = null) { onEditing(true) }
                    .semantics { contentDescription = name }
            )
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Default.Search, null, Modifier.size(17.dp), tint = NuvioTheme.colors.TextSecondary)
        val style = TextStyle(color = NuvioTheme.colors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        if (editing) {
            val field = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            var had by remember { mutableStateOf(false) }
            var value by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
            // Changed from elsewhere (voice, the phone): the caret stays at the end.
            if (value.text != query) value = TextFieldValue(query, TextRange(query.length))
            LaunchedEffect(Unit) {
                delay(80)
                runCatching { field.requestFocus() }
                keyboard?.show()
            }
            BasicTextField(
                value = value,
                onValueChange = { value = it; if (it.text != query) onQuery(it.text.take(MAX_QUERY)) },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(field)
                    .onFocusChanged {
                        onFieldFocus(it.isFocused)
                        if (had && !it.isFocused) onEditing(false)
                        had = had || it.isFocused
                    }
                    .onPreviewKeyEvent { e ->
                        val down = e.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
                        when (e.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> { if (down) onSubmit(); true }
                            KeyEvent.KEYCODE_DPAD_DOWN -> { if (down) spot.focus("space"); true }
                            else -> false
                        }
                    },
                singleLine = true,
                textStyle = style,
                cursorBrush = SolidColor(NuvioTheme.colors.FocusRing),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() })
            )
        } else {
            if (query.isEmpty()) Text(stringResource(R.string.nav_search), style = style.copy(color = NuvioTheme.colors.TextTertiary, fontWeight = FontWeight.Normal), maxLines = 1)
            // The end of a long search stays in view, as in any text box.
            else Text(query, Modifier.weight(1f, fill = false), style = style, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            Caret()
        }
    }
}

@Composable
private fun Caret() {
    val blink = rememberInfiniteTransition(label = "caret")
    val shown = blink.animateFloat(
        1f, 0f, infiniteRepeatable(keyframes { durationMillis = 1_000; 1f at 0; 1f at 499; 0f at 500; 0f at 1_000 using LinearEasing }, RepeatMode.Restart), label = "caret"
    )
    val color = NuvioTheme.colors.FocusRing
    Box(Modifier.size(1.5.dp, 18.dp).drawBehind { if (shown.value > 0.5f) drawRect(color) })
}

@Composable
private fun Lines(
    lines: List<String>, recent: Boolean, spot: SearchKeySpot,
    onPick: (String) -> Unit, onForget: (String) -> Unit, onForgetAll: () -> Unit, onward: () -> Unit
) {
    if (recent) Row(Modifier.fillMaxWidth().padding(start = 9.dp, top = 11.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(stringResource(R.string.search_recent_title), color = NuvioTheme.colors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
        SearchPill(stringResource(R.string.search_recent_clear_short), Modifier.onward(onward), small = true) { spot.focus(FIRST_KEY); onForgetAll() }
    }
    LazyColumn(Modifier.fillMaxWidth().padding(top = if (recent) 3.dp else 11.dp), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 26.dp, top = 3.dp)) {
        items(lines, key = { it }) { line ->
            var inside by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().onFocusChanged { inside = it.hasFocus }, verticalAlignment = Alignment.CenterVertically) {
                var focused by remember { mutableStateOf(false) }
                Text(
                    line,
                    Modifier
                        .weight(1f)
                        .focusRequester(spot.of("line:$line"))
                        .onFocusChanged { focused = it.isFocused; if (it.isFocused) spot.last = "line:$line" }
                        .onward { if (recent) runCatching { spot.of("x:$line").requestFocus() } else onward() }
                        .pillControl(focused, RoundedCornerShape(8.dp), idle = androidx.compose.ui.graphics.Color.Transparent)
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onPick(line) }
                        .padding(horizontal = 7.dp, vertical = 5.dp),
                    color = pillContent(focused), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (recent && inside) {
                    var onX by remember { mutableStateOf(false) }
                    val name = stringResource(R.string.cd_remove_recent_search, line)
                    Box(
                        Modifier
                            .padding(start = 6.dp)
                            .size(24.dp)
                            .focusRequester(spot.of("x:$line"))
                            .onFocusChanged { onX = it.isFocused }
                            .onward(onward)
                            .pillControl(onX, CircleShape, idle = NuvioTheme.colors.BackgroundCard)
                            .clickable(remember { MutableInteractionSource() }, indication = null) {
                                val at = lines.indexOf(line)
                                val next = lines.getOrNull(at + 1) ?: lines.getOrNull(at - 1)
                                spot.focus(if (next != null) "line:$next" else FIRST_KEY)
                                onForget(line)
                            }
                            .semantics { contentDescription = name },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.Close, null, Modifier.size(13.dp), tint = pillContent(onX)) }
                }
            }
        }
    }
}

/** A rounded button of the bar over the results. */
@Composable
internal fun SearchPill(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    small: Boolean = false,
    before: ImageVector? = null,
    after: ImageVector? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val idle = if (selected) NuvioTheme.colors.TextPrimary.copy(alpha = 0.24f) else NuvioTheme.colors.BackgroundCard
    Row(
        modifier
            .height(if (small) 24.dp else 32.dp)
            .onFocusChanged { focused = it.isFocused }
            .pillControl(focused, CircleShape, idle = idle)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = if (small) 10.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val ink = pillContent(focused)
        if (before != null) Icon(before, null, Modifier.size(14.dp), tint = ink)
        Text(text, color = ink, fontSize = if (small) 11.sp else 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            // In a line that scrolls there is no width to share out, and a shared width would be none.
            modifier = if (after != null) Modifier.weight(1f, fill = false) else Modifier
        )
        if (after != null) Icon(after, null, Modifier.size(15.dp), tint = ink)
    }
}
