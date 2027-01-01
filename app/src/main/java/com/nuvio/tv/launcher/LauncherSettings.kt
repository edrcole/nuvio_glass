package com.nuvio.tv.launcher

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How a channel looks in the Live TV row. */
enum class LiveRowLook { LOGOS, SLIM, PICTURES, NEXT }

/** What the rotating banner picks from. */
enum class BannerSource { TRENDING, TOP, CURIO }

/** A city the viewer typed and picked. The device's own location is never read. */
data class WeatherCity(val name: String, val latitude: Double, val longitude: Double)

data class LauncherState(
    /**
     * Home has the Nuvio One layout: the banner, the bar of icons and the slimmer rows. The choice itself
     * is a layout setting; it is kept here too, so the first picture after opening the app is the right one.
     */
    val newHome: Boolean = true,
    val useAsHome: Boolean = false,
    /** The Home button opened this app at least once, so "not now" means it stopped, not that it was never set up. */
    val homeWorkedBefore: Boolean = false,
    val openOnBoot: Boolean = true,
    val showApps: Boolean = false,
    /** Package names in the order they have on Home; null until something is chosen. */
    val homeApps: List<String>? = null,
    val liveLook: LiveRowLook = LiveRowLook.LOGOS,
    val rotatingBanner: Boolean = true,
    val bannerSources: Set<BannerSource> = BannerSource.entries.toSet(),
    val bannerSeconds: Int = 8,
    val collapseBar: Boolean = false,
    /** The menu is down the left side instead of at the top. */
    val sideMenu: Boolean = false,
    /** The button you are on is filled with the theme's color; off, it only has the ring. */
    val fullHighlight: Boolean = true,
    /** How much of the picture shows through the gray buttons, 0 to 100. */
    val buttonTransparency: Int = 50,
    /** A thin line around the gray buttons. */
    val buttonBorder: Boolean = false,
    val weather: Boolean = true,
    val city: WeatherCity? = null,
    /** The song playing in Music, at the top of Home. */
    val nowPlaying: Boolean = true,
    /** Minutes the song stays there after the music stops; 0 keeps it. */
    val songMinutes: Int = 5,
    val fahrenheit: Boolean = true,
    val shortcuts: Boolean = true,
    val rowOrder: List<String> = emptyList(),
    val hiddenRows: Set<String> = emptySet(),
    /** The rows Home had when it was last open, with their titles, for the arranging page. */
    val knownRows: List<Pair<String, String>> = emptyList(),
    /** Home had channels to show last time, so their row keeps its place while they load. */
    val hadChannels: Boolean = false
) {
    /**
     * Rows are arranged here only while this app is the TV's Home screen. Otherwise they come in the
     * app's usual order, and what was arranged is kept for later.
     */
    val arrangesRows: Boolean get() = newHome && useAsHome

    /** [knownRows] in the viewer's order. */
    val rowsInOrder: List<Pair<String, String>> get() {
        val titles = knownRows.toMap()
        return arrangeRows(knownRows.map { it.first }, rowOrder).mapNotNull { key -> titles[key]?.let { key to it } }
    }
}

/**
 * The launcher's choices. They belong to this TV, so they are never synced. The layout and the rows
 * are kept for each profile; the rest is the same for everyone.
 */
object LauncherSettings {
    private val _state = MutableStateFlow(LauncherState())
    val state: StateFlow<LauncherState> = _state.asStateFlow()
    private var prefs: SharedPreferences? = null
    private var profile = 1

    val BANNER_SECONDS = listOf(8, 15, 30)
    val SONG_MINUTES = listOf(2, 5, 10, 0)
    val TRANSPARENCY = (0..100 step 10).toList()

    fun init(context: Context) {
        val saved = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        prefs = saved
        // Whoever used the app last, until the profile is known.
        profile = saved.getInt("profile", 1)
        _state.value = read(saved)
    }

    /** Shows the choices of the profile that is in use now. */
    @Synchronized
    fun useProfile(id: Int) {
        if (id == profile) return
        profile = id
        val saved = prefs ?: return
        saved.edit().putInt("profile", id).apply()
        _state.value = read(saved)
    }

    private fun own(name: String) = "$name@$profile"

    /** The profile's own value, or the one from before they were kept for each profile. */
    private fun SharedPreferences.name(name: String) = own(name).takeIf { contains(it) } ?: name

    /** Changes the choices and saves them. */
    @Synchronized
    fun update(change: (LauncherState) -> LauncherState) {
        val before = _state.value
        val after = change(before)
        if (after == before) return
        _state.value = after
        prefs?.let { write(it, after) }
    }

    private fun read(p: SharedPreferences): LauncherState {
        val base = LauncherState()
        return LauncherState(
            newHome = p.getBoolean(own("new_home"), base.newHome),
            useAsHome = p.getBoolean("use_as_home", base.useAsHome),
            homeWorkedBefore = p.getBoolean("home_worked", false),
            openOnBoot = p.getBoolean("open_on_boot", base.openOnBoot),
            showApps = p.getBoolean("show_apps", base.showApps),
            homeApps = p.getString("home_apps", null)?.let(::splitLines),
            liveLook = enumOr(p.getString("live_look", null), base.liveLook),
            rotatingBanner = p.getBoolean("rotating_banner", base.rotatingBanner),
            bannerSources = p.getString("banner_sources", null)?.let { text ->
                splitLines(text).mapNotNull { name -> BannerSource.entries.find { it.name == name } }.toSet()
            }?.takeIf { it.isNotEmpty() } ?: base.bannerSources,
            bannerSeconds = p.getInt("banner_seconds", base.bannerSeconds).takeIf { it in BANNER_SECONDS } ?: base.bannerSeconds,
            collapseBar = p.getBoolean("collapse_bar", base.collapseBar),
            sideMenu = p.getBoolean("side_menu", base.sideMenu),
            fullHighlight = p.getBoolean("full_highlight", base.fullHighlight),
            buttonTransparency = p.getInt("button_transparency", base.buttonTransparency).coerceIn(0, 100),
            buttonBorder = p.getBoolean("button_border", base.buttonBorder),
            weather = p.getBoolean("weather", base.weather),
            nowPlaying = p.getBoolean("now_playing", base.nowPlaying),
            songMinutes = p.getInt("song_minutes", base.songMinutes).takeIf { it in SONG_MINUTES } ?: base.songMinutes,
            city = p.getString("city", null)?.let(::parseCity),
            fahrenheit = p.getBoolean("fahrenheit", java.util.Locale.getDefault().country in FAHRENHEIT_COUNTRIES),
            shortcuts = p.getBoolean("shortcuts", base.shortcuts),
            rowOrder = splitLines(p.getString(p.name("row_order"), null)),
            hiddenRows = splitLines(p.getString(p.name("hidden_rows"), null)).toSet(),
            knownRows = splitLines(p.getString(p.name("known_rows"), null)).mapNotNull { line ->
                val tab = line.indexOf('\t')
                if (tab <= 0) null else line.substring(0, tab) to line.substring(tab + 1)
            },
            hadChannels = p.getBoolean(p.name("had_channels"), false)
        )
    }

    private fun write(p: SharedPreferences, s: LauncherState) {
        p.edit().apply {
            putBoolean(own("new_home"), s.newHome)
            putBoolean(own("had_channels"), s.hadChannels)
            putBoolean("use_as_home", s.useAsHome)
            putBoolean("home_worked", s.homeWorkedBefore)
            putBoolean("open_on_boot", s.openOnBoot)
            putBoolean("show_apps", s.showApps)
            if (s.homeApps == null) remove("home_apps") else putString("home_apps", s.homeApps.joinToString("\n"))
            putString("live_look", s.liveLook.name)
            putBoolean("rotating_banner", s.rotatingBanner)
            putString("banner_sources", s.bannerSources.joinToString("\n") { it.name })
            putInt("banner_seconds", s.bannerSeconds)
            putBoolean("collapse_bar", s.collapseBar)
            putBoolean("side_menu", s.sideMenu)
            putBoolean("full_highlight", s.fullHighlight)
            putInt("button_transparency", s.buttonTransparency)
            putBoolean("button_border", s.buttonBorder)
            remove("glass")
            putBoolean("weather", s.weather)
            putBoolean("now_playing", s.nowPlaying)
            putInt("song_minutes", s.songMinutes)
            if (s.city == null) remove("city") else putString("city", cityText(s.city))
            putBoolean("fahrenheit", s.fahrenheit)
            putBoolean("shortcuts", s.shortcuts)
            putString(own("row_order"), s.rowOrder.joinToString("\n"))
            putString(own("hidden_rows"), s.hiddenRows.joinToString("\n"))
            putString(own("known_rows"), s.knownRows.joinToString("\n") { (key, title) -> key + "\t" + title.replace('\n', ' ') })
        }.apply()
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        enumValues<T>().find { it.name == name } ?: fallback

    private fun splitLines(text: String?): List<String> = text.orEmpty().split('\n').filter { it.isNotBlank() }

    internal fun cityText(city: WeatherCity): String = "${city.latitude}|${city.longitude}|${city.name}"

    internal fun parseCity(text: String): WeatherCity? {
        val parts = text.split('|', limit = 3)
        val lat = parts.getOrNull(0)?.toDoubleOrNull() ?: return null
        val lon = parts.getOrNull(1)?.toDoubleOrNull() ?: return null
        val name = parts.getOrNull(2)?.takeIf { it.isNotBlank() } ?: return null
        return WeatherCity(name, lat, lon)
    }

    private val FAHRENHEIT_COUNTRIES = setOf("US", "BS", "BZ", "KY", "PW", "FM", "MH", "LR")
}
