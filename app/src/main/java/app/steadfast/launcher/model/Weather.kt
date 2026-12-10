package app.steadfast.launcher.model

import kotlinx.serialization.Serializable

@Serializable enum class WeatherSource { CITY, GPS }
@Serializable enum class AqiScale { US, EU }

/** What the user chose for the weather line. Nothing is fetched until [enabled] and a place is set. */
@Serializable
data class WeatherSettings(
    val enabled: Boolean = false,
    val source: WeatherSource = WeatherSource.CITY,
    val hasPlace: Boolean = false,
    val place: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val fahrenheit: Boolean = false,
    val aqiScale: AqiScale = AqiScale.US,
)

/** The last good reading. Temperatures are stored in Celsius and converted when shown. */
@Serializable
data class WeatherSnapshot(
    val place: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val tempC: Double? = null,
    val highC: Double? = null,
    val lowC: Double? = null,
    val code: Int? = null,
    val isDay: Boolean = true,
    val usAqi: Int? = null,
    val euAqi: Int? = null,
    val pm25: Double? = null,
    val fetchedAt: Long = 0L,
)

/** One result from the city search. */
data class GeoPlace(val name: String, val detail: String, val lat: Double, val lon: Double) {
    val label: String get() = if (detail.isBlank()) name else "$name, $detail"
}
