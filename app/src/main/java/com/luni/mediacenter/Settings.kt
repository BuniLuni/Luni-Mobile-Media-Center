package com.luni.mediacenter

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
private fun Label(text: String) {
    Text(text, color = Muted, fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
}

@Composable
private fun Note(text: String) {
    Text(text, color = Muted, fontFamily = Mono, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 6.dp))
}

private fun hourLabel(h: Int) = "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "AM" else "PM"}"

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var theme by remember { mutableStateOf(Prefs.theme) }
    var style by remember { mutableStateOf(Prefs.s("style", "TERMINAL")) }
    var start by remember { mutableStateOf(Prefs.startTab) }
    var vq by remember { mutableStateOf(Prefs.videoQuality) }
    var rec by remember { mutableIntStateOf(Prefs.recMinutes.let { if (it <= 0) 240 else it }) }
    var wifi by remember { mutableStateOf(Prefs.wifiOnly) }
    var unit by remember { mutableStateOf(Prefs.wxUnit) }
    var place by remember { mutableStateOf(Prefs.wxName) }
    var city by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var interests by remember { mutableStateOf(Prefs.interests) }
    var myName by remember { mutableStateOf(Prefs.s("name", "Luni")) }
    var lateStart by remember { mutableIntStateOf(Prefs.lateStart) }
    var lateEnd by remember { mutableIntStateOf(Prefs.lateEnd) }

    fun setPlace(name: String, lat: Double, lon: Double) {
        Prefs.wxName = name; Prefs.wxLat = lat.toString(); Prefs.wxLon = lon.toString()
        DashCache.wx = null; place = name; results = emptyList(); refreshHomeWidgets(ctx)
    }

    fun useGps() {
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                val best = lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
                best?.let { loc ->
                    val name = runCatching {
                        Geocoder(ctx, Locale.US).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()?.let { a ->
                            listOfNotNull(a.locality ?: a.subAdminArea, a.adminArea).joinToString(", ")
                        }
                    }.getOrNull().takeUnless { it.isNullOrBlank() } ?: "My location"
                    Triple(name, loc.latitude, loc.longitude)
                }
            }
            if (found == null) toast(ctx, "couldn't get a location fix yet. open Maps once and try again.")
            else { setPlace(found.first, found.second, found.third); toast(ctx, "location set to ${found.first}") }
        }
    }

    var iconVer by remember { mutableLongStateOf(if (AppIcon.has(ctx)) AppIcon.version(ctx) else 0L) }
    val pickIcon = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            if (AppIcon.import(ctx, uri)) { iconVer = AppIcon.version(ctx); toast(ctx, AppIcon.pin(ctx)) }
            else toast(ctx, "couldn't read that image")
        }
    }

    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) useGps() else toast(ctx, "location permission denied")
    }

    Column(modifier.verticalScroll(rememberScrollState())) {
        Label("YOUR NAME (DASHBOARD GREETING)")
        LField(myName, "Luni", { myName = it; Prefs.put("name", it) }, {})

        Label("HOME SCREEN WIDGETS")
        Note("long-press your home screen → Widgets → Luni. pick Weather (greeting + forecast), Radio (play/pause/stop) or Quick launch (jump straight to a tab). they use your color theme.")

        Label("INTERFACE STYLE")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip("TERMINAL", selected = style == "TERMINAL") { style = "TERMINAL"; Prefs.put("style", style); Theme.applyStyle(style) }
            LChip("MODERN", selected = style == "MODERN") { style = "MODERN"; Prefs.put("style", style); Theme.applyStyle(style) }
        }
        Note("terminal = monospace and sharp corners. modern = rounded cards, clean font and a bottom navigation bar.")

        Label("COLOR THEME")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PALETTES.forEach { p -> LChip(p.name, selected = theme == p.name) { theme = p.name; Prefs.theme = p.name; Theme.apply(p.name); refreshHomeWidgets(ctx) } }
        }

        Label("APP ICON")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(rad(14)).background(PanelHi), contentAlignment = Alignment.Center) {
                if (iconVer > 0L) AsyncImage(AppIcon.file(ctx), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Text("▶", color = Green, fontSize = 26.sp)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LChip("🖼 CHOOSE IMAGE", selected = true) { pickIcon.launch("image/*") }
                    if (iconVer > 0L) LChip("📌 ADD TO HOME") { toast(ctx, AppIcon.pin(ctx)) }
                    if (iconVer > 0L) LChip("RESET", tint = Warn) { AppIcon.reset(ctx); iconVer = 0L; toast(ctx, "icon reset") }
                }
            }
        }
        Note("android doesn't let an app swap its own launcher icon, so this adds a home-screen icon with your image that opens the app. it's cropped to a square, so keep the main part centered. to hide the original icon, long-press it and remove it from the home screen.")

        Label("OPEN THE APP ON")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("HOME", "NEWS", "PODCASTS", "RADIO", "YOUTUBE", "MUSIC", "IPTV", "LIBRARY").forEach { t -> LChip(t, selected = start == t) { start = t; Prefs.startTab = t } }
        }

        Label("WEATHER LOCATION")
        Text("📍 $place", color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        LField(city, "search a city...", { city = it }, {
            scope.launch { results = runCatching { geocode(city) }.getOrDefault(emptyList()); if (results.isEmpty()) toast(ctx, "no match") }
        })
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip("SEARCH", selected = true) {
                scope.launch { results = runCatching { geocode(city) }.getOrDefault(emptyList()); if (results.isEmpty()) toast(ctx, "no match") }
            }
            LChip("📍 USE MY LOCATION") {
                if (ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) useGps()
                else askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            LChip("PUEBLO, CO") { setPlace("Pueblo, CO", 38.2544, -104.6091) }
        }
        if (results.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                results.forEach { r -> LChip(r.name) { setPlace(r.name, r.lat, r.lon) } }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip("°F", selected = unit == "F") { unit = "F"; Prefs.wxUnit = "F"; DashCache.wx = null }
            LChip("°C", selected = unit == "C") { unit = "C"; Prefs.wxUnit = "C"; DashCache.wx = null }
        }
        Note("the LOCAL news topic follows this location too.")

        Label("INTERESTS (RECOMMENDED VIDEOS + SHORTS)")
        LField(interests, "music, technology, cooking...", { interests = it; Prefs.interests = it }, {})
        Note("comma separated. these decide what the dashboard recommends and what FOR YOU shows in SHORTS.")

        Label("LATE-NIGHT WINDOW")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip("−") { lateStart = (lateStart + 23) % 24; Prefs.lateStart = lateStart }
            Text("from ${hourLabel(lateStart)}", color = Green, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            LChip("+") { lateStart = (lateStart + 1) % 24; Prefs.lateStart = lateStart }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip("−") { lateEnd = (lateEnd + 23) % 24; Prefs.lateEnd = lateEnd }
            Text("until ${hourLabel(lateEnd)}", color = Green, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            LChip("+") { lateEnd = (lateEnd + 1) % 24; Prefs.lateEnd = lateEnd }
        }
        Note("during this window the dashboard's reminders widget nudges you to wind down. add timed reminders there too.")

        Label("YOUTUBE VIDEO DOWNLOAD QUALITY")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("360" to "360P", "720" to "720P", "BEST" to "BEST (HD)").forEach { (k, label) ->
                LChip(label, selected = vq == k) { vq = k; Prefs.videoQuality = k }
            }
        }
        Note("BEST grabs the highest HD video + audio separately and merges them on the phone (slower, bigger).")

        Label("MAX RECORDING LENGTH")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15 to "15 MIN", 30 to "30 MIN", 60 to "1 HR", 120 to "2 HR", 240 to "4 HR").forEach { (m, label) ->
                LChip(label, selected = rec == m) { rec = m; Prefs.recMinutes = m }
            }
        }
        Note("recordings stop and save on their own at this limit. you can always stop earlier from LIBRARY or the notification.")

        Label("DATA")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip("WI-FI ONLY: ON", selected = wifi) { wifi = true; Prefs.wifiOnly = true }
            LChip("WI-FI ONLY: OFF", selected = !wifi) { wifi = false; Prefs.wifiOnly = false }
        }

        Label("STORAGE")
        Note("finished files go to Downloads/Luni (Android 10+), or the app's Movies folder on older phones.")

        Label("CLEAN UP")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip("CLEAR FAILED") { DlStore.clear { it.state == DlState.FAILED || it.state == DlState.CANCELED }; toast(ctx, "cleared") }
            LChip("RESET IPTV CACHE") { clearIptvCache(ctx); toast(ctx, "playlist cache cleared") }
            LChip("RESET FAVORITES", tint = Warn) { Prefs.favs = emptySet(); toast(ctx, "favorites cleared") }
            LChip("RESET DASHBOARD", tint = Warn) { Prefs.widgets = ""; toast(ctx, "dashboard layout reset") }
        }
        Spacer(Modifier.height(24.dp))
    }
}
