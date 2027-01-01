package com.nuvio.one.wear

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.nuvio.one.link.Playing
import com.nuvio.one.link.State

/** The phone's music outside the app: an icon on the watch face, and the page that stays or opens by itself. */
object WristMusic {
    private const val CHANNEL = "music"; private const val ID = 7
    /** How long after the end of the song the icon stays when the phone says nothing more. */
    private const val GRACE_MS = 2 * 60_000L; private const val UNKNOWN_MS = 2 * 60 * 60_000L

    /** The phone said what it plays, or it is gone. */
    fun told(c: Context, s: State?) {
        val plays = s?.play?.paused == false; val now = System.currentTimeMillis(); val before = store.heardMusic
        store.heardMusic = before.next(plays, now)
        if (before.isStart(plays, now) && store.musicOpens && !GameAlerts.here.value) phoneMusic.openHere()
        show(c, s?.play)
    }

    /** In the app this is what keeps its page from giving way to the watch face. Outside it is the icon. */
    fun wanted(playing: Boolean, here: Boolean, stays: Boolean, icon: Boolean) = playing && if (here) stays else icon

    /** After a switch was changed, or the app came or went. */
    fun refresh(c: Context) { phoneMusic.now.value?.let { show(c, it.state.play) } }

    private fun show(c: Context, p: Playing?) {
        val m = c.getSystemService(NotificationManager::class.java)
        if (p == null || !wanted(!p.paused, GameAlerts.here.value, store.musicStays, store.musicIcon) || !GameAlerts.canNotify(c)) { m.cancel(ID); return }
        m.createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.music), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(c, ID, Intent(c, MainActivity::class.java).putExtra(MainActivity.GO, "music").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_music).setContentTitle(p.title).setContentText(p.sub).setContentIntent(open)
            .setOngoing(true).setSilent(true).setLocalOnly(true).setCategory(NotificationCompat.CATEGORY_TRANSPORT).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setTimeoutAfter(if (p.length > 0) (p.length - p.pos).coerceAtLeast(0) + GRACE_MS else UNKNOWN_MS)
        OngoingActivity.Builder(c, ID, b).setStaticIcon(R.drawable.ic_music).setTouchIntent(open).setStatus(Status.Builder().addTemplate(p.title.ifBlank { c.getString(R.string.music) }).build()).build().apply(c)
        runCatching { m.notify(ID, b.build()) }
    }
}
