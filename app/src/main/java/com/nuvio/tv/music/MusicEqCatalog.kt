package com.nuvio.tv.music

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** What a search found. [headphonesMissing] is set when the headphone list could not be fetched. */
internal data class MusicEqSearchResult(val models: List<MusicEqModel>, val headphonesMissing: Boolean)

/**
 * Finds the ready-made correction for a headphone (AutoEq) or a speaker (Spinorama). The speaker
 * names come with the app. AutoEq's list is fetched on the first search and kept for a week.
 */
internal object MusicEqCatalog {
    private const val HEADPHONES = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/"
    private const val SPEAKERS = "https://raw.githubusercontent.com/spinorama-org/spinorama/HEAD/datas/eq/"
    private const val LIST_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    private const val RETRY_AFTER_MS = 30_000L
    private const val MAX_RESULTS = 40

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS)
            .build()
    }

    private val lock = Mutex()
    private var speakers: List<MusicEqModel>? = null
    private var headphones: List<MusicEqModel>? = null
    private var lastFailureAt = 0L

    suspend fun search(context: Context, query: String): MusicEqSearchResult = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext MusicEqSearchResult(emptyList(), false)
        val app = context.applicationContext
        val (speakerList, headphoneList) = lock.withLock { loadSpeakers(app) to loadHeadphones(app) }
        MusicEqSearchResult(
            models = MusicEqParser.search(speakerList + headphoneList.orEmpty(), query, MAX_RESULTS),
            headphonesMissing = headphoneList == null
        )
    }

    /** The model with this [MusicEqModel.key], as an earlier search listed it. */
    suspend fun find(key: String): MusicEqModel? = lock.withLock {
        (speakers.orEmpty().asSequence() + headphones.orEmpty().asSequence()).firstOrNull { it.key == key }
    }

    suspend fun correction(model: MusicEqModel): Result<MusicEqCorrection> = withContext(Dispatchers.IO) {
        runCatching {
            val text = download(address(model))
            MusicEqCorrection(model.name, model.detail, text).also {
                if (it.filters.isEmpty()) throw IOException("No usable correction")
            }
        }
    }

    internal fun address(model: MusicEqModel): HttpUrl = when (model.kind) {
        MusicEqModelKind.HEADPHONES -> HEADPHONES.toHttpUrl().newBuilder().apply {
            model.path.forEach { addPathSegment(it) }
            addPathSegment("${model.path.last()} ParametricEQ.txt")
        }.build()
        MusicEqModelKind.SPEAKER -> SPEAKERS.toHttpUrl().newBuilder()
            .addPathSegment(model.path.last())
            .addPathSegment("iir-autoeq.txt")
            .build()
    }

    private fun loadSpeakers(app: Context): List<MusicEqModel> = speakers ?: runCatching {
        app.assets.open("equalizer/speakers.txt").bufferedReader().use { MusicEqParser.parseSpeakers(it.readText()) }
    }.getOrDefault(emptyList()).also { speakers = it }

    private fun loadHeadphones(app: Context): List<MusicEqModel>? {
        headphones?.let { return it }
        val file = File(app.cacheDir, "equalizer/headphones.md")
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() in 0 until LIST_MAX_AGE_MS
        if (!fresh && System.currentTimeMillis() - lastFailureAt !in 0 until RETRY_AFTER_MS) {
            runCatching {
                val text = download((HEADPHONES + "INDEX.md").toHttpUrl())
                val models = MusicEqParser.parseHeadphones(text)
                if (models.isEmpty()) throw IOException("Empty list")
                runCatching {
                    file.parentFile?.mkdirs()
                    val part = File(file.path + ".part")
                    part.writeText(text)
                    if (!part.renameTo(file)) {
                        file.delete()
                        part.renameTo(file)
                    }
                }
                return models.also { headphones = it }
            }
            lastFailureAt = System.currentTimeMillis()
        }
        // An old list is still better than none when the network is down.
        return runCatching { MusicEqParser.parseHeadphones(file.readText()) }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.also { if (fresh) headphones = it }
    }

    private fun download(url: HttpUrl): String =
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body.string()
        }
}
