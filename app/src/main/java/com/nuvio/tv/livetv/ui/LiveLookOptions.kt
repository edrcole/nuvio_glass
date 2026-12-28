package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.ChannelColumn
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.model.LIVE_LAYOUT_CLASSIC
import com.nuvio.tv.livetv.model.LIVE_LAYOUT_NEW
import com.nuvio.tv.livetv.model.LiveLook
import com.nuvio.tv.livetv.model.LiveLooks
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.effectiveGuideSize
import com.nuvio.tv.livetv.model.newLiveLayout
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

/** One thing a [LookRow] can be set to. */
internal class LookOption(val label: String, val hint: String? = null, val on: (LiveTvSettings) -> LiveTvSettings)

/** A [LookRow] as it stands: its choices and which one is in use. */
internal class LookChoice(val title: String, val hint: String?, val options: List<LookOption>, val current: Int) {
    val value: String get() = options[current].label
    fun next(s: LiveTvSettings): LiveTvSettings = step(s, 1)
    fun step(s: LiveTvSettings, by: Int): LiveTvSettings = options[(current + by).mod(options.size)].on(s)
}

/** The choices on the Look page. Guide options offers some of them too, so both always agree. */
internal enum class LookRow {
    QUICK, ACCENT, HIGHLIGHT, CATEGORIES, BACKGROUND, LAYOUT, GUIDE_SIZE, TOP_SIZE, PREVIEW_SIDE, HOURS,
    COLUMN, COLUMN_WIDTH, LOGO, LOGO_SIZE, STRIP, SHADE;

    /** Rows that would change nothing right now are left out. */
    fun useful(s: LiveTvSettings): Boolean = when (this) {
        COLUMN_WIDTH -> ChannelColumn.of(s).named
        LOGO, LOGO_SIZE -> ChannelColumn.of(s).logo
        else -> true
    }
}

@Composable
internal fun LookRow.choice(s: LiveTvSettings): LookChoice {
    val look = s.look

    @Composable
    fun <T> of(title: Int, hint: Int?, now: T, all: List<Triple<T, String, String?>>, set: (LiveTvSettings, T) -> LiveTvSettings) = LookChoice(
        stringResource(title), hint?.let { stringResource(it) },
        all.map { (v, label, note) -> LookOption(label, note) { set(it, v) } },
        all.indexOfFirst { it.first == now }.coerceAtLeast(0)
    )

    @Composable
    fun <T> named(vararg all: Pair<T, Int>): List<Triple<T, String, String?>> = all.map { (v, label) -> Triple(v, stringResource(label), null) }

    return when (this) {
        LookRow.QUICK -> {
            val now = LiveLooks.of(s)
            val quick = LiveLooks.entries.map { Triple<LiveLooks?, String, String?>(it, stringResource(it.label), stringResource(it.hint)) }
            val mine = if (LiveLooks.hasMine(s)) listOf(
                Triple<LiveLooks?, String, String?>(null, stringResource(R.string.iptv_look_mine), stringResource(R.string.iptv_look_mine_hint))
            ) else emptyList()
            of(R.string.iptv_look_quick, R.string.iptv_look_quick_hint, now, quick + mine) { it, v -> LiveLooks.use(it, v) }
        }
        LookRow.ACCENT -> of(
            R.string.iptv_look_accent, R.string.iptv_look_accent_hint, liveAccentOf(look.accent)?.name.orEmpty(),
            listOf(Triple("", stringResource(R.string.iptv_look_accent_app), null)) + LiveAccents.map { Triple(it.name, it.displayName, null) }
        ) { it, v -> it.copy(look = it.look.copy(accent = v)) }
        LookRow.HIGHLIGHT -> of(
            R.string.iptv_look_highlight, R.string.iptv_look_highlight_hint, look.highlight,
            named(
                "WHITE" to R.string.iptv_look_highlight_white, "ACCENT" to R.string.iptv_look_accent,
                "THEME" to R.string.iptv_look_highlight_theme, "OUTLINE" to R.string.iptv_settings_outline
            )
        ) { it, v -> it.copy(look = it.look.copy(highlight = v)) }
        LookRow.CATEGORIES -> of(
            R.string.iptv_look_categories, R.string.iptv_look_categories_hint, look.categories,
            named("OFF" to R.string.playback_afr_off, "STRIP" to R.string.iptv_look_categories_strip, "TINT" to R.string.iptv_look_categories_tint)
        ) { it, v -> it.copy(look = it.look.copy(categories = v)) }
        LookRow.BACKGROUND -> of(
            R.string.iptv_look_background, R.string.iptv_look_background_hint, GuideBackdrops.normalize(s.guideBackdrop),
            GuideBackdrops.all.map { (id, _) -> Triple(id, stringResource(backdropLabel(id)), null) }
        // Picking one here takes over from a background of your own (Guide colors).
        ) { it, v -> it.copy(guideBackdrop = v, look = it.look.withGuideColor("bg", null)) }
        LookRow.LAYOUT -> of(
            R.string.iptv_settings_live_layout, R.string.iptv_settings_live_layout_hint, s.newLiveLayout,
            listOf(
                Triple(true, stringResource(R.string.iptv_settings_live_layout_new), stringResource(R.string.iptv_settings_live_layout_new_hint)),
                Triple(false, stringResource(R.string.iptv_settings_live_layout_classic), null)
            )
        ) { it, v -> it.copy(liveLayout = if (v) LIVE_LAYOUT_NEW else LIVE_LAYOUT_CLASSIC) }
        LookRow.GUIDE_SIZE -> of(
            R.string.iptv_look_guide_size, R.string.iptv_look_guide_size_hint, s.effectiveGuideSize,
            named(
                "COMPACT" to R.string.iptv_settings_compact, "STANDARD" to R.string.iptv_settings_standard,
                "LARGE" to R.string.iptv_settings_large, "XLARGE" to R.string.iptv_settings_extra_large
            )
        ) { it, v -> it.copy(guideSize = v, compactRows = v == "COMPACT") }
        LookRow.TOP_SIZE -> of(R.string.iptv_look_top_size, R.string.iptv_look_top_size_hint, look.topSize, sizes()) { it, v ->
            it.copy(look = it.look.copy(topSize = v))
        }
        LookRow.PREVIEW_SIDE -> of(
            R.string.iptv_look_preview_side, null, look.previewRight,
            named(false to R.string.iptv_look_left, true to R.string.iptv_look_right)
        ) { it, v -> it.copy(look = it.look.copy(previewRight = v)) }
        LookRow.HOURS -> of(
            R.string.iptv_look_hours, R.string.iptv_look_hours_hint, look.halfHours,
            LiveLook.HALF_HOURS.map { n ->
                val amount = if (n % 2 == 0) "${n / 2}" else java.text.DecimalFormat("0.0").format(n / 2.0)
                Triple(n, stringResource(R.string.iptv_look_hours_value, amount), null)
            }
        ) { it, v -> it.copy(look = it.look.copy(halfHours = v)) }
        LookRow.COLUMN -> of(
            R.string.iptv_look_column, R.string.iptv_look_column_hint, ChannelColumn.of(s),
            ChannelColumn.entries.map { Triple(it, stringResource(it.label), null) }
        ) { it, v -> v.on(it) }
        LookRow.COLUMN_WIDTH -> of(
            R.string.iptv_look_column_width, null, look.columnWidth,
            named("NARROW" to R.string.iptv_look_narrow, "STANDARD" to R.string.iptv_settings_standard, "WIDE" to R.string.iptv_look_wide)
        ) { it, v -> it.copy(look = it.look.copy(columnWidth = v)) }
        LookRow.LOGO -> of(
            R.string.iptv_look_logo, null, look.logoStyle,
            named("TILE" to R.string.iptv_look_logo_tile, "CIRCLE" to R.string.iptv_look_logo_circle, "PLAIN" to R.string.iptv_look_logo_plain)
        ) { it, v -> it.copy(look = it.look.copy(logoStyle = v)) }
        LookRow.LOGO_SIZE -> of(
            R.string.iptv_look_logo_size, R.string.iptv_look_logo_size_hint, look.logoSize, sizes()
        ) { it, v -> it.copy(look = it.look.copy(logoSize = v)) }
        LookRow.STRIP -> of(
            R.string.iptv_look_strip_show, R.string.iptv_look_strip_show_hint, look.stripAlways,
            named(false to R.string.iptv_look_strip_groups, true to R.string.iptv_look_strip_always)
        ) { it, v -> it.copy(look = it.look.copy(stripAlways = v)) }
        LookRow.SHADE -> of(
            R.string.iptv_look_shade, R.string.iptv_look_shade_hint, look.shade,
            LiveShades.ALL.map { Triple(it, stringResource(LiveShades.label(it)), null) }
        ) { it, v -> it.copy(look = it.look.copy(shade = v)) }
    }
}

@Composable
private fun sizes(): List<Triple<String, String, String?>> = listOf(
    Triple("SMALL", stringResource(R.string.iptv_look_small), null),
    Triple("STANDARD", stringResource(R.string.iptv_settings_standard), null),
    Triple("LARGE", stringResource(R.string.iptv_settings_large), null)
)

private val LiveLooks.label: Int
    get() = when (this) {
        LiveLooks.STANDARD -> R.string.iptv_settings_standard
        LiveLooks.CLEAN -> R.string.iptv_look_quick_clean
        LiveLooks.DETAILED -> R.string.iptv_look_quick_detailed
        LiveLooks.COMPACT -> R.string.iptv_settings_compact
        LiveLooks.CINEMA -> R.string.iptv_look_quick_cinema
    }

private val LiveLooks.hint: Int
    get() = when (this) {
        LiveLooks.STANDARD -> R.string.iptv_look_quick_standard_hint
        LiveLooks.CLEAN -> R.string.iptv_look_quick_clean_hint
        LiveLooks.DETAILED -> R.string.iptv_look_quick_detailed_hint
        LiveLooks.COMPACT -> R.string.iptv_look_quick_compact_hint
        LiveLooks.CINEMA -> R.string.iptv_look_quick_cinema_hint
    }

private val ChannelColumn.label: Int
    get() = when (this) {
        ChannelColumn.LOGO_NUMBER_NAME -> R.string.iptv_look_column_all
        ChannelColumn.LOGO_NAME -> R.string.iptv_look_column_logo_name
        ChannelColumn.NUMBER_NAME -> R.string.iptv_look_column_number_name
        ChannelColumn.NAME -> R.string.iptv_look_column_name
        ChannelColumn.LOGO_NUMBER -> R.string.iptv_look_column_logo_number
        ChannelColumn.LOGO -> R.string.iptv_look_column_logo
        ChannelColumn.NUMBER -> R.string.iptv_look_column_number
    }

/** A guide background's name, in the app's language. */
internal fun backdropLabel(id: String): Int = when (GuideBackdrops.normalize(id)) {
    "onyx" -> R.string.iptv_settings_backdrop_onyx
    "original" -> R.string.iptv_settings_backdrop_original
    "arctic" -> R.string.iptv_settings_backdrop_arctic
    "emerald" -> R.string.iptv_settings_backdrop_emerald
    "rose" -> R.string.iptv_settings_backdrop_rose
    "copper" -> R.string.iptv_settings_backdrop_copper
    "graphite" -> R.string.iptv_settings_backdrop_graphite
    else -> R.string.iptv_settings_backdrop_match_theme
}

/** Which buttons the strip has and in what order. A moved button keeps the highlight. */
@Composable
internal fun StripDialog(settings: LiveTvSettings, onChange: ((LiveTvSettings) -> LiveTvSettings) -> Unit, onDismiss: () -> Unit) {
    val look = settings.look
    val first = remember { FocusRequester() }
    val rows = remember { LiveLook.STRIP.associateWith { FocusRequester() } }
    var moved by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(look.stripOrder) { moved?.let { runCatching { rows[it]?.requestFocus() } } }
    LiveDialog(onDismiss = onDismiss, width = 460.dp) {
        val quiet = NuvioTheme.colors.TextSecondary
        LiveText(stringResource(R.string.iptv_look_strip), size = 20.sp, weight = FontWeight.Bold)
        LiveText(stringResource(R.string.iptv_look_strip_note), size = 12.sp, color = quiet, maxLines = 2)
        Spacer(Modifier.height(10.dp))
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            LookRow.STRIP.choice(settings).let { c ->
                BoxedRow(Modifier.fillMaxWidth().focusRequester(first), onClick = { onChange { c.next(it) } }) { focused ->
                    Column(Modifier.weight(1f)) {
                        LiveText(c.title, size = 14.sp, weight = FontWeight.Medium, color = gearText(focused), maxLines = 4)
                        c.hint?.let { LiveText(it, size = 11.sp, color = gearText(focused, dim = true), maxLines = 4) }
                    }
                    LiveText(c.value, size = 13.sp, color = gearText(focused, dim = true), maxLines = 4)
                }
            }
            look.stripAll.forEach { id ->
                key(id) {
                    val always = id == LiveLook.SETTINGS
                    BoxedRow(
                        Modifier.fillMaxWidth().focusRequester(rows.getValue(id)).onPreviewKeyEvent { e ->
                            val by = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> return@onPreviewKeyEvent false }
                            if (e.type == KeyEventType.KeyDown) {
                                moved = id
                                onChange { it.copy(look = it.look.stripMoved(id, by)) }
                            }
                            true
                        },
                        onClick = { onChange { it.copy(look = it.look.stripToggled(id)) } }
                    ) { focused ->
                        Icon(stripIcon(id), contentDescription = null, tint = gearText(focused), modifier = Modifier.size(18.dp))
                        Column(Modifier.weight(1f)) {
                            LiveText(stringResource(stripLabel(id)), size = 14.sp, weight = FontWeight.Medium, color = gearText(focused), maxLines = 4)
                            if (always) LiveText(stringResource(R.string.iptv_look_strip_settings), size = 11.sp, color = gearText(focused, dim = true), maxLines = 4)
                        }
                        if (!always) Switch(id !in look.stripHidden, focused)
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
}

/** Every group, to pick one's icon and color ([GroupLookDialog]). */
@Composable
internal fun GroupLooksDialog(groups: List<RowGroupOption>, look: LiveLook, onPick: (RowGroupOption) -> Unit, start: String?, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val from = remember { groups.indexOfFirst { it.id == start }.coerceAtLeast(0) }
    LiveDialog(onDismiss = onDismiss, width = 460.dp) {
        LiveText(stringResource(R.string.iptv_look_groups), size = 20.sp, weight = FontWeight.Bold)
        LiveText(stringResource(R.string.iptv_look_groups_note), size = 12.sp, color = NuvioTheme.colors.TextSecondary)
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            Modifier.heightIn(max = 420.dp),
            state = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = (from - 2).coerceAtLeast(0))
        ) {
            itemsIndexed(groups, key = { _, g -> g.id }) { i, g ->
                BoxedRow(Modifier.fillMaxWidth().then(if (i == from) Modifier.focusRequester(first) else Modifier), onClick = { onPick(g) }) { focused ->
                    Icon(
                        look.iconFor(g.id, g.name), contentDescription = null, modifier = Modifier.size(18.dp),
                        tint = if (focused) gearText(true) else look.groupColor(g.id) ?: gearText(false)
                    )
                    LiveText(g.name, size = 14.sp, weight = FontWeight.Medium, color = gearText(focused), maxLines = 4, modifier = Modifier.weight(1f))
                    g.playlist?.let { LiveText(it, size = 12.sp, color = gearText(focused, dim = true), maxLines = 4) }
                }
            }
        }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
}

/** Live TV's own lists, ahead of the playlists' groups in [GroupLooksDialog]. */
internal fun builtInGroups(favorites: String, recent: String, all: String): List<RowGroupOption> = listOf(
    RowGroupOption(ChannelGroup.FAVORITES, favorites, null, 0),
    RowGroupOption(ChannelGroup.RECENT, recent, null, 0),
    RowGroupOption(ChannelGroup.ALL, all, null, 0)
)
