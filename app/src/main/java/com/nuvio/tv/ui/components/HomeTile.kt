package com.nuvio.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/**
 * Live TV fork: the one tile size the Home rows share, Continue Watching's 16:9 card.
 *
 * Collection folders and the rows somebody adds read it so they line up.
 */
@Immutable
data class HomeTile(val width: Dp, val height: Dp, val gap: Dp)

/** What a Home row is set to. Null: as the other rows. */
@Immutable
data class HomeCardChoice(val style: ContinueWatchingCardStyle? = null, val size: Int? = null)

/** The card settings in Layout. Every size is one of the same presets, so Large is Large in all of them. */
@Immutable
data class HomeCardChoices(
    val style: ContinueWatchingCardStyle = ContinueWatchingCardStyle.CARD,
    /** The poster Width: every poster on Home, also in a row set to Poster. */
    val poster: Int = USUAL_SIZE,
    /** The Tile Size: Card and Wide rows. Null until one is chosen: as the poster Width. */
    val tile: Int? = null,
    val liveTv: HomeCardChoice = HomeCardChoice(),
    val upcoming: HomeCardChoice = HomeCardChoice()
) {
    /** The Tile Size against cards drawn at the poster Width. */
    val tileScale: Float get() = if (tile == null) 1f else tile / poster.toFloat()

    companion object {
        const val USUAL_SIZE = 126
        val SIZES = listOf(88, 96, 104, 112, 120, 126, 134, 140)

        /**
         * A row's own size from before, when it was multiplied by the Tile Size: the preset it came out at.
         * [others] is what the other rows are set to; null when it was the same as those.
         */
        fun carriedOver(before: Int?, others: Int): Int? {
            if (before == null || before == USUAL_SIZE) return null
            val was = others * before / USUAL_SIZE.toFloat()
            return SIZES.minBy { abs(it - was) }.takeIf { it != others }
        }
    }
}

/** One row's card: how it looks and how big it is. */
@Immutable
data class HomeCard(val style: ContinueWatchingCardStyle, val width: Dp, val height: Dp)

/** The three cards as the Home layout on screen draws them, and the size presets they were drawn at. */
@Immutable
data class HomeCardSizes(
    val card: DpSize,
    val wide: DpSize,
    val poster: DpSize,
    val gap: Dp,
    val posterAt: Int,
    val tileAt: Int = posterAt
) {
    /** Always the whole card at once, so none is stretched. */
    fun of(row: HomeCardChoice, all: HomeCardChoices): HomeCard {
        val style = row.style ?: all.style
        val k = if (style == ContinueWatchingCardStyle.POSTER) (row.size ?: posterAt) / posterAt.toFloat()
        else (row.size ?: all.tile ?: posterAt) / tileAt.toFloat()
        val size = when (style) {
            ContinueWatchingCardStyle.CARD -> card
            ContinueWatchingCardStyle.WIDE -> wide
            ContinueWatchingCardStyle.POSTER -> poster
        }
        return HomeCard(style, size.width * k, size.height * k)
    }

    fun tile(all: HomeCardChoices): HomeTile =
        of(HomeCardChoice(ContinueWatchingCardStyle.CARD), all).let { HomeTile(it.width, it.height, gap) }
}

/**
 * The cards the Home layout on screen is using. Each layout publishes its own, so screens outside
 * Home and the shared rows can follow it. Null until Home has been drawn.
 */
object HomeTiles {
    private val sizesState = MutableStateFlow<HomeCardSizes?>(null)
    val sizes: StateFlow<HomeCardSizes?> = sizesState
    private val choicesState = MutableStateFlow(HomeCardChoices())
    val choices: StateFlow<HomeCardChoices> = choicesState

    fun publish(sizes: HomeCardSizes) { sizesState.value = sizes }
    fun choose(choices: HomeCardChoices) { choicesState.value = choices }
}

@Composable
fun rememberHomeTile(): HomeTile? {
    val sizes by HomeTiles.sizes.collectAsStateWithLifecycle()
    val choices by HomeTiles.choices.collectAsStateWithLifecycle()
    return remember(sizes, choices) { sizes?.tile(choices) }
}

/** The card of the row [pick] chooses, or null until Home has been drawn. */
@Composable
fun rememberHomeCard(pick: (HomeCardChoices) -> HomeCardChoice): HomeCard? {
    val sizes by HomeTiles.sizes.collectAsStateWithLifecycle()
    val choices by HomeTiles.choices.collectAsStateWithLifecycle()
    val row = pick(choices)
    return remember(sizes, choices, row) { sizes?.of(row, choices) }
}

/** The Live TV row's size against the usual one, for looks that aren't one of the three cards. */
@Composable
fun rememberLiveTvHomeRowScale(): Float {
    val choices by HomeTiles.choices.collectAsStateWithLifecycle()
    return (choices.liveTv.size ?: choices.tile ?: choices.poster) / HomeCardChoices.USUAL_SIZE.toFloat()
}
