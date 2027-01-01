package com.nuvio.tv.core.player

import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.data.local.AudioLanguageOption
import com.nuvio.tv.data.local.BadStreamLinks
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.domain.model.DebridStreamLanguage
import com.nuvio.tv.domain.model.DebridStreamPreferences
import com.nuvio.tv.domain.model.DebridStreamQuality
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamDebridCacheState
import java.util.Locale

/**
 * The one place that decides what Play best plays, so the button, the Best match row and the details page
 * always name the same link, and the links to try after it come in the same order.
 */
internal object PlayBest {
    /** How many further links are tried when the pick doesn't play. */
    const val MAX_FURTHER_LINKS = 6
    /** Links handed on as "next best". More than are tried, since some may turn out unusable. */
    private const val QUEUE_SIZE = 10
    /**
     * An add-on higher in the user's order wins unless a lower one has a link better by more than this. Less than
     * one step in picture size (1080p over 720p is 13 points on a 4K box), more than the small differences add up to.
     */
    internal const val ADDON_ORDER_MARGIN = 12.0
    /** An episode's length when it isn't known. */
    private const val EPISODE_MINUTES = 45

    data class Choices(
        val rules: DebridStreamPreferences? = null,
        val lowQuality: LowQualityGroups = LowQualityGroups.PUSH_DOWN,
        val filters: StreamListFilters = StreamListFilters(),
        val instantOnly: Boolean = false,
        val addonOrder: List<String> = emptyList(),
        /** The add-on order always decides, however much better a lower add-on's link is. */
        val strictAddonOrder: Boolean = false,
        val runtimeMinutes: Int? = null,
        /** What the viewer listens to (Settings, Audio); only used when the rules name no language. */
        val audioLanguages: Set<DebridStreamLanguage> = emptySet()
    ) {
        companion object {
            fun of(settings: PlayerSettings, addonOrder: List<String>, runtimeMinutes: Int?) = Choices(
                rules = settings.streamQualityRules,
                lowQuality = settings.streamLowQualityGroups,
                filters = settings.streamListFilters,
                instantOnly = settings.streamInstantOnly,
                addonOrder = addonOrder,
                strictAddonOrder = settings.playBestStrictAddonOrder,
                runtimeMinutes = runtimeMinutes,
                audioLanguages = audioLanguages(settings.preferredAudioLanguage, settings.secondaryPreferredAudioLanguage)
            )
        }
    }

    /** The languages behind the audio settings. Empty when they name none this can tell from a link's text. */
    fun audioLanguages(first: String, second: String?, device: String = Locale.getDefault().language): Set<DebridStreamLanguage> {
        val own = if (first == AudioLanguageOption.DEVICE) device else first
        // The title's own language isn't known here, and the file's default says nothing.
        if (own == AudioLanguageOption.DEFAULT || own == AudioLanguageOption.ORIGINAL) return emptySet()
        val main = languageOf(own) ?: return emptySet()
        val all = setOfNotNull(main, languageOf(second))
        val spanish = setOf(DebridStreamLanguage.ES, DebridStreamLanguage.LA)
        return if (all.any { it in spanish }) all + spanish else all
    }

    private fun languageOf(code: String?): DebridStreamLanguage? =
        DirectDebridStreamFilter.normalizedLanguageCode(code)?.let { found -> DebridStreamLanguage.entries.firstOrNull { it.code == found } }

    /** The length to judge file sizes by: the title's own, else a usual one for an episode; null means a film's. */
    fun runtimeFor(minutes: Int?, isEpisode: Boolean): Int? = minutes?.takeIf { it > 0 } ?: if (isEpisode) EPISODE_MINUTES else null

    fun pick(streams: List<Stream>, choices: Choices, order: StreamListOrder? = null): Stream? =
        queue(streams, choices, order, limit = 1).firstOrNull()

    /** The links to play, best first. Links marked as not working and ones the user's filters leave out are not in it. */
    fun queue(streams: List<Stream>, choices: Choices, order: StreamListOrder? = null, limit: Int = QUEUE_SIZE): List<Stream> {
        val usable = streams.filter { stream ->
            !BadStreamLinks.isBad(stream) &&
                (!choices.instantOnly || DirectDebridStreamFilter.isInstantCandidate(stream)) &&
                choices.filters.matches(stream)
        }
        // A link that only opens a web page can't be played here; it is kept only when there is nothing else.
        val playable = usable.filterNot { it.isExternal() }.ifEmpty { usable }
        // One that didn't start lately is only for when nothing else is left, whatever its picture or add-on.
        val fresh = playable.filterNot(StreamTroubleStore::failedLately).ifEmpty { playable }
        if (fresh.isEmpty()) return emptyList()
        val rules = choices.rules ?: QualityRules.DEFAULT
        val ranking = order?.takeIf { it.covers(fresh) }
            ?: StreamListOrder.of(fresh, choices.rules, choices.lowQuality, choices.runtimeMinutes, choices.audioLanguages) { it.badgeMergeKey() }
        // The same goes for one that still has to be downloaded, by its add-on's text or our own check: it plays a
        // short clip, not the title. Looked at after the rules, so they never bring back a link the viewer ruled out.
        val allowed = ranking.apply(fresh)
        val ranked = allowed.filterNot { DirectDebridStreamFilter.factsFor(it, rules).notReady || DeviceMatchScore.isCached(it) == false }
            .ifEmpty { allowed }
        // One that needs more speed than there is comes after all that fit, as long as one of those is worth watching.
        val (heavy, fits) = ranked.partition {
            DeviceMatchScore.isTooHeavy(it, DirectDebridStreamFilter.factsFor(it, rules), choices.runtimeMinutes)
        }
        if (heavy.isEmpty() || fits.none { isDecent(it, rules) }) return inOrder(ranked, choices, ranking, limit)
        val light = inOrder(fits, choices, ranking, limit)
        return light + inOrder(heavy, choices, ranking, limit - light.size)
    }

    private fun isDecent(stream: Stream, rules: DebridStreamPreferences): Boolean =
        DirectDebridStreamFilter.factsFor(stream, rules).let { it.quality !in ROUGH_SOURCES && (it.resolution.value == 0 || it.resolution.value >= 720) }

    private fun inOrder(bestFirst: List<Stream>, choices: Choices, ranking: StreamListOrder, limit: Int): List<Stream> {
        val left = bestFirst.toMutableList()
        val addonRank = choices.addonOrder.withIndex().associate { it.value to it.index }
        fun rankOf(stream: Stream) = addonRank[stream.addonName] ?: Int.MAX_VALUE
        val picked = ArrayList<Stream>()
        while (picked.size < limit && left.isNotEmpty()) {
            val group = if (choices.filters.debridFirst) left.filter { it.isDebridSource() }.ifEmpty { left } else left
            val next = if (choices.strictAddonOrder) {
                group.minBy(::rankOf)
            } else {
                // The list is best first: the first link sets the bar the add-on order may choose within.
                val top = ranking.placeOf(group.first())
                if (top == null) group.first() else group.filter { stream ->
                    val place = ranking.placeOf(stream)
                    place != null && place.sink == top.sink && place.score >= top.score - ADDON_ORDER_MARGIN
                }.ifEmpty { group }.minBy(::rankOf)
            }
            picked += next
            left.remove(next)
        }
        return picked
    }

    /**
     * Whether waiting for the add-ons that haven't answered yet is pointless: the link plays right away, is as
     * sharp as this TV can show, and is known to fit the connection.
     */
    fun isGreat(stream: Stream, choices: Choices): Boolean {
        if (!DirectDebridStreamFilter.isInstantCandidate(stream) && !stream.isCachedTorrent()) return false
        if (StreamTroubleStore.penalty(stream) > 0.0) return false
        if (choices.strictAddonOrder && choices.addonOrder.firstOrNull() != stream.addonName) return false
        val rules = choices.rules ?: QualityRules.DEFAULT
        val facts = DirectDebridStreamFilter.factsFor(stream, rules)
        if (rules.preferredLanguages.isNotEmpty() && facts.languageRank != 0) return false
        if (rules.preferredLanguages.isEmpty() && DeviceMatchScore.isOtherLanguage(facts.languages, choices.audioLanguages)) return false
        if (facts.resolution.value < DeviceMatchScore.maxComfortableLines()) return false
        if (facts.quality in ROUGH_SOURCES) return false
        val needed = DeviceMatchScore.neededMbps(facts.size, choices.runtimeMinutes) ?: return false
        val measured = DeviceMatchScore.measuredMbps(stream) ?: return true
        return needed <= measured * 0.7
    }

    /**
     * The best link that needs clearly less speed than the one that keeps buffering, or null when the size of
     * that one is unknown or nothing lighter is there.
     */
    fun lighter(streams: List<Stream>, choices: Choices, currentSizeBytes: Long?): Stream? {
        val limit = (currentSizeBytes?.takeIf { it > 0L } ?: return null) * LIGHTER_SHARE
        val light = streams.filter { stream ->
            val size = DirectDebridStreamFilter.factsFor(stream, choices.rules ?: QualityRules.DEFAULT).size
            size != null && size > 0L && size <= limit && canFollow(stream)
        }
        return pick(light, choices)
    }

    /** Whether this is the very file that turned out dead, listed again: likely just as dead, so it is tried last. */
    fun isSameFile(stream: Stream, filename: String?): Boolean {
        val dead = filename?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return stream.behaviorHints?.filename?.trim().equals(dead, ignoreCase = true)
    }

    /** Links the player can move on to by itself: no web pages, and no kinds that are opened another way. */
    fun canFollow(stream: Stream): Boolean =
        !stream.isExternal() && !stream.isUsenet() && stream.serverTarget == null &&
            (!stream.isTorrent() || stream.isCachedTorrent())

    private fun Stream.isCachedTorrent(): Boolean =
        isTorrent() && debridCacheStatus?.state == StreamDebridCacheState.CACHED

    private const val LIGHTER_SHARE = 0.6
    private val ROUGH_SOURCES = setOf(
        DebridStreamQuality.CAM, DebridStreamQuality.TS, DebridStreamQuality.TC, DebridStreamQuality.SCR
    )
}
