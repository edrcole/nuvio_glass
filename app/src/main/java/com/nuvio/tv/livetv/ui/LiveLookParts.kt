package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.LocalMovies
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveLook
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.newLiveLayout

/** The colors a group can be given, by the name [LiveLook] keeps. */
internal val GroupPickColors: Map<String, Color> = mapOf(
    "blue" to Color(0xFF59BBFB), "cyan" to Color(0xFF00C8D8), "green" to Color(0xFF6FC884),
    "lime" to Color(0xFFA7BD58), "yellow" to Color(0xFFD1AD41), "orange" to Color(0xFFF0995B),
    "red" to Color(0xFFF98F87), "pink" to Color(0xFFEE8DBD), "purple" to Color(0xFFBE9DF7)
)

/** What a show or a group is about, read from its category or name. */
internal enum class LiveTopic(val color: Color, val icon: String, private val words: List<String>) {
    // Sports and news first: "Sports News" is sports, "News Movies" doesn't happen.
    SPORTS(Color(0xFF78BF7B), "sports", listOf("sport", "deporte", "football", "soccer", "basketball", "baseball", "hockey", "tennis", "golf", "racing", "wrestling", "boxing", "nfl", "nba", "nhl", "mlb", "ufc", "ppv")),
    NEWS(Color(0xFF53B6EB), "news", listOf("news", "noticia", "nachrichten", "weather", "current affairs")),
    KIDS(Color(0xFFCDA448), "kids", listOf("kid", "child", "family", "cartoon", "anime", "animation", "infantil", "kinder", "enfant")),
    MOVIES(Color(0xFFB699EB), "movies", listOf("movie", "cinema", "film", "pelicula", "pel\u00edcula", "cine")),
    MUSIC(Color(0xFFE08BBC), "music", listOf("music", "m\u00fasica", "musique", "musik", "radio", "concert")),
    NATURE(Color(0xFF2AC3BB), "nature", listOf("documentar", "documental", "docu", "nature", "science", "history", "wildlife", "discovery"));

    companion object {
        private val known = java.util.concurrent.ConcurrentHashMap<String, Int>()

        /** The topic [text] names, by whole words or how they start. Kept, as the guide asks for the same few over and over. */
        fun of(text: String?): LiveTopic? {
            if (text.isNullOrBlank()) return null
            if (known.size > 2_000) known.clear()
            val at = known.getOrPut(text) {
                val words = " " + text.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("") + " "
                entries.indexOfFirst { topic -> topic.words.any { words.contains(" $it") } }
            }
            return entries.getOrNull(at)
        }
    }
}

/** The color picked for a group, or null. */
internal fun LiveLook.groupColor(id: String): Color? = groupColors[id]?.let(GroupPickColors::get)

/**
 * A show's category color: the one picked for its channel's group, else what the guide says the
 * show is, else what the group's name says. Null: nothing known, so no color.
 */
internal fun LiveLook.categoryColor(channel: LiveChannel, category: String?): Color? =
    groupColor(channel.groupId) ?: LiveTopic.of(category)?.color ?: LiveTopic.of(channel.group)?.color

/** The usual icon for a group nobody picked one for. */
internal fun usualGroupIcon(id: String, title: String): String = com.nuvio.tv.livetv.model.GroupCategory.ofKey(id)?.icon ?: LiveTopic.of(title)?.icon ?: "folder"

internal fun groupIconOf(name: String): ImageVector = when (name) {
    "news" -> Icons.Default.Newspaper
    "sports" -> Icons.Default.EmojiEvents
    "movies" -> Icons.Default.LocalMovies
    "kids" -> Icons.Default.ChildCare
    "nature" -> Icons.Default.Park
    "music" -> Icons.Default.MusicNote
    "star" -> Icons.Default.Star
    "live" -> Icons.Default.LiveTv
    "tv" -> Icons.Default.Tv
    "home" -> Icons.Default.Home
    "calendar" -> Icons.Default.CalendarMonth
    "clock" -> Icons.Default.Schedule
    "grid" -> Icons.Default.GridView
    else -> Icons.Outlined.Folder
}

/** The icon beside a group: the one picked, else Live TV's own lists', else what the name suggests. */
internal fun LiveLook.iconFor(id: String, title: String): ImageVector = groupIcons[id]?.let(::groupIconOf) ?: when (id) {
    ChannelGroup.RECENT -> Icons.Default.History
    ChannelGroup.FAVORITES -> Icons.Default.Star
    ChannelGroup.ALL -> Icons.AutoMirrored.Filled.List
    else -> groupIconOf(usualGroupIcon(id, title))
}

// ==================================================================== sizes

/** How tall the preview is; its width follows from it. */
internal fun LiveLook.previewHeight(): Dp = when (topSize) {
    "SMALL" -> 120.dp
    "LARGE" -> 220.dp
    else -> 180.dp
}

/** How tall a show's logo is beside the preview, leaving room for the description under it. */
internal fun LiveLook.titleLogoHeight(): Dp = when (topSize) {
    "SMALL" -> 34.dp
    "LARGE" -> 84.dp
    else -> 60.dp
}

/** How far down the glow behind the top of the guide reaches. */
internal fun guideGlowHeight(s: LiveTvSettings): Dp =
    if (s.newLiveLayout) s.look.previewHeight() + 40.dp else if (s.smallHeader) 150.dp else 220.dp

/** Space left of the guide, which runs right up to the screen's other edge: just past the button strip when that always stands there. */
internal fun stageStart(look: LiveLook): Dp = if (look.stripAlways) 50.dp else 12.dp

/** The time the guide shows across in the new layout. */
internal fun LiveLook.windowMs(): Long = halfHours * 30L * 60_000L

/** The new layout's row height: a flat grid needs no gaps between its rows. */
internal fun stageRowHeight(size: String, flat: Boolean): Dp = when (size) {
    "COMPACT" -> if (flat) 34.dp else 38.dp
    "LARGE" -> if (flat) 44.dp else 53.dp
    "XLARGE" -> if (flat) 52.dp else 62.dp
    else -> if (flat) 38.dp else 44.dp
}

internal fun stageColumnWidth(s: LiveTvSettings, scale: Float): Dp = when {
    !s.showChannelNames -> 110.dp * scale.coerceAtLeast(1f)
    s.look.columnWidth == "NARROW" -> 175.dp
    s.look.columnWidth == "WIDE" -> 280.dp
    else -> 230.dp
}

// ==================================================================== logos

/** How big logos are in the guide and the channel list, at the guide's size. */
internal fun LiveLook.logoHeight(scale: Float): Dp = when (logoSize) {
    "SMALL" -> 22.dp
    "LARGE" -> 36.dp
    else -> 30.dp
} * scale

/** How much wider than tall the logo's place is. [roomy]: there's space for wide logos. */
internal fun LiveLook.logoRatio(roomy: Boolean): Float = when (logoStyle) {
    "CIRCLE" -> 1f
    "PLAIN" -> if (roomy) 1.55f else 1.4f
    else -> 1.35f
}

/**
 * A channel's logo in the chosen style: on a rounded tile, in a circle, or as it is. [behind]: the
 * color it stands on, when that isn't the usual dark one.
 */
@Composable
internal fun StageLogo(channel: LiveChannel, height: Dp, look: LiveLook, modifier: Modifier = Modifier, roomy: Boolean = true, behind: Color? = null) {
    val style = look.logoStyle
    val shape = if (style == "CIRCLE") CircleShape else RoundedCornerShape(minOf(liveCorner(), height * 0.32f))
    Box(
        modifier.size(width = height * look.logoRatio(roomy), height = height)
            .then(if (style == "PLAIN") Modifier else Modifier.clip(shape).background(LogoTile)),
        contentAlignment = Alignment.Center
    ) {
        LogoPicture(
            channel.logo, channel.logoBackup,
            // Inside a circle, a square's corners would be cut off.
            Modifier.fillMaxSize().padding(if (style == "PLAIN") 1.dp else if (style == "CIRCLE") height * 0.17f else height * 0.09f),
            // Nothing behind it to stand out from: a logo as dark (or as light) as the row gets a thin edge.
            edgeOn = if (style == "PLAIN") behind ?: Color.Black else null
        )
    }
}

/** Behind a logo: dark enough for white logos and light enough for dark ones, on any highlight. */
private val LogoTile = Color(0xFF3A3C44)
