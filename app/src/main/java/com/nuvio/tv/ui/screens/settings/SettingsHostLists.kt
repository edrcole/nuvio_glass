package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp

/** Name (and what it is about) of one section of a settings page. */
internal data class SettingsPart(
    val title: String,
    val help: String? = null,
    /** Its rows don't come with a heading of their own. */
    val heading: Boolean = false
)

internal fun settingsParts(vararg parts: Pair<String, SettingsPart>): Map<String, SettingsPart> = mapOf(*parts)

/** The items of a [SettingsPageList], the way a lazy list takes them. */
internal class SettingsListScope {
    internal class Entry(val key: Any?, val contentType: Any?, val content: @Composable LazyItemScope.() -> Unit)

    internal val entries = mutableListOf<Entry>()

    fun item(key: Any? = null, contentType: Any? = null, content: @Composable LazyItemScope.() -> Unit) {
        entries += Entry(key, contentType, content)
    }

    fun <T> items(
        items: List<T>, key: ((T) -> Any)? = null, contentType: (T) -> Any? = { null },
        itemContent: @Composable LazyItemScope.(T) -> Unit
    ) = items.forEach { item -> entries += Entry(key?.invoke(item), contentType(item)) { itemContent(item) } }
}

/**
 * The list a settings page is made of. On the Settings page its [sections] (by item key) fill the
 * column on the left, which can then jump to them; everywhere else it is a plain list.
 */
@Composable
internal fun SettingsPageList(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    sections: Map<String, SettingsPart> = emptyMap(),
    content: SettingsListScope.() -> Unit
) {
    val host = middleSettingsHost()
    val entries = SettingsListScope().apply(content).entries
    if (host == null) {
        LazyColumn(modifier, state, contentPadding, verticalArrangement = verticalArrangement) {
            entries.forEach { e -> item(e.key, e.contentType, e.content) }
        }
        return
    }
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    val fixed = LocalSettingsFixedSections.current
    if (!fixed) {
        val found = entries.mapIndexedNotNull { i, e ->
            val id = e.key as? String ?: return@mapIndexedNotNull null
            sections[id]?.let { part ->
                SettingsPageSection(id, part.title, part.help, requesters.getOrPut(id) { FocusRequester() }) { state.scrollToItem(i) }
            }
        }
        SideEffect { host.updateSections(found) }
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(top = 4.dp, bottom = 150.dp),
        verticalArrangement = Arrangement.spacedBy(SettingsRowGap)
    ) {
        var section: String? = null
        entries.forEach { e ->
            (e.key as? String)?.takeIf { it in sections }?.let { section = it }
            val own = section
            val part = (e.key as? String)?.let { sections[it] }
            item(e.key, e.contentType) {
                CompositionLocalProvider(LocalSettingsSection provides (own?.takeIf { !fixed } ?: LocalSettingsSection.current)) {
                    if (own != null && own == e.key) Column(
                        Modifier.focusRequester(requesters.getOrPut(own) { FocusRequester() }).focusGroup()
                    ) {
                        if (part?.heading == true) SettingsHostHeading(part.title)
                        e.content(this@item)
                    } else Box { e.content(this@item) }
                }
            }
        }
    }
}

/** Titled groups of a plain scrolling page, found by where they ended up. */
internal class SettingsAutoSections(private val host: SettingsHostState, private val scroll: ScrollState) {
    private class Found(val part: SettingsPart, val y: Int, val focus: FocusRequester)

    private val found = mutableMapOf<String, Found>()
    var container: LayoutCoordinates? = null

    fun placed(id: String, part: SettingsPart, focus: FocusRequester, coordinates: LayoutCoordinates) {
        val box = container?.takeIf { it.isAttached } ?: return
        val y = box.localPositionOf(coordinates).y.toInt()
        val was = found[id]
        if (was != null && was.y == y && was.part == part) return
        found[id] = Found(part, y, focus)
        publish()
    }

    fun gone(id: String) {
        if (found.remove(id) != null) publish()
    }

    private fun publish() = host.updateSections(
        found.entries.sortedBy { it.value.y }.map { (id, f) ->
            SettingsPageSection(id, f.part.title, f.part.help, f.focus) { found[id]?.let { scroll.scrollTo(it.y) } }
        }
    )
}

internal val LocalSettingsAutoSections = compositionLocalOf<SettingsAutoSections?> { null }

/** A settings page that is one scrolling column; its titled groups are its sections. */
@Composable
internal fun SettingsPageColumn(
    modifier: Modifier = Modifier,
    state: ScrollState = rememberScrollState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit
) {
    val host = middleSettingsHost()
    if (host == null) {
        Column(modifier.verticalScroll(state), verticalArrangement = verticalArrangement, content = content)
        return
    }
    val sections = remember(host) { SettingsAutoSections(host, state) }
    CompositionLocalProvider(LocalSettingsAutoSections provides sections) {
        Column(
            modifier = modifier
                .verticalScroll(state)
                .onGloballyPositioned { sections.container = it }
                .padding(top = 4.dp, bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(SettingsRowGap),
            content = content
        )
    }
}

/** A titled group of rows inside the page: a heading and its rows, with no box around them. */
@Composable
internal fun SettingsHostGroup(
    title: String?,
    subtitle: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val auto = LocalSettingsAutoSections.current
    if (title.isNullOrBlank() || auto == null || LocalSettingsPane.current != null) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SettingsRowGap)) {
            if (!title.isNullOrBlank()) SettingsHostHeading(title)
            content()
        }
        return
    }
    val focus = remember { FocusRequester() }
    var id by remember { mutableStateOf(title) }
    if (id != title) id = title
    DisposableEffect(id) { val mine = id; onDispose { auto.gone(mine) } }
    CompositionLocalProvider(LocalSettingsSection provides id) {
        Column(
            modifier.fillMaxWidth()
                .onGloballyPositioned { auto.placed(id, SettingsPart(title, subtitle), focus, it) }
                .focusRequester(focus)
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(SettingsRowGap)
        ) {
            SettingsHostHeading(title)
            content()
        }
    }
}
