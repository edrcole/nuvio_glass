package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.effectiveGuideSize
import com.nuvio.tv.livetv.ui.LiveTvSettingsViewModel
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.uiText

/** Small pictures of what a setting changes, drawn from the settings as they are right now. */
@Composable
internal fun SettingsPagePreviews(page: SettingsCategory, content: @Composable () -> Unit) {
    val pick: ((SettingsRowInfo) -> SettingsPreview?)? = when (page) {
        SettingsCategory.APPEARANCE -> appearancePreviews()
        SettingsCategory.LAYOUT -> {
            val home = remember<SettingsPreview> { { HomePreview(false) } }
            val posters = remember<SettingsPreview> { { HomePreview(true) } }
            val detail = remember<SettingsPreview> { { DetailPreview() } }
            remember {
                { row: SettingsRowInfo ->
                    when (row.section) {
                        "DETAIL_PAGE" -> detail
                        "POSTER_CARD", "FOCUSED_POSTER", "CARD_DEPTH", "CUSTOM_POSTERS" -> posters
                        "STREAMS", null -> null
                        else -> home
                    }
                }
            }
        }
        SettingsCategory.PLAYBACK -> {
            val subtitles = remember<SettingsPreview> { { SubtitlesPreview() } }
            val players = remember {
                listOf("PLAYER_INTERFACE", "SKIP_SEGMENTS", "SEEK_THUMBNAILS", "UP_NEXT")
                    .associateWith<String, SettingsPreview> { part -> { PlayerPreview(part) } }
            }
            remember { { row: SettingsRowInfo -> if (row.section == "SUBTITLES") subtitles else players[row.section] } }
        }
        SettingsCategory.ADVANCED -> {
            val splash = stringResource(R.string.appearance_startup_splash)
            val picture = remember<SettingsPreview> { { SplashPreview() } }
            remember(splash) { { row: SettingsRowInfo -> picture.takeIf { row.title == splash } } }
        }
        SettingsCategory.LIVE_TV -> {
            val clocks = listOf(
                stringResource(R.string.iptv_settings_show_clock), stringResource(R.string.iptv_settings_clock_position),
                stringResource(R.string.iptv_settings_clock_size), stringResource(R.string.iptv_settings_clock_opacity),
                stringResource(R.string.iptv_settings_clock_background)
            )
            val clock = remember<SettingsPreview> { { LiveClockPreview() } }
            val guide = remember<SettingsPreview> { { GuidePreview() } }
            remember(clocks) {
                { row: SettingsRowInfo ->
                    when {
                        row.title in clocks -> clock
                        row.section == "look" || row.section == "layout" -> guide
                        else -> null
                    }
                }
            }
        }
        else -> null
    }
    CompositionLocalProvider(LocalSettingsPreview provides pick, content = content)
}

@Composable
private fun appearancePreviews(): (SettingsRowInfo) -> SettingsPreview? {
    val icon = stringResource(R.string.appearance_app_icon_and_banner)
    val none = listOf(stringResource(R.string.appearance_language), "Classic subtitle and audio menus")
    val ambient = stringResource(R.string.ambient_mode_title)
    val home = remember<SettingsPreview> { { HomePreview(false) } }
    val idle = remember<SettingsPreview> { { AmbientPreview() } }
    val launcher = remember<SettingsPreview> { { AppIconPreview() } }
    return remember(icon, none, ambient) {
        { row: SettingsRowInfo ->
            when {
                row.title == icon -> launcher
                row.section == ambient -> idle
                row.title in none -> null
                else -> home
            }
        }
    }
}

// ── Drawing ────────────────────────────────────────────────────────────────────────────────────────────

/** Draws in a space 536 wide and 301.5 high, whatever size it is shown at. */
private class Sketch(val scope: DrawScope, private val measurer: TextMeasurer, private val font: TextStyle) {
    private val unit = scope.size.width / 536f

    fun box(x: Float, y: Float, w: Float, h: Float, color: Color, corner: Float = 0f) {
        if (w <= 0f || h <= 0f) return
        scope.drawRoundRect(color, Offset(x * unit, y * unit), Size(w * unit, h * unit), CornerRadius(corner * unit))
    }

    fun ring(x: Float, y: Float, w: Float, h: Float, color: Color, corner: Float, stroke: Float = 3f) = scope.drawRoundRect(
        color, Offset((x - 3f) * unit, (y - 3f) * unit), Size((w + 6f) * unit, (h + 6f) * unit),
        CornerRadius((corner + 3f) * unit), Stroke(stroke * unit)
    )

    fun shade(x: Float, y: Float, w: Float, h: Float, brush: Brush, corner: Float = 0f) =
        scope.drawRoundRect(brush, Offset(x * unit, y * unit), Size(w * unit, h * unit), CornerRadius(corner * unit))

    /** Something that stands in for artwork: a slope of one color. */
    fun art(x: Float, y: Float, w: Float, h: Float, hue: Int, corner: Float = 0f, light: Float = 0.34f, alpha: Float = 1f) {
        if (w <= 0f || h <= 0f) return
        shade(
            x, y, w, h,
            Brush.linearGradient(
                listOf(Color.hsl((hue % 360).toFloat(), 0.45f, light, alpha), Color.hsl(((hue + 25) % 360).toFloat(), 0.55f, light * 0.35f, alpha)),
                Offset(x * unit, y * unit), Offset((x + w * 0.5f) * unit, (y + h) * unit)
            ), corner
        )
    }

    fun text(x: Float, y: Float, size: Float, value: String, color: Color = Color.White, room: Float = 536f, bold: Boolean = true): Float {
        val style = font.copy(
            color = color, fontSize = with(scope) { (size * unit).toSp() }, lineHeight = with(scope) { (size * 1.25f * unit).toSp() },
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium
        )
        val laid = measurer.measure(
            value, style, overflow = TextOverflow.Ellipsis, softWrap = false, maxLines = 1,
            constraints = Constraints(maxWidth = (room.coerceIn(1f, 536f) * unit).toInt().coerceAtLeast(1))
        )
        scope.drawText(laid, topLeft = Offset(x * unit, y * unit))
        return laid.size.width / unit
    }

    fun circle(x: Float, y: Float, d: Float, color: Color) =
        scope.drawCircle(color, d / 2f * unit, Offset((x + d / 2f) * unit, (y + d / 2f) * unit))

    fun night() {
        shade(0f, 0f, 536f, 302f, Brush.verticalGradient(0f to Color(0xFF24364F), 0.46f to Color(0xFF6B5A62), 0.47f to Color(0xFF1C1719), 1f to Color(0xFF0D0B0C)))
        circle(330f, 40f, 60f, Color(0xFFF3D9B0).copy(alpha = 0.8f))
        box(90f, 90f, 90f, 240f, Color(0xFF0A0809), 45f)
        circle(110f, 50f, 53f, Color(0xFF0A0809))
    }
}

@Composable
private fun SketchPreview(draw: Sketch.() -> Unit) {
    val measurer = rememberTextMeasurer(24)
    val font = MaterialTheme.typography.bodyMedium
    Canvas(Modifier.fillMaxSize()) { Sketch(this, measurer, font).draw() }
}

@Composable
private fun HomePreview(only: Boolean) {
    val model: LayoutSettingsViewModel = hiltViewModel()
    val context = LocalContext.current
    val s by model.uiState.collectAsStateWithLifecycle()
    val colors = NuvioTheme.colors
    val ink = colors.TextPrimary
    SketchPreview {
        val compactMenu = s.nuvioOneHome || s.modernSidebarEnabled || s.selectedLayout == HomeLayout.MODERN && s.sidebarCollapsedByDefault
        val left = if (compactMenu) 24f else 50f
        val land = s.modernLandscapePostersEnabled && s.selectedLayout == HomeLayout.MODERN
        val base = s.posterCardWidthDp * 0.62f
        val wide = if (land) base * 1.5f else base
        val high = if (land) base * 0.85f else base * 1.5f
        val corner = s.posterCardCornerRadiusDp * 0.62f
        box(0f, 0f, 536f, 302f, colors.Background)
        var y = 18f
        if (!compactMenu) {
            box(0f, 0f, 36f, 302f, colors.BackgroundElevated)
            repeat(5) { box(11f, 40f + it * 42f, 14f, 14f, if (it == 0) colors.Secondary else ink.copy(alpha = 0.3f), 4f) }
        }
        val grid = s.selectedLayout == HomeLayout.GRID
        if (s.heroSectionEnabled && !only) {
            val full = s.modernHeroFullScreenBackdropEnabled && s.selectedLayout == HomeLayout.MODERN
            val height = if (full) 150f else 112f
            val from = if (full) 0f else 200f
            art(from, 0f, 536f - from, height + 26f, 212)
            if (!full) shade(from, 0f, 130f, height + 26f, Brush.horizontalGradient(listOf(colors.Background, Color.Transparent), from * scope.size.width / 536f, (from + 130f) * scope.size.width / 536f))
            shade(0f, height - 40f, 536f, 67f, Brush.verticalGradient(listOf(Color.Transparent, colors.Background), (height - 40f) * scope.size.width / 536f, (height + 26f) * scope.size.width / 536f))
            val top = if (full) 52f else 26f
            text(left, top, 24f, "Salt and Signal", ink)
            text(left, top + 33f, 13f, "2024  Thriller", ink.copy(alpha = 0.75f))
            box(left, top + 58f, 64f, 20f, colors.Secondary, 10f)
            y = height + 6f
        }
        if (s.continueWatchingEnabled && !grid && !only) {
            val size = ((s.homeTileWidthDp ?: 126) / 126f).coerceIn(0.8f, 1.3f)
            text(left, y, 13f, uiText(context, "Continue Watching"), ink.copy(alpha = 0.85f))
            listOf(25, 150, 300, 95).forEachIndexed { i, hue ->
                val x = left + i * (120f * size + 8f)
                art(x, y + 22f, 120f * size, 64f * size, hue, corner, alpha = if (s.blurContinueWatchingNextUp && i > 1) 0.45f else 1f)
                box(x + 8f, y + 12f + 64f * size, 120f * size - 16f, 4f, Color.White.copy(alpha = 0.25f), 2f)
                box(x + 8f, y + 12f + 64f * size, 30f + i * 20f, 4f, colors.Secondary, 2f)
                if (s.showContinueWatchingEpisodeCount) {
                    box(x + 6f, y + 27f, 42f, 15f, Color.Black.copy(alpha = 0.6f), 6f)
                    text(x + 11f, y + 28f, 10f, uiText(context, "%1\$d left", i + 2))
                }
            }
            y += 34f + 64f * size
        }
        fun row(top: Float, turn: Int) = listOf(200, 20, 330, 120, 260, 45, 170, 290).forEachIndexed { i, hue ->
            val x = left + i * (wide + 10f)
            if (x > 536f) return@forEachIndexed
            art(x, top, wide, high, hue + turn, corner)
            if (s.cardDepthStyle.enabled) shade(x, top, wide, high * 0.3f, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.3f), Color.Transparent), top * scope.size.width / 536f, (top + high * 0.3f) * scope.size.width / 536f), corner)
            if (i == 1 && turn == 0) ring(x, top, wide, high, colors.FocusRing, corner)
            if (s.posterLabelsEnabled) text(x, top + high + 5f, 11f, uiText(context, "Title"), ink.copy(alpha = 0.7f), wide)
        }
        text(left, y, 13f, if (s.catalogTypeSuffixEnabled) uiText(context, "Popular - Movies") else uiText(context, "Popular"), ink.copy(alpha = 0.85f))
        row(y + 24f, 0)
        if (grid) row(y + 36f + high + (if (s.posterLabelsEnabled) 18f else 0f), 60)
    }
}

@Composable
private fun DetailPreview() {
    val model: LayoutSettingsViewModel = hiltViewModel()
    val context = LocalContext.current
    val s by model.uiState.collectAsStateWithLifecycle()
    val colors = NuvioTheme.colors
    val ink = colors.TextPrimary
    SketchPreview {
        val px = scope.size.width / 536f
        art(0f, 0f, 536f, 302f, 212, light = 0.38f)
        shade(0f, 60f, 536f, 242f, Brush.verticalGradient(0f to Color.Transparent, 0.7f to colors.Background, startY = 60f * px, endY = 302f * px))
        text(26f, 66f, 26f, "Salt and Signal", ink)
        text(26f, 104f, 13f, (if (s.showFullReleaseDate) "March 8, 2024" else "2024") + "   1 h 52 min", ink.copy(alpha = 0.75f))
        box(26f, 130f, 80f, 24f, Color(0xFFF5F5F7), 12f)
        text(53f, 134f, 13f, uiText(context, "Play"), Color.Black)
        if (s.detailPageTrailerButtonEnabled) {
            box(114f, 130f, 80f, 24f, Color.White.copy(alpha = 0.2f), 12f)
            text(132f, 134f, 13f, uiText(context, "Trailer"))
        }
        if (s.detailSeasonPostersEnabled) repeat(3) { art(26f + it * 40f, 170f, 32f, 48f, it * 70 + 20, 5f) }
        else text(26f, 188f, 14f, uiText(context, "Season 1    Season 2"), ink.copy(alpha = 0.8f))
        repeat(4) {
            val hidden = s.blurUnwatchedEpisodes && it > 0
            art(26f + it * 128f, 230f, 120f, 60f, it * 60 + 30, 8f, alpha = if (hidden) 0.35f else 1f)
        }
    }
}

@Composable
private fun PlayerPreview(part: String) {
    val model: PlaybackSettingsViewModel = hiltViewModel()
    val context = LocalContext.current
    val s by model.playerSettings.collectAsStateWithLifecycle(PlayerSettings())
    val colors = NuvioTheme.colors
    SketchPreview {
        night()
        playBar(colors.Secondary)
        if (s.showPlaybackInfo) text(26f, 182f, 12f, "4K   HEVC   12 Mbps", Color.White.copy(alpha = 0.75f))
        if (s.exoChaptersEnabled) {
            listOf(110f, 190f, 300f, 410f).forEach { box(26f + it, 244f, 3f, 5f, Color.Black) }
            if (s.chapterTitleEnabled) text(200f, 211f, 12f, "Chapter 4: The ferry", Color.White.copy(alpha = 0.75f))
        }
        if (s.osdClockEnabled) text(452f, 18f, 15f, "8:42 PM")
        when (part) {
            "SKIP_SEGMENTS" -> if (s.skipIntroEnabled) {
                box(424f, 180f, 88f, 28f, Color(0xFFF5F5F7), 14f)
                text(438f, 185f, 13f, uiText(context, "Skip Intro"), Color(0xFF0A0A0C))
            }
            "SEEK_THUMBNAILS" -> {
                art(170f, 150f, 128f, 72f, 30, 8f)
                ring(173f, 153f, 122f, 66f, Color.White, 5f, 2f)
            }
            "UP_NEXT" -> {
                box(330f, 110f, 180f, 74f, Color(0xEB141418), 12f)
                text(344f, 122f, 12f, uiText(context, "Next episode"), Color.White.copy(alpha = 0.7f))
                text(344f, 142f, 15f, "The Long Tide")
            }
        }
    }
}

private fun Sketch.playBar(color: Color) {
    val px = scope.size.width / 536f
    shade(0f, 150f, 536f, 152f, Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)), 150f * px, 302f * px))
    text(26f, 204f, 20f, "Salt and Signal", room = 170f)
    box(26f, 244f, 484f, 5f, Color.White.copy(alpha = 0.25f), 3f)
    box(26f, 244f, 210f, 5f, color, 3f)
    repeat(4) { circle(26f + it * 34f, 264f, 22f, Color.White.copy(alpha = if (it == 0) 0.9f else 0.2f)) }
}

@Composable
private fun LiveClockPreview() {
    val model: LiveTvSettingsViewModel = hiltViewModel()
    val s by model.settings.collectAsStateWithLifecycle()
    val color = NuvioTheme.colors.Secondary
    SketchPreview {
        night()
        if (s.clockMode != "always") playBar(color)
        if (s.clockMode != "never") {
            val always = s.clockMode == "always"
            val size = when (s.clockSize) { "small" -> 13f; "large" -> 23f; else -> 17f }
            val words = if (s.use24HourClock) "20:42" else "8:42 PM"
            val room = words.length * size * 0.56f
            val place = if (always) s.clockPosition else "top_right"
            val x = if (place.endsWith("left")) 20f else 516f - room
            val y = if (place.startsWith("top")) 18f else 278f - size
            if (always && s.clockBackground) box(x - 9f, y - 4f, room + 18f, size * 1.25f + 8f, Color.Black.copy(alpha = 0.6f), 8f)
            text(x, y, size, words, Color.White.copy(alpha = if (always) s.clockOpacity / 100f else 1f))
        }
    }
}

@Composable
private fun GuidePreview() {
    val model: LiveTvSettingsViewModel = hiltViewModel()
    val context = LocalContext.current
    val s: LiveTvSettings by model.settings.collectAsStateWithLifecycle()
    val colors = NuvioTheme.colors
    val ink = colors.TextPrimary
    SketchPreview {
        val high = when (s.effectiveGuideSize) { "COMPACT" -> 26f; "LARGE" -> 38f; "XLARGE" -> 46f; else -> 31f }
        val size = high * 0.4f
        val names = if (s.showChannelNames) 150f else 78f
        val info = s.showProgramDetails
        val top = if (info || s.showPreview) 112f else 10f
        box(0f, 0f, 536f, 302f, colors.Background)
        if (s.showPreview) art(16f, 12f, 170f, 96f, 212, 8f, 0.38f)
        if (info) {
            val x = if (s.showPreview) 200f else 16f
            text(x, 14f, 20f, "The Evening Report", ink)
            text(x, 42f, 12f, if (s.use24HourClock) "20:00 - 21:00" else "8:00 PM - 9:00 PM", ink.copy(alpha = 0.75f))
            text(x, 62f, 12f, uiText(context, "The day\u2019s main stories from the harbor desk."), ink.copy(alpha = 0.6f), 536f - x - 14f, bold = false)
            box(x, 90f, 150f, 4f, ink.copy(alpha = 0.2f), 2f)
            box(x, 90f, 104f, 4f, colors.Secondary, 2f)
        }
        val widths = listOf(listOf(120f, 170f), listOf(210f, 90f), listOf(90f, 140f), listOf(260f, 60f), listOf(150f, 150f), listOf(100f, 120f), listOf(170f, 140f))
        listOf("Harbor News", "Meridian", "Pine Sports", "Cobalt Cinema", "Atlas Docs", "Loop Music", "Kite Kids").forEachIndexed { i, name ->
            val y = top + 8f + i * (high + 4f)
            if (y > 302f) return@forEachIndexed
            box(16f, y, names, high, colors.BackgroundElevated, 5f)
            var x = 22f
            if (s.showChannelNumbers) { text(x, y + high / 2 - size * 0.62f, size, "${i + 1}", ink.copy(alpha = 0.6f)); x += 18f }
            if (s.showChannelLogos) { box(x, y + high * 0.2f, high * 0.6f, high * 0.6f, Color.hsl(i * 52f % 360f, 0.45f, 0.38f), 5f); x += high * 0.6f + 7f }
            if (s.showChannelNames) text(x, y + high / 2 - size * 0.62f, size, name, ink, names + 12f - x)
            var at = 20f + names
            (widths[i] + 200f).forEachIndexed { k, w ->
                val on = i == 1 && k == 0
                val solid = on && s.solidHighlight
                box(at, y, w - 4f, high, if (solid) Color(0xFFF5F5F7) else if (on) colors.FocusBackground else colors.BackgroundCard, 5f)
                if (on && !solid) ring(at + 3f, y + 3f, w - 10f, high - 6f, colors.FocusRing, 2f, 2f)
                text(at + 8f, y + high / 2 - size * 0.62f, size, uiText(context, listOf("Now showing", "Next up", "Later")[k]), if (solid) Color.Black else ink.copy(alpha = 0.9f), w - 18f)
                at += w
            }
        }
        if (s.showNowLine) box(106f + names, top + 4f, 2f, 302f, colors.Secondary)
    }
}

@Composable
private fun AmbientPreview() = SketchPreview {
    art(0f, 0f, 536f, 302f, 205, light = 0.4f)
    circle(300f, 50f, 150f, Color(0xFFF0C48C).copy(alpha = 0.75f))
    shade(0f, 190f, 536f, 112f, Brush.verticalGradient(listOf(Color(0xFF1C3A44), Color(0xFF071015)), 190f * scope.size.width / 536f, 302f * scope.size.width / 536f))
    text(26f, 238f, 22f, "Salt and Signal")
    text(452f, 250f, 15f, "8:42 PM")
}

@Composable
private fun SubtitlesPreview() {
    val model: PlaybackSettingsViewModel = hiltViewModel()
    val s by model.playerSettings.collectAsStateWithLifecycle(PlayerSettings())
    SubtitleAppearancePreview(s.subtitleStyle, Modifier.fillMaxSize(), named = false)
}

/** What the app shows while it starts. */
@Composable
private fun SplashPreview() = Column(
    Modifier.fillMaxSize().background(Color(0xFF0B0B0D)),
    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally
) {
    Image(painterResource(R.drawable.nuvio_one_icon), null, Modifier.size(52.dp))
    Image(painterResource(R.drawable.nuvio_one_splash_type), null, Modifier.width(110.dp))
}

/** The app's banner and icon the way the TV's home screen shows them. */
@Composable
private fun AppIconPreview() {
    val model: ThemeSettingsViewModel = hiltViewModel()
    val state by model.appIconState.collectAsStateWithLifecycle()
    val option = state.selected
    Row(
        Modifier.fillMaxSize().padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painterResource(option.bannerResource), null,
            Modifier.weight(1f, fill = false).aspectRatio(16f / 9f).clip(RoundedCornerShape(9.dp))
        )
        Image(painterResource(option.iconResource), null, Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)))
    }
}
