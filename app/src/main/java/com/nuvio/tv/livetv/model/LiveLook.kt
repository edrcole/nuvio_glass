package com.nuvio.tv.livetv.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * How the new Live TV layout looks. Kept as one saved value ([encode]), apart from the settings
 * the Original layout uses, so changing one layout never changes the other.
 */
data class LiveLook(
    /** "" follows the app's color theme, or another theme's name (AppTheme) just for Live TV. */
    val accent: String = "",
    /** The highlighted item: WHITE, ACCENT, THEME or OUTLINE. */
    val highlight: String = "WHITE",
    /** Category colors in the guide: OFF, STRIP or TINT. */
    val categories: String = "OFF",
    /** Info panel and preview: SMALL, STANDARD or LARGE. */
    val topSize: String = "STANDARD",
    val previewRight: Boolean = false,
    /** Half hours the guide shows across (3 to 8). */
    val halfHours: Int = 5,
    /** NARROW, STANDARD or WIDE. */
    val columnWidth: String = "STANDARD",
    /** TILE, CIRCLE or PLAIN. */
    val logoStyle: String = "PLAIN",
    /** SMALL, STANDARD or LARGE. */
    val logoSize: String = "STANDARD",
    /** The button strip stays beside the guide; off: it comes with the group list. */
    val stripAlways: Boolean = false,
    val stripOrder: List<String> = STRIP,
    val stripHidden: Set<String> = STRIP_EXTRAS,
    /** Group id to icon name ([ICONS]) and to color name ([COLORS]). */
    val groupIcons: Map<String, String> = emptyMap(),
    val groupColors: Map<String, String> = emptyMap(),
    /** The group list is sorted by category ([GroupCategory]) instead of by playlist. */
    val byCategory: Boolean = false,
    /** Group id to the category picked for it; the others go by their name. */
    val groupCategories: Map<String, String> = emptyMap(),
    /** Part of the guide ([GUIDE_PARTS]) to a color: one of [GUIDE_COLORS] or your own ("#1B2A41"). The rest follow the background. */
    val guideColors: Map<String, String> = emptyMap(),
    /** One continuous grid; off: a box around every show. */
    val flat: Boolean = false,
    /** Behind full-screen bars and menus: CLEAR, LIGHT, SOFT or SOLID. */
    val shade: String = "SOFT",
    /** Dimmer text for shows that aren't highlighted. */
    val soften: Boolean = false,
    /** What the remote's buttons do, shown in the guide and over the picture. */
    val hints: Boolean = true,
    /** The small line under a show's name in the guide: time left, "Ended", or when it starts. */
    val showLine: Boolean = true,
    /** "My look", kept while another quick look is on ([LiveLooks]). */
    val mine: String = ""
) {
    /** The strip's buttons in order, with any a newer version added at the end. */
    val stripAll: List<String> get() = (stripOrder.filter { it in STRIP } + STRIP).distinct()

    /** The ones shown. Settings always is, so there is a way back. */
    val stripShown: List<String> get() = stripAll.filter { it == SETTINGS || it !in stripHidden }

    fun stripMoved(id: String, by: Int): LiveLook {
        val all = stripAll.toMutableList()
        val from = all.indexOf(id)
        val to = from + by
        if (from < 0 || to !in all.indices) return this
        all.add(to, all.removeAt(from))
        return copy(stripOrder = all)
    }

    fun stripToggled(id: String): LiveLook =
        if (id == SETTINGS) this else copy(stripHidden = if (id in stripHidden) stripHidden - id else stripHidden + id)

    fun withGroupIcon(group: String, icon: String?): LiveLook =
        copy(groupIcons = if (icon == null) groupIcons - group else groupIcons + (group to icon))

    fun withGroupColor(group: String, color: String?): LiveLook =
        copy(groupColors = if (color == null) groupColors - group else groupColors + (group to color))

    /** [category] null: by the group's name again. */
    fun withGroupCategory(group: String, category: GroupCategory?): LiveLook =
        copy(groupCategories = if (category == null) groupCategories - group else groupCategories + (group to category.name))

    fun withGuideColor(part: String, color: String?): LiveLook =
        copy(guideColors = if (color == null) guideColors - part else guideColors + (part to color))

    /** Only what differs from the defaults, so a later default still reaches people who never changed it. */
    fun encode(): String {
        val d = LiveLook()
        val o = JSONObject()
        if (accent != d.accent) o.put("accent", accent)
        if (highlight != d.highlight) o.put("highlight", highlight)
        if (categories != d.categories) o.put("categories", categories)
        if (topSize != d.topSize) o.put("top", topSize)
        if (previewRight != d.previewRight) o.put("right", previewRight)
        if (halfHours != d.halfHours) o.put("half_hours", halfHours)
        if (columnWidth != d.columnWidth) o.put("column", columnWidth)
        if (logoStyle != d.logoStyle) o.put("logo", logoStyle)
        if (logoSize != d.logoSize) o.put("logo_size", logoSize)
        if (stripAlways != d.stripAlways) o.put("strip_always", stripAlways)
        if (stripOrder != d.stripOrder) o.put("strip", JSONArray(stripOrder))
        if (stripHidden != d.stripHidden) o.put("strip_hidden", JSONArray(stripHidden.sorted()))
        if (groupIcons.isNotEmpty()) o.put("icons", JSONObject(groupIcons.toSortedMap() as Map<*, *>))
        if (groupColors.isNotEmpty()) o.put("colors", JSONObject(groupColors.toSortedMap() as Map<*, *>))
        if (byCategory != d.byCategory) o.put("by_category", byCategory)
        if (groupCategories.isNotEmpty()) o.put("group_categories", JSONObject(groupCategories.toSortedMap() as Map<*, *>))
        if (guideColors.isNotEmpty()) o.put("guide", JSONObject(guideColors.toSortedMap() as Map<*, *>))
        if (flat != d.flat) o.put("flat", flat)
        if (shade != d.shade) o.put("shade", shade)
        if (soften != d.soften) o.put("soften", soften)
        if (hints != d.hints) o.put("hints", hints)
        if (showLine != d.showLine) o.put("show_line", showLine)
        if (mine != d.mine) o.put("mine", mine)
        return if (o.length() == 0) "" else o.toString()
    }

    companion object {
        const val SETTINGS = "settings"
        const val SEARCH = "search"
        const val NOW = "now"
        /** The strip's buttons, in their usual order. */
        val STRIP = listOf("multiview", "recordings", "builder", SETTINGS, "options", SEARCH, NOW)
        /** Off until turned on: both have another way to reach them. */
        val STRIP_EXTRAS = setOf(SEARCH, NOW)
        val HALF_HOURS = listOf(3, 4, 5, 6, 8)
        val ICONS = listOf("folder", "news", "sports", "movies", "kids", "nature", "music", "star", "live", "tv", "home", "calendar", "clock", "grid")
        val COLORS = listOf("blue", "cyan", "green", "lime", "yellow", "orange", "red", "pink", "purple")

        val GUIDE_PARTS = listOf("bg", "now", "next", "past", "channel", "buttons", "bar", "text", "name", "border", "playing")
        val GUIDE_COLORS = listOf("gray") + COLORS
        /** No box at all. Only the buttons ("buttons") can have it. */
        const val CLEAR = "clear"
        /** Color sets that go together, by name. */
        val GUIDE_SETS: Map<String, Map<String, String>> = linkedMapOf(
            "ocean" to mapOf("now" to "blue", "next" to "blue", "past" to "blue", "channel" to "cyan", "bar" to "cyan"),
            "forest" to mapOf("now" to "green", "next" to "green", "past" to "green", "channel" to "lime", "bar" to "yellow", "text" to "yellow"),
            "ember" to mapOf("now" to "red", "next" to "orange", "past" to "orange", "channel" to "red", "bar" to "orange", "text" to "orange"),
            "plum" to mapOf("now" to "purple", "next" to "purple", "past" to "purple", "channel" to "pink", "bar" to "pink")
        )
        private val OWN_COLOR = Regex("#[0-9A-F]{6}")

        /** Anything missing, unknown or out of range reads as the default. */
        fun decode(text: String?): LiveLook {
            val d = LiveLook()
            if (text.isNullOrBlank()) return d
            val o = runCatching { JSONObject(text) }.getOrNull() ?: return d
            fun pick(key: String, default: String, vararg known: String) = o.optString(key, default).takeIf { it in known } ?: default
            fun list(key: String): List<String>? = o.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) } }
            fun map(key: String, known: List<String>): Map<String, String> = o.optJSONObject(key)?.let { m ->
                m.keys().asSequence().associateWith { m.optString(it) }.filterValues { it in known }
            }.orEmpty()
            return LiveLook(
                accent = o.optString("accent", d.accent),
                highlight = pick("highlight", d.highlight, "WHITE", "ACCENT", "THEME", "OUTLINE"),
                categories = pick("categories", d.categories, "OFF", "STRIP", "TINT"),
                topSize = pick("top", d.topSize, "SMALL", "STANDARD", "LARGE"),
                previewRight = o.optBoolean("right", d.previewRight),
                halfHours = o.optInt("half_hours", d.halfHours).takeIf { it in HALF_HOURS } ?: d.halfHours,
                columnWidth = pick("column", d.columnWidth, "NARROW", "STANDARD", "WIDE"),
                logoStyle = pick("logo", d.logoStyle, "TILE", "CIRCLE", "PLAIN"),
                logoSize = pick("logo_size", d.logoSize, "SMALL", "STANDARD", "LARGE"),
                stripAlways = o.optBoolean("strip_always", d.stripAlways),
                stripOrder = list("strip") ?: d.stripOrder,
                stripHidden = list("strip_hidden")?.toSet() ?: d.stripHidden,
                groupIcons = map("icons", ICONS),
                groupColors = map("colors", COLORS),
                byCategory = o.optBoolean("by_category", d.byCategory),
                groupCategories = map("group_categories", GroupCategory.entries.map { it.name }),
                guideColors = o.optJSONObject("guide")?.let { m ->
                    m.keys().asSequence().filter { it in GUIDE_PARTS }.associateWith { m.optString(it) }
                        .filter { (part, color) -> color in GUIDE_COLORS || OWN_COLOR.matches(color) || (part == "buttons" && color == CLEAR) }
                }.orEmpty(),
                flat = o.optBoolean("flat", d.flat),
                shade = pick("shade", d.shade, "CLEAR", "LIGHT", "SOFT", "SOLID"),
                soften = o.optBoolean("soften", d.soften),
                hints = o.optBoolean("hints", d.hints),
                showLine = o.optBoolean("show_line", d.showLine),
                mine = o.optString("mine", d.mine)
            )
        }
    }
}

/** What the channel column shows: every mix of logo, number and name but none at all. */
enum class ChannelColumn(val logo: Boolean, val number: Boolean, val named: Boolean) {
    LOGO_NUMBER_NAME(true, true, true), LOGO_NAME(true, false, true), NUMBER_NAME(false, true, true), NAME(false, false, true),
    LOGO_NUMBER(true, true, false), LOGO(true, false, false), NUMBER(false, true, false);

    fun on(s: LiveTvSettings): LiveTvSettings = s.copy(showChannelLogos = logo, showChannelNumbers = number, showChannelNames = named)

    companion object {
        /** With all three switched off (possible before), the names are what is left. */
        fun of(s: LiveTvSettings): ChannelColumn =
            entries.firstOrNull { it.logo == s.showChannelLogos && it.number == s.showChannelNumbers && it.named == s.showChannelNames } ?: NAME
    }
}

/**
 * Quick looks: how much Live TV shows and how big it is, set in one go. They never touch colors.
 * A mix that isn't one of them is "My look", kept so it can be picked again.
 */
enum class LiveLooks(private val parts: Parts) {
    STANDARD(Parts()),
    CLEAN(Parts(shade = "LIGHT", quality = false, counts = false, playlist = false, tags = false, frameRate = false)),
    DETAILED(Parts(top = "LARGE", categories = "STRIP", times = true)),
    COMPACT(Parts(size = "COMPACT", flat = true, top = "SMALL", halfHours = 6, column = "NARROW", playlist = false)),
    CINEMA(Parts(top = "LARGE", shade = "LIGHT", soften = true, quality = false, counts = false, playlist = false, tags = false, frameRate = false));

    /** Everything a quick look sets. */
    private data class Parts(
        val size: String = "STANDARD", val top: String = "STANDARD", val flat: Boolean = false, val shade: String = "SOFT",
        val quality: Boolean = true, val counts: Boolean = true, val categories: String = "OFF", val halfHours: Int = 5,
        val column: String = "STANDARD", val soften: Boolean = false, val details: Boolean = true, val playlist: Boolean = true,
        val tags: Boolean = true, val times: Boolean = false, val frameRate: Boolean = true
    ) {
        fun on(s: LiveTvSettings): LiveTvSettings {
            val hidden = s.guideInfoHidden.split(',').filter { it.isNotBlank() && it != TAGS } + listOfNotNull(TAGS.takeIf { !tags })
            return s.copy(
                guideSize = size, showQualityBadges = quality, showGroupCounts = counts, showPlaylistInInfo = playlist,
                showProgramDetails = details, showProgramTimes = times, showFrameRate = frameRate, guideInfoHidden = hidden.joinToString(","),
                look = s.look.copy(
                    topSize = top, flat = flat, shade = shade, categories = categories, halfHours = halfHours,
                    columnWidth = column, soften = soften
                )
            )
        }

        fun encode(): String = listOf(
            size, top, flat, shade, quality, counts, categories, halfHours, column, soften, details, playlist, tags, times, frameRate
        ).joinToString("|")

        companion object {
            fun of(s: LiveTvSettings): Parts {
                val hidden = s.guideInfoHidden.split(',')
                return Parts(
                    s.effectiveGuideSize, s.look.topSize, s.look.flat, s.look.shade, s.showQualityBadges, s.showGroupCounts,
                    s.look.categories, s.look.halfHours, s.look.columnWidth, s.look.soften, s.showProgramDetails,
                    s.showPlaylistInInfo, TAGS !in hidden, s.showProgramTimes, s.showFrameRate
                )
            }

            fun decode(text: String): Parts? {
                val v = text.split('|')
                if (v.size != 15) return null
                return Parts(
                    v[0], v[1], v[2] == "true", v[3], v[4] == "true", v[5] == "true", v[6], v[7].toIntOrNull() ?: return null, v[8],
                    v[9] == "true", v[10] == "true", v[11] == "true", v[12] == "true", v[13] == "true", v[14] == "true"
                )
            }
        }
    }

    companion object {
        private const val TAGS = "tags"

        /** The quick look in use, or null for a mix of your own. */
        fun of(s: LiveTvSettings): LiveLooks? = Parts.of(s).let { now -> entries.firstOrNull { it.parts == now } }

        /** There is a look of your own to go back to (or it is the one in use). */
        fun hasMine(s: LiveTvSettings): Boolean = of(s) == null || Parts.decode(s.look.mine) != null

        /** Switches to [look] (null: My look). A mix of your own is kept first. */
        fun use(s: LiveTvSettings, look: LiveLooks?): LiveTvSettings {
            val kept = if (of(s) == null) s.copy(look = s.look.copy(mine = Parts.of(s).encode())) else s
            val parts = look?.parts ?: Parts.decode(kept.look.mine) ?: return s
            return parts.on(kept)
        }

        /** The next choice in the list: the five looks, then My look when there is one. */
        fun step(s: LiveTvSettings, by: Int): LiveTvSettings {
            val list: List<LiveLooks?> = entries + if (hasMine(s)) listOf(null) else emptyList()
            return use(s, list[Math.floorMod(list.indexOf(of(s)) + by, list.size)])
        }
    }
}
