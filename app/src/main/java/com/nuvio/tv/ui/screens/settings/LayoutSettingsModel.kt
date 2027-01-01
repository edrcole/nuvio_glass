package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RoundedCorner
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.ui.graphics.vector.ImageVector
import com.nuvio.tv.R

internal enum class LayoutSection(
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
    val icon: ImageVector
) {
    HOME_LAYOUT(R.string.layout_section_home, R.string.layout_section_home_desc, Icons.Default.Dashboard),
    HOME_CONTENT(R.string.layout_section_content, R.string.layout_section_content_desc, Icons.Default.ViewAgenda),
    HOME_ROWS(R.string.layout_section_home_rows, R.string.layout_section_home_rows_desc, Icons.Default.Tune),
    SIDEBAR(R.string.layout_section_sidebar, R.string.layout_section_sidebar_desc, Icons.AutoMirrored.Filled.ViewSidebar),
    CONTINUE_WATCHING(R.string.layout_section_continue_watching, R.string.layout_section_continue_watching_desc, Icons.Default.History),
    FOCUSED_POSTER(R.string.layout_section_focused, R.string.layout_section_focused_desc, Icons.Default.CenterFocusStrong),
    POSTER_CARD(R.string.layout_section_card_style, R.string.layout_section_card_style_desc, Icons.Default.RoundedCorner),
    CARD_DEPTH(R.string.settings_card_depth_title, R.string.layout_section_card_depth_desc, Icons.Default.ViewInAr),
    CUSTOM_POSTERS(R.string.layout_custom_poster_title, R.string.layout_section_custom_poster_desc, Icons.Default.PhotoLibrary),
    DETAIL_PAGE(R.string.layout_section_detail, R.string.layout_section_detail_desc, Icons.Default.Description),
    STREAMS(R.string.layout_section_streams, R.string.layout_section_streams_desc, Icons.AutoMirrored.Filled.ViewList)
}

/** The layouts Home can have, as they are picked. */
enum class HomeLayoutChoice(val layout: com.nuvio.tv.domain.model.HomeLayout, @param:StringRes val title: Int, @param:StringRes val description: Int) {
    NUVIO_ONE(com.nuvio.tv.domain.model.HomeLayout.MODERN, R.string.layout_nuvio_one, R.string.layout_nuvio_one_desc),
    MODERN(com.nuvio.tv.domain.model.HomeLayout.MODERN, R.string.layout_modern, R.string.layout_modern_desc),
    GRID(com.nuvio.tv.domain.model.HomeLayout.GRID, R.string.layout_grid, R.string.layout_grid_desc),
    CLASSIC(com.nuvio.tv.domain.model.HomeLayout.CLASSIC, R.string.layout_classic, R.string.layout_classic_desc);

    companion object {
        fun of(layout: com.nuvio.tv.domain.model.HomeLayout, nuvioOne: Boolean): HomeLayoutChoice =
            if (nuvioOne) NUVIO_ONE else entries.first { it != NUVIO_ONE && it.layout == layout }
    }
}

internal fun visibleLayoutSections(
    essentialMode: Boolean,
    focusedPosterHasOptions: Boolean,
    /** Nuvio One's Home has its menu at the top, so there is nothing to choose about the one at the side. */
    nuvioOne: Boolean = false
): List<LayoutSection> =
    if (essentialMode) {
        listOf(LayoutSection.HOME_LAYOUT)
    } else {
        LayoutSection.entries.filter { section ->
            (section != LayoutSection.FOCUSED_POSTER || focusedPosterHasOptions) &&
                (section != LayoutSection.SIDEBAR || !nuvioOne)
        }
    }

internal object LayoutSettingsTestTags {
    fun section(section: LayoutSection): String = "layout_section_${section.name.lowercase()}"
}
