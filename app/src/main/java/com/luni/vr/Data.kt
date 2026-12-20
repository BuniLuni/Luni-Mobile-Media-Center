package com.luni.vr

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class Media(
    val title: String,
    val url: String,
    val logo: String? = null,
    val group: String = "",
    val local: Boolean = false
)

private const val SEP = "\u001F"

fun encode(items: List<Media>): String = items.joinToString("\n") {
    listOf(it.title, it.url, it.logo ?: "", it.group, it.local.toString()).joinToString(SEP)
}

fun decode(s: String?): List<Media> = s.orEmpty().lines().mapNotNull { line ->
    val p = line.split(SEP)
    if (p.size < 5) null else Media(p[0], p[1], p[2].ifBlank { null }, p[3], p[4] == "true")
}

private fun attr(line: String, key: String): String? =
    Regex(key + "=\"([^\"]*)\"").find(line)?.groupValues?.get(1)

fun parseM3u(text: String): List<Media> {
    val out = ArrayList<Media>()
    var name: String? = null
    var logo: String? = null
    var group = "Other"
    for (raw in text.lineSequence()) {
        val l = raw.trim()
        if (l.startsWith("#EXTINF")) {
            logo = attr(l, "tvg-logo")?.takeIf { it.isNotBlank() }
            group = attr(l, "group-title")?.takeIf { it.isNotBlank() }?.split(";")?.first() ?: "Other"
            name = l.substringAfterLast(",").trim().ifBlank { attr(l, "tvg-name") ?: "Channel" }
        } else if (l.isNotEmpty() && !l.startsWith("#")) {
            if (name != null) out.add(Media(name, l, logo, group))
            name = null; logo = null; group = "Other"
        }
    }
    return out
}

private val client = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .build()

fun fetchText(url: String): String {
    val req = Request.Builder().url(url).header("User-Agent", "LuniVR/1.0").build()
    client.newCall(req).execute().use { r ->
        if (!r.isSuccessful) error("Server answered ${r.code}")
        return r.body?.string() ?: error("Empty playlist")
    }
}

val PRESETS = listOf(
    "All channels" to "https://iptv-org.github.io/iptv/index.m3u",
    "US channels" to "https://iptv-org.github.io/iptv/countries/us.m3u",
    "News" to "https://iptv-org.github.io/iptv/categories/news.m3u",
    "Movies" to "https://iptv-org.github.io/iptv/categories/movies.m3u"
)

fun httpCall(url: String): okhttp3.Response {
    val req = Request.Builder().url(url).header("User-Agent", "LuniVR/1.0").build()
    val r = client.newCall(req).execute()
    if (!r.isSuccessful) { r.close(); error("Server answered ${r.code}") }
    return r
}

data class Headline(val title: String, val link: String)
data class Weather(val place: String, val temp: Int, val desc: String, val hi: Int, val lo: Int, val wind: Int)

private fun wxDesc(c: Int) = when (c) {
    0 -> "Clear"
    1, 2, 3 -> "Partly cloudy"
    45, 48 -> "Fog"
    in 51..57 -> "Drizzle"
    in 61..67 -> "Rain"
    in 71..77 -> "Snow"
    in 80..82 -> "Showers"
    in 95..99 -> "Thunderstorms"
    else -> "Mixed"
}

fun fetchWeather(place: String, lat: Double, lon: Double): Weather {
    val j = JSONObject(fetchText(
        "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
        "&current=temperature_2m,weather_code,wind_speed_10m&daily=temperature_2m_max,temperature_2m_min" +
        "&temperature_unit=fahrenheit&wind_speed_unit=mph&timezone=auto&forecast_days=1"))
    val c = j.getJSONObject("current")
    val d = j.getJSONObject("daily")
    return Weather(
        place, c.getDouble("temperature_2m").roundToInt(), wxDesc(c.getInt("weather_code")),
        d.getJSONArray("temperature_2m_max").getDouble(0).roundToInt(),
        d.getJSONArray("temperature_2m_min").getDouble(0).roundToInt(),
        c.getDouble("wind_speed_10m").roundToInt()
    )
}

fun geocode(name: String): Triple<String, Double, Double>? {
    val j = JSONObject(fetchText("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + URLEncoder.encode(name, "UTF-8")))
    val r = j.optJSONArray("results") ?: return null
    val o = r.getJSONObject(0)
    val admin = o.optString("admin1")
    return Triple(o.getString("name") + if (admin.isBlank()) "" else ", $admin", o.getDouble("latitude"), o.getDouble("longitude"))
}

private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
    .replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")

fun fetchNews(): List<Headline> {
    val xml = fetchText("https://feeds.npr.org/1001/rss.xml")
    val opt = RegexOption.DOT_MATCHES_ALL
    return xml.split("<item>").drop(1).take(8).mapNotNull { chunk ->
        val t = Regex("<title>(.*?)</title>", opt).find(chunk)?.groupValues?.get(1)
            ?.replace("<![CDATA[", "")?.replace("]]>", "")?.trim()?.let(::unescape)
        val l = Regex("<link>(.*?)</link>", opt).find(chunk)?.groupValues?.get(1)?.trim()
        if (t == null || l == null) null else Headline(t, l)
    }
}
