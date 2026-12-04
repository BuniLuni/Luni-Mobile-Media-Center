package com.luni.mediacenter

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

// ───────────────────────── shared bits ─────────────────────────

internal val Rec = Color(0xFFFF5C5C)

internal fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

internal fun fmtBytes(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
    b < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
    else -> String.format(Locale.US, "%.2f GB", b / 1073741824.0)
}

internal fun fmtDur(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
    else String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
}

/** Turns youtu.be/ID style links into the watch?v= form the in-app player understands. */
internal fun normalizeYt(url: String): String {
    val u = url.trim()
    if ("youtu.be/" in u) {
        val id = u.substringAfter("youtu.be/").substringBefore('?').substringBefore('&')
        if (id.isNotEmpty()) return "https://www.youtube.com/watch?v=$id"
    }
    return u
}

@Composable
internal fun LChip(label: String, selected: Boolean = false, tint: Color = Muted, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Green else Panel)
            .border(1.dp, if (selected) Green else Border, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) { Text(label, color = if (selected) Bg else tint, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 10.sp) }
}

@Composable
internal fun LField(value: String, placeholder: String, onChange: (String) -> Unit, onGo: () -> Unit) {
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

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = Muted, fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
}

// ───────────────────────── LIBRARY ─────────────────────────

@Composable
fun LibraryScreen(modifier: Modifier = Modifier, onPlay: (Playable) -> Unit) {
    val ctx = LocalContext.current
    val items by DlStore.items.collectAsState()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val anyActive = items.any { it.active }
    LaunchedEffect(anyActive) {
        if (!anyActive) return@LaunchedEffect
        while (true) { delay(1000); now = System.currentTimeMillis() }
    }

    Column(modifier) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (anyActive) LChip("■ STOP ALL", tint = Rec) {
                items.filter { it.active }.forEach { Dvr.stop(ctx, it.id) }
            }
            LChip("CLEAR FINISHED") { DlStore.clear { !it.active } }
            Text("${items.count { it.state == DlState.DONE }} saved", color = Muted, fontFamily = Mono, fontSize = 11.sp,
                modifier = Modifier.padding(start = 4.dp, top = 9.dp))
        }
        Spacer(Modifier.height(10.dp))
        if (items.isEmpty()) {
            Text(
                "nothing here yet.\n\nuse ↓ on a YouTube or MUSIC result, ● on an IPTV channel, or paste any link in GRAB. " +
                    "files are saved to Downloads/Luni.",
                color = Muted, fontFamily = Mono, fontSize = 12.sp, lineHeight = 18.sp
            )
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.id }) { LibRow(it, now, onPlay) }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun LibRow(it: DlItem, now: Long, onPlay: (Playable) -> Unit) {
    val ctx = LocalContext.current
    val recording = it.mode == DlMode.RECORD
    val tag = (if (recording) "RECORDING" else if (it.mode == DlMode.AUDIO) "AUDIO" else "VIDEO") + "  •  " + it.state.name
    val status = when (it.state) {
        DlState.QUEUED -> "queued…"
        DlState.RUNNING ->
            if (recording) "● REC  ${fmtBytes(it.bytes)}  •  ${fmtDur(now - it.startedAt)}"
            else if (it.total > 0) "${(it.bytes * 100 / it.total).coerceIn(0, 100)}%  ${fmtBytes(it.bytes)} / ${fmtBytes(it.total)}"
            else fmtBytes(it.bytes)
        DlState.DONE -> fmtBytes(it.bytes) + (it.error?.let { e -> "  •  $e" } ?: "")
        DlState.FAILED -> it.error ?: "failed"
        DlState.CANCELED -> "canceled"
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Panel)
            .border(1.dp, if (it.state == DlState.RUNNING && recording) Rec else Border, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Text(tag, color = if (it.state == DlState.FAILED) Warn else Muted, fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.5.sp)
        Spacer(Modifier.height(3.dp))
        Text(it.title, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(status, color = if (it.state == DlState.FAILED) Warn else if (recording && it.active) Rec else Muted,
            fontFamily = Mono, fontSize = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (it.state == DlState.RUNNING && !recording && it.total > 0) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (it.bytes.toFloat() / it.total).coerceIn(0f, 1f) },
                color = Green, trackColor = PanelHi, modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                it.active -> LChip(if (recording) "■ STOP & SAVE" else "CANCEL", tint = Rec) { Dvr.stop(ctx, it.id) }
                it.state == DlState.DONE -> {
                    LChip("▶ PLAY", selected = true) { it.uri?.let { u -> onPlay(Playable(it.title, u, "FILE")) } }
                    if (it.uri?.startsWith("content") == true) LChip("SHARE") {
                        runCatching {
                            ctx.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).setType(it.mime)
                                        .putExtra(Intent.EXTRA_STREAM, Uri.parse(it.uri))
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share"
                                )
                            )
                        }
                    }
                    LChip("DELETE", tint = Warn) { Dvr.delete(ctx, it) }
                }
                else -> {
                    LChip("RETRY") { DlStore.remove(it.id); Dvr.start(ctx, it.title, it.source, it.mode) }
                    LChip("REMOVE", tint = Warn) { DlStore.remove(it.id) }
                }
            }
        }
    }
}

// ───────────────────────── GRAB (paste any link) ─────────────────────────

@Composable
fun GrabScreen(modifier: Modifier = Modifier, onPlay: (Playable) -> Unit) {
    val ctx = LocalContext.current
    var url by remember { mutableStateOf("") }
    val u = normalizeYt(url)
    val ok = u.startsWith("http")
    val yt = Dvr.isYouTube(u)
    fun need(block: () -> Unit) { if (ok) block() else toast(ctx, "paste a full link starting with http") }

    Column(modifier.verticalScroll(rememberScrollState())) {
        LField(url, "https://... (YouTube, .m3u8, radio, file)", { url = it }, {})
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip("▶ PLAY", selected = true) {
                need {
                    onPlay(playableForUrl(u, "Pasted link") ?: Playable("Pasted stream", u, "STREAM"))
                }
            }
            if (yt) {
                LChip("↓ VIDEO") { need { Dvr.start(ctx, "", u, DlMode.VIDEO); toast(ctx, "added to LIBRARY") } }
                LChip("↓ AUDIO") { need { Dvr.start(ctx, "", u, DlMode.AUDIO); toast(ctx, "added to LIBRARY") } }
            } else {
                LChip("↓ SAVE") { need { Dvr.start(ctx, u.substringAfterLast('/').substringBefore('?'), u, DlMode.VIDEO); toast(ctx, "added to LIBRARY") } }
            }
            LChip("● RECORD", tint = Rec) {
                need { Dvr.start(ctx, if (yt) "" else u.substringAfterLast('/').substringBefore('?'), u, DlMode.RECORD); toast(ctx, "recording started") }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "works with:\n" +
                "• YouTube / YouTube Music links (live streams are recorded automatically)\n" +
                "• .m3u8 / HLS live streams and IPTV channel links\n" +
                "• internet radio and raw stream links\n" +
                "• direct file links (mp4, mp3, ...)\n\n" +
                "recordings run in the background with a notification, so you can lock the phone.",
            color = Muted, fontFamily = Mono, fontSize = 12.sp, lineHeight = 18.sp
        )
    }
}

// ───────────────────────── SETTINGS ─────────────────────────

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var vq by remember { mutableStateOf(Prefs.videoQuality) }
    var rec by remember { mutableStateOf(Prefs.recMinutes.let { if (it <= 0) 240 else it }) }
    var wifi by remember { mutableStateOf(Prefs.wifiOnly) }

    Column(modifier.verticalScroll(rememberScrollState())) {
        SectionLabel("YOUTUBE VIDEO DOWNLOAD QUALITY")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("360" to "360P", "720" to "720P", "BEST" to "BEST (HD)").forEach { (k, label) ->
                LChip(label, selected = vq == k) { vq = k; Prefs.videoQuality = k }
            }
        }
        Text("BEST grabs the highest HD video + audio separately and merges them on the phone (slower, bigger).",
            color = Muted, fontFamily = Mono, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 6.dp))

        SectionLabel("MAX RECORDING LENGTH")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15 to "15 MIN", 30 to "30 MIN", 60 to "1 HR", 120 to "2 HR", 240 to "4 HR").forEach { (m, label) ->
                LChip(label, selected = rec == m) { rec = m; Prefs.recMinutes = m }
            }
        }
        Text("recordings stop and save on their own when this is reached. you can always stop earlier from LIBRARY or the notification.",
            color = Muted, fontFamily = Mono, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 6.dp))

        SectionLabel("DATA")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip("WI-FI ONLY: ON", selected = wifi) { wifi = true; Prefs.wifiOnly = true }
            LChip("WI-FI ONLY: OFF", selected = !wifi) { wifi = false; Prefs.wifiOnly = false }
        }

        SectionLabel("STORAGE")
        Text("finished files go to Downloads/Luni (Android 10+), or the app's Movies folder on older phones.",
            color = Muted, fontFamily = Mono, fontSize = 11.sp, lineHeight = 16.sp)

        SectionLabel("CLEAN UP")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip("CLEAR FAILED") { DlStore.clear { it.state == DlState.FAILED || it.state == DlState.CANCELED }; toast(ctx, "cleared") }
            LChip("RESET IPTV CACHE") { clearIptvCache(ctx); toast(ctx, "playlist cache cleared") }
            LChip("RESET FAVORITES", tint = Warn) { Prefs.favs = emptySet(); toast(ctx, "favorites cleared") }
        }
        Spacer(Modifier.width(1.dp))
        Spacer(Modifier.height(24.dp))
    }
}
