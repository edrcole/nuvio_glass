// Adapted from CRaulD, Nuvio-DirectMux (GPL-3.0). Modified for Nuvio TV.
package com.nuvio.tv.ui.screens.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.TrackOutput.CryptoData
import java.io.EOFException
import java.io.IOException

/** Marks errors from the separate audio source so only those errors drop back to the video's audio. */
@OptIn(UnstableApi::class)
internal object ExternalAudioTrackTagging {
    /** The player puts "1:" and the like in front of the ids when it joins two sources, so the mark can be anywhere in it. */
    fun isTagged(trackId: String?): Boolean = trackId?.contains(EXTERNAL_AUDIO_TRACK_ID_PREFIX) == true

    fun untag(trackId: String?): String? = if (isTagged(trackId)) {
        trackId?.substringAfter(EXTERNAL_AUDIO_TRACK_ID_PREFIX)
    } else {
        trackId
    }

    fun dataSourceFactory(upstream: DataSource.Factory): DataSource.Factory = DataSource.Factory {
        MarkingDataSource(upstream.createDataSource())
    }

    fun extractorsFactory(upstream: ExtractorsFactory): ExtractorsFactory = object : ExtractorsFactory {
        override fun createExtractors(): Array<Extractor> =
            upstream.createExtractors().map { TaggingExtractor(it) }.toTypedArray()

        override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
            upstream.createExtractors(uri, responseHeaders).map { TaggingExtractor(it) }.toTypedArray()
    }

    private class MarkingDataSource(private val upstream: DataSource) : DataSource {
        override fun addTransferListener(transferListener: TransferListener) =
            upstream.addTransferListener(transferListener)

        override fun open(dataSpec: DataSpec): Long = guard { upstream.open(dataSpec) }
        override fun getUri(): Uri? = upstream.uri
        override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders
        override fun close() = guard { upstream.close() }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            guard { upstream.read(buffer, offset, length) }

        private inline fun <T> guard(block: () -> T): T = try {
            block()
        } catch (failure: ExternalAudioException) {
            throw failure
        } catch (_: IOException) {
            throw ExternalAudioException()
        }
    }

    private class TaggingExtractor(private val delegate: Extractor) : Extractor {
        override fun sniff(input: ExtractorInput): Boolean = try {
            delegate.sniff(input)
        } catch (end: EOFException) {
            // A short file ends while being checked; the player then simply tries the next format.
            throw end
        } catch (failure: ExternalAudioException) {
            throw failure
        } catch (_: IOException) {
            throw ExternalAudioException()
        }
        override fun init(output: ExtractorOutput) = delegate.init(TaggingExtractorOutput(output))
        override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int = guard {
            delegate.read(input, seekPosition)
        }
        override fun seek(position: Long, timeUs: Long) = delegate.seek(position, timeUs)
        override fun release() = delegate.release()
        override fun getSniffFailureDetails() = delegate.sniffFailureDetails
        override fun getUnderlyingImplementation(): Extractor = delegate.underlyingImplementation

        private inline fun <T> guard(block: () -> T): T = try {
            block()
        } catch (failure: ExternalAudioException) {
            throw failure
        } catch (_: IOException) {
            throw ExternalAudioException()
        }
    }

    private class TaggingExtractorOutput(private val delegate: ExtractorOutput) : ExtractorOutput {
        override fun track(id: Int, type: Int): TrackOutput {
            val track = delegate.track(id, type)
            return if (type == C.TRACK_TYPE_AUDIO) TaggingTrackOutput(track) else track
        }

        override fun endTracks() = delegate.endTracks()
        override fun seekMap(seekMap: SeekMap) = delegate.seekMap(seekMap)
    }

    private class TaggingTrackOutput(private val delegate: TrackOutput) : TrackOutput {
        override fun durationUs(durationUs: Long) = delegate.durationUs(durationUs)
        override fun format(format: Format) {
            val tagged = format.buildUpon()
                .setId(EXTERNAL_AUDIO_TRACK_ID_PREFIX + format.id.orEmpty())
                .build()
            delegate.format(tagged)
        }

        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean): Int =
            guard { delegate.sampleData(input, length, allowEndOfInput) }

        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int =
            guard { delegate.sampleData(input, length, allowEndOfInput, sampleDataPart) }

        override fun sampleData(data: ParsableByteArray, length: Int) =
            guard { delegate.sampleData(data, length) }

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) =
            guard { delegate.sampleData(data, length, sampleDataPart) }

        override fun sampleMetadata(
            timeUs: Long,
            flags: Int,
            size: Int,
            offset: Int,
            cryptoData: CryptoData?
        ) = delegate.sampleMetadata(timeUs, flags, size, offset, cryptoData)

        private inline fun <T> guard(block: () -> T): T = try {
            block()
        } catch (failure: ExternalAudioException) {
            throw failure
        } catch (_: IOException) {
            throw ExternalAudioException()
        }
    }
}
