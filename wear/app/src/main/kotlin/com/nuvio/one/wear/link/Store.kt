package com.nuvio.one.wear.link

import android.content.Context
import android.os.Build
import com.nuvio.one.link.Game
import com.nuvio.one.link.GameNews
import com.nuvio.one.link.Sports
import com.nuvio.one.link.State
import com.nuvio.one.link.Theme
import com.nuvio.one.link.Wire
import java.util.UUID

/** The TV this watch can reach by itself over Wi-Fi. */
data class PairedTv(val id: String, val name: String, val address: String, val key: String)

class Store(context: Context) : TvLink.Keeper, SportsHub.Keeper {
    private val p = context.getSharedPreferences("tv", Context.MODE_PRIVATE)

    val deviceId: String = p.getString("device", null) ?: UUID.randomUUID().toString().also { p.edit().putString("device", it).apply() }
    val deviceName: String = Build.MODEL.orEmpty().ifBlank { "Watch" }

    override var tv: PairedTv?
        get() = p.getString("tvId", null)?.let { PairedTv(it, p.getString("tvName", "").orEmpty(), p.getString("tvAddress", "").orEmpty(), p.getString("tvKey", "").orEmpty()) }
        set(v) = p.edit().putString("tvId", v?.id).putString("tvName", v?.name).putString("tvAddress", v?.address).putString("tvKey", v?.key).apply()

    override var phoneFirst: Boolean
        get() = p.getBoolean("phoneFirst", true)
        set(v) = p.edit().putBoolean("phoneFirst", v).apply()

    override var letGo: Boolean
        get() = p.getBoolean("letGo", false)
        set(v) = p.edit().putBoolean("letGo", v).apply()

    var matchColors: Boolean
        get() = p.getBoolean("match", true)
        set(v) = p.edit().putBoolean("match", v).apply()

    /** The music page stays on the screen, dimmed, while the phone plays. */
    var musicStays: Boolean
        get() = p.getBoolean("musicStays", false)
        set(v) = p.edit().putBoolean("musicStays", v).apply()
    /** An icon on the watch face while the phone plays. */
    var musicIcon: Boolean
        get() = p.getBoolean("musicIcon", true)
        set(v) = p.edit().putBoolean("musicIcon", v).apply()
    /** The music page opens when the phone starts playing. */
    var musicOpens: Boolean
        get() = p.getBoolean("musicOpens", true)
        set(v) = p.edit().putBoolean("musicOpens", v).apply()
    /** Whether the phone was playing, when it said so, and since when it is quiet: kept because the app is mostly closed in between. */
    var heardMusic: HeardMusic
        get() = HeardMusic(p.getBoolean("heardPlaying", false), p.getLong("heardAt", 0), p.getLong("quietAt", 0))
        set(v) = p.edit().putBoolean("heardPlaying", v.playing).putLong("heardAt", v.at).putLong("quietAt", v.quietAt).apply()

    /** What was on when the watch last heard from the TV: for the tile, the watch face and the first moment after opening. */
    override var last: State?
        get() = p.getString("last", null)?.let(Wire::read) as? State
        set(v) = p.edit().putString("last", v?.let(Wire::write)).putLong("lastAt", System.currentTimeMillis()).apply()
    val lastAt: Long get() = p.getLong("lastAt", 0)

    override var games: List<Game>
        get() = (p.getString("games", null)?.let(Wire::read) as? Sports)?.games.orEmpty()
        set(v) = p.edit().putString("games", Wire.write(Sports(v))).apply()
    /** Games whose alerts were turned off on this watch. */
    override var muted: Set<String>
        get() = p.getStringSet("muted", null)?.toSet().orEmpty()
        set(v) = p.edit().putStringSet("muted", v.toList().takeLast(60).toSet()).apply()
    override var gameAlerts: Boolean
        get() = p.getBoolean("gameAlerts", true)
        set(v) = p.edit().putBoolean("gameAlerts", v).apply()
    override var hideScores: Boolean
        get() = p.getBoolean("hideScores", false)
        set(v) = p.edit().putBoolean("hideScores", v).apply()
    /** No alerts for the game that is on the TV. */
    override var noSpoilers: Boolean
        get() = p.getBoolean("noSpoilers", true)
        set(v) = p.edit().putBoolean("noSpoilers", v).apply()
    /** What the last alert was about, for when it is tapped. */
    var news: GameNews?
        get() = p.getString("news", null)?.let(Wire::read) as? GameNews
        set(v) = p.edit().putString("news", v?.let(Wire::write)).apply()
    var askedNotify: Boolean
        get() = p.getBoolean("askedNotify", false)
        set(v) = p.edit().putBoolean("askedNotify", v).apply()

    val theme: Theme get() = last?.theme ?: Theme()
}
