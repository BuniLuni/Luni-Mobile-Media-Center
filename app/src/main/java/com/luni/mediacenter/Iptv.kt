package com.luni.mediacenter

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Channel(val name: String, val group: String, val logo: String?, val url: String)

private val GROUP_RE = Regex("group-title=\"([^\"]*)\"")
private val LOGO_RE = Regex("tvg-logo=\"([^\"]*)\"")

fun parseM3u(text: String): List<Channel> {
    val out = mutableListOf<Channel>()
    var name = ""; var group = ""; var logo: String? = null
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        when {
            line.startsWith("#EXTINF") -> {
                name = line.substringAfterLast(",", "").trim()
                group = GROUP_RE.find(line)?.groupValues?.get(1).orEmpty()
                logo = LOGO_RE.find(line)?.groupValues?.get(1)?.takeIf { it.startsWith("http") }
            }
            line.isEmpty() || line.startsWith("#") -> {}
            else -> {
                if (line.startsWith("http")) {
                    out += Channel(name.ifEmpty { line.substringAfterLast('/') }, group, logo, line)
                }
                name = ""; group = ""; logo = null
            }
        }
    }
    return out
}

suspend fun loadPlaylist(url: String): List<Channel> =
    withContext(Dispatchers.IO) { parseM3u(httpGet(url)) }

private const val SAMPLE_URL = "https://iptv-org.github.io/iptv/countries/us.m3u"

@Composable
fun IptvScreen(modifier: Modifier = Modifier, onPlay: (Playable) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("iptv", Context.MODE_PRIVATE) }
    var playlist by remember { mutableStateOf(prefs.getString("playlist", "") ?: "") }
    var urlInput by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }
    var channels by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(playlist) {
        if (playlist.isBlank()) { channels = emptyList(); return@LaunchedEffect }
        loading = true; error = null
        try {
            channels = loadPlaylist(playlist)
            if (channels.isEmpty()) error = "that playlist has no channels in it."
        } catch (e: Exception) {
            error = "couldn't load the playlist (${e.message})."
        }
        loading = false
    }

    fun save(url: String) {
        val u = url.trim()
        if (!u.startsWith("http")) { error = "paste a full playlist link starting with http."; return }
        prefs.edit().putString("playlist", u).apply()
        playlist = u
    }

    Column(modifier) {
        if (playlist.isBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("add an M3U / M3U8 playlist link to get channels.", color = Muted, fontFamily = Mono, fontSize = 12.sp, lineHeight = 18.sp)
                IptvField(urlInput, "https://.../playlist.m3u", { urlInput = it }, { save(urlInput) })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallChip("ADD PLAYLIST") { save(urlInput) }
                    SmallChip("TRY SAMPLE (US)") { save(SAMPLE_URL) }
                }
                error?.let { Text(it, color = Warn, fontFamily = Mono, fontSize = 12.sp) }
            }
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallChip("CHANGE PLAYLIST") {
                prefs.edit().remove("playlist").apply(); playlist = ""; filter = ""
            }
            Text("${channels.size} channels", color = Muted, fontFamily = Mono, fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        IptvField(filter, "filter channels...", { filter = it }, {})
        Spacer(Modifier.height(10.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> CircularProgressIndicator(color = Green, modifier = Modifier.align(Alignment.Center))
                error != null -> Text(error!!, color = Warn, fontFamily = Mono, fontSize = 12.sp)
                else -> {
                    val q = filter.trim()
                    val shown = if (q.isEmpty()) channels else channels.filter {
                        it.name.contains(q, true) || it.group.contains(q, true)
                    }
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(shown) { ch -> ChannelRow(ch) { onPlay(Playable(ch.name, ch.url, "STREAM")) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(ch: Channel, onClick: () -> Unit) {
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
        Text("▶", color = Green, fontSize = 16.sp)
    }
}

@Composable
private fun SmallChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Panel)
            .border(1.dp, Border, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) { Text(label, color = Muted, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 10.sp) }
}

@Composable
private fun IptvField(value: String, placeholder: String, onChange: (String) -> Unit, onGo: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Panel)
            .border(1.dp, Border, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 13.dp)
    ) {
        if (value.isEmpty()) Text(placeholder, color = Muted, fontFamily = Mono, fontSize = 14.sp)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(color = Green, fontFamily = Mono, fontSize = 14.sp),
            cursorBrush = SolidColor(Green),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onGo() }),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
