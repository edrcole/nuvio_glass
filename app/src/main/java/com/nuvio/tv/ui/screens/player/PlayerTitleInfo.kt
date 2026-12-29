package com.nuvio.tv.ui.screens.player

import androidx.compose.runtime.Immutable
import com.nuvio.tv.core.tmdb.TmdbEnrichment
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaCastMember
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PersonDetail
import com.nuvio.tv.ui.util.formatHeroRuntime
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The short facts under the title: year, length, age rating, score and genres. */
@Immutable
data class TitleInfoFacts(
    val year: String? = null,
    val runtime: String? = null,
    val ageRating: String? = null,
    val rating: Float? = null,
    val genres: List<String> = emptyList()
) {
    /** Keeps what is known here and takes only the missing parts from [other]. */
    fun orElse(other: TitleInfoFacts) = TitleInfoFacts(
        year = year ?: other.year,
        runtime = runtime ?: other.runtime,
        ageRating = ageRating ?: other.ageRating,
        rating = rating ?: other.rating,
        genres = genres.ifEmpty { other.genres }
    )

    fun line(): String = buildList {
        year?.let(::add)
        formatHeroRuntime(runtime)?.let(::add)
        ageRating?.let(::add)
        rating?.let { add("\u2605 " + String.format(Locale.getDefault(), "%.1f", it)) }
        if (genres.isNotEmpty()) add(genres.take(3).joinToString(", "))
    }.joinToString("  \u2022  ")
}

/** The person opened from the cast row. */
@Immutable
data class TitleInfoPerson(
    val member: MetaCastMember,
    val loading: Boolean = false,
    val detail: PersonDetail? = null
)

internal fun Meta.titleInfoFacts() = TitleInfoFacts(
    year = releaseInfo?.trim()?.takeIf { it.isNotBlank() },
    runtime = runtime?.trim()?.takeIf { it.isNotBlank() },
    ageRating = ageRating?.trim()?.takeIf { it.isNotBlank() },
    rating = imdbRating?.takeIf { it > 0f },
    genres = genres.filter { it.isNotBlank() }
)

internal fun TmdbEnrichment.titleInfoFacts() = TitleInfoFacts(
    year = releaseInfo?.trim()?.takeIf { it.isNotBlank() },
    runtime = runtimeMinutes?.takeIf { it > 0 }?.toString(),
    ageRating = ageRating?.trim()?.takeIf { it.isNotBlank() },
    rating = rating?.toFloat()?.takeIf { it > 0f },
    genres = genres.filter { it.isNotBlank() }
)

private fun nameKey(member: MetaCastMember) = member.name.trim().lowercase(Locale.ROOT)

/**
 * Everyone to show for a title, once each: directors and writers first, then the cast.
 *
 * Add-ons often send plain names. When none of theirs has a photo the TMDB cast is used instead;
 * otherwise the add-on's list stays and TMDB only fills in what it is missing.
 */
internal fun titleInfoPeople(
    cast: List<MetaCastMember>,
    crew: List<MetaCastMember>,
    tmdbCast: List<MetaCastMember>
): List<MetaCastMember> {
    val shownCast = if (tmdbCast.isNotEmpty() && cast.none { !it.photo.isNullOrBlank() }) {
        tmdbCast
    } else {
        val known = tmdbCast.groupBy(::nameKey)
        cast.map { member ->
            val match = known[nameKey(member)]?.firstOrNull() ?: return@map member
            member.copy(
                character = member.character?.takeIf { it.isNotBlank() } ?: match.character,
                photo = member.photo?.takeIf { it.isNotBlank() } ?: match.photo,
                tmdbId = member.tmdbId ?: match.tmdbId
            )
        }
    }
    return mergeRepeatedPeople(crew + shownCast)
}

/** One entry per person, in the order first seen, with every role they are credited for. */
internal fun mergeRepeatedPeople(people: List<MetaCastMember>): List<MetaCastMember> {
    val merged = mutableListOf<MetaCastMember>()
    for (person in people) {
        if (person.name.isBlank()) continue
        val at = merged.indexOfFirst { seen ->
            if (seen.tmdbId != null && person.tmdbId != null) {
                seen.tmdbId == person.tmdbId
            } else {
                // Two different people can share a name, so names only decide when an id is missing.
                nameKey(seen) == nameKey(person)
            }
        }
        if (at < 0) {
            merged += person
            continue
        }
        val seen = merged[at]
        val roles = listOfNotNull(seen.character, person.character)
            .filter { it.isNotBlank() }
            .distinctBy { it.trim().lowercase(Locale.ROOT) }
        merged[at] = seen.copy(
            character = roles.joinToString(", ").ifBlank { null },
            photo = seen.photo?.takeIf { it.isNotBlank() } ?: person.photo,
            tmdbId = seen.tmdbId ?: person.tmdbId
        )
    }
    return merged
}

/** What else a person has been in, newest first; titles without a year go last. */
internal fun titleInfoCredits(detail: PersonDetail, limit: Int = 30): List<MetaPreview> =
    (detail.movieCredits + detail.tvCredits)
        .distinctBy { it.type to it.id }
        .sortedByDescending { it.releaseInfo?.take(4)?.toIntOrNull() ?: 0 }
        .take(limit)

/** Whether there is anything to show. OneTube videos and live streams have their own pages. */
internal val PlayerUiState.titleInfoAvailable: Boolean
    get() = !isLive && error == null && !showLoadingOverlay && postPlayMode == null && !playbackEnded &&
        !deadLinkCardVisible &&
        !contentType.equals("youtube", ignoreCase = true) &&
        (castMembers.isNotEmpty() || titleInfoCrew.isNotEmpty() || titleInfoTmdbCast.isNotEmpty() ||
            !description.isNullOrBlank())

internal fun PlayerRuntimeController.showTitleInfo() {
    if (!_uiState.value.titleInfoAvailable) return
    hideControlsJob?.cancel()
    pauseOverlayJob?.cancel()
    pauseOverlayJob = null
    _uiState.update {
        it.copy(
            showTitleInfo = true,
            titleInfoFromPause = it.showPauseOverlay,
            titleInfoPerson = null,
            showPauseOverlay = false,
            showSeekOverlay = false
        )
    }
}

/** Closes the panel and goes back to where it was opened from: the pause screen or the controls. */
internal fun PlayerRuntimeController.dismissTitleInfo() {
    if (!_uiState.value.showTitleInfo) return
    titleInfoPersonJob?.cancel()
    _uiState.update {
        it.copy(
            showTitleInfo = false,
            titleInfoFromPause = false,
            titleInfoPerson = null,
            showPauseOverlay = it.titleInfoFromPause && !it.isPlaying && it.error == null
        )
    }
    val state = _uiState.value
    if (state.showControls) {
        scheduleHideControls()
        if (!state.isPlaying && userPausedManually) schedulePauseOverlay()
    }
}

internal fun PlayerRuntimeController.openTitleInfoPerson(member: MetaCastMember) {
    // A press can still land on a card while the panel fades out.
    if (!_uiState.value.showTitleInfo) return
    titleInfoPersonJob?.cancel()
    val personId = member.tmdbId
    _uiState.update { it.copy(titleInfoPerson = TitleInfoPerson(member, loading = personId != null)) }
    if (personId == null) return
    titleInfoPersonJob = scope.launch {
        val detail = tmdbMetadataService.fetchPersonDetail(
            personId = personId,
            language = tmdbSettingsDataStore.settings.first().language
        )
        _uiState.update { state ->
            if (state.titleInfoPerson?.member != member) state
            else state.copy(titleInfoPerson = TitleInfoPerson(member, loading = false, detail = detail))
        }
    }
}

internal fun PlayerRuntimeController.closeTitleInfoPerson() {
    titleInfoPersonJob?.cancel()
    _uiState.update { it.copy(titleInfoPerson = null) }
}
