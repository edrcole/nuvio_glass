package com.nuvio.tv.livetv.model

/**
 * What a playlist's group is about, for a group list sorted by category instead of by playlist. Worked
 * out from the group's name, or picked by the viewer. In the order the list shows them.
 */
enum class GroupCategory(
    /** English, as the text table has it. */
    val title: String,
    /** The entry that holds every channel of the category. */
    val all: String,
    val icon: String,
    private val words: List<String>
) {
    SPORTS("Sports", "All sports", "sports", listOf("sport", "spor", "deport", "desport", "esporte", "football", "foot", "fussball", "futbol", "f\u00fatbol", "futebol", "soccer", "basketball", "baseball", "hockey", "tennis", "golf", "racing", "motogp", "formula", "f1", "cricket", "rugby", "wrestling", "boxing", "nfl", "nba", "nhl", "mlb", "ufc", "ppv", "espn", "dazn", "bein", "\u0631\u064a\u0627\u0636", "\u0627\u0644\u0631\u064a\u0627\u0636")),
    MOVIES("Movies", "All movies", "movies", listOf("movie", "cinema", "cin\u00e9ma", "film", "pelicula", "pel\u00edcula", "cine", "kino", "\u0623\u0641\u0644\u0627\u0645", "\u0627\u0641\u0644\u0627\u0645")),
    ENTERTAINMENT("Entertainment", "All entertainment", "tv", listOf("entertain", "entreten", "divertiss", "unterhaltung", "rozrywk", "comedy", "comedia", "drama", "reality", "series", "seriale", "serien", "crime", "variety", "gaming", "\u062a\u0631\u0641\u064a\u0647", "\u0645\u0633\u0644\u0633\u0644")),
    NEWS("News", "All news", "news", listOf("news", "noticia", "not\u00edcia", "nachrichten", "infos", "wiadomo", "weather", "current affairs", "business", "\u0623\u062e\u0628\u0627\u0631", "\u0627\u062e\u0628\u0627\u0631")),
    KIDS("Kids", "All kids", "kids", listOf("kid", "child", "family", "cartoon", "anime", "animation", "infantil", "kinder", "enfant", "jeunesse", "dzieci", "\u0623\u0637\u0641\u0627\u0644", "\u0627\u0637\u0641\u0627\u0644")),
    DOCUMENTARIES("Documentaries", "All documentaries", "nature", listOf("docu", "doku", "nature", "science", "history", "wildlife", "animal", "discovery", "\u0648\u062b\u0627\u0626\u0642")),
    MUSIC("Music", "All music", "music", listOf("music", "m\u00fasica", "musique", "musik", "muzyk", "muzik", "radio", "concert", "\u0645\u0648\u0633\u064a\u0642")),
    LIFESTYLE("Lifestyle", "All lifestyle", "home", listOf("lifestyle", "life style", "cook", "food", "kitchen", "travel", "fashion", "health", "fitness", "shopping", "home and garden")),
    GENERAL("General", "All general", "live", emptyList());

    /** Its heading's id, and the id of its "All" entry. */
    val key: String get() = PREFIX + name

    companion object {
        const val PREFIX = "cat:"

        /** Kept with the folded headings: the categories were folded once, so later choices are the viewer's. */
        const val FOLDED_ONCE = "cat:folded"

        /** Which wins when a name fits several: "Sports News" is sports, "Kids Movies" is for kids. */
        private val order = listOf(SPORTS, NEWS, KIDS, MOVIES, MUSIC, DOCUMENTARIES, LIFESTYLE, ENTERTAINMENT)
        private val known = java.util.concurrent.ConcurrentHashMap<String, GroupCategory>()

        fun isKey(id: String?): Boolean = id != null && id.startsWith(PREFIX)
        fun ofKey(id: String?): GroupCategory? = id?.takeIf(::isKey)?.let { k -> entries.firstOrNull { it.key == k } }

        /** The category a group's name says, by whole words or how they start. */
        fun named(title: String): GroupCategory {
            if (known.size > 4_000) known.clear()
            return known.getOrPut(title) {
                val words = " " + title.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").trim() + " "
                order.firstOrNull { c -> c.words.any { words.contains(" $it") } } ?: GENERAL
            }
        }

        /** [picked]: the viewer's own choices, group id to category name. */
        fun of(groupId: String, title: String, picked: Map<String, String>): GroupCategory =
            picked[groupId]?.let { p -> entries.firstOrNull { it.name == p } } ?: named(title)

        /**
         * [groups] sorted by category: your own and favorite groups first as they were, then each category
         * with its groups in the order they had, after an entry with all of its channels when it has several.
         */
        fun sorted(groups: List<ChannelGroup>, picked: Map<String, String>): List<ChannelGroup> {
            val (top, rest) = groups.partition { it.favorite || it.sourceId == null }
            val by = rest.groupBy { of(it.id, it.title, picked) }
            return top + entries.flatMap { c ->
                val inIt = by[c].orEmpty().map { it.copy(category = c.key) }
                val open = inIt.filter { !it.locked }
                if (open.size < 2) inIt
                else listOf(ChannelGroup(c.key, c.all, open.sumOf { it.count }, special = true, category = c.key)) + inIt
            }
        }
    }
}
