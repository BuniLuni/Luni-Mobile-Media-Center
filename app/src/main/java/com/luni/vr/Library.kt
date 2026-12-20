package com.luni.vr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LibraryScreen(vm: AppVM, pick: () -> Unit) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    var link by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    LaunchedEffect(Rec.version) { vm.refreshRecordings() }

    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Library", fontSize = 40.sp, fontWeight = FontWeight.Bold)
                Text("Recordings, downloads and files on your headset", fontSize = 18.sp, color = C.Muted)
            }
            if (section == 1) PillButton("Add videos or music", Icons.Rounded.Add, pick)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Recordings & downloads", "My files").forEachIndexed { i, label ->
                val on = i == section
                Text(label, fontSize = 18.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) C.Bg1 else C.Text,
                    modifier = Modifier.vr(RoundedCornerShape(50)) { section = i }
                        .background(if (on) C.Accent else C.Glass).padding(horizontal = 20.dp, vertical = 10.dp))
            }
        }

        if (section == 0) {
            Rec.title?.let { t ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(C.GlassHi).padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(Icons.Rounded.FiberManualRecord, null, tint = Color(0xFFFF5C5C))
                    Text("Recording $t  (${"%.1f".format(Rec.size / 1048576.0)} MB)", fontSize = 20.sp, modifier = Modifier.weight(1f))
                    PillButton("Stop", Icons.Rounded.Close) { Rec.stop() }
                }
            }
            Rec.message?.let { Text(it, fontSize = 18.sp, color = C.Peach) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    value = link, onValueChange = { link = it }, singleLine = true,
                    label = { Text("Download a direct video or audio link") }, shape = RoundedCornerShape(20.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 18.sp), modifier = Modifier.weight(1f)
                )
                PillButton("Download", Icons.Rounded.Download) {
                    val l = link.trim()
                    if (l.startsWith("http") && !Rec.active()) {
                        Rec.launch(ctx, l, l.substringBefore("?").substringAfterLast('/').substringBeforeLast('.').ifBlank { "Download" })
                        link = ""
                    }
                }
            }
            Text("Only record or download content you have the right to keep.", fontSize = 14.sp, color = C.Muted)
            MediaGrid(vm.recordings, vm, "Nothing recorded yet. Press the red record button while watching live TV.") { vm.removeRecording(it) }
        } else {
            MediaGrid(vm.locals, vm, "Nothing here yet. Add files from your Quest storage and they'll play right in the app.") { vm.removeLocal(it) }
        }
    }
}

@Composable
private fun MediaGrid(list: List<Media>, vm: AppVM, empty: String, onRemove: (Media) -> Unit) {
    if (list.isEmpty()) {
        Text(empty, fontSize = 20.sp, color = C.Muted)
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(230.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(6.dp)
    ) {
        items(list) { m ->
            Box {
                MediaCard(m, vm, { vm.play(list, list.indexOf(m)) })
                Box(
                    Modifier.align(Alignment.TopEnd).padding(18.dp).size(40.dp)
                        .vr(CircleShape) { onRemove(m) }.background(Color(0x99000000)),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.Delete, "Remove", modifier = Modifier.size(22.dp)) }
            }
        }
    }
}
