package com.luni.mediacenter

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

object DashCache {
    var wx: Wx? = null; var wxKey = ""; var wxAt = 0L
    var videos: List<MediaResult> = emptyList(); var videosAt = 0L
}

private val QUOTES = listOf(
    "Small steps still move you forward.",
    "Done is better than perfect.",
    "Rest is part of the work.",
    "You don't have to see the whole staircase. Just take the first step.",
    "Make it work, then make it nice.",
    "Today is a good day to build something.",
    "Be kind to future you. Drink some water.",
    "Progress, not perfection.",
    "The best time to start was yesterday. The next best is now.",
    "Curiosity is a superpower.",
    "Sleep is a feature, not a bug.",
    "One more bug fixed is one less bug.",
    "Ship it, then improve it.",
    "Take the break. The code will still be there.",
    "Little by little, a little becomes a lot.",
    "Stay hungry, stay kind.",
    "Slow is smooth, smooth is fast.",
    "Dream big, start small."
)

private data class WidgetDef(val id: String, val title: String, val defaultOn: Boolean)

private val WIDGETS = listOf(
    WidgetDef("WEATHER", "WEATHER", true),
    WidgetDef("NEWS", "NEWS OF THE DAY", true),
    WidgetDef("REMINDERS", "REMINDERS", true),
    WidgetDef("DVR", "RECORDINGS", true),
    WidgetDef("RADIO", "RADIO", false),
    WidgetDef("SUN", "SUN & MOON", false),
    WidgetDef("TIME", "TIME PROGRESS", false),
    WidgetDef("TODO", "TO-DO LIST", false),
    WidgetDef("WATER", "WATER TRACKER", false),
    WidgetDef("RECENT", "RECENTLY PLAYED", true),
    WidgetDef("SAVED", "SAVED", false),
    WidgetDef("QUICK", "QUICK LAUNCH", false),
    WidgetDef("FAVTV", "FAVORITE CHANNELS", false),
    WidgetDef("NOTES", "SCRATCHPAD", false),
    WidgetDef("CLOCK", "CLOCK", false),
    WidgetDef("VIDEOS", "RECOMMENDED VIDEOS", true)
)

private fun loadLayout(): List<Pair<String, Boolean>> {
    val saved = Prefs.widgets.split(',').mapNotNull {
        val id = it.substringBefore(':'); val on = it.substringAfter(':', "1") == "1"
        if (WIDGETS.any { w -> w.id == id }) id to on else null
    }.distinctBy { it.first }
    val missing = WIDGETS.filter { w -> saved.none { it.first == w.id } }.map { it.id to it.defaultOn }
    return (if (saved.isEmpty()) WIDGETS.map { it.id to it.defaultOn } else saved + missing)
}

private fun saveLayout(l: List<Pair<String, Boolean>>) { Prefs.widgets = l.joinToString(",") { "${it.first}:${if (it.second) 1 else 0}" } }

@Composable
fun DashboardScreen(modifier: Modifier = Modifier, onPlay: (Playable) -> Unit, onNavigate: (String) -> Unit) {
    var layout by remember { mutableStateOf(loadLayout()) }
    var editing by remember { mutableStateOf(false) }
    val now = remember { LocalDateTime.now() }
    val greeting = when (now.hour) {
        in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..20 -> "Good evening"; else -> "Good night"
    }
    val name = Prefs.s("name", "Luni").ifBlank { "Luni" }
    var quoteIdx by remember { mutableIntStateOf(LocalDate.now().dayOfYear) }

    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$greeting, $name", color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)), color = Muted, fontFamily = Mono, fontSize = 12.sp)
            }
            LChip("SHORTS ▶", selected = true) { onNavigate("SHORTS") }
            Spacer(Modifier.width(8.dp))
            LChip(if (editing) "DONE" else "✎ EDIT", selected = editing) { editing = !editing }
        }
        if (!editing) Text(
            "“${QUOTES[quoteIdx % QUOTES.size]}”", color = Muted, fontFamily = Mono, fontSize = 12.sp, lineHeight = 17.sp,
            modifier = Modifier.fillMaxWidth().clickable { quoteIdx++ }
        )

        if (editing) {
            Text("turn widgets on or off and move them up or down.", color = Muted, fontFamily = Mono, fontSize = 11.sp)
            layout.forEachIndexed { i, (id, on) ->
                val def = WIDGETS.first { it.id == id }
                Row(
                    Modifier.fillMaxWidth().clip(rad(10)).background(Panel)
                        .border(1.dp, Border, rad(10)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(def.title, color = if (on) Green else Muted, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    LChip("↑") { if (i > 0) layout = layout.toMutableList().also { it.add(i - 1, it.removeAt(i)) }.also(::saveLayout) }
                    Spacer(Modifier.width(6.dp))
                    LChip("↓") { if (i < layout.size - 1) layout = layout.toMutableList().also { it.add(i + 1, it.removeAt(i)) }.also(::saveLayout) }
                    Spacer(Modifier.width(6.dp))
                    LChip(if (on) "ON" else "OFF", selected = on) { layout = layout.map { if (it.first == id) id to !on else it }.also(::saveLayout) }
                }
            }
            LChip("RESET LAYOUT", tint = Warn) { layout = WIDGETS.map { it.id to it.defaultOn }.also(::saveLayout) }
        } else {
            layout.filter { it.second }.forEach { (id, _) ->
                when (id) {
                    "WEATHER" -> WeatherWidget()
                    "NEWS" -> NewsWidget(onNavigate)
                    "REMINDERS" -> WCard("REMINDERS") { RemindersWidget() }
                    "DVR" -> DvrWidget(onPlay, onNavigate)
                    "RADIO" -> RadioDashWidget(onNavigate)
                    "SUN" -> SunWidget()
                    "TIME" -> TimeWidget()
                    "TODO" -> TodoWidget()
                    "WATER" -> WaterWidget()
                    "RECENT" -> PlayListWidget("RECENTLY PLAYED", "history", onPlay, onNavigate)
                    "SAVED" -> PlayListWidget("SAVED", "saved", onPlay, onNavigate)
                    "QUICK" -> QuickWidget(onNavigate)
                    "FAVTV" -> FavTvWidget(onPlay, onNavigate)
                    "NOTES" -> NotesWidget()
                    "CLOCK" -> ClockWidget()
                    "VIDEOS" -> VideosWidget(onPlay)
                }
            }
            if (layout.none { it.second }) Text("all widgets are off. tap ✎ EDIT to bring some back.", color = Muted, fontFamily = Mono, fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun WCard(title: String, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(rad(12)).background(Panel)
            .border(1.dp, Border, rad(12)).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Muted, fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.5.sp, modifier = Modifier.weight(1f))
            action?.invoke()
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

// ───────────────────────── weather ─────────────────────────

private fun wxKey() = "${Prefs.wxLat},${Prefs.wxLon},${Prefs.wxUnit}"

@Composable
private fun WeatherWidget() {
    val appCtx = LocalContext.current.applicationContext
    var wx by remember { mutableStateOf(DashCache.wx.takeIf { DashCache.wxKey == wxKey() }) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(tick) {
        val fresh = tick == 0 && DashCache.wx != null && DashCache.wxKey == wxKey() &&
            System.currentTimeMillis() - DashCache.wxAt < 15 * 60_000
        if (fresh) { wx = DashCache.wx; return@LaunchedEffect }
        err = null
        try {
            val r = fetchWeather(Prefs.wxLat, Prefs.wxLon, Prefs.wxUnit)
            DashCache.wx = r; DashCache.wxKey = wxKey(); DashCache.wxAt = System.currentTimeMillis(); wx = r
            runCatching { WeatherAppWidget.push(appCtx, r) }
        } catch (e: Exception) { err = "couldn't load the weather (${e.message})" }
    }

    WCard("WEATHER · ${Prefs.wxName.uppercase()}", { LChip("↻") { tick++ } }) {
        val w = wx
        if (w == null) {
            Text(err ?: "loading…", color = if (err != null) Warn else Muted, fontFamily = Mono, fontSize = 12.sp)
        } else {
            val (glyph, desc) = wxLook(w.code, w.isDay)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(glyph, fontSize = 46.sp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${w.temp.roundToInt()}°${w.unit}", color = Green, fontFamily = Mono, fontWeight = FontWeight.Black, fontSize = 34.sp)
                    Text(desc, color = Muted, fontFamily = Mono, fontSize = 12.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("feels ${w.feels.roundToInt()}°", color = Muted, fontFamily = Mono, fontSize = 11.sp)
                    Text("💧 ${w.humidity}%", color = Muted, fontFamily = Mono, fontSize = 11.sp)
                    Text("💨 ${w.wind.roundToInt()} ${if (w.unit == "F") "mph" else "km/h"}", color = Muted, fontFamily = Mono, fontSize = 11.sp)
                }
            }
            if (w.sunrise.isNotEmpty()) Text("🌅 ${w.sunrise}   🌇 ${w.sunset}", color = Muted, fontFamily = Mono, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                w.days.forEach { d ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(d.label, color = Muted, fontFamily = Mono, fontSize = 10.sp)
                        Text(wxLook(d.code).first, fontSize = 20.sp)
                        Text("${d.hi.roundToInt()}°", color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text("${d.lo.roundToInt()}°", color = Muted, fontFamily = Mono, fontSize = 11.sp)
                        if (d.rain >= 20) Text("${d.rain}%", color = Muted, fontFamily = Mono, fontSize = 9.sp)
                    }
                }
            }
        }
    }
}

// ───────────────────────── news ─────────────────────────

@Composable
private fun NewsWidget(onNavigate: (String) -> Unit) {
    val ctx = LocalContext.current
    var which by remember { mutableStateOf("TOP") }
    var items by remember { mutableStateOf<List<MediaResult>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(which) {
        err = null; items = null
        try { items = loadNews(which).take(5) } catch (e: Exception) { err = "couldn't load headlines" }
    }
    WCard("NEWS OF THE DAY", { LChip("ALL →") { onNavigate("NEWS") } }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LChip("TOP", selected = which == "TOP") { which = "TOP" }
            LChip("LOCAL", selected = which == "LOCAL") { which = "LOCAL" }
            LChip("TECH", selected = which == "TECH") { which = "TECH" }
        }
        Spacer(Modifier.height(8.dp))
        val list = items
        if (list == null) Text(err ?: "loading…", color = if (err != null) Warn else Muted, fontFamily = Mono, fontSize = 12.sp)
        else list.forEach { r ->
            Column(Modifier.fillMaxWidth().clickable { openExternal(ctx, r.url) }.padding(vertical = 6.dp)) {
                Text(r.title, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (r.subtitle.isNotEmpty()) Text(r.subtitle, color = Muted, fontFamily = Mono, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ───────────────────────── recommended videos ─────────────────────────

@Composable
private fun VideosWidget(onPlay: (Playable) -> Unit) {
    var videos by remember { mutableStateOf(DashCache.videos) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        if (tick == 0 && videos.isNotEmpty() && System.currentTimeMillis() - DashCache.videosAt < 30 * 60_000) return@LaunchedEffect
        err = null
        val topics = Prefs.interests.split(',').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("trending") }.shuffled().take(3)
        val all = topics.flatMap { t -> runCatching { searchYouTube(t).take(5) }.getOrDefault(emptyList()) }.distinctBy { it.url }.shuffled()
        if (all.isEmpty()) err = "couldn't load recommendations" else { videos = all; DashCache.videos = all; DashCache.videosAt = System.currentTimeMillis() }
    }
    WCard("RECOMMENDED VIDEOS", { LChip("↻ SHUFFLE") { tick++ } }) {
        if (videos.isEmpty()) Text(err ?: "loading…", color = if (err != null) Warn else Muted, fontFamily = Mono, fontSize = 12.sp)
        else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            videos.forEach { v ->
                Column(Modifier.width(170.dp).clickable { playableFor(v)?.let(onPlay) }) {
                    AsyncImage(v.thumb, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.width(170.dp).height(96.dp).clip(rad(8)).background(PanelHi))
                    Text(v.title, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 14.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    Text(v.subtitle.substringBefore("  •"), color = Muted, fontFamily = Mono, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ───────────────────────── recordings / quick launch / favorites / notes / clock ─────────────────────────

@Composable
private fun DvrWidget(onPlay: (Playable) -> Unit, onNavigate: (String) -> Unit) {
    val ctx = LocalContext.current
    val items by DlStore.items.collectAsState()
    val active = items.filter { it.active }
    val done = items.filter { it.state == DlState.DONE }.take(3)
    WCard("RECORDINGS", { LChip("LIBRARY →") { onNavigate("LIBRARY") } }) {
        if (active.isEmpty() && done.isEmpty()) Text("nothing recorded yet. tap ● on an IPTV channel or ↓ on a video.", color = Muted, fontFamily = Mono, fontSize = 12.sp, lineHeight = 17.sp)
        active.forEach {
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text((if (it.mode == DlMode.RECORD) "● " else "↓ ") + it.title, color = Rec, fontFamily = Mono, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(fmtBytes(it.bytes), color = Muted, fontFamily = Mono, fontSize = 11.sp)
                Spacer(Modifier.width(8.dp))
                LChip("■", tint = Rec) { Dvr.stop(ctx, it.id) }
            }
        }
        done.forEach {
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(it.title, color = Green, fontFamily = Mono, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(fmtBytes(it.bytes), color = Muted, fontFamily = Mono, fontSize = 11.sp)
                Spacer(Modifier.width(8.dp))
                LChip("▶") { it.uri?.let { u -> onPlay(Playable(it.title, u, "FILE")) } }
            }
        }
    }
}

@Composable
private fun QuickWidget(onNavigate: (String) -> Unit) {
    WCard("QUICK LAUNCH") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("IPTV", "SHORTS", "PODCASTS", "RADIO", "YOUTUBE", "MUSIC", "NEWS", "SAVED", "GRAB", "REXA", "LIBRARY", "SETTINGS").forEach { LChip(it) { onNavigate(it) } }
        }
    }
}

@Composable
private fun FavTvWidget(onPlay: (Playable) -> Unit, onNavigate: (String) -> Unit) {
    val favs = remember { Prefs.favs.toList().take(12) }
    WCard("FAVORITE CHANNELS", { LChip("IPTV →") { onNavigate("IPTV") } }) {
        if (favs.isEmpty()) Text("no favorites yet. tap ☆ on a channel in IPTV.", color = Muted, fontFamily = Mono, fontSize = 12.sp)
        else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            favs.forEach { url ->
                val name = Prefs.s("favname:${url.hashCode()}", url.substringAfterLast('/').take(20))
                LChip("▶ $name") { onPlay(Playable(name, url, "STREAM")) }
            }
        }
    }
}

@Composable
private fun NotesWidget() {
    var text by remember { mutableStateOf(Prefs.notes) }
    WCard("SCRATCHPAD") {
        Box(Modifier.fillMaxWidth().clip(rad(8)).background(PanelHi).padding(10.dp)) {
            if (text.isEmpty()) Text("quick notes, saved on this phone...", color = Muted, fontFamily = Mono, fontSize = 13.sp)
            BasicTextField(
                value = text, onValueChange = { text = it; Prefs.notes = it },
                textStyle = TextStyle(color = Green, fontFamily = Mono, fontSize = 13.sp),
                cursorBrush = SolidColor(Green), modifier = Modifier.fillMaxWidth().height(110.dp)
            )
        }
    }
}

@Composable
private fun ClockWidget() {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalTime.now(); delay(1000) } }
    WCard("CLOCK") {
        Text(now.format(DateTimeFormatter.ofPattern("h:mm:ss a", Locale.US)), color = Green, fontFamily = Mono, fontWeight = FontWeight.Black, fontSize = 32.sp)
        if (isLateNight(now.hour)) Text("🌙 late night", color = Warn, fontFamily = Mono, fontSize = 12.sp)
    }
}

@Composable
private fun PlayListWidget(title: String, key: String, onPlay: (Playable) -> Unit, onNavigate: (String) -> Unit) {
    val list = remember { Saved.load(key).take(5) }
    WCard(title, { LChip("ALL →") { onNavigate("SAVED") } }) {
        if (list.isEmpty()) Text(if (key == "history") "play something and it shows up here." else "nothing saved yet. tap 🔖 in the player.",
            color = Muted, fontFamily = Mono, fontSize = 12.sp)
        list.forEach { p ->
            Row(Modifier.fillMaxWidth().clickable { onPlay(p) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(p.title, color = Green, fontFamily = Mono, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("▶", color = Green, fontSize = 14.sp)
            }
        }
    }
}

// ───────────────────────── extra widgets ─────────────────────────

@Composable
private fun RadioDashWidget(onNavigate: (String) -> Unit) {
    val ctx = LocalContext.current
    val s by RadioPlayer.state.collectAsState()
    val last = remember { RadioPlayer.lastStation() }
    WCard("RADIO", { LChip("STATIONS →") { onNavigate("RADIO") } }) {
        val st = s.station ?: last
        if (st == null) Text("no station yet. pick one in RADIO.", color = Muted, fontFamily = Mono, fontSize = 12.sp)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            Equalizer(s.playing, Modifier.height(28.dp).padding(end = 12.dp))
            Column(Modifier.weight(1f)) {
                Text(st.name, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.song ?: if (s.station == null) "last station" else if (s.buffering) "buffering…" else if (s.playing) "live" else "paused",
                    color = Muted, fontFamily = Mono, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LChip(if (s.playing || s.buffering) "⏸" else "▶", selected = true) { RadioPlayer.toggle(ctx) }
            if (s.station != null) { Spacer(Modifier.width(6.dp)); LChip("■", tint = Warn) { RadioPlayer.stop() } }
        }
    }
}

private val MOONS = listOf("🌑" to "New moon", "🌒" to "Waxing crescent", "🌓" to "First quarter", "🌔" to "Waxing gibbous",
    "🌕" to "Full moon", "🌖" to "Waning gibbous", "🌗" to "Last quarter", "🌘" to "Waning crescent")

private fun moonPhase(d: LocalDate): Pair<String, String> {
    val days = ChronoUnit.DAYS.between(LocalDate.of(2000, 1, 6), d) % 29.530588
    val idx = (((if (days < 0) days + 29.530588 else days) / 29.530588) * 8).roundToInt() % 8
    return MOONS[idx]
}

private fun parseClock(s: String): LocalTime? =
    runCatching { LocalTime.parse(s, DateTimeFormatter.ofPattern("h:mm a", Locale.US)) }.getOrNull()

@Composable
private fun SunWidget() {
    var wx by remember { mutableStateOf(DashCache.wx) }
    LaunchedEffect(Unit) {
        if (wx == null) wx = runCatching { fetchWeather(Prefs.wxLat, Prefs.wxLon, Prefs.wxUnit) }.getOrNull()
    }
    val rise = wx?.sunrise?.let(::parseClock)
    val set = wx?.sunset?.let(::parseClock)
    val moon = moonPhase(LocalDate.now())
    val accent = Green; val track = Border
    WCard("SUN & MOON") {
        if (rise == null || set == null) {
            Text("loading sun times…", color = Muted, fontFamily = Mono, fontSize = 12.sp)
        } else {
            val now = LocalTime.now()
            val total = (set.toSecondOfDay() - rise.toSecondOfDay()).coerceAtLeast(1)
            val p = ((now.toSecondOfDay() - rise.toSecondOfDay()).toFloat() / total).coerceIn(0f, 1f)
            val daylight = now.isAfter(rise) && now.isBefore(set)
            Canvas(Modifier.fillMaxWidth().height(86.dp)) {
                val r = minOf(size.width / 2 - 24f, size.height - 14f)
                val cx = size.width / 2; val cy = size.height - 8f
                val tl = Offset(cx - r, cy - r); val sz = Size(2 * r, 2 * r)
                drawArc(track, 180f, 180f, false, tl, sz, style = Stroke(5f, cap = StrokeCap.Round))
                if (daylight) {
                    drawArc(accent, 180f, 180f * p, false, tl, sz, style = Stroke(7f, cap = StrokeCap.Round))
                    val ang = PI * (1 + p)
                    drawCircle(accent, 10f, Offset((cx + r * cos(ang)).toFloat(), (cy + r * sin(ang)).toFloat()))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("🌅 ${wx?.sunrise}", color = Muted, fontFamily = Mono, fontSize = 11.sp)
                Text(if (daylight) "☀️ daytime" else "🌙 night", color = Green, fontFamily = Mono, fontSize = 11.sp)
                Text("🌇 ${wx?.sunset}", color = Muted, fontFamily = Mono, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("${moon.first} ${moon.second}", color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
private fun TimeWidget() {
    val now = LocalDateTime.now()
    val dayFrac = now.toLocalTime().toSecondOfDay() / 86400f
    val weekFrac = ((now.dayOfWeek.value - 1) + dayFrac) / 7f
    val monthLen = now.toLocalDate().lengthOfMonth()
    val monthFrac = ((now.dayOfMonth - 1) + dayFrac) / monthLen
    val yearLen = now.toLocalDate().lengthOfYear()
    val yearFrac = ((now.dayOfYear - 1) + dayFrac) / yearLen
    val left = yearLen - now.dayOfYear
    WCard("TIME PROGRESS") {
        listOf("TODAY" to dayFrac, "WEEK" to weekFrac, "MONTH" to monthFrac, "${now.year}" to yearFrac).forEach { (label, f) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = Muted, fontFamily = Mono, fontSize = 11.sp, modifier = Modifier.width(56.dp))
                LinearProgressIndicator(progress = { f.coerceIn(0f, 1f) }, color = Green, trackColor = PanelHi, modifier = Modifier.weight(1f).height(6.dp).clip(rad(3)))
                Text("${(f * 100).roundToInt()}%", color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.width(44.dp).padding(start = 8.dp))
            }
        }
        Text("$left days left in ${now.year}", color = Muted, fontFamily = Mono, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

private data class Todo(val text: String, val done: Boolean)

private fun loadTodos(): List<Todo> = runCatching {
    val a = JSONArray(Prefs.s("todos", "[]"))
    (0 until a.length()).map { val o = a.getJSONObject(it); Todo(o.getString("t"), o.optBoolean("d")) }
}.getOrDefault(emptyList())

private fun saveTodos(l: List<Todo>) {
    val a = JSONArray(); l.forEach { a.put(JSONObject().put("t", it.text).put("d", it.done)) }
    Prefs.put("todos", a.toString())
}

@Composable
private fun TodoWidget() {
    var list by remember { mutableStateOf(loadTodos()) }
    var text by remember { mutableStateOf("") }
    fun commit(l: List<Todo>) { list = l; saveTodos(l) }
    WCard("TO-DO LIST", { if (list.any { it.done }) LChip("CLEAR DONE") { commit(list.filterNot { it.done }) } }) {
        if (list.isEmpty()) Text("nothing to do. nice.", color = Muted, fontFamily = Mono, fontSize = 12.sp)
        list.forEachIndexed { i, t ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (t.done) "☑" else "☐", color = if (t.done) Muted else Green, fontSize = 20.sp,
                    modifier = Modifier.clickable { commit(list.mapIndexed { j, x -> if (j == i) x.copy(done = !x.done) else x }) }.padding(end = 10.dp))
                Text(t.text, color = if (t.done) Muted else Green, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.weight(1f),
                    textDecoration = if (t.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                Text("✕", color = Warn, fontSize = 15.sp, modifier = Modifier.clickable { commit(list.filterIndexed { j, _ -> j != i }) }.padding(start = 10.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { LField(text, "add a task...", { text = it }, { if (text.isNotBlank()) { commit(list + Todo(text.trim(), false)); text = "" } }) }
            Spacer(Modifier.width(8.dp))
            LChip("+", selected = true) { if (text.isNotBlank()) { commit(list + Todo(text.trim(), false)); text = "" } }
        }
    }
}

@Composable
private fun WaterWidget() {
    val key = "water:${LocalDate.now()}"
    var glasses by remember { mutableStateOf(Prefs.s(key, "0").toIntOrNull() ?: 0) }
    val goal = 8
    fun set(n: Int) { glasses = n.coerceIn(0, 20); Prefs.put(key, glasses.toString()) }
    WCard("WATER TODAY", { Text("$glasses / $goal", color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp) }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            (1..goal).forEach { Text(if (it <= glasses) "💧" else "▫️", fontSize = 22.sp) }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LChip("+ GLASS", selected = true) { set(glasses + 1) }
            LChip("−") { set(glasses - 1) }
            if (glasses >= goal) Text("goal reached 🎉", color = Green, fontFamily = Mono, fontSize = 12.sp)
        }
    }
}
