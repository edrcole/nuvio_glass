package com.nuvio.tv.link

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import java.net.Inet4Address
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * How far remotes got with this TV since the app was started, for a debug report. Never a code, a key, a Wi-Fi name or a
 * whole address: a remote is only known by what it is and the last number of its address.
 */
internal object LinkLog {
    private class Entry(val at: Long, val who: String, val what: String) { var last = at; var times = 1 }

    private const val MOST = 60
    private val entries = ArrayDeque<Entry>()
    private var reached = 0
    @Volatile var on = false
    @Volatile var status = "OFF"

    /** [from] is null for something the TV did itself. */
    fun note(what: String, from: InetAddress? = null, now: Long = System.currentTimeMillis()) = synchronized(entries) {
        val who = from?.let(::short).orEmpty()
        if (from != null) reached++
        // Phones look for TVs again and again.
        entries.lastOrNull { it.who == who }?.takeIf { it.what == what }?.let { it.last = now; it.times++; return@synchronized }
        entries.addLast(Entry(now, who, what))
        if (entries.size > MOST) entries.removeFirst()
    }

    private fun short(a: InetAddress) = when {
        a.isLoopbackAddress -> "this TV"
        a is Inet4Address -> "device ." + (a.address[3].toInt() and 255)
        else -> "device (IPv6)"
    }

    internal fun clear() = synchronized(entries) { entries.clear(); reached = 0 }

    fun text(context: Context): String = buildString {
        appendLine("remotes=${if (on) "on" else "off"}")
        appendLine("listening=" + when (status) { "ON" -> "yes"; "PORT_TAKEN" -> "no, another app uses the port"; else -> "no" })
        appendLine("network=" + runCatching { network(context) }.getOrDefault("unknown"))
        append(steps())
    }

    fun steps(): String = synchronized(entries) {
        val clock = SimpleDateFormat("HH:mm:ss", Locale.US)
        buildString {
            appendLine("anything reached this TV since the app started=${if (reached > 0) "yes" else "no"}")
            if (entries.isEmpty()) append("(nothing yet)")
            else append(entries.joinToString("\n") { e ->
                clock.format(Date(e.at)) + " " + (if (e.who.isEmpty()) "" else e.who + ": ") + e.what +
                    if (e.times > 1) " (${e.times} times, last ${clock.format(Date(e.last))})" else ""
            })
        }
    }

    @Suppress("DEPRECATION")
    private fun network(context: Context): String {
        val app = context.applicationContext
        val all = app.getSystemService(ConnectivityManager::class.java)
        val has = all.allNetworks.mapNotNull(all::getNetworkCapabilities)
        val kinds = buildList {
            if (has.any { it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) }) add("cable")
            if (has.any { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }) {
                val mhz = runCatching { (app.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo.frequency }.getOrDefault(0)
                add("Wi-Fi" + when (mhz) { in 2_400..2_500 -> " 2.4 GHz"; in 4_900..5_924 -> " 5 GHz"; in 5_925..7_125 -> " 6 GHz"; else -> "" })
            }
        }
        val vpn = has.any { it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
        return kinds.joinToString(" and ").ifEmpty { "none" } + if (vpn) ", VPN running" else ", no VPN"
    }
}
