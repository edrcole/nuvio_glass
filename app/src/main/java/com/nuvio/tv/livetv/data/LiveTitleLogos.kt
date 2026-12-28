package com.nuvio.tv.livetv.data

import com.nuvio.tv.core.tmdb.TmdbMetadataService
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.domain.model.ContentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The official logo of a show or movie in the guide. Stricter than the poster lookup: the logo
 * takes the place of the name, so only a title with exactly that name counts. What was found (or
 * that there is none) is kept on the TV beside the posters.
 */
@Singleton
class LiveTitleLogos @Inject constructor(
    private val resolver: LiveTvPosterResolver,
    private val store: LiveTvPosterStore,
    private val tmdb: TmdbService,
    private val metadata: TmdbMetadataService
) {
    suspend fun find(
        title: String,
        hint: LiveTvPosterResolver.TypeHint?,
        clues: LiveTvPosterResolver.Clues
    ): String? {
        if (title.isBlank() || LiveTvRepository.isPlaceholderTitle(title) || LiveTvPosterResolver.isGenericName(title)) return null
        val language = Locale.getDefault().toLanguageTag()
        val key = keyOf(title, hint, clues, language)
        withContext(Dispatchers.IO) { store.get(key) }?.let { return it.ifEmpty { null } }

        // "Show: Episode" is tried by the show's name too, as a series only.
        val names = listOfNotNull(title, LiveTvPosterResolver.colonShowName(title, hint)).distinct()
        var answered = 0
        for ((i, name) in names.withIndex()) {
            val byShow = i > 0
            val hit = resolver.titleFor(
                name,
                if (byShow) hint?.copy(kind = LiveTvPosterResolver.Kind.SERIES, strong = true) else hint,
                if (byShow) clues.copy(year = null) else clues,
                urgent = true,
                onNone = { answered++ }
            ) ?: continue
            if (!sameName(name, hint, hit.meta.name)) { answered++; continue }
            val (logo, sure) = logoOf(hit, language)
            if (logo != null || sure) withContext(Dispatchers.IO) { store.put(key, logo) }
            return logo
        }
        // Remembered as "none" only when every name got a real answer.
        if (answered == names.size) withContext(Dispatchers.IO) { store.put(key, null) }
        return null
    }

    /** The logo of a title already known (picked with Fix match). */
    suspend fun of(hit: LiveTvPosterResolver.Hit): String? {
        val language = Locale.getDefault().toLanguageTag()
        val key = "logo1|id|" + hit.type + "|" + hit.meta.id + "|" + language
        withContext(Dispatchers.IO) { store.get(key) }?.let { return it.ifEmpty { null } }
        val (logo, sure) = logoOf(hit, language)
        if (logo != null || sure) withContext(Dispatchers.IO) { store.put(key, logo) }
        return logo
    }

    /** TMDB's logo, else the addon's own; and whether TMDB really answered. */
    private suspend fun logoOf(hit: LiveTvPosterResolver.Hit, language: String): Pair<String?, Boolean> {
        val movie = hit.meta.rawType.ifBlank { hit.type }.equals("movie", ignoreCase = true)
        val own = hit.meta.logo?.takeIf { it.isNotBlank() }
        return try {
            val id = tmdb.ensureTmdbId(hit.meta.id, if (movie) "movie" else "series", hit.meta.imdbId) ?: return own to false
            (metadata.fetchTitleLogo(id, if (movie) ContentType.MOVIE else ContentType.SERIES, language) ?: own) to true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            own to false
        }
    }

    internal companion object {
        private fun plain(s: String) = s.lowercase().replace("&", "and").filter { it.isLetterOrDigit() }
        private fun clean(s: String) = com.nuvio.tv.livetv.ui.LiveTvSearchBridge.cleanTitle(s).ifBlank { s.trim() }

        /** Whether [found] is the guide's [title] itself, or the show in "Show - Episode". */
        fun sameName(title: String, hint: LiveTvPosterResolver.TypeHint?, found: String): Boolean {
            val name = plain(found)
            if (name.isEmpty()) return false
            return name == plain(clean(title)) ||
                LiveTvPosterResolver.showNameCandidates(title, null).any { plain(it) == name }
        }

        /** Two films with one name differ by year or description; a show's episodes share its logo. */
        fun keyOf(title: String, hint: LiveTvPosterResolver.TypeHint?, clues: LiveTvPosterResolver.Clues, language: String): String {
            val series = hint?.kind == LiveTvPosterResolver.Kind.SERIES
            return "logo1|" + plain(clean(title)) + "|" + (hint?.let { it.kind.name + it.strong } ?: "any") + "|" +
                (if (series) "" else "${clues.year ?: ""}|${clues.description.orEmpty().trim().lowercase().hashCode()}") + "|" + language
        }
    }
}
