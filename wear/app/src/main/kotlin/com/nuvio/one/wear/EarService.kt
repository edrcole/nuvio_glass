package com.nuvio.one.wear

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ts.AdtsExtractor
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import com.nuvio.one.link.LISTEN_PATH
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.IOException
import java.io.InputStream

/** How listening goes. [how]: starting, on, paused, none (no channel), failed. */
data class Ear(val game: String, val how: String)

/** The commentary of a game, on earbuds paired with the watch. The phone plays the channel and sends only its sound. */
@OptIn(UnstableApi::class)
class EarService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    private val scope: CoroutineScope = MainScope()
    private val channels by lazy { Wearable.getChannelClient(this) }
    private var line: ChannelClient.Channel? = null
    private var game = ""
    private var alive: Job? = null
    private var tries = 0

    private val ear = object : ChannelClient.ChannelCallback() {
        override fun onChannelOpened(c: ChannelClient.Channel) { if (c.path == LISTEN_PATH) scope.launch { opened(c) } }
        override fun onInputClosed(c: ChannelClient.Channel, reason: Int, code: Int) { if (c == line) scope.launch { broke() } }
        override fun onChannelClosed(c: ChannelClient.Channel, reason: Int, code: Int) { if (c == line) scope.launch { broke() } }
    }

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this).setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(1_500, 12_000, 800, 1_500).build())
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_LOCAL).build()
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(play: Boolean, reason: Int) { if (game.isEmpty()) return; if (play) { if (line == null && alive == null) begin() } else rest("paused") }
            override fun onIsPlayingChanged(on: Boolean) { if (on) { tries = 0; now.value = Ear(game, "on") } }
            override fun onPlayerError(e: PlaybackException) = broke()
            override fun onPlaybackStateChanged(s: Int) { if (s == Player.STATE_ENDED) broke() }
        })
        session = MediaSession.Builder(this, player).setSessionActivity(PendingIntent.getActivity(this, 7, Intent(this, MainActivity::class.java).putExtra(MainActivity.GO, "listen").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        channels.registerChannelCallback(ear)
        scope.launch { sportsHub.ear.collect { l -> if (l != null && l.id == game && (l.how == "none" || l.how == "failed")) rest(l.how) } }
    }
    override fun onGetSession(info: MediaSession.ControllerInfo) = session

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val g = i?.getStringExtra(GAME)
        if (g != null) { if (g != game) { rest("starting"); game = g }; tries = 0; if (player.playWhenReady) { if (alive == null) begin() } else player.playWhenReady = true }
        else if (i?.action == END) { rest("paused"); game = ""; now.value = null; stopSelf() }
        return super.onStartCommand(i, flags, id)
    }

    private fun begin() {
        val id = game; now.value = Ear(id, "starting"); sportsHub.earGone()
        alive?.cancel()
        alive = scope.launch {
            var quiet = 0
            // Said again and again: it keeps the phone awake for this, and the phone stops by itself once it isn't.
            while (true) {
                if (!sportsHub.listen(id, true)) { if (++quiet > 2) { rest("failed"); break } } else quiet = 0
                if (line == null && ++waited > 5) { rest("failed"); break }
                delay(5_000)
            }
        }
        waited = 0
    }
    private var waited = 0

    private suspend fun opened(c: ChannelClient.Channel) {
        if (alive == null) { runCatching { channels.close(c) }; return }
        line = c; waited = 0
        val s = runCatching { channels.getInputStream(c).await() }.getOrNull() ?: return broke()
        val g = sportsHub.game(game)
        val item = MediaItem.Builder().setUri(Uri.parse("listen:$game")).setMediaMetadata(MediaMetadata.Builder().setTitle(g?.title?.ifBlank { null } ?: g?.let(GameAlerts::line)).setArtist(g?.channel).build()).build()
        player.setMediaSource(ProgressiveMediaSource.Factory({ StreamSource(s) }, ExtractorsFactory { arrayOf(AdtsExtractor()) }).createMediaSource(item))
        player.prepare()
    }
    /** It stopped by itself: asked for again a few times. */
    private fun broke() {
        if (alive == null) return
        close(); if (++tries > 3) rest("failed") else { alive?.cancel(); alive = null; begin() }
    }
    private fun close() { line?.let { c -> runCatching { channels.close(c) } }; line = null; player.stop(); player.clearMediaItems() }
    private fun rest(how: String) {
        val was = alive != null
        alive?.cancel(); alive = null; close()
        if (how != "starting") player.playWhenReady = false
        if (was) game.let { g -> tell.launch { sportsHub.listen(g, false) } }
        if (game.isNotEmpty()) now.value = Ear(game, how)
    }

    override fun onDestroy() {
        rest("paused"); now.value = null; channels.unregisterChannelCallback(ear); scope.cancel(); session?.release(); session = null; player.release(); super.onDestroy()
    }

    /** What the phone sends, as it comes. */
    private class StreamSource(private val from: InputStream) : BaseDataSource(true) {
        private var at: Uri? = null
        override fun open(d: DataSpec): Long { if (d.position != 0L) throw IOException("live"); at = d.uri; transferInitializing(d); transferStarted(d); return C.LENGTH_UNSET.toLong() }
        override fun read(b: ByteArray, off: Int, len: Int): Int { if (len == 0) return 0; val n = from.read(b, off, len); if (n < 0) return C.RESULT_END_OF_INPUT; bytesTransferred(n); return n }
        override fun getUri() = at
        override fun close() { if (at != null) { at = null; runCatching { from.close() }; transferEnded() } }
    }

    companion object {
        const val GAME = "game"; private const val END = "end"
        val now = MutableStateFlow<Ear?>(null)
        /** Outlives the service, to say that it stopped. */
        private val tell = MainScope()
        fun start(c: Context, game: String) { c.startService(Intent(c, EarService::class.java).putExtra(GAME, game)) }
        fun end(c: Context) { if (now.value != null) c.startService(Intent(c, EarService::class.java).setAction(END)) }
        fun hasEarbuds(c: Context) = c.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type in setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET) }
    }
}
