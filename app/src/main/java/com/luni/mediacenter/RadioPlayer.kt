package com.luni.mediacenter

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.flow.MutableStateFlow

data class RadioState(
    val station: Station? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val song: String? = null,
    val error: String? = null,
    val sleepMin: Int = 0
)

/** What the UI talks to. The real player lives in [RadioService] so audio keeps playing with the screen off. */
object RadioPlayer {
    val state = MutableStateFlow(RadioState())
    internal var pending: Station? = null

    fun play(ctx: Context, st: Station) {
        val app = ctx.applicationContext
        Prefs.init(app)
        Prefs.put("lastStation", listOf(st.name, st.url, st.logo ?: "").joinToString("\n"))
        state.value = RadioState(station = st, buffering = true)
        val svc = RadioService.instance
        if (svc != null) svc.start(st)
        else { pending = st; app.startService(Intent(app, RadioService::class.java)) }
    }

    fun lastStation(): Station? {
        val p = Prefs.s("lastStation").split("\n")
        if (p.size < 3 || p[1].isBlank()) return null
        return Station(p[0], p[1], p[2].ifBlank { null }, "")
    }

    /** Pause/resume; if nothing is loaded, starts the last station you listened to. */
    fun toggle(ctx: Context) {
        val p = RadioService.instance?.player
        if (p != null && p.mediaItemCount > 0) { if (p.isPlaying) p.pause() else p.play() }
        else lastStation()?.let { play(ctx, it) }
    }

    fun stop() {
        val svc = RadioService.instance
        if (svc != null) svc.shutdown() else state.value = RadioState()
    }

    fun setSleep(min: Int) {
        RadioService.instance?.setSleep(min)
        state.value = state.value.copy(sleepMin = min)
    }
}

class RadioService : MediaSessionService() {
    companion object { @Volatile var instance: RadioService? = null }

    lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())
    private val sleepRunnable = Runnable { shutdown() }

    override fun onCreate() {
        super.onCreate()
        instance = this
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        session = MediaSession.Builder(this, player).build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = sync()
            override fun onPlaybackStateChanged(playbackState: Int) = sync()
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = sync()
            override fun onPlayerError(error: PlaybackException) {
                RadioPlayer.state.value = RadioPlayer.state.value.copy(
                    playing = false, buffering = false,
                    error = "couldn't play this station (${error.errorCodeName}). try another one."
                )
                RadioWidget.refresh(this@RadioService)
            }
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val r = super.onStartCommand(intent, flags, startId)
        RadioPlayer.pending?.let { RadioPlayer.pending = null; start(it) }
        return r
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    // keep playing when the app is swiped away, like a real radio. only stop if nothing is playing.
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    fun start(st: Station) {
        val md = MediaMetadata.Builder().setTitle(st.name).setArtist("Internet radio")
            .apply { st.logo?.let { setArtworkUri(Uri.parse(it)) } }.build()
        player.setMediaItem(MediaItem.Builder().setUri(st.url).setMediaMetadata(md).build())
        player.prepare()
        player.play()
    }

    fun setSleep(min: Int) {
        handler.removeCallbacks(sleepRunnable)
        if (min > 0) handler.postDelayed(sleepRunnable, min * 60_000L)
    }

    fun shutdown() {
        handler.removeCallbacks(sleepRunnable)
        player.stop()
        player.clearMediaItems()
        RadioPlayer.state.value = RadioState()
        RadioWidget.refresh(this)
        stopSelf()
    }

    private fun sync() {
        val cur = RadioPlayer.state.value
        val title = player.mediaMetadata.title?.toString()
        val song = title?.takeIf { it.isNotBlank() && it != cur.station?.name }
        RadioPlayer.state.value = cur.copy(
            playing = player.isPlaying, buffering = player.playbackState == Player.STATE_BUFFERING,
            song = song, error = null
        )
        RadioWidget.refresh(this)
    }

    override fun onDestroy() {
        handler.removeCallbacks(sleepRunnable)
        instance = null
        session?.run { player.release(); release() }
        session = null
        RadioPlayer.state.value = RadioState()
        RadioWidget.refresh(this)
        super.onDestroy()
    }
}
