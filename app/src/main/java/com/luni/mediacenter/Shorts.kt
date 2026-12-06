package com.luni.mediacenter

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import androidx.media3.common.PlaybackException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

private val shortUrlCache = HashMap<String, String>()

/** Resolves a direct playable url for a Short (so it plays natively, with none of YouTube's page around it). */
private suspend fun directUrl(watchUrl: String): String? = withContext(Dispatchers.IO) {
    shortUrlCache[watchUrl] ?: runCatching {
        val info = Yt.info(watchUrl)
        Yt.pickMuxed(info, 720)?.content
    }.getOrNull()?.also { shortUrlCache[watchUrl] = it }
}

private fun interestList(): List<String> =
    Prefs.interests.split(',').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("funny") }

private val FEEDS = listOf("FOR YOU", "FUNNY", "GAMING", "MUSIC", "SCIENCE", "SPORTS", "COOKING", "ANIMALS", "SATISFYING")

/** Full-screen vertical feed: swipe up/down, nothing but the video (no likes, comments or sidebars). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShortsOverlay(onClose: () -> Unit) {
    val ctx = LocalContext.current
    BackHandler { onClose() }
    var feed by remember { mutableStateOf("FOR YOU") }
    var clips by remember { mutableStateOf<List<MediaResult>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var round by remember { mutableStateOf(0) }
    var lastErr by remember { mutableStateOf<String?>(null) }

    suspend fun fetch(): List<MediaResult> {
        val topics = if (feed == "FOR YOU") interestList().shuffled().take(3) else listOf(feed.lowercase())
        val all = coroutineScope {
            topics.map { t ->
                async { runCatching { searchShorts(t) }.onFailure { lastErr = it.message }.getOrDefault(emptyList()) }
            }.awaitAll().flatten()
        }
        return all.distinctBy { it.url }.shuffled()
    }

    LaunchedEffect(feed) {
        loading = true; error = null; clips = emptyList(); round = 0
        val r = fetch()
        clips = r
        if (r.isEmpty()) error = "couldn't find any shorts right now. check your connection and try another feed." +
            (lastErr?.let { "\n\n($it)" } ?: "")
        loading = false
    }

    val pager = rememberPagerState { clips.size }

    // keep the feed endless: when you get close to the end, fetch more
    LaunchedEffect(pager, clips.size) {
        snapshotFlow { pager.currentPage }.collect { p ->
            if (clips.isNotEmpty() && p >= clips.size - 3) {
                val more = fetch().filter { n -> clips.none { it.url == n.url } }
                if (more.isNotEmpty()) clips = clips + more
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (loading) CircularProgressIndicator(color = Green, modifier = Modifier.align(Alignment.Center))
        error?.let {
            Text(it, color = Warn, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.align(Alignment.Center).padding(32.dp))
        }
        if (clips.isNotEmpty()) {
            VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 0) { page ->
                val clip = clips[page]
                ShortPage(clip, active = pager.settledPage == page)
            }
        }
        // top bar: close + feed chips
        Column(
            Modifier.fillMaxWidth().statusBarsPadding()
                .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FEEDS.forEach { f -> LChip(f, selected = feed == f) { feed = f } }
                }
                Spacer(Modifier.padding(start = 8.dp))
                LChip("✕ CLOSE") { onClose() }
            }
        }
        // bottom: title + small save button
        val cur = clips.getOrNull(pager.currentPage)
        if (cur != null) {
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().navigationBarsPadding()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                    .padding(start = 16.dp, end = 12.dp, top = 24.dp, bottom = 16.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Column(Modifier.weight(1f)) {
                    Text(cur.title, color = Color.White, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (cur.subtitle.isNotEmpty()) Text(cur.subtitle, color = Color(0xCCFFFFFF), fontFamily = Mono, fontSize = 11.sp, maxLines = 1)
                }
                Spacer(Modifier.padding(start = 8.dp))
                LChip("↓") { Dvr.start(ctx, cur.title, cur.url, DlMode.VIDEO); toast(ctx, "saving to LIBRARY") }
            }
        }
    }
}

@Composable
private fun ShortPage(clip: MediaResult, active: Boolean) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(clip.thumb, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        if (active) ShortPlayer(clip.url)
    }
}

/** Native player for one Short; falls back to YouTube's embed if the direct stream can't be resolved. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ShortPlayer(watchUrl: String) {
    val ctx = LocalContext.current
    var src by remember(watchUrl) { mutableStateOf<String?>(null) }
    var failed by remember(watchUrl) { mutableStateOf(false) }
    var paused by remember(watchUrl) { mutableStateOf(false) }

    LaunchedEffect(watchUrl) {
        val u = directUrl(watchUrl)
        if (u == null) failed = true else src = u
    }

    val s = src
    if (s != null && !failed) {
        val exo = remember(s) {
            ExoPlayer.Builder(ctx).setMediaSourceFactory(streamSources(ctx)).build().apply {
                setMediaItem(MediaItem.fromUri(s)); repeatMode = Player.REPEAT_MODE_ONE
                prepare(); playWhenReady = true
            }
        }
        DisposableEffect(exo) {
            // if the direct stream is refused or broken, drop to YouTube's embedded player instead of a black screen
            val l = object : Player.Listener { override fun onPlayerError(error: PlaybackException) { failed = true } }
            exo.addListener(l)
            onDispose { exo.removeListener(l); exo.release() }
        }
        LaunchedEffect(paused) { exo.playWhenReady = !paused }
        AndroidView(
            modifier = Modifier.fillMaxSize().clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { paused = !paused },
            factory = { c -> PlayerView(c).apply { player = exo; useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; setShutterBackgroundColor(android.graphics.Color.TRANSPARENT) } }
        )
        if (paused) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("▶", color = Color.White, fontSize = 56.sp) }
    } else if (failed) {
        val id = watchUrl.substringAfter("v=").substringBefore("&")
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                WebView(c).apply {
                    setBackgroundColor(0xFF000000.toInt())
                    settings.javaScriptEnabled = true; settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    webViewClient = WebViewClient(); webChromeClient = WebChromeClient()
                    val html = """<html><body style="margin:0;background:#000"><iframe width="100%" height="100%" style="border:0"
                        src="https://www.youtube.com/embed/$id?autoplay=1&controls=0&loop=1&playlist=$id&playsinline=1&rel=0&modestbranding=1"
                        allow="autoplay; encrypted-media"></iframe></body></html>"""
                    loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "utf-8", null)
                }
            },
            onRelease = { it.destroy() }
        )
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
    }
}
