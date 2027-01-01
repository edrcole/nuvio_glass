package com.nuvio.tv.ui.screens.detail

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.PlayBest
import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.data.mediaserver.ServerStreams
import com.nuvio.tv.core.usenet.BuiltInUsenetOrder
import com.nuvio.tv.core.usenet.UsenetSourceSettings
import com.nuvio.tv.core.util.parseRuntimeMinutes
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.StreamLinkCacheDataStore
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBadge
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.ui.components.StreamBadgeChips
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.StreamRepository
import com.nuvio.tv.livetv.ondemand.OnDemandStreams
import com.nuvio.tv.ui.screens.stream.bestMatchDetail
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The film or episode the details page's Play button starts. */
internal data class BestSourceTarget(
    val type: String,
    val videoId: String,
    val season: Int?,
    val episode: Int?,
    val title: String,
    val year: String?,
    val runtimeMinutes: Int?
)

/** What the line under Play says. */
sealed interface DetailBestSource {
    data object Searching : DetailBestSource
    /** [settled] once every add-on has answered; until then a better one may still turn up. */
    data class Found(
        val detail: String?,
        val addon: String,
        val settled: Boolean,
        /** The same badges the source list shows. With any, they take the place of [detail]. */
        val badges: List<StreamBadge> = emptyList(),
        val sizeBytes: Long? = null,
        val instant: Boolean = false
    ) : DetailBestSource
    /** Play goes on with the link used last time ("Reuse last link" is on). */
    data class LastLink(val name: String) : DetailBestSource
    data object Nothing : DetailBestSource
}

/**
 * Looks for sources while the details page is open and names the one Play will start. The search is the same shared
 * one the source list uses, so pressing Play carries on with it instead of searching again.
 */
@HiltViewModel
internal class DetailBestSourceViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val streamRepository: StreamRepository,
    private val addonRepository: AddonRepository,
    private val playerSettingsDataStore: PlayerSettingsDataStore,
    private val streamLinkCacheDataStore: StreamLinkCacheDataStore,
    private val usenetSourceSettings: UsenetSourceSettings,
    private val serverStreams: ServerStreams,
    private val streamBadges: com.nuvio.tv.core.streams.StreamBadgePresentation
) : ViewModel() {
    private val _line = MutableStateFlow<DetailBestSource?>(null)
    /** Null while the option is off or this title has no line. */
    val line: StateFlow<DetailBestSource?> = _line.asStateFlow()

    private var target: BestSourceTarget? = null
    private var job: Job? = null
    private var found: List<Stream> = emptyList()
    private var searched = false

    fun show(next: BestSourceTarget?) {
        if (next == target) return
        target = next
        job?.cancel()
        found = emptyList()
        searched = false
        _line.value = null
        if (next == null) return
        job = viewModelScope.launch {
            playerSettingsDataStore.playerSettings.map { it.playBestStartsDirectly }.distinctUntilChanged()
                .collectLatest { on -> if (on) look(next) else _line.value = null }
        }
    }

    /** Back on the page: a link may have failed or been used since. Nothing is searched again. */
    fun refresh() {
        val current = target ?: return
        if (!searched) return
        viewModelScope.launch {
            val settings = playerSettingsDataStore.playerSettings.first()
            if (settings.playBestStartsDirectly) name(current, settings, settled = true)
        }
    }

    private suspend fun look(target: BestSourceTarget) {
        _line.value = DetailBestSource.Searching
        // Passing through a page, or the episode to play still being worked out, starts no search.
        delay(SETTLE_MS)
        val settings = playerSettingsDataStore.playerSettings.first()
        val order = addonOrder()
        val preferred = serverStreams.preferredSourceNames(target.type, target.videoId)
        OnDemandStreams.withOnDemand(
            context = context,
            source = streamRepository.getStreamsFromAllAddons(
                type = target.type,
                videoId = target.videoId,
                season = target.season,
                episode = target.episode
            ),
            type = target.type,
            videoId = target.videoId,
            season = target.season,
            episode = target.episode,
            title = target.title,
            year = target.year
        ).conflate().collect { result ->
            if (result !is NetworkResult.Success) return@collect
            found = StreamAutoPlaySelector.orderAddonStreams(result.data, order, preferred).flatMap { it.streams }
            name(target, settings, settled = false, order = order)
            // Add-ons answer in bursts; ranking a long list for each of them is wasted work.
            delay(RANK_EVERY_MS)
        }
        searched = true
        name(target, settings, settled = true, order = order)
    }

    private suspend fun name(
        target: BestSourceTarget,
        settings: PlayerSettings,
        settled: Boolean,
        order: List<String>? = null
    ) {
        if (settings.streamReuseLastLinkEnabled) {
            val last = streamLinkCacheDataStore.getValid(
                contentKey = "${target.type.lowercase()}|${target.videoId}",
                maxAgeMs = settings.streamReuseLastLinkCacheHours * 60L * 60L * 1000L
            )
            if (last != null) {
                if (this.target == target) _line.value = DetailBestSource.LastLink(last.addonName ?: last.streamName)
                return
            }
        }
        val choices = PlayBest.Choices.of(
            settings,
            order ?: addonOrder(),
            PlayBest.runtimeFor(target.runtimeMinutes, isEpisode = target.season != null)
        )
        val streams = found
        val next = withContext(Dispatchers.Default) {
            PlayBest.pick(streams, choices)?.let {
                DetailBestSource.Found(
                    bestMatchDetail(it, withAudio = true), it.addonName, settled,
                    streamBadges.badgesOf(it), it.behaviorHints?.videoSize, DirectDebridStreamFilter.isInstantCandidate(it)
                )
            }
        }
        if (this.target != target) return
        _line.value = next ?: if (settled) DetailBestSource.Nothing else DetailBestSource.Searching
    }

    private suspend fun addonOrder(): List<String> {
        val addons = addonRepository.getInstalledAddons().first().enabledAddons()
        val above = withContext(Dispatchers.IO) { runCatching { usenetSourceSettings.read().addonsAbove }.getOrNull() }
        return BuiltInUsenetOrder.sourceOrder(addons, above)
    }

    private companion object {
        const val SETTLE_MS = 700L
        const val RANK_EVERY_MS = 500L
    }
}

/** The best source for what Play starts on this page, or null when the option is off or the title has none to look for. */
@Composable
internal fun rememberDetailBestSource(meta: Meta, heroVideo: Video?, playable: Boolean, year: String?): DetailBestSource? {
    val viewModel: DetailBestSourceViewModel = hiltViewModel()
    val line by viewModel.line.collectAsStateWithLifecycle()
    // Titles that carry their own links, and channels, aren't searched for.
    val searchable = playable && meta.apiType.lowercase() in SEARCHED_TYPES &&
        (heroVideo ?: meta.videos.firstOrNull { it.id == meta.id })?.streams.isNullOrEmpty()
    val target = if (!searchable) null else BestSourceTarget(
        type = meta.apiType,
        videoId = heroVideo?.id ?: meta.id,
        season = heroVideo?.season,
        episode = heroVideo?.episode,
        title = meta.name,
        year = year.takeIf { heroVideo == null },
        runtimeMinutes = if (heroVideo != null) heroVideo.runtime else parseRuntimeMinutes(meta.runtime)
    )
    LaunchedEffect(target) { viewModel.show(target) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return line
}

/** One line of fixed height, so the page doesn't move while sources come in. */
@Composable
internal fun DetailBestSourceLine(source: DetailBestSource, modifier: Modifier = Modifier) {
    val found = source as? DetailBestSource.Found
    val badges = found?.badges.orEmpty()
    val text = when (source) {
        DetailBestSource.Searching -> stringResource(R.string.detail_best_searching)
        DetailBestSource.Nothing -> stringResource(R.string.detail_best_none)
        is DetailBestSource.LastLink -> stringResource(R.string.detail_best_last_link, source.name)
        is DetailBestSource.Found -> {
            val what = listOfNotNull(if (badges.isEmpty()) source.detail else "Instant".takeIf { source.instant }, source.addon.takeIf { it.isNotBlank() }).joinToString(" \u00b7 ")
            stringResource(if (source.settled) R.string.detail_best_found else R.string.detail_best_so_far, what)
        }
    }
    Row(
        modifier = modifier.fillMaxWidth(0.6f).height(20.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (found?.settled == true) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = NuvioTheme.extendedColors.textSecondary,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = NuvioTheme.extendedColors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (badges.isNotEmpty()) StreamBadgeChips(badges, found?.sizeBytes, showFileSizeBadge = true, modifier = Modifier.weight(1f))
    }
}

private val SEARCHED_TYPES = setOf("movie", "series", "anime")
