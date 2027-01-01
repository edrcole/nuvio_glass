package com.nuvio.tv.myfiles

import java.util.Locale

/** What a video's file and folder names say it is. */
internal data class FileGuess(
    val title: String,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    /** The last episode, when one file holds several. */
    val lastEpisode: Int? = null,
    val imdb: String? = null,
    val tmdb: Int? = null,
    /** Named the way cameras and phones name their videos. */
    val camera: Boolean = false
) {
    val isEpisode: Boolean get() = episode != null
}

/** Reads titles, years and episode numbers out of file names. No files are opened here. */
internal object FileNames {
    val VIDEO = setOf(
        "mkv", "mp4", "m4v", "avi", "mov", "webm", "ts", "mts", "m2ts", "mpg", "mpeg", "m2v", "wmv", "asf",
        "flv", "divx", "vob", "ogm", "3gp", "3g2", "rm", "rmvb"
    )
    val SUBTITLE = setOf("srt", "vtt", "ass", "ssa")
    /** Folders of extras, which are not titles of their own. */
    private val EXTRAS = setOf(
        "extras", "extra", "featurettes", "featurette", "behind the scenes", "deleted scenes", "interviews",
        "trailers", "trailer", "sample", "samples", "scenes", "shorts", "bonus"
    )
    private val HOME_FOLDERS = setOf(
        "home videos", "home video", "home movies", "family videos", "camera", "dcim", "my videos", "camera roll"
    )

    private val EPISODE = Regex("""(?<![a-z0-9])s(\d{1,2})[ ._-]*e(\d{1,3})(?:[ ._-]*(?:-|e|-e)[ ._]?(\d{1,3})(?!\d))?""", RegexOption.IGNORE_CASE)
    private val CROSS = Regex("""(?<![a-z0-9])(\d{1,2})x(\d{2,3})(?![a-z0-9])""", RegexOption.IGNORE_CASE)
    private val WORDS = Regex("""season[ ._-]*(\d{1,2})[ ._,-]*episode[ ._-]*(\d{1,3})""", RegexOption.IGNORE_CASE)
    private val EPISODE_ONLY = Regex("""(?<![a-z0-9])(?:episode|ep|e)[ ._-]*(\d{1,3})(?![a-z0-9])""", RegexOption.IGNORE_CASE)
    private val LEADING = Regex("""^(\d{1,3})(?=[ ._-]|$)""")
    private val SEASON_FOLDER = Regex("""^(?:season|series|staffel|saison|temporada|sezon|s)[ ._-]*(\d{1,2})$""", RegexOption.IGNORE_CASE)
    private val YEAR = Regex("""(?<!\d)(19[2-9]\d|20[0-4]\d)(?!\d|p)""")
    private val IMDB = Regex("""(?<![a-z0-9])tt\d{7,9}(?!\d)""", RegexOption.IGNORE_CASE)
    private val TMDB = Regex("""tmdb(?:id)?[-=: ](\d{1,8})""", RegexOption.IGNORE_CASE)
    private val JUNK = Regex(
        """(?<![a-z0-9])(?:2160p|1440p|1080p|1080i|720p|576p|480p|4k|uhd|hdr10|hdr|blu-?ray|bdrip|brrip|bdremux|remux|web-?dl|web-?rip|webrip|hdtv|dvdrip|dvd|x26[45]|h[ ._]?26[45]|hevc|xvid|divx|aac|ac3|dts|truehd|atmos|10bit|proper|repack|extended|unrated|remastered|directors[ ._]cut|multi)(?![a-z0-9])""",
        RegexOption.IGNORE_CASE
    )
    private val CAMERA = Regex(
        """^(?:vid|img|mvi|mov|dsc|dscn|dscf|pxl|gopr|gh\d{2}|gx\d{2}|dji|wa|whatsapp video)[ _-]?e?\d{3,}.*|^c\d{4}$|^p\d{7}$|^\d{8}[_-]\d{6}.*|^\d{4}-\d{2}-\d{2}[ _-].*""",
        RegexOption.IGNORE_CASE
    )
    private val DATE = Regex("""(?<!\d)(19\d{2}|20\d{2})[-_.]?(0[1-9]|1[0-2])[-_.]?(0[1-9]|[12]\d|3[01])(?!\d)""")

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.US)
    fun isVideo(name: String): Boolean = !name.startsWith(".") && extension(name) in VIDEO
    fun isSubtitle(name: String): Boolean = !name.startsWith(".") && extension(name) in SUBTITLE
    fun isExtraFolder(name: String): Boolean = name.trim().lowercase(Locale.US) in EXTRAS
    fun isHomeFolder(name: String): Boolean = name.trim().lowercase(Locale.US) in HOME_FOLDERS
    fun isExtraFile(name: String): Boolean {
        val stem = name.substringBeforeLast('.').lowercase(Locale.US)
        return stem == "sample" || stem == "trailer" || stem.endsWith("-sample") || stem.endsWith(".sample") || stem.endsWith("-trailer")
    }

    /** [path] is the video's path under the folder that was added, with "/" between its parts. */
    fun guess(path: String): FileGuess {
        val parts = path.split('/').filter { it.isNotBlank() }
        val stem = parts.lastOrNull().orEmpty().substringBeforeLast('.')
        val folders = parts.dropLast(1)
        val imdb = (listOf(stem) + folders.reversed()).firstNotNullOfOrNull { IMDB.find(it)?.value?.lowercase(Locale.US) }
        val tmdb = (listOf(stem) + folders.reversed()).firstNotNullOfOrNull { TMDB.find(it)?.groupValues?.get(1)?.toIntOrNull() }
        val seasonFolder = folders.lastOrNull()?.let { SEASON_FOLDER.find(it.trim())?.groupValues?.get(1)?.toIntOrNull() }
        // The folder that names the show or film: the nearest one that isn't just "Season 2".
        val named = folders.lastOrNull { SEASON_FOLDER.find(it.trim()) == null }

        val marked = EPISODE.find(stem) ?: WORDS.find(stem) ?: CROSS.find(stem)
        if (marked != null) {
            val before = stem.substring(0, marked.range.first)
            val name = titleOf(before).ifBlank { named?.let(::titleOf).orEmpty() }
            val year = yearOf(before)?.first ?: named?.let { yearOf(it)?.first }
            val first = marked.groupValues[2].toInt()
            return FileGuess(name, year, marked.groupValues[1].toInt(), first,
                marked.groupValues.getOrNull(3)?.toIntOrNull()?.takeIf { it > first && it - first < 20 }, imdb, tmdb)
        }
        if (seasonFolder != null && named != null) {
            val number = (EPISODE_ONLY.find(stem) ?: LEADING.find(stem.trim()))?.groupValues?.get(1)?.toIntOrNull()
            if (number != null) return FileGuess(titleOf(named), yearOf(named)?.first, seasonFolder, number, null, imdb, tmdb)
        }
        if (CAMERA.matches(stem)) return FileGuess(clean(stem), camera = true, imdb = imdb, tmdb = tmdb)
        val own = titleOf(stem)
        val ownYear = yearOf(stem)?.first
        if (ownYear != null && own.isNotBlank()) return FileGuess(own, ownYear, imdb = imdb, tmdb = tmdb)
        // "Interstellar (2014)/movie.mkv": the folder knows better than the file.
        val folderYear = named?.let { yearOf(it)?.first }
        if (named != null && folderYear != null && titleOf(named).isNotBlank()) return FileGuess(titleOf(named), folderYear, imdb = imdb, tmdb = tmdb)
        return FileGuess(own, ownYear, imdb = imdb, tmdb = tmdb)
    }

    /** "4K", "1080p"..., when the name says so. */
    fun quality(name: String): String? {
        val n = name.lowercase(Locale.US)
        return when {
            Regex("""(?<![a-z0-9])(2160p|4k|uhd)(?![a-z0-9])""").containsMatchIn(n) -> "4K"
            "1440p" in n -> "1440p"
            "1080p" in n || "1080i" in n -> "1080p"
            "720p" in n -> "720p"
            "576p" in n -> "576p"
            "480p" in n -> "480p"
            else -> null
        }
    }

    /** The day in a name like VID_20260809_141500, as year, month and day. */
    fun dateIn(name: String): Triple<Int, Int, Int>? =
        DATE.find(name)?.let { Triple(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) }

    /** The language a subtitle beside a video is in: "Film.en.srt" gives "en". */
    fun subtitleLanguage(subtitle: String, video: String): String {
        val rest = subtitle.substringBeforeLast('.').removePrefix(video.substringBeforeLast('.')).trim('.', '-', '_', ' ')
        return rest.split('.', '_', ' ').firstOrNull { it.length in 2..3 && it.all(Char::isLetter) }?.lowercase(Locale.US)
            ?: rest.split('.', '_', ' ').firstOrNull { it.length > 3 && it.all(Char::isLetter) && it.lowercase(Locale.US) !in setOf("forced", "default") }?.lowercase(Locale.US)
            ?: "und"
    }

    fun belongsTo(subtitle: String, video: String): Boolean {
        val stem = video.substringBeforeLast('.').lowercase(Locale.US)
        val own = subtitle.substringBeforeLast('.').lowercase(Locale.US)
        return own == stem || own.startsWith("$stem.") || own.startsWith("$stem-") || own.startsWith("${stem}_")
    }

    /** For comparing titles: no accents, case, "the" at the start or punctuation. */
    fun plain(title: String): String =
        java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.US).replace("&", " and ").replace(Regex("['’]"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().removePrefix("the ").trim()

    /** The year in [text] and where it starts: the last one that has a title in front of it ("2012 (2009)"). */
    private fun yearOf(text: String): Pair<Int, Int>? {
        val junk = JUNK.find(text)?.range?.first ?: text.length
        val all = YEAR.findAll(text).filter { it.range.first <= junk }.toList()
        val best = all.lastOrNull { clean(text.substring(0, it.range.first)).isNotBlank() } ?: return null
        return best.value.toInt() to best.range.first
    }

    private fun titleOf(text: String): String {
        val end = minOf(yearOf(text)?.second ?: text.length, JUNK.find(text)?.range?.first?.takeIf { it > 0 } ?: text.length)
        return clean(text.substring(0, end))
    }

    private fun clean(text: String): String =
        text.replace(Regex("""\{[^}]*\}|\[[^\]]*\]"""), " ").replace(Regex("""[._]+"""), " ")
            .replace(Regex("""\(\s*\)|[(\[{]\s*$"""), " ").replace(Regex("""\s+"""), " ").trim(' ', '-', ',', '(', '[', '{')
}
