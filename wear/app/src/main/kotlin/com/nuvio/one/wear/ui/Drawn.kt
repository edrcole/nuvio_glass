package com.nuvio.one.wear.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.nuvio.one.wear.tvLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pictures that are ready to draw, so that a row coming into view has nothing left to work out. */
internal object Drawn {
    private class Ready(val from: ByteArray, val image: ImageBitmap, val bytes: Int)
    private val ready = object : LruCache<String, Ready>(10 * 1024 * 1024) { override fun sizeOf(key: String, value: Ready) = value.bytes }
    private fun key(id: String, px: Int, crest: Boolean) = "$px $crest $id"

    fun now(id: String, px: Int, crest: Boolean): ImageBitmap? = ready.get(key(id, px, crest))?.image

    /** Asks for the picture when it isn't here yet. Null until it arrives. */
    suspend fun load(id: String, px: Int, crest: Boolean): ImageBitmap? = withContext(Dispatchers.Default) { from(id).get(id, px)?.let { make(id, px, crest, it) } }
    private fun from(id: String) = if (id.startsWith(com.nuvio.one.wear.link.PHONE_ART)) com.nuvio.one.wear.phoneMusic.pictures else tvLink.pictures

    /** Gets the crests that are already on the watch ready. Asks for nothing. */
    suspend fun warm(ids: List<String>) = withContext(Dispatchers.Default) {
        for (id in ids) if (id.isNotBlank() && now(id, CREST_PX, true) == null) tvLink.pictures.here(id, CREST_PX)?.let { make(id, CREST_PX, true, it) }
    }

    private fun make(id: String, px: Int, crest: Boolean, from: ByteArray): ImageBitmap? {
        if (from.isEmpty()) return null
        val k = key(id, px, crest)
        ready.get(k)?.let { if (it.from.contentEquals(from)) return it.image }
        val b = runCatching { BitmapFactory.decodeByteArray(from, 0, from.size)?.let { if (crest) framed(it) else it } }.getOrNull() ?: return null
        b.prepareToDraw()
        return b.asImageBitmap().also { ready.put(k, Ready(from, it, b.allocationByteCount)) }
    }

    /** Room around the crest, with a light edge in it when the crest would get lost on black. */
    private fun framed(b: Bitmap): Bitmap {
        val d = (maxOf(b.width, b.height) * .03f).coerceAtLeast(1f); val room = kotlin.math.ceil(d).toInt()
        val out = Bitmap.createBitmap(b.width + room * 2, b.height + room * 2, Bitmap.Config.ARGB_8888); val c = Canvas(out); val at = room.toFloat()
        if (dark(b)) {
            val edge = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = PorterDuffColorFilter(0xD9FFFFFF.toInt(), PorterDuff.Mode.SRC_IN) }
            for ((x, y) in listOf(-d to 0f, d to 0f, 0f to -d, 0f to d)) c.drawBitmap(b, at + x, at + y, edge)
        }
        c.drawBitmap(b, at, at, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }
    private fun dark(a: Bitmap): Boolean {
        var sum = 0f; var n = 0
        for (y in 0 until a.height step (a.height / 14).coerceAtLeast(1)) for (x in 0 until a.width step (a.width / 14).coerceAtLeast(1)) {
            val p = a.getPixel(x, y); if ((p ushr 24) > 128) { n++; sum += ((p shr 16 and 255) * .299f + (p shr 8 and 255) * .587f + (p and 255) * .114f) / 255f }
        }
        return n > 0 && sum / n < .3f
    }
}
internal const val CREST_PX = 96
