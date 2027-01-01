package com.nuvio.tv.myfiles

import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbRecommendationResult
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** A title offered when the viewer says what a video is. */
internal data class TitleOffer(val title: FileTitle, val minutes: Int? = null)

/** Looks titles up by name, for the videos in My Files. */
internal class TitleFinder(private val tmdb: TmdbService, private val api: TmdbApi) {
    sealed interface Answer {
        data class Found(val title: FileTitle) : Answer
        data object Nothing : Answer
        /** Couldn't be looked up now, so it is tried again another time. */
        data object Offline : Answer
    }

    private val answers = ConcurrentHashMap<String, Answer>()

    /** What [guess] is, without its season and episode when it has none. */
    suspend fun find(guess: FileGuess): Answer {
        val key = listOf(guess.title.lowercase(), guess.year, guess.isEpisode, guess.imdb, guess.tmdb).joinToString("|")
        val known = answers[key] ?: look(guess).also { if (it != Answer.Offline) answers[key] = it }
        return if (known is Answer.Found) Answer.Found(known.title.at(guess)) else known
    }

    /** Names are looked up again from the start of the next scan. */
    fun forget() = answers.clear()

    private suspend fun look(guess: FileGuess): Answer {
        guess.imdb?.let { id ->
            val number = quietly { tmdb.imdbToTmdb(id, if (guess.isEpisode) "tv" else "movie") }
            if (number != null) details(number, guess.isEpisode, id)?.let { return Answer.Found(it) }
        }
        guess.tmdb?.let { id -> details(id, guess.isEpisode, null)?.let { return Answer.Found(it) } }
        if (FileNames.plain(guess.title).length < 2 && guess.year == null) return Answer.Nothing
        val results = search(guess.title, guess.isEpisode) ?: return Answer.Offline
        val best = choose(results, guess) ?: return Answer.Nothing
        return Answer.Found(withId(best, guess.isEpisode))
    }

    /** Titles called [words], best known first; null when they can't be looked up now. */
    suspend fun offers(words: String, preferTv: Boolean): List<TitleOffer>? = coroutineScope {
        val movies = async { search(words, false) }
        val shows = async { search(words, true) }
        val m = movies.await()
        val s = shows.await()
        if (m == null && s == null) return@coroutineScope null
        val all = m.orEmpty().take(8).map { it to false } + s.orEmpty().take(8).map { it to true }
        all.filter { (r, tv) -> nameOf(r, tv) != null }
            .sortedWith(compareByDescending<Pair<TmdbRecommendationResult, Boolean>> { (r, tv) -> same(r, tv, words) }
                .thenByDescending { it.second == preferTv }.thenByDescending { it.first.voteCount ?: 0 })
            .take(8)
            .map { (r, tv) -> async { TitleOffer(title(r, tv, null), if (tv) null else quietly { api.getMovieDetails(r.id, tmdb.apiKey()).body()?.runtime }) } }
            .awaitAll()
    }

    /** The same title with the id add-ons know it by. */
    suspend fun complete(t: FileTitle): FileTitle =
        if (t.imdb != null || t.tmdb == null) t
        else t.copy(imdb = quietly { tmdb.tmdbToImdb(t.tmdb, t.type) }?.takeIf { it.startsWith("tt") })

    /** A show's seasons with their number of episodes. */
    suspend fun seasons(t: FileTitle): List<Pair<Int, Int>> = quietly {
        t.tmdb?.let { api.getTvDetails(it, tmdb.apiKey()).body()?.seasons }
    }.orEmpty().mapNotNull { s -> s.seasonNumber?.let { n -> s.episodeCount?.takeIf { it > 0 }?.let { n to it } } }.sortedBy { if (it.first == 0) Int.MAX_VALUE else it.first }

    private suspend fun search(words: String, tv: Boolean): List<TmdbRecommendationResult>? = quietly {
        val r = if (tv) api.searchTv(tmdb.apiKey(), words) else api.searchMovies(tmdb.apiKey(), words)
        if (r.isSuccessful) r.body()?.results.orEmpty() else null
    }

    private suspend fun withId(r: TmdbRecommendationResult, tv: Boolean) = complete(title(r, tv, null))

    private suspend fun details(id: Int, tv: Boolean, imdb: String?): FileTitle? = quietly {
        val d = (if (tv) api.getTvDetails(id, tmdb.apiKey()) else api.getMovieDetails(id, tmdb.apiKey())).body() ?: return@quietly null
        val name = (if (tv) d.name else d.title) ?: return@quietly null
        complete(FileTitle(name, year(if (tv) d.firstAirDate else d.releaseDate), tv, imdb, id, d.posterPath?.let(::picture)))
    }

    private suspend fun <T> quietly(block: suspend () -> T?): T? =
        try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    companion object {
        fun FileTitle.at(g: FileGuess) = if (tv) copy(season = g.season, episode = g.episode, lastEpisode = g.lastEpisode) else this

        /** The result that is surely the one, or null: a wrong poster is worse than none. */
        fun choose(results: List<TmdbRecommendationResult>, guess: FileGuess): TmdbRecommendationResult? {
            val tv = guess.isEpisode
            val named = results.filter { same(it, tv, guess.title) }
            if (guess.year != null) {
                fun gap(r: TmdbRecommendationResult) = year(dateOf(r, tv))?.let { kotlin.math.abs(it - guess.year) } ?: 99
                named.filter { gap(it) <= 1 }.minByOrNull(::gap)?.let { return it }
                // Named in another language: the best answer for these words, from that very year.
                results.firstOrNull()?.takeIf { gap(it) == 0 }?.let { return it }
                // A show's folder often has the year of one season.
                return if (tv) named.maxByOrNull { it.voteCount ?: 0 } else null
            }
            named.maxByOrNull { it.voteCount ?: 0 }?.let { return it }
            // "La Casa" for one single answer is good enough for a show with numbered episodes.
            return if (tv) results.singleOrNull() else null
        }

        fun same(r: TmdbRecommendationResult, tv: Boolean, words: String): Boolean {
            val wanted = FileNames.plain(words)
            return wanted.isNotEmpty() && listOf(if (tv) r.name else r.title, if (tv) r.originalName else r.originalTitle)
                .any { it != null && FileNames.plain(it) == wanted }
        }

        private fun nameOf(r: TmdbRecommendationResult, tv: Boolean) = (if (tv) r.name else r.title)?.takeIf { it.isNotBlank() }
        private fun dateOf(r: TmdbRecommendationResult, tv: Boolean) = if (tv) r.firstAirDate else r.releaseDate
        private fun year(date: String?) = date?.take(4)?.toIntOrNull()
        private fun picture(path: String) = "https://image.tmdb.org/t/p/w342$path"
        private fun title(r: TmdbRecommendationResult, tv: Boolean, imdb: String?) =
            FileTitle(nameOf(r, tv).orEmpty(), year(dateOf(r, tv)), tv, imdb, r.id, r.posterPath?.let(::picture))
    }
}
