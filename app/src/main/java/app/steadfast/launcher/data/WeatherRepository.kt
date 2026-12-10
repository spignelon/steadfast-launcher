package app.steadfast.launcher.data

import app.steadfast.launcher.model.GeoPlace
import app.steadfast.launcher.model.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Open-Meteo client (no API key). Network work happens on Dispatchers.IO. */
class WeatherRepository {
    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            c.setRequestProperty("User-Agent", "SteadfastLauncher")
            c.setRequestProperty("Accept", "application/json")
            if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Fetches the current weather and, best effort, air quality. Throws on network failure. */
    suspend fun fetch(lat: Double, lon: Double, place: String, now: Long): WeatherSnapshot = withContext(Dispatchers.IO) {
        val base = WeatherSnapshot(place = place, lat = lat, lon = lon, fetchedAt = now)
        val coords = "latitude=$lat&longitude=$lon"
        val forecast = get(
            "https://api.open-meteo.com/v1/forecast?$coords&current=temperature_2m,weather_code,is_day" +
                "&daily=temperature_2m_max,temperature_2m_min&forecast_days=1&timezone=auto",
        )
        val snap = WeatherParsing.forecast(forecast, base) ?: throw java.io.IOException("Unexpected weather response")
        // Air quality is a separate service and absent in some regions; never fail the whole refresh over it.
        runCatching {
            WeatherParsing.air(get("https://air-quality-api.open-meteo.com/v1/air-quality?$coords&current=us_aqi,european_aqi,pm2_5&timezone=auto"), snap)
        }.getOrDefault(snap)
    }

    suspend fun search(query: String): List<GeoPlace> = withContext(Dispatchers.IO) {
        val name = query.trim()
        if (name.length < 2) return@withContext emptyList()
        WeatherParsing.geocoding(get("https://geocoding-api.open-meteo.com/v1/search?name=${q(name)}&count=6&language=en&format=json"))
    }
}
