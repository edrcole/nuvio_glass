package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.core.debrid.StreamTextSizeParser
import com.nuvio.tv.data.local.BadStreamLinks
import com.nuvio.tv.domain.model.DebridStreamLanguage
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.livetv.data.ChannelSources
import com.nuvio.tv.ui.util.languageCodeToName
import java.util.Locale

/** One link whose sound can be played with the video on screen. */
internal data class AudioSourceChoice(
    val stream: Stream,
    val key: String,
    val languages: List<String>,
    /** "5.1, 11 GB, 1080p Blu-ray, Add-on". */
    val detail: String,
    /** Made from the same release as the video, so its sound most likely lines up. */
    val sameVersion: Boolean,
    /** "Atmos", "7.1", "5.1", "Stereo", or nothing when the link doesn't say. */
    val sound: String = "",
    /** The studio's own sound, not squeezed to a smaller size. Only large files have it. */
    val lossless: Boolean = false,
    val bytes: Long? = null
) {
    /** Links with the same kind sound the same, so a few of each are enough. */
    val kind: Any get() = Triple(languages.toSet(), sound, lossless)
}

/** The buttons above the list. */
internal enum class AudioSourceFilter(val matches: (AudioSourceChoice) -> Boolean) {
    SAME_VERSION({ it.sameVersion }),
    ATMOS({ it.sound == "Atmos" }),
    SURROUND({ it.sound == "5.1" || it.sound == "7.1" }),
    STEREO({ it.sound == "Stereo" }),
    LOSSLESS({ it.lossless });

    private val isSound get() = this == ATMOS || this == SURROUND || this == STEREO

    /** [on] after this one is pressed. A link has one sound, so only one of those can be on. */
    fun pressed(on: Set<AudioSourceFilter>): Set<AudioSourceFilter> =
        if (this in on) on - this else on.filterNot { isSound && it.isSound }.toSet() + this
}

/** The links to offer, and how many were left out because their sound can't be used on its own. */
internal data class AudioSourceChoices(val list: List<AudioSourceChoice> = emptyList(), val leftOut: Int = 0) {
    val languages: List<String> get() = list.flatMap { it.languages }.distinct()

    /** The filters some link here answers to. */
    val filters: List<AudioSourceFilter> get() = AudioSourceFilter.entries.filter { list.any(it.matches) }

    fun matching(language: String?, filters: Set<AudioSourceFilter>): List<AudioSourceChoice> =
        list.filter { choice -> (language == null || language in choice.languages) && filters.all { it.matches(choice) } }

    companion object {
        const val OF_EACH_KIND = 3

        /** The first few of each kind in [matching]; those in [keep] stay whatever their place. */
        fun fewOfEach(matching: List<AudioSourceChoice>, keep: Set<String?> = emptySet()): List<AudioSourceChoice> {
            val counts = HashMap<Any, Int>()
            return matching.filter { choice ->
                val place = counts.merge(choice.kind, 1, Int::plus) ?: 1
                place <= OF_EACH_KIND || choice.key in keep
            }
        }

        /** What is known of the video on screen, to tell which links were made from the same release. */
        internal class Video(val url: String?, val kind: String, val group: String, val cut: String)

        /** What one link came to: a [choice], one that is [leftOut] because its sound can't be used, or nothing. */
        internal class Found(val choice: AudioSourceChoice?, val leftOut: Boolean = false)

        /** [playing] describes the video: its name, description and file name. */
        fun video(playingUrl: String?, playing: List<String?>): Video {
            val text = playing.filterNotNull().joinToString("\n")
            val group = playing.firstNotNullOfOrNull { line ->
                line?.let(DirectDebridStreamFilter::releaseGroupFromText)?.takeIf { it.isNotEmpty() }
            }.orEmpty()
            return Video(playingUrl, kindOf(text), group, cutOf(text))
        }

        fun of(streams: List<Stream>, playingUrl: String?, playing: List<String?>): AudioSourceChoices {
            val video = video(playingUrl, playing)
            return arrange(streams.map { find(it, video) })
        }

        fun find(stream: Stream, video: Video): Found {
            val url = stream.getStreamUrl()?.takeIf { it.isNotBlank() }
            if (url != null && url == video.url) return Found(null)
            if (!usable(stream, video.url)) return Found(null, leftOut = true)
            val text = textOf(stream)
            val group = stream.behaviorHints?.filename?.let(DirectDebridStreamFilter::releaseGroupFromText).orEmpty()
                .ifEmpty { DirectDebridStreamFilter.releaseGroupFromText(stream.name.orEmpty()) }
            val sameGroup = video.group.isNotEmpty() && group.equals(video.group, ignoreCase = true)
            val kind = kindOf(text)
            val sound = soundOf(stream, text)
            val bytes = StreamTextSizeParser.effectiveSizeBytes(stream)?.takeIf { it > 0 }
            return Found(
                AudioSourceChoice(
                    stream = stream,
                    key = stream.stableKey(),
                    languages = languagesOf(stream),
                    detail = listOf(
                        sound,
                        bytes?.let(::sizeOf).orEmpty(),
                        listOf(ChannelSources.qualityName(ChannelSources.heightOf(stream)), if (kind == BLURAY) "Blu-ray" else kind)
                            .filter { it.isNotBlank() }.joinToString(" "),
                        stream.addonName
                    ).filter { it.isNotBlank() }.joinToString(", "),
                    sameVersion = cutOf(text) == video.cut && (sameGroup || (kind.isNotEmpty() && kind == video.kind)),
                    sound = sound,
                    lossless = LOSSLESS.containsMatchIn(text),
                    bytes = bytes
                )
            )
        }

        /** The ones most likely to line up first. Then the smallest: the whole file is downloaded for its sound. */
        fun arrange(found: List<Found>): AudioSourceChoices = AudioSourceChoices(
            found.mapNotNull { it.choice }.filterNot { BadStreamLinks.isBad(it.stream) }.distinctBy { it.key }
                .sortedWith(compareByDescending<AudioSourceChoice> { it.sameVersion }.thenBy { it.bytes ?: Long.MAX_VALUE }),
            found.count { it.leftOut }
        )

        private fun usable(stream: Stream, playingUrl: String?): Boolean {
            if (stream.isTorrent() || stream.isUsenet() || stream.serverTarget != null || stream.youTubeIdToResolve() != null) return false
            val url = stream.getStreamUrl()?.takeIf { it.isNotBlank() } ?: return stream.isDirectDebrid()
            return ExternalAudioMergePolicy.canMerge(playingUrl ?: PLACEHOLDER, url)
        }

        private fun nameOf(language: DebridStreamLanguage): String =
            if (language == DebridStreamLanguage.LA) language.label else languageCodeToName(language.code)

        /** What a link says about its subtitles, up to where it goes on about something else. */
        private val SUBTITLES = Regex("(?:\\b(?:e-?|m-?|multi-?)?sub(?:s|bed|titles?)?\\b|\uD83D\uDCAC|\uD83D\uDCDD)[^\n|/\uD83D\uDD0A\uD83C\uDFA7]*", RegexOption.IGNORE_CASE)
        private val FLAG = Regex("[\\x{1F1E6}-\\x{1F1FF}]{2}")
        private val FLAGS = mapOf(
            "GB" to DebridStreamLanguage.EN, "US" to DebridStreamLanguage.EN, "IN" to DebridStreamLanguage.HI,
            "IT" to DebridStreamLanguage.IT, "ES" to DebridStreamLanguage.ES, "MX" to DebridStreamLanguage.LA,
            "FR" to DebridStreamLanguage.FR, "DE" to DebridStreamLanguage.DE, "PT" to DebridStreamLanguage.PT,
            "BR" to DebridStreamLanguage.PT, "PL" to DebridStreamLanguage.PL, "CZ" to DebridStreamLanguage.CS,
            "JP" to DebridStreamLanguage.JA, "KR" to DebridStreamLanguage.KO, "CN" to DebridStreamLanguage.ZH,
            "TW" to DebridStreamLanguage.ZH, "IL" to DebridStreamLanguage.HE
        )

        /** The languages of the sound. Those of the subtitles are left out: many links list both. */
        private fun languagesOf(stream: Stream): List<String> {
            fun String?.sound() = this?.replace(SUBTITLES, " ")
            val bare = stream.copy(name = stream.name.sound(), title = stream.title.sound(), description = stream.description.sound())
            val flags = FLAG.findAll(listOfNotNull(bare.name, bare.title, bare.description).joinToString("\n")).mapNotNull { flag ->
                FLAGS[flag.value.codePoints().toArray().joinToString("") { ('A' + (it - 0x1F1E6)).toString() }]
            }
            return (DirectDebridStreamFilter.streamLanguages(bare) + flags).map(::nameOf).distinct()
        }

        /** Whether [track] is in [language], one of the names the list of sources uses. */
        fun speaks(track: TrackInfo, language: String): Boolean {
            val known = DebridStreamLanguage.entries.firstOrNull { nameOf(it) == language } ?: return false
            if (DirectDebridStreamFilter.textMatchesLanguage(track.name, known.code)) return true
            val code = track.language?.takeIf { it.isNotBlank() && it != "und" } ?: return false
            // Files have no code of their own for Latin American Spanish.
            val wanted = if (known == DebridStreamLanguage.LA) DebridStreamLanguage.ES else known
            return DirectDebridStreamFilter.normalizedLanguageCode(code) == wanted.code || languageCodeToName(code) == nameOf(wanted)
        }

        /** The track of the picked source to play: in the language it was picked for, or else the one that was [heard]. */
        fun trackFor(tracks: List<TrackInfo>, picked: List<String>, heard: String?): TrackInfo? {
            val same = tracks.filter { heard != null && it.language.equals(heard, ignoreCase = true) }
            if (picked.isEmpty()) return same.firstOrNull() ?: tracks.firstOrNull { it.isSelected } ?: tracks.firstOrNull()
            return same.firstOrNull { track -> picked.any { speaks(track, it) } }
                ?: picked.firstNotNullOfOrNull { language -> tracks.firstOrNull { speaks(it, language) } }
                ?: trackFor(tracks, emptyList(), heard)
        }

        /** What a source listed but turned out not to have. [has] is empty when its sound carries no language names. */
        class Missing(val languages: List<String>, val has: List<String>)

        /** Links say what they hold in words, and those can be wrong. Null when every one of [picked] can be there. */
        fun missing(tracks: List<TrackInfo>, picked: List<String>): Missing? {
            if (tracks.isEmpty()) return null
            val gone = picked.filter { language -> tracks.none { speaks(it, language) } }
            val (unnamed, named) = tracks.partition { track ->
                (track.language.isNullOrBlank() || track.language == "und") && picked.none { speaks(track, it) }
            }
            // A track without a name can be any one of them.
            if (gone.size <= unnamed.size) return null
            if (unnamed.isNotEmpty()) return Missing(picked, emptyList())
            return Missing(gone, named.map { track ->
                track.language?.takeIf { it.isNotBlank() && it != "und" }?.let(::languageCodeToName) ?: picked.first { speaks(track, it) }
            }.distinct())
        }

        private fun textOf(stream: Stream) =
            listOfNotNull(stream.name, stream.title, stream.description, stream.quality, stream.behaviorHints?.filename).joinToString("\n")

        private const val PLACEHOLDER = "https://video.invalid/v.mkv"
        private const val BLURAY = "BluRay"
        private val BLU = Regex("""blu-?ray|\bbd-?rip|\bbrrip|\bremux""", RegexOption.IGNORE_CASE)
        private val WEB = Regex("""\bweb\b|web-?dl|web-?rip""", RegexOption.IGNORE_CASE)
        private val HDTV = Regex("""\bhdtv\b""", RegexOption.IGNORE_CASE)
        private fun kindOf(text: String): String = when {
            BLU.containsMatchIn(text) -> BLURAY
            WEB.containsMatchIn(text) -> "WEB"
            HDTV.containsMatchIn(text) -> "HDTV"
            else -> ""
        }

        /** A longer or shorter cut never lines up, whatever it was made from. */
        private val CUTS = listOf(
            "extended" to Regex("""\bextended\b""", RegexOption.IGNORE_CASE),
            "director" to Regex("""director'?s[ ._-]?cut""", RegexOption.IGNORE_CASE),
            "unrated" to Regex("""\bunrated\b|\buncut\b""", RegexOption.IGNORE_CASE)
        )
        private fun cutOf(text: String): String = CUTS.firstOrNull { it.second.containsMatchIn(text) }?.first.orEmpty()

        // "DTS-HD" alone may be the squeezed kind.
        private val LOSSLESS = Regex("""\btrue-?hd|\bdts[ ._-]?(hd[ ._-]?)?ma\b|\bflac|\bl?pcm\b""", RegexOption.IGNORE_CASE)
        private val CHANNELS = Regex("""(?<!\d)([257])[ .]([01])(?:\.\d)?(?!\d)""")
        private fun soundOf(stream: Stream, text: String): String {
            if (ChannelSources.soundOf(stream) == "Atmos") return "Atmos"
            val found = CHANNELS.findAll(text).map { it.groupValues[1] + "." + it.groupValues[2] }
                .firstOrNull { it == "7.1" || it == "5.1" || it == "2.0" }
            return if (found == "2.0") "Stereo" else found.orEmpty()
        }

        private fun sizeOf(bytes: Long): String {
            val gb = bytes / 1_073_741_824.0
            return if (gb >= 1) String.format(Locale.US, "%.0f GB", gb) else String.format(Locale.US, "%.0f MB", bytes / 1_048_576.0)
        }
    }
}

/** How far lining the two sounds up by itself has got. */
enum class AudioAutoSync { IDLE, RUNNING, MATCHED, FAILED }
