package com.nuvio.one.wear

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.nuvio.one.wear.link.PairStep
import com.nuvio.one.wear.ui.Root
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    /** Where the tile, the watch face or a notification asked to go: remote, now, picks, voice, sports, game, news, watch, listen or music. */
    private var goTo by mutableStateOf<String?>(null)
    private var game by mutableStateOf<String?>(null)
    private fun read(i: Intent) { goTo = if (i.data?.host == "music") "music" else i.getStringExtra(GO); game = i.getStringExtra(GAME); meet(i.getStringExtra(TV), i.getStringExtra(TV_CODE)) }

    /** The TV that just put this app here says where it is, with a code it knows. Never replaces a TV that is already connected. */
    private fun meet(at: String?, code: String?) {
        if (at == null || code == null || store.tv != null) return
        lifecycleScope.launch {
            withTimeoutOrNull(25_000) {
                val tv = wifi.look(at) ?: return@withTimeoutOrNull
                val codes = Channel<String>(Channel.CONFLATED).apply { trySend(code) }
                try {
                    wifi.pair(tv, codes) { step ->
                        // Not the right code after all: closed, so nothing waits for another one.
                        if (step is PairStep.TypeCode && step.left != null) codes.close()
                        if (step is PairStep.Done) { store.tv = step.tv; store.letGo = false; tvLink.restart() }
                    }
                } catch (e: ClosedReceiveChannelException) { }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) read(intent)
        setContent { Root(goTo, game) { goTo = null } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); read(intent) }
    override fun onStart() { super.onStart(); GameAlerts.here.value = true; tvLink.hold(); phoneMusic.hold() }
    override fun onStop() { GameAlerts.here.value = false; tvLink.release(); phoneMusic.release(); super.onStop() }

    companion object { const val GO = "go"; const val GAME = "game"; private const val TV = "tv"; private const val TV_CODE = "tv_code" }
}
