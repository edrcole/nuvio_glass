package com.nuvio.tv.ui.screens.curio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.nuvio.tv.core.curio.CurioReaction
import com.nuvio.tv.core.curio.contract.CurioRating
import com.nuvio.tv.ui.screens.player.RatedIcon
import com.nuvio.tv.ui.theme.NuvioTheme

/** The rating animation being played, if any. The same one the end-of-film card plays. */
@Stable
internal class RateCelebration {
    data class Run(val number: Int, val reaction: CurioReaction, val from: Offset?)

    var run by mutableStateOf<Run?>(null)
        private set
    private var count = 0

    /** Plays [reaction], flying in [from] a place on the screen, or growing in the middle. Taking a rating off plays nothing. */
    fun play(reaction: CurioReaction, from: Offset? = null) {
        run = if (reaction == CurioReaction.Cleared) null else Run(++count, reaction, from)
    }

    fun finished(done: Run) {
        if (run == done) run = null
    }
}

internal fun CurioRating.toReaction(): CurioReaction = when (this) {
    CurioRating.NotForMe -> CurioReaction.Hidden
    CurioRating.Liked -> CurioReaction.Liked
    CurioRating.Loved -> CurioReaction.Loved
    else -> CurioReaction.Cleared
}

private object WholeScreen : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset.Zero
}

/** Draws [celebration] over everything, menus included. It never takes focus, so the remote keeps working under it. */
@Composable
internal fun RateCelebrationHost(celebration: RateCelebration) {
    val run = celebration.run ?: return
    Popup(
        popupPositionProvider = WholeScreen,
        properties = PopupProperties(focusable = false, dismissOnBackPress = false, clippingEnabled = false),
    ) {
        Box(Modifier.fillMaxSize()) {
            key(run.number) {
                RatedIcon(run.reaction, run.from, NuvioTheme.colors.Secondary, { celebration.finished(run) }, Modifier.align(Alignment.Center))
            }
        }
    }
}
