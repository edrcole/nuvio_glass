package com.nuvio.tv.smallwindow

import androidx.compose.ui.geometry.Rect

/** The page under the window, as far as its place goes. Everything here counts on a 1920 by 1080 screen. */
internal enum class WindowPage { HOME, SETTINGS, OTHER }

internal val SCREEN_AREA = Rect(0f, 0f, 1920f, 1080f)

/** Under the clock on Home, bottom right elsewhere. */
internal fun restingCorner(page: WindowPage) = WindowCorner(left = false, top = page == WindowPage.HOME)

internal fun windowRect(page: WindowPage, corner: WindowCorner, size: WindowSize): Rect {
    val x = if (corner.left) { if (page == WindowPage.SETTINGS) 180f else 80f } else 1920f - 70f - size.width
    val y = if (corner.top) { if (page == WindowPage.HOME) 172f else 48f } else 1080f - 48f - size.height
    return Rect(x, y, x + size.width, y + size.height)
}

/**
 * Where the window goes, given what is highlighted on the page: never on top of it. It steps to the
 * other side when that is free. A highlight that is most of the screen (a guide, a player) says nothing.
 */
internal fun windowPlace(page: WindowPage, corner: WindowCorner, size: WindowSize, highlight: Rect?): Rect {
    val here = windowRect(page, corner, size)
    val on = highlight?.takeIf { it.width > 0f && it.height > 0f && it.width * it.height < 0.4f * 1920f * 1080f } ?: return here
    if (!here.overlaps(on)) return here
    val there = windowRect(page, corner.copy(left = !corner.left), size)
    return if (there.overlaps(on)) here else there
}
