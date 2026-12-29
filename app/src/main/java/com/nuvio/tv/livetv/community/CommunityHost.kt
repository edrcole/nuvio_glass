package com.nuvio.tv.livetv.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.data.SeriesChannels
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.livetv.record.LiveTvNotice
import com.nuvio.tv.livetv.sports.openLiveTvFullscreen
import com.nuvio.tv.livetv.ui.LiveTvFullscreen
import com.nuvio.tv.ui.navigation.Screen
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull

/** Something the community opens elsewhere in the app. */
sealed interface CommunityLink {
    /** One of the person's own channels, full screen. */
    data class Watch(val channelId: String) : CommunityLink
    /** A shared road map's page. */
    data class Road(val id: String) : CommunityLink
}

object CommunityLinks {
    internal val asked = MutableSharedFlow<CommunityLink>(extraBufferCapacity = 1)
    fun open(link: CommunityLink) { asked.tryEmit(link) }

    /** The road map the road map pages should open on. */
    private var road: String? = null
    internal fun keepRoad(id: String) { road = id }
    internal fun takeRoad(): String? = road.also { road = null }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CommunityEntryPoint {
    fun communityService(): CommunityService
    fun communityChannels(): LiveTvRepository
    fun communityPlayback(): LiveTvPlaybackController
}

/** Opens what the community asks for, and keeps its download counts right when a copy is removed. */
@Composable
fun CommunityHost(navController: NavController) {
    val context = LocalContext.current
    val entry = remember { EntryPointAccessors.fromApplication(context.applicationContext, CommunityEntryPoint::class.java) }
    LaunchedEffect(Unit) {
        entry.communityChannels().sharedCopiesRemoved.collect { id ->
            val service = entry.communityService()
            if (service.canShare && service.isSignedIn) try { service.count(id, false) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }
    LaunchedEffect(navController) {
        CommunityLinks.asked.collect { link ->
            // The windows it was opened from are closing, and may put back what played before.
            delay(250)
            when (link) {
                is CommunityLink.Road -> {
                    CommunityLinks.keepRoad(link.id)
                    navController.navigate(Screen.RoadBuilder.route) { launchSingleTop = true }
                }
                is CommunityLink.Watch -> {
                    // A channel that was only just added takes a moment to be in the guide.
                    val channel = withTimeoutOrNull(12_000L) {
                        entry.communityChannels().channels.mapNotNull { all -> all.firstOrNull { SeriesChannels.decodeCustomRef(it.url)?.channelId == link.channelId } }.firstOrNull()
                    }
                    if (channel == null) LiveTvNotice.show(context.withAppLocale().getString(R.string.community_watch_soon))
                    else {
                        entry.communityPlayback().play(channel)
                        if (navController.currentDestination?.route == Screen.LiveTv.route) LiveTvFullscreen.request() else openLiveTvFullscreen(navController)
                    }
                }
            }
        }
    }
}
