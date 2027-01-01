@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.nuvio.tv.launcher

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.livetv.data.LiveTvPosterResolver
import com.nuvio.tv.livetv.home.LiveTvHomeRowViewModel
import com.nuvio.tv.livetv.home.LocalLiveTvHomeActions
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.livetv.ui.LogoPicture
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import com.nuvio.tv.ui.theme.pillContent
import com.nuvio.tv.ui.theme.pillControl
import com.nuvio.tv.ui.theme.pillShadow

@Composable
internal fun <T> StateFlow<T>.collectAsStateNow(): State<T> = collectAsState()

/** Scrolls a row only as far as it must for the highlighted card to be whole, keeping the row's margins. */
@Composable
internal fun rememberRowScroll(margin: Dp): BringIntoViewSpec {
    val px = with(LocalDensity.current) { margin.toPx() }
    val usual = LocalBringIntoViewSpec.current
    return remember(px, usual) {
        object : BringIntoViewSpec {
            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override val scrollAnimationSpec get() = usual.scrollAnimationSpec
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
                offset < px -> offset - px
                offset + size > containerSize - px -> offset + size - (containerSize - px)
                else -> 0f
            }
        }
    }
}

/**
 * Gives the row the highlight once Home asks for it (opening Home, coming back to it, Back to the
 * start of the row): on the item last used there, or on the first one.
 */
@Composable
private fun TakePendingFocus(
    row: String, pending: Boolean, ask: Int, keys: List<String>, list: LazyListState, requesters: MutableMap<String, FocusRequester>
) {
    LaunchedEffect(pending, ask) {
        if (!pending || keys.isEmpty()) return@LaunchedEffect
        val at = keys.indexOf(LauncherRowMemory.of(row)).coerceAtLeast(0)
        if (list.layoutInfo.visibleItemsInfo.none { it.index == at }) list.scrollToItem(at)
        repeat(10) {
            withFrameNanos { }
            if (runCatching { requesters[keys[at]]?.requestFocus() }.getOrNull() == true) return@LaunchedEffect
        }
    }
}

// ---------------------------------------------------------------- apps

@Composable
internal fun rememberAppIcon(packageName: String): Bitmap? {
    val context = LocalContext.current
    return produceState(InstalledApps.cachedIcon(packageName), packageName) {
        value = InstalledApps.icon(context, packageName)
    }.value
}

/** An app as a circle, its picture filling it. [picture] null: the All apps circle. */
@Composable
internal fun AppCircle(
    packageName: String?,
    focused: Boolean,
    moving: Boolean,
    modifier: Modifier = Modifier
) {
    val scale = if (focused) 1.06f else 1f
    Box(
        modifier
            .size(56.dp)
            .graphicsLayer {
                scaleX = scale; scaleY = scale
                translationY = if (moving) -4.dp.toPx() else 0f
            }
            .then(if (packageName == null) Modifier.pillControl(focused) else Modifier.clip(CircleShape).background(Color(0xFF26262B)))
            .then(if (packageName != null && focused) Modifier.border(1.5.dp, NuvioTheme.focusRing.brush(), CircleShape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (packageName == null) Icon(Icons.Outlined.Apps, null, Modifier.size(25.dp), tint = pillContent(focused))
        else rememberAppIcon(packageName)?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxSize().padding(if (focused) 1.5.dp else 0.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        }
    }
}

/** The other apps on this TV, as circles. The last one opens the page with all of them. */
@Composable
internal fun LauncherAppsRow(
    rowFocus: FocusRequester,
    focusPending: Boolean,
    focusAsk: Int,
    startPadding: Dp,
    onFocused: (Int) -> Unit
) {
    val context = LocalContext.current
    val actions = LocalLiveTvHomeActions.current
    val installed by InstalledApps.apps.collectAsState()
    val choices by LauncherSettings.state.collectAsState()
    LaunchedEffect(Unit) { InstalledApps.start(context) }
    val apps = remember(installed, choices.homeApps) { homeApps(installed.orEmpty(), choices.homeApps) }
    var moving by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<InstalledApp?>(null) }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val requesters = remember { HashMap<String, FocusRequester>() }
    TakePendingFocus(
        LAUNCHER_APPS_ROW_KEY, focusPending, focusAsk, apps.map { it.packageName } + ALL_APPS, list, requesters
    )
    BackHandler(moving != null) { moving = null }
    LaunchedEffect(apps, moving) {
        val at = apps.indexOfFirst { it.packageName == moving }
        if (at < 0) return@LaunchedEffect
        val seen = list.layoutInfo.visibleItemsInfo
        if (seen.isNotEmpty() && (at <= seen.first().index || at >= seen.last().index)) list.animateScrollToItem((at - 5).coerceAtLeast(0))
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberRowScroll(startPadding)) {
        LazyRow(
            state = list,
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .focusRequester(rowFocus)
                .focusRestorer()
                .focusGroup()
                .onPreviewKeyEvent { e ->
                    val held = moving ?: return@onPreviewKeyEvent false
                    val step = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; Key.DirectionUp, Key.DirectionDown -> 0; else -> return@onPreviewKeyEvent false }
                    if (e.type == KeyEventType.KeyDown && step != 0) {
                        val names = apps.map { it.packageName }
                        LauncherSettings.update { it.copy(homeApps = moved(names, names.indexOf(held), step)) }
                    }
                    true
                },
            contentPadding = PaddingValues(start = startPadding, end = startPadding, top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
                val here = focusedKey == app.packageName
                AppCell(
                    if (moving == app.packageName) "‹ ${app.name} ›" else app.name, app.packageName, here, moving == app.packageName,
                    requesters.getOrPut(app.packageName) { FocusRequester() },
                    onFocus = { has ->
                        if (has) { LauncherRowMemory.remember(LAUNCHER_APPS_ROW_KEY, app.packageName); focusedKey = app.packageName; onFocused(index) } else if (focusedKey == app.packageName) focusedKey = null
                    },
                    onLongClick = { if (moving == null) menuFor = app }
                ) {
                    if (moving != null) moving = null
                    else if (!InstalledApps.open(context, app.packageName)) toast(context, R.string.launcher_app_gone)
                }
            }
            item(key = ALL_APPS) {
                AppCell(
                    stringResource(R.string.launcher_all_apps), null, focusedKey == ALL_APPS, false,
                    requesters.getOrPut(ALL_APPS) { FocusRequester() },
                    onFocus = { has ->
                        if (has) { LauncherRowMemory.remember(LAUNCHER_APPS_ROW_KEY, ALL_APPS); focusedKey = ALL_APPS; onFocused(apps.size) }
                        else if (focusedKey == ALL_APPS) focusedKey = null
                    },
                    onLongClick = LauncherRowActions.current?.open
                ) { actions.openAllApps() }
            }
        }
    }
    LaunchedEffect(moving) { if (moving != null) toast(context, R.string.launcher_moving) }
    menuFor?.let { app ->
        LauncherMenu(
            app.name,
            listOf(
                stringResource(R.string.launcher_app_open) to { InstalledApps.open(context, app.packageName); Unit },
                stringResource(R.string.launcher_app_move) to { moving = app.packageName },
                stringResource(R.string.launcher_app_remove) to {
                    LauncherSettings.update { it.copy(homeApps = apps.map(InstalledApp::packageName) - app.packageName) }
                    Toast.makeText(context, context.getString(R.string.launcher_app_removed, app.name), Toast.LENGTH_SHORT).show()
                },
                stringResource(R.string.launcher_app_info) to { InstalledApps.openInfo(context, app.packageName); Unit }
            ) + launcherRowChoices()
        ) { menuFor = null }
    }
}

internal fun toast(context: android.content.Context, text: Int) =
    Toast.makeText(context, context.getString(text), Toast.LENGTH_SHORT).show()

@Composable
private fun AppCell(
    name: String, packageName: String?, focused: Boolean, moving: Boolean, requester: FocusRequester,
    onFocus: (Boolean) -> Unit, onLongClick: (() -> Unit)?, onClick: () -> Unit
) {
    Box(
        Modifier
            .width(56.dp)
            .fillMaxHeight()
            .focusRequester(requester)
            .onFocusChanged { onFocus(it.isFocused) }
            .combinedClickable(remember { MutableInteractionSource() }, null, onLongClick = onLongClick, onClick = onClick)
    ) {
        AppCircle(packageName, focused, moving)
        // Wider than its circle, and only there for the one you're on.
        if (focused) LauncherText(
            name, Modifier.align(Alignment.TopCenter).offset(y = 62.dp).wrapContentSize(unbounded = true).widthIn(max = 200.dp),
            size = 12f, weight = FontWeight.SemiBold, shadow = true
        )
    }
}

private const val ALL_APPS = "all"

// ---------------------------------------------------------------- live tv

/** How big the channels are, from Live TV Row Width and the rounded corners in Layout settings. */
@androidx.compose.runtime.Immutable
internal class LiveSize(val width: Float = 1f, private val radius: Dp = USUAL_CORNER) {
    /** [usual] is the corner a card has with the setting where it starts. */
    fun corner(usual: Dp): androidx.compose.ui.graphics.Shape = RoundedCornerShape(usual * (radius / USUAL_CORNER))
    /** Slim buttons are pills, until corners are made squarer. */
    val pill: androidx.compose.ui.graphics.Shape get() = if (radius >= USUAL_CORNER) CircleShape else RoundedCornerShape(16.dp * (radius / USUAL_CORNER))

    private companion object { val USUAL_CORNER = 12.dp }
}

@Composable
internal fun rememberLiveSize(): LiveSize {
    val width = com.nuvio.tv.ui.components.rememberLiveTvHomeRowScale()
    val radius = com.nuvio.tv.livetv.ui.liveCorner()
    return remember(width, radius) { LiveSize(width, radius) }
}

/** Height of the cards alone, without the row's title. */
internal fun liveRowHeight(look: LiveRowLook, size: LiveSize = LiveSize()): Dp = when (look) {
    LiveRowLook.LOGOS -> 22.dp + 44.dp * size.width
    LiveRowLook.SLIM -> 38.dp
    LiveRowLook.PICTURES -> 6.dp + 78.dp * size.width
    LiveRowLook.NEXT -> 52.dp
}

/** Live TV on Home, in one of four looks. It opens a channel exactly as the older row does. */
@Composable
internal fun LauncherLiveRow(
    viewModel: LiveTvHomeRowViewModel,
    title: String,
    look: LiveRowLook,
    opensGuide: Boolean,
    rowFocus: FocusRequester,
    focusPending: Boolean,
    focusAsk: Int,
    startPadding: Dp,
    titleStyle: androidx.compose.ui.text.TextStyle,
    onFocused: (Int) -> Unit
) {
    val actions = LocalLiveTvHomeActions.current
    val every by viewModel.homeRow.collectAsStateWithLifecycle()
    val entries = com.nuvio.tv.kids.kidsChannels(every)
    val now by viewModel.now.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    com.nuvio.tv.livetv.home.HomeGuideWindow(list, entries, now, viewModel::requestCards)
    LaunchedEffect(list) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.let { it.firstOrNull()?.index to it.lastOrNull()?.index } }
            .distinctUntilChanged()
            .collect { (first, last) -> if (first != null && last != null) viewModel.onRowWindow(first, last) }
    }
    val size = rememberLiveSize()
    val requesters = remember { HashMap<String, FocusRequester>() }
    val keys = if (entries.isEmpty()) listOf(PLACEHOLDER) else entries.map { it.channel.key }
    TakePendingFocus(LAUNCHER_LIVE_ROW_KEY, focusPending, focusAsk, keys, list, requesters)
    // The channels arrived while the highlight was waiting on an empty place for them.
    var onPlaceholder by remember { mutableStateOf(false) }
    val stillLoading by rememberUpdatedState(entries.isEmpty())
    LaunchedEffect(entries.isEmpty()) {
        if (entries.isEmpty() || !onPlaceholder) return@LaunchedEffect
        onPlaceholder = false
        val at = entries.indexOfFirst { it.channel.key == LauncherRowMemory.of(LAUNCHER_LIVE_ROW_KEY) }.coerceAtLeast(0)
        list.scrollToItem(at)
        repeat(10) {
            withFrameNanos { }
            if (runCatching { requesters[entries[at].channel.key]?.requestFocus() }.getOrNull() == true) return@LaunchedEffect
        }
    }
    Column {
        androidx.tv.material3.Text(title, Modifier.padding(start = startPadding, bottom = 6.dp), style = titleStyle, color = NuvioTheme.colors.TextPrimary)
        CompositionLocalProvider(LocalBringIntoViewSpec provides rememberRowScroll(startPadding)) {
            LazyRow(
                state = list,
                modifier = Modifier.fillMaxWidth().height(liveRowHeight(look, size)).focusRequester(rowFocus).focusRestorer().focusGroup(),
                contentPadding = PaddingValues(start = startPadding, end = startPadding, top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(if (look == LiveRowLook.PICTURES) 11.dp else 8.dp)
            ) {
                // The channels are still loading: places for them, so the rows below don't jump later.
                if (entries.isEmpty()) items(6) { index ->
                    LiveCell(
                        if (index == 0) requesters.getOrPut(PLACEHOLDER) { FocusRequester() } else null,
                        { if (it) { onPlaceholder = true; onFocused(index) } else if (stillLoading) onPlaceholder = false }, {}
                    ) { focused -> LivePlaceholder(look, size, focused) }
                } else itemsIndexed(entries, key = { _, e -> e.channel.key }) { index, entry ->
                    LiveCell(
                        requesters.getOrPut(entry.channel.key) { FocusRequester() },
                        onFocus = { if (it) { LauncherRowMemory.remember(LAUNCHER_LIVE_ROW_KEY, entry.channel.key); viewModel.onRowFocus(index, entry.channel.key); onFocused(index) } },
                        onClick = {
                            viewModel.playFromHome(entry.channel)
                            if (opensGuide) actions.openGuide() else {
                                viewModel.markFullscreenOpened()
                                actions.openFullscreen()
                            }
                        }
                    ) { focused ->
                        when (look) {
                            LiveRowLook.LOGOS -> LiveLogo(entry, size, focused)
                            LiveRowLook.SLIM -> LiveSlim(entry, now, size, focused)
                            LiveRowLook.PICTURES -> LivePicture(entry, now, size, focused)
                            LiveRowLook.NEXT -> LiveNext(entry, now, size, focused)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveCell(requester: FocusRequester?, onFocus: (Boolean) -> Unit, onClick: () -> Unit, content: @Composable (Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        (if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }
            .combinedClickable(remember { MutableInteractionSource() }, null, onLongClick = LauncherRowActions.current?.open, onClick = onClick)
    ) { content(focused) }
}

@Composable
private fun LivePlaceholder(look: LiveRowLook, live: LiveSize, focused: Boolean) {
    val (size, shape) = when (look) {
        LiveRowLook.LOGOS -> (77.dp * live.width to 44.dp * live.width) to live.corner(8.dp)
        LiveRowLook.SLIM -> (118.dp to 32.dp) to live.pill
        LiveRowLook.PICTURES -> (139.dp * live.width to 78.dp * live.width) to live.corner(9.dp)
        LiveRowLook.NEXT -> (199.dp * live.width to 46.dp) to live.corner(10.dp)
    }
    Box(Modifier.size(size.first, size.second).then(if (look == LiveRowLook.SLIM) Modifier.pillControl(focused, shape) else Modifier.clearControl(focused, shape)))
}

private const val PLACEHOLDER = "loading"

private fun nowTitle(entry: LiveTvViewModel.HomeRowEntry): String? = entry.now?.title?.takeIf { it.isNotBlank() }

@Composable
private fun LiveProgress(program: EpgProgram?, now: Long, modifier: Modifier, color: Color = NuvioTheme.colors.Secondary) {
    if (program == null) return
    Box(modifier.height(2.dp).clip(CircleShape).background((if (color == NuvioTheme.colors.Secondary) Color.White else color).copy(alpha = 0.22f))) {
        Box(Modifier.fillMaxWidth(program.progress(now)).fillMaxHeight().background(color))
    }
}

/** A channel with no logo shows its name, so it is never an empty tile. */
@Composable
private fun LogoOrName(entry: LiveTvViewModel.HomeRowEntry, modifier: Modifier, size: Float) {
    val url = entry.channel.logo
    if (url.isNullOrBlank() || com.nuvio.tv.livetv.ui.DeadLogos.isDead(url)) {
        Box(modifier, contentAlignment = Alignment.Center) {
            LauncherText(entry.channel.name, size = size, weight = FontWeight.Bold, maxLines = 2)
        }
    } else LogoPicture(url, null, modifier)
}

@Composable
private fun RoundLogo(entry: LiveTvViewModel.HomeRowEntry, size: Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
        val url = entry.channel.logo
        if (url.isNullOrBlank()) LauncherText(entry.channel.name.take(2).uppercase(), size = size.value * 0.38f, weight = FontWeight.Bold)
        else LogoPicture(url, null, Modifier.fillMaxSize().padding(size * 0.16f))
    }
}

@Composable
private fun LiveLogo(entry: LiveTvViewModel.HomeRowEntry, size: LiveSize, focused: Boolean) {
    Box(Modifier.width(77.dp * size.width).height(20.dp + 44.dp * size.width)) {
        Box(Modifier.width(77.dp * size.width).height(44.dp * size.width).clearControl(focused, size.corner(8.dp)), contentAlignment = Alignment.Center) {
            LogoOrName(entry, Modifier.fillMaxSize().padding(horizontal = 9.dp, vertical = 7.dp), 11f)
        }
        if (focused) Row(Modifier.offset(y = 3.dp + 44.dp * size.width).wrapContentSize(Alignment.TopStart, unbounded = true)) {
            LauncherText(entry.channel.name, Modifier.widthIn(max = 300.dp), size = 12f, weight = FontWeight.SemiBold, shadow = true)
            nowTitle(entry)?.let { LauncherText(it, Modifier.padding(start = 6.dp).widthIn(max = 260.dp), size = 12f, color = NuvioTheme.colors.TextSecondary, shadow = true) }
        }
    }
}

@Composable
private fun LiveSlim(entry: LiveTvViewModel.HomeRowEntry, now: Long, size: LiveSize, focused: Boolean) {
    Row(
        Modifier.height(32.dp).pillControl(focused, size.pill).padding(start = 5.dp, end = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RoundLogo(entry, 22.dp)
        Spacer(Modifier.width(7.dp))
        // The line is as wide as the words above it.
        Column(Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max)) {
            Row {
                LauncherText(entry.channel.name, Modifier.widthIn(max = if (focused) 340.dp else 200.dp * size.width), size = 12f, weight = FontWeight.SemiBold, color = pillContent(focused), shadow = pillShadow(focused))
                if (focused) nowTitle(entry)?.let {
                    LauncherText(it, Modifier.padding(start = 6.dp).widthIn(max = 280.dp), size = 12f, color = pillContent(true).copy(alpha = 0.8f), shadow = pillShadow(true))
                }
            }
            if (entry.now != null) {
                Spacer(Modifier.height(2.dp))
                LiveProgress(entry.now, now, Modifier.fillMaxWidth(), if (focused && com.nuvio.tv.ui.theme.LocalButtonLook.current.fullHighlight) pillContent(true) else NuvioTheme.colors.Secondary)
            }
        }
    }
}

@Composable
private fun LiveNext(entry: LiveTvViewModel.HomeRowEntry, now: Long, size: LiveSize, focused: Boolean) {
    Row(
        Modifier.width(199.dp * size.width).height(46.dp).clearControl(focused, size.corner(10.dp)).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RoundLogo(entry, 30.dp)
        Column(Modifier.padding(start = 8.dp).weight(1f)) {
            LauncherText(nowTitle(entry) ?: entry.channel.name, size = 12.5f, weight = FontWeight.SemiBold, lineHeight = 15f, slides = focused)
            LiveProgress(entry.now, now, Modifier.padding(vertical = 2.dp).fillMaxWidth())
            LauncherText(
                entry.next?.title?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.launcher_next, it) } ?: entry.channel.name,
                size = 11f, color = NuvioTheme.colors.TextSecondary, lineHeight = 14f
            )
        }
    }
}

/**
 * A picture of what's on: the guide's own, else the wide art the viewer's add-ons have for that
 * title, else the channel's color with its logo. Never the channel itself, which would use one of
 * the playlist's connections.
 */
@Composable
private fun LivePicture(entry: LiveTvViewModel.HomeRowEntry, now: Long, size: LiveSize, focused: Boolean, lookUp: Boolean = true) {
    val context = LocalContext.current
    val shape = size.corner(9.dp)
    val program = entry.now
    val picture by produceState<String?>(null, entry.channel.key, program?.title, program?.icon) {
        value = program?.icon?.takeIf { it.isNotBlank() }
        if (lookUp && value == null && program != null) value = LivePictures.wide(context, program, entry.channel)
    }
    var failed by remember(picture) { mutableStateOf(false) }
    val shown = picture?.takeIf { !failed }
    val color = remember(entry.channel.name) { channelColor(entry.channel.name) }
    Box(
        Modifier.width(139.dp * size.width).height(78.dp * size.width).clip(shape)
            .background(Brush.linearGradient(listOf(color, lerp(color, Color.Black, 0.55f))))
            .border(if (focused) 1.5.dp else 0.75.dp, if (focused) NuvioTheme.focusRing.brush() else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.18f))), shape)
    ) {
        if (shown != null) {
            AsyncImage(shown, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { failed = true })
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
            Box(Modifier.padding(5.dp)) { RoundLogo(entry, 22.dp) }
        } else {
            LogoOrName(entry, Modifier.fillMaxWidth().height(58.dp * size.width).padding(horizontal = 26.dp * size.width, vertical = 10.dp * size.width), 13f)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 7.dp, vertical = 6.dp)) {
            LauncherText(nowTitle(entry) ?: entry.channel.name, size = 11.5f, weight = FontWeight.SemiBold, shadow = true, slides = focused)
            LiveProgress(program, now, Modifier.padding(top = 3.dp).fillMaxWidth())
        }
    }
}

/** The row with made-up channels, for choosing a look in Settings. */
@Composable
internal fun LiveLookPreview(look: LiveRowLook, modifier: Modifier = Modifier) {
    val now = remember { System.currentTimeMillis() }
    val samples = remember {
        listOf("Harbor News" to "Morning Report", "Cinema One" to "The Long Way Home", "Field Sports" to "Matchday Live", "Wild Earth" to "Rivers of Ice")
            .mapIndexed { i, (name, show) ->
                LiveTvViewModel.HomeRowEntry(
                    com.nuvio.tv.livetv.model.LiveChannel(
                        key = name, sourceId = "", sourceName = "", name = name, tvgId = null, tvgName = null,
                        logo = null, groupId = "", group = "", number = i + 1, stream = ""
                    ),
                    EpgProgram(now - (15 + i * 9) * 60_000L, now + (40 - i * 7) * 60_000L, show),
                    EpgProgram(now + (40 - i * 7) * 60_000L, now + 100 * 60_000L, show)
                )
            }
    }
    val size = rememberLiveSize()
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFF24324A), Color(0xFF14161C)))),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            Modifier.padding(start = 16.dp).height(liveRowHeight(look, size)).wrapContentSize(Alignment.CenterStart, unbounded = true),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            samples.forEachIndexed { i, entry ->
                when (look) {
                    LiveRowLook.LOGOS -> LiveLogo(entry, size, i == 1)
                    LiveRowLook.SLIM -> LiveSlim(entry, now, size, i == 1)
                    LiveRowLook.PICTURES -> LivePicture(entry, now, size, i == 1, lookUp = false)
                    LiveRowLook.NEXT -> LiveNext(entry, now, size, i == 1)
                }
            }
        }
    }
}

/** A steady color for a channel, made from its name. */
internal fun channelColor(name: String): Color =
    Color.hsv(((name.lowercase().hashCode().toLong() and 0x7fffffff) % 360).toFloat(), 0.55f, 0.42f)

/** Looks up wide art for programs, remembering the answer (none included) while the app runs. */
private object LivePictures {
    private val found = android.util.LruCache<String, String>(300)

    suspend fun wide(context: android.content.Context, program: EpgProgram, channel: com.nuvio.tv.livetv.model.LiveChannel): String? {
        val key = program.title + "|" + (program.year ?: "")
        found.get(key)?.let { return it.ifEmpty { null } }
        val resolver = runCatching {
            dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, LauncherEntryPoint::class.java).posters()
        }.getOrNull() ?: return null
        // Scrolling past a channel shouldn't search for it.
        kotlinx.coroutines.delay(300)
        com.nuvio.tv.livetv.data.BackgroundWork.awaitIdle()
        var none = false
        val hit = resolver.titleFor(
            program.title, LiveTvPosterResolver.typeHint(program, channel),
            LiveTvPosterResolver.Clues(year = program.year, people = program.people, description = program.description),
            onNone = { none = true }
        )
        val url = hit?.meta?.backdropUrl?.takeIf { it.isNotBlank() } ?: hit?.meta?.landscapePoster?.takeIf { it.isNotBlank() }
        if (url != null || none || hit != null) found.put(key, url.orEmpty())
        return url
    }
}

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface LauncherEntryPoint {
    fun posters(): LiveTvPosterResolver
    fun homeRowChoices(): com.nuvio.tv.livetv.home.HomeRowChoices
    fun appIconManager(): AppIconManager
    fun watchRemote(): com.nuvio.tv.link.WatchRemote
}
