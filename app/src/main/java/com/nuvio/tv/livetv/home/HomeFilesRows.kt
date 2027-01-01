package com.nuvio.tv.livetv.home

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.myfiles.HomeVideos
import com.nuvio.tv.myfiles.MyFile
import com.nuvio.tv.myfiles.MyFiles
import com.nuvio.tv.myfiles.MyFilesState
import com.nuvio.tv.ui.screens.library.dayLabel
import com.nuvio.tv.ui.screens.library.ownTitles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** The viewer's own videos as rows on Home: movies and shows, and home videos. */
internal object HomeFilesRows {
    const val ADDON = "nuvio-my-files"
    const val HOME_ADDON = "nuvio-my-files-home"
    /** The rest are under See all. Each home video here may need its picture made. */
    const val HOME_VIDEOS = 40

    fun fileOf(id: String, files: List<MyFile> = MyFiles.state.value.files): MyFile? = files.firstOrNull { it.home && HomeVideos.idOf(it) == id }

    /** The row's home videos: the newest first, leaving out those whose drive is away. */
    fun homeVideos(s: MyFilesState): List<MyFile> =
        s.files.filter { it.home && it.place !in s.away }.sortedByDescending(HomeVideos::dayOf).take(HOME_VIDEOS)

    /** The movies and shows, the last added first. Their ids are the titles' own, so they open like any other. */
    fun titles(s: MyFilesState, wide: Boolean = false): List<MetaPreview> =
        ownTitles(s.files.filter { it.place !in s.away }).filter { it.title.imdb != null || it.title.tmdb != null }
            .sortedByDescending { t -> t.files.maxOf { it.modified } }
            .map { t ->
                card(t.title.contentId, if (t.title.tv) ContentType.SERIES else ContentType.MOVIE, t.title.name, t.title.poster, wide, t.title.year?.toString())
            }

    fun card(id: String, type: ContentType, name: String, picture: String?, wide: Boolean, about: String?) = MetaPreview(
        id = id, type = type, name = name, poster = picture, posterShape = if (wide) PosterShape.LANDSCAPE else PosterShape.POSTER,
        background = null, logo = null, description = null, releaseInfo = about, imdbRating = null, genres = emptyList()
    )

    fun row(r: HomeLiveRow, name: String, items: List<MetaPreview>) = CatalogRow(
        addonId = if (r.source == HomeLiveRow.FILES_HOME) HOME_ADDON else ADDON, addonName = name, addonBaseUrl = "",
        catalogId = "files:${r.id}", catalogName = name, type = ContentType.MOVIE, items = items, isLoading = false, hasMore = false
    )
}

/** What the My Files page opens on, when Home sends the viewer there. */
internal object MyFilesLaunch {
    /** Home videos rather than everything, and the video whose choices open. */
    class To(val home: Boolean, val file: MyFile?)

    @Volatile private var to: To? = null
    fun set(home: Boolean, file: MyFile? = null) { to = To(home, file) }
    fun take(): To? = to.also { to = null }
}

/** Keeps the My Files rows' cards up to date while Home is open. No such row: nothing is read. */
@Composable
internal fun HomeFilesRowsLoader(rows: List<HomeLiveRow>, names: Map<String, String>, publish: (Map<String, CatalogRow>) -> Unit) {
    val context = LocalContext.current.applicationContext
    val wanted = rows.filter { it.kind == HomeLiveRow.KIND_FILES }
    LaunchedEffect(wanted, names) {
        if (wanted.isEmpty()) return@LaunchedEffect publish(emptyMap())
        MyFiles.loaded(context)
        MyFiles.checkConnected()
        MyFiles.state.map { MyFilesState(places = it.places, files = it.files, away = it.away) }.distinctUntilChanged().collectLatest { s ->
            fun build() = wanted.mapNotNull { r ->
                val items = if (r.source == HomeLiveRow.FILES_HOME) homeCards(context, s) else HomeFilesRows.titles(s, r.shape == HomeLiveRow.SHAPE_LANDSCAPE)
                if (items.isEmpty()) null else r.id to HomeFilesRows.row(r, names[r.id] ?: r.title, items)
            }.toMap()
            publish(withContext(Dispatchers.Default) { build() })
            if (wanted.none { it.source == HomeLiveRow.FILES_HOME }) return@collectLatest
            // Pictures not made yet, one at a time. While folders are being looked through this starts again.
            delay(1_500)
            var made = 0
            withContext(Dispatchers.IO) { HomeFilesRows.homeVideos(s).filter { HomeVideos.known(context, it) == null } }.forEach { f ->
                if (HomeVideos.look(context, f)?.picture != null && ++made % 4 == 0) publish(withContext(Dispatchers.Default) { build() })
            }
            if (made % 4 != 0) publish(withContext(Dispatchers.Default) { build() })
        }
    }
}

private fun homeCards(context: Context, s: MyFilesState): List<MetaPreview> = HomeFilesRows.homeVideos(s).map { f ->
    HomeFilesRows.card(
        HomeVideos.idOf(f), ContentType.MOVIE, f.name.substringBeforeLast('.'), HomeVideos.known(context, f)?.picture?.absolutePath,
        wide = true, about = dayLabel(HomeVideos.dayOf(f))
    )
}
