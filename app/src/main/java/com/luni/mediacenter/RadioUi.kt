package com.luni.mediacenter

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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

@Composable
fun Equalizer(active: Boolean, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "eq")
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        listOf(420, 560, 380, 640, 480).forEach { d ->
            val f by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(d, easing = LinearEasing), RepeatMode.Reverse), label = "bar")
            Box(Modifier.width(5.dp).fillMaxHeight(if (active) f else 0.15f).clip(rad(2)).background(Green))
        }
    }
}

private fun statusOf(s: RadioState) = s.error ?: when {
    s.buffering -> "buffering…"
    s.playing -> "live"
    else -> "paused"
}

@Composable
private fun Logo(st: Station, size: Int) {
    Box(Modifier.width(size.dp).height(size.dp).clip(rad(10)).background(PanelHi), contentAlignment = Alignment.Center) {
        if (st.logo != null) AsyncImage(st.logo, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        else Text("📻", fontSize = (size / 2).sp)
    }
}

/** The radio's own player: big now-playing card with the current song, controls, record and sleep timer. */
@Composable
fun NowPlayingPanel(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val s by RadioPlayer.state.collectAsState()
    val st = s.station ?: return
    Column(
        modifier.fillMaxWidth().clip(rad(14)).background(PanelHi)
            .border(1.dp, Green.copy(alpha = 0.5f), rad(14)).padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Logo(st, 68)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("NOW PLAYING", color = Muted, fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.5.sp)
                Text(st.name, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(s.song ?: statusOf(s), color = if (s.error != null) Warn else Muted, fontFamily = Mono, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Equalizer(s.playing, Modifier.height(34.dp).padding(start = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip(if (s.playing || s.buffering) "⏸ PAUSE" else "▶ PLAY", selected = true) { RadioPlayer.toggle(ctx) }
            LChip("■ STOP", tint = Warn) { RadioPlayer.stop() }
            LChip("● REC", tint = Rec) { Dvr.start(ctx, st.name, st.url, DlMode.RECORD); toast(ctx, "recording ${st.name}") }
            LChip("🔖 SAVE") { Saved.add("saved", Playable(st.name, st.url, "STREAM")); toast(ctx, "saved") }
            LChip(if (s.sleepMin == 0) "💤 SLEEP" else "💤 ${s.sleepMin}m", selected = s.sleepMin > 0) {
                RadioPlayer.setSleep(when (s.sleepMin) { 0 -> 15; 15 -> 30; 30 -> 60; else -> 0 })
            }
        }
    }
}

/** Slim bar shown on every tab while a station is loaded. */
@Composable
fun MiniRadio(onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val s by RadioPlayer.state.collectAsState()
    val st = s.station ?: return
    Row(
        Modifier.fillMaxWidth().clip(rad(12)).background(PanelHi).border(1.dp, Border, rad(12))
            .clickable { onOpen() }.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Logo(st, 34)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(st.name, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(s.song ?: statusOf(s), color = Muted, fontFamily = Mono, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Equalizer(s.playing, Modifier.height(20.dp).padding(end = 10.dp))
        LChip(if (s.playing || s.buffering) "⏸" else "▶") { RadioPlayer.toggle(ctx) }
        Spacer(Modifier.width(6.dp))
        LChip("■", tint = Warn) { RadioPlayer.stop() }
    }
}
