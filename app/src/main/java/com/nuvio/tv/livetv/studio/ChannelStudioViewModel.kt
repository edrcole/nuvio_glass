package com.nuvio.tv.livetv.studio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.curio.CurioCatalogFeed
import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.QualityRules
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.DebridStreamEncode
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.model.isSeriesLikeType
import com.nuvio.tv.domain.model.supportsExtra
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.StreamRepository
import com.nuvio.tv.livetv.data.ChannelPin
import com.nuvio.tv.livetv.data.ChannelSources
import com.nuvio.tv.livetv.data.CustomChannelDef
import com.nuvio.tv.livetv.data.CustomChannelEntry
import com.nuvio.tv.livetv.data.CustomChannels
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.data.SeriesChannels
import com.nuvio.tv.livetv.data.toCustomEntry
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.player.LivePlaybackState
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.livetv.ui.metaMovieEntry
import com.nuvio.tv.livetv.ui.metaSeasonOptions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/** A kind of release found for a title, and the size of the one it was found on (0: unknown). */
data class StudioRelease(val pin: ChannelPin, val bytes: Long, /** The video codec, like "HEVC". */ val detail: String = "") {
    companion object {
        fun of(stream: Stream): StudioRelease {
            val facts = DirectDebridStreamFilter.factsFor(stream, QualityRules.DEFAULT)
            val codec = facts.encode.takeIf { it != DebridStreamEncode.UNKNOWN }?.label
            return StudioRelease(
                ChannelSources.pinOf(stream), stream.behaviorHints?.videoSize ?: facts.size ?: 0L,
                codec.orEmpty()
            )
        }

        /** One of each kind an add-on has, the sharpest and fullest first. */
        fun kindsOf(streams: List<Stream>, perAddon: Int): List<StudioRelease> = streams.map(::of)
            .sortedWith(
                compareByDescending<StudioRelease> { it.pin.height }.thenByDescending { it.pin.remux }
                    .thenBy { KINDS.indexOf(it.pin.kind).let { at -> if (at < 0) KINDS.size else at } }
                    .thenBy { LOOKS.indexOf(it.pin.look).let { at -> if (at < 0) LOOKS.size else at } }
                    .thenBy { ChannelSources.soundPlace(it.pin.sound) }
                    .thenByDescending { it.bytes }
            )
            .distinctBy { it.pin.label }
            .let { all ->
                val seen = HashMap<String, Int>()
                all.filter { seen.merge(it.pin.addon, 1, Int::plus)!! <= perAddon }
            }

        private val KINDS = listOf("BluRay", "WEB", "HDTV")
        private val LOOKS = listOf("DV", "HDR10+", "HDR")
    }
}

/** Loads what the advanced 24/7 channel page shows, and saves what it makes. */
@HiltViewModel
class ChannelStudioViewModel @Inject constructor(
    private val repository: LiveTvRepository,
    preferences: LiveTvPreferences,
    private val addonRepository: AddonRepository,
    private val catalogRepository: CatalogRepository,
    private val metaRepository: MetaRepository,
    private val streamRepository: StreamRepository,
    private val catalogFeed: CurioCatalogFeed,
    internal val player: LiveTvPlaybackController
) : ViewModel() {
    /** What the small player beside the page is doing. */
    internal val playback: StateFlow<LivePlaybackState> get() = player.state

    val hasTv: StateFlow<Boolean> = preferences.playlists.map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** The Live TV channel that was on when a title took over the player: it comes back afterwards. */
    private var channelBefore: LiveChannel? = null
    private var playedTitle = false

    /** Plays [title] in the small player. With no release picked, [attempt] is how many of the best ones failed. */
    internal fun play(title: WatchTitle, attempt: Int) {
        if (player.state.value.catchupTitle == null) player.playingChannel?.let { on ->
            // The channel as listed: the one playing can carry a link that was only good for now.
            channelBefore = repository.channels.value.firstOrNull { it.key == on.key } ?: on
        }
        playedTitle = true
        val pins = title.pin?.let { mapOf(title.entry.titleKey to it) }.orEmpty()
        player.playTitle(title.entry.toSeriesEpisode(), ChannelSources(pins = pins), attempt)
    }

    /** The page is closing. A channel picked here plays on in the guide; a title makes way for what was on before. */
    internal fun leaveVideo(onLive: Boolean, alone: Boolean) {
        if (alone) {
            if (onLive || playedTitle) player.stop()
        } else if (!onLive && playedTitle) {
            player.stop()
            channelBefore?.let { player.play(it) }
        }
        playedTitle = false
        channelBefore = null
    }

    val settings: StateFlow<LiveTvSettings> =
        preferences.settings.stateIn(viewModelScope, SharingStarted.Eagerly, LiveTvSettings())

    /** Names of the add-ons that give videos, as their streams carry them. */
    val sourceAddons: StateFlow<List<String>> = addonRepository.getInstalledAddons()
        .map { addons -> addons.enabledAddons().filter { a -> a.resources.any { it.name == "stream" } }.map { it.displayName }.distinct() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** What the catalogs already loaded, shown before anything is typed. */
    val catalogTitles: StateFlow<List<MetaPreview>> = catalogFeed.rows
        .map { rows -> rows.flatMap { it.items }.filter { it.usable() }.distinctBy { it.studioKey() } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val titles = ConcurrentHashMap<String, StudioTitle>()
    private val metaSlots = Semaphore(3)

    /** Full details of a title: every episode it has. Null when no add-on answers. */
    suspend fun title(type: String, id: String): StudioTitle? {
        titles["$type:$id"]?.let { return it }
        val meta = metaSlots.withPermit { fetchMeta(type, id) } ?: return null
        val movie = metaMovieEntry(meta)
        val entries = (if (movie != null) listOf(movie) else metaSeasonOptions(meta).flatMap { it.episodes }).map { it.toCustomEntry() }
        val key = entries.firstOrNull()?.titleKey ?: return null
        return StudioTitle(key, meta.name, meta.poster, entries).also {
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

    /** Titles matching [query] from every searchable catalog, growing as the add-ons answer. */
    fun search(query: String): Flow<List<MetaPreview>> = channelFlow {
        val targets = addonRepository.getInstalledAddons().first().enabledAddons().flatMap { addon: Addon ->
            addon.catalogs.filter { catalog ->
                (catalog.apiType.equals("movie", true) || isSeriesLikeType(catalog.apiType)) &&
                    catalog.supportsExtra("search") &&
                    catalog.extra.none { it.isRequired && !it.name.equals("search", ignoreCase = true) }
            }.map { addon to it }
        }
        val found = ConcurrentHashMap<Int, List<MetaPreview>>()
        val asking = Semaphore(6)
        targets.forEachIndexed { index, (addon, catalog) ->
            launch {
                asking.withPermit {
                    try {
                        withTimeoutOrNull(20_000L) {
                            catalogRepository.getCatalog(
                                addonBaseUrl = addon.baseUrl, addonId = addon.id, addonName = addon.displayName,
                                catalogId = catalog.id, catalogName = catalog.name, type = catalog.apiType,
                                extraArgs = mapOf("search" to query),
                                posterScreen = com.nuvio.tv.core.poster.CustomPosterScreen.SEARCH
                            ).collect { result ->
                                if (result is NetworkResult.Success) {
                                    found[index] = result.data.items.filter { it.usable() }
                                    send(ranked(query, found.toSortedMap().values.flatten()))
                                }
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // One add-on failing leaves the others' results.
                    }
                }
            }
        }
    }

    /** The kinds of release the add-ons have for [entry], best first, growing as they answer. */
    fun releases(entry: CustomChannelEntry): Flow<List<StudioRelease>> = channelFlow {
        withTimeoutOrNull(40_000L) {
            streamRepository.getStreamsFromAllAddons(entry.parentType, entry.videoId, entry.season, entry.episode).collect { result ->
                if (result !is NetworkResult.Success) return@collect
                val usable = result.data.flatMap { it.streams }
                    .filter { !it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank() }
                send(StudioRelease.kindsOf(usable, MAX_RELEASES))
            }
        }
    }.flowOn(Dispatchers.Default)

    /** The schedule [def] would have if it was saved now. */
    suspend fun day(def: CustomChannelDef, day: Int): StudioDay = withContext(Dispatchers.Default) {
        val date = nextDate(day, System.currentTimeMillis())
        val start = date.startMs()
        val end = date.plusDays(1).startMs()
        if (def.entries.isEmpty()) return@withContext StudioDay(start, end, emptyList())
        val saved = withContext(Dispatchers.IO) { repository.customChannelIfSaved(def) }
        StudioDay(start, end, CustomChannels.scheduleFor(saved.copy(entries = def.entries)).showsBetween(start, end))
    }

    suspend fun save(def: CustomChannelDef, isNew: Boolean): Boolean = try {
        if (isNew) {
            repository.createCustomChannel(def.name, def.poster, def.shuffle, def.entries, def.plan, def.sources, def.id) != null
        } else {
            repository.updateCustomChannel(def)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    private fun ranked(query: String, items: List<MetaPreview>): List<MetaPreview> {
        val wanted = query.trim().lowercase()
        return items.distinctBy { it.studioKey() }.sortedBy { item ->
            val name = item.name.lowercase()
            when {
                name == wanted -> 0
                name.startsWith(wanted) -> 1
                name.contains(wanted) -> 2
                else -> 3
            }
        }.take(MAX_RESULTS)
    }

    private companion object {
        const val MAX_RESULTS = 120
        const val MAX_RELEASES = 60
    }
}

internal val MetaPreview.isShow: Boolean get() = isSeriesLikeType(apiType)

private fun MetaPreview.usable() = name.isNotBlank() && (isShow || apiType.equals("movie", ignoreCase = true))

/** The key this title has on a channel. */
internal fun MetaPreview.studioKey(): String =
    (if (isShow) "series:" else "movie:") + SeriesChannels.canonicalId(id, imdbId)
