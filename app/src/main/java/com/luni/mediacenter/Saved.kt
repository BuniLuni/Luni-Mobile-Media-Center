package com.luni.mediacenter

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

/** Two small lists kept on the phone: "saved" (watch/listen later) and "history" (recently played). */
object Saved {
    fun load(key: String): List<Playable> = runCatching {
        val a = JSONArray(Prefs.s("list_$key", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); Playable(o.getString("t"), o.getString("u"), o.getString("k")) }
    }.getOrDefault(emptyList())

    private fun store(key: String, l: List<Playable>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("t", it.title).put("u", it.url).put("k", it.kind)) }
        Prefs.put("list_$key", a.toString())
    }

    fun has(key: String, url: String) = load(key).any { it.url == url }

    fun add(key: String, p: Playable) {
        val cap = if (key == "history") 25 else 200
        store(key, (listOf(p) + load(key).filterNot { it.url == p.url }).take(cap))
    }

    fun remove(key: String, url: String) = store(key, load(key).filterNot { it.url == url })
    fun clear(key: String) = store(key, emptyList())
}

@Composable
fun SavedScreen(modifier: Modifier = Modifier, onPlay: (Playable) -> Unit) {
    val ctx = LocalContext.current
    var saved by remember { mutableStateOf(Saved.load("saved")) }
    var history by remember { mutableStateOf(Saved.load("history")) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = runCatching {
                ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && i >= 0) c.getString(i) else null
                }
            }.getOrNull() ?: "Local file"
            onPlay(Playable(name, uri.toString(), "FILE"))
        }
    }

    Column(modifier.verticalScroll(rememberScrollState())) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip("📂 OPEN A FILE FROM THIS PHONE", selected = true) { pick.launch(arrayOf("video/*", "audio/*")) }
        }
        Spacer(Modifier.height(14.dp))
        Text("SAVED", color = Muted, fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.5.sp)
        Spacer(Modifier.height(8.dp))
        if (saved.isEmpty()) Text("nothing saved. tap 🔖 on a podcast, radio station or in the player.", color = Muted, fontFamily = Mono, fontSize = 12.sp)
        saved.forEach { p ->
            SavedRow(p, onPlay, onRemove = { Saved.remove("saved", p.url); saved = Saved.load("saved") })
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("RECENTLY PLAYED", color = Muted, fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.5.sp, modifier = Modifier.weight(1f))
            if (history.isNotEmpty()) LChip("CLEAR") { Saved.clear("history"); history = emptyList() }
        }
        Spacer(Modifier.height(8.dp))
        if (history.isEmpty()) Text("nothing yet.", color = Muted, fontFamily = Mono, fontSize = 12.sp)
        history.forEach { p ->
            SavedRow(p, onPlay, onRemove = null, onSave = { Saved.add("saved", p); saved = Saved.load("saved"); toast(ctx, "saved") })
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun SavedRow(p: Playable, onPlay: (Playable) -> Unit, onRemove: (() -> Unit)?, onSave: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(rad(10)).background(Panel).border(1.dp, Border, rad(10))
            .clickable { onPlay(p) }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(p.title, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(when (p.kind) { "YT" -> "YouTube"; "YTA" -> "YouTube audio"; "FILE" -> "file"; else -> "stream" }, color = Muted, fontFamily = Mono, fontSize = 10.sp)
        }
        if (onSave != null) Text("🔖", fontSize = 18.sp, modifier = Modifier.clickable { onSave() }.padding(horizontal = 8.dp))
        if (onRemove != null) Text("✕", color = Warn, fontSize = 16.sp, modifier = Modifier.clickable { onRemove() }.padding(horizontal = 8.dp))
        Spacer(Modifier.width(4.dp))
        Text("▶", color = Green, fontSize = 16.sp)
    }
}
