package com.nuvio.tv.music

import android.content.Context
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads everything Music keeps on this device, off the main thread.
 *
 * [MusicPlayer.init] needs all of it and used to read it before Music could draw anything, so opening the
 * section froze the app for seconds on a slow box. After [prepare] those reads are done and init is quick.
 */
@UnstableApi
internal object MusicStartup {
    @Volatile
    private var ready = false

    suspend fun prepare(context: Context) {
        if (ready) return
        val app = context.applicationContext
        withContext(Dispatchers.IO) { read(app) }
    }

    /** Whoever comes second waits for the first, then finds it done. */
    @Synchronized
    private fun read(app: Context) {
        if (ready) return
        MusicSettings.init(app)
        MusicAccountData.init(app)
        MusicAccountRepository.init(app)
        MusicLibrary.init(app)
        MusicSaved.init(app)
        MusicPins.init(app)
        MusicListeningStore.init(app)
        MusicTasteSignals.init(app)
        MusicGenres.init(app)
        MusicStreamResolver.init(app)
        MusicDownloads.openStores(app)
        MusicWebDav.init(app)
        MusicScrobbler.init(app)
        MusicAddonRegistry.init(app)
        MusicSourcePick.init(app)
        MusicNavidrome.init(app)
        MusicEmby.init(app)
        MusicPlayer.readSavedQueue(app)
        ready = true
    }
}
