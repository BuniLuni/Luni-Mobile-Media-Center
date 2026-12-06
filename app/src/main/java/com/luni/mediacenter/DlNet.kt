package com.luni.mediacenter

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMuxer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.nio.ByteBuffer
import org.schabi.newpipe.extractor.MediaFormat as NpFormat

private const val DL_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

// ───────────────────────── plain HTTP helpers ─────────────────────────

/** Opens a connection and follows redirects by hand (HttpURLConnection won't switch http <-> https on its own). */
internal fun connect(url0: String, range: String? = null, readTimeout: Int = 20_000): HttpURLConnection {
    var url = url0
    repeat(6) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = readTimeout
        c.instanceFollowRedirects = false
        c.setRequestProperty("User-Agent", DL_UA)
        if (range != null) c.setRequestProperty("Range", range)
        val code = c.responseCode
        if (code in intArrayOf(301, 302, 303, 307, 308)) {
            val loc = c.getHeaderField("Location") ?: error("redirect without a location")
            url = URL(URL(url), loc).toString()
            c.disconnect()
            return@repeat
        }
        return c
    }
    error("too many redirects")
}

internal fun getText(url: String): String {
    val c = connect(url)
    try {
        if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally { c.disconnect() }
}

private fun getBytes(url: String): ByteArray {
    val c = connect(url)
    try {
        if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
        val bo = ByteArrayOutputStream()
        c.inputStream.use { it.copyTo(bo) }
        return bo.toByteArray()
    } finally { c.disconnect() }
}

/** Copies until EOF, the deadline, or cancellation. Runs inside withContext so ensureActive() sees the job. */
private fun CoroutineScope.pump(input: InputStream, out: OutputStream, deadline: Long, onChunk: (Int) -> Unit): Long {
    val buf = ByteArray(64 * 1024)
    var n = 0L
    while (true) {
        ensureActive()
        if (System.currentTimeMillis() >= deadline) break
        val r = input.read(buf)
        if (r < 0) break
        out.write(buf, 0, r)
        n += r
        onChunk(r)
    }
    return n
}

/**
 * Downloads a file in 8 MB range requests (YouTube's servers throttle one giant request but not chunked ones).
 * Falls back to a single stream when the server ignores Range.
 * onProgress(bytesSoFar, totalOrMinus1)
 */
suspend fun httpDownload(url: String, out: OutputStream, onProgress: (Long, Long) -> Unit): Unit =
    withContext(Dispatchers.IO) {
        val chunk = 8L * 1024 * 1024
        var pos = 0L
        var total = -1L
        while (true) {
            ensureActive()
            val c = connect(url, "bytes=$pos-${pos + chunk - 1}")
            try {
                val code = c.responseCode
                if (code == 200) {
                    if (pos != 0L) error("server stopped supporting ranged downloads")
                    total = c.contentLengthLong
                    var done = 0L
                    pump(c.inputStream, out, Long.MAX_VALUE) { done += it; onProgress(done, total) }
                    return@withContext
                }
                if (code != 206) error("HTTP $code")
                c.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull()?.let { total = it }
                val start = pos
                var inChunk = 0L
                val n = pump(c.inputStream, out, Long.MAX_VALUE) { inChunk += it; onProgress(start + inChunk, total) }
                pos = start + n
                onProgress(pos, total)
                if (n == 0L || (total in 0..pos) || (total < 0 && n < chunk)) return@withContext
            } finally { c.disconnect() }
        }
    }

// ───────────────────────── HLS recorder (IPTV + live YouTube) ─────────────────────────

private data class HlsSeg(val seq: Long, val url: String)
private class MediaPl(val segs: List<HlsSeg>, val target: Int, val ended: Boolean, val encrypted: Boolean, val fmp4: Boolean)

private fun resolveUrl(base: String, ref: String) = URL(URL(base), ref).toString()

private fun pickVariant(base: String, master: String): String {
    var best = -1L
    var bestUrl: String? = null
    var pendingBw = -1L
    val bw = Regex("[:,]BANDWIDTH=(\\d+)")
    for (raw in master.lineSequence()) {
        val l = raw.trim()
        when {
            l.startsWith("#EXT-X-STREAM-INF") -> pendingBw = bw.find(l)?.groupValues?.get(1)?.toLongOrNull() ?: 0
            l.isEmpty() || l.startsWith("#") -> {}
            pendingBw >= 0 -> {
                if (pendingBw > best) { best = pendingBw; bestUrl = resolveUrl(base, l) }
                pendingBw = -1
            }
        }
    }
    return bestUrl ?: error("no playable variant in this playlist")
}

private fun parseMedia(base: String, text: String): MediaPl {
    var seq = 0L; var target = 6; var ended = false; var enc = false; var map = false
    val segs = mutableListOf<HlsSeg>()
    for (raw in text.lineSequence()) {
        val l = raw.trim()
        when {
            l.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> seq = l.substringAfter(':').trim().toLongOrNull() ?: 0
            l.startsWith("#EXT-X-TARGETDURATION:") -> target = l.substringAfter(':').trim().toIntOrNull() ?: 6
            l.startsWith("#EXT-X-ENDLIST") -> ended = true
            l.startsWith("#EXT-X-KEY:") -> if (!l.contains("METHOD=NONE")) enc = true
            l.startsWith("#EXT-X-MAP:") -> map = true
            l.isEmpty() || l.startsWith("#") -> {}
            else -> { segs += HlsSeg(seq, resolveUrl(base, l)); seq++ }
        }
    }
    return MediaPl(segs, target, ended, enc, map)
}

/**
 * Records an HLS stream by pulling every new segment and appending it to [out] (result is a playable .ts file).
 * A live stream runs until cancelled or [maxMs] passes; an on-demand playlist ends by itself.
 */
suspend fun recordHls(url: String, out: OutputStream, maxMs: Long, onBytes: (Long) -> Unit): Unit =
    withContext(Dispatchers.IO) {
        var mediaUrl = url
        var text = getText(mediaUrl)
        if ("#EXT-X-STREAM-INF" in text) { mediaUrl = pickVariant(mediaUrl, text); text = getText(mediaUrl) }
        val deadline = if (maxMs > 0) System.currentTimeMillis() + maxMs else Long.MAX_VALUE
        var lastSeq = -1L
        var total = 0L
        var first = true
        var reloadFails = 0
        var segFails = 0
        while (true) {
            ensureActive()
            val pl = parseMedia(mediaUrl, text)
            if (pl.encrypted) error("this stream is encrypted, so it can't be recorded")
            if (pl.fmp4) error("this stream uses fMP4 segments, which aren't supported yet")
            var segs = pl.segs
            if (first) {
                if (!pl.ended && segs.size > 3) segs = segs.takeLast(3) // live: start near the live edge
                first = false
            }
            for (s in segs) {
                if (s.seq <= lastSeq) continue
                ensureActive()
                if (System.currentTimeMillis() >= deadline) return@withContext
                var data: ByteArray? = null
                for (attempt in 1..3) {
                    try { data = getBytes(s.url); break } catch (e: Exception) { ensureActive(); delay(500) }
                }
                lastSeq = s.seq
                if (data == null) {
                    if (++segFails > 12) error("too many segments failed to download")
                    continue
                }
                segFails = 0
                out.write(data)
                total += data.size
                onBytes(total)
            }
            if (pl.ended) return@withContext
            delay((pl.target * 500L).coerceIn(1000L, 6000L))
            try { text = getText(mediaUrl); reloadFails = 0 } catch (e: Exception) {
                ensureActive()
                if (++reloadFails > 5) {
                    if (total > 0) return@withContext          // the stream just ended
                    error("couldn't reload the stream (${e.message})")
                }
            }
        }
    }

// ───────────────────────── non-HLS streams (radio, raw TS, direct files) ─────────────────────────

class Probe(val hls: Boolean, val contentType: String)

suspend fun probe(url: String): Probe = withContext(Dispatchers.IO) {
    if (url.substringBefore('?').lowercase().endsWith(".m3u8")) return@withContext Probe(true, "application/vnd.apple.mpegurl")
    val c = connect(url)
    try {
        if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
        val ct = c.contentType.orEmpty().lowercase()
        if ("mpegurl" in ct) return@withContext Probe(true, ct)
        if (ct.isEmpty() || ct.startsWith("text/") || "octet" in ct) {
            val buf = ByteArray(7)
            var n = 0
            val input = c.inputStream
            while (n < 7) { val r = input.read(buf, n, 7 - n); if (r < 0) break; n += r }
            if (n == 7 && String(buf) == "#EXTM3U") return@withContext Probe(true, ct)
        }
        Probe(false, ct)
    } finally { c.disconnect() }
}

/** Records a continuous stream (internet radio, raw MPEG-TS) until cancelled or [maxMs] passes. */
suspend fun recordRaw(url: String, out: OutputStream, maxMs: Long, onBytes: (Long) -> Unit): Unit =
    withContext(Dispatchers.IO) {
        val c = connect(url, readTimeout = 30_000)
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            val deadline = if (maxMs > 0) System.currentTimeMillis() + maxMs else Long.MAX_VALUE
            var total = 0L
            try { pump(c.inputStream, out, deadline) { total += it; onBytes(total) } } catch (e: SocketTimeoutException) { /* stream went quiet: treat as ended */ }
        } finally { c.disconnect() }
    }

// ───────────────────────── YouTube (via NewPipeExtractor) ─────────────────────────

private object NpDownloader : Downloader() {
    override fun execute(request: Request): Response {
        val c = URL(request.url()).openConnection() as HttpURLConnection
        c.requestMethod = request.httpMethod()
        c.connectTimeout = 15_000
        c.readTimeout = 25_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", DL_UA)
        request.headers().forEach { (k, vals) ->
            vals.forEachIndexed { i, v -> if (i == 0) c.setRequestProperty(k, v) else c.addRequestProperty(k, v) }
        }
        request.dataToSend()?.let { data -> c.doOutput = true; c.outputStream.use { it.write(data) } }
        val code = c.responseCode
        if (code == 429) { c.disconnect(); throw ReCaptchaException("YouTube asked for a captcha / rate limited us", request.url()) }
        val stream = if (code in 200..399) c.inputStream else c.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        val headers = HashMap<String, List<String>>()
        c.headerFields.forEach { (k, v) -> if (k != null && v != null) headers[k] = v }
        val finalUrl = c.url.toString()
        val msg = c.responseMessage ?: ""
        c.disconnect()
        return Response(code, msg, headers, body, finalUrl)
    }
}

object Yt {
    private var ready = false

    @Synchronized private fun init() {
        if (!ready) { NewPipe.init(NpDownloader, Localization("en", "US")); ready = true }
    }

    fun info(url: String): StreamInfo { init(); return StreamInfo.getInfo(ServiceList.YouTube, url) }

    /** Short clips (<= 70 s; up to 3 min if there are too few) found through NewPipe's YouTube search. */
    fun searchShortClips(query: String): List<MediaResult> {
        init()
        val ex = ServiceList.YouTube.getSearchExtractor(query, listOf("videos"), "")
        ex.fetchPage()
        val items = ex.initialPage.items.filterIsInstance<StreamInfoItem>().filter { it.url.contains("v=") }
        fun clip(i: StreamInfoItem): MediaResult {
            val id = i.url.substringAfter("v=").substringBefore("&")
            return MediaResult("SHORT", i.name, i.uploaderName.orEmpty(), "https://www.youtube.com/watch?v=$id", "https://i.ytimg.com/vi/$id/hqdefault.jpg")
        }
        val strict = items.filter { it.duration in 1..70 }
        return (if (strict.size >= 5) strict else items.filter { it.duration in 1..180 }).map { clip(it) }
    }

    fun isLive(i: StreamInfo) = i.streamType == StreamType.LIVE_STREAM || i.streamType == StreamType.AUDIO_LIVE_STREAM

    private fun res(v: VideoStream) = v.resolution.takeWhile { it.isDigit() }.toIntOrNull() ?: 0

    /** Video + audio in one file (YouTube usually offers these up to 360p/720p). */
    fun pickMuxed(i: StreamInfo, maxHeight: Int): VideoStream? {
        val all = i.videoStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        return all.filter { res(it) <= maxHeight }.maxByOrNull { res(it) } ?: all.minByOrNull { res(it) }
    }

    /** HD video-only stream (mp4/h264 so Android can merge it). */
    fun pickHdVideo(i: StreamInfo): VideoStream? =
        i.videoOnlyStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.format == NpFormat.MPEG_4 }
            .maxByOrNull { res(it) }

    fun pickAudio(i: StreamInfo, preferM4a: Boolean = true): AudioStream? {
        val all = i.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        val m4a = all.filter { it.format == NpFormat.M4A }
        return (if (preferM4a && m4a.isNotEmpty()) m4a else all).maxByOrNull { it.averageBitrate }
    }
}

// ───────────────────────── merge HD video + audio into one MP4 ─────────────────────────

fun muxMp4(video: File, audio: File, out: File) {
    val vEx = MediaExtractor().apply { setDataSource(video.path) }
    val aEx = MediaExtractor().apply { setDataSource(audio.path) }
    val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    try {
        fun trackOf(ex: MediaExtractor, prefix: String): Int {
            for (i in 0 until ex.trackCount) {
                if (ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME).orEmpty().startsWith(prefix)) return i
            }
            error("no $prefix track found while merging")
        }
        val vi = trackOf(vEx, "video/"); val ai = trackOf(aEx, "audio/")
        vEx.selectTrack(vi); aEx.selectTrack(ai)
        val vt = muxer.addTrack(vEx.getTrackFormat(vi))
        val at = muxer.addTrack(aEx.getTrackFormat(ai))
        muxer.start()
        val buf = ByteBuffer.allocate(4 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        fun write(ex: MediaExtractor, track: Int) {
            buf.clear()
            val n = ex.readSampleData(buf, 0)
            if (n < 0) return
            val key = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
            info.set(0, n, ex.sampleTime, key)
            muxer.writeSampleData(track, buf, info)
            ex.advance()
        }
        // interleave by timestamp so the result seeks and streams normally
        while (true) {
            val vtime = vEx.sampleTime; val atime = aEx.sampleTime
            if (vtime < 0 && atime < 0) break
            if (vtime >= 0 && (atime < 0 || vtime <= atime)) write(vEx, vt) else write(aEx, at)
        }
        muxer.stop()
    } finally {
        runCatching { muxer.release() }
        vEx.release(); aEx.release()
    }
}
