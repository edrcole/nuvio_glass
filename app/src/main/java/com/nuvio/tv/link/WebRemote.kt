package com.nuvio.tv.link

import android.content.Context

/** The remote for a phone without the app: the same screens as the phone app's, opened in its browser. */
internal object WebRemote {
    private val names = Regex("[a-z]+\\.(html|js|css|png)")

    fun file(context: Context, name: String): LinkServer.Page? {
        if (!names.matches(name)) return null
        val data = runCatching { context.assets.open("remote/$name").use { it.readBytes() } }.getOrNull() ?: return null
        return LinkServer.Page(
            when (name.substringAfterLast('.')) {
                "html" -> "text/html; charset=utf-8"
                "js" -> "text/javascript; charset=utf-8"
                "css" -> "text/css; charset=utf-8"
                else -> "image/png"
            }, data
        )
    }

    /** What the QR code opens. [home] goes straight to the Home button's setup. */
    fun link(address: String, offer: String, home: Boolean): String =
        "http://$address:${com.nuvio.one.link.LINK_PORT}/#$offer" + if (home) ".home" else ""
}
