package com.luni.mediacenter

import android.content.Context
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import java.io.File

data class Channel(val name: String, val group: String, val logo: String?, val url: String)

private val GROUP_RE = Regex("group-title=\"([^\"]*)\"")
private val LOGO_RE = Regex("tvg-logo=\"([^\"]*)\"")

fun parseM3u(text: String): List<Channel> {
    val out = ArrayList<Channel>()
    var name = ""; var group = ""; var logo: String? = null
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        when {
            line.startsWith("#EXTINF") -> {
                val cut = line.lastIndexOf("\",")
                name = (if (cut >= 0) line.substring(cut + 2) else line.substringAfterLast(",", "")).trim()
                group = GROUP_RE.find(line)?.groupValues?.get(1).orEmpty()
                logo = LOGO_RE.find(line)?.groupValues?.get(1)?.takeIf { it.startsWith("http") }
            }
            line.isEmpty() || line.startsWith("#") -> {}
            else -> {
                if (line.startsWith("http")) out += Channel(name.ifEmpty { line.substringAfterLast('/') }, group, logo, line)
                name = ""; group = ""; logo = null
            }
        }
    }
    return out
}

// ───────────────────────── playlist presets + cache ─────────────────────────

const val IPTV_ALL = "https://iptv-org.github.io/iptv/index.m3u"
private const val IPTV_BASE = "https://iptv-org.github.io/iptv"

private data class Preset(val label: String, val url: String)

private val PRESETS = listOf(
    Preset("ALL CHANNELS", IPTV_ALL),
    Preset("USA", "$IPTV_BASE/countries/us.m3u"),
    Preset("ENGLISH", "$IPTV_BASE/languages/eng.m3u"),
    Preset("NEWS", "$IPTV_BASE/categories/news.m3u"),
    Preset("SPORTS", "$IPTV_BASE/categories/sports.m3u"),
    Preset("MOVIES", "$IPTV_BASE/categories/movies.m3u"),
    Preset("MUSIC", "$IPTV_BASE/categories/music.m3u"),
    Preset("KIDS", "$IPTV_BASE/categories/kids.m3u"),
    Preset("ANIMATION", "$IPTV_BASE/categories/animation.m3u"),
    Preset("DOCUMENTARY", "$IPTV_BASE/categories/documentary.m3u")
)

private const val CACHE_MS = 6 * 60 * 60 * 1000L

private fun cacheFile(ctx: Context, url: String) = File(ctx.cacheDir, "iptv_${url.hashCode().toUInt()}.m3u")

fun clearIptvCache(ctx: Context) {
    ctx.cacheDir.listFiles { f -> f.name.startsWith("iptv_") }?.forEach { it.delete() }
}

/** Loads a playlist, using a copy cached on the phone for 6 hours (index.m3u is several MB). */
private suspend fun loadPlaylist(ctx: Context, url: String, force: Boolean): List<Channel> =
    withContext(Dispatchers.IO) {
        val f = cacheFile(ctx, url)
        val fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < CACHE_MS
        if (!force && fresh) return@withContext parseM3u(f.readText())
        try {
            val text = httpGet(url)
            runCatching { f.writeText(text) }
            parseM3u(text)
        } catch (e: Exception) {
            if (f.exists()) parseM3u(f.readText()) else throw e   // offline: fall back to the stale copy
        }
    }

private fun groupsOf(c: Channel) = c.group.split(';').map { it.trim() }.filter { it.isNotEmpty() }

// ───────────────────────── screen ─────────────────────────

@Composable
fun IptvScreen(modifier: Modifier = Modifier, onPlay: (Playable) -> Unit) {
    val ctx = LocalContext.current
    var playlist by remember {
        mutableStateOf(
            Prefs.activePlaylist.ifBlank {
                // carry over a playlist saved by the older version of the app
                ctx.getSharedPreferences("iptv", Context.MODE_PRIVATE).getString("playlist", null) ?: IPTV_ALL
            }
        )
    }
    var saved by remember { mutableStateOf(Prefs.lists) }
    var favs by remember { mutableStateOf(Prefs.favs) }
    var reload by remember { mutableIntStateOf(0) }
    var forceNext by remember { mutableStateOf(false) }
    var channels by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("") }       // "" = everything, "★" = favorites, else a category
    var adding by remember { mutableStateOf(false) }
    var addUrl by remember { mutableStateOf("") }

    LaunchedEffect(playlist, reload) {
        loading = true; error = null; group = ""
        val force = forceNext; forceNext = false
        try {
            channels = loadPlaylist(ctx, playlist, force)
            if (channels.isEmpty()) error = "that playlist has no channels in it."
        } catch (e: Exception) {
            channels = emptyList()
            error = "couldn't load the playlist (${e.message})."
        }
        loading = false
    }

    fun select(url: String) { playlist = url; Prefs.activePlaylist = url; filter = "" }
    fun saveList(url: String) {
        val u = url.trim()
        if (!u.startsWith("http")) { error = "paste a full playlist link starting with http."; return }
        if (saved.none { it.second == u }) {
            val name = u.substringAfterLast('/').substringBefore('?').substringBeforeLast('.').take(14).ifBlank { "LIST" }.uppercase()
            saved = saved + (name to u); Prefs.lists = saved
        }
        select(u); adding = false; addUrl = ""
    }

    val groups = remember(channels) {
        channels.flatMap { groupsOf(it) }.groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }.take(40).map { it.key }
    }
    val shown = remember(channels, filter, group, favs) {
        val q = filter.trim()
        channels.filter { c ->
            (q.isEmpty() || c.name.contains(q, true) || c.group.contains(q, true)) &&
                when (group) { "" -> true; "★" -> c.url in favs; else -> group in groupsOf(c) }
        }
    }

    Column(modifier) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PRESETS.forEach { p -> LChip(p.label, selected = playlist == p.url) { select(p.url) } }
            saved.forEach { (name, url) -> LChip(name, selected = playlist == url) { select(url) } }
            LChip("+ ADD LIST", selected = adding) { adding = !adding }
        }
        if (adding) {
            Spacer(Modifier.height(8.dp))
            LField(addUrl, "https://.../playlist.m3u", { addUrl = it }, { saveList(addUrl) })
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LChip("SAVE & LOAD", selected = true) { saveList(addUrl) }
                LChip("CANCEL") { adding = false }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LChip("↻ REFRESH") { forceNext = true; reload++ }
            if (saved.any { it.second == playlist }) LChip("REMOVE LIST", tint = Warn) {
                saved = saved.filterNot { it.second == playlist }; Prefs.lists = saved; select(IPTV_ALL)
            }
            Text(if (loading) "loading…" else "${shown.size} / ${channels.size} channels", color = Muted, fontFamily = Mono, fontSize = 11.sp)
        }
        Spacer(Modifier.height(8.dp))
        LField(filter, "filter channels...", { filter = it }, {})
        if (groups.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LChip("ALL", selected = group == "") { group = "" }
                LChip("★ FAVS", selected = group == "★") { group = "★" }
                groups.forEach { g -> LChip(g.uppercase(), selected = group == g) { group = g } }
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> CircularProgressIndicator(color = Green, modifier = Modifier.align(Alignment.Center))
                error != null -> Text(error!!, color = Warn, fontFamily = Mono, fontSize = 12.sp)
                shown.isEmpty() -> Text(if (group == "★") "no favorites yet. tap ☆ on a channel." else "no channels match.",
                    color = Muted, fontFamily = Mono, fontSize = 12.sp)
                else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shown) { ch ->
                        ChannelRow(
                            ch, ch.url in favs,
                            onFav = { favs = if (ch.url in favs) favs - ch.url else favs + ch.url; Prefs.favs = favs; Prefs.put("favname:${ch.url.hashCode()}", ch.name) },
                            onRec = { Dvr.start(ctx, ch.name, ch.url, DlMode.RECORD); toast(ctx, "recording ${ch.name}") },
                            onClick = { onPlay(Playable(ch.name, ch.url, "STREAM")) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(ch: Channel, fav: Boolean, onFav: () -> Unit, onRec: () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Panel)
            .border(1.dp, Border, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(48.dp).height(48.dp).clip(RoundedCornerShape(6.dp)).background(PanelHi)) {
            if (ch.logo != null) AsyncImage(ch.logo, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(ch.name, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (ch.group.isNotEmpty()) Text(ch.group, color = Muted, fontFamily = Mono, fontSize = 11.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (fav) "★" else "☆", color = if (fav) Green else Muted, fontSize = 20.sp,
            modifier = Modifier.clickable { onFav() }.padding(horizontal = 8.dp, vertical = 4.dp))
        Text("●", color = Rec, fontSize = 20.sp,
            modifier = Modifier.clickable { onRec() }.padding(horizontal = 8.dp, vertical = 4.dp))
        Text("▶", color = Green, fontSize = 16.sp, modifier = Modifier.padding(start = 4.dp))
    }
}
