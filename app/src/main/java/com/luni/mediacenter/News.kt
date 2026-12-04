package com.luni.mediacenter

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URLEncoder

private data class NewsTopic(val id: String, val label: String)

private const val GN = "hl=en-US&gl=US&ceid=US:en"

private val TOPICS = listOf(
    NewsTopic("TOP", "TOP STORIES"), NewsTopic("LOCAL", "LOCAL"), NewsTopic("US", "U.S."),
    NewsTopic("WORLD", "WORLD"), NewsTopic("BUSINESS", "BUSINESS"), NewsTopic("TECH", "TECH"),
    NewsTopic("SCIENCE", "SCIENCE"), NewsTopic("HEALTH", "HEALTH"), NewsTopic("SPORTS", "SPORTS"),
    NewsTopic("ENT", "ENTERTAINMENT"), NewsTopic("BBC", "BBC"), NewsTopic("NPR", "NPR"),
    NewsTopic("VERGE", "THE VERGE"), NewsTopic("ARS", "ARS TECHNICA"), NewsTopic("HN", "HACKER NEWS")
)

private fun topicUrl(id: String): String = when (id) {
    "LOCAL" -> "https://news.google.com/rss/search?q=${URLEncoder.encode(Prefs.wxName, "UTF-8")}&$GN"
    "US" -> "https://news.google.com/rss/headlines/section/topic/NATION?$GN"
    "WORLD" -> "https://news.google.com/rss/headlines/section/topic/WORLD?$GN"
    "BUSINESS" -> "https://news.google.com/rss/headlines/section/topic/BUSINESS?$GN"
    "TECH" -> "https://news.google.com/rss/headlines/section/topic/TECHNOLOGY?$GN"
    "SCIENCE" -> "https://news.google.com/rss/headlines/section/topic/SCIENCE?$GN"
    "HEALTH" -> "https://news.google.com/rss/headlines/section/topic/HEALTH?$GN"
    "SPORTS" -> "https://news.google.com/rss/headlines/section/topic/SPORTS?$GN"
    "ENT" -> "https://news.google.com/rss/headlines/section/topic/ENTERTAINMENT?$GN"
    "BBC" -> "https://feeds.bbci.co.uk/news/rss.xml"
    "NPR" -> "https://feeds.npr.org/1001/rss.xml"
    "VERGE" -> "https://www.theverge.com/rss/index.xml"
    "ARS" -> "https://feeds.arstechnica.com/arstechnica/index"
    "HN" -> "https://hnrss.org/frontpage"
    else -> "https://news.google.com/rss?$GN"
}

private val newsCache = HashMap<String, Pair<Long, List<MediaResult>>>()

/** Headlines for a topic id (cached for 10 minutes). */
suspend fun loadNews(id: String, force: Boolean = false): List<MediaResult> {
    val key = if (id == "LOCAL") "LOCAL:${Prefs.wxName}" else id
    newsCache[key]?.let { (t, v) -> if (!force && System.currentTimeMillis() - t < 10 * 60_000) return v }
    val label = TOPICS.firstOrNull { it.id == id }?.label ?: "NEWS"
    val items = fetchFeed(topicUrl(id), label)
    newsCache[key] = System.currentTimeMillis() to items
    return items
}

@Composable
fun NewsScreen(modifier: Modifier = Modifier, onPlay: (Playable) -> Unit) {
    var topic by remember { mutableStateOf(Prefs.newsTopic) }
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var list by remember { mutableStateOf<List<MediaResult>>(emptyList()) }

    LaunchedEffect(topic, submitted, reload) {
        loading = true; error = null
        try {
            list = if (submitted.isNotBlank()) searchNews(submitted.trim()) else loadNews(topic, force = reload > 0)
        } catch (e: Exception) { list = emptyList(); error = e.message ?: "couldn't load headlines" }
        loading = false
    }

    Column(modifier) {
        LField(query, "search the news...", { query = it }, { submitted = query })
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TOPICS.forEach { t ->
                LChip(if (t.id == "LOCAL") "LOCAL · ${Prefs.wxName.substringBefore(',').uppercase()}" else t.label,
                    selected = submitted.isBlank() && topic == t.id) {
                    topic = t.id; Prefs.newsTopic = t.id; submitted = ""; query = ""
                }
            }
            LChip("↻") { reload++ }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> CircularProgressIndicator(color = Green, modifier = Modifier.align(Alignment.Center))
                error != null -> Text(error!!, color = Warn, fontFamily = Mono, fontSize = 12.sp)
                list.isEmpty() -> Text("no stories.", color = Muted, fontFamily = Mono, fontSize = 12.sp)
                else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(list) { ResultCard(it, onPlay) }
                    item { Spacer(Modifier.height(8.dp)) }
                }
            }
        }
    }
}
