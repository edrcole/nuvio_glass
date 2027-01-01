package com.nuvio.tv.launcher

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.curio.contract.CurioMoodId
import com.nuvio.tv.core.curio.contract.CurioPick
import com.nuvio.tv.core.curio.contract.CurioPicks
import com.nuvio.tv.core.curio.contract.CurioPicksSource
import com.nuvio.tv.core.curio.contract.CurioTitleKind
import com.nuvio.tv.core.curio.contract.CurioView
import com.nuvio.tv.core.curio.engine.Art
import com.nuvio.tv.core.curio.engine.Genres
import com.nuvio.tv.core.curio.engine.PartialTitle
import com.nuvio.tv.core.curio.engine.TitleKind
import com.nuvio.tv.core.curio.engine.TmdbGatewayImpl
import com.nuvio.tv.core.tmdb.TmdbMetadataService
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.kids.KidsProfiles
import com.nuvio.tv.kids.KidsRatings
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.data.BackgroundWork
import com.nuvio.tv.livetv.data.LiveTvPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject
import kotlin.random.Random

/** One title in the rotating banner. */
@Immutable
data class BannerTitle(
    val key: String,
    /** What the details page opens with. */
    val id: String,
    val type: String,
    val source: BannerSource,
    val name: String,
    val tmdbId: Int? = null,
    val year: Int? = null,
    val runtimeMinutes: Int? = null,
    val genres: List<String> = emptyList(),
    val overview: String? = null,
    val backdrop: String? = null,
    val logo: String? = null,
    /** Curio only: "Because you liked Dune". */
    val reason: String? = null,
    /** Checked against the rules of the kids profile in use. */
    val forKids: Boolean = false
)

/** Takes one from each list in turn, leaving out a title another list already gave. */
internal fun mixBanner(lists: List<List<BannerTitle>>, limit: Int): List<BannerTitle> {
    val seen = HashSet<String>()
    val out = ArrayList<BannerTitle>(limit)
    val longest = lists.maxOfOrNull { it.size } ?: 0
    for (index in 0 until longest) {
        for (list in lists) {
            val title = list.getOrNull(index) ?: continue
            if (out.size < limit && seen.add(title.name.lowercase() + "|" + title.year)) out += title
        }
    }
    return out
}

/** The titles the banner turns through. Lists come from TMDB and Curio's saved picks; nothing here is ranked. */
@HiltViewModel
class LauncherBannerViewModel @Inject constructor(
    private val gateway: TmdbGatewayImpl,
    private val api: TmdbApi,
    private val tmdb: TmdbService,
    private val metadata: TmdbMetadataService,
    private val tmdbSettings: TmdbSettingsDataStore,
    curio: CurioPicksSource,
    liveTv: LiveTvPreferences
) : ViewModel() {
    private val trending = MutableStateFlow<List<BannerTitle>>(emptyList())
    private val top = MutableStateFlow<List<BannerTitle>>(emptyList())
    /** What was looked up about a title as it came up, by its key. */
    private val details = MutableStateFlow<Map<String, BannerTitle>>(emptyMap())
    private val asked = HashSet<String>()

    private val picks = combine(curio.picks, liveTv.settings.map { SideMenuPages.CURIO in SideMenuPages.hidden(it.sideMenuHidden) }.distinctUntilChanged()) { saved, off ->
        if (off) emptyList() else curioTitles(saved)
    }.flowOn(Dispatchers.Default)

    private val mixed = combine(
        trending, top, picks, LauncherSettings.state.map { it.bannerSources to it.rotatingBanner }.distinctUntilChanged()
    ) { trend, best, own, (sources, on) ->
        if (!on) emptyList() else mixBanner(
            listOf(trend.takeIf { BannerSource.TRENDING in sources }, best.takeIf { BannerSource.TOP in sources }, own.takeIf { BannerSource.CURIO in sources })
                .map { it.orEmpty() },
            MOST
        )
    }

    /** What the banner turns through in a kids profile, in place of everything above. */
    private val family = MutableStateFlow<List<BannerTitle>>(emptyList())

    val titles: StateFlow<List<BannerTitle>> = combine(mixed, family, details, KidsProfiles.active) { list, kids, known, rules ->
        (if (rules.on) kids else list).map { known[it.key] ?: it }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            combine(KidsProfiles.active, LauncherSettings.state.map { it.newHome && it.rotatingBanner }) { rules, on -> rules.takeIf { it.on && on } }
                .distinctUntilChanged().collectLatest { rules ->
                    family.value = emptyList()
                    if (rules == null) return@collectLatest
                    var wait = FIRST_RETRY_MS
                    while (true) {
                        val found = familyMovies()
                        if (found.isNotEmpty()) family.value = found
                        delay(if (found.isNotEmpty()) REFRESH_MS else wait)
                        wait = (wait * 2).coerceAtMost(REFRESH_MS)
                    }
                }
        }
        viewModelScope.launch(Dispatchers.IO) {
            LauncherSettings.state.map { it.newHome && it.rotatingBanner }.distinctUntilChanged().first { it }
            var wait = 0L
            while (true) {
                delay(wait)
                BackgroundWork.awaitIdle()
                val ok = load()
                wait = if (ok) REFRESH_MS else (if (wait == 0L) FIRST_RETRY_MS else (wait * 2).coerceAtMost(REFRESH_MS))
            }
        }
    }

    private suspend fun load(): Boolean = coroutineScope {
        val hot = async { gateway.trending(TitleKind.Movie).mapNotNull { it.toBanner(BannerSource.TRENDING) } }
        val best = async { topMovies() }
        hot.await().takeIf { it.isNotEmpty() }?.let { trending.value = it.take(PER_LIST) }
        // The top list barely changes, so a different handful of it is shown each day.
        best.await().takeIf { it.isNotEmpty() }?.let {
            top.value = it.shuffled(Random(LocalDate.now().toEpochDay())).take(PER_LIST)
        }
        trending.value.isNotEmpty() && top.value.isNotEmpty()
    }

    private suspend fun topMovies(): List<BannerTitle> = try {
        api.getTitleList("movie", "top_rated", tmdb.apiKey()).body()?.results.orEmpty().mapNotNull {
            val name = it.title ?: it.originalTitle ?: return@mapNotNull null
            if (it.adult == true || it.backdropPath.isNullOrBlank()) return@mapNotNull null
            banner(it.id, name, it.releaseDate?.take(4)?.toIntOrNull(), it.genreIds.orEmpty(), it.overview, it.backdropPath, BannerSource.TOP)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    /** Family films people watch now, and the best liked ones, each looked up against what the parent allows. */
    private suspend fun familyMovies(): List<BannerTitle> = coroutineScope {
        val today = LocalDate.now()
        suspend fun ask(sort: String, votes: Int, source: BannerSource): List<BannerTitle> = try {
            val found = api.discoverMovies(
                tmdb.apiKey(), sortBy = sort, releaseDateLte = today.toString(), voteCountGte = votes, withGenres = FAMILY
            ).body()?.results.orEmpty().mapNotNull {
                val name = it.title ?: it.originalTitle ?: return@mapNotNull null
                if (it.adult == true || it.backdropPath.isNullOrBlank()) return@mapNotNull null
                banner(it.id, name, it.releaseDate?.take(4)?.toIntOrNull(), it.genreIds.orEmpty(), it.overview, it.backdropPath, source)
                    .copy(key = "kids:${it.id}", forKids = true)
            }
            KidsRatings.keep(found) { allows(it.id, it.type) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val popular = async { ask("popularity.desc", 100, BannerSource.TRENDING) }
        val best = async { ask("vote_average.desc", 1_500, BannerSource.TOP) }
        mixBanner(listOf(popular.await(), best.await().shuffled(Random(today.toEpochDay()))).map { it.take(KIDS_PER_LIST) }, MOST)
    }

    private fun PartialTitle.toBanner(source: BannerSource): BannerTitle? =
        if (adult || backdrop.isNullOrBlank()) null else banner(tmdbId, name, year, genres, overview, backdrop, source)

    private fun banner(id: Int, name: String, year: Int?, genres: List<Int>, overview: String?, backdrop: String, source: BannerSource) =
        BannerTitle(
            key = "tmdb:$id", id = "tmdb:$id", type = "movie", source = source, name = name, tmdbId = id, year = year,
            genres = genres.mapNotNull(Genres::name).take(2), overview = overview, backdrop = Art.backdrop(backdrop)
        )

    private fun curioTitles(saved: CurioPicks?): List<BannerTitle> =
        saved?.shelves?.firstOrNull { it.view == CurioView.General && it.mood == CurioMoodId.ForYou }?.picks.orEmpty()
            .filter { it.kind == CurioTitleKind.Movie && !it.backdrop.isNullOrBlank() }
            .take(CURIO_PICKS)
            .map { it.toBanner() }

    private fun CurioPick.toBanner() = BannerTitle(
        key = "curio:$key", id = metaId, type = metaType, source = BannerSource.CURIO, name = title, year = year,
        runtimeMinutes = runtimeMinutes, genres = genres.take(2), overview = overview, backdrop = backdrop, logo = logo, reason = reason
    )

    /** Finds the logo, the length and the words in the viewer's language, once, shortly before [title] is shown. */
    fun prepare(title: BannerTitle?) {
        // Curio's picks come with their own words, and often without a logo.
        if (title == null || (title.source == BannerSource.CURIO && title.logo != null)) return
        synchronized(asked) { if (!asked.add(title.key)) return }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val id = title.tmdbId ?: tmdb.ensureTmdbId(title.id, title.type)?.toIntOrNull()
                if (id == null) {
                    synchronized(asked) { asked.remove(title.key) }
                    return@launch
                }
                val language = runCatching { tmdbSettings.settings.first().language }.getOrNull() ?: "en"
                val more = metadata.fetchEnrichment(id.toString(), ContentType.MOVIE, language)
                val imdb = if (title.id.startsWith("tt")) title.id else tmdb.tmdbToImdb(id, "movie")
                if (more == null && imdb == null) {
                    synchronized(asked) { asked.remove(title.key) }
                    return@launch
                }
                details.update {
                    it + (title.key to title.copy(
                        id = imdb ?: title.id,
                        name = more?.localizedTitle ?: title.name,
                        runtimeMinutes = more?.runtimeMinutes ?: title.runtimeMinutes,
                        genres = more?.genres?.take(2)?.takeIf(List<String>::isNotEmpty) ?: title.genres,
                        overview = more?.description ?: title.overview,
                        logo = more?.logo ?: title.logo
                    ))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                synchronized(asked) { asked.remove(title.key) }
            }
        }
    }

    private companion object {
        const val PER_LIST = 5
        const val KIDS_PER_LIST = 6
        /** TMDB's number for Family. */
        const val FAMILY = "10751"
        const val CURIO_PICKS = 3
        const val MOST = 12
        const val REFRESH_MS = 6 * 3_600_000L
        const val FIRST_RETRY_MS = 30_000L
    }
}
