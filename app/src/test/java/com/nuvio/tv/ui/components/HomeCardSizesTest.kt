package com.nuvio.tv.ui.components

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle.CARD
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle.POSTER
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle.WIDE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeCardSizesTest {
    private val sizes = HomeCardSizes(DpSize(160.dp, 90.dp), DpSize(250.dp, 100.dp), DpSize(100.dp, 150.dp), 12.dp, posterAt = 126)

    @Test
    fun `rows follow the shared style and size until they have their own`() {
        val all = HomeCardChoices(style = WIDE, tile = 140, liveTv = HomeCardChoice(CARD), upcoming = HomeCardChoice(size = 88))
        assertEquals(WIDE, sizes.of(HomeCardChoice(), all).style)
        assertEquals(CARD, sizes.of(all.liveTv, all).style)
        assertEquals(sizes.tile(all).width.value, sizes.of(all.liveTv, all).width.value, .01f)
        assertEquals(250f * 88 / 126, sizes.of(all.upcoming, all).width.value, .01f)
    }

    @Test
    fun `the same preset is the same size in both settings, not one on top of the other`() {
        val shared = sizes.of(HomeCardChoice(), HomeCardChoices(tile = 140))
        assertEquals(shared, sizes.of(HomeCardChoice(size = 140), HomeCardChoices(tile = 140)))
        assertEquals(shared, sizes.of(HomeCardChoice(size = 140), HomeCardChoices(tile = 104)))
    }

    @Test
    fun `posters take the poster width and no card is stretched`() {
        assertEquals(100f, sizes.of(HomeCardChoice(POSTER), HomeCardChoices(tile = 140)).width.value, .01f)
        listOf(CARD to 16f / 9, WIDE to 2.5f, POSTER to 2f / 3).forEach { (style, shape) ->
            HomeCardChoices.SIZES.forEach { size ->
                val card = sizes.of(HomeCardChoice(style, size), HomeCardChoices(tile = 112))
                assertEquals(shape, card.width / card.height, .001f)
            }
        }
    }

    @Test
    fun `cards drawn at a fixed size follow the tile size as well`() {
        val grid = sizes.copy(posterAt = 104, tileAt = 126)
        assertEquals(160f, grid.of(HomeCardChoice(CARD), HomeCardChoices(poster = 104, tile = 126)).width.value, .01f)
        assertEquals(160f * 140 / 126, grid.of(HomeCardChoice(CARD), HomeCardChoices(poster = 104, tile = 140)).width.value, .01f)
        assertEquals(100f, grid.of(HomeCardChoice(POSTER), HomeCardChoices(poster = 104, tile = 140)).width.value, .01f)
    }

    @Test
    fun `a size from before comes out at the nearest preset`() {
        assertNull(HomeCardChoices.carriedOver(null, 126))
        assertNull(HomeCardChoices.carriedOver(126, 140))
        assertEquals(88, HomeCardChoices.carriedOver(88, 126))
        assertEquals(96, HomeCardChoices.carriedOver(88, 140))
        assertEquals(140, HomeCardChoices.carriedOver(140, 134))
    }
}
