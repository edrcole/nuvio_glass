package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.curio.contract.CurioPick
import com.nuvio.tv.core.curio.contract.CurioPicks
import com.nuvio.tv.core.curio.contract.CurioTitleKind
import com.nuvio.tv.core.curio.contract.CurioView
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.screens.curio.toMetaPreview

/** How many titles the "watch next" screen offers. */
internal const val POST_PLAY_CHOICES = 3

/** A title for the "watch next" screen, with Curio's reason for it when it is one of Curio's picks. */
internal data class PostPlayChoice(val title: MetaPreview, val reason: String? = null)

/** Curio's saved picks of one kind, each once: the For you shelf first, then the other moods. */
internal fun CurioPicks.ofKind(type: ContentType): List<CurioPick> {
    val kind = if (type == ContentType.MOVIE) CurioTitleKind.Movie else CurioTitleKind.Series
    return shelves
        .filter { it.view == CurioView.General }
        .flatMap { it.picks }
        .filter { it.kind == kind }
        .distinctBy { it.key }
}

/**
 * Picks the titles to offer from [similar] (like the one just watched, best first) and [curio] (what Curio
 * chose for this profile, best first).
 *
 * A title on both lists goes first. After that the two take turns, starting with a similar one, so there is
 * always something close to what was just watched and something chosen for the viewer. Curio's titles that
 * share a genre with the one just watched go before its others.
 */
internal fun choosePostPlayTitles(
    similar: List<MetaPreview>,
    curio: List<CurioPick>,
    genres: List<String>,
    limit: Int = POST_PLAY_CHOICES
): List<PostPlayChoice> {
    val wanted = genres.map { it.trim().lowercase() }.toSet()
    val picks = curio.sortedByDescending { pick -> pick.genres.any { it.trim().lowercase() in wanted } }
    fun matching(title: MetaPreview) = picks.firstOrNull { it.toMetaPreview().sameTitleAs(title) }

    val both = similar.mapNotNull { title -> matching(title)?.let { PostPlayChoice(title, it.reason) } }
    val close = similar.map { PostPlayChoice(it) }.iterator()
    // The rating is TMDB's; the screen shows that field as IMDb's, and looks up its own.
    val chosen = picks.map { PostPlayChoice(it.toMetaPreview().copy(imdbRating = null), it.reason) }.iterator()
    val result = mutableListOf<PostPlayChoice>()
    fun add(choice: PostPlayChoice): Boolean {
        if (result.any { it.title.sameTitleAs(choice.title) }) return false
        result += choice
        return true
    }
    fun addNext(from: Iterator<PostPlayChoice>) {
        while (from.hasNext()) if (add(from.next())) return
    }
    both.forEach { if (result.size < limit) add(it) }
    while (result.size < limit && (close.hasNext() || chosen.hasNext())) {
        addNext(close)
        if (result.size < limit) addNext(chosen)
    }
    return result
}

/** The same title, though one list may know it by its IMDb id and the other by its TMDB id. */
internal fun MetaPreview.sameTitleAs(other: MetaPreview): Boolean {
    val ids = setOfNotNull(id.trim().lowercase(), imdbId?.trim()?.lowercase())
    if (other.id.trim().lowercase() in ids || other.imdbId?.trim()?.lowercase() in ids) return true
    val year = releaseInfo?.take(4)
    return !year.isNullOrBlank() && year == other.releaseInfo?.take(4) && name.trim().equals(other.name.trim(), ignoreCase = true)
}
