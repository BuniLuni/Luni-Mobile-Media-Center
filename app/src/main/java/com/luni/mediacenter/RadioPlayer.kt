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
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RadioState(
    val station: Station? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val song: String? = null,
    val error: String? = null,
    val sleepMin: Int = 0
)

private const val STREAM_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

/** ExoPlayer media sources with a browser user agent (YouTube's servers can refuse the default one). */
internal fun streamSources(ctx: Context) = DefaultMediaSourceFactory(ctx).setDataSourceFactory(
    DefaultHttpDataSource.Factory().setUserAgent(STREAM_UA).setAllowCrossProtocolRedirects(true)
)

/** A YouTube video played as audio in the radio player (its `url` is the youtube.com/watch?v= link). */
fun Station.isYt() = url.contains("youtube.com/watch?v=")

fun ytThumb(url: String): String =
    "https://i.ytimg.com/vi/${url.substringAfter("v=").substringBefore("&")}/mqdefault.jpg"

fun ytStation(p: Playable) = Station(p.title, p.url, ytThumb(p.url), "")

/** What the service should load: [uri] is the real stream (for YouTube it's the resolved audio url). */
internal class PlayRequest(val st: Station, val uri: String, val artist: String)

private class Resolved(val uri: String, val artist: String?)

/** Blocking (network): turns a YouTube watch link into a playable audio url. */
private fun resolveYt(watch: String): Resolved {
    val i = Yt.info(watch)
    val uploader = i.uploaderName?.takeIf { it.isNotBlank() }
    if (Yt.isLive(i)) i.hlsUrl?.takeIf { it.isNotBlank() }?.let { return Resolved(it, uploader) }
    val a = Yt.pickAudio(i) ?: error("no audio stream found")
    return Resolved(a.content, uploader)
}

/** What the UI talks to. The real player lives in [RadioService] so audio keeps playing with the screen off. */
object RadioPlayer {
    val state = MutableStateFlow(RadioState())
    internal var pending: PlayRequest? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var resolving: Job? = null
    internal val resolvingNow: Boolean get() = resolving?.isActive == true

    /** Plays a radio station, or a YouTube video as audio, in the same background player. */
    fun play(ctx: Context, st: Station) {
        val app = ctx.applicationContext
        Prefs.init(app)
        Prefs.put("lastStation", listOf(st.name, st.url, st.logo ?: "").joinToString("\n"))
        resolving?.cancel()
        RadioService.instance?.player?.run { stop(); clearMediaItems() }
        if (st.isYt()) {
            state.value = RadioState(station = st, buffering = true)
            Saved.add("history", Playable(st.name, st.url, "YTA"))
            resolving = scope.launch {
                try {
                    val r = withContext(Dispatchers.IO) { resolveYt(st.url) }
                    val shown = st.copy(info = r.artist.orEmpty())
                    state.value = RadioState(station = shown, buffering = true)
                    begin(app, PlayRequest(shown, r.uri, r.artist ?: "YouTube"))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    state.value = RadioState(station = st, error = "couldn't load this YouTube audio (${e.message?.take(80)}).")
                }
            }
        } else {
            state.value = RadioState(station = st, buffering = true)
            begin(app, PlayRequest(st, st.url, "Internet radio"))
        }
    }

    private fun begin(app: Context, req: PlayRequest) {
        val svc = RadioService.instance
        if (svc != null) { svc.start(req.st, req.uri, req.artist); return }
        pending = req
        try { app.startService(Intent(app, RadioService::class.java)) }
        catch (e: Exception) {
            pending = null
            state.value = RadioState(station = req.st, error = "couldn't start the audio player (${e.message?.take(60)}).")
        }
    }

    fun lastStation(): Station? {
        val p = Prefs.s("lastStation").split("\n")
        if (p.size < 3 || p[1].isBlank()) return null
        return Station(p[0], p[1], p[2].ifBlank { null }, "")
    }

    /** Pause/resume; if nothing is loaded, starts the last thing you listened to. */
    fun toggle(ctx: Context) {
        if (resolvingNow) return
        val p = RadioService.instance?.player
        if (p != null && p.mediaItemCount > 0) {
            if (p.isPlaying) p.pause()
            else { if (p.playbackState == Player.STATE_ENDED) p.seekTo(0); p.play() }
        } else lastStation()?.let { play(ctx, it) }
    }

    fun stop() {
        resolving?.cancel()
        val svc = RadioService.instance
        if (svc != null) svc.shutdown() else state.value = RadioState()
    }

    fun seekTo(ms: Long) { RadioService.instance?.player?.seekTo(ms.coerceAtLeast(0)) }

    fun seekBy(ms: Long) {
        val p = RadioService.instance?.player ?: return
        val end = p.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        p.seekTo((p.currentPosition + ms).coerceIn(0, end))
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
        val http = DefaultHttpDataSource.Factory().setUserAgent(STREAM_UA).setAllowCrossProtocolRedirects(true)
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(http))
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
                val yt = RadioPlayer.state.value.station?.isYt() == true
                RadioPlayer.state.value = RadioPlayer.state.value.copy(
                    playing = false, buffering = false,
                    error = if (yt) "couldn't play this audio (${error.errorCodeName}). try another one."
                    else "couldn't play this station (${error.errorCodeName}). try another one."
                )
                RadioWidget.refresh(this@RadioService)
            }
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val r = super.onStartCommand(intent, flags, startId)
        RadioPlayer.pending?.let { RadioPlayer.pending = null; start(it.st, it.uri, it.artist) }
        return r
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    // keep playing when the app is swiped away, like a real radio. only stop if nothing is playing.
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    fun start(st: Station, uri: String = st.url, artist: String = "Internet radio") {
        val md = MediaMetadata.Builder().setTitle(st.name).setArtist(artist)
            .apply { st.logo?.let { setArtworkUri(Uri.parse(it)) } }.build()
        player.setMediaItem(MediaItem.Builder().setUri(uri).setMediaMetadata(md).build())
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
            playing = player.isPlaying,
            buffering = player.playbackState == Player.STATE_BUFFERING || RadioPlayer.resolvingNow,
            song = song, error = if (RadioPlayer.resolvingNow) cur.error else null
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
