package com.nuvio.tv.ui.screens.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.curio.CurioReaction
import com.nuvio.tv.ui.screens.curio.DoubleThumbUpIcon
import com.nuvio.tv.ui.theme.NuvioPrimitives
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val FOCUS_TRIES = 12
private const val FOCUS_TRY_MS = 150L
private const val ICON_DP = 104
private const val BUTTON_ICON_DP = 18
private const val DOTS = 10
private const val EDGE_LAYERS = 4

/**
 * "How was it?" at the end of a film or a season.
 *
 * No box: the title, the question and three answers sit at the bottom left on a soft fade, like the title
 * info screen, so the picture stays visible and the suggestions that follow feel like the same screen. The
 * highlighted answer takes the theme's color. The thin bar shows how long it stays up: [seconds], starting over with every
 * move between the answers ([moves], counted by the caller through [onMove]).
 *
 * Once [rated], the text fades and the answer's icon flies to the middle of the screen; [onCelebrated] is
 * called when that is over. When all this shows is decided by the caller; this only draws it.
 */
@Composable
fun CurioRatingCard(
    title: String,
    logo: String?,
    seconds: Int,
    rated: CurioReaction?,
    moves: Int,
    onMove: () -> Unit,
    onReaction: (CurioReaction) -> Unit,
    onCelebrated: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val loveFocus = remember { FocusRequester() }
    val accent = NuvioTheme.colors.Secondary
    val shown = remember { Animatable(0f) }
    val timeLeft = remember { Animatable(1f) }
    val iconCenters = remember { mutableStateMapOf<CurioReaction, Offset>() }
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(rated != null) { shown.animateTo(if (rated == null) 1f else 0f, tween(if (rated == null) 350 else 200)) }
    LaunchedEffect(title, moves) { timeLeft.snapTo(1f); timeLeft.animateTo(0f, tween(seconds * 1_000, easing = LinearEasing)) }
    // The card arrives on its own, so focus has to be put on it deliberately. The page behind it is
    // often only just opening and takes the focus for itself, so for a moment the card takes it back.
    LaunchedEffect(title) {
        withFrameNanos { }
        repeat(FOCUS_TRIES) {
            if (!focused) runCatching { loveFocus.requestFocus() }
            delay(FOCUS_TRY_MS)
        }
    }
    BackHandler { if (rated == null) onDismiss() else onCelebrated() }

    Box(
        modifier
            .fillMaxSize()
            .onFocusChanged { focused = it.hasFocus }
            .onPreviewKeyEvent { event ->
                // Back closes the card and must not also leave the page behind it.
                if (event.key == Key.Back) {
                    if (event.type == KeyEventType.KeyUp) { if (rated == null) onDismiss() else onCelebrated() }
                    return@onPreviewKeyEvent true
                }
                if (rated == null && event.type == KeyEventType.KeyDown &&
                    (event.key == Key.DirectionLeft || event.key == Key.DirectionRight)
                ) onMove()
                // One answer is enough: nothing else reacts while its icon plays.
                rated != null
            }
    ) {
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .graphicsLayer { alpha = shown.value }
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent, 0.45f to Color.Black.copy(alpha = 0.5f), 1f to Color.Black.copy(alpha = 0.88f)
                    )
                )
                .padding(start = NuvioTheme.spacing.huge, end = NuvioTheme.spacing.huge, top = 120.dp, bottom = 40.dp)
        ) {
            TitleOrLogo(title, logo)
            Text(
                text = stringResource(R.string.curio_rate_question),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                modifier = Modifier.padding(top = NuvioTheme.spacing.md, bottom = NuvioTheme.spacing.md),
            )
            // Love it first and focused, so the usual answer is one press away; Left and Right reach the others.
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                listOf(
                    CurioReaction.Loved to R.string.curio_rate_love,
                    CurioReaction.Liked to R.string.curio_rate_like,
                    CurioReaction.Hidden to R.string.curio_rate_not_for_me,
                ).forEachIndexed { index, (reaction, label) ->
                    RateButton(
                        reaction = reaction,
                        label = stringResource(label),
                        onIconPlaced = { iconCenters[reaction] = it },
                        onClick = { if (rated == null) onReaction(reaction) },
                        modifier = if (index == 0) Modifier.focusRequester(loveFocus) else Modifier,
                    )
                }
            }
            Spacer(Modifier.height(NuvioTheme.spacing.md))
            Box(
                Modifier.size(width = 352.dp, height = 3.dp).clip(RoundedCornerShape(2.dp)).drawBehind {
                    drawRect(Color.White.copy(alpha = 0.16f))
                    drawRect(accent, size = size.copy(width = size.width * timeLeft.value))
                }
            )
        }
        if (rated != null) RatedIcon(rated, iconCenters[rated], accent, onCelebrated, Modifier.align(Alignment.Center))
    }
}

@Composable
private fun TitleOrLogo(title: String, logo: String?) {
    var failed by remember(logo) { mutableStateOf(false) }
    if (!logo.isNullOrBlank() && !failed) AsyncImage(
        model = logo,
        contentDescription = title,
        contentScale = ContentScale.Fit,
        alignment = Alignment.BottomStart,
        modifier = Modifier.height(64.dp).widthIn(max = 320.dp),
        onError = { failed = true },
    ) else Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = Color.White.copy(alpha = 0.8f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RateButton(
    reaction: CurioReaction,
    label: String,
    onIconPlaced: (Offset) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val content = if (focused) NuvioTheme.colors.OnSecondary else Color.White
    Card(
        onClick = onClick,
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        colors = CardDefaults.colors(
            containerColor = NuvioPrimitives.neutral875.copy(alpha = 0.85f),
            focusedContainerColor = NuvioTheme.colors.Secondary,
        ),
        shape = CardDefaults.shape(shape = RoundedCornerShape(NuvioTheme.radii.md)),
        scale = CardDefaults.scale(focusedScale = 1.04f),
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = NuvioTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
        ) {
            Box(Modifier.onGloballyPositioned { onIconPlaced(it.boundsInRoot().center) }) {
                ReactionIcon(reaction, content, BUTTON_ICON_DP)
            }
            Text(text = label, color = content, fontSize = 14.sp, maxLines = 1)
        }
    }
}

@Composable
private fun ReactionIcon(reaction: CurioReaction, tint: Color, sizeDp: Int) = when (reaction) {
    CurioReaction.Loved -> DoubleThumbUpIcon(tint = tint, size = sizeDp.dp)
    else -> Icon(
        imageVector = if (reaction == CurioReaction.Liked) Icons.Filled.ThumbUp else Icons.Filled.ThumbDown,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(sizeDp.dp),
    )
}

/**
 * The answer's icon, flying from its button at [from] to the middle of the screen. A good rating lands with a
 * ring and a burst of dots, and Love it beats once more; "Not for me" just nods and drops away.
 *
 * It looks solid: the icon turns to face the screen as it flies in, darker copies behind it give it a thick
 * edge, a soft shadow lies under it, and every other dot flies toward the viewer. Everything moves in the draw
 * step only and nothing is blurred, so a frame costs a few flat icons and circles even on a slow box.
 */
@Composable
internal fun RatedIcon(reaction: CurioReaction, from: Offset?, accent: Color, onDone: () -> Unit, modifier: Modifier) {
    val fly = remember { Animatable(0f) }
    val grow = remember { Animatable(BUTTON_ICON_DP / ICON_DP.toFloat()) }
    val burst = remember { Animatable(0f) }
    val tilt = remember { Animatable(0f) }
    val leave = remember { Animatable(0f) }
    var center by remember { mutableStateOf<Offset?>(null) }
    val done by rememberUpdatedState(onDone)
    val good = reaction != CurioReaction.Hidden
    val edge = remember(accent) { lerp(accent, Color.Black, 0.45f) }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        coroutineScope {
            launch { fly.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
            launch { grow.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow)) }
            launch {
                delay(360)
                if (good) burst.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
                else {
                    tilt.animateTo(14f, tween(130))
                    tilt.animateTo(-8f, tween(150))
                    tilt.animateTo(0f, tween(130))
                }
            }
            if (reaction == CurioReaction.Liked) launch {
                delay(300)
                tilt.animateTo(-14f, tween(140))
                tilt.animateTo(0f, spring(dampingRatio = 0.4f))
            }
        }
        if (reaction == CurioReaction.Loved) {
            grow.animateTo(1.18f, tween(110))
            grow.animateTo(1f, tween(150))
        }
        delay(120)
        leave.animateTo(1f, tween(240))
        done()
    }

    Box(
        modifier
            .size((ICON_DP * 3).dp)
            .onGloballyPositioned { center = it.boundsInRoot().center }
            .drawBehind {
                val lit = fly.value * (1f - leave.value)
                val wide = ICON_DP.dp.toPx() * 0.62f * grow.value
                if (lit > 0f) scale(1f, 0.28f, pivot = this.center + Offset(0f, wide)) {
                    val at = this@drawBehind.center + Offset(0f, wide)
                    drawCircle(
                        Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent), at, wide),
                        radius = wide, center = at, alpha = lit
                    )
                }
                val t = burst.value
                if (t <= 0f || t >= 1f) return@drawBehind
                val reach = ICON_DP.dp.toPx() * (0.55f + 0.85f * t)
                val fade = 1f - t
                drawCircle(accent.copy(alpha = 0.7f * fade), radius = reach * 0.8f, style = Stroke(5.dp.toPx() * fade))
                for (i in 0 until DOTS) {
                    val angle = 2 * PI * i / DOTS
                    // The near dots fly farther and grow on the way; the far ones stay behind and shrink.
                    val near = i % 2 == 0
                    drawCircle(
                        if (near) accent.copy(alpha = fade) else Color.White.copy(alpha = fade * 0.7f),
                        radius = if (near) 5.dp.toPx() * (1f + 1.1f * t) else 4.dp.toPx() * (1f - 0.6f * t),
                        center = this.center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * reach * (if (near) 1.12f else 0.8f),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.graphicsLayer {
                val to = center
                val rest = 1f - fly.value
                // Up a little sooner than across, so it arcs instead of sliding.
                translationX = if (from != null && to != null) (from.x - to.x) * rest else 0f
                translationY = (if (from != null && to != null) (from.y - to.y) * rest * sqrt(rest) else 0f) +
                    if (good) 0f else leave.value * 60.dp.toPx()
                scaleX = grow.value * if (good) 1f + 0.25f * leave.value else 1f
                scaleY = scaleX
                rotationZ = tilt.value
                rotationY = turn(rest)
                rotationX = 28f * rest + tilt.value * 0.8f
                cameraDistance = 9f
                alpha = 1f - leave.value
            }
        ) {
            // The thick edge: copies a little lower each, sliding to the side the icon is turned away from.
            for (layer in EDGE_LAYERS downTo 1) Box(
                Modifier.graphicsLayer {
                    translationX = layer * 1.8.dp.toPx() * sin(turn(1f - fly.value) * PI.toFloat() / 180f)
                    translationY = layer * 1.6.dp.toPx() * fly.value
                }
            ) { ReactionIcon(reaction, edge, ICON_DP) }
            ReactionIcon(reaction, Color.White, ICON_DP)
        }
    }
}

/** How far the flying icon is turned sideways, in degrees: one swing past the front, facing it at the end. */
private fun turn(rest: Float): Float = -75f * rest * rest + 40f * rest * (1f - rest)
