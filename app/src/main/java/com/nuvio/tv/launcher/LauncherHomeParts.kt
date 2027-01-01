@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.nuvio.tv.launcher

import com.nuvio.tv.smallwindow.SmallWindow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Input
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.LocalRequestAppExit
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.formatClock
import com.nuvio.tv.ui.screens.settings.iconResource
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import com.nuvio.tv.ui.theme.pillContent
import com.nuvio.tv.ui.theme.pillControl
import com.nuvio.tv.ui.theme.pillShadow

/** Clear glass for anything that isn't content; the theme's own focus color and ring when it has the highlight. */
@Composable
internal fun Modifier.clearControl(focused: Boolean, shape: Shape): Modifier = this
    .clip(shape)
    .background(if (focused) NuvioTheme.colors.FocusBackground.copy(alpha = 0.84f) else Color.White.copy(alpha = 0.07f))
    .then(
        if (focused) Modifier.border(1.5.dp, NuvioTheme.focusRing.brush(), shape)
        else Modifier.border(0.75.dp, Color.White.copy(alpha = 0.22f), shape)
    )

/** The app's own mark, in the color picked for its icon. */
@Composable
internal fun AppMark(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val icons = remember(context) {
        runCatching {
            dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, LauncherEntryPoint::class.java).appIconManager().state
        }.getOrNull() ?: kotlinx.coroutines.flow.MutableStateFlow(AppIconSettingsState())
    }
    val icon by icons.collectAsStateNow()
    Image(
        painter = androidx.compose.ui.res.painterResource(icon.selected.iconResource),
        contentDescription = stringResource(R.string.app_name),
        modifier = modifier.size(30.dp).clip(RoundedCornerShape(7.5.dp))
    )
}

private val OVER_PICTURE = Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 6f)

@Composable
internal fun LauncherText(
    text: String,
    modifier: Modifier = Modifier,
    size: Float = 13f,
    weight: FontWeight = FontWeight.Normal,
    color: Color = NuvioTheme.colors.TextPrimary,
    maxLines: Int = 1,
    shadow: Boolean = false,
    lineHeight: Float = size * 1.3f,
    /** Words that don't fit on their line move past, for the one you're on. */
    slides: Boolean = false
) = Text(
    text = text, modifier = if (slides) modifier.basicMarquee(iterations = 3, velocity = 45.dp) else modifier, color = color,
    maxLines = maxLines, softWrap = !slides, overflow = if (slides) TextOverflow.Clip else TextOverflow.Ellipsis,
    style = MaterialTheme.typography.bodyMedium.merge(
        TextStyle(fontSize = size.sp, lineHeight = lineHeight.sp, letterSpacing = 0.sp, fontWeight = weight, shadow = if (shadow) OVER_PICTURE else null)
    )
)

// ---------------------------------------------------------------- the bar

internal class BarItem(
    val key: String, val label: String, val badge: Boolean = false,
    val icon: @Composable () -> Unit, val onClick: () -> Unit
)

/** The app's own mark, the menu as icons, the TV's shortcuts, the clock and the weather. */
@Composable
internal fun LauncherTopBar(
    state: LauncherHomeState,
    currentRoute: String,
    use24h: Boolean,
    onDown: () -> Unit,
    modifier: Modifier = Modifier,
    /** A trailer plays behind the page. */
    trailerOn: () -> Boolean = { false }
) {
    val choices by LauncherSettings.state.collectAsStateNow()
    val menu = LocalLauncherMenu.current
    val exitApp = LocalRequestAppExit.current
    val homeButton by HomeButton.status.collectAsStateNow()
    var inputsOpen by remember { mutableStateOf<List<TvInputInfo>?>(null) }
    val shortcuts = rememberShortcuts(choices.shortcuts) { inputsOpen = it }

    DisposableEffect(state) {
        val open = { state.openBar() }
        LauncherBar.opener = open
        onDispose { if (LauncherBar.opener === open) LauncherBar.opener = null }
    }
    // The bar is this page's menu: Back there leaves the app as Back in the side menu does. When
    // the app is the TV's Home there is nowhere to leave to, so Back returns to the page.
    BackHandler(enabled = state.barFocused) {
        if (homeButton == HomeButtonStatus.READY) onDown() else exitApp()
    }

    val open = !choices.collapseBar || state.barFocused
    val shown by animateFloatAsState(if (open) 1f else 0f, tween(220), label = "launcherBar")
    val slide by animateDpAsState(if (open) 0.dp else (-14).dp, tween(220), label = "launcherBarSlide")
    val current = menu.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    val pick = { item: LauncherMenuItem ->
        item.onClick()
        // Already here: the page goes back to its top, and the highlight with it.
        if (item.route == currentRoute) onDown()
    }

    Box(if (choices.sideMenu) modifier.fillMaxSize() else modifier.fillMaxWidth()) {
        // The clock, the weather and the icons stay readable over a bright picture.
        Box(
            Modifier.fillMaxWidth().height(120.dp).background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.62f), 0.5f to Color.Black.copy(alpha = 0.34f), 1f to Color.Transparent
                )
            )
        )
        if (choices.sideMenu) {
            val used by animateFloatAsState(if (state.barFocused) 1f else 0f, tween(220), label = "launcherSide")
            LauncherText(
                rememberClock(use24h), Modifier.align(Alignment.TopEnd).padding(top = 23.dp, end = 35.dp),
                size = 16f, weight = FontWeight.SemiBold, shadow = true
            )
            if (choices.collapseBar) AppMark(Modifier.padding(start = 35.dp, top = 19.dp).graphicsLayer { alpha = 1f - used })
            LauncherSideMenu(
                progress = { used }, stays = !choices.collapseBar, menu = menu, shortcuts = shortcuts,
                currentRoute = menu.getOrNull(current)?.route,
                itemModifier = { if (it === menu.getOrNull(current)) Modifier.focusRequester(state.barFocus) else Modifier },
                onPick = pick, onClose = onDown, onFocusChange = { state.barFocused = it },
                onEnterFromPage = { state.barFocus.requestFocus() }
            )
        } else Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 35.dp, end = 35.dp, top = 19.dp)
                .onFocusChanged { state.barFocused = it.hasFocus }
                .onPreviewKeyEvent { e ->
                    when (e.key) {
                        Key.DirectionDown -> { if (e.type == KeyEventType.KeyDown) onDown(); true }
                        else -> false
                    }
                }
                .focusProperties {
                    // The rows only reach the bar as their menu, and always on the page you are on.
                    onEnter = {
                        if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange()
                        else if (requestedFocusDirection == FocusDirection.Left) state.barFocus.requestFocus()
                    }
                }
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppMark()
            Spacer(Modifier.width(10.dp))
            Row(
                Modifier.onGloballyPositioned { state.menuEnd = it.positionInRoot().x + it.size.width }
                    .graphicsLayer { alpha = shown; translationX = slide.toPx() },
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                menu.forEachIndexed { index, item ->
                    if (item.route == PROFILE_ITEM) return@forEachIndexed
                    BarButton(
                        BarItem(item.route, item.label, item.badge, item.icon) { pick(item) }, current = index == current,
                        modifier = if (index == current) Modifier.focusRequester(state.barFocus) else Modifier
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (shortcuts.isNotEmpty()) Row(
                Modifier.onGloballyPositioned { state.shortcutsStart = it.positionInRoot().x }.graphicsLayer { alpha = shown },
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) { shortcuts.forEach { BarButton(it, current = false) } }
            Spacer(Modifier.width(12.dp))
            LauncherText(rememberClock(use24h), size = 16f, weight = FontWeight.SemiBold, shadow = true)
            menu.firstOrNull { it.route == PROFILE_ITEM }?.let { ProfileButton(it) { pick(it) } }
        }
        if (choices.weather) choices.city?.let { city ->
            WeatherLine(city, choices.fahrenheit, trailerOn, Modifier.align(Alignment.TopEnd).padding(top = 56.dp, end = 35.dp))
        }
        if (choices.nowPlaying) LauncherNowPlaying(state, onDown, Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = SONG_END))
    }
    inputsOpen?.let { inputs -> InputsDialog(inputs) { inputsOpen = null } }
}

/** Who is watching, in the corner. The name opens to its left, so the picture stays where it is. */
@Composable
internal fun ProfileButton(item: LauncherMenuItem, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Spacer(Modifier.width(8.dp))
    Row(
        modifier = Modifier
            .height(30.dp)
            .then(if (focused) Modifier.pillControl(true) else Modifier.clip(CircleShape))
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = item.label }
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(
            focused,
            enter = expandHorizontally(tween(180)) + fadeIn(tween(180)),
            exit = shrinkHorizontally(tween(140)) + fadeOut(tween(90))
        ) {
            LauncherText(
                item.label, Modifier.widthIn(max = 140.dp).padding(start = 9.dp, end = 7.dp),
                size = 13f, weight = FontWeight.SemiBold, color = pillContent(true)
            )
        }
        Box(Modifier.size(26.dp)) { item.icon() }
    }
}

@Composable
internal fun BarButton(
    item: BarItem, current: Boolean, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 30.dp
) {
    var focused by remember { mutableStateOf(false) }
    val tint = when {
        focused -> pillContent(true)
        current -> NuvioTheme.colors.Secondary
        else -> NuvioTheme.colors.TextPrimary.copy(alpha = 0.82f)
    }
    Row(
        modifier = modifier
            .height(height)
            .widthIn(min = 30.dp)
            .then(if (focused) Modifier.pillControl(true) else Modifier.clip(CircleShape))
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = item.onClick)
            .semantics { contentDescription = item.label }
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(16.dp)) {
            CompositionLocalProvider(LocalContentColor provides tint) { item.icon() }
            if (item.badge) Box(Modifier.align(Alignment.TopEnd).size(5.dp).background(NuvioTheme.colors.Error, CircleShape))
        }
        AnimatedVisibility(
            focused,
            enter = expandHorizontally(tween(180)) + fadeIn(tween(180)),
            exit = shrinkHorizontally(tween(140)) + fadeOut(tween(90))
        ) {
            LauncherText(item.label, Modifier.padding(start = 7.dp, end = 4.dp), size = 13f, weight = FontWeight.SemiBold, color = pillContent(true))
        }
    }
}

@Composable
internal fun rememberClock(use24h: Boolean): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L + 20L)
        }
    }
    return formatClock(now, use24h)
}

@Composable
private fun WeatherLine(city: WeatherCity, fahrenheit: Boolean, trailerOn: () -> Boolean, modifier: Modifier) {
    val weather by produceState(LauncherWeather.cached(city), city) {
        value = LauncherWeather.cached(city)
        while (true) {
            value = LauncherWeather.now(city) ?: value
            delay(if (value == null) 60_000L else LauncherWeather.FRESH_MS)
        }
    }
    val w = weather ?: return
    val words = when (w.sky) {
        Sky.CLEAR -> R.string.launcher_sky_sunny
        Sky.CLEAR_NIGHT -> R.string.launcher_sky_clear
        Sky.PARTLY_CLOUDY -> R.string.launcher_sky_partly
        Sky.CLOUDY -> R.string.launcher_sky_cloudy
        Sky.FOG -> R.string.launcher_sky_fog
        Sky.DRIZZLE -> R.string.launcher_sky_drizzle
        Sky.RAIN -> R.string.launcher_sky_rain
        Sky.SNOW -> R.string.launcher_sky_snow
        Sky.STORM -> R.string.launcher_sky_storm
    }
    val music by com.nuvio.tv.music.MusicPlayer.stableState.collectAsStateNow()
    val trailer by rememberUpdatedState(trailerOn)
    val playing by remember { derivedStateOf { trailer() || SmallWindow.open } }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        WeatherIcon(w.sky, still = playing || music.isPlaying, Modifier.size(17.dp))
        LauncherText("${w.degrees(fahrenheit)}°", size = 12.5f, weight = FontWeight.SemiBold, shadow = true)
        LauncherText(stringResource(words), size = 12.5f, color = NuvioTheme.colors.TextSecondary, shadow = true)
    }
}

// ---------------------------------------------------------------- shortcuts

@Composable
internal fun rememberShortcuts(on: Boolean, openInputs: (List<TvInputInfo>) -> Unit): List<BarItem> {
    val context = LocalContext.current
    val inputs = stringResource(R.string.launcher_inputs)
    val wifi = stringResource(R.string.launcher_wifi)
    val tv = stringResource(R.string.launcher_tv_settings)
    val gone = stringResource(R.string.launcher_cannot_open)
    return remember(on, context, inputs, wifi, tv) {
        if (!on) return@remember emptyList()
        fun open(action: String) {
            HomeButton.openingSettings()
            if (runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) {
                android.widget.Toast.makeText(context, gone, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        buildList {
            if (HomeButton.kind(context) != TvKind.FIRE_TV && hdmiInputs(context).isNotEmpty()) {
                add(BarItem("inputs", inputs, icon = { BarIcon(Icons.Outlined.Input) }) { openInputs(hdmiInputs(context)) })
            }
            add(BarItem("wifi", wifi, icon = { BarIcon(Icons.Outlined.Wifi) }) { open(Settings.ACTION_WIFI_SETTINGS) })
            add(BarItem("tv", tv, icon = { BarIcon(Icons.Outlined.Settings) }) { open(Settings.ACTION_SETTINGS) })
        }
    }
}

@Composable
private fun BarIcon(image: ImageVector) = Icon(image, null, Modifier.fillMaxSize(), tint = LocalContentColor.current)

/** The TV's own sockets. A box or stick has none, and then there is no Inputs button. */
private fun hdmiInputs(context: Context): List<TvInputInfo> = runCatching {
    (context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager)?.tvInputList.orEmpty().filter { it.isPassthroughInput }
}.getOrDefault(emptyList())

@Composable
internal fun InputsDialog(inputs: List<TvInputInfo>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    LauncherMenu(
        stringResource(R.string.launcher_inputs),
        inputs.map { input ->
            (input.loadLabel(context)?.toString() ?: input.id) to {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(input.id))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                Unit
            }
        },
        onDismiss
    )
}

/** A short list of things to do, in the app's usual dialog. */
@Composable
internal fun LauncherMenu(title: String, choices: List<Pair<String, () -> Unit>>, onDismiss: () -> Unit) {
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    com.nuvio.tv.ui.components.NuvioDialog(onDismiss = onDismiss, title = title) {
        choices.forEachIndexed { index, (name, act) ->
            androidx.tv.material3.Button(
                onClick = { onDismiss(); act() },
                modifier = Modifier.fillMaxWidth().then(if (index == 0) Modifier.focusRequester(first) else Modifier),
                colors = androidx.tv.material3.ButtonDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundCard, contentColor = NuvioTheme.colors.TextPrimary
                )
            ) { Text(name) }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

/** Move and hide for the row you are on, inside a menu that already has other things in it. */
@Composable
internal fun LauncherRowButtons(onDismiss: () -> Unit) {
    val row = LauncherRowActions.current ?: return
    listOf(R.string.launcher_row_move to row.move, R.string.launcher_row_hide to row.hide).forEach { (name, act) ->
        androidx.tv.material3.Button(
            onClick = { onDismiss(); act() },
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.tv.material3.ButtonDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundCard, contentColor = NuvioTheme.colors.TextPrimary
            )
        ) { Text(stringResource(name)) }
    }
}

/** The same two, for a menu made of a list. Empty while rows can't be arranged. */
@Composable
internal fun launcherRowChoices(): List<Pair<String, () -> Unit>> {
    val row = LauncherRowActions.current ?: return emptyList()
    return listOf(stringResource(R.string.launcher_row_move) to row.move, stringResource(R.string.launcher_row_hide) to row.hide)
}

/** What the buttons do while a row is being moved. */
@Composable
internal fun MovingRowHint(modifier: Modifier = Modifier) = Box(
    modifier
        .clip(CircleShape)
        .background(NuvioTheme.colors.BackgroundElevated)
        .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape)
        .padding(horizontal = 18.dp, vertical = 8.dp)
) { LauncherText(stringResource(R.string.launcher_row_moving), size = 13f, weight = FontWeight.SemiBold) }

// ---------------------------------------------------------------- the banner

/** [text] ending after each of its sentences, the longest first, without the very short ones. */
internal fun wholeSentences(text: String, least: Int = 70): List<String> =
    (text.length - 2 downTo least)
        .filter { text[it] in ".!?" && text[it + 1].isWhitespace() }
        .map { text.substring(0, it + 1) }

/** A way to write a description: this much of it, at this size, on this many lines. */
internal data class DescriptionFit(val text: String, val size: Float, val lineHeight: Float, val lines: Int)

/**
 * All of the description if it fits, a little smaller when it has to be, or else as many whole sentences
 * as do. One very long sentence gets a fourth line instead of ending in dots.
 */
internal fun fitDescription(text: String, fits: (DescriptionFit) -> Boolean): DescriptionFit {
    val smallest = DescriptionFit(text, 11f, 13.5f, 4)
    return listOf(DescriptionFit(text, 13f, 18f, 3), DescriptionFit(text, 12f, 18f, 3)).firstOrNull(fits)
        ?: wholeSentences(text).map { DescriptionFit(it, 12f, 18f, 3) }.firstOrNull(fits)
        ?: smallest
}

/** The description of the title at the top of Home. It never takes more than [DESCRIPTION_HEIGHT]. */
@Composable
internal fun LauncherDescription(text: String, modifier: Modifier = Modifier) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyMedium
    val density = LocalDensity.current
    val fit = remember(text, style, density) {
        val width = with(density) { DESCRIPTION_WIDTH.roundToPx() }
        fitDescription(text.trim()) {
            !measurer.measure(
                it.text, style.merge(TextStyle(fontSize = it.size.sp, lineHeight = it.lineHeight.sp, letterSpacing = 0.sp)),
                maxLines = it.lines, constraints = androidx.compose.ui.unit.Constraints(maxWidth = width), density = density
            ).hasVisualOverflow
        }
    }
    LauncherText(fit.text, modifier.widthIn(max = DESCRIPTION_WIDTH), size = fit.size, maxLines = fit.lines, lineHeight = fit.lineHeight, shadow = true)
}

private val DESCRIPTION_WIDTH = 425.dp
private val DESCRIPTION_HEIGHT = 54.dp

/** The rotating title: its logo, a line about it, Play and Details. */
@Composable
internal fun LauncherBannerBlock(
    state: LauncherHomeState,
    title: BannerTitle,
    count: Int,
    onPlay: (BannerTitle) -> Unit,
    onDetails: (BannerTitle) -> Unit,
    onDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(state.wantsBanner) {
        if (!state.wantsBanner) return@LaunchedEffect
        withFrameNanos { }
        runCatching { state.playFocus.requestFocus() }
        state.wantsBanner = false
    }
    Column(modifier.width(430.dp)) {
        Crossfade(title, animationSpec = tween(360), label = "launcherBanner") { shown -> BannerWords(shown) }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .onFocusChanged { state.bannerFocused = it.hasFocus }
                .focusProperties { onEnter = { if (!state.wantsBanner) cancelFocusChange() } }
                .focusGroup()
                .onPreviewKeyEvent { e ->
                    when (e.key) {
                        Key.DirectionDown -> { if (e.type == KeyEventType.KeyDown) onDown(); true }
                        Key.DirectionUp -> { if (e.type == KeyEventType.KeyDown && !state.openMusic() && !LauncherSettings.state.value.sideMenu) state.openBar(); true }
                        else -> false
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BannerButton(
                stringResource(R.string.launcher_play), Icons.Filled.PlayArrow,
                Modifier.focusRequester(state.playFocus).onPreviewKeyEvent { e ->
                    (e.key == Key.DirectionLeft).also { if (it && e.type == KeyEventType.KeyDown) state.openBar() }
                }
            ) { onPlay(title) }
            BannerButton(
                stringResource(R.string.launcher_details), null,
                Modifier.onPreviewKeyEvent { e ->
                    (e.key == Key.DirectionRight).also { if (it && e.type == KeyEventType.KeyDown) state.turn(1, count) }
                }
            ) { onDetails(title) }
        }
    }
}

@Composable
private fun BannerWords(title: BannerTitle) {
    Column {
        var logoFailed by remember(title.logo) { mutableStateOf(false) }
        // With a line under it, the logo is smaller by as much, so the buttons stay where they are.
        val logoHeight = if (title.reason != null) 50.dp else 71.dp
        Box(Modifier.height(logoHeight).widthIn(max = 430.dp), contentAlignment = Alignment.BottomStart) {
            if (title.logo != null && !logoFailed) {
                AsyncImage(
                    model = title.logo, contentDescription = title.name, contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart, onError = { logoFailed = true },
                    modifier = Modifier.height(logoHeight).width(if (title.reason != null) 260.dp else 320.dp)
                )
            } else {
                val long = title.name.length > 20
                if (title.reason != null) LauncherText(title.name, size = if (long) 24f else 32f, weight = FontWeight.Bold, shadow = true)
                else LauncherText(title.name, size = if (long) 27f else 38f, weight = FontWeight.Bold, maxLines = 2, shadow = true, lineHeight = if (long) 32f else 42f)
            }
        }
        if (title.reason != null) LauncherText(
            title.reason, Modifier.padding(top = 5.dp).height(16.dp), size = 12.5f, lineHeight = 16f,
            weight = FontWeight.SemiBold, color = NuvioTheme.colors.Secondary, shadow = true
        )
        Spacer(Modifier.height(9.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LauncherText(
                stringResource(
                    when (title.source) {
                        BannerSource.TRENDING -> R.string.launcher_chip_trending
                        BannerSource.TOP -> R.string.launcher_chip_top
                        BannerSource.CURIO -> R.string.launcher_chip_curio
                    }
                ),
                Modifier.clip(RoundedCornerShape(5.dp)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 7.dp, vertical = 2.dp),
                size = 11f, weight = FontWeight.SemiBold
            )
            val facts = listOfNotNull(title.year?.toString(), title.runtimeMinutes?.takeIf { it > 0 }?.let { stringResource(R.string.launcher_runtime, it) }) + title.genres
            LauncherText(facts.joinToString("  ·  "), Modifier.padding(start = 9.dp), size = 12.5f, color = NuvioTheme.colors.TextSecondary, shadow = true)
        }
        Spacer(Modifier.height(6.dp))
        // Three lines are always kept, so the buttons don't move as the titles change.
        Box(Modifier.height(DESCRIPTION_HEIGHT)) { LauncherDescription(title.overview.orEmpty()) }
    }
}

@Composable
private fun BannerButton(label: String, icon: ImageVector?, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .height(33.dp)
            .pillControl(focused)
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 5.dp).size(16.dp), tint = pillContent(focused))
        LauncherText(label, size = 14f, weight = FontWeight.SemiBold, color = pillContent(focused), shadow = pillShadow(focused))
    }
}

/** The gray buttons over a dark and a bright picture, for choosing how see-through they are in Settings. */
@Composable
internal fun ButtonsPreview(modifier: Modifier = Modifier) {
    val dark = listOf(Color(0xFF24324A), Color(0xFF101218))
    val bright = listOf(Color(0xFFF3C78A), Color(0xFF7FB4D6))
    Column(modifier) {
        listOf(dark, bright).forEach { colors ->
            Row(
                Modifier.fillMaxWidth().weight(1f).background(androidx.compose.ui.graphics.Brush.linearGradient(colors)),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PreviewButton(stringResource(R.string.launcher_play), Icons.Filled.PlayArrow, true)
                PreviewButton(stringResource(R.string.launcher_details), null, false)
                PreviewButton(null, Icons.Outlined.Apps, false)
            }
        }
    }
}

@Composable
private fun PreviewButton(label: String?, icon: ImageVector?, focused: Boolean) = Row(
    Modifier.height(33.dp).pillControl(focused).padding(horizontal = if (label == null) 8.dp else 18.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    if (icon != null) Icon(icon, null, Modifier.padding(end = if (label == null) 0.dp else 5.dp).size(if (label == null) 17.dp else 16.dp), tint = pillContent(focused))
    if (label != null) LauncherText(label, size = 14f, weight = FontWeight.SemiBold, color = pillContent(focused), shadow = pillShadow(focused))
}

/** Which of the banner's titles is up: the dot in the middle, with the ones around it getting smaller. */
@Composable
internal fun LauncherBannerDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    if (count < 2) return
    // With enough titles the dots go around, so there are as many before the first one as after it.
    val around = count >= 8
    var last by remember(count) { mutableIntStateOf(current) }
    var place by remember(count) { mutableIntStateOf(current) }
    LaunchedEffect(count, current) {
        val by = current - last
        last = current
        place += if (!around) by else Math.floorMod(by + count / 2, count) - count / 2
    }
    val at by animateFloatAsState(place.toFloat(), tween(300), label = "launcherDots")
    val on = NuvioTheme.colors.Secondary
    androidx.compose.foundation.Canvas(modifier.size(62.dp, 6.dp)) {
        val step = 9.5.dp.toPx()
        val middle = Math.round(at)
        for (dot in middle - 4..middle + 4) {
            if (!around && dot !in 0 until count) continue
            val away = kotlin.math.abs(dot - at)
            val scale = dotScale(away)
            if (scale <= 0f) continue
            drawCircle(
                color = androidx.compose.ui.graphics.lerp(on, Color.White.copy(alpha = 0.34f), away.coerceAtMost(1f)),
                radius = 2.5.dp.toPx() * scale,
                center = androidx.compose.ui.geometry.Offset(size.width / 2f + (dot - at) * step, size.height / 2f)
            )
        }
    }
}

/** How big a dot is by how far it is from the middle: 1, .9, .65, .4, then gone. */
internal fun dotScale(away: Float): Float {
    val steps = floatArrayOf(1f, 0.9f, 0.65f, 0.4f, 0f)
    val index = away.toInt()
    if (index >= steps.lastIndex) return 0f
    return steps[index] + (steps[index + 1] - steps[index]) * (away - index)
}
