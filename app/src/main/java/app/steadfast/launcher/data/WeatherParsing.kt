package app.steadfast.launcher.data

import app.steadfast.launcher.model.AqiScale
import app.steadfast.launcher.model.GeoPlace
import app.steadfast.launcher.model.WeatherSnapshot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.roundToInt

/** Pure parsing and wording for Open-Meteo responses. No Android or network types, so it is unit tested. */
object WeatherParsing {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull
    private fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.let { it.intOrNull ?: it.doubleOrNull?.roundToInt() }
    private fun JsonElement?.first(): JsonElement? = (this as? JsonArray)?.firstOrNull()

    /** Returns null when the payload has no usable current reading. */
    fun forecast(body: String, base: WeatherSnapshot): WeatherSnapshot? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val cur = root["current"].obj() ?: return null
        val temp = cur["temperature_2m"].num() ?: return null
        val daily = root["daily"].obj()
        return base.copy(
            tempC = temp,
            code = cur["weather_code"].int(),
            isDay = cur["is_day"].int() != 0,
            highC = daily?.get("temperature_2m_max").first().num(),
            lowC = daily?.get("temperature_2m_min").first().num(),
        )
    }

    /** Air quality is optional (not every region is covered), so a bad payload just leaves the fields empty. */
    fun air(body: String, base: WeatherSnapshot): WeatherSnapshot {
        val cur = runCatching { json.parseToJsonElement(body).jsonObject["current"].obj() }.getOrNull() ?: return base
        return base.copy(usAqi = cur["us_aqi"].int(), euAqi = cur["european_aqi"].int(), pm25 = cur["pm2_5"].num())
    }

    fun geocoding(body: String): List<GeoPlace> {
        val results = runCatching { json.parseToJsonElement(body).jsonObject["results"] as? JsonArray }.getOrNull() ?: return emptyList()
        return results.mapNotNull { e ->
            val o = e.obj() ?: return@mapNotNull null
            val name = (o["name"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            val lat = o["latitude"].num() ?: return@mapNotNull null
            val lon = o["longitude"].num() ?: return@mapNotNull null
            val admin = (o["admin1"] as? JsonPrimitive)?.content
            val country = (o["country"] as? JsonPrimitive)?.content
            GeoPlace(name, listOfNotNull(admin?.takeIf { it != name }, country).joinToString(", "), lat, lon)
        }
    }

    // ---- wording ----

    /** WMO weather interpretation codes, as used by Open-Meteo. */
    fun describe(code: Int?): String = when (code) {
        null -> ""
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67 -> "Rain"
        in 71..77 -> "Snow"
        in 80..82 -> "Showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm, hail"
        else -> ""
    }

    fun aqiValue(s: WeatherSnapshot, scale: AqiScale): Int? = if (scale == AqiScale.US) s.usAqi else s.euAqi

    fun aqiCategory(value: Int, scale: AqiScale): String = when (scale) {
        AqiScale.US -> when {
            value <= 50 -> "Good"
            value <= 100 -> "Moderate"
            value <= 150 -> "Unhealthy for sensitive groups"
            value <= 200 -> "Unhealthy"
            value <= 300 -> "Very unhealthy"
            else -> "Hazardous"
        }
        AqiScale.EU -> when {
            value <= 20 -> "Good"
            value <= 40 -> "Fair"
            value <= 60 -> "Moderate"
            value <= 80 -> "Poor"
            value <= 100 -> "Very poor"
            else -> "Extremely poor"
        }
    }

    /** A shorter category for the one-line home display. */
    fun aqiShort(value: Int, scale: AqiScale): String = aqiCategory(value, scale).let { if (it == "Unhealthy for sensitive groups") "Sensitive" else it }

    fun temp(c: Double?, fahrenheit: Boolean): String {
        if (c == null) return "--"
        val v = if (fahrenheit) c * 9 / 5 + 32 else c
        return "${v.roundToInt()}°"
    }

    /** "18° Partly cloudy · AQI 42 Good" */
    fun summary(s: WeatherSnapshot, fahrenheit: Boolean, scale: AqiScale): String {
        val parts = ArrayList<String>(2)
        val t = temp(s.tempC, fahrenheit)
        val d = describe(s.code)
        if (s.tempC != null) parts += if (d.isEmpty()) t else "$t $d"
        aqiValue(s, scale)?.let { parts += "AQI $it ${aqiShort(it, scale)}" }
        return parts.joinToString(" · ")
    }
}
