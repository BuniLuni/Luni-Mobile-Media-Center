package com.luni.vr

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Records live streams (HLS or raw) and downloads direct media links into the app's Recordings folder. */
object Rec {
    var title by mutableStateOf<String?>(null)
    var size by mutableLongStateOf(0L)
    var version by mutableIntStateOf(0)
    var message by mutableStateOf<String?>(null)

    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun dir(ctx: Context): File =
        (ctx.getExternalFilesDir("Recordings") ?: File(ctx.filesDir, "Recordings")).also { it.mkdirs() }

    fun active() = job?.isActive == true

    fun launch(ctx: Context, url: String, name: String) {
        ContextCompat.startForegroundService(
            ctx, Intent(ctx, RecordService::class.java).putExtra("url", url).putExtra("title", name)
        )
    }

    fun stop() { job?.cancel() }

    fun start(ctx: Context, url: String, name: String, onDone: () -> Unit): Boolean {
        if (active()) return false
        val safe = name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "Recording" }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val ext = url.substringBefore("?").substringAfterLast('.', "").lowercase()
            .takeIf { it in setOf("mp4", "mkv", "mp3", "m4a", "webm", "aac", "flac", "ogg") } ?: "ts"
        val out = File(dir(ctx), "$safe $stamp.$ext")
        title = name; size = 0; message = null
        job = scope.launch {
            try {
                capture(url, out)
            } catch (_: CancellationException) {
            } catch (e: Exception) {
                message = "Recording stopped: ${e.message ?: "connection lost"}"
            } finally {
                withContext(NonCancellable + Dispatchers.Main) {
                    title = null; version++; onDone()
                }
            }
        }
        return true
    }

    private fun resolve(base: String, ref: String): String = URI(base).resolve(ref).toString()

    private fun copy(input: InputStream, os: OutputStream, alive: () -> Boolean) {
        val buf = ByteArray(64 * 1024)
        while (alive()) {
            val n = input.read(buf)
            if (n < 0) break
            os.write(buf, 0, n)
            size += n
        }
    }

    private suspend fun capture(url: String, out: File) {
        val alive = currentCoroutineContext().let { c -> { c.isActive } }
        val first = httpCall(url)
        val ct = first.header("Content-Type").orEmpty().lowercase()
        val hls = url.substringBefore("?").endsWith(".m3u8") || ct.contains("mpegurl")
        if (!hls) {
            first.use { r -> out.outputStream().buffered().use { os -> r.body?.byteStream()?.let { copy(it, os, alive) } } }
            return
        }
        first.close()
        var mediaUrl = url
        val top = fetchText(url)
        if (top.contains("#EXT-X-STREAM-INF")) {
            val lines = top.lines()
            val i = lines.indexOfFirst { it.startsWith("#EXT-X-STREAM-INF") }
            mediaUrl = resolve(url, lines.drop(i + 1).first { it.isNotBlank() && !it.startsWith("#") }.trim())
        }
        val seen = HashSet<String>()
        var failures = 0
        out.outputStream().buffered().use { os ->
            while (alive()) {
                try {
                    val pl = fetchText(mediaUrl)
                    for (raw in pl.lines()) {
                        val s = raw.trim()
                        if (s.isEmpty() || s.startsWith("#")) continue
                        val seg = resolve(mediaUrl, s)
                        if (!seen.add(seg)) continue
                        httpCall(seg).use { r -> r.body?.byteStream()?.let { copy(it, os, alive) } }
                        if (!alive()) return
                    }
                    failures = 0
                    if (pl.contains("#EXT-X-ENDLIST")) return
                } catch (e: Exception) {
                    if (++failures > 5) throw e
                }
                delay(3000)
            }
        }
    }
}

class RecordService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("rec", "Recording", NotificationManager.IMPORTANCE_LOW))
        val title = intent?.getStringExtra("title") ?: "stream"
        val n = Notification.Builder(this, "rec")
            .setContentTitle("Recording $title")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true).build()
        startForeground(1, n)
        val url = intent?.getStringExtra("url")
        if (url == null || !Rec.start(this, url, title) { stopSelf() }) stopSelf()
        return START_NOT_STICKY
    }
}
