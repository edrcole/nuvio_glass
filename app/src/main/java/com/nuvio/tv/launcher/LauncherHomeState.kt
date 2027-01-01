package com.nuvio.tv.launcher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Where Home's rows start from the left. The new Home sits a little closer to the edge. */
val LocalHomeRowStart = compositionLocalOf<Dp> { 52.dp }

/** A page of the menu, as the bar of icons on Home shows it. */
@Immutable
class LauncherMenuItem(
    val route: String,
    val label: String,
    /** Something is recording. */
    val badge: Boolean,
    val icon: @Composable () -> Unit,
    val onClick: () -> Unit
)

/** Who is watching. It is last in the menu, and at the far right where the menu is a bar. */
internal const val PROFILE_ITEM = "profile"

/** The menu's pages in the viewer's own order, without the ones they hid. */
val LocalLauncherMenu = staticCompositionLocalOf<List<LauncherMenuItem>> { emptyList() }

/**
 * The way to the bar of icons from everywhere the side menu opens (Left at the start of a row,
 * Back, holding Back). While Home shows the bar, it opens in the side menu's place.
 */
object LauncherBar {
    @Volatile internal var opener: (() -> Boolean)? = null

    /** True when the bar took the highlight; false when there is no bar and the side menu should open. */
    fun open(): Boolean = opener?.invoke() ?: false
}

/** What holding OK can do with the row you are on: move it, or take it off Home. */
@Stable
class LauncherRowMenu(val title: () -> String, val move: () -> Unit, val hide: () -> Unit, val open: () -> Unit)

/** Set while Home is open and its rows can be arranged there; the menus on Home add to themselves from it. */
object LauncherRowActions {
    var current by mutableStateOf<LauncherRowMenu?>(null)
}

/** Where the highlight is on the new Home, and what its banner shows. */
@Stable
class LauncherHomeState {
    /** The rotating title is up; false while the banner shows the title the viewer moved to. */
    var bannerShown by mutableStateOf(true)
    var bannerIndex by mutableIntStateOf(0)
    var barFocused by mutableStateOf(false)
    var bannerFocused by mutableStateOf(false)
    /** The song strip: whether there is one, whether its buttons have the highlight, and that they should. */
    var musicShown by mutableStateOf(false)
    var musicFocused by mutableStateOf(false)
    var wantsMusic by mutableStateOf(false)
    /** Where the menu's icons end and the TV's shortcuts begin, in pixels: the song goes between them. */
    var menuEnd by androidx.compose.runtime.mutableFloatStateOf(0f)
    var shortcutsStart by androidx.compose.runtime.mutableFloatStateOf(Float.MAX_VALUE)
    /** The banner's buttons should take the highlight as soon as they are on screen. */
    var wantsBanner by mutableStateOf(false)
    /** The highlight was on the banner before the bar opened, so Down goes back there. */
    internal var cameFromBanner = false
    /** Counts the presses in the rows: after one, the top of the page follows the title you are on. */
    var moves by mutableIntStateOf(0)
        private set
    /** The row being moved up or down, by its key. */
    var movingRow by mutableStateOf<String?>(null)
    /** OK went down while a row was being moved, so letting go of it puts the row down. */
    internal var okDown = false

    val barFocus = FocusRequester()
    val playFocus = FocusRequester()
    val musicFocus = FocusRequester()

    /** Neither the rows nor a card in them has the highlight, so nothing there may grow or start its trailer. */
    val awayFromRows: Boolean get() = barFocused || bannerFocused || musicFocused || wantsMusic

    fun movedInRows() {
        bannerShown = false
        moves++
    }

    /** Puts the highlight on the banner's Play button. */
    fun openBanner() { wantsBanner = true }

    fun openBar(): Boolean {
        if (barFocused) return true
        movingRow = null
        if (!musicFocused) cameFromBanner = bannerFocused
        return runCatching { barFocus.requestFocus() }.getOrDefault(false)
    }

    /** Puts the highlight on the song that is playing. False when there is none. */
    fun openMusic(): Boolean {
        if (!musicShown) return false
        movingRow = null
        cameFromBanner = bannerFocused
        wantsMusic = true
        return true
    }

    fun turn(by: Int, count: Int) {
        if (count > 0) bannerIndex = Math.floorMod(bannerIndex + by, count)
    }
}
