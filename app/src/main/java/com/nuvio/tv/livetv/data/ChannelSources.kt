package com.nuvio.tv.livetv.data

import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.domain.model.Stream
import org.json.JSONArray
import org.json.JSONObject

/** The kind of release picked for a title or an episode: looked for first, never a saved link. */
data class ChannelPin(
    val addon: String,
    val height: Int = 0,
    /** "WEB", "BluRay", "HDTV" or "" when the name doesn't say. */
    val kind: String = "",
    val group: String = "",
    val remux: Boolean = false,
    /** "DV", "HDR10+", "HDR" or "" when the name doesn't say. */
    val look: String = "",
    /** "Atmos", "TrueHD", "DTS-HD" and so on, or "" when the name doesn't say. */
    val sound: String = ""
) {
    /** What it is, in the order people look for it: "4K", "Remux", "HDR", "Atmos". */
    val traits: List<String>
        get() = listOf(
            ChannelSources.qualityName(height), if (remux) "Remux" else if (kind == "BluRay") "Blu-ray" else kind, look, sound
        ).filter { it.isNotBlank() }

    val label: String get() = (listOf(addon) + traits).filter { it.isNotBlank() }.joinToString(", ")
}

/** Where a custom channel's videos may come from. The default changes nothing. */
data class ChannelSources(
    val own: Boolean = false,
    /** Add-on names in the order to try them; [EVERYTHING_ELSE] stands for any not listed. */
    val order: List<String> = emptyList(),
    val off: Set<String> = emptySet(),
    /** Highest resolution allowed (0: any). */
    val maxHeight: Int = 0,
    /** Largest file allowed, in GB (0: any). */
    val maxGb: Int = 0,
    /** Goes on to the next show when nothing fits, instead of picking automatically. */
    val skipWhenNone: Boolean = false,
    /** Picked releases, by title key or [episodeKey]. */
    val pins: Map<String, ChannelPin> = emptyMap(),
    /** Chosen audio language code; blank means Original language (the default). */
    val audioLanguage: String = "",
    /** Per-title audio language overrides: [AUDIO_ORIGINAL] or a language code; absent = channel setting. */
    val titleAudioLanguages: Map<String, String> = emptyMap()
) {
    val isDefault: Boolean get() = this == NONE

    /** The audio language for a title, or null for Original language. */
    fun audioLanguageFor(titleKey: String?): String? {
        val override = titleKey?.let { titleAudioLanguages[it] }
        val chosen = when (override) {
            null -> audioLanguage
            AUDIO_ORIGINAL -> ""
            else -> override
        }
        return DirectDebridStreamFilter.normalizedLanguageCode(chosen)
    }

    fun audioLanguageFor(episode: SeriesEpisode): String? = audioLanguageFor(episode.titleKey)

    /** The raw per-title override: null = use channel setting. */
    fun titleAudioLanguage(titleKey: String): String? = titleAudioLanguages[titleKey]

    fun withAudioLanguage(language: String?): ChannelSources {
        val code = DirectDebridStreamFilter.normalizedLanguageCode(language).orEmpty()
        return if (code == audioLanguage) this else copy(audioLanguage = code)
    }

    fun withTitleAudioLanguage(titleKey: String, language: String?): ChannelSources {
        if (titleKey.isBlank()) return this
        val value = when {
            language == null -> return if (titleKey in titleAudioLanguages) copy(titleAudioLanguages = titleAudioLanguages - titleKey) else this
            language.equals(AUDIO_ORIGINAL, ignoreCase = true) -> AUDIO_ORIGINAL
            else -> DirectDebridStreamFilter.normalizedLanguageCode(language) ?: return this
        }
        if (titleAudioLanguages[titleKey] == value) return this
        return copy(titleAudioLanguages = titleAudioLanguages + (titleKey to value))
    }

    /** A copy with no audio language preference for this title (fallback after the real tracks lacked it). */
    fun withoutAudioLanguageFor(titleKey: String): ChannelSources =
        if (titleKey.isBlank()) this else copy(titleAudioLanguages = titleAudioLanguages + (titleKey to AUDIO_ORIGINAL))

    fun allows(stream: Stream): Boolean {
        if (!own) return true
        if (listedName(stream.addonName) in off) return false
        if (maxHeight > 0 && heightOf(stream) > maxHeight) return false
        val size = stream.behaviorHints?.videoSize ?: 0L
        return maxGb <= 0 || size <= maxGb * 1_000_000_000L
    }

    private fun listedName(addon: String) = if (addon in order || addon in off) addon else EVERYTHING_ELSE

    fun pinFor(episode: SeriesEpisode): ChannelPin? =
        pins[episodeKey(episode.titleKey, episode.season, episode.episode)] ?: pins[episode.titleKey]

    /** Lower is better. Everything ranks the same when nothing was chosen. */
    fun rank(episode: SeriesEpisode, stream: Stream): Int {
        pinFor(episode)?.let { pin ->
            if (stream.addonName == pin.addon) {
                val sameGroup = pin.group.isNotBlank() && stream.behaviorHints?.bingeGroup == pin.group
                val sameHeight = heightOf(stream) == pin.height
                val sameKind = sameHeight && kindOf(stream) == pin.kind
                val sameRemux = sameKind && isRemux(stream) == pin.remux
                val exact = sameRemux && lookOf(stream) == pin.look &&
                    // Picks saved before the sound was kept don't ask for one.
                    (pin.sound.isBlank() || soundOf(stream) == pin.sound)
                // An add-on may put a remux and a web release in one group, so what was picked counts first.
                return when {
                    exact && sameGroup -> 0
                    exact -> 1
                    sameGroup -> 2
                    sameRemux -> 3
                    sameKind -> 4
                    sameHeight -> 5
                    else -> 6
                }
            }
        }
        val language = audioLanguageFor(episode)
        val languagePenalty = if (language != null && !DirectDebridStreamFilter.streamMatchesLanguage(stream, language)) {
            AUDIO_LANGUAGE_PENALTY
        } else 0
        if (!own) return UNRANKED + languagePenalty
        val place = order.indexOf(listedName(stream.addonName))
        return UNRANKED + (if (place < 0) order.size else place) + languagePenalty
    }

    /** True when some streams are welcome before others for [episode]. */
    fun ranks(episode: SeriesEpisode): Boolean =
        own || pinFor(episode) != null || audioLanguageFor(episode) != null

    /** The same rules for a small Multiview pane: nothing sharper than 1080p. */
    fun forPane(): ChannelSources {
        val base = if (own) this else ChannelSources(pins = pins)
        return base.copy(
            own = true, skipWhenNone = true,
            maxHeight = if (base.maxHeight in 1..PANE_HEIGHT) base.maxHeight else PANE_HEIGHT
        )
    }

    fun forTitles(titles: Set<String>): ChannelSources = copy(
        pins = pins.filterKeys { it.substringBefore('|') in titles },
        titleAudioLanguages = titleAudioLanguages.filterKeys { it in titles }
    )

    fun toJson(): JSONObject = JSONObject()
        .put("own", own).put("order", JSONArray(order)).put("off", JSONArray(off.sorted()))
        .put("height", maxHeight).put("gb", maxGb).put("skip", skipWhenNone)
        .put("pins", JSONObject().also { o ->
            pins.toSortedMap().forEach { (key, pin) ->
                o.put(key, JSONObject().put("addon", pin.addon).put("height", pin.height).put("kind", pin.kind).put("group", pin.group)
                    .put("remux", pin.remux).put("look", pin.look).put("sound", pin.sound))
            }
        })
        .also { o ->
            val audio = DirectDebridStreamFilter.normalizedLanguageCode(audioLanguage)
            if (audio != null) o.put("audio", audio)
            val titles = titleAudioLanguages.mapNotNull { (key, value) ->
                if (key.isBlank()) return@mapNotNull null
                val cleaned = if (value.equals(AUDIO_ORIGINAL, ignoreCase = true)) AUDIO_ORIGINAL
                else DirectDebridStreamFilter.normalizedLanguageCode(value) ?: return@mapNotNull null
                key to cleaned
            }.toMap()
            if (titles.isNotEmpty()) o.put("audioByTitle", JSONObject(titles))
        }

    companion object {
        val NONE = ChannelSources()
        const val EVERYTHING_ELSE = "*"
        const val AUDIO_ORIGINAL = "original"
        private const val UNRANKED = 10
        private const val AUDIO_LANGUAGE_PENALTY = 10_000
        private const val PANE_HEIGHT = 1080

        fun episodeKey(titleKey: String, season: Int?, episode: Int?) = "$titleKey|${season ?: 0}x${episode ?: 0}"

        fun fromJson(o: JSONObject?): ChannelSources {
            if (o == null) return NONE
            fun strings(name: String): List<String> {
                val arr = o.optJSONArray(name) ?: return emptyList()
                return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
            }
            val pins = LinkedHashMap<String, ChannelPin>()
            o.optJSONObject("pins")?.let { saved ->
                saved.keys().forEach { key ->
                    val p = saved.optJSONObject(key) ?: return@forEach
                    pins[key] = ChannelPin(
                        p.optString("addon"), p.optInt("height"), p.optString("kind"), p.optString("group"),
                        p.optBoolean("remux"), p.optString("look"), p.optString("sound")
                    )
                }
            }
            val titleAudio = LinkedHashMap<String, String>()
            o.optJSONObject("audioByTitle")?.let { saved ->
                saved.keys().forEach { key ->
                    if (key.isBlank()) return@forEach
                    val raw = saved.optString(key)
                    val value = if (raw.equals(AUDIO_ORIGINAL, ignoreCase = true)) AUDIO_ORIGINAL
                    else DirectDebridStreamFilter.normalizedLanguageCode(raw) ?: return@forEach
                    titleAudio[key] = value
                }
            }
            return ChannelSources(
                own = o.optBoolean("own"), order = strings("order"), off = strings("off").toSet(),
                maxHeight = o.optInt("height"), maxGb = o.optInt("gb"), skipWhenNone = o.optBoolean("skip"), pins = pins,
                audioLanguage = DirectDebridStreamFilter.normalizedLanguageCode(o.optString("audio")).orEmpty(),
                titleAudioLanguages = titleAudio
            )
        }

        fun pinOf(stream: Stream) = ChannelPin(
            stream.addonName, heightOf(stream), kindOf(stream), stream.behaviorHints?.bingeGroup.orEmpty(),
            isRemux(stream), lookOf(stream), soundOf(stream)
        )

        fun qualityName(height: Int): String = when (height) {
            0 -> ""
            2160 -> "4K"
            else -> "${height}p"
        }

        private fun words(stream: Stream) =
            listOfNotNull(stream.name, stream.title, stream.description, stream.quality, stream.behaviorHints?.filename)
                .joinToString(" ").lowercase()

        private val UHD = Regex("""(?<!\d)2160p?\b|\b4k\b|\buhd\b""")
        private val FHD = Regex("""(?<!\d)1080[pi]?\b|\bfhd\b|full hd""")
        private val HD = Regex("""(?<!\d)720p?\b""")
        private val SD = Regex("""(?<!\d)(480|576|360)p?\b|\bsd\b""")

        /** A stream's resolution step (2160, 1080, 720 or 480), or 0 when nothing says. */
        fun heightOf(stream: Stream): Int {
            val declared = stream.qualityValue
            if (declared > 0) return when {
                declared >= 1800 -> 2160
                declared >= 900 -> 1080
                declared >= 700 -> 720
                else -> 480
            }
            val text = words(stream)
            return when {
                UHD.containsMatchIn(text) -> 2160
                FHD.containsMatchIn(text) -> 1080
                HD.containsMatchIn(text) -> 720
                SD.containsMatchIn(text) -> 480
                else -> 0
            }
        }

        private val REMUX = Regex("""\bremux\b""")
        private val DOLBY_VISION = Regex("""dolby[ ._-]?vision|\bdovi\b|\bdv\b""")
        private val HDR10_PLUS = Regex("""\bhdr10(\+|p\b|plus\b)""")
        private val HDR = Regex("""\bhdr(10)?\b|\bhlg\b""")

        fun isRemux(stream: Stream): Boolean = REMUX.containsMatchIn(words(stream))

        fun lookOf(stream: Stream): String {
            val text = words(stream)
            return when {
                DOLBY_VISION.containsMatchIn(text) -> "DV"
                HDR10_PLUS.containsMatchIn(text) -> "HDR10+"
                HDR.containsMatchIn(text) -> "HDR"
                else -> ""
            }
        }

        /** The best sound first: a release that names several carries the lesser one inside or beside it. */
        private val SOUNDS = listOf(
            "Atmos" to Regex("""\batmos\b"""),
            // Not the "x" of "DTS x265".
            "DTS:X" to Regex("""\bdts[ :._-]?x\b(?![ ._-]?26[45])"""),
            "TrueHD" to Regex("""\btrue-?hd"""),
            "DTS-HD" to Regex("""\bdts[ ._-]?(hd|ma\b)"""),
            "DTS" to Regex("""\bdts"""),
            "DD+" to Regex("""\bddp|\bdd\+|\be-?ac-?3\b|dolby digital plus"""),
            "DD" to Regex("""\bdd[ ._]?[257]\.[01]|\bac-?3\b|\bdd\b|dolby digital"""),
            "FLAC" to Regex("""\bflac"""),
            "AAC" to Regex("""\baac""")
        )

        /** Where a sound comes in a list, the best first; one that isn't named comes last. */
        fun soundPlace(sound: String): Int = SOUNDS.indexOfFirst { it.first == sound }.let { if (it < 0) SOUNDS.size else it }

        fun soundOf(stream: Stream): String {
            val text = words(stream)
            return SOUNDS.firstOrNull { (_, named) -> named.containsMatchIn(text) }?.first.orEmpty()
        }

        fun kindOf(stream: Stream): String {
            val text = words(stream)
            return when {
                Regex("""blu-?ray|\bbd-?rip|\bbrrip|\bremux""").containsMatchIn(text) -> "BluRay"
                Regex("""\bweb\b|web-?dl|web-?rip""").containsMatchIn(text) -> "WEB"
                Regex("""\bhdtv\b""").containsMatchIn(text) -> "HDTV"
                else -> ""
            }
        }
    }
}

/** What a 24/7 channel does when the real audio tracks lack its chosen language. */
internal enum class AudioLanguageFallbackAction { TRY_ANOTHER, FALLBACK_BEST, SKIP }

internal object SeriesAudioFallback {
    /** How many other sources are tried before falling back or skipping. */
    const val MAX_EXTRA_SOURCES = 2

    fun action(missingCount: Int, skipWhenNone: Boolean): AudioLanguageFallbackAction = when {
        missingCount <= MAX_EXTRA_SOURCES -> AudioLanguageFallbackAction.TRY_ANOTHER
        skipWhenNone -> AudioLanguageFallbackAction.SKIP
        else -> AudioLanguageFallbackAction.FALLBACK_BEST
    }
}
