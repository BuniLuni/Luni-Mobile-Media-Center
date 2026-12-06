package com.luni.mediacenter

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class MediaResult(
    val kind: String,
    val title: String,
    val subtitle: String,
    val url: String,
    val thumb: String? = null
)

private const val UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/124.0 Safari/537.36"

internal fun httpGet(url: String, youtube: Boolean = false): String {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        if (youtube) c.setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI")
        if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

// ---------- YouTube (no API key: reads the public results page) ----------

private fun JSONObject.text(key: String): String {
    val o = optJSONObject(key) ?: return ""
    o.optString("simpleText").takeIf { it.isNotEmpty() }?.let { return it }
    val runs = o.optJSONArray("runs") ?: return ""
    return buildString { for (i in 0 until runs.length()) append(runs.getJSONObject(i).optString("text")) }
}

private fun collectVideos(node: Any?, out: MutableList<JSONObject>) {
    when (node) {
        is JSONObject -> {
            node.optJSONObject("videoRenderer")?.let { out += it }
            for (k in node.keys()) collectVideos(node.opt(k), out)
        }
        is JSONArray -> for (i in 0 until node.length()) collectVideos(node.opt(i), out)
    }
}

private suspend fun scrapeYouTube(query: String, kind: String): List<MediaResult> =
    withContext(Dispatchers.IO) {
        val html = httpGet("https://www.youtube.com/results?hl=en&search_query=${enc(query)}", youtube = true)
        val marker = "var ytInitialData = "
        val start = html.indexOf(marker)
        if (start < 0) error("YouTube returned an unexpected page")
        val end = html.indexOf(";</script>", start).let { if (it < 0) html.length else it }
        val data = JSONObject(JSONTokener(html.substring(start + marker.length, end)))
        val videos = mutableListOf<JSONObject>()
        collectVideos(data, videos)
        videos.mapNotNull { v ->
            val id = v.optString("videoId").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val meta = listOf(v.text("ownerText"), v.text("lengthText"), v.text("shortViewCountText"))
                .filter { it.isNotEmpty() }.joinToString("  •  ")
            MediaResult(
                kind = kind,
                title = v.text("title"),
                subtitle = meta,
                url = "https://www.youtube.com/watch?v=$id",
                thumb = "https://i.ytimg.com/vi/$id/mqdefault.jpg"
            )
        }.take(25).also { if (it.isEmpty()) error("no videos found in page") }
    }

private fun pipedSearch(query: String, kind: String): List<MediaResult> {
    var last: Exception? = null
    for (host in listOf("https://pipedapi.kavin.rocks", "https://api.piped.private.coffee")) {
        try {
            val items = JSONObject(httpGet("$host/search?q=${enc(query)}&filter=videos")).getJSONArray("items")
            val out = mutableListOf<MediaResult>()
            for (i in 0 until items.length()) {
                val o = items.getJSONObject(i)
                val id = o.optString("url").substringAfter("v=", "")
                if (id.isEmpty()) continue
                val dur = o.optLong("duration", -1)
                val time = if (dur > 0) "%d:%02d".format(dur / 60, dur % 60) else ""
                out += MediaResult(
                    kind, o.optString("title"),
                    listOf(o.optString("uploaderName"), time).filter { it.isNotEmpty() }.joinToString("  \u2022  "),
                    "https://www.youtube.com/watch?v=$id", "https://i.ytimg.com/vi/$id/mqdefault.jpg"
                )
            }
            if (out.isNotEmpty()) return out.take(25)
        } catch (e: Exception) {
            last = e
        }
    }
    throw last ?: IllegalStateException("no results")
}

/** YouTube search: reads the public results page, and falls back to Piped if that ever breaks. */
suspend fun searchYouTube(query: String, kind: String = "VIDEO"): List<MediaResult> =
    try {
        scrapeYouTube(query, kind)
    } catch (e: Exception) {
        try {
            withContext(Dispatchers.IO) { pipedSearch(query, kind) }
        } catch (e2: Exception) {
            throw IllegalStateException("YouTube search failed (${e.message}; fallback: ${e2.message})")
        }
    }

// ---------- RSS / Atom / Google News ----------

suspend fun searchNews(query: String): List<MediaResult> =
    fetchFeed(
        "https://news.google.com/rss/search?q=${enc(query)}&hl=en-US&gl=US&ceid=US:en",
        "NEWS"
    )

suspend fun fetchFeed(url: String, kind: String = "RSS"): List<MediaResult> =
    withContext(Dispatchers.IO) {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(httpGet(url)))
        val out = mutableListOf<MediaResult>()
        var title = ""; var link = ""; var date = ""; var source = ""
        var inItem = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "item", "entry" -> { inItem = true; title = ""; link = ""; date = ""; source = "" }
                    "title" -> if (inItem) title = parser.nextText().trim()
                    "link" -> if (inItem) {
                        val href = parser.getAttributeValue(null, "href")
                        val t = parser.nextText().trim()
                        link = href ?: t
                    }
                    "pubDate", "updated", "published" -> if (inItem) date = parser.nextText().trim()
                    "source" -> if (inItem) source = parser.nextText().trim()
                }
                XmlPullParser.END_TAG -> if (parser.name == "item" || parser.name == "entry") {
                    inItem = false
                    if (title.isNotEmpty() && link.isNotEmpty()) {
                        out += MediaResult(
                            kind, title,
                            listOf(source, date.take(22)).filter { it.isNotEmpty() }.joinToString("  •  "),
                            link
                        )
                    }
                }
            }
            event = parser.next()
        }
        out.take(40)
    }

// ---------- YouTube Shorts (short vertical-style clips, found by duration) ----------

private fun durSeconds(t: String): Int =
    t.split(":").mapNotNull { it.trim().toIntOrNull() }.fold(0) { a, b -> a * 60 + b }

/** Items YouTube shows in its Shorts shelves (new and old layouts): (videoId, title). */
private fun collectShortIds(node: Any?, out: MutableList<Pair<String, String>>) {
    when (node) {
        is JSONObject -> {
            node.optJSONObject("reelItemRenderer")?.let { r ->
                val id = r.optString("videoId")
                if (id.isNotEmpty()) out += id to r.text("headline")
            }
            node.optJSONObject("shortsLockupViewModel")?.let { r ->
                val id = r.optJSONObject("onTap")?.optJSONObject("innertubeCommand")
                    ?.optJSONObject("reelWatchEndpoint")?.optString("videoId").orEmpty()
                    .ifEmpty { r.optString("entityId").removePrefix("shorts-shelf-item-") }
                val title = r.optJSONObject("overlayMetadata")?.optJSONObject("primaryText")?.optString("content").orEmpty()
                if (id.length == 11) out += id to title
            }
            for (k in node.keys()) collectShortIds(node.opt(k), out)
        }
        is JSONArray -> for (i in 0 until node.length()) collectShortIds(node.opt(i), out)
    }
}

private fun scrapeShortsPage(url: String): List<MediaResult> {
    val html = httpGet(url, youtube = true)
    val marker = "var ytInitialData = "
    val start = html.indexOf(marker)
    if (start < 0) return emptyList()
    val end = html.indexOf(";</script>", start).let { if (it < 0) html.length else it }
    val data = JSONObject(JSONTokener(html.substring(start + marker.length, end)))
    val videos = mutableListOf<JSONObject>()
    collectVideos(data, videos)
    val fromVideos = videos.mapNotNull { v ->
        val id = v.optString("videoId").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val secs = durSeconds(v.text("lengthText"))
        if (secs !in 1..70) return@mapNotNull null
        MediaResult("SHORT", v.text("title"), v.text("ownerText"), "https://www.youtube.com/watch?v=$id",
            "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    }
    val shelf = mutableListOf<Pair<String, String>>()
    collectShortIds(data, shelf)
    val fromShelf = shelf.map { (id, title) ->
        MediaResult("SHORT", title.ifBlank { "Short" }, "", "https://www.youtube.com/watch?v=$id", "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    }
    return fromVideos + fromShelf
}

/** Clips of a minute or less for the SHORTS feed. */
suspend fun searchShorts(query: String): List<MediaResult> = withContext(Dispatchers.IO) {
    // sp=... is YouTube's "under 4 minutes" filter; we then keep only clips of 70 seconds or less
    var out = runCatching { scrapeShortsPage("https://www.youtube.com/results?hl=en&sp=EgIYAQ%3D%3D&search_query=${enc("$query shorts")}") }
        .getOrDefault(emptyList())
    if (out.size < 5) out = out + runCatching { scrapeShortsPage("https://www.youtube.com/results?hl=en&search_query=${enc("$query #shorts")}") }
        .getOrDefault(emptyList())
    // last resort: NewPipe's search (kept working against YouTube changes), keeping only short clips
    if (out.size < 5) out = out + runCatching { Yt.searchShortClips("$query #shorts") }.getOrDefault(emptyList())
    out.distinctBy { it.url }
}
