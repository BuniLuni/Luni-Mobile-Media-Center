package com.luni.vr

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(vm: AppVM) {
    val item = vm.nowPlaying ?: return
    val ctx = LocalContext.current
    var err by remember(item) { mutableStateOf<String?>(null) }
    var fill by remember { mutableStateOf(false) }

    val player = remember {
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent("Mozilla/5.0 (Linux; Android 12; Quest 3S) LuniVR/1.0")
        ExoPlayer.Builder(ctx)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, http)))
            .build()
    }
    DisposableEffect(Unit) { onDispose { player.release() } }
    DisposableEffect(player, item) {
        val l = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                err = "This stream won't play (${error.errorCodeName}). Try another channel."
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    LaunchedEffect(item) {
        err = null
        player.setMediaItem(MediaItem.fromUri(item.url))
        player.prepare()
        player.playWhenReady = true
    }
    BackHandler { vm.stop() }

    val recordingThis = Rec.title == item.title

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    this.player = player
                    useController = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                }
            },
            update = { it.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT },
            modifier = Modifier.fillMaxSize()
        )
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color(0x88000000)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            RoundBtn(Icons.Rounded.ArrowBack, "Back") { vm.stop() }
            Text(item.title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), color = Color.White)
            if (recordingThis) {
                Text("REC ${"%.1f".format(Rec.size / 1048576.0)} MB", fontSize = 18.sp, color = Color(0xFFFF7A7A))
            }
            if (!item.local) {
                RoundBtn(
                    if (recordingThis) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                    "Record", tint = Color(0xFFFF5C5C)
                ) {
                    if (recordingThis) Rec.stop()
                    else if (!Rec.active()) Rec.launch(ctx, item.url, item.title)
                }
            }
            RoundBtn(if (fill) Icons.Rounded.FitScreen else Icons.Rounded.AspectRatio, "Fit or fill") { fill = !fill }
            if (vm.queue.size > 1) {
                RoundBtn(Icons.Rounded.SkipPrevious, "Previous") { vm.prev() }
                RoundBtn(Icons.Rounded.SkipNext, "Next") { vm.next() }
            }
        }
        err?.let {
            Text(it, fontSize = 22.sp, color = C.Peach,
                modifier = Modifier.align(Alignment.Center).background(Color(0xCC000000)).padding(24.dp))
        }
    }
}

@Composable
private fun RoundBtn(icon: ImageVector, desc: String, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp).vr(CircleShape, onClick).background(Color(0x55FFFFFF)),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(30.dp)) }
}
