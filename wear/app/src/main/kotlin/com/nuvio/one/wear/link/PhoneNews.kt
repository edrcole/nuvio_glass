package com.nuvio.one.wear.link

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.nuvio.one.link.Grant
import com.nuvio.one.link.SPORTS_PATH
import com.nuvio.one.link.State
import com.nuvio.one.link.WEAR_PATH
import com.nuvio.one.link.Wire
import com.nuvio.one.wear.phoneMusic
import com.nuvio.one.wear.sportsHub
import com.nuvio.one.wear.tvLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** The phone sends games here, and it can send a state while the watch app is closed, so the tile and the watch face stay right. */
class PhoneNews : WearableListenerService() {
    override fun onMessageReceived(e: MessageEvent) {
        // On this thread until it is dealt with: the watch may sleep again right after.
        if (e.path == SPORTS_PATH) { Wire.read(e.data.decodeToString())?.let { m -> runBlocking(Dispatchers.Main) { sportsHub.take(m) } }; return }
        if (e.path == MUSIC_PATH) { Wire.read(e.data.decodeToString())?.let { m -> runBlocking(Dispatchers.Main) { phoneMusic.take(m) } }; return }
        if (e.path != WEAR_PATH) return
        when (val m = Wire.read(e.data.decodeToString())) { is State, is Grant -> tvLink.news(m); else -> Unit }
    }
}
