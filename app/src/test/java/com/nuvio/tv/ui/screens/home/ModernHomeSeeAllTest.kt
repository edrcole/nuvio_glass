package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.ui.util.asStable
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModernHomeSeeAllTest {
    private val item = ModernCarouselItem(
        key = "k", title = "t", subtitle = null, imageUrl = null,
        heroPreview = io.mockk.mockk(), payload = io.mockk.mockk<ModernPayload.Catalog>()
    )

    private fun row(count: Int, hasMore: Boolean, catalog: String? = "top") = HeroCarouselRow(
        key = "row", title = "Row", globalRowIndex = 0, items = List(count) { item }.asStable(),
        catalogId = catalog, addonId = "addon", apiType = "movie", hasMore = hasMore
    )

    @Test fun `only long catalog rows end with See all`() {
        assertTrue(homeRowEndsWithSeeAll(row(100, hasMore = true)))
        assertTrue(homeRowEndsWithSeeAll(row(61, hasMore = false)))
        assertTrue(homeRowEndsWithSeeAll(row(60, hasMore = true)))
        assertFalse(homeRowEndsWithSeeAll(row(60, hasMore = false)))
        assertFalse(homeRowEndsWithSeeAll(row(20, hasMore = true)))
        assertFalse(homeRowEndsWithSeeAll(row(100, hasMore = true, catalog = null)))
    }
}
