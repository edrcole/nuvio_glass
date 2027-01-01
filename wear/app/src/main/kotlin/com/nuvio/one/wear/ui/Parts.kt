package com.nuvio.one.wear.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.nuvio.one.link.Item
import com.nuvio.one.wear.tvLink
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** A TV's picture by its id. Null until it arrives. */
@Composable
fun picture(id: String, px: Int, crest: Boolean = false): ImageBitmap? {
    if (id.isBlank()) return null
    var shown by remember(id, px, crest) { mutableStateOf(Drawn.now(id, px, crest)) }
    LaunchedEffect(id, px, crest) {
        if (id.startsWith(com.nuvio.one.wear.link.PHONE_ART)) {
            val ours = com.nuvio.one.wear.phoneMusic.pictures
            // Asked again when it doesn't come: a message can get lost on the way.
            while (shown == null) { val seen = ours.news.value; shown = Drawn.load(id, px, crest); if (shown == null) kotlinx.coroutines.withTimeoutOrNull(9_000) { ours.news.first { it != seen } } }
            return@LaunchedEffect
        }
        combine(tvLink.pictures.news, tvLink.now.map { it.via }.distinctUntilChanged()) { _, _ -> }.conflate().collect { Drawn.load(id, px, crest)?.let { shown = it } }
    }
    return shown
}

@Composable
fun T(text: String, size: TextUnit = 14.sp, color: Color = Color.White, weight: FontWeight = FontWeight.Normal, lines: Int = 1, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Center) {
    // Text that doesn't fit gets smaller, and one line more when it is still too long, before anything is cut off.
    var tries by remember(text, size, lines) { mutableStateOf(0) }
    val shown = size * (1f - .08f * minOf(tries, 3))
    Text(text, modifier, color = color, fontSize = shown, fontWeight = weight, maxLines = if (tries > 3) lines + 1 else lines, overflow = TextOverflow.Ellipsis, textAlign = align, lineHeight = shown * 1.18f,
        onTextLayout = { if (it.hasVisualOverflow && tries < 4) tries++ })
}

fun initials(name: String) = name.split(' ').mapNotNull { it.firstOrNull { c -> c.isLetterOrDigit() } }.take(2).joinToString("").uppercase()

/** A channel's logo, or its initials on its color. */
@Composable
fun Logo(name: String, logo: String, color: String, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val p = picture(logo, 96)
    Box(modifier.size(size).clip(CircleShape).background(hex(color) ?: Color(0xFF3A3D42)), Alignment.Center) {
        if (p != null) Image(p, null, Modifier.fillMaxSize().padding(size * .12f), contentScale = ContentScale.Fit)
        else T(initials(name), (size.value * .36f).sp, weight = FontWeight.SemiBold)
    }
}

/**
 * Tells a tap from a hold without taking the swipe away from the pages. [repeat] keeps pressing while it is held.
 * [down] lights the button up.
 */
@Composable
fun Modifier.press(label: String, down: (Boolean) -> Unit = {}, repeat: Boolean = false, hold: (() -> Unit)? = null, tap: () -> Unit): Modifier {
    val haptic = LocalHapticFeedback.current
    val t by rememberUpdatedState(tap); val h by rememberUpdatedState(hold); val d by rememberUpdatedState(down)
    fun buzz() = haptic.performHapticFeedback(HapticFeedbackType.KeyboardTap)
    return this.pointerInput(repeat, hold != null) {
        awaitEachGesture {
            awaitFirstDown().consume(); d(true)
            try {
                if (!repeat && h == null) { waitForUpOrCancellation()?.let { it.consume(); buzz(); t() }; return@awaitEachGesture }
                try {
                    withTimeout(HOLD_MS) { waitForUpOrCancellation() }?.let { it.consume(); buzz(); t() }
                } catch (_: PointerEventTimeoutCancellationException) {
                    buzz()
                    if (h != null) { h!!(); waitForUpOrCancellation()?.consume() }
                    else while (true) {
                        t()
                        try { withTimeout(REPEAT_MS) { waitForUpOrCancellation() }?.consume(); break } catch (_: PointerEventTimeoutCancellationException) { }
                    }
                }
            } finally { d(false) }
        }
    }.semantics(mergeDescendants = true) { contentDescription = label; role = Role.Button; onClick { t(); true }; if (h != null) onLongClick { h?.invoke(); true } }
}
private const val HOLD_MS = 450L
private const val REPEAT_MS = 140L

enum class Tone { BUTTON, ACCENT, PLAIN }

/** A round button placed [x], [y] from the middle of the screen. */
@Composable
fun BoxScope.RoundKey(
    label: String, x: Int, y: Int, size: Int, icon: ImageVector? = null, text: String? = null, tone: Tone = Tone.BUTTON,
    repeat: Boolean = false, hold: (() -> Unit)? = null, iconSize: Int = if (tone == Tone.PLAIN) 21 else 24, lit: Boolean = false, inside: String? = null, tap: () -> Unit
) {
    val look = LocalLook.current
    var down by remember { mutableStateOf(false) }
    val on = down || lit
    val bg = when (tone) { Tone.ACCENT -> if (on) Color.White.copy(alpha = .3f).compositeOver(look.accent) else look.accent; Tone.BUTTON -> if (on) look.accent else Button; Tone.PLAIN -> if (on) Button else Color.Transparent }
    val fg = when (tone) { Tone.ACCENT -> look.onAccent; Tone.BUTTON -> if (on) look.onAccent else Color.White; Tone.PLAIN -> if (on) Color.White else Muted }
    Box(Modifier.align(Alignment.Center).offset(x.s, y.s).size(size.s).clip(CircleShape).background(bg).press(label, { down = it }, repeat, hold, tap), Alignment.Center) {
        if (icon != null) Icon(icon, null, Modifier.size(iconSize.s), tint = fg)
        if (inside != null) T(inside, (8 * LocalScale.current).sp, fg, FontWeight.Bold, modifier = Modifier.offset(y = 1.s))
        if (text != null) T(text, (18 * LocalScale.current).sp, fg, FontWeight.Bold)
    }
}

/** A scrolling page. The crown scrolls it and the rows shrink toward the edges of the round screen. */
@Composable
fun Lines(content: ScalingLazyListScope.() -> Unit) {
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
    ScreenScaffold(scrollState = state) {
        ScalingLazyColumn(Modifier.fillMaxSize(), state, verticalArrangement = Arrangement.spacedBy(5.dp), content = content)
    }
}

@Composable
fun Heading(t: String) = T(t, 14.sp, weight = FontWeight.SemiBold, lines = 2, modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp))

@Composable
fun Line(title: String, sub: String = "", on: Boolean = false, icon: ImageVector? = null, lead: (@Composable () -> Unit)? = null, tap: () -> Unit) {
    val look = LocalLook.current
    val bg = if (on) look.accent.copy(alpha = .3f).compositeOver(Color(0xFF111111)) else Button
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(bg).clickable(role = Role.Button, onClick = tap).padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (lead != null) lead() else if (icon != null) Box(Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = .12f)), Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), tint = Color.White) }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            T(title, 14.sp, weight = FontWeight.SemiBold, lines = 2, align = TextAlign.Start)
            if (sub.isNotBlank()) T(sub, 12.5.sp, Muted, lines = 2, align = TextAlign.Start)
        }
    }
}

@Composable
fun Thing(i: Item, on: Boolean, tap: () -> Unit) = Line(i.title, i.sub, on, lead = {
    val p = if (i.kind == "live") null else picture(i.art, 96)
    if (i.kind == "live") Logo(i.title, i.art, i.color, 38.dp)
    else Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF3A3D42)), Alignment.Center) { if (p != null) Image(p, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else T(initials(i.title), 13.sp, weight = FontWeight.SemiBold) }
}, tap = tap)

@Composable
fun Pill(t: String, tone: Tone = Tone.ACCENT, tap: () -> Unit) {
    val look = LocalLook.current
    Box(Modifier.heightIn(min = 42.dp).clip(RoundedCornerShape(21.dp)).background(if (tone == Tone.ACCENT) look.accent else Button).clickable(role = Role.Button, onClick = tap).padding(horizontal = 18.dp, vertical = 8.dp), Alignment.Center) {
        T(t, if (t.length > 16) 12.5.sp else 14.sp, if (tone == Tone.ACCENT) look.onAccent else Color.White, FontWeight.SemiBold, lines = 2)
    }
}

/** An icon, a line, what to do about it, and up to two buttons. */
@Composable
fun Message(icon: ImageVector, title: String, about: String = "", main: Pair<String, () -> Unit>? = null, other: Pair<String, () -> Unit>? = null) {
    val small = LocalScale.current < .92f
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 22.dp, end = 22.dp, top = if (small) 22.dp else 28.dp, bottom = if (other != null) 8.dp else 18.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        if (other == null || !small) { Icon(icon, null, Modifier.size(if (small || other != null) 22.dp else 28.dp), tint = LocalLook.current.accent); Spacer(Modifier.height(5.dp)) }
        T(title, 15.sp, weight = FontWeight.SemiBold, lines = 2)
        if (about.isNotBlank()) T(about, 12.5.sp, Muted, lines = 4, modifier = Modifier.padding(top = 3.dp))
        if (main != null) { Spacer(Modifier.height(7.dp)); Pill(main.first, tap = main.second) }
        if (other != null) { Spacer(Modifier.height(4.dp)); Pill(other.first, Tone.BUTTON, other.second) }
    }
}
