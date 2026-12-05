package com.luni.mediacenter

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

/** Something the in-app player can play. kind = "YT" (YouTube video id in `url`'s v= param), "STREAM" (direct/HLS url) or "FILE" (something saved in LIBRARY). */
data class Playable(val title: String, val url: String, val kind: String)

fun playableFor(r: MediaResult): Playable? =
    if (r.url.contains("youtube.com/watch?v=")) Playable(r.title, r.url, if (r.kind == "MUSIC") "YTA" else "YT") else null

fun playableForUrl(url: String, title: String = "Now playing"): Playable? =
    if (url.contains("youtube.com/watch?v=")) Playable(title, url, "YT") else null

fun openExternal(ctx: android.content.Context, url: String) {
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/** mode: 0 = follow the phone, 1 = force landscape (fullscreen), 2 = force portrait. */
@Composable
private fun OrientationEffects(mode: Int, full: Boolean) {
    val ctx = LocalContext.current
    DisposableEffect(mode) {
        ctx.findActivity()?.requestedOrientation = when (mode) {
            1 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose { }
    }
    DisposableEffect(full) {
        val act = ctx.findActivity()
        if (act != null && full) {
            val c = WindowCompat.getInsetsController(act.window, act.window.decorView)
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (act != null && full) WindowCompat.getInsetsController(act.window, act.window.decorView).show(WindowInsetsCompat.Type.systemBars())
        }
    }
    // closing the player always hands rotation back to the phone
    DisposableEffect(Unit) { onDispose { ctx.findActivity()?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } }
}

@Composable
fun PlayerOverlay(item: Playable, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val dl by DlStore.items.collectAsState()
    val active = dl.firstOrNull { it.source == item.url && it.active }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var mode by remember { mutableIntStateOf(0) }
    var sleepMin by remember { mutableIntStateOf(0) }
    var speed by remember { mutableStateOf(1f) }
    var saved by remember(item.url) { mutableStateOf(Saved.has("saved", item.url)) }
    LaunchedEffect(item.url) { if (item.kind != "FILE") Saved.add("history", item) }
    LaunchedEffect(sleepMin) { if (sleepMin > 0) { delay(sleepMin * 60_000L); onClose() } }
    val full = mode == 1 || (mode == 0 && landscape)
    OrientationEffects(mode, full)
    fun toggleFull() { mode = if (full) 2 else 1 }
    BackHandler { if (full) toggleFull() else onClose() }

    Box(Modifier.fillMaxSize().background(if (full) androidx.compose.ui.graphics.Color.Black else Bg)) {
        Column(
            Modifier
                .fillMaxSize()
                .then(if (full) Modifier else Modifier.statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp))
        ) {
            if (!full) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    PlayerButton("⛶ FULL") { toggleFull() }
                    Spacer(Modifier.width(6.dp))
                    if (item.kind != "FILE") {
                        PlayerButton("OPEN IN APP") { openExternal(ctx, item.url) }
                        Spacer(Modifier.width(6.dp))
                    }
                    PlayerButton("CLOSE") { onClose() }
                }
                run {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerButton(if (saved) "🔖 SAVED" else "🔖 SAVE", if (saved) Green else Muted) {
                            if (saved) Saved.remove("saved", item.url) else Saved.add("saved", item)
                            saved = !saved
                        }
                        PlayerButton(if (sleepMin == 0) "💤 SLEEP" else "💤 ${sleepMin}m", if (sleepMin == 0) Muted else Green) {
                            sleepMin = when (sleepMin) { 0 -> 15; 15 -> 30; 30 -> 60; else -> 0 }
                        }
                        if (item.kind != "YT") PlayerButton("⏩ ${if (speed == 1f) "1" else speed.toString().removeSuffix(".0")}x") {
                            speed = when (speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; 2f -> 0.75f; else -> 1f }
                        }
                        if (item.kind == "YT") PlayerButton("🎧 AUDIO ONLY", Green) {
                            RadioPlayer.play(ctx, ytStation(item)); onClose()
                        }
                        if (active != null) {
                            val rec = active.mode == DlMode.RECORD
                            Text(
                                (if (rec) "● REC  " else "↓ SAVING  ") + fmtBytes(active.bytes) +
                                    if (!rec && active.total > 0) "  (${active.bytes * 100 / active.total}%)" else "",
                                color = Rec, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 11.sp
                            )
                            PlayerButton(if (rec) "■ STOP & SAVE" else "CANCEL", Rec) { Dvr.stop(ctx, active.id) }
                        } else if (item.kind == "FILE") {
                            // nothing to record or download for a file that's already saved
                        } else if (item.kind == "YT") {
                            PlayerButton("↓ VIDEO") { Dvr.start(ctx, item.title, item.url, DlMode.VIDEO); toast(ctx, "downloading…") }
                            PlayerButton("↓ AUDIO") { Dvr.start(ctx, item.title, item.url, DlMode.AUDIO); toast(ctx, "downloading audio…") }
                            PlayerButton("● RECORD", Rec) { Dvr.start(ctx, item.title, item.url, DlMode.RECORD); toast(ctx, "recording…") }
                        } else {
                            PlayerButton("● RECORD", Rec) { Dvr.start(ctx, item.title, item.url, DlMode.RECORD); toast(ctx, "recording started") }
                            PlayerButton("↓ SAVE") { Dvr.start(ctx, item.title, item.url, DlMode.VIDEO); toast(ctx, "saving…") }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            // one call site for the player, so it keeps playing when switching between normal and fullscreen
            val playerMod = if (full) Modifier.fillMaxSize()
            else Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(rad(10))
            if (item.kind == "YT") YouTubePlayer(item.url, playerMod) else StreamPlayer(item.url, playerMod, speed) { toggleFull() }
        }
        if (full) {
            Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) { PlayerButton("✕ EXIT FULL") { toggleFull() } }
        }
    }
}

@Composable
private fun PlayerButton(label: String, tint: Color = Muted, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(rad(8))
            .background(Panel)
            .border(1.dp, Border, rad(8))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) { Text(label, color = tint, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 10.sp) }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubePlayer(url: String, modifier: Modifier) {
    val id = url.substringAfter("v=").substringBefore("&")
    AndroidView(
        modifier = modifier,
        factory = { c ->
            WebView(c).apply {
                setBackgroundColor(0xFF000000.toInt())
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                webViewClient = WebViewClient()
                webChromeClient = WebChromeClient()
                val html = """
                    <html><body style="margin:0;background:#000">
                    <iframe width="100%" height="100%" style="border:0"
                      src="https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0"
                      allow="autoplay; encrypted-media; picture-in-picture" allowfullscreen></iframe>
                    </body></html>
                """.trimIndent()
                loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.destroy() }
    )
}

@Composable
private fun StreamPlayer(url: String, modifier: Modifier, speed: Float, onToggleFull: () -> Unit) {
    val ctx = LocalContext.current
    var error by remember(url) { mutableStateOf<String?>(null) }
    val toggle by rememberUpdatedState(onToggleFull)
    val exo = remember(url) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }
    LaunchedEffect(speed, exo) { exo.setPlaybackSpeed(speed) }
    DisposableEffect(exo) {
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                error = "can't play this stream (${e.errorCodeName}). it may be offline or geo-blocked."
            }
        }
        exo.addListener(listener)
        onDispose {
            exo.removeListener(listener)
            exo.release()
        }
    }
    Box(modifier.background(androidx.compose.ui.graphics.Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                PlayerView(c).apply {
                    player = exo
                    useController = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT   // scales to whatever size it's given
                    setFullscreenButtonClickListener { toggle() }
                }
            }
        )
        error?.let {
            Text(it, color = Warn, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomStart).padding(10.dp))
        }
    }
}
