package com.luni.mediacenter

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

data class WxDay(val label: String, val code: Int, val hi: Double, val lo: Double, val rain: Int)
data class Wx(
    val temp: Double, val feels: Double, val code: Int, val wind: Double, val humidity: Int, val isDay: Boolean,
    val sunrise: String, val sunset: String, val days: List<WxDay>, val unit: String
)
data class Place(val name: String, val lat: Double, val lon: Double)

/** (glyph, description) for an Open-Meteo / WMO weather code. */
fun wxLook(code: Int, day: Boolean = true): Pair<String, String> = when (code) {
    0 -> (if (day) "☀️" else "🌙") to "Clear"
    1 -> (if (day) "🌤️" else "🌙") to "Mostly clear"
    2 -> "⛅" to "Partly cloudy"
    3 -> "☁️" to "Overcast"
    45, 48 -> "🌫️" to "Fog"
    51, 53, 55, 56, 57 -> "🌦️" to "Drizzle"
    61, 63, 65, 66, 67 -> "🌧️" to "Rain"
    71, 73, 75, 77 -> "❄️" to "Snow"
    80, 81, 82 -> "🌧️" to "Showers"
    85, 86 -> "🌨️" to "Snow showers"
    95, 96, 99 -> "⛈️" to "Thunderstorm"
    else -> "🌡️" to "Weather"
}

private fun clock(iso: String): String = runCatching {
    LocalTime.parse(iso.substringAfter('T')).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
}.getOrDefault("")

suspend fun fetchWeather(lat: String, lon: String, unit: String): Wx = withContext(Dispatchers.IO) {
    val f = unit != "C"
    val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
        "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m,relative_humidity_2m,is_day" +
        "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset" +
        "&temperature_unit=${if (f) "fahrenheit" else "celsius"}&wind_speed_unit=${if (f) "mph" else "kmh"}" +
        "&timezone=auto&forecast_days=5"
    val o = JSONObject(httpGet(url))
    val c = o.getJSONObject("current")
    val d = o.getJSONObject("daily")
    val times = d.getJSONArray("time")
    val days = (0 until times.length()).map { i ->
        WxDay(
            label = if (i == 0) "Today" else runCatching {
                LocalDate.parse(times.getString(i)).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
            }.getOrDefault("?"),
            code = d.getJSONArray("weather_code").optInt(i),
            hi = d.getJSONArray("temperature_2m_max").optDouble(i),
            lo = d.getJSONArray("temperature_2m_min").optDouble(i),
            rain = d.getJSONArray("precipitation_probability_max").optInt(i)
        )
    }
    Wx(
        temp = c.getDouble("temperature_2m"), feels = c.optDouble("apparent_temperature"),
        code = c.optInt("weather_code"), wind = c.optDouble("wind_speed_10m"),
        humidity = c.optInt("relative_humidity_2m"), isDay = c.optInt("is_day", 1) == 1,
        sunrise = clock(d.getJSONArray("sunrise").optString(0)), sunset = clock(d.getJSONArray("sunset").optString(0)),
        days = days, unit = if (f) "F" else "C"
    )
}

suspend fun geocode(query: String): List<Place> = withContext(Dispatchers.IO) {
    val o = JSONObject(httpGet("https://geocoding-api.open-meteo.com/v1/search?count=6&language=en&name=${URLEncoder.encode(query, "UTF-8")}"))
    val r = o.optJSONArray("results") ?: return@withContext emptyList()
    (0 until r.length()).map { i ->
        val p = r.getJSONObject(i)
        val label = listOf(p.optString("name"), p.optString("admin1"), p.optString("country_code"))
            .filter { it.isNotBlank() }.joinToString(", ")
        Place(label, p.getDouble("latitude"), p.getDouble("longitude"))
    }
}
