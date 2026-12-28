package com.nuvio.tv.livetv.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.newLiveLayout
import com.nuvio.tv.ui.screens.settings.LiveTvSettingsContent
import kotlinx.coroutines.delay

/** What the rows inside the settings card need to know about it. Null on the settings page. */
@Stable
internal class LiveCard(val headings: Boolean, private val aside: () -> Unit) {
    fun stepAside() = aside()

    /** On the page's first row, which takes the highlight when the page opens. */
    val first = FocusRequester()
    private var claimed = false
    fun claimFirst(): Boolean = !claimed.also { claimed = true }
}

internal val LocalLiveCard = staticCompositionLocalOf<LiveCard?> { null }

/** The card's front list: every Live TV setting, under four headings. */
internal enum class CardSection(
    @StringRes val heading: Int, @StringRes val title: Int, @StringRes val hint: Int, val icon: ImageVector, val keys: Set<String>
) {
    LOOK(R.string.iptv_settings_look, R.string.iptv_settings_look, R.string.iptv_card_look, Icons.Default.Palette, setOf("look")),
    LAYOUT(R.string.iptv_settings_look, R.string.iptv_settings_guide_layout, R.string.iptv_card_layout, Icons.Default.GridView, setOf("layout")),
    FULL(R.string.iptv_settings_look, R.string.iptv_card_full, R.string.iptv_card_full_hint, Icons.Default.Fullscreen, setOf("full")),
    SOURCES(R.string.iptv_settings_channels, R.string.iptv_settings_playlists_guides, R.string.iptv_card_sources, Icons.AutoMirrored.Filled.PlaylistPlay, setOf("sources")),
    CHANNELS(R.string.iptv_settings_channels, R.string.iptv_settings_channels, R.string.iptv_card_channels, Icons.Default.LiveTv, setOf("channels")),
    GROUPS(R.string.iptv_settings_channels, R.string.iptv_settings_groups, R.string.iptv_card_groups, Icons.Default.Folder, setOf("groups")),
    LISTINGS(R.string.iptv_settings_channels, R.string.iptv_settings_guide_listings, R.string.iptv_card_listings, Icons.Default.Schedule, setOf("listings")),
    PARENTAL(R.string.iptv_settings_channels, R.string.iptv_settings_parental_controls, R.string.iptv_card_parental, Icons.Default.Lock, setOf("parental")),
    SURFING(R.string.iptv_card_watching, R.string.iptv_settings_opening_channel_surfing, R.string.iptv_card_surfing, Icons.Default.SwapVert, setOf("watching")),
    PICTURE(R.string.iptv_card_watching, R.string.iptv_card_picture, R.string.iptv_card_picture_hint, Icons.Default.PlayCircleFilled, setOf("picture")),
    RECORDINGS(R.string.iptv_card_watching, R.string.iptv_settings_recordings, R.string.iptv_card_recordings_hint, Icons.Default.FiberManualRecord, setOf("recordings")),
    REMINDERS(R.string.iptv_card_watching, R.string.iptv_settings_reminders, R.string.iptv_card_reminders, Icons.Default.Notifications, setOf("reminders")),
    HOME(R.string.iptv_card_else, R.string.iptv_settings_home_screen_nuvio, R.string.iptv_card_home, Icons.Default.Home, setOf("nuvio")),
    SEARCH(R.string.iptv_card_else, R.string.iptv_settings_search_streams, R.string.iptv_card_search, Icons.Default.Search, setOf("search_streams")),
    BACKUP(R.string.iptv_card_else, R.string.iptv_settings_backup_sync, R.string.iptv_card_backup_hint, Icons.Default.Cloud, setOf("cloud", "drive", "profile-transfer")),
    HELP(R.string.iptv_card_else, R.string.iptv_settings_help, R.string.iptv_card_help, Icons.AutoMirrored.Filled.Help, setOf("help"))
}

/** Where the card is: closed, on its front list, or in a section. */
@Stable
internal class LiveSettingsCardState {
    var open by mutableStateOf(false)
        private set
    var section by mutableStateOf<CardSection?>(null)

    fun open(at: CardSection? = null) { section = at; open = true }
    fun close() { open = false }
    /** The full-screen choices show on the full-screen picture. */
    val showsFull: Boolean get() = open && section == CardSection.FULL
}

/**
 * Live TV settings as a card over the guide or the video, so every change shows behind it. Hold OK
 * to look without the card.
 */
@Composable
internal fun BoxScope.LiveSettingsCard(state: LiveSettingsCardState, onClosed: () -> Unit) {
    val palette = stagePalette()
    val focusManager = LocalFocusManager.current
    val inside = remember { FocusRequester() }
    val rows = remember { CardSection.entries.associateWith { FocusRequester() } }
    var from by remember { mutableStateOf(state.section ?: CardSection.LOOK) }
    var hasFocus by remember { mutableStateOf(false) }
    var peek by remember { mutableStateOf(false) }
    var asideTick by remember { mutableIntStateOf(0) }
    var aside by remember { mutableStateOf(false) }
    LaunchedEffect(asideTick) {
        if (asideTick == 0) return@LaunchedEffect
        aside = true
        delay(2_000)
        aside = false
    }
    val section = state.section
    val card = remember(section) { LiveCard(headings = (section?.keys?.size ?: 0) > 1) { asideTick++ } }
    // Between two pages the title keeps the highlight, so it never drops back onto the guide.
    val title = remember { FocusRequester() }
    var holding by remember { mutableStateOf(false) }
    fun go(to: CardSection?) { holding = true; title.take(); state.section = to }
    BackHandler {
        if (section == null) { state.close(); onClosed() } else { from = section; go(null) }
    }
    // The screen underneath may take the highlight back while its own menus close: ask until it stays.
    // The row just pressed still counts as highlighted while its list goes away, so a new page always asks.
    LaunchedEffect(section) {
        repeat(40) {
            if (if (section == null) rows.getValue(from).take() else card.first.take() || inside.take()) return@LaunchedEffect
            delay(50)
        }
    }
    LaunchedEffect(section, hasFocus) {
        if (hasFocus) return@LaunchedEffect
        delay(120)
        repeat(20) {
            if (section == null) rows.getValue(from).take() else card.first.take() || inside.take()
            delay(100)
        }
    }
    val away by animateFloatAsState(if (peek || aside) 1f else 0f, tween(if (peek) 120 else 260), label = "settingsCard")
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.align(Alignment.CenterEnd).padding(12.dp).width(340.dp).fillMaxHeight()
            .graphicsLayer { translationX = away * (size.width + 24.dp.toPx()) }
            .clip(shape).background(palette.panel).border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(horizontal = 10.dp, vertical = 14.dp)
            .onFocusChanged { hasFocus = it.hasFocus }
            .onPreviewKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                when {
                    ok && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.isLongPress -> { peek = true; true }
                    ok && peek -> { if (e.type == KeyEventType.KeyUp) peek = false; true }
                    else -> { if (e.type == KeyEventType.KeyDown) aside = false; false }
                }
            }
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .onKeyEvent { e ->
                val dir = when (e.key) {
                    Key.DirectionLeft -> FocusDirection.Left
                    Key.DirectionRight -> FocusDirection.Right
                    Key.DirectionUp -> FocusDirection.Up
                    Key.DirectionDown -> FocusDirection.Down
                    else -> return@onKeyEvent false
                }
                if (e.type == KeyEventType.KeyDown) focusManager.moveFocus(dir)
                true
            }
    ) {
        Column(
            Modifier.padding(horizontal = 10.dp).focusRequester(title)
                .onFocusChanged { if (!it.isFocused && hasFocus) holding = false }
                .focusProperties { canFocus = holding }.focusable()
        ) {
            LiveText(stringResource(section?.title ?: R.string.iptv_ge_live_tv_settings), size = 17.sp, weight = FontWeight.Bold)
            LiveText(stringResource(R.string.iptv_card_peek), size = 11.sp, color = gearText(false, dim = true), maxLines = 4)
        }
        Spacer(Modifier.height(8.dp))
        if (section == null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                CardSection.entries.groupBy { it.heading }.forEach { (heading, all) ->
                    CardHeading(stringResource(heading))
                    all.forEach { one ->
                        BoxedRow(Modifier.fillMaxWidth().focusRequester(rows.getValue(one)), onClick = { from = one; go(one) }) { focused ->
                            androidx.tv.material3.Icon(
                                one.icon, contentDescription = null, tint = gearText(focused, dim = true), modifier = Modifier.size(18.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                LiveText(stringResource(one.title), size = 14.sp, weight = FontWeight.Medium, color = gearText(focused), maxLines = 4)
                                LiveText(stringResource(one.hint), size = 11.sp, color = gearText(focused, dim = true), maxLines = 4)
                            }
                            LiveText("\u203A", size = 16.sp, color = gearText(focused, dim = true))
                        }
                    }
                }
            }
        } else key(section) {
            Box(Modifier.fillMaxSize().focusRequester(inside).focusGroup()) {
                CompositionLocalProvider(LocalLiveCard provides card) { LiveTvSettingsContent(only = section.keys) }
            }
        }
    }
}

@Composable
private fun CardHeading(text: String) = LiveText(
    text, size = 11.sp, weight = FontWeight.Bold, color = gearText(false, dim = true),
    modifier = Modifier.padding(start = 10.dp, top = 10.dp, bottom = 3.dp)
)

@Composable
private fun CardRow(
    title: String, hint: String?, modifier: Modifier, enabled: Boolean, onClick: () -> Unit, end: @Composable (Boolean) -> Unit
) {
    val card = LocalLiveCard.current
    val first = remember(card) { enabled && card?.claimFirst() == true }
    // The list may be put together late on a slow TV: its first row takes the highlight once it is there.
    if (first && card != null) LaunchedEffect(card) {
        repeat(10) {
            if (card.first.take()) return@LaunchedEffect
            delay(50)
        }
    }
    BoxedRow(
        modifier.then(if (first && card != null) Modifier.focusRequester(card.first) else Modifier)
            .fillMaxWidth().alpha(if (enabled) 1f else 0.45f).focusProperties { canFocus = enabled },
        onClick = { if (enabled) onClick() }
    ) { focused ->
        Column(Modifier.weight(1f)) {
            LiveText(title, size = 14.sp, weight = FontWeight.Medium, color = gearText(focused), maxLines = 4)
            hint?.takeIf { it.isNotBlank() }?.let { LiveText(it, size = 11.sp, color = gearText(focused, dim = true), maxLines = 4) }
        }
        end(focused)
    }
}

@Composable
internal fun CardActionRow(title: String, hint: String?, value: String?, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) =
    CardRow(title, hint, modifier, enabled, onClick) { focused ->
        LiveText(
            value?.takeIf { it.isNotBlank() } ?: "\u203A", size = 12.sp, color = gearText(focused, dim = true),
            maxLines = 4, align = TextAlign.End, modifier = Modifier.widthIn(max = 120.dp)
        )
    }

@Composable
internal fun CardToggleRow(title: String, hint: String?, on: Boolean, modifier: Modifier, enabled: Boolean, onToggle: () -> Unit) =
    CardRow(title, hint, modifier, enabled, onToggle) { focused -> Switch(on, focused) }

/** Changed in place: Left and Right go through the choices, OK takes the next one. */
@Composable
internal fun CardChoiceRow(title: String, hint: String?, value: String, onStep: (Int) -> Unit) = CardRow(
    title, hint,
    Modifier.onKeyEvent { e ->
        val by = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> return@onKeyEvent false }
        if (e.type == KeyEventType.KeyDown) onStep(by)
        true
    },
    enabled = true, onClick = { onStep(1) }
) { focused ->
    LiveText(
        if (focused) "\u2039  $value  \u203A" else value, size = 12.sp, color = gearText(focused, dim = true),
        maxLines = 4, align = TextAlign.End, modifier = Modifier.widthIn(max = 130.dp)
    )
}

/** What the full-screen choices change, on the full-screen picture: the bar's background and the clock. */
@Composable
internal fun BoxScope.FullLookSample(channel: LiveChannel?, name: String, show: String?, settings: LiveTvSettings, clock: Boolean) {
    OnScreenClock(settings, visible = clock)
    StageOver {
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .then(
                    if (settings.newLiveLayout) Modifier.overShade(OverEdge.BOTTOM)
                    else Modifier.background(glassColor(settings.panelBackground))
                )
                .padding(start = 24.dp, end = 380.dp, top = 20.dp, bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            channel?.let { StageLogo(it, 32.dp, settings.look) }
            Column(Modifier.weight(1f)) {
                LiveText(show ?: name, size = 18.sp, weight = FontWeight.ExtraBold, maxLines = 1)
                if (show != null) LiveText(name, size = 13.sp, color = gearText(false, dim = true), maxLines = 4)
            }
            if (settings.clockMode != "never" && settings.clockMode != "always") {
                LiveText(formatClock(System.currentTimeMillis(), settings.use24HourClock), size = 15.sp)
            }
        }
    }
}
