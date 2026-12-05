package com.luni.mediacenter

import android.util.Xml
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URLEncoder

data class Podcast(val name: String, val artist: String, val art: String?, val feed: String)
data class Episode(val title: String, val date: String, val url: String, val dur: String)

/** Podcast directory search via Apple's free iTunes Search API (no key needed). */
suspend fun searchPodcasts(q: String): List<Podcast> = withContext(Dispatchers.IO) {
    val o = JSONObject(httpGet("https://itunes.apple.com/search?media=podcast&limit=25&term=${URLEncoder.encode(q, "UTF-8")}"))
    val r = o.optJSONArray("results") ?: return@withContext emptyList()
    (0 until r.length()).mapNotNull { i ->
        val p = r.getJSONObject(i)
        val feed = p.optString("feedUrl")
        if (feed.isBlank()) null
        else Podcast(p.optString("collectionName"), p.optString("artistName"), p.optString("artworkUrl100").takeIf { it.startsWith("http") }, feed)
    }
}

/** Reads a podcast RSS feed and returns its playable episodes (newest first as published). */
suspend fun loadEpisodes(feed: String): List<Episode> = withContext(Dispatchers.IO) {
    val parser = Xml.newPullParser()
    parser.setInput(StringReader(httpGet(feed)))
    val out = ArrayList<Episode>()
    var inItem = false
    var title = ""; var date = ""; var url = ""; var dur = ""
    var ev = parser.eventType
    while (ev != XmlPullParser.END_DOCUMENT && out.size < 60) {
        when (ev) {
            XmlPullParser.START_TAG -> when (parser.name) {
                "item" -> { inItem = true; title = ""; date = ""; url = ""; dur = "" }
                "title" -> if (inItem) title = runCatching { parser.nextText() }.getOrDefault("")
                "pubDate" -> if (inItem) date = runCatching { parser.nextText() }.getOrDefault("").substringBeforeLast(' ').substringAfter(", ")
                "itunes:duration" -> if (inItem) dur = runCatching { parser.nextText() }.getOrDefault("")
                "enclosure" -> if (inItem) url = parser.getAttributeValue(null, "url").orEmpty()
            }
            XmlPullParser.END_TAG -> if (parser.name == "item") {
                if (url.startsWith("http")) out += Episode(title.trim(), date.trim(), url, dur.trim())
                inItem = false
            }
        }
        ev = parser.next()
    }
    out
}

private val PODCAST_CHIPS = listOf("news", "comedy", "true crime", "technology", "science", "history", "gaming", "music", "business", "health")

@Composable
fun PodcastsScreen(modifier: Modifier = Modifier, onPlay: (Playable) -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var term by remember { mutableStateOf("news") }
    var shows by remember { mutableStateOf<List<Podcast>>(emptyList()) }
    var open by remember { mutableStateOf<Podcast?>(null) }
    var episodes by remember { mutableStateOf<List<Episode>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(term) {
        loading = true; error = null
        try { shows = searchPodcasts(term) } catch (e: Exception) { shows = emptyList(); error = "couldn't load podcasts (${e.message})" }
        loading = false
    }
    LaunchedEffect(open) {
        val p = open ?: return@LaunchedEffect
        loading = true; error = null; episodes = emptyList()
        try { episodes = loadEpisodes(p.feed) } catch (e: Exception) { error = "couldn't read this feed (${e.message})" }
        loading = false
    }

    Column(modifier) {
        if (open == null) {
            LField(query, "search podcasts...", { query = it }, { if (query.isNotBlank()) term = query.trim() })
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PODCAST_CHIPS.forEach { c -> LChip(c.uppercase(), selected = term == c) { term = c; query = "" } }
            }
            Spacer(Modifier.height(10.dp))
        } else {
            val p = open!!
            Row(verticalAlignment = Alignment.CenterVertically) {
                LChip("← BACK") { open = null; error = null }
                Spacer(Modifier.width(10.dp))
                Text(p.name, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(10.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> CircularProgressIndicator(color = Green, modifier = Modifier.align(Alignment.Center))
                error != null -> Text(error!!, color = Warn, fontFamily = Mono, fontSize = 12.sp)
                open == null -> if (shows.isEmpty()) Text("no shows found.", color = Muted, fontFamily = Mono, fontSize = 12.sp)
                else LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shows) { p ->
                        Row(
                            Modifier.fillMaxWidth().clip(rad(10)).background(Panel).border(1.dp, Border, rad(10))
                                .clickable { open = p }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.width(56.dp).height(56.dp).clip(rad(8)).background(PanelHi)) {
                                if (p.art != null) AsyncImage(p.art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(p.artist, color = Muted, fontFamily = Mono, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("›", color = Muted, fontSize = 22.sp)
                        }
                    }
                }
                else -> if (episodes.isEmpty()) Text("no playable episodes in this feed.", color = Muted, fontFamily = Mono, fontSize = 12.sp)
                else LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(episodes) { e ->
                        Column(Modifier.fillMaxWidth().clip(rad(10)).background(Panel).border(1.dp, Border, rad(10)).padding(10.dp)) {
                            Text(e.title, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(listOf(e.date, e.dur).filter { it.isNotEmpty() }.joinToString("  •  "), color = Muted, fontFamily = Mono, fontSize = 10.sp)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LChip("▶ PLAY", selected = true) { onPlay(Playable(e.title, e.url, "STREAM")) }
                                LChip("↓ DOWNLOAD") { Dvr.start(ctx, e.title, e.url, DlMode.AUDIO); toast(ctx, "added to LIBRARY") }
                                LChip("🔖") { Saved.add("saved", Playable(e.title, e.url, "STREAM")); toast(ctx, "saved") }
                            }
                        }
                    }
                }
            }
        }
    }
}
