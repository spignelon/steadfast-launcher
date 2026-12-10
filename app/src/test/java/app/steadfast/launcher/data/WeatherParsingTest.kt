package app.steadfast.launcher.data

import app.steadfast.launcher.model.AqiScale
import app.steadfast.launcher.model.WeatherSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherParsingTest {
    private val base = WeatherSnapshot(place = "Paris", lat = 48.85, lon = 2.35, fetchedAt = 1L)

    @Test fun parsesForecast() {
        val body = """{"current":{"time":"2026-12-10T10:00","temperature_2m":12.4,"weather_code":2,"is_day":1},
            "daily":{"temperature_2m_max":[14.1],"temperature_2m_min":[6.9]},"extra":true}"""
        val s = WeatherParsing.forecast(body, base)!!
        assertEquals(12.4, s.tempC!!, 0.001)
        assertEquals(2, s.code)
        assertTrue(s.isDay)
        assertEquals(14.1, s.highC!!, 0.001)
        assertEquals(6.9, s.lowC!!, 0.001)
        assertEquals("Paris", s.place)
    }

    @Test fun forecastWithoutCurrentIsRejected() {
        assertNull(WeatherParsing.forecast("""{"daily":{}}""", base))
        assertNull(WeatherParsing.forecast("not json", base))
        assertNull(WeatherParsing.forecast("""{"current":{"temperature_2m":null}}""", base))
    }

    @Test fun nightIsDetected() {
        val s = WeatherParsing.forecast("""{"current":{"temperature_2m":3,"weather_code":0,"is_day":0}}""", base)!!
        assertFalse(s.isDay)
        assertNull(s.highC)
    }

    @Test fun parsesAirQuality() {
        val s = WeatherParsing.air("""{"current":{"us_aqi":42,"european_aqi":31,"pm2_5":8.25}}""", base)
        assertEquals(42, s.usAqi)
        assertEquals(31, s.euAqi)
        assertEquals(8.25, s.pm25!!, 0.001)
    }

    @Test fun airFailureLeavesSnapshotUntouched() {
        assertEquals(base, WeatherParsing.air("garbage", base))
        val s = WeatherParsing.air("""{"current":{"us_aqi":null}}""", base)
        assertNull(s.usAqi)
    }

    @Test fun parsesGeocoding() {
        val body = """{"results":[
            {"name":"Paris","latitude":48.85,"longitude":2.35,"country":"France","admin1":"Île-de-France"},
            {"name":"Paris","latitude":33.66,"longitude":-95.55,"country":"United States","admin1":"Texas"},
            {"name":"Broken"}]}"""
        val list = WeatherParsing.geocoding(body)
        assertEquals(2, list.size)
        assertEquals("Paris, Île-de-France, France", list[0].label)
        assertEquals(-95.55, list[1].lon, 0.001)
    }

    @Test fun geocodingWithNoResultsIsEmpty() {
        assertTrue(WeatherParsing.geocoding("""{"generationtime_ms":0.2}""").isEmpty())
        assertTrue(WeatherParsing.geocoding("oops").isEmpty())
    }

    @Test fun adminSameAsNameIsNotRepeated() {
        val p = WeatherParsing.geocoding("""{"results":[{"name":"Singapore","latitude":1.3,"longitude":103.8,"admin1":"Singapore","country":"Singapore"}]}""").single()
        assertEquals("Singapore, Singapore", p.label)
    }

    @Test fun describesWeatherCodes() {
        assertEquals("Clear", WeatherParsing.describe(0))
        assertEquals("Rain", WeatherParsing.describe(63))
        assertEquals("Snow", WeatherParsing.describe(73))
        assertEquals("Thunderstorm", WeatherParsing.describe(95))
        assertEquals("", WeatherParsing.describe(null))
        assertEquals("", WeatherParsing.describe(12345))
    }

    @Test fun usAqiBoundaries() {
        assertEquals("Good", WeatherParsing.aqiCategory(50, AqiScale.US))
        assertEquals("Moderate", WeatherParsing.aqiCategory(51, AqiScale.US))
        assertEquals("Unhealthy for sensitive groups", WeatherParsing.aqiCategory(150, AqiScale.US))
        assertEquals("Unhealthy", WeatherParsing.aqiCategory(151, AqiScale.US))
        assertEquals("Hazardous", WeatherParsing.aqiCategory(301, AqiScale.US))
    }

    @Test fun euAqiBoundaries() {
        assertEquals("Good", WeatherParsing.aqiCategory(20, AqiScale.EU))
        assertEquals("Fair", WeatherParsing.aqiCategory(21, AqiScale.EU))
        assertEquals("Poor", WeatherParsing.aqiCategory(80, AqiScale.EU))
        assertEquals("Extremely poor", WeatherParsing.aqiCategory(101, AqiScale.EU))
    }

    @Test fun temperatureUnits() {
        assertEquals("20°", WeatherParsing.temp(20.0, false))
        assertEquals("68°", WeatherParsing.temp(20.0, true))
        assertEquals("-4°", WeatherParsing.temp(-4.2, false))
        assertEquals("--", WeatherParsing.temp(null, false))
    }

    @Test fun summaryJoinsWhatIsAvailable() {
        val full = base.copy(tempC = 18.2, code = 2, usAqi = 42, euAqi = 25)
        assertEquals("18° Partly cloudy · AQI 42 Good", WeatherParsing.summary(full, false, AqiScale.US))
        assertEquals("65° Partly cloudy · AQI 25 Fair", WeatherParsing.summary(full, true, AqiScale.EU))
        assertEquals("18° Partly cloudy", WeatherParsing.summary(full.copy(usAqi = null), false, AqiScale.US))
        assertEquals("", WeatherParsing.summary(base, false, AqiScale.US))
        assertNotNull(WeatherParsing.summary(full.copy(code = null), false, AqiScale.US))
    }
}
