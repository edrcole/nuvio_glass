@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)

package com.nuvio.tv.ui.screens.settings

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.ui.screens.party.PartyViewModel
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.rememberRawSvgPainter
import com.nuvio.tv.ui.util.uiText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Where the few settings that belong to another part of the app go. */
internal data class SettingsLinks(
    val sportsTeams: () -> Unit = {},
    val watchParty: () -> Unit = {},
    val collectionEditor: (String?) -> Unit = {}
)

/** Settings › Account holds sign-in for the main profile, and each profile's own sync and backups. */
internal fun newSettingsCategories(visible: List<SettingsCategory>): List<SettingsCategory> =
    if (SettingsCategory.ACCOUNT in visible) visible else listOf(SettingsCategory.ACCOUNT) + visible

/**
 * Settings: the pages on the left, the sections of the one you're in next to them, each setting in a
 * box in the middle, and on the right what the highlighted one does. Whatever a setting opens opens
 * on the right too, and the page moves over when it needs the room.
 */
@Composable
internal fun NewSettingsScreen(
    links: SettingsLinks,
    profileViewModel: ProfileSettingsViewModel = hiltViewModel(),
    experienceModeViewModel: ExperienceModeSettingsViewModel = hiltViewModel(),
    partyViewModel: PartyViewModel = hiltViewModel()
) {
    val mainProfile by profileViewModel.isPrimaryProfileActive.collectAsStateWithLifecycle()
    val addonsReadOnly by profileViewModel.isAddonManagementReadOnly.collectAsStateWithLifecycle()
    val partyAvailable by partyViewModel.party.available.collectAsStateWithLifecycle()
    // Null until it has been read, so the page doesn't show the wrong set of settings first.
    val mode by remember(experienceModeViewModel) {
        experienceModeViewModel.mode.map<ExperienceMode?, List<ExperienceMode?>?> { listOf(it) }
    }.collectAsStateWithLifecycle(initialValue = null)
    val loaded = mode
    if (loaded == null) {
        Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background))
        return
    }
    val essential = loaded.first() == ExperienceMode.ESSENTIAL
    val pages = remember(mainProfile, essential, partyAvailable) {
        newSettingsCategories(visibleSettingsCategories(mainProfile, essential, BuildConfig.IS_DEBUG_BUILD, partyAvailable))
    }
    val specs = pages.map { settingsSectionSpec(it) }

    val host = remember { SettingsHostState() }
    var page by rememberSaveable { mutableStateOf(SettingsLaunch.pendingCategory ?: pages.first()) }
    var lastZone by rememberSaveable { mutableStateOf(SettingsZone.PAGES.name) }
    if (page !in pages) page = pages.first()
    /** The page in the middle: the highlighted one, once the highlight rests on it. */
    var shown by remember { mutableStateOf(page) }
    var onSearch by remember { mutableStateOf(false) }
    val pageFocus = remember { SettingsCategory.entries.associateWith { FocusRequester() } }
    val searchFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    /** When the page in the middle appeared; its sections are known a few frames later. */
    var shownAt by remember { mutableStateOf(android.os.SystemClock.uptimeMillis()) }
    /** On the way into the page: the arrows wait. */
    var entering by remember { mutableStateOf(false) }

    fun show(next: SettingsCategory) {
        if (shown == next) return
        shownAt = android.os.SystemClock.uptimeMillis()
        host.sections = emptyList(); host.sectionId = null; host.focused = null
        shown = next
    }

    suspend fun enterRows(section: SettingsPageSection?): Boolean {
        section?.jump?.invoke()
        withFrameNanos { }
        val before = host.zone
        host.zone = SettingsZone.ROWS
        if (section != null && host.moveWhenReady(section.focus, 20)) return true
        if (host.moveWhenReady(host.rows, 20)) return true
        host.zone = before
        return false
    }

    suspend fun enterPage() {
        show(page)
        // The page has to be there before its sections are known. Some have none.
        while (host.sections.isEmpty() && android.os.SystemClock.uptimeMillis() - shownAt < 320) withFrameNanos { }
        if (host.sections.size > 1) {
            host.zone = SettingsZone.SECTIONS
            val at = host.sections.firstOrNull { it.id == host.sectionId } ?: host.sections.first()
            if (host.moveWhenReady(at.list)) return
        }
        enterRows(null)
    }

    suspend fun enter() {
        if (entering) return
        entering = true
        try { enterPage() } finally { entering = false }
    }

    fun toPages() {
        host.zone = SettingsZone.PAGES
        scope.launch { host.moveWhenReady(if (onSearch) searchFocus else pageFocus.getValue(page)) }
    }

    fun leaveRows() {
        val at = host.sections.firstOrNull { it.id == host.sectionId } ?: host.sections.firstOrNull()
        if (host.sections.size > 1 && at != null) {
            host.zone = SettingsZone.SECTIONS
            scope.launch { host.moveWhenReady(at.list) }
        } else toPages()
    }

    suspend fun openFound(found: SettingsFound) {
        onSearch = false
        page = found.page
        show(found.page)
        host.found = null
        host.wanted = found.rowTitle
        host.zone = SettingsZone.ROWS
        repeat(30) { if (host.sections.isEmpty() && host.found == null) withFrameNanos { } }
        val likely = host.sections.firstOrNull { it.title == found.section }
        // The setting itself, or else the one that opens it.
        for (title in listOfNotNull(found.rowTitle, found.within).ifEmpty { listOf(null) }) {
            if (host.found != null) break
            host.wanted = title
            for (section in if (likely != null) listOf(likely) else host.sections) {
                if (host.found != null) break
                section.jump()
                repeat(if (likely != null) 20 else 6) { if (host.found == null) withFrameNanos { } }
            }
        }
        val row = host.found
        host.wanted = null
        if (row == null && found.rowTitle == null) { host.zone = SettingsZone.PAGES; enter(); return }
        if (row != null && host.moveWhenReady(row.requester)) return
        // Not shown right now (another setting hides it): go to the section it belongs in.
        if (!enterRows(likely) && likely != null) {
            host.sectionId = likely.id
            host.zone = SettingsZone.SECTIONS
            host.moveWhenReady(likely.list)
        }
    }

    LaunchedEffect(Unit) {
        SettingsLaunch.pendingCategory = null
        host.moveWhenReady(pageFocus.getValue(page), 40)
        if (lastZone == SettingsZone.ROWS.name) enter()
    }
    LaunchedEffect(host.zone) { lastZone = host.zone.name }
    LaunchedEffect(page) { delay(220); show(page) }
    LaunchedEffect(host.zone, host.sectionId) {
        if (host.zone != SettingsZone.SECTIONS) return@LaunchedEffect
        delay(70)
        host.sections.firstOrNull { it.id == host.sectionId }?.jump?.invoke()
    }

    // The innermost one that is on wins: anything a page or a pane handles itself comes later.
    BackHandler(enabled = host.zone == SettingsZone.SECTIONS) { toPages() }
    BackHandler(enabled = host.zone == SettingsZone.ROWS && host.panes.isEmpty()) { leaveRows() }

    val content = LocalContentFocusRequester.current
    val palette = settingsPalette()
    CompositionLocalProvider(
        LocalSettingsHost provides host,
        LocalBringIntoViewSpec provides SettingsScrollSpec
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize().background(palette.background)
                .focusRequester(content)
                .focusProperties {
                    // Coming back from the main menu: to where the highlight was.
                    onEnter = {
                        if (!host.moving) host.move(
                            when {
                                host.panes.isNotEmpty() -> host.panes.last().group
                                host.zone == SettingsZone.ROWS -> host.focused?.requester ?: host.rows
                                host.zone == SettingsZone.SECTIONS ->
                                    host.sections.firstOrNull { it.id == host.sectionId }?.list ?: pageFocus.getValue(page)
                                onSearch -> searchFocus
                                else -> pageFocus.getValue(page)
                            }
                        )
                    }
                }
                .focusGroup()
        ) {
            val unit = maxWidth / 1920f
            val share by settingsWideShare(host)
            val inside by animateFloatAsState(
                if (host.zone == SettingsZone.PAGES) 0f else 1f, tween(200, easing = FastOutSlowInEasing), label = "settingsInside"
            )
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    translationX = -(unit * 322f).toPx() * share * (if (rtl) -1f else 1f)
                    alpha = if (host.zone == SettingsZone.FIND) 0f else 1f
                }
            ) {
                // Pages
                Column(
                    Modifier.offset(x = unit * 46f).width(unit * 420f).fillMaxHeight()
                        .onKeyEvent { e ->
                            val right = if (rtl) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
                            if (e.nativeKeyEvent.keyCode != right || e.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onKeyEvent false
                            if (onSearch) host.zone = SettingsZone.FIND else scope.launch { enter() }
                            true
                        }
                        .onPreviewKeyEvent { entering && it.nativeKeyEvent.keyCode != KeyEvent.KEYCODE_BACK }
                        .columnGuard(host) { host.zone == SettingsZone.PAGES }
                ) {
                    Text(
                        stringResource(R.string.nav_settings), color = ink(1f), fontSize = 23.sp, lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp, top = 25.dp, bottom = 10.dp).graphicsLayer { alpha = 1f - inside }
                    )
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 40.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        PageItem(
                            title = stringResource(R.string.settings_search_title), icon = Icons.Default.Search, rawIcon = null,
                            current = onSearch, inside = { inside }, modifier = Modifier.focusRequester(searchFocus),
                            onFocused = { onSearch = true }, onClick = { host.zone = SettingsZone.FIND }
                        )
                        specs.forEachIndexed { i, spec ->
                            if (i == 0 || pages.startsNewGroup(i)) Text(
                                text = stringResource(spec.category.group.title()), color = ink(0.62f), fontSize = 11.5.sp, lineHeight = 14.sp,
                                fontWeight = FontWeight.SemiBold, maxLines = 1,
                                modifier = Modifier.padding(start = 14.dp, top = 7.dp, bottom = 3.dp).graphicsLayer { alpha = 1f - inside }
                            )
                            PageItem(
                                title = uiText(spec.title), icon = spec.icon, rawIcon = spec.rawIconRes,
                                current = !onSearch && page == spec.category, inside = { inside },
                                modifier = Modifier.focusRequester(pageFocus.getValue(spec.category)),
                                onFocused = { onSearch = false; page = spec.category },
                                onClick = { scope.launch { enter() } }
                            )
                        }
                    }
                }

                // Sections
                val sectionsShown = host.zone != SettingsZone.PAGES && host.sections.size > 1
                val sectionsShare by animateFloatAsState(
                    if (sectionsShown && !host.wide) 1f else 0f, tween(200), label = "settingsSections"
                )
                Column(
                    Modifier.offset(x = unit * 168f).width(unit * 300f).fillMaxHeight()
                        .graphicsLayer { alpha = sectionsShare }
                        .onKeyEvent { e ->
                            if (e.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onKeyEvent false
                            val key = e.nativeKeyEvent.keyCode
                            val right = if (rtl) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
                            val left = if (rtl) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                            when (key) {
                                right -> {
                                    scope.launch { enterRows(host.sections.firstOrNull { it.id == host.sectionId }) }
                                    true
                                }
                                left -> { if (e.nativeKeyEvent.repeatCount == 0) toPages(); true }
                                else -> false
                            }
                        }
                        .columnGuard(host) { host.zone == SettingsZone.SECTIONS }
                        .verticalScroll(rememberScrollState())
                        .padding(start = 4.dp, end = 4.dp, top = 64.dp, bottom = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    host.sections.forEach { section ->
                        key(section.id) {
                            SectionItem(
                                title = uiText(section.title), logo = section.logo, current = section.id == host.sectionId,
                                modifier = Modifier.focusRequester(section.list),
                                onFocused = { host.sectionId = section.id },
                                onClick = { scope.launch { enterRows(section) } }
                            )
                        }
                    }
                }

                // The settings of the page
                Column(Modifier.offset(x = unit * 486f).width(unit * 810f).fillMaxHeight()) {
                    Text(
                        uiText(specs.firstOrNull { it.category == shown }?.title.orEmpty()), color = ink(1f), fontSize = 23.sp, lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 10.dp, top = 25.dp, bottom = 9.dp)
                    )
                    Box(
                        Modifier.fillMaxWidth().weight(1f)
                            .onFocusChanged { host.rowsHaveFocus = it.hasFocus }
                            .onPreviewKeyEvent { e -> host.panes.isNotEmpty() && e.nativeKeyEvent.keyCode != KeyEvent.KEYCODE_BACK }
                            .onKeyEvent { e ->
                                val left = if (rtl) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                                val right = if (rtl) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
                                if (e.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onKeyEvent false
                                if (e.nativeKeyEvent.keyCode == right) {
                                    if (!focusManager.moveFocus(if (rtl) FocusDirection.Left else FocusDirection.Right) && e.nativeKeyEvent.repeatCount == 0) {
                                        host.focused?.open?.invoke()
                                    }
                                    return@onKeyEvent true
                                }
                                if (e.nativeKeyEvent.keyCode != left) return@onKeyEvent false
                                host.stopped = false
                                val moved = focusManager.moveFocus(if (rtl) FocusDirection.Right else FocusDirection.Left)
                                if ((host.stopped || !moved) && e.nativeKeyEvent.repeatCount == 0) leaveRows()
                                true
                            }
                            .focusRequester(host.rows)
                            .columnGuard(host) { host.zone == SettingsZone.ROWS && host.panes.isEmpty() }
                    ) {
                        key(shown) {
                            CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides ink(1f)) {
                                SettingsPagePreviews(shown) {
                                    NewSettingsPage(shown, host, essential, mainProfile, addonsReadOnly, links, experienceModeViewModel)
                                }
                            }
                        }
                    }
                }
            }
            if (host.panes.isEmpty() && host.zone != SettingsZone.FIND) {
                val spec = specs.firstOrNull { it.category == page }
                SettingsExplain(
                    host,
                    if (onSearch && host.zone == SettingsZone.PAGES) stringResource(R.string.settings_search_title) else uiText(spec?.title.orEmpty()),
                    if (onSearch && host.zone == SettingsZone.PAGES) stringResource(R.string.settings_search_help) else settingsPageHelp(page),
                    Modifier.offset(x = unit * 1328f).width(unit * 536f).padding(top = 25.dp, bottom = 16.dp)
                )
            }
            SettingsPanes(host, unit)
            if (host.zone == SettingsZone.FIND) SettingsFind(
                host = host, pages = specs, unit = unit,
                onOpen = { found -> scope.launch { openFound(found) } },
                onDismiss = { onSearch = true; toPages() }
            )
        }
    }
}

/** Arrows never wander from one column into another; the page moves between them itself. */
private fun Modifier.columnGuard(host: SettingsHostState, open: () -> Boolean): Modifier = this
    .focusProperties {
        onEnter = { if (!host.moving && !open()) cancelFocusChange() }
        onExit = {
            if (!host.moving && requestedFocusDirection.isArrow()) { host.stopped = true; cancelFocusChange() }
        }
    }
    .focusGroup()

private fun SettingsRailGroup.title(): Int = when (this) {
    SettingsRailGroup.YOU -> R.string.settings_group_you
    SettingsRailGroup.LOOK -> R.string.settings_group_look
    SettingsRailGroup.WATCH -> R.string.settings_group_watch
    SettingsRailGroup.SERVICES -> R.string.settings_group_services
    SettingsRailGroup.SYSTEM -> R.string.settings_group_system
}

@Composable
private fun PageItem(
    title: String, icon: ImageVector?, rawIcon: Int?, current: Boolean, inside: () -> Float,
    modifier: Modifier, onFocused: () -> Unit, onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val palette = settingsPalette()
    val corner = settingsCorner()
    val ring = NuvioTheme.focusRing.border(2.dp).brush
    Row(
        modifier.fillMaxWidth().height(33.dp)
            // Folds to just its icon by drawing its box narrower, so nothing has to be laid out again.
            .drawBehind {
                if (!focused && !current) return@drawBehind
                val folded = 54.dp.toPx()
                val wide = size.width + (folded - size.width) * inside()
                val start = if (layoutDirection == LayoutDirection.Rtl) size.width - wide else 0f
                val round = CornerRadius(corner.toPx().coerceAtMost(size.height / 2f))
                drawRoundRect(if (focused) palette.focus else palette.paneRow, Offset(start, 0f), Size(wide, size.height), round)
                if (focused) drawRoundRect(
                    ring, Offset(start - 2.dp.toPx(), -2.dp.toPx()), Size(wide + 4.dp.toPx(), size.height + 4.dp.toPx()),
                    CornerRadius(round.x + 2.dp.toPx()), style = Stroke(2.dp.toPx())
                )
            }
            .onFocusChanged { if (it.isFocused != focused) { focused = it.isFocused; if (focused) onFocused() } }
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab, onClick = onClick)
            .semantics { selected = current; contentDescription = title }
            .padding(start = 18.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        val tint = ink(if (focused || current) 1f else 0.78f)
        if (rawIcon != null) Image(rememberRawSvgPainter(rawIcon), null, Modifier.size(17.dp), contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(tint))
        else if (icon != null) Icon(icon, null, Modifier.size(17.dp), tint)
        Text(
            title, color = tint, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (focused || current) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.graphicsLayer { alpha = 1f - inside() }
        )
    }
}

@Composable
private fun SectionItem(title: String, logo: SettingsLogo?, current: Boolean, modifier: Modifier, onFocused: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val palette = settingsPalette()
    val corner = settingsCorner().coerceAtMost(16.dp)
    Box(
        modifier.fillMaxWidth().heightIn(min = 32.dp)
            .settingsRing(focused, corner)
            .drawBehind {
                if (focused || current) drawRoundRect(if (focused) palette.focus else palette.row, cornerRadius = CornerRadius(corner.toPx()))
            }
            .onFocusChanged { if (it.isFocused != focused) { focused = it.isFocused; if (focused) onFocused() } }
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab, onClick = onClick)
            .semantics { selected = current }
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (logo != null) SettingsLogoImage(logo, 20.dp)
        Text(
            title, modifier = if (logo != null) Modifier.padding(start = 29.dp) else Modifier,
            color = ink(if (focused || current) 1f else 0.62f), fontSize = 12.5.sp, lineHeight = 15.5.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            fontWeight = if (focused || current) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}
