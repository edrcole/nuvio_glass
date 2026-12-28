package com.nuvio.tv.livetv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.livetv.model.LiveLook
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.newLiveLayout
import com.nuvio.tv.ui.theme.LocalNuvioColors
import com.nuvio.tv.ui.theme.LocalThemePalette
import com.nuvio.tv.ui.theme.NuvioColorScheme
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.ThemeColorPalette
import com.nuvio.tv.ui.theme.ThemeColors

/** The new layout's look (Settings, Live TV, Look). */
internal val LocalLiveLook = staticCompositionLocalOf { LiveLook() }

/** A solid highlight's fill and what is written on it. Null: the theme's accent color. */
internal class LiveHighlight(val fill: Color, val text: Color)

internal val LocalLiveHighlight = staticCompositionLocalOf<LiveHighlight?> { null }

private val WhiteHighlight = LiveHighlight(Color(0xFFF5F5F7), Color(0xFF0A0A0C))

/** Text and marks on a solid highlight. */
internal val onHighlight: Color
    @Composable @ReadOnlyComposable
    get() = LocalLiveHighlight.current?.text ?: NuvioTheme.colors.OnSecondary

/** Small marks on a solid highlight: white in the Original layout, as before. */
@Composable
internal fun solidMark(): Color = if (LocalLiveStage.current) onHighlight else Color.White

/** Quiet text in a row that may be highlighted; unchanged in the Original layout. */
@Composable
internal fun quietOn(focused: Boolean, idle: Color = NuvioTheme.colors.TextSecondary): Color =
    if (focused && LocalLiveStage.current) focusedSecondaryTextColor(true) else idle

/** The themes Live TV's own accent can be picked from. */
internal val LiveAccents: List<AppTheme> = AppTheme.entries.filter { it != AppTheme.CUSTOM }

internal fun liveAccentOf(name: String): AppTheme? = LiveAccents.firstOrNull { it.name == name }

/** The app's own background and cards with another theme's accent. */
internal fun ThemeColorPalette.withAccentOf(other: ThemeColorPalette): ThemeColorPalette = copy(
    secondary = other.secondary, secondaryVariant = other.secondaryVariant,
    onSecondary = other.onSecondary, onSecondaryVariant = other.onSecondaryVariant,
    accentGradient = other.accentGradient, focusRing = other.focusRing,
    focusRingGradient = other.focusRingGradient, focusBackground = other.focusBackground
)

/**
 * Around every Live TV screen: which layout it has and, for the new one, its look. The Original
 * layout gets exactly what it always had. Goes around the whole screen, because menus open in
 * windows of their own.
 */
@Composable
internal fun LiveLookHost(settings: LiveTvSettings, content: @Composable () -> Unit) {
    val stage = settings.newLiveLayout
    val colors = LocalNuvioColors.current
    val palette = LocalThemePalette.current
    val accent = if (stage) liveAccentOf(settings.look.accent) else null
    val livePalette = remember(palette, accent) {
        accent?.let { palette.withAccentOf(ThemeColors.getColorPalette(it)) } ?: palette
    }
    val liveColors = remember(colors, livePalette) {
        if (livePalette === palette) colors else NuvioColorScheme(
            livePalette,
            amoledMode = colors.Background == Color.Black,
            amoledSurfacesMode = colors.Background == Color.Black && colors.BackgroundElevated == Color.Black
        )
    }
    val highlight = settings.look.highlight
    CompositionLocalProvider(
        LocalLiveStage provides stage,
        LocalLiveLook provides settings.look,
        LocalLiveSolidHighlight provides if (stage) highlight == "WHITE" || highlight == "ACCENT" else settings.solidHighlight,
        LocalLiveHighlight provides if (stage && highlight == "WHITE") WhiteHighlight else null,
        LocalGuideDarkness provides settings.guideInfoBackground,
        LocalNuvioColors provides liveColors,
        LocalThemePalette provides livePalette,
        content = content
    )
}
