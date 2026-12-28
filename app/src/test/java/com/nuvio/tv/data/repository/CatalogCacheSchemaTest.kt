package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.dto.CatalogResponseDto
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.MDBListRatings
import com.nuvio.tv.domain.model.MetaBehaviorHints
import com.nuvio.tv.domain.model.MetaLink
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.MetaTrailer
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.lang.reflect.Modifier
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Response

class CatalogCacheSchemaTest {
    @get:Rule
    val temp = TemporaryFolder()

    private var requests = 0

    private fun repository(): CatalogRepositoryImpl {
        val response = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
            .adapter(CatalogResponseDto::class.java)
            .fromJson("""{"metas":[{"id":"tt1","type":"movie","name":"A film"}]}""")!!
        val api = mockk<AddonApi>()
        coEvery { api.getCatalog(any()) } answers { requests++; Response.success(response) }
        val preferences = mockk<LayoutPreferenceDataStore> {
            every { customPosterUrlPattern } returns flowOf("")
            every { customPosterEnabledScreens } returns flowOf(emptySet())
        }
        val context = mockk<Context>(relaxed = true) { every { cacheDir } returns temp.root }
        return CatalogRepositoryImpl(context, api, preferences, mockk(relaxed = true))
    }

    private suspend fun CatalogRepositoryImpl.load(): List<CatalogRow> = getCatalog(
        addonBaseUrl = "https://example.com",
        addonId = "addon",
        addonName = "Addon",
        catalogId = "top",
        catalogName = "Top",
        type = "movie",
        skip = 0,
        skipStep = 100,
        extraArgs = emptyMap(),
        supportsSkip = true
    ).toList().filterIsInstance<NetworkResult.Success<CatalogRow>>().map { it.data }

    private fun cacheFile(): File = File(temp.root, "catalog_cache").listFiles()!!.single()

    @Test
    fun `a page saved before a field existed is fetched again, not served without it`() = runTest {
        val repository = repository()
        repository.load()
        val file = cacheFile()
        val old = file.readText()
            .replace("\"trailerUrls\":[],", "")
            .replace("\"v\":${CatalogRepositoryImpl.CATALOG_CACHE_ENTRY_VERSION}", "\"v\":1")
        assertTrue("trailerUrls" !in old && "\"v\":1" in old)
        file.writeText(old)

        val rows = repository.load()

        assertEquals(2, requests)
        // Copying is what crashed Home.
        rows.flatMap { it.items }.forEach { assertEquals(emptyList<String>(), it.copy(name = "x").trailerUrls) }
        assertEquals(1, rows.size)
    }

    @Test
    fun `a page saved by this version is served without asking the add-on`() = runTest {
        val repository = repository()
        val saved = repository.load().single()

        assertEquals(listOf(saved), repository.load())
        assertEquals(1, requests)
    }

    /** Changed a field? Raise CATALOG_CACHE_ENTRY_VERSION, then update both values here. */
    @Test
    fun `the schema version changes with the saved fields`() {
        val shape = listOf(
            CatalogRow::class.java, MetaPreview::class.java, MetaLink::class.java,
            MetaTrailer::class.java, MetaBehaviorHints::class.java, MDBListRatings::class.java
        ).joinToString("\n") { type ->
            type.simpleName + ": " + type.declaredFields
                .filterNot { Modifier.isStatic(it.modifiers) || it.isSynthetic }
                .map { it.name }.sorted().joinToString(" ")
        }
        assertEquals(SAVED_SHAPE, shape)
        assertEquals(2, CatalogRepositoryImpl.CATALOG_CACHE_ENTRY_VERSION)
    }

    private companion object {
        val SAVED_SHAPE = """
            CatalogRow: addonBaseUrl addonId addonName catalogId catalogName consecutiveDuplicatePages currentPage extraArgs hasMore isLoading items nextSkip rawType skipStep supportsSkip type
            MetaPreview: ageRating background behaviorHints country description director genres id imdbId imdbRating landscapePoster language links logo mdbListRatingOrder mdbListRatings name popularity poster posterShape rawPosterUrl rawReleaseDate rawType releaseInfo released runtime seasonCount slug sourceAddonBaseUrl status trailerUrls trailerYtIds trailers type voteCount writer
            MetaLink: category name url
            MetaTrailer: description lang name source thumbnail type url ytId
            MetaBehaviorHints: defaultVideoId hasScheduledVideos
            MDBListRatings: audience audienceCertified imdb letterboxd mal metacritic tmdb tomatoes tomatoesCertified trakt
        """.trimIndent()
    }
}
