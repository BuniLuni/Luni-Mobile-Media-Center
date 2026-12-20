package com.luni.vr

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val QUOTES = listOf(
    "Small steps still get you there.",
    "Rest is part of the plan.",
    "Make something today, even if it's tiny.",
    "Good things load slowly. Keep going.",
    "Be kind to future you.",
    "Curiosity beats motivation.",
    "Finish one thing, then pick the next."
)

@Composable
fun ClockCard(modifier: Modifier) {
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { now = Date(); delay(15_000) } }
    val hour = remember(now) { Calendar.getInstance().apply { time = now }.get(Calendar.HOUR_OF_DAY) }
    val day = remember(now) { Calendar.getInstance().apply { time = now }.get(Calendar.DAY_OF_YEAR) }
    val greeting = when {
        hour < 5 -> "Good night"
        hour < 12 -> "Good morning"
        hour < 18 -> "Good afternoon"
        else -> "Good evening"
    }
    Column(modifier.clip(CardShape).background(C.Glass).padding(26.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("$greeting, Luni", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(SimpleDateFormat("h:mm a", Locale.getDefault()).format(now), fontSize = 56.sp, fontWeight = FontWeight.Bold, color = C.Accent)
        Text(SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(now), fontSize = 20.sp, color = C.Muted)
        Spacer(Modifier.weight(1f))
        Text(QUOTES[day % QUOTES.size], fontSize = 18.sp, color = C.Peach)
    }
}

@Composable
fun WeatherCard(vm: AppVM, modifier: Modifier) {
    val w = vm.weather
    Column(modifier.clip(CardShape).background(C.Glass).padding(26.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(w?.place ?: "Weather", fontSize = 20.sp, color = C.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (w == null) {
            Text("Loading…", fontSize = 26.sp)
        } else {
            Text("${w.temp}°F", fontSize = 56.sp, fontWeight = FontWeight.Bold)
            Text(w.desc, fontSize = 24.sp, color = C.Peach)
            Spacer(Modifier.weight(1f))
            Text("High ${w.hi}°  Low ${w.lo}°  Wind ${w.wind} mph", fontSize = 18.sp, color = C.Muted)
        }
    }
}

@Composable
fun NewsCard(vm: AppVM) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().clip(CardShape).background(C.Glass).padding(26.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("News of the day", fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        if (vm.news.isEmpty()) Text("Loading headlines…", fontSize = 18.sp, color = C.Muted)
        vm.news.take(5).forEach { h ->
            Text(
                h.title, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().vr(RoundedCornerShape(14.dp)) {
                    try {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(h.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {}
                }.padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
        Text("Source: NPR. Tap a headline to open it in the browser.", fontSize = 14.sp, color = C.Muted)
    }
}

@Composable
fun HomeScreen(vm: AppVM, go: (Int) -> Unit) {
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        if (hour >= 23 || hour < 4) {
            Text("It's late. Pick something short, then get some sleep.", fontSize = 20.sp, color = C.Bg1,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.Peach).padding(18.dp))
        }
        Row(Modifier.fillMaxWidth().height(230.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            ClockCard(Modifier.weight(1.3f).fillMaxHeight())
            WeatherCard(vm, Modifier.weight(1f).fillMaxHeight())
        }
        NewsCard(vm)
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.fillMaxWidth()) {
            BigAction("Live TV", "${vm.channels.size} channels ready", Icons.Rounded.LiveTv, C.Accent, Modifier.weight(1f)) { go(1) }
            BigAction("YouTube", "Videos and music", Icons.Rounded.SmartDisplay, C.Peach, Modifier.weight(1f)) { go(2) }
        }
        Shelf("Continue watching", vm.recents, vm, "Anything you play shows up here.")
        Shelf("Favorites", vm.favorites, vm, "Tap the heart on a channel to pin it here.")
        Shelf("Recordings", vm.recordings, vm, "Hit Record while watching live TV and it lands here.")
    }
}

@Composable
fun SettingsScreen(vm: AppVM) {
    var custom by remember { mutableStateOf(vm.playlistUrl) }
    var city by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("Settings", fontSize = 40.sp, fontWeight = FontWeight.Bold)
        Text("Channel list", fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        Text("Pick a ready-made list or paste your own M3U link.", fontSize = 18.sp, color = C.Muted)
        PRESETS.forEach { (name, url) ->
            val on = vm.playlistUrl == url
            Row(
                Modifier.fillMaxWidth().vr(RoundedCornerShape(22.dp)) { custom = url; vm.loadPlaylist(url) }
                    .background(if (on) C.GlassHi else C.Glass).padding(22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(name, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (on) Text("In use", fontSize = 18.sp, color = C.Accent)
            }
        }
        OutlinedTextField(
            value = custom, onValueChange = { custom = it }, singleLine = true,
            label = { Text("Playlist link (.m3u or .m3u8)") }, shape = RoundedCornerShape(20.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 20.sp), modifier = Modifier.fillMaxWidth()
        )
        PillButton("Load this list", Icons.Rounded.Refresh) { vm.loadPlaylist(custom.trim()) }

        Spacer(Modifier.height(10.dp))
        Text("Weather location", fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        Text("Currently ${vm.weather?.place ?: "Pueblo, Colorado"}. Enter a city to change it.", fontSize = 18.sp, color = C.Muted)
        OutlinedTextField(
            value = city, onValueChange = { city = it }, singleLine = true,
            label = { Text("City name") }, shape = RoundedCornerShape(20.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 20.sp), modifier = Modifier.fillMaxWidth()
        )
        PillButton("Set location", Icons.Rounded.Search) { if (city.isNotBlank()) vm.setCity(city.trim()) }
        vm.cityMsg?.let { Text(it, fontSize = 18.sp, color = C.Peach) }
    }
}
