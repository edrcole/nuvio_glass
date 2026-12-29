package com.nuvio.tv.livetv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.People
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.data.CustomChannelDef
import com.nuvio.tv.livetv.data.CustomChannels
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveLook
import com.nuvio.tv.livetv.studio.ChannelStudio
import com.nuvio.tv.ui.theme.NuvioColorScheme
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** True inside Live TV screens that use the new layout (Settings, Live TV layout). */
internal val LocalLiveStage = staticCompositionLocalOf { false }

/** The empty space at the left and right of the new layout's screens. */
internal val StageMargin = 28.dp

/** The new layout's flat fills, all worked out from the app's theme (so AMOLED and pure black carry over). */
internal class StagePalette(
    /** Shows still to come, bars and pills. */
    val cell: Color,
    /** The channel column. */
    val channel: Color,
    /** What's on now, and whatever is picked in a list. */
    val onNow: Color,
    /** The highlighted item's fill, inside its outline. */
    val focus: Color,
    /** Shows that have ended. */
    val past: Color,
    /** Sheets and menus. */
    val panel: Color,
    /** Nothing, except on pure black, where it is all that tells one tile from the next. */
    val edge: Color,
)

internal fun stagePaletteOf(colors: NuvioColorScheme): StagePalette {
    val bg = colors.Background
    val tint = colors.BackgroundElevated
    if (tint == Color.Black) {
        return StagePalette(
            cell = Color.Black, channel = Color.Black, onNow = Color.Black,
            focus = lerp(Color.Black, colors.FocusBackground, 0.55f),
            past = Color.Black, panel = Color.Black, edge = Color.White.copy(alpha = 0.14f)
        )
    }
    return StagePalette(
        cell = lerp(bg, tint, 0.55f),
        channel = lerp(bg, tint, 0.80f),
        onNow = lerp(tint, Color.White, 0.08f),
        focus = lerp(lerp(tint, Color.White, 0.15f), colors.FocusBackground, 0.55f),
        past = lerp(bg, tint, 0.30f),
        panel = lerp(bg, tint, 0.50f),
        edge = Color.Transparent
    )
}

@Composable
internal fun stagePalette(): StagePalette {
    val colors = NuvioTheme.colors
    val over = LocalStageOver.current
    return remember(colors, over) { stagePaletteOf(colors).let { if (over) it.overPicture() else it } }
}

/** Straight on the picture: no fills, except for what's picked. */
private fun StagePalette.overPicture() = StagePalette(
    cell = Color.Transparent, channel = Color.Transparent, onNow = Color.White.copy(alpha = 0.14f),
    focus = focus, past = Color.Transparent, panel = Color.Transparent, edge = Color.Transparent
)

/** A sheet along the whole right side, for options and settings opened over the guide or the video. */
@Composable
internal fun Modifier.stageSheet(width: Dp): Modifier {
    if (LocalStageOver.current) return this.fillMaxHeight().width(width.coerceAtMost(340.dp)).overShade(OverEdge.RIGHT)
        .padding(start = if (overPanel) 22.dp else 55.dp, end = 24.dp, top = 22.dp, bottom = 14.dp)
    val palette = stagePalette()
    val shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
    return this.fillMaxHeight().width(width).clip(shape).background(palette.panel).border(1.dp, palette.edge, shape)
        .padding(horizontal = 18.dp, vertical = 22.dp)
}

/**
 * The second line of a show in the guide: what's left, that it has ended, or when it starts and
 * for how long (just when it starts, where there's no room for both).
 */
internal fun stageShowLine(startMs: Long, stopMs: Long, now: Long, use24h: Boolean, narrow: Boolean = false): String = when {
    stopMs <= now -> "Ended"
    startMs <= now -> minutesLeftLabel(stopMs, now)
    narrow -> formatClock(startMs, use24h)
    else -> formatClock(startMs, use24h) + " · " + stageLength(stopMs - startMs)
}

internal fun stageLength(ms: Long): String {
    val min = ((ms + 30_000L) / 60_000L).coerceAtLeast(1)
    return when {
        min < 60 -> "${min}m"
        min % 60 == 0L -> "${min / 60}h"
        else -> "${min / 60}h ${min % 60}m"
    }
}

/** Something is being recorded right now. */
@Composable
internal fun recordingNow(): Boolean {
    val context = LocalContext.current
    val recorder = remember {
        runCatching {
            dagger.hilt.android.EntryPointAccessors.fromApplication(
                context.applicationContext, com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint::class.java
            ).liveTvRecorder()
        }.getOrNull()
    }
    return recorder?.recordings?.collectAsState()?.value.orEmpty()
        .any { it.status == com.nuvio.tv.livetv.record.RecordingStatus.RECORDING }
}

// ==================================================================== ruler and groups

/** Where you are, above the channel names: the group, whether it's filtered, and how many channels it has. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun StageGroupPill(
    title: String, count: Int?, scale: Float, modifier: Modifier = Modifier,
    icon: ImageVector = Icons.AutoMirrored.Filled.List, tint: Color? = null,
    focus: FocusRequester = remember { FocusRequester() },
    /** OK or Left: the group list. */
    onOpen: () -> Unit = {},
    /** Down or Right: back to the channels. */
    onGrid: () -> Unit = {},
    tag: @Composable () -> Unit = {}
) {
    val palette = stagePalette()
    val shape = RoundedCornerShape(50)
    var focused by remember { mutableStateOf(false) }
    val tints = guideTints(LocalLiveLook.current)
    val cell = liveCellColors(focused, tints.buttons ?: palette.cell)
    val onTint = tints.textOnButton().takeIf { !focused }
    val edge = if (tints.buttons == Color.Transparent) Color.Transparent else palette.edge
    Row(
        modifier.clip(shape).background(cell.background).border(if (focused) 2.dp else 1.dp, if (focused) cell.border else edge, shape)
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                when (e.key) {
                    Key.DirectionLeft -> { if (e.type == KeyEventType.KeyDown) onOpen(); true }
                    Key.DirectionRight, Key.DirectionDown -> { if (e.type == KeyEventType.KeyDown) onGrid(); true }
                    Key.DirectionUp -> true
                    else -> false
                }
            }
            .combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(icon, contentDescription = null, tint = onTint ?: if (focused || tint == null) focusedTextColor(focused) else tint, modifier = Modifier.size(14.dp))
        LiveText(title, color = onTint ?: focusedTextColor(focused), size = (12f * scale).sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
        tag()
        count?.let { LiveText(it.toString(), size = (12f * scale).sp, weight = FontWeight.SemiBold, color = onTint ?: quietOn(focused, NuvioTheme.colors.TextTertiary)) }
    }
}

/** How far the group menu has moved the guide over. */
internal class StageMenuPush(private val shown: State<Float>) {
    /** The menu's width in pixels, once it has been laid out. */
    var menu by mutableIntStateOf(0)
    /** What the guide's own left margin already gives it, less the gap wanted beside the menu, in pixels. */
    var room by mutableIntStateOf(0)
    private val width: Int get() = (menu - room).coerceAtLeast(0)
    val fraction: Float get() = shown.value
    val offset: Int get() = (width * fraction).roundToInt()
    /** The offset the guide was last placed with. */
    var placed = 0
}

@Composable
internal fun rememberStageMenuPush(open: Boolean, stripAlways: Boolean = false): StageMenuPush {
    val shown = animateFloatAsState(if (open) 1f else 0f, tween(220), label = "stageGroups")
    // In both cases the guide ends up 20dp past the groups: with the strip always there, the groups
    // are measured from the strip's edge, not from the screen's.
    val room = with(androidx.compose.ui.platform.LocalDensity.current) {
        (if (stripAlways) stageStart(STRIP_ALWAYS) - STRIP_EDGE - 20.dp else stageStart(LiveLook()) - 20.dp).roundToPx()
    }
    return remember(shown) { StageMenuPush(shown) }.also { it.room = room }
}

/**
 * Moved right by the open group menu at its full size, past the screen's edge. Only the position
 * changes, so the guide isn't laid out again on every step of the slide.
 */
internal fun Modifier.stagePushed(push: StageMenuPush): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        push.placed = push.offset
        placeable.place(push.placed, 0)
    }
}

/**
 * The groups, sliding in from the left on the guide's own background while the guide moves over
 * to make room ([stagePushed]), with the button strip at their left. Up and Down stay inside.
 */
@Composable
internal fun BoxScope.StageGroupMenu(
    push: StageMenuPush,
    open: Boolean,
    stripAlways: Boolean = false,
    strip: @Composable (Modifier) -> Unit = {},
    /** Button hints under the groups. */
    foot: List<LiveHint> = emptyList(),
    content: @Composable () -> Unit
) {
    val gone by remember(push) { derivedStateOf { push.fraction <= 0.01f } }
    val shown = open || !gone
    if (!shown && !stripAlways) return
    Box(
        Modifier
            .align(Alignment.CenterStart)
            .fillMaxHeight()
            .focusProperties {
                onExit = {
                    if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) cancelFocusChange()
                }
            }
            .focusGroup()
    ) {
        // Always there: the strip stands still and the groups come out from behind it.
        if (shown) Box(if (stripAlways) Modifier.padding(start = STRIP_EDGE).clipToBounds() else Modifier) {
            Row(
                Modifier
                    .fillMaxHeight()
                    // How far the guide moves: past the groups, less the space it already has.
                    .onSizeChanged { size -> push.menu = size.width }
                    .offset { IntOffset(-(push.menu * (1f - push.fraction)).roundToInt(), 0) }
                    .padding(start = if (stripAlways) STRIP_ROOM - STRIP_EDGE else STRIP_ROOM, top = 14.dp, bottom = if (foot.isEmpty()) 0.dp else 26.dp)
            ) { content() }
            if (foot.isNotEmpty()) Box(
                Modifier.matchParentSize()
                    .offset { IntOffset(-(push.menu * (1f - push.fraction)).roundToInt(), 0) }
                    .padding(start = if (stripAlways) STRIP_ROOM - STRIP_EDGE else STRIP_ROOM, bottom = 7.dp),
                contentAlignment = Alignment.BottomStart
            ) { StageHints(foot, small = true) }
        }
        strip(
            Modifier.align(Alignment.CenterStart)
                .then(if (stripAlways) Modifier else Modifier.offset { IntOffset(-(push.menu * (1f - push.fraction)).roundToInt(), 0) })
                .padding(start = 14.dp)
        )
    }
}

/** Where the groups start, right of the strip. */
private val STRIP_ROOM = 58.dp

/** Where the groups disappear behind a strip that is always there. */
private val STRIP_EDGE = 50.dp

private val STRIP_ALWAYS = LiveLook(stripAlways = true)

// ==================================================================== number entry

/** The channel number being typed, and the channel it stands for. */
@Composable
internal fun StageNumberBox(number: String, channel: LiveChannel?, show: EpgProgram?, now: Long, modifier: Modifier = Modifier) {
    val palette = stagePalette()
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.width(240.dp).clip(shape).background(if (LocalStageOver.current) overBox() else palette.panel.copy(alpha = 0.96f)).border(1.dp, palette.edge, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        LiveText(stringResource(R.string.iptv_gg_go_to_channel), size = 12.sp, weight = FontWeight.Bold, color = NuvioTheme.colors.TextSecondary)
        LiveText(number, size = 44.sp, weight = FontWeight.ExtraBold)
        Spacer(Modifier.height(6.dp))
        if (channel != null) Row(verticalAlignment = Alignment.CenterVertically) {
            if (!channel.logo.isNullOrBlank()) {
                ChannelLogo(channel.logo, backup = channel.logoBackup, size = 28.dp)
                Spacer(Modifier.width(8.dp))
            }
            Column {
                LiveText(channel.name, size = 14.sp, weight = FontWeight.Bold)
                show?.let {
                    LiveText(titleMarks(it.title).title + " · " + minutesLeftLabel(it.stopMs, now), size = 12.sp, color = NuvioTheme.colors.TextSecondary)
                }
            }
        } else LiveText(stringResource(R.string.iptv_gg_no_channel, number), size = 14.sp, weight = FontWeight.Bold, color = NuvioTheme.colors.Warning)
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LiveText(stringResource(R.string.iptv_gg_number_go), size = 11.sp, color = NuvioTheme.colors.TextSecondary)
            LiveText(stringResource(R.string.iptv_gg_number_cancel), size = 11.sp, color = NuvioTheme.colors.TextSecondary)
        }
    }
}

// ==================================================================== Channel Builder

/** The header's Channel Builder button: a new 24/7 channel, or one you already have. */
@Composable
internal fun StageBuilderMenu(load: suspend () -> List<CustomChannelDef>, onClose: () -> Unit) {
    var opened by remember { mutableStateOf<Pair<CustomChannelDef, CustomChannelDef?>?>(null) }
    opened?.let { (def, saved) ->
        ChannelStudio(def, saved, onClose = onClose)
        return
    }
    var community by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (community) {
        com.nuvio.tv.livetv.community.Community(
            com.nuvio.tv.livetv.community.CommunityStart(), onClose = { community = false }, onLeave = onClose, resumes = true
        )
        return
    }
    val channels by produceState<List<CustomChannelDef>?>(null) { value = load() }
    val first = remember { FocusRequester() }
    val newName = stringResource(R.string.iptv_gg_builder_name)
    LiveDialog(onDismiss = onClose, width = 420.dp) {
        LiveText(stringResource(R.string.iptv_gg_builder), size = 20.sp, weight = FontWeight.Bold)
        LiveText(stringResource(R.string.iptv_gg_builder_hint), size = 13.sp, color = NuvioTheme.colors.TextSecondary, maxLines = 2)
        Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.heightIn(max = 330.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item(key = "new") {
                MenuItem(stringResource(R.string.iptv_gg_builder_new), Modifier.focusRequester(first)) {
                    opened = CustomChannelDef(
                        id = CustomChannels.newId(), name = newName, poster = "",
                        anchorMs = System.currentTimeMillis(), shuffle = true, entries = emptyList()
                    ) to null
                }
            }
            item(key = "community") {
                LiveFocusRow(Modifier.fillMaxWidth(), onClick = { community = true }, horizontalPadding = 10.dp, verticalPadding = 7.dp) { f ->
                    androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Default.People, contentDescription = null, tint = focusedTextColor(f), modifier = Modifier.size(16.dp))
                    Column(Modifier.weight(1f)) {
                        LiveText(stringResource(R.string.community_browse_channels), color = focusedTextColor(f), size = 14.sp, weight = FontWeight.Medium)
                        LiveText(stringResource(R.string.community_browse_line), color = focusedSecondaryTextColor(f), size = 12.sp)
                    }
                }
            }
            items(channels.orEmpty(), key = { it.id }) { def -> MenuItem(def.name) { opened = def to def } }
        }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
}

/** A dot in the theme's color: the picked group, the channel playing. */
@Composable
internal fun StageDot(color: Color = NuvioTheme.colors.Secondary, modifier: Modifier = Modifier) {
    Box(modifier.size(6.dp).clip(CircleShape).background(color))
}

/** Full-width progress for the new layout's rows and bars. */
@Composable
internal fun StageProgress(fraction: Float, modifier: Modifier = Modifier, color: Color = NuvioTheme.colors.Secondary, height: Dp = 2.5.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(Color.White.copy(alpha = 0.16f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).clip(CircleShape).background(color))
    }
}
