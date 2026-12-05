package com.luni.mediacenter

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
import androidx.compose.runtime.collectAsState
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
import org.json.JSONArray
import java.net.URLEncoder

data class Station(val name: String, val url: String, val logo: String?, val info: String)

private val RADIO_HOSTS = listOf("https://de1.api.radio-browser.info", "https://nl1.api.radio-browser.info", "https://at1.api.radio-browser.info")

/** Stations from the community radio-browser.info directory (no key). byTag = true searches genres instead of names. */
suspend fun searchStations(q: String, byTag: Boolean): List<Station> = withContext(Dispatchers.IO) {
    val param = if (byTag) "tag" else "name"
    val path = "/json/stations/search?$param=${URLEncoder.encode(q, "UTF-8")}&limit=40&hidebroken=true&order=clickcount&reverse=true"
    var last: Exception? = null
    for (h in RADIO_HOSTS) {
        try {
            val a = JSONArray(httpGet(h + path))
            return@withContext (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                val u = o.optString("url_resolved").ifBlank { o.optString("url") }
                if (!u.startsWith("http")) null
                else Station(
                    o.optString("name").trim().ifBlank { "Station" }, u,
                    o.optString("favicon").takeIf { it.startsWith("http") },
                    listOf(o.optString("country"), o.optString("codec"), o.optInt("bitrate").takeIf { it > 0 }?.let { "${it}k" })
                        .filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")
                )
            }
        } catch (e: Exception) { last = e }
    }
    throw last ?: IllegalStateException("radio directory unavailable")
}

private val GENRES = listOf("lofi", "jazz", "rock", "pop", "classical", "electronic", "hip hop", "country", "news", "talk", "90s", "ambient")

@Composable
fun RadioScreen(modifier: Modifier = Modifier, onPlay: (Playable) -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var term by remember { mutableStateOf("lofi") }
    var byTag by remember { mutableStateOf(true) }
    var list by remember { mutableStateOf<List<Station>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(term, byTag) {
        loading = true; error = null
        try { list = searchStations(term, byTag) } catch (e: Exception) { list = emptyList(); error = "couldn't load stations (${e.message})" }
        loading = false
    }

    val now by RadioPlayer.state.collectAsState()
    Column(modifier) {
        NowPlayingPanel()
        if (now.station != null) Spacer(Modifier.height(10.dp))
        LField(query, "search stations by name...", { query = it }, { if (query.isNotBlank()) { term = query.trim(); byTag = false } })
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GENRES.forEach { g -> LChip(g.uppercase(), selected = byTag && term == g) { term = g; byTag = true; query = "" } }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> CircularProgressIndicator(color = Green, modifier = Modifier.align(Alignment.Center))
                error != null -> Text(error!!, color = Warn, fontFamily = Mono, fontSize = 12.sp)
                list.isEmpty() -> Text("no stations found.", color = Muted, fontFamily = Mono, fontSize = 12.sp)
                else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list) { st ->
                        Row(
                            Modifier.fillMaxWidth().clip(rad(10)).background(Panel)
                                .border(1.dp, if (now.station?.url == st.url) Green else Border, rad(10))
                                .clickable { RadioPlayer.play(ctx, st) }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.width(44.dp).height(44.dp).clip(rad(8)).background(PanelHi), contentAlignment = Alignment.Center) {
                                if (st.logo != null) AsyncImage(st.logo, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                                else Text("📻", fontSize = 20.sp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(st.name, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (st.info.isNotEmpty()) Text(st.info, color = Muted, fontFamily = Mono, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("🔖", fontSize = 18.sp, modifier = Modifier.clickable {
                                Saved.add("saved", Playable(st.name, st.url, "STREAM")); toast(ctx, "saved")
                            }.padding(horizontal = 8.dp, vertical = 4.dp))
                            Text("●", color = Rec, fontSize = 20.sp, modifier = Modifier.clickable {
                                Dvr.start(ctx, st.name, st.url, DlMode.RECORD); toast(ctx, "recording ${st.name}")
                            }.padding(horizontal = 8.dp, vertical = 4.dp))
                            Text("▶", color = Green, fontSize = 16.sp, modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
            }
        }
    }
}
