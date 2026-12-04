package com.luni.mediacenter

import android.content.Intent
import android.net.Uri
import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
    if (r.url.contains("youtube.com/watch?v=")) Playable(r.title, r.url, "YT") else null

fun playableForUrl(url: String, title: String = "Now playing"): Playable? =
    if (url.contains("youtube.com/watch?v=")) Playable(title, url, "YT") else null

fun openExternal(ctx: android.content.Context, url: String) {
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
fun PlayerOverlay(item: Playable, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val dl by DlStore.items.collectAsState()
    val active = dl.firstOrNull { it.source == item.url && it.active }
    BackHandler { onClose() }
    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.title, color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            if (item.kind != "FILE") {
                PlayerButton("OPEN IN APP") { openExternal(ctx, item.url) }
                Spacer(Modifier.width(6.dp))
            }
            PlayerButton("CLOSE") { onClose() }
        }
        if (item.kind != "FILE") {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (active != null) {
                    val rec = active.mode == DlMode.RECORD
                    Text(
                        (if (rec) "● REC  " else "↓ SAVING  ") + fmtBytes(active.bytes) +
                            if (!rec && active.total > 0) "  (${active.bytes * 100 / active.total}%)" else "",
                        color = Rec, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 11.sp
                    )
                    PlayerButton(if (rec) "■ STOP & SAVE" else "CANCEL", Rec) { Dvr.stop(ctx, active.id) }
                    PlayerButton("LIBRARY") { onClose() }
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
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (item.kind == "YT") YouTubePlayer(item.url) else StreamPlayer(item.url)
        }
    }
}

@Composable
private fun PlayerButton(label: String, tint: Color = Muted, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Panel)
            .border(1.dp, Border, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) { Text(label, color = tint, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 10.sp) }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubePlayer(url: String) {
    val id = url.substringAfter("v=").substringBefore("&")
    AndroidView(
        modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(10.dp)),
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
private fun StreamPlayer(url: String) {
    val ctx = LocalContext.current
    var error by remember(url) { mutableStateOf<String?>(null) }
    val exo = remember(url) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }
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
    Column(Modifier.fillMaxWidth()) {
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(10.dp)),
            factory = { c -> PlayerView(c).apply { player = exo; useController = true } }
        )
        error?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = Warn, fontFamily = Mono, fontSize = 12.sp)
        }
    }
}
