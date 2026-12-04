package com.luni.mediacenter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.schabi.newpipe.extractor.MediaFormat as NpFormat

/** Entry points the UI calls. Everything heavy runs in [DvrService] so it keeps going with the screen off. */
object Dvr {
    const val ACT_START = "com.luni.mediacenter.DVR_START"
    const val ACT_STOP = "com.luni.mediacenter.DVR_STOP"
    const val ACT_STOP_ALL = "com.luni.mediacenter.DVR_STOP_ALL"

    fun isYouTube(url: String) = "youtube.com/" in url || "youtu.be/" in url

    fun start(ctx: Context, title: String, url: String, mode: DlMode): String {
        val app = ctx.applicationContext
        DlStore.init(app); Prefs.init(app)
        val id = UUID.randomUUID().toString()
        val kind = if (isYouTube(url)) "YT" else "STREAM"
        DlStore.add(DlItem(id = id, title = title.ifBlank { url }, kind = kind, source = url, mode = mode, state = DlState.QUEUED))
        ContextCompat.startForegroundService(app, Intent(app, DvrService::class.java).setAction(ACT_START).putExtra("id", id))
        return id
    }

    fun stop(ctx: Context, id: String) {
        ctx.startService(Intent(ctx, DvrService::class.java).setAction(ACT_STOP).putExtra("id", id))
    }

    fun delete(ctx: Context, item: DlItem) {
        item.uri?.let { u ->
            runCatching {
                val uri = Uri.parse(u)
                if (uri.scheme == "content") ctx.contentResolver.delete(uri, null, null) else File(uri.path ?: "").delete()
            }
        }
        DlStore.remove(item.id)
    }
}

class DvrService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = ConcurrentHashMap<String, Job>()
    private var wl: PowerManager.WakeLock? = null
    private val nm by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        DlStore.init(this); Prefs.init(this)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads & recordings", NotificationManager.IMPORTANCE_LOW))
        scope.launch { while (isActive) { delay(2000); if (jobs.isNotEmpty()) nm.notify(NOTIF, buildNotif()) } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = buildNotif()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(NOTIF, n)
        when (intent?.action) {
            Dvr.ACT_START -> intent.getStringExtra("id")?.let { startJob(it) }
            Dvr.ACT_STOP -> intent.getStringExtra("id")?.let { jobs[it]?.cancel() }
            Dvr.ACT_STOP_ALL -> jobs.values.forEach { it.cancel() }
        }
        if (jobs.isEmpty()) shutDown()
        return START_NOT_STICKY
    }

    // Android 15 limits how long "data sync" services can run; stop cleanly (recordings are kept).
    override fun onTimeout(startId: Int, fgsType: Int) { jobs.values.forEach { it.cancel() } }

    override fun onDestroy() {
        scope.cancel()
        runCatching { wl?.release() }
        super.onDestroy()
    }

    private fun startJob(id: String) {
        if (jobs.containsKey(id)) return
        if (wl == null) {
            wl = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "luni:dvr")
        }
        if (wl?.isHeld == false) wl?.acquire(5 * 60 * 60 * 1000L)
        val job = scope.launch(start = CoroutineStart.LAZY) { runJob(applicationContext, id) }
        jobs[id] = job
        job.invokeOnCompletion {
            jobs.remove(id)
            if (jobs.isEmpty()) shutDown() else nm.notify(NOTIF, buildNotif())
        }
        job.start()
    }

    private fun shutDown() {
        runCatching { if (wl?.isHeld == true) wl?.release() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotif(): Notification {
        val act = DlStore.items.value.filter { it.active }
        val text = if (act.isEmpty()) "Starting…" else act.joinToString("\n") {
            (if (it.mode == DlMode.RECORD) "● " else "↓ ") + it.title.take(40) + "  " + fmtBytes(it.bytes)
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, DvrService::class.java).setAction(Dvr.ACT_STOP_ALL), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Luni DVR")
            .setContentText(text.lineSequence().first())
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_delete), "STOP ALL", stop).build())
            .build()
    }

    companion object {
        private const val CHANNEL = "dvr"
        private const val NOTIF = 4242
    }
}

// ───────────────────────── the actual work ─────────────────────────

private fun workDir(ctx: Context): File =
    (ctx.getExternalFilesDir("dvr") ?: File(ctx.filesDir, "dvr")).also { it.mkdirs() }

private fun safeName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), " ").replace(Regex("\\s+"), " ").trim().take(80).ifEmpty { "recording" }

private fun extForContentType(ct: String): Pair<String, String> = when {
    ct.startsWith("audio/mpeg") -> "mp3" to "audio/mpeg"
    "aac" in ct -> "aac" to "audio/aac"
    "ogg" in ct -> "ogg" to "audio/ogg"
    ct.startsWith("video/mp4") -> "mp4" to "video/mp4"
    else -> "ts" to "video/mp2t"
}

private fun directFileType(url: String, ct: String): Pair<String, String> {
    val ext = url.substringBefore('?').substringAfterLast('.', "").lowercase().takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) }
    if (ext != null) {
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        if (mime != null) return ext to mime
    }
    return extForContentType(ct)
}

private suspend fun runJob(ctx: Context, id: String) {
    val item = DlStore.get(id) ?: return
    val part = File(workDir(ctx), "$id.part")
    var ext = "mp4"
    var mime = "video/mp4"
    var keep = item.mode == DlMode.RECORD   // on stop: keep what was recorded (downloads are discarded)
    var lastTick = 0L

    fun tick(bytes: Long, total: Long, base: Long = 0) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTick < 400) return
        lastTick = now
        DlStore.update(id, save = false) { it.copy(bytes = base + bytes, total = if (total >= 0) base + total else -1) }
    }

    try {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        if (Prefs.wifiOnly && cm.isActiveNetworkMetered) error("Wi-Fi only is turned on in settings")
        DlStore.update(id) { it.copy(state = DlState.RUNNING) }
        val limitMs = (if (Prefs.recMinutes <= 0) 240 else Prefs.recMinutes) * 60_000L

        if (item.kind == "YT") {
            val info = withContext(Dispatchers.IO) { Yt.info(item.source) }
            info.name?.takeIf { it.isNotBlank() }?.let { n -> DlStore.update(id, save = false) { it.copy(title = n) } }
            if (Yt.isLive(info)) {
                val hls = info.hlsUrl
                if (hls.isNullOrBlank()) error("this live stream has no recordable feed")
                ext = "ts"; mime = "video/mp2t"; keep = true
                DlStore.update(id, save = false) { it.copy(mode = DlMode.RECORD) }
                FileOutputStream(part).use { recordHls(hls, it, limitMs) { b -> tick(b, -1) } }
            } else if (item.mode == DlMode.AUDIO) {
                val a = Yt.pickAudio(info) ?: error("no audio stream found for this video")
                ext = a.format?.suffix ?: "m4a"
                mime = a.format?.mimeType ?: "audio/mp4"
                FileOutputStream(part).use { httpDownload(a.content, it) { b, t -> tick(b, t) } }
            } else {
                val hd = if (Prefs.videoQuality == "BEST") Yt.pickHdVideo(info) else null
                val aud = if (hd != null) Yt.pickAudio(info) else null
                if (hd != null && aud != null && aud.format == NpFormat.M4A) {
                    val af = File(part.parentFile, "$id.a")
                    val vf = File(part.parentFile, "$id.v")
                    try {
                        FileOutputStream(af).use { httpDownload(aud.content, it) { b, t -> tick(b, t) } }
                        val audioBytes = af.length()
                        FileOutputStream(vf).use { httpDownload(hd.content, it) { b, t -> tick(b, t, audioBytes) } }
                        DlStore.update(id, save = false) { it.copy(total = -1) }
                        withContext(Dispatchers.IO) { muxMp4(vf, af, part) }
                    } finally { af.delete(); vf.delete() }
                } else {
                    val cap = if (Prefs.videoQuality == "360") 360 else 720
                    val v = Yt.pickMuxed(info, cap) ?: error("no downloadable video stream found")
                    FileOutputStream(part).use { httpDownload(v.content, it) { b, t -> tick(b, t) } }
                }
            }
        } else {
            val pr = probe(item.source)
            if (pr.hls) {
                ext = "ts"; mime = "video/mp2t"; keep = true
                val ms = if (item.mode == DlMode.RECORD) limitMs else 240 * 60_000L
                FileOutputStream(part).use { recordHls(item.source, it, ms) { b -> tick(b, -1) } }
            } else if (item.mode == DlMode.RECORD) {
                extForContentType(pr.contentType).let { ext = it.first; mime = it.second }
                keep = true
                FileOutputStream(part).use { recordRaw(item.source, it, limitMs) { b -> tick(b, -1) } }
            } else {
                directFileType(item.source, pr.contentType).let { ext = it.first; mime = it.second }
                FileOutputStream(part).use { httpDownload(item.source, it) { b, t -> tick(b, t) } }
            }
        }
        withContext(Dispatchers.IO) { finish(ctx, id, part, ext, mime, null) }
    } catch (e: CancellationException) {
        withContext(NonCancellable + Dispatchers.IO) {
            if (keep && part.length() > 0) finish(ctx, id, part, ext, mime, null)
            else { part.delete(); DlStore.update(id) { it.copy(state = DlState.CANCELED, endedAt = System.currentTimeMillis()) } }
        }
        throw e
    } catch (e: Exception) {
        withContext(NonCancellable + Dispatchers.IO) {
            if (keep && part.length() > 0) finish(ctx, id, part, ext, mime, "stopped early: ${e.message}")
            else {
                part.delete()
                DlStore.update(id) {
                    it.copy(state = DlState.FAILED, error = e.message ?: e.javaClass.simpleName, endedAt = System.currentTimeMillis())
                }
            }
        }
    }
}

/** Moves the finished temp file into Downloads/Luni so it shows up in the Files app and gallery. */
private fun finish(ctx: Context, id: String, file: File, ext: String, mime: String, note: String?) {
    val item = DlStore.get(id) ?: run { file.delete(); return }
    val size = file.length()
    val stamp = if (item.mode == DlMode.RECORD) "_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) else ""
    val name = safeName(item.title) + stamp + "." + ext
    try {
        val uri = saveToDownloads(ctx, file, name, mime)
        DlStore.update(id) {
            it.copy(state = DlState.DONE, uri = uri, mime = mime, bytes = size, total = size, error = note, endedAt = System.currentTimeMillis())
        }
    } catch (e: Exception) {
        file.delete()
        DlStore.update(id) {
            it.copy(state = DlState.FAILED, error = "couldn't save the file (${e.message})", endedAt = System.currentTimeMillis())
        }
    }
}

private fun saveToDownloads(ctx: Context, src: File, name: String, mime: String): String {
    if (Build.VERSION.SDK_INT >= 29) {
        val res = ctx.contentResolver
        val cv = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Luni")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = res.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: error("MediaStore refused the new file")
        try {
            val out = res.openOutputStream(uri) ?: error("couldn't open the new file")
            out.use { o -> src.inputStream().use { it.copyTo(o) } }
            cv.clear(); cv.put(MediaStore.Downloads.IS_PENDING, 0)
            res.update(uri, cv, null, null)
        } catch (e: Exception) {
            runCatching { res.delete(uri, null, null) }
            throw e
        }
        src.delete()
        return uri.toString()
    }
    // Android 8/9: keep it in the app's own Movies folder (no storage permission needed)
    val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: ctx.filesDir, "Luni").also { it.mkdirs() }
    var dest = File(dir, name)
    var n = 1
    while (dest.exists()) dest = File(dir, name.substringBeforeLast('.') + " (${n++})." + name.substringAfterLast('.'))
    if (!src.renameTo(dest)) { src.copyTo(dest); src.delete() }
    return Uri.fromFile(dest).toString()
}
