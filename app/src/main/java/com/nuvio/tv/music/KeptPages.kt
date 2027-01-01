package com.nuvio.tv.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.FocusRequester

/**
 * Shows the last of [pages], and remembers how far the ones under it were scrolled: going back
 * lands where you were. A page that was closed starts at its top the next time it opens.
 */
@Composable
internal fun KeptPages(pages: List<String>, content: @Composable () -> Unit) {
    val holder = rememberSaveableStateHolder()
    val kept = remember { mutableSetOf<String>() }
    // The front page is the empty path, every page on top of it adds its name.
    val path = pages.joinToString("/", prefix = "/")
    LaunchedEffect(path) {
        val under = pages.indices.mapTo(hashSetOf(path)) { pages.take(it).joinToString("/", prefix = "/") }
        kept.filter { it !in under }.forEach { holder.removeState(it); kept.remove(it) }
        kept += path
    }
    holder.SaveableStateProvider(path) { content() }
}

/** Remembers which card opened a page, so the remote is on it again when you come back. */
internal class StageReturn(private val clock: () -> Long = { android.os.SystemClock.uptimeMillis() }) {
    private var pressed: String? = null
    private var pressedAt = 0L
    private var wanted: String? = null
    private var spot: FocusRequester? = null

    /** OK on a card. It may open a page, or only play something. */
    fun pressed(card: String) { pressed = card; pressedAt = clock() }

    /** A page opened: from the card just pressed, if there was one. */
    fun leaving() {
        clear()
        wanted = pressed.takeIf { clock() - pressedAt < OPENS_WITHIN_MS }
        pressed = null
    }

    /** A card is on screen again. */
    fun offer(card: String, focus: FocusRequester) { if (spot == null && card == wanted) spot = focus }

    /** Puts the remote back on the card. False when it isn't there: the page picks another place. */
    fun goBack(): Boolean {
        val card = spot
        clear()
        return card != null && runCatching { card.requestFocus() }.isSuccess
    }

    fun clear() { wanted = null; spot = null }

    private companion object { const val OPENS_WITHIN_MS = 5_000L }
}

internal val LocalStageReturn = staticCompositionLocalOf<StageReturn?> { null }
