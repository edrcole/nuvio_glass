package com.nuvio.one.wear

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.os.Build
import android.text.format.DateFormat
import com.nuvio.one.link.Game
import com.nuvio.one.link.GameNews
import com.nuvio.one.wear.link.SOON_MS
import com.nuvio.one.wear.ui.score
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Date

/** What buzzes the wrist: a score, the end, and a game that is about to start. */
object GameAlerts {
    /** Set while the app is on screen: the alert is shown there instead of as a notification. */
    val here = MutableStateFlow(false)
    val shown = MutableStateFlow<GameNews?>(null)
    private const val SCORES = "scores"; private const val SOON = "soon"

    fun canNotify(c: Context) = Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun title(c: Context, n: GameNews): String {
        val who = n.game.sides.getOrNull(n.side)?.name.orEmpty()
        return when {
            n.kind == "soon" -> c.getString(R.string.starting_soon)
            n.kind == "final" -> c.getString(R.string.full_time)
            who.isEmpty() -> n.game.title
            n.game.sport in setOf("football", "hockey", "lacrosse") -> c.getString(R.string.goal_by, who)
            else -> c.getString(R.string.scored_by, who)
        }
    }
    fun line(g: Game) = if (g.sides.size == 2) "${g.sides[0].short} ${g.score(false)} ${g.sides[1].short}" else g.title

    fun news(c: Context, n: GameNews) {
        store.news = n
        if (here.value) { shown.value = n; return }
        if (!canNotify(c)) return
        val m = c.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(SCORES, c.getString(R.string.score_alerts), NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true); vibrationPattern = longArrayOf(0, 90, 70, 90, 70, 260) })
        m.createNotificationChannel(NotificationChannel(SOON, c.getString(R.string.starting_soon), NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
        val soon = n.kind == "soon"
        fun go(to: String) = PendingIntent.getActivity(c, (to + n.game.id).hashCode(), Intent(c, MainActivity::class.java).putExtra(MainActivity.GO, to).putExtra(MainActivity.GAME, n.game.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = if (soon) listOf(DateFormat.getTimeFormat(c).format(Date(n.game.at)), n.game.channel).filter { it.isNotBlank() }.joinToString(", ") else n.text
        val b = Notification.Builder(c, if (soon) SOON else SCORES).setSmallIcon(R.drawable.ic_ball).setContentTitle(if (soon) line(n.game) else title(c, n))
            .setContentText(if (soon) text else listOf(line(n.game), text).filter { it.isNotBlank() }.joinToString("\n")).setAutoCancel(true).setContentIntent(go("news"))
            .setCategory(Notification.CATEGORY_EVENT).setWhen(System.currentTimeMillis())
            .setTimeoutAfter(if (soon) 40 * 60_000L else 20 * 60_000L)
        crest(n.game.sides.getOrNull(n.side.coerceAtLeast(0))?.art.orEmpty())?.let { b.setLargeIcon(Icon.createWithBitmap(it)) }
        if (n.kind != "final") b.addAction(Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_tv), c.getString(R.string.watch_on_tv), go("watch")).build())
        // One for each game: a second goal takes the place of the first.
        m.notify(n.game.id, 1, b.build())
    }
    fun clear(c: Context, id: String) = c.getSystemService(NotificationManager::class.java).cancel(id, 1)
    fun crest(id: String) = if (id.isBlank()) null else tvLink.pictures.get(id, 96)?.takeIf { it.isNotEmpty() }?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }

    /** Alarms of the watch's own, so these come without the phone too. */
    fun plan(c: Context) {
        val a = c.getSystemService(AlarmManager::class.java); val now = System.currentTimeMillis()
        for (g in sportsHub.soon(now).sortedBy { it.at }.take(20)) if (g.at - SOON_MS > now) a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, g.at - SOON_MS, alarm(c, g.id))
    }
    private fun alarm(c: Context, id: String) = PendingIntent.getBroadcast(c, id.hashCode(), Intent(c, GameAlarm::class.java).setAction(id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun due(c: Context, id: String) {
        // Asked again now: it may have moved, or nobody follows it any more.
        val now = System.currentTimeMillis(); val g = sportsHub.soon(now).firstOrNull { it.id == id } ?: return
        if (store.gameAlerts && g.at - now < SOON_MS + 3 * 60_000L) news(c, GameNews("soon", g))
    }
}

class GameAlarm : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) GameAlerts.plan(c) else GameAlerts.due(c, i.action ?: return) }
}
