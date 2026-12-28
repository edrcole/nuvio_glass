package com.nuvio.tv.youtube

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.util.concurrent.ConcurrentHashMap

private const val REFUSED = 403
private const val CHECK_BYTES = 2L

/** Loads a OneTube video, moving on to other links when YouTube refuses the ones in use. See [OneTubeLinkSwap]. */
@UnstableApi
internal class OneTubeLinkDataSource private constructor(
    private val videoId: String,
    private val factory: Factory
) : DataSource {
    private val listeners = ArrayList<TransferListener>()
    private val sources = HashMap<Map<String, String>?, DataSource>()
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        if (transferListener in listeners) return
        listeners += transferListener
        sources.values.forEach { it.addTransferListener(transferListener) }
    }

    override fun open(dataSpec: DataSpec): Long {
        val url = dataSpec.uri.toString()
        if (!OneTubeLinkSwap.isMediaLink(url)) return openAt(dataSpec, null)
        val link = OneTubeLinkSwap.linkFor(url)
        return try {
            openAt(dataSpec, link).also {
                OneTubeLinkSwap.checkAhead(videoId, link?.url ?: url) { position -> factory.refusedAt(dataSpec, link, position) }
            }
        } catch (error: HttpDataSource.InvalidResponseCodeException) {
            if (error.responseCode != REFUSED) throw error
            close()
            if (!OneTubeLinkSwap.replace(videoId, link?.url ?: url)) throw error
            openAt(dataSpec, OneTubeLinkSwap.linkFor(url))
        }
    }

    private fun openAt(dataSpec: DataSpec, link: OneTubeLink?): Long {
        val source = sources.getOrPut(link?.headers) {
            factory.sourceFor(link).also { new -> listeners.forEach(new::addTransferListener) }
        }
        active = source
        return source.open(dataSpec.at(link))
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = checkNotNull(active).read(buffer, offset, length)

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders.orEmpty()

    override fun close() {
        active?.close()
        active = null
    }

    class Factory(
        private val videoId: String,
        private val upstream: DataSource.Factory,
        private val withHeaders: (Map<String, String>) -> DataSource.Factory
    ) : DataSource.Factory {
        private val byHeaders = ConcurrentHashMap<Map<String, String>, DataSource.Factory>()

        override fun createDataSource(): DataSource = OneTubeLinkDataSource(videoId, this)

        internal fun sourceFor(link: OneTubeLink?): DataSource =
            (if (link == null) upstream else byHeaders.getOrPut(link.headers) { withHeaders(link.headers) }).createDataSource()

        internal fun refusedAt(dataSpec: DataSpec, link: OneTubeLink?, position: Long): Boolean {
            val source = sourceFor(link)
            return try {
                source.open(dataSpec.at(link).buildUpon().setPosition(position).setLength(CHECK_BYTES).build())
                false
            } catch (error: HttpDataSource.InvalidResponseCodeException) {
                error.responseCode == REFUSED
            } finally {
                runCatching { source.close() }
            }
        }
    }
}

@UnstableApi
private fun DataSpec.at(link: OneTubeLink?): DataSpec = if (link == null) this else withUri(Uri.parse(link.url))
