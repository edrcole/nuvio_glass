package com.nuvio.tv.livetv.studio

import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.livetv.data.toCustomEntry
import com.nuvio.tv.livetv.ui.metaMovieEntry
import com.nuvio.tv.livetv.ui.metaSeasonOptions
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** Looks titles up through the add-ons, a few at a time, and remembers them while its page is open. */
class StudioTitleLoader @Inject constructor(private val metaRepository: MetaRepository) {
    private val titles = ConcurrentHashMap<String, StudioTitle>()
    private val metaSlots = Semaphore(3)

    /** Full details of a title: every episode it has. Null when no add-on answers. */
    suspend fun title(type: String, id: String): StudioTitle? {
        titles["$type:$id"]?.let { return it }
        val meta = metaSlots.withPermit { fetchMeta(type, id) } ?: return null
        val movie = metaMovieEntry(meta)
        val entries = (if (movie != null) listOf(movie) else metaSeasonOptions(meta).flatMap { it.episodes }).map { it.toCustomEntry() }
        val key = entries.firstOrNull()?.titleKey ?: return null
        return StudioTitle(key, meta.name, meta.poster, entries, meta.background, meta.logo).also {
            titles[key] = it
            titles["$type:$id"] = it
        }
    }

    private suspend fun fetchMeta(type: String, id: String): Meta? {
        suspend fun ask(timeoutMs: Long, source: () -> Flow<NetworkResult<Meta>>): Meta? = try {
            withTimeoutOrNull(timeoutMs) {
                (source().first { it is NetworkResult.Success } as NetworkResult.Success).data
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        return ask(15_000L) { metaRepository.getMetaFromPrimaryAddon(type, id) }
            ?: ask(25_000L) { metaRepository.getMetaFromAllAddons(type, id) }
    }
}
