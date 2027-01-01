package com.nuvio.tv.launcher

import com.nuvio.tv.livetv.data.BackgroundWork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class Sky { CLEAR, CLEAR_NIGHT, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, STORM }

data class WeatherNow(val celsius: Double, val sky: Sky, val city: WeatherCity) {
    fun degrees(fahrenheit: Boolean): Int = Math.round(if (fahrenheit) celsius * 9 / 5 + 32 else celsius).toInt()
}

/**
 * The weather line under the clock, from Open-Meteo (free, no key). It is asked only about the city
 * the viewer picked, and nothing else about them or this TV is sent.
 */
object LauncherWeather {
    // Its own client: the app's shared one notes addresses in reports, and these hold a city.
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()
    }
    @Volatile private var last: Pair<Long, WeatherNow>? = null

    fun cached(city: WeatherCity): WeatherNow? = last?.second?.takeIf { it.city == city }

    /** The weather now, asked for again only once it is [FRESH_MS] old. Null when it can't be reached. */
    suspend fun now(city: WeatherCity): WeatherNow? {
        last?.let { (at, value) -> if (value.city == city && System.currentTimeMillis() - at < FRESH_MS) return value }
        BackgroundWork.awaitIdle()
        val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", city.latitude.toString())
            .addQueryParameter("longitude", city.longitude.toString())
            .addQueryParameter("current", "temperature_2m,weather_code,is_day")
            .build()
        val body = get(url) ?: return cached(city)
        return parseNow(body, city)?.also { last = System.currentTimeMillis() to it }
    }

    /** Places with that name. Null when the search couldn't be made. */
    suspend fun search(name: String, language: String): List<WeatherCity>? {
        if (name.trim().length < 2) return emptyList()
        val url = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("name", name.trim())
            .addQueryParameter("count", "8")
            .addQueryParameter("language", language)
            .build()
        return get(url)?.let(::parseCities)
    }

    private suspend fun get(url: HttpUrl): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use {
                if (it.isSuccessful) JSONObject(it.body.string()) else null
            }
        }.getOrNull()
    }

    internal fun parseNow(json: JSONObject, city: WeatherCity): WeatherNow? {
        val current = json.optJSONObject("current") ?: return null
        val temperature = current.optDouble("temperature_2m").takeUnless { it.isNaN() } ?: return null
        return WeatherNow(temperature, sky(current.optInt("weather_code", 3), current.optInt("is_day", 1) == 1), city)
    }

    internal fun parseCities(json: JSONObject): List<WeatherCity> {
        val results = json.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { index ->
            val r = results.optJSONObject(index) ?: return@mapNotNull null
            val lat = r.optDouble("latitude")
            val lon = r.optDouble("longitude")
            if (lat.isNaN() || lon.isNaN()) return@mapNotNull null
            val name = listOf("name", "admin1", "country").map { r.optString(it) }.filter { it.isNotBlank() }.distinct()
            if (name.isEmpty()) null else WeatherCity(name.joinToString(", "), lat, lon)
        }.distinctBy { it.name }
    }

    /** The WMO weather codes, in the few kinds the line has a picture for. */
    internal fun sky(code: Int, day: Boolean): Sky = when (code) {
        0, 1 -> if (day) Sky.CLEAR else Sky.CLEAR_NIGHT
        2 -> Sky.PARTLY_CLOUDY
        45, 48 -> Sky.FOG
        in 51..57 -> Sky.DRIZZLE
        in 61..67, in 80..82 -> Sky.RAIN
        in 71..77, 85, 86 -> Sky.SNOW
        in 95..99 -> Sky.STORM
        else -> Sky.CLOUDY
    }

    const val FRESH_MS = 20 * 60_000L
}
