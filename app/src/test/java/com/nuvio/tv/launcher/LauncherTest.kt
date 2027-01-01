package com.nuvio.tv.launcher

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class LauncherTest {
    private val leading = setOf("continue_watching", "upcoming_section")

    @Test fun homeStartsWithLiveTvThenContinueWatchingThenApps() {
        assertEquals(
            listOf(LAUNCHER_LIVE_ROW_KEY, "continue_watching", "upcoming_section", LAUNCHER_APPS_ROW_KEY, "a", "b"),
            defaultRowOrder(listOf("continue_watching", "upcoming_section", "a", "b"), leading, live = true, apps = true)
        )
        assertEquals(listOf("a", "b"), defaultRowOrder(listOf("a", "b"), leading, live = false, apps = false))
    }

    @Test fun savedOrderIsKeptAndANewRowStaysNextToItsNeighbor() {
        assertEquals(listOf("b", "new", "a"), arrangeRows(listOf("a", "b", "new"), listOf("b", "a")))
        assertEquals(listOf("new", "b", "a"), arrangeRows(listOf("new", "a", "b"), listOf("b", "a")))
        assertEquals(listOf("a", "b"), arrangeRows(listOf("a", "b"), listOf("gone", "a", "a", "b")))
        assertEquals(listOf("a", "b"), arrangeRows(listOf("a", "b"), emptyList()))
    }

    @Test fun movingStaysInsideTheList() {
        val list = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), moved(list, 0, 1))
        assertEquals(list, moved(list, 0, -1))
        assertEquals(list, moved(list, 2, 1))
        assertEquals(list, moved(list, -1, 1))
    }

    @Test fun aRowMovesPastTheOnesOnScreen() {
        val order = listOf("a", "hidden", "b", "c")
        val shown = setOf("a", "b", "c")
        assertEquals(listOf("hidden", "b", "a", "c"), movedPast(order, shown, "a", 1))
        assertEquals(listOf("b", "a", "hidden", "c"), movedPast(order, shown, "b", -1))
        assertEquals(order, movedPast(order, shown, "a", -1))
        assertEquals(order, movedPast(order, shown, "c", 1))
        assertEquals(order, movedPast(order, shown, "gone", 1))
        assertEquals(listOf("a", "b"), movedPast(listOf("a", "b"), setOf("a"), "a", 1))
    }

    @Test fun rowsAreOnlyArrangedOnTheHomeScreenWithItsLayout() {
        assertTrue(LauncherState(newHome = true, useAsHome = true).arrangesRows)
        assertFalse(LauncherState(newHome = true, useAsHome = false).arrangesRows)
        assertFalse(LauncherState(newHome = false, useAsHome = true).arrangesRows)
        val state = LauncherState(knownRows = listOf("a" to "A", "b" to "B"), rowOrder = listOf("b", "a"))
        assertEquals(listOf("b" to "B", "a" to "A"), state.rowsInOrder)
    }

    @Test fun rowsAndLayoutAreKeptForEachProfile() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val saved = context.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
        saved.edit().clear().putString("row_order", "x\ny").commit()
        LauncherSettings.init(context)
        assertEquals("rows from before profiles had their own", listOf("x", "y"), LauncherSettings.state.value.rowOrder)
        LauncherSettings.update { it.copy(rowOrder = listOf("a"), hiddenRows = setOf("h"), newHome = false, bannerSeconds = 15) }
        LauncherSettings.useProfile(2)
        assertTrue(LauncherSettings.state.value.newHome)
        assertEquals(emptySet<String>(), LauncherSettings.state.value.hiddenRows)
        assertEquals("the rest is the same for everyone", 15, LauncherSettings.state.value.bannerSeconds)
        LauncherSettings.update { it.copy(rowOrder = listOf("b")) }
        LauncherSettings.useProfile(1)
        assertEquals(listOf("a"), LauncherSettings.state.value.rowOrder)
        assertFalse(LauncherSettings.state.value.newHome)
        LauncherSettings.useProfile(2)
        LauncherSettings.init(context)
        assertEquals("the last profile's are there at once", listOf("b"), LauncherSettings.state.value.rowOrder)
        LauncherSettings.useProfile(1)
        saved.edit().clear().commit()
        LauncherSettings.init(context)
    }

    @Test fun descriptionsAreNotCutShort() {
        val one = "A long enough opening sentence that says what the whole film is about, more or less."
        val text = "$one And a second one. And a third."
        assertEquals(listOf("$one And a second one.", one), wholeSentences(text))
        assertEquals(13f, fitDescription(text) { true }.size, 0f)
        assertEquals("smaller before shorter", DescriptionFit(text, 12f, 18f, 3), fitDescription(text) { it.size < 13f })
        assertEquals("$one And a second one.", fitDescription(text) { it.text.length < text.length }.text)
        val endless = "word ".repeat(60)
        assertEquals(DescriptionFit(endless, 11f, 13.5f, 4), fitDescription(endless) { false })
    }

    @Test fun theSideMenuFitsHoweverManyPagesThereAre() {
        assertEquals(32.5f, sideMenuStep(androidx.compose.ui.unit.Dp(460f), 14).value, 0.01f)
        assertEquals(23f, sideMenuStep(androidx.compose.ui.unit.Dp(460f), 20).value, 0.01f)
    }

    @Test fun aCurioPickWithoutALogoGetsOne() = kotlinx.coroutines.runBlocking {
        val main = kotlinx.coroutines.Dispatchers.Unconfined
        kotlinx.coroutines.Dispatchers.setMain(main)
        try {
            val pick = io.mockk.mockk<com.nuvio.tv.core.curio.contract.CurioPick>(relaxed = true) {
                io.mockk.every { key } returns "movie:tt1"; io.mockk.every { metaId } returns "tt1"; io.mockk.every { metaType } returns "movie"
                io.mockk.every { kind } returns com.nuvio.tv.core.curio.contract.CurioTitleKind.Movie
                io.mockk.every { title } returns "Storm Front"; io.mockk.every { backdrop } returns "back"; io.mockk.every { logo } returns null
                io.mockk.every { reason } returns "Because you liked Heat"; io.mockk.every { genres } returns emptyList()
            }
            val shelf = com.nuvio.tv.core.curio.contract.CurioShelf(
                com.nuvio.tv.core.curio.contract.CurioView.General, com.nuvio.tv.core.curio.contract.CurioMoodId.ForYou, listOf(pick), null
            )
            val source = io.mockk.mockk<com.nuvio.tv.core.curio.contract.CurioPicksSource>(relaxed = true) {
                io.mockk.every { picks } returns kotlinx.coroutines.flow.MutableStateFlow(com.nuvio.tv.core.curio.contract.CurioPicks(1, 0, false, listOf(shelf)))
            }
            val tmdb = io.mockk.mockk<com.nuvio.tv.core.tmdb.TmdbService>(relaxed = true) { io.mockk.coEvery { ensureTmdbId("tt1", "movie", any()) } returns "7" }
            val found = io.mockk.mockk<com.nuvio.tv.core.tmdb.TmdbEnrichment>(relaxed = true) {
                io.mockk.every { logo } returns "logo"; io.mockk.every { localizedTitle } returns null; io.mockk.every { genres } returns emptyList()
            }
            val metadata = io.mockk.mockk<com.nuvio.tv.core.tmdb.TmdbMetadataService>(relaxed = true) {
                io.mockk.coEvery { fetchEnrichment("7", com.nuvio.tv.domain.model.ContentType.MOVIE, any()) } returns found
            }
            val live = io.mockk.mockk<com.nuvio.tv.livetv.data.LiveTvPreferences>(relaxed = true) {
                io.mockk.every { settings } returns kotlinx.coroutines.flow.flowOf(com.nuvio.tv.livetv.model.LiveTvSettings())
            }
            val model = LauncherBannerViewModel(io.mockk.mockk(relaxed = true), io.mockk.mockk(relaxed = true), tmdb, metadata, io.mockk.mockk(relaxed = true), source, live)
            suspend fun wait(ok: (List<BannerTitle>) -> Boolean) = kotlinx.coroutines.withTimeout(5_000) { model.titles.first { ok(it) } }
            val before = wait { it.isNotEmpty() }.single()
            assertNull(before.logo)
            model.prepare(before)
            val after = wait { it.single().logo != null }.single()
            assertEquals("logo", after.logo)
            assertEquals("tt1", after.id)
            assertEquals("Because you liked Heat", after.reason)
        } finally { kotlinx.coroutines.Dispatchers.resetMain() }
    }

    @Test fun dotsShrinkAwayFromTheMiddle() {
        assertEquals(listOf(1f, 0.9f, 0.65f, 0.4f, 0f, 0f), (0..5).map { dotScale(it.toFloat()) })
        assertEquals(0.95f, dotScale(0.5f), 0.001f)
    }

    @Test fun homeAppsAreTheViewersChoiceOrAFewOfTheirOwn() {
        val apps = (1..9).map { InstalledApp("own$it", "Own $it", forTv = true, builtIn = false) } +
            InstalledApp("sys", "System", forTv = true, builtIn = true)
        assertEquals(7, homeApps(apps, null).size)
        assertTrue(homeApps(apps, null).none { it.builtIn })
        assertEquals(listOf("sys", "own2"), homeApps(apps, listOf("sys", "gone", "own2")).map { it.packageName })
        assertTrue(homeApps(apps, emptyList()).isEmpty())
    }

    @Test fun homeIsLeftAloneAfterTooManyTriesInARow() {
        var now = 0L
        val guard = RedirectGuard { now }
        repeat(RedirectGuard.MOST) { assertTrue(guard.allow()) }
        assertFalse(guard.allow())
        now += RedirectGuard.PAUSE_MS - 1
        assertFalse(guard.allow())
        now += 2
        assertTrue(guard.allow())
        repeat(20) { now += RedirectGuard.WINDOW_MS; assertTrue(guard.allow()) }
    }

    @Test fun theServiceIsFoundInTheTvsList() {
        val service = "com.nuvio.tv.launcher.HomeButtonService"
        assertTrue(HomeButton.isServiceListed("x.y/.Z:app.id/$service", "app.id", service))
        assertTrue(HomeButton.isServiceListed("com.nuvio.tv/.launcher.HomeButtonService", "com.nuvio.tv", service))
        assertFalse(HomeButton.isServiceListed("other/$service", "app.id", service))
        assertFalse(HomeButton.isServiceListed(null, "app.id", service))
    }

    @Test fun statusSaysWhenItUsedToWork() {
        assertEquals(HomeButtonStatus.READY, HomeButton.homeStatus(ready = true, workedBefore = false))
        assertEquals(HomeButtonStatus.STOPPED, HomeButton.homeStatus(ready = false, workedBefore = true))
        assertEquals(HomeButtonStatus.NEEDS_SETUP, HomeButton.homeStatus(ready = false, workedBefore = false))
    }

    @Test fun cityIsKeptAsItWasPicked() {
        val city = WeatherCity("Portland, Oregon, United States", 45.52345, -122.67621)
        assertEquals(city, LauncherSettings.parseCity(LauncherSettings.cityText(city)))
        assertNull(LauncherSettings.parseCity("nonsense"))
    }

    @Test fun weatherAndCitiesAreRead() {
        val city = WeatherCity("A", 1.0, 2.0)
        val now = LauncherWeather.parseNow(JSONObject("""{"current":{"temperature_2m":-1.6,"weather_code":75,"is_day":0}}"""), city)!!
        assertEquals(Sky.SNOW, now.sky)
        assertEquals(-2, now.degrees(false))
        assertEquals(29, now.degrees(true))
        assertNull(LauncherWeather.parseNow(JSONObject("{}"), city))
        assertEquals(Sky.CLEAR_NIGHT, LauncherWeather.sky(0, day = false))
        val found = LauncherWeather.parseCities(
            JSONObject("""{"results":[{"name":"Lyon","admin1":"Lyon","country":"France","latitude":45.7,"longitude":4.8},{"name":"Nowhere"}]}""")
        )
        assertEquals(listOf(WeatherCity("Lyon, France", 45.7, 4.8)), found)
        assertTrue(LauncherWeather.parseCities(JSONObject("{}")).isEmpty())
    }

    @Test fun bannerMixesItsListsWithoutRepeats() {
        fun title(name: String, from: BannerSource) = BannerTitle(from.name + name, name, "movie", from, name, year = 2020)
        val mixed = mixBanner(
            listOf(
                listOf(title("A", BannerSource.TRENDING), title("B", BannerSource.TRENDING)),
                listOf(title("a", BannerSource.TOP), title("C", BannerSource.TOP)),
                emptyList()
            ), 3
        )
        assertEquals(listOf("A", "B", "C"), mixed.map { it.name })
        assertEquals(1, mixBanner(listOf(listOf(title("A", BannerSource.TOP), title("B", BannerSource.TOP))), 1).size)
        assertTrue(mixBanner(emptyList(), 5).isEmpty())
    }
}
