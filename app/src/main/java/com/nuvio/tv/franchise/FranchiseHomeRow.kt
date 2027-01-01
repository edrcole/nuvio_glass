package com.nuvio.tv.franchise

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.livetv.home.HomeLiveRowStyle
import com.nuvio.tv.livetv.home.HomeRowScroll
import com.nuvio.tv.livetv.home.LocalLiveTvHomeActions
import com.nuvio.tv.livetv.home.RowTitle
import com.nuvio.tv.ui.components.LocalAppleTvBorderEnabled
import com.nuvio.tv.ui.components.LocalAppleTvCardStyleEnabled
import com.nuvio.tv.ui.components.LocalAppleTvDepthEnabled
import com.nuvio.tv.ui.components.appleTvFocusBorderOverlay
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FranchiseViewModel @Inject constructor(val repository: FranchiseRepository) : ViewModel()

/** What Home's big picture shows for the highlighted franchise. */
@Immutable
data class FranchiseHero(val title: String, val logo: String?, val meta: String, val line: String, val backdrop: String?)

/** Which poster of the franchise row was last highlighted, so coming back lands on it. */
object FranchiseHomeFocus {
    const val BUILD = "build"
    val hero = MutableStateFlow<FranchiseHero?>(null)
    @Volatile var tile: String? = null

    /** A road map was opened from Home: the highlight belongs on its poster when Home is back. */
    @Volatile var returning = false
}

internal const val COVER_W = 188f
internal const val COVER_H = 282f
/** How wide [RoadCover] is made for. Another size is had by changing the density. */
internal val roadCoverWidth get() = COVER_W.u

/** The Franchise Road Maps row on Home: one poster to build and manage them, then a poster per franchise. */
@Composable
internal fun FranchiseHomeRow(
    title: String,
    style: HomeLiveRowStyle,
    modifier: Modifier,
    /** Home wants this row to take the highlight. */
    focusPending: () -> Boolean,
    onRowFocused: () -> Unit,
    viewModel: FranchiseViewModel = hiltViewModel()
) {
    val covers by viewModel.repository.covers.collectAsStateWithLifecycle()
    val actions = LocalLiveTvHomeActions.current
    val list = covers
    // Posters follow the size chosen for Home's own; wide cards have no matching height, so those keep the usual one.
    val scale = if (style.landscape) 1f else ((style.posterHeight ?: style.portraitHeight) / COVER_H.u).coerceIn(0.6f, 1.8f)
    val requesters = remember { HashMap<String, FocusRequester>() }
    // Arriving for the first time lands on the first poster, not on whichever is nearest below.
    val entry = list?.let { l -> FranchiseHomeFocus.tile?.takeIf { t -> t == FranchiseHomeFocus.BUILD || l.any { it.pack.id == t } } ?: FranchiseHomeFocus.BUILD }
    val fallback = if (entry == null) FocusRequester.Default else requesters.getOrPut(entry) { FocusRequester() }
    Column(modifier = modifier.focusRestorer(fallback).focusGroup().fillMaxWidth()) {
        RowTitle(title, style)
        if (list == null) {
            Row(Modifier.padding(start = style.startPadding, top = 4.u, bottom = 4.u), Arrangement.spacedBy(style.cardSpacing)) {
                repeat(5) { Box(Modifier.size(COVER_W.u * scale, COVER_H.u * scale).background(RoadColors.Ink3, RoundedCornerShape(style.cornerRadius))) }
            }
            return@Column
        }
        val ids = remember(list) { listOf(FranchiseHomeFocus.BUILD) + list.map { it.pack.id } }
        var focused by remember { mutableStateOf<String?>(null) }
        val state = rememberLazyListState(ids.indexOf(FranchiseHomeFocus.tile).coerceAtLeast(0))
        val scope = rememberCoroutineScope()

        val pending = focusPending()
        LaunchedEffect(pending) {
            if (!pending && !FranchiseHomeFocus.returning) return@LaunchedEffect
            val target = FranchiseHomeFocus.tile?.takeIf { it in ids } ?: ids.first()
            state.scrollToItem(ids.indexOf(target))
            var tries = 0
            while (focused != target && tries++ < 30) {
                withFrameNanos { }
                runCatching { requesters[target]?.requestFocus() }
            }
            FranchiseHomeFocus.returning = false
        }

        val appleTvStyle = LocalAppleTvCardStyleEnabled.current
        HomeRowScroll(style.startPadding) {
            LazyRow(
                state = state,
                contentPadding = PaddingValues(
                    start = style.startPadding,
                    end = style.startPadding,
                    top = if (appleTvStyle) 14.dp else 6.u,
                    bottom = if (appleTvStyle) 18.dp else 6.u
                ),
                horizontalArrangement = Arrangement.spacedBy(if (appleTvStyle) 22.dp else style.cardSpacing)
            ) {
                itemsIndexed(ids, key = { _, id -> id }) { index, id ->
                    val cover = list.getOrNull(index - 1)
                    val requester = remember(id) { requesters.getOrPut(id) { FocusRequester() } }
                    HomeTile(
                        focused = focused == id, style = style, scale = scale,
                        label = cover?.let { it.pack.name + ", " + progressLine(it) } ?: stringResource(R.string.road_hub_tile),
                        modifier = Modifier.focusRequester(requester).onFocusChanged {
                            if (it.isFocused) {
                                focused = id
                                FranchiseHomeFocus.tile = id
                                onRowFocused()
                                scope.launch { runCatching { state.animateScrollToItem(index) } }
                            } else if (focused == id) focused = null
                        },
                        onClick = {
                            FranchiseHomeFocus.returning = true
                            if (cover != null) actions.openFranchise(id) else actions.openRoadBuilder()
                        }
                    ) {
                        if (cover != null) Cover(cover, viewModel.repository.emblem(cover.pack.emblem), viewModel.repository.logo(cover.pack.id)) else ToolTile()
                    }
                }
            }
        }

        val at = focused?.let { f -> list.firstOrNull { it.pack.id == f } }
        val hero = when {
            at != null -> heroOf(at, viewModel.repository.logo(at.pack.id))
            focused != null -> FranchiseHero(stringResource(R.string.road_hub_tile), null, "", stringResource(R.string.road_hub_line), null)
            else -> null
        }
        LaunchedEffect(hero) {
            if (hero == null) return@LaunchedEffect
            // A quick run along the row doesn't load every picture on the way.
            delay(120)
            FranchiseHomeFocus.hero.value = hero
        }
    }
}

@Composable
private fun heroOf(c: FranchiseCover, logo: String?): FranchiseHero {
    val up = c.nextUp
    val title = up?.let { listOfNotNull(it.node.title, it.episodeLabel).joinToString(" ") }
    return FranchiseHero(
        title = c.pack.name,
        logo = logo,
        meta = listOf(
            progressLine(c),
            pluralStringResource(R.plurals.franchise_routes, c.pack.routes.size, c.pack.routes.size),
            routeName(c.pack, c.route)
        ).joinToString(" · "),
        line = when {
            up == null -> stringResource(R.string.franchise_caught_up)
            up.status == StopStatus.IN_PROGRESS -> stringResource(R.string.franchise_line_continue, title!!)
            c.watched > 0 -> stringResource(R.string.franchise_line_next, title!!)
            else -> stringResource(R.string.franchise_line_start, title!!)
        },
        backdrop = artOf((up ?: c.stops.last()).node, "background")
    )
}

@Composable
internal fun progressLine(c: FranchiseCover): String =
    if (c.watched > 0) stringResource(R.string.franchise_n_of_m_watched, c.watched, c.stops.size)
    else pluralStringResource(R.plurals.franchise_titles, c.stops.size, c.stops.size)

@Composable
private fun HomeTile(
    focused: Boolean, style: HomeLiveRowStyle, scale: Float, label: String, modifier: Modifier, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit
) {
    val appleTvStyle = LocalAppleTvCardStyleEnabled.current
    val appleTvDepth = LocalAppleTvDepthEnabled.current
    val appleTvBorder = LocalAppleTvBorderEnabled.current
    // The poster is drawn scaled; its corners stay the size of the other rows'.
    val corner = (if (appleTvStyle) 16.dp else style.cornerRadius) / scale
    val shape = RoundedCornerShape(corner)
    val ring = NuvioTheme.focusRing.brush()
    val animatedScale by animateFloatAsState(
        targetValue = if (appleTvStyle) {
            if (focused) 1.09f else 1f
        } else {
            if (focused) 1.03f else 1f
        },
        animationSpec = if (appleTvStyle) {
            spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
        } else {
            spring(stiffness = Spring.StiffnessMedium)
        },
        label = "franchiseTileScale"
    )
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale.coerceAtMost(1f))) {
    Box(
        modifier = Modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer { scaleX = animatedScale; scaleY = animatedScale }
    ) {
    Box(
        modifier.size(COVER_W.u, COVER_H.u)
            .then(
                if (appleTvStyle && appleTvDepth && focused) {
                    Modifier.shadow(
                        elevation = (24.dp / scale),
                        shape = shape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.85f),
                        spotColor = Color.Black.copy(alpha = 0.85f)
                    )
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .semantics { contentDescription = label }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .then(Modifier.drawBehind { drawRect(RoadColors.Ink3) })
            .appleTvFocusBorderOverlay(
                enabled = appleTvStyle && appleTvBorder && focused,
                cornerRadius = corner
            ),
        content = content
    )
    // Standard (non-Apple-TV) theme focus ring, drawn inside the poster's edge.
    if (!appleTvStyle && focused) Box(
        Modifier.size(COVER_W.u, COVER_H.u).drawBehind {
            val w = 3.u.toPx()
            drawRoundRect(ring, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(corner.toPx()), style = Stroke(w))
        }
    )
    }
    }
}

@Composable
private fun BoxScope.Cover(c: FranchiseCover, emblem: String, logo: String?) {
    val made = c.pack.origin != RoadOrigin.APP
    val choice = if (made) RoadLogo.ofRoad(c.pack) else null
    RoadCover(
        c.pack.name, c.pack.accent, emblem, progressLine(c), if (made) RoadLogo.url(choice) else logo, c.share, c.pack.by?.let { stringResource(R.string.road_by, it) },
        packId = if (made) RoadLogo.packId(choice) else c.pack.id, made = made
    )
    if (c.isNew) DisplayText(
        stringResource(R.string.franchise_new), 17, color = RoadColors.Ink, spacing = .14f,
        modifier = Modifier.align(Alignment.TopStart).background(Color.White, RoundedCornerShape(bottomEnd = 6.u)).padding(12.u, 5.u, 12.u, 3.u)
    )
}

/**
 * A road map's poster: its emblem in the accent's light, its name, and its road lit as far as you've come.
 * [tag] is a strip across the top, [by] who made it. One somebody [made] has their title above the icon when a logo
 * takes the name's place.
 */
@Composable
internal fun BoxScope.RoadCover(
    name: String, accentColor: Int, emblem: String, line: String, logo: String? = null, share: Float = 0f, by: String? = null, tag: Pair<String, Color>? = null, packId: String = "", made: Boolean = false,
    /** Leaves its top corners free. */
    lower: Boolean = false,
    /** Stands in [line]'s place. */
    counts: (@Composable () -> Unit)? = null
) {
    val accent = Color(accentColor)
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val glow = Brush.radialGradient(
                listOf(accent.copy(alpha = 0.44f), Color.Transparent), Offset(size.width / 2, size.height * .25f), size.height * .48f
            )
            val k = size.width / COVER_W
            val road = Path().apply {
                moveTo(0f, 262f * k)
                cubicTo(30f * k, 254f * k, 48f * k, 270f * k, 78f * k, 266f * k)
                cubicTo(108f * k, 262f * k, 112f * k, 250f * k, 134f * k, 253f * k)
                cubicTo(156f * k, 256f * k, 166f * k, 276f * k, 188f * k, 270f * k)
            }
            val lit = Path()
            if (share > 0f) PathMeasure().apply { setPath(road, false) }.let { it.getSegment(0f, it.length * share, lit, true) }
            onDrawBehind {
                drawRect(lerp(RoadColors.Ink, accent, 0.09f))
                drawRect(glow)
                drawPath(road, Color(0xFF1C2322), style = Stroke(10f * k))
                drawPath(road, Color.White.copy(alpha = .3f), style = Stroke(k, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * k, 5f * k))))
                if (share > 0f) drawPath(lit, accent, style = Stroke(4f * k, cap = StrokeCap.Round))
            }
        }
    )
    var written by remember(logo) { mutableStateOf(logo == null) }
    val titled = made && !written
    Column(Modifier.fillMaxSize().padding(start = 4.u, end = 4.u, top = if (tag != null) 38.u else if (titled) (if (lower) 24.u else 12.u) else if (lower) 28.u else 18.u), horizontalAlignment = Alignment.CenterHorizontally) {
        if (titled) Box(Modifier.fillMaxWidth().padding(bottom = 6.u).height(38.u), contentAlignment = Alignment.Center) {
            DisplayText(name, if (name.length > 22) 16 else 19, Modifier.padding(horizontal = 8.u), spacing = .02f, line = 1f, align = TextAlign.Center, maxLines = 2)
        }
        Emblem(emblem, if (titled) (if (tag != null || lower) 48f else if (by != null) 56f else 72f) else if (tag != null || by != null) 70f else 84f, Brush.linearGradient(listOf(Color(0xFFB9CAC6), Color(0xFF4A5F5B))))
        val size = if (name.length > 18) 24 else 30
        Box(Modifier.padding(top = if (titled) 10.u else 6.u).height(if (titled) 58.u else if (tag != null || by != null) 84.u else 94.u), contentAlignment = Alignment.Center) {
            // DC's mark alone could be any of its worlds, so it is written out as well.
            if (written) DisplayText(name, size, Modifier.padding(horizontal = 8.u), line = 1f, align = TextAlign.Center, maxLines = 3)
            else if (packId == "dceu") Column(horizontalAlignment = Alignment.CenterHorizontally) {
                RoadImage(logo, Modifier.size(if (titled) 34.u else 62.u), scale = ContentScale.Fit, onMissing = { written = true })
                DisplayText(uiText("Extended Universe"), if (titled) 19 else 23, Modifier.padding(top = if (titled) 2.u else 5.u))
            } else RoadImage(logo, Modifier.fillMaxSize().padding(horizontal = if (titled) 10.u else 0.u), scale = ContentScale.Fit, onGone = { if (made && logo != null) RoadLogo.markGone(logo) }, onMissing = { written = true })
        }
        Spacer(Modifier.height(6.u))
        Box(Modifier.size(38.u, 3.u).background(accent))
        Spacer(Modifier.height(7.u))
        if (counts != null) counts() else DisplayText(line, 17, color = Color(0xFFC4C9C6), spacing = .07f, align = TextAlign.Center)
        if (by != null) BodyText(by, 14, Modifier.padding(horizontal = 6.u), color = Color(0xFFC4C9C6), align = TextAlign.Center)
    }
    if (tag != null) Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(RoadColors.Ink.copy(alpha = .85f)).padding(8.u, 6.u, 8.u, 4.u), contentAlignment = Alignment.Center) {
        DisplayText(tag.first, 16, color = tag.second, spacing = .06f, align = TextAlign.Center)
    }
}

@Composable
private fun BoxScope.ToolTile() {
    Column(
        Modifier.fillMaxSize().background(RoadColors.Ink2).drawBehind {
            drawRoundRect(
                RoadColors.LineStrong, cornerRadius = CornerRadius(6.u.toPx()),
                style = Stroke(3.u.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(9.u.toPx(), 7.u.toPx())))
            )
        }.padding(horizontal = 14.u),
        verticalArrangement = Arrangement.spacedBy(16.u, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(46.u).drawBehind {
            val k = size.width / 24f
            val s = Stroke(1.8f * k, cap = StrokeCap.Round)
            drawLine(RoadColors.Text, Offset(12f * k, 4f * k), Offset(12f * k, 20f * k), s.width, StrokeCap.Round)
            drawLine(RoadColors.Text, Offset(4f * k, 12f * k), Offset(20f * k, 12f * k), s.width, StrokeCap.Round)
        })
        DisplayText(stringResource(R.string.road_hub_tile), 24, line = 1f, spacing = .04f, align = TextAlign.Center, maxLines = 3)
    }
}
