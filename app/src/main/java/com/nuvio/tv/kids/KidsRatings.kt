package com.nuvio.tv.kids

import android.content.Context
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.MetaPreview
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combineTransform
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** A title's rating on the US scale, whatever country it was found for. */
object KidsScale {
    private val GB_MOVIE = mapOf("U" to "G", "PG" to "PG", "12" to "PG-13", "12A" to "PG-13", "15" to "R", "18" to "NC-17", "R18" to "NC-17")
    private val GB_SHOW = mapOf("U" to "TV-G", "PG" to "TV-PG", "12" to "TV-14", "12A" to "TV-14", "15" to "TV-MA", "18" to "TV-MA")
    private val DE_MOVIE = mapOf("0" to "G", "6" to "PG", "12" to "PG-13", "16" to "R", "18" to "NC-17")
    private val DE_SHOW = mapOf("0" to "TV-G", "6" to "TV-PG", "12" to "TV-14", "16" to "TV-MA", "18" to "TV-MA")

    fun known(rating: String?): String? = rating?.trim()?.uppercase()?.takeIf { it in KidsAges.MOVIES || it in KidsAges.SHOWS }

    /** [byCountry]: every rating found, by country code. The US first; then the strictest of the UK's and Germany's. */
    fun of(byCountry: Map<String, List<String>>, tv: Boolean): String? {
        KidsAges.highest(byCountry["US"].orEmpty().mapNotNull(::known))?.let { return it }
        fun from(country: String, table: Map<String, String>) = byCountry[country].orEmpty().mapNotNull { table[it.trim().uppercase()] }
        return KidsAges.highest(from("GB", if (tv) GB_SHOW else GB_MOVIE) + from("DE", if (tv) DE_SHOW else DE_MOVIE))
    }
}

/** Looks up what a title is rated, and keeps the answers. */
@Singleton
class KidsRatings @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tmdb: TmdbService,
    private val api: TmdbApi
) {
    /** [rating] null: it has none, or ([failed]) it couldn't be looked up. */
    data class Found(val rating: String?, val failed: Boolean, val ids: Set<String>)

    private val store by lazy { context.getSharedPreferences("kids_ratings", Context.MODE_PRIVATE) }
    private val slots = Semaphore(12)
    private val known = ConcurrentHashMap<String, Found>()

    suspend fun find(id: String, type: String, hint: String? = null, imdb: String? = null): Found {
        val base = baseOf(id)
        val key = "$type|$base"
        known[key]?.let { return it }
        val ids = LinkedHashSet(aliases(id, type))
        imdb?.takeIf { it.startsWith("tt") }?.let { ids += it.substringBefore(':') }
        val tv = type.lowercase() in SHOWS
        val movie = type.lowercase() == "movie"
        // Channels, events and the like are never rated.
        if (!tv && !movie) return Found(KidsScale.known(hint), false, ids)
        KidsScale.known(hint)?.let { return Found(it, false, ids) }
        saved(key)?.let { s -> return Found(s.first, false, ids + s.second).also { known[key] = it } }
        return try {
            slots.withPermit {
                val number = tmdb.ensureTmdbId(base.removePrefix("tmdb:tv:").removePrefix("tmdb:movie:"), if (tv) "tv" else "movie", imdb)?.toIntOrNull() ?: return@withPermit Found(null, !base.startsWith("kitsu"), ids)
                ids += tmdbKey(number, tv)
                val answer = if (tv) {
                    val r = api.getTvContentRatings(number, tmdb.apiKey())
                    if (!r.isSuccessful && r.code() != 404) return@withPermit Found(null, true, ids)
                    r.body()?.results.orEmpty().groupBy({ it.iso31661.orEmpty().uppercase() }, { it.rating.orEmpty() })
                } else {
                    val r = api.getMovieReleaseDates(number, tmdb.apiKey())
                    if (!r.isSuccessful && r.code() != 404) return@withPermit Found(null, true, ids)
                    r.body()?.results.orEmpty().associate { c -> c.iso31661.orEmpty().uppercase() to c.releaseDates.orEmpty().mapNotNull { it.certification } }
                }
                Found(KidsScale.of(answer, tv), false, ids).also {
                    known[key] = it
                    store.edit().putString(key, listOf(it.rating.orEmpty(), System.currentTimeMillis() / DAY, tmdbKey(number, tv)).joinToString("|")).apply()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Found(null, true, ids)
        }
    }

    private fun saved(key: String): Pair<String?, String>? {
        val p = store.getString(key, null)?.split('|') ?: return null
        val age = System.currentTimeMillis() / DAY - (p.getOrNull(1)?.toLongOrNull() ?: return null)
        // One without a rating may get one soon; a rating hardly ever changes.
        if (age !in 0..(if (p[0].isEmpty()) 7L else 180L)) return null
        return p[0].ifEmpty { null } to p.getOrNull(2).orEmpty()
    }

    suspend fun allows(id: String, type: String, hint: String? = null, imdb: String? = null): Boolean {
        val rules = KidsProfiles.now
        if (!rules.on || KidsProfiles.picked(aliases(id, type) + setOfNotNull(imdb))) return true
        val f = find(id, type, hint, imdb)
        return KidsProfiles.picked(f.ids) || (!f.failed && rules.allowsRating(f.rating))
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Entry { fun kidsRatings(): KidsRatings }

    companion object {
        private const val DAY = 86_400_000L
        private val SHOWS = setOf("series", "tv", "show", "tvshow", "anime")

        fun of(context: Context): KidsRatings = EntryPointAccessors.fromApplication(context.applicationContext, Entry::class.java).kidsRatings()

        private fun here(): KidsRatings? = KidsProfiles.app?.let(::of)

        /** What of [list] may be shown now. The list itself when no kids profile is in use. */
        suspend fun <T> keep(list: List<T>, allows: suspend KidsRatings.(T) -> Boolean): List<T> {
            if (!KidsProfiles.on || list.isEmpty()) return list
            val ratings = here() ?: return emptyList()
            val ok = coroutineScope { list.map { async { ratings.allows(it) } }.awaitAll() }
            return if (ok.all { it }) list else list.filterIndexed { i, _ -> ok[i] }
        }

        suspend fun titles(list: List<MetaPreview>): List<MetaPreview> = keep(list) { allows(it.id, it.rawType, it.ageRating, it.imdbId) }

        suspend fun row(row: CatalogRow): CatalogRow = titles(row.items).let { if (it === row.items) row else row.copy(items = it) }

        /** [source], filtered again when the rules change. */
        fun <T> filtered(source: Flow<List<T>>, allows: suspend KidsRatings.(T) -> Boolean): Flow<List<T>> =
            combineTransform(source, KidsProfiles.active, KidsProfiles.once) { list, _, _ -> emit(keep(list, allows)) }

        /** Every way a title is known that its id already tells. */
        fun aliases(id: String, type: String): Set<String> {
            val base = baseOf(id)
            val number = base.removePrefix("tmdb:").toIntOrNull()?.takeIf { base.startsWith("tmdb:") }
            return setOfNotNull(base, number?.let { tmdbKey(it, type.lowercase() in SHOWS) })
        }

        fun tmdbKey(id: Int, tv: Boolean): String = if (tv) "tmdb:tv:$id" else "tmdb:movie:$id"

        /** The title an id belongs to: "tt123:1:4" is an episode of "tt123". */
        fun baseOf(id: String): String {
            val s = id.trim()
            if (s.startsWith("tt")) return s.substringBefore(':')
            val p = s.split(':')
            return if (p.size > 2 && p[0].all { it.isLetter() } && p[1].all { it.isDigit() }) "${p[0]}:${p[1]}" else s
        }
    }
}
