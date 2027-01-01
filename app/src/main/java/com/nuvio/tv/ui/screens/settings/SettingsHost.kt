package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.nuvio.tv.ui.theme.NuvioColorScheme
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * The Settings page's shared state. The rows, groups and pop-ups every settings page is built from
 * look for it: inside the page they show as compact boxes, explain themselves on the right side,
 * and open there instead of in a window. Anywhere else in the app it is absent.
 */
@Stable
internal class SettingsHostState {
    var zone by mutableStateOf(SettingsZone.PAGES)
    /** The setting highlighted in the middle. */
    var focused by mutableStateOf<SettingsRowInfo?>(null)
    /** What is open on the right, the last one on top. */
    val panes = mutableStateListOf<SettingsPaneEntry>()
    var sections by mutableStateOf<List<SettingsPageSection>>(emptyList())
    var sectionId by mutableStateOf<String?>(null)
    val rows = FocusRequester()
    var rowsHaveFocus by mutableStateOf(false)

    /** Set only while the page itself moves the highlight from one column to another. */
    var moving = false
    /** A press that wanted to leave the column it was in. */
    var stopped = false

    val wide: Boolean get() = panes.any { it.wide }
    /** The setting in the middle that opened what is on the right. */
    val opener: SettingsRowInfo? get() = panes.firstOrNull()?.opener

    fun move(target: FocusRequester): Boolean {
        moving = true
        return try {
            runCatching { target.requestFocus() }.getOrDefault(false)
        } finally {
            moving = false
        }
    }

    suspend fun moveWhenReady(target: FocusRequester, frames: Int = 24): Boolean {
        repeat(frames) {
            if (move(target)) return true
            withFrameNanos { }
        }
        return false
    }

    fun updateSections(next: List<SettingsPageSection>) {
        if (sections.map { it.id to it.title } != next.map { it.id to it.title }) {
            next.forEach { n -> sections.firstOrNull { it.id == n.id }?.let { n.list = it.list } }
            sections = next
            if (next.none { it.id == sectionId }) sectionId = next.firstOrNull()?.id
        } else sections.forEachIndexed { i, s -> s.jump = next[i].jump }
    }

    fun push(entry: SettingsPaneEntry) {
        val under = panes.lastOrNull()
        entry.opener = if (under == null) focused else under.focused
        // Things that aren't plain rows (theme cards, posters) are found again this way.
        if (entry.opener == null) entry.saved = runCatching { (under?.group ?: rows).saveFocusedChild() }.getOrDefault(false)
        panes.add(entry)
    }

    fun remove(entry: SettingsPaneEntry) {
        val wasTop = panes.lastOrNull() === entry
        panes.remove(entry)
        if (wasTop) returning = entry
    }

    /** A setting search is looking for by name, and its row once that is on screen. */
    var wanted by mutableStateOf<String?>(null)
    var found: SettingsRowInfo? = null

    /** The pane that just closed, until the highlight is back where it was opened from. */
    var returning by mutableStateOf<SettingsPaneEntry?>(null)
}

internal enum class SettingsZone { PAGES, SECTIONS, ROWS, FIND }

@Stable
internal class SettingsPageSection(
    val id: String,
    val title: String,
    val help: String? = null,
    val focus: FocusRequester = FocusRequester(),
    /** The mark of the service it is about. */
    val logo: SettingsLogo? = null,
    jump: suspend () -> Unit
) {
    /** Brings it into view in the middle. */
    var jump: suspend () -> Unit = jump
    /** Its name in the list on the left. */
    var list: FocusRequester = FocusRequester()
}

/** What a row tells the right side about itself while it is highlighted. */
@Stable
internal class SettingsRowInfo {
    val requester = FocusRequester()
    /** The section it is in. */
    var section: String? = null
    var title by mutableStateOf("")
    var help by mutableStateOf<String?>(null)
    var value by mutableStateOf<String?>(null)
    var checked by mutableStateOf<Boolean?>(null)
    var color by mutableStateOf<Color?>(null)
    var enabled by mutableStateOf(true)
    var preview by mutableStateOf<SettingsPreview?>(null)
    /** What Right does on a row that is set to something: the same as OK. */
    var open: (() -> Unit)? = null
    /** Choices opened right under the row (only on the right side). */
    var inline by mutableStateOf<(@Composable () -> Unit)?>(null)
}

@Stable
internal class SettingsPaneEntry {
    var title by mutableStateOf("")
    var subtitle by mutableStateOf<String?>(null)
    var wide by mutableStateOf(false)
    /** Draws its own top and its own scrolling (a whole page of the app). */
    var bare by mutableStateOf(false)
    var onDismiss: () -> Unit = {}
    var content by mutableStateOf<@Composable () -> Unit>({})
    var locals: CompositionLocalContext? = null
    val group = FocusRequester()
    var hasFocus by mutableStateOf(false)
    var focused by mutableStateOf<SettingsRowInfo?>(null)
    var opener: SettingsRowInfo? = null
    var saved = false
}

/** Draws a small picture of a setting; null when there is nothing to show for it. */
internal typealias SettingsPreview = @Composable () -> Unit

internal val LocalSettingsHost = staticCompositionLocalOf<SettingsHostState?> { null }

/** The pane this content is in; null in the middle. */
internal val LocalSettingsPane = staticCompositionLocalOf<SettingsPaneEntry?> { null }

/** The section a row belongs to, for the list on the left. */
internal val LocalSettingsSection = compositionLocalOf<String?> { null }

/** Pictures for the settings of the section around it, by the setting's title. */
internal val LocalSettingsPreview = compositionLocalOf<((SettingsRowInfo) -> SettingsPreview?)?> { null }

/** The page's sections are its sub-pages, so the lists inside them don't fill in the left column. */
internal val LocalSettingsFixedSections = staticCompositionLocalOf { false }

/** The page's host, but only for things in the middle. */
@Composable
internal fun middleSettingsHost(): SettingsHostState? =
    LocalSettingsHost.current?.takeIf { LocalSettingsPane.current == null }

/** Puts [content] on the right side for as long as this is composed. */
@Composable
internal fun SettingsPane(
    title: String,
    onDismiss: () -> Unit,
    wide: Boolean,
    subtitle: String? = null,
    bare: Boolean = false,
    content: @Composable () -> Unit
) {
    val host = LocalSettingsHost.current ?: return
    val locals = currentCompositionLocalContext
    val entry = remember { SettingsPaneEntry().also { it.wide = wide } }
    entry.locals = locals
    SideEffect {
        entry.title = title
        entry.subtitle = subtitle
        entry.wide = wide
        entry.bare = bare
        entry.onDismiss = onDismiss
        entry.content = content
    }
    DisposableEffect(host, entry) {
        host.push(entry)
        onDispose { host.remove(entry) }
    }
}

internal fun FocusDirection.isArrow(): Boolean =
    this == FocusDirection.Left || this == FocusDirection.Right || this == FocusDirection.Up || this == FocusDirection.Down

/** The page's surfaces, made from the theme so custom colors and pure black follow along. */
internal data class SettingsPalette(
    val background: Color,
    val row: Color,
    val paneRow: Color,
    val raised: Color,
    val focus: Color,
    val pane: Color,
    /** Only on pure black, where it is all that tells one box from the next. */
    val edge: Color
)

internal fun settingsPaletteOf(colors: NuvioColorScheme): SettingsPalette {
    val bg = colors.Background
    val tint = colors.BackgroundCard
    if (bg == Color.Black && tint == Color.Black) return SettingsPalette(
        background = bg, row = Color.Black, paneRow = Color.Black, raised = Color(0xFF161616),
        focus = lerp(Color.Black, colors.FocusBackground, 0.6f), pane = Color.Black, edge = Color.White.copy(alpha = 0.14f)
    )
    val raised = lerp(tint, Color.White, 0.16f)
    return SettingsPalette(
        background = bg,
        row = lerp(bg, tint, 0.62f),
        paneRow = lerp(tint, Color.White, 0.08f),
        raised = raised,
        focus = lerp(raised, colors.FocusBackground, 0.6f),
        pane = lerp(bg, tint, 0.34f),
        edge = Color.Transparent
    )
}

@Composable
internal fun settingsPalette(): SettingsPalette {
    val colors = NuvioTheme.colors
    return remember(colors) { settingsPaletteOf(colors) }
}

/** Keeps the highlighted setting a little above the middle, so what comes next is always in view. */
@OptIn(ExperimentalFoundationApi::class)
internal val SettingsScrollSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        if (size >= containerSize) offset else offset - (containerSize * 0.42f - size / 2f).coerceIn(0f, containerSize - size)
}
