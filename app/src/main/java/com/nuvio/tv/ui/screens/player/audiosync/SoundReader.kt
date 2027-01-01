@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.tv.ui.screens.player.audiosync

import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.MediaExtractorCompat
import androidx.media3.extractor.DefaultExtractorsFactory
import java.nio.ByteBuffer
import kotlin.math.abs

/** Reads a stretch of one soundtrack over its own connection. Blocking; run it on a background thread. */
internal class SoundReader(
    private val url: String,
    private val dataSourceFactory: DataSource.Factory,
    /** Which of the file's soundtracks, counted from 0. */
    private val track: Int
) {
    /** Null when the stretch could not be read or decoded. */
    fun read(fromMs: Long, durationMs: Int, isCancelled: () -> Boolean): SoundPrint? {
        val print = SoundPrint(fromMs * 1_000L, durationMs)
        val decoder = AudioSyncDecoder(
            allowVendorDecoders = false,
            onPcm = { together, sides, count, rate, timeUs -> print.accept(together, sides, count, rate, timeUs) }
        )
        val extractor = MediaExtractorCompat(DefaultExtractorsFactory(), dataSourceFactory)
        try {
            extractor.setDataSource(Uri.parse(url), 0L)
            val soundtracks = (0 until extractor.trackCount).filter {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
            }
            val index = soundtracks.getOrNull(track) ?: soundtracks.firstOrNull() ?: return null
            val format = MediaFormatUtil.createFormatFromMediaFormat(extractor.getTrackFormat(index))
            extractor.selectTrack(index)
            extractor.seekTo((fromMs - LEAD_MS).coerceAtLeast(0L) * 1_000L, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
            val landedUs = extractor.sampleTime
            // A file without an index lands at its start; reading all the way from there would take too long.
            if (landedUs < 0 || abs(landedUs / 1_000L - fromMs) > MAX_MISS_MS) return null
            val endUs = (fromMs + durationMs + LEAD_MS) * 1_000L
            var buffer = ByteBuffer.allocateDirect(64 * 1024)
            while (!isCancelled()) {
                val timeUs = extractor.sampleTime
                if (timeUs < 0 || timeUs > endUs) break
                val size = extractor.sampleSize.toInt()
                if (size > buffer.capacity()) buffer = ByteBuffer.allocateDirect(size)
                buffer.clear()
                val read = extractor.readSampleData(buffer, 0)
                if (read > 0) {
                    val data = ByteArray(read)
                    buffer.position(0)
                    buffer.get(data)
                    while (!decoder.offer(format, timeUs, data, 0, read)) {
                        if (isCancelled() || !decoder.accepts(format)) return null
                        Thread.sleep(20)
                    }
                }
                if (!extractor.advance()) break
            }
            if (isCancelled()) return null
            decoder.awaitDrained(DRAIN_MS)
            return print.takeIf { it.known.count { known -> known } * 2 >= it.frames }
        } catch (error: Exception) {
            // Never the message: it can hold the link.
            SyncLog.w("reading a soundtrack failed: ${error.javaClass.simpleName}")
            return null
        } finally {
            decoder.release()
            runCatching { extractor.release() }
        }
    }

    private companion object {
        const val LEAD_MS = 500L
        const val MAX_MISS_MS = 30_000L
        const val DRAIN_MS = 30_000L
    }
}
