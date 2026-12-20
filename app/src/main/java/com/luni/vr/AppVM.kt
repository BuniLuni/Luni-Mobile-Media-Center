package com.luni.vr

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppVM(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("luni_vr", 0)

    var channels by mutableStateOf<List<Media>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var playlistUrl by mutableStateOf(prefs.getString("playlist", PRESETS[0].second)!!)
    var favorites by mutableStateOf(decode(prefs.getString("favs", "")))
    var recents by mutableStateOf(decode(prefs.getString("recents", "")))
    var locals by mutableStateOf(decode(prefs.getString("locals", "")))
    var query by mutableStateOf("")
    var group by mutableStateOf("All")
    var queue by mutableStateOf<List<Media>>(emptyList())
    var index by mutableIntStateOf(-1)

    var weather by mutableStateOf<Weather?>(null)
    var news by mutableStateOf<List<Headline>>(emptyList())
    var cityMsg by mutableStateOf<String?>(null)
    var recordings by mutableStateOf<List<Media>>(emptyList())

    val nowPlaying: Media? get() = queue.getOrNull(index)

    val groups by derivedStateOf {
        listOf("All") + channels.map { it.group }.distinct().sorted()
    }
    val filtered by derivedStateOf {
        val q = query.trim()
        channels.filter {
            (group == "All" || it.group == group) && (q.isEmpty() || it.title.contains(q, true))
        }
    }

    init { loadPlaylist(); loadWeather(); loadNews(); refreshRecordings() }

    fun loadWeather() {
        viewModelScope.launch {
            try {
                weather = withContext(Dispatchers.IO) {
                    fetchWeather(
                        prefs.getString("wx_name", "Pueblo, Colorado")!!,
                        prefs.getString("wx_lat", "38.2544")!!.toDouble(),
                        prefs.getString("wx_lon", "-104.6091")!!.toDouble()
                    )
                }
            } catch (_: Exception) {}
        }
    }

    fun loadNews() {
        viewModelScope.launch {
            try { news = withContext(Dispatchers.IO) { fetchNews() } } catch (_: Exception) {}
        }
    }

    fun setCity(q: String) {
        viewModelScope.launch {
            cityMsg = "Looking up…"
            try {
                val g = withContext(Dispatchers.IO) { geocode(q) }
                if (g == null) cityMsg = "Couldn't find \"$q\"."
                else {
                    prefs.edit().putString("wx_name", g.first).putString("wx_lat", g.second.toString())
                        .putString("wx_lon", g.third.toString()).apply()
                    cityMsg = "Weather set to ${g.first}."
                    loadWeather()
                }
            } catch (_: Exception) { cityMsg = "Couldn't reach the weather service." }
        }
    }

    fun refreshRecordings() {
        val files = Rec.dir(app).listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: emptyList()
        recordings = files.map {
            Media(it.nameWithoutExtension, Uri.fromFile(it).toString(), null, "%.0f MB".format(it.length() / 1048576.0), true)
        }
    }

    fun removeRecording(m: Media) {
        runCatching { File(Uri.parse(m.url).path!!).delete() }
        refreshRecordings()
    }

    fun loadPlaylist(url: String = playlistUrl) {
        playlistUrl = url
        prefs.edit().putString("playlist", url).apply()
        loading = true; error = null; group = "All"
        viewModelScope.launch {
            try {
                val list = withContext(Dispatchers.IO) { parseM3u(fetchText(url)) }
                channels = list
                if (list.isEmpty()) error = "That playlist has no channels in it."
            } catch (e: Exception) {
                error = "Couldn't load the playlist: ${e.message ?: "network problem"}"
            }
            loading = false
        }
    }

    fun play(list: List<Media>, i: Int) {
        if (i !in list.indices) return
        queue = list; index = i
        val m = list[i]
        recents = (listOf(m) + recents.filter { it.url != m.url }).take(20)
        prefs.edit().putString("recents", encode(recents)).apply()
    }

    fun next() { if (index + 1 < queue.size) play(queue, index + 1) }
    fun prev() { if (index > 0) play(queue, index - 1) }
    fun stop() { index = -1; queue = emptyList() }

    fun isFav(m: Media) = favorites.any { it.url == m.url }
    fun toggleFav(m: Media) {
        favorites = if (isFav(m)) favorites.filter { it.url != m.url } else listOf(m) + favorites
        prefs.edit().putString("favs", encode(favorites)).apply()
    }

    fun addLocals(uris: List<Uri>) {
        val added = uris.mapNotNull { uri ->
            try {
                app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            var name = uri.lastPathSegment ?: "Media file"
            try {
                app.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && col >= 0) name = c.getString(col)
                }
            } catch (_: Exception) {}
            if (locals.any { it.url == uri.toString() }) null
            else Media(name.substringBeforeLast("."), uri.toString(), null, "My files", true)
        }
        locals = locals + added
        prefs.edit().putString("locals", encode(locals)).apply()
    }

    fun removeLocal(m: Media) {
        locals = locals.filter { it.url != m.url }
        prefs.edit().putString("locals", encode(locals)).apply()
    }
}
