package com.luni.mediacenter

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope


class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        Nav.tab = intent.getStringExtra("tab")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DlStore.init(this)
        Prefs.init(this)
        Theme.apply(Prefs.theme)
        Nav.tab = intent?.getStringExtra("tab")
        Theme.applyStyle(Prefs.s("style", "TERMINAL"))
        Reminders.seedIfNeeded()
        Reminders.scheduleAll(this)
        // the recording notification (with its STOP button) needs this on Android 13+
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        enableEdgeToEdge()
        setContent {
            val light = Theme.p.light
            val view = LocalView.current
            SideEffect {
                // dark icons on light themes, light icons on dark ones
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
            MaterialTheme(
                colorScheme = if (light) lightColorScheme(
                    background = Bg, surface = Panel, primary = Green, onBackground = Green, onSurface = Green
                ) else darkColorScheme(
                    background = Bg, surface = Panel, primary = Green, onBackground = Green, onSurface = Green
                )
            ) { LuniMediaCenter() }
        }
    }
}

/** Lets home screen widgets ask the app to jump to a tab. */
object Nav { var tab by mutableStateOf<String?>(null) }

private data class Section(val label: String, val title: String, val hint: String, val placeholder: String)

private val sections = listOf(
    Section("HOME", "DASHBOARD", "Your day at a glance.", ""),
    Section("SHORTS", "SHORTS", "Swipe through short videos.", ""),
    Section("PODCASTS", "PODCASTS", "Search millions of shows. Play or download episodes.", ""),
    Section("RADIO", "INTERNET RADIO", "Live stations from around the world. Tap ● to record.", ""),
    Section("YOUTUBE", "VIDEO SEARCH", "Tap a result to play it here.", "Search YouTube..."),
    Section("MUSIC", "MUSIC SEARCH", "Songs and mixes from YouTube.", "Search songs or artists..."),
    Section("NEWS", "NEWS DESK", "Headlines from Google News, BBC, NPR and more.", ""),
    Section("IPTV", "LIVE TELEVISION", "Thousands of free channels. Tap ● to record one.", "Search channels..."),
    Section("REXA", "REXA", "Your pocket assistant. Ask her to find things.", ""),
    Section("GRAB", "UNIVERSAL GRAB", "Paste any link to play, save or record it.", ""),
    Section("SAVED", "SAVED & HISTORY", "Watch later, recently played, and your own files.", ""),
    Section("LIBRARY", "LIBRARY", "Your downloads and recordings.", ""),
    Section("SEARCH", "SEARCH EVERYTHING", "Videos and headlines in one place.", "Search videos & news..."),
    Section("RSS", "FEED READER", "Paste a feed URL (https://...) and press search.", "Paste an RSS/Atom URL..."),
    Section("SETTINGS", "SETTINGS", "Themes, weather, dashboard and more.", "")
)

/** Tabs that draw their own screen instead of the search box + result list. */
private val ICONS = mapOf(
    "HOME" to "🏠", "SHORTS" to "🎬", "PODCASTS" to "🎙️", "RADIO" to "📻", "YOUTUBE" to "▶️", "MUSIC" to "🎵",
    "NEWS" to "📰", "IPTV" to "📺", "REXA" to "✨", "GRAB" to "🔗", "SAVED" to "🔖", "LIBRARY" to "📁",
    "SEARCH" to "🔍", "RSS" to "📡", "SETTINGS" to "⚙️"
)

private val customScreens = setOf("HOME", "NEWS", "PODCASTS", "RADIO", "SAVED", "REXA", "IPTV", "GRAB", "LIBRARY", "SETTINGS")

@Composable
private fun LuniMediaCenter() {
    var nowPlaying by remember { mutableStateOf<Playable?>(null) }
    var shorts by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    // YouTube music (kind "YTA") goes to the same background audio player as the radio; everything else opens the video player
    val play: (Playable) -> Unit = { p ->
        if (p.kind == "YTA") { RadioPlayer.play(ctx, ytStation(p)); toast(ctx, "playing in the audio player") }
        else nowPlaying = p
    }
    Box(Modifier.fillMaxSize()) {
        MainScreen(play, { shorts = true })
        if (shorts) ShortsOverlay { shorts = false }
        nowPlaying?.let { PlayerOverlay(it) { nowPlaying = null } }
    }
}

private sealed interface UiState {
    data object Idle : UiState
    data object Loading : UiState
    data class Done(val items: List<MediaResult>, val note: String? = null) : UiState
    data class Failed(val message: String) : UiState
}

private suspend fun runSearch(section: String, q: String): UiState = try {
    when (section) {
        "YOUTUBE" -> UiState.Done(searchYouTube(q))
        "MUSIC" -> UiState.Done(searchYouTube("$q audio", "MUSIC"))
        "NEWS" -> UiState.Done(searchNews(q))
        "RSS" ->
            if (q.startsWith("http")) UiState.Done(fetchFeed(q))
            else UiState.Failed("Paste a full feed URL starting with https://")
        else -> coroutineScope {
            val yt = async { runCatching { searchYouTube(q) } }
            val news = async { runCatching { searchNews(q) } }
            val a = yt.await(); val b = news.await()
            val items = (a.getOrNull().orEmpty().take(8)) + (b.getOrNull().orEmpty().take(8))
            when {
                items.isNotEmpty() ->
                    UiState.Done(items, if (a.isFailure || b.isFailure) "Some sources failed to load." else null)
                else -> UiState.Failed(
                    (a.exceptionOrNull() ?: b.exceptionOrNull())?.message ?: "No results."
                )
            }
        }
    }
} catch (e: Exception) {
    UiState.Failed(e.message ?: "Something went wrong.")
}

@Composable
private fun MainScreen(onPlay: (Playable) -> Unit, onShorts: () -> Unit) {
    var active by rememberSaveable { mutableStateOf(Prefs.startTab.takeIf { t -> sections.any { it.label == t } } ?: "HOME") }
    fun nav(label: String) { if (label == "SHORTS") onShorts() else active = label }
    LaunchedEffect(Nav.tab) { Nav.tab?.let { t -> if (sections.any { it.label == t }) nav(t); Nav.tab = null } }
    var text by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var state by remember { mutableStateOf<UiState>(UiState.Idle) }
    val section = sections.first { it.label == active }

    LaunchedEffect(active, submitted) {
        if (active in customScreens || submitted.isBlank()) { state = UiState.Idle; return@LaunchedEffect }
        state = UiState.Loading
        state = runSearch(active, submitted.trim())
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp)
        ) {
            Header()
            Spacer(Modifier.height(14.dp))
            if (active !in customScreens) {
                SearchBox(text, section.placeholder, { text = it }, { submitted = text })
                Spacer(Modifier.height(12.dp))
            }
            val busy = DlStore.items.collectAsState().value.any { it.active }
            if (!Theme.modern) {
                Tabs(active, busy) { nav(it) }
                Spacer(Modifier.height(16.dp))
            }
            if (active != "HOME") {
                Text(section.title, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Spacer(Modifier.height(3.dp))
                Text(section.hint, color = Muted, fontFamily = Mono, fontSize = 12.sp)
            }
            Spacer(Modifier.height(12.dp))
            val fill = Modifier.weight(1f).fillMaxWidth()
            if (active == "HOME") DashboardScreen(fill, onPlay) { nav(it) }
            else if (active == "NEWS") NewsScreen(fill, onPlay)
            else if (active == "PODCASTS") PodcastsScreen(fill, onPlay)
            else if (active == "RADIO") RadioScreen(fill, onPlay)
            else if (active == "SAVED") SavedScreen(fill, onPlay)
            else if (active == "REXA") RexaScreen(fill, onPlay)
            else if (active == "IPTV") IptvScreen(fill, onPlay)
            else if (active == "GRAB") GrabScreen(fill, onPlay)
            else if (active == "LIBRARY") LibraryScreen(fill, onPlay)
            else if (active == "SETTINGS") SettingsScreen(fill)
            else Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (val s = state) {
                    UiState.Idle -> Message("Type something and press search.")
                    UiState.Loading -> CircularProgressIndicator(
                        color = Green, modifier = Modifier.align(Alignment.Center)
                    )
                    is UiState.Failed -> Message(s.message, Warn)
                    is UiState.Done -> if (s.items.isEmpty()) Message("No results.") else
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            s.note?.let { item { Text(it, color = Warn, fontFamily = Mono, fontSize = 11.sp) } }
                            items(s.items) { ResultCard(it, onPlay) }
                            item { Spacer(Modifier.height(8.dp)) }
                        }
                }
            }
            if (active != "RADIO") { Spacer(Modifier.height(8.dp)); MiniRadio { nav("RADIO") } }
            if (Theme.modern) {
                Spacer(Modifier.height(8.dp))
                BottomTabs(active, DlStore.items.collectAsState().value.any { it.active }) { nav(it) }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun Message(text: String, color: Color = Muted) {
    Text(text, color = color, fontFamily = Mono, fontSize = 13.sp, lineHeight = 19.sp,
        modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Header() {
    if (Theme.modern) {
        Column(Modifier.fillMaxWidth()) {
            Text("Luni", color = Green, fontWeight = FontWeight.Black, fontSize = 28.sp)
            Text("media center", color = Muted, fontSize = 12.sp)
        }
        return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("LUNI://MEDIA", color = Green, fontFamily = Mono, fontWeight = FontWeight.Black, fontSize = 22.sp)
            Text("MOBILE MEDIA CENTER", color = Muted, fontFamily = Mono, fontSize = 10.sp, letterSpacing = 2.sp)
        }
        Text("● ONLINE", color = Green, fontFamily = Mono, fontSize = 11.sp)
    }
}

@Composable
private fun SearchBox(value: String, placeholder: String, onChange: (String) -> Unit, onSearch: () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val go = { keyboard?.hide(); onSearch() }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(rad(10))
            .background(Panel)
            .border(1.dp, Border, rad(10))
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (Theme.modern) "🔍" else ">", color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, color = Muted, fontFamily = Mono, fontSize = 14.sp)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = Green, fontFamily = Mono, fontSize = 14.sp),
                cursorBrush = SolidColor(Green),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { go() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .clip(rad(6))
                .background(Green)
                .clickable { go() }
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) { Text("GO", color = Bg, fontFamily = Mono, fontWeight = FontWeight.Black, fontSize = 12.sp) }
    }
}

@Composable
private fun Tabs(active: String, busy: Boolean, onSelect: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        sections.forEach { s ->
            val sel = s.label == active
            Box(
                Modifier
                    .clip(rad(8))
                    .background(if (sel) Green else Panel)
                    .border(1.dp, if (sel) Green else Border, rad(8))
                    .clickable { onSelect(s.label) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                val dot = s.label == "LIBRARY" && busy
                Text(if (dot) "LIBRARY ●" else s.label, color = if (sel) Bg else if (dot) Rec else Muted, fontFamily = Mono,
                    fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun BottomTabs(active: String, busy: Boolean, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(rad(14)).background(Panel).border(1.dp, Border, rad(14))
            .horizontalScroll(rememberScrollState()).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        sections.forEach { s ->
            val sel = s.label == active
            Column(
                Modifier.clip(rad(10)).background(if (sel) PanelHi else Color.Transparent)
                    .clickable { onSelect(s.label) }.padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(ICONS[s.label] ?: "•", fontSize = 18.sp)
                val dot = s.label == "LIBRARY" && busy
                Text(s.label.lowercase().replaceFirstChar { it.uppercase() } + if (dot) " ●" else "",
                    color = if (sel) Green else if (dot) Rec else Muted, fontSize = 10.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@Composable
internal fun ResultCard(r: MediaResult, onPlay: (Playable) -> Unit) {
    val ctx = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(rad(10))
            .background(Panel)
            .border(1.dp, Border, rad(10))
            .clickable {
                val pl = playableFor(r)
                if (pl != null) onPlay(pl) else openExternal(ctx, r.url)
            }
            .padding(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        if (r.thumb != null) {
            AsyncImage(
                model = r.thumb,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.width(112.dp).height(63.dp).clip(rad(6)).background(PanelHi)
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(r.kind, color = Muted, fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.5.sp)
            Spacer(Modifier.height(3.dp))
            Text(r.title, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                lineHeight = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (r.subtitle.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(r.subtitle, color = Muted, fontFamily = Mono, fontSize = 11.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (r.url.contains("youtube.com/watch?v=")) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val first = if (r.kind == "MUSIC") DlMode.AUDIO else DlMode.VIDEO
                    val second = if (first == DlMode.AUDIO) DlMode.VIDEO else DlMode.AUDIO
                    fun label(m: DlMode) = if (m == DlMode.AUDIO) "↓ AUDIO" else "↓ VIDEO"
                    LChip(label(first), selected = true) { Dvr.start(ctx, r.title, r.url, first); toast(ctx, "added to LIBRARY") }
                    LChip(label(second)) { Dvr.start(ctx, r.title, r.url, second); toast(ctx, "added to LIBRARY") }
                    LChip("● REC", tint = Rec) { Dvr.start(ctx, r.title, r.url, DlMode.RECORD); toast(ctx, "recording…") }
                }
            }
        }
    }
}
