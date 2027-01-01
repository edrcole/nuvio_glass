package com.nuvio.one.wear

import android.app.Application
import android.content.ComponentName
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.nuvio.one.wear.link.PhoneMusic
import com.nuvio.one.wear.link.PhoneTransport
import com.nuvio.one.wear.link.SportsHub
import com.nuvio.one.wear.link.Store
import com.nuvio.one.wear.link.TvLink
import com.nuvio.one.wear.link.WifiTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.io.File

lateinit var store: Store; private set
lateinit var wifi: WifiTransport; private set
lateinit var tvLink: TvLink; private set
lateinit var sportsHub: SportsHub; private set
lateinit var phoneMusic: PhoneMusic; private set

class WearApp : Application() {
    override fun onCreate() {
        super.onCreate()
        store = Store(this); wifi = WifiTransport(this, store)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main); val phone = PhoneTransport(this, store)
        tvLink = TvLink(scope, store, phone, wifi, changed = ::refreshOutside, sports = { sportsHub }, keep = File(filesDir, "crests"))
        phoneMusic = PhoneMusic(scope, phone::music, told = { WristMusic.told(this, it) })
        scope.launch { GameAlerts.here.drop(1).collect { WristMusic.refresh(this@WearApp) } }
        sportsHub = SportsHub(scope, store, phone::sports, { tvLink }, changed = ::gamesChanged, buzz = { GameAlerts.news(this, it) })
    }
    /** The tile and the watch face show what is on. */
    private fun refreshOutside() {
        runCatching { TileService.getUpdater(this).requestUpdate(TvTile::class.java) }
        runCatching { ComplicationDataSourceUpdateRequester.create(this, ComponentName(this, TvComplication::class.java)).requestUpdateAll() }
    }
    private fun gamesChanged() {
        GameAlerts.plan(this)
        runCatching { TileService.getUpdater(this).requestUpdate(GameTile::class.java) }
        runCatching { ComplicationDataSourceUpdateRequester.create(this, ComponentName(this, GameComplication::class.java)).requestUpdateAll() }
    }
}
