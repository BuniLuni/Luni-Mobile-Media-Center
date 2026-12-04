package com.luni.mediacenter

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/** VIDEO / AUDIO = one-off download, RECORD = capture a live stream until stopped (or the time limit). */
enum class DlMode { VIDEO, AUDIO, RECORD }
enum class DlState { QUEUED, RUNNING, DONE, FAILED, CANCELED }

data class DlItem(
    val id: String,
    val title: String,
    val kind: String,          // "YT" or "STREAM"
    val source: String,        // the url this came from
    val mode: DlMode,
    val state: DlState,
    val bytes: Long = 0,
    val total: Long = -1,
    val uri: String? = null,   // where the finished file lives (content:// or file://)
    val mime: String = "video/mp4",
    val error: String? = null,
    val startedAt: Long = System.currentTimeMillis(),
    val endedAt: Long = 0
) {
    val active get() = state == DlState.QUEUED || state == DlState.RUNNING

    fun toJson() = JSONObject()
        .put("id", id).put("title", title).put("kind", kind).put("source", source)
        .put("mode", mode.name).put("state", state.name).put("bytes", bytes).put("total", total)
        .put("uri", uri ?: JSONObject.NULL).put("mime", mime).put("error", error ?: JSONObject.NULL)
        .put("startedAt", startedAt).put("endedAt", endedAt)

    companion object {
        fun fromJson(o: JSONObject) = DlItem(
            id = o.getString("id"), title = o.optString("title"), kind = o.optString("kind", "STREAM"),
            source = o.optString("source"), mode = runCatching { DlMode.valueOf(o.getString("mode")) }.getOrDefault(DlMode.VIDEO),
            state = runCatching { DlState.valueOf(o.getString("state")) }.getOrDefault(DlState.FAILED),
            bytes = o.optLong("bytes"), total = o.optLong("total", -1),
            uri = if (o.isNull("uri")) null else o.optString("uri"),
            mime = o.optString("mime", "video/mp4"),
            error = if (o.isNull("error")) null else o.optString("error"),
            startedAt = o.optLong("startedAt"), endedAt = o.optLong("endedAt")
        )
    }
}

/** The list behind the LIBRARY tab. Lives in the process, saved to SharedPreferences whenever something finishes. */
object DlStore {
    private var prefs: SharedPreferences? = null
    val items = MutableStateFlow<List<DlItem>>(emptyList())

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("dl", Context.MODE_PRIVATE)
        prefs = p
        val loaded = mutableListOf<DlItem>()
        runCatching {
            val arr = JSONArray(p.getString("items", "[]"))
            for (i in 0 until arr.length()) loaded += DlItem.fromJson(arr.getJSONObject(i))
        }
        // anything still "running" from a previous process died with it
        items.value = loaded.map {
            if (it.active) it.copy(state = DlState.FAILED, error = "app was closed while this was running") else it
        }
    }

    private fun persist() {
        val arr = JSONArray()
        items.value.forEach { arr.put(it.toJson()) }
        prefs?.edit()?.putString("items", arr.toString())?.apply()
    }

    fun add(item: DlItem) { items.update { listOf(item) + it }; persist() }

    fun get(id: String) = items.value.firstOrNull { it.id == id }

    /** Progress ticks pass save = false so we don't write to disk several times a second. */
    fun update(id: String, save: Boolean = true, f: (DlItem) -> DlItem) {
        items.update { list -> list.map { if (it.id == id) f(it) else it } }
        if (save) persist()
    }

    fun remove(id: String) { items.update { l -> l.filterNot { it.id == id } }; persist() }

    fun clear(pred: (DlItem) -> Boolean) { items.update { l -> l.filterNot(pred) }; persist() }
}

/** Small settings object. Values are read fresh each time a job starts. */
object Prefs {
    private var p: SharedPreferences? = null
    fun init(ctx: Context) { if (p == null) p = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE) }

    /** "360", "720" or "BEST" (best = separate HD video + audio, merged on the phone). */
    var videoQuality: String
        get() = p?.getString("vq", "720") ?: "720"
        set(v) { p?.edit()?.putString("vq", v)?.apply() }

    /** Recording time limit in minutes. 0 = until you stop it (capped at 4 hours so Android doesn't kill the service). */
    var recMinutes: Int
        get() = p?.getInt("recMin", 60) ?: 60
        set(v) { p?.edit()?.putInt("recMin", v)?.apply() }

    var wifiOnly: Boolean
        get() = p?.getBoolean("wifiOnly", false) ?: false
        set(v) { p?.edit()?.putBoolean("wifiOnly", v)?.apply() }

    var favs: Set<String>
        get() = p?.getStringSet("favs", emptySet())?.toSet() ?: emptySet()
        set(v) { p?.edit()?.putStringSet("favs", v)?.apply() }

    /** Saved IPTV playlists as "name|url" lines. */
    var lists: List<Pair<String, String>>
        get() = (p?.getString("lists", "") ?: "").lines().filter { '|' in it }
            .map { it.substringBefore('|') to it.substringAfter('|') }
        set(v) { p?.edit()?.putString("lists", v.joinToString("\n") { "${it.first.replace('|', ' ')}|${it.second}" })?.apply() }

    /** The playlist url the IPTV tab should open with. */
    var activePlaylist: String
        get() = p?.getString("activePlaylist", "") ?: ""
        set(v) { p?.edit()?.putString("activePlaylist", v)?.apply() }

    // ---- generic string/int access for newer features (theme, weather, widgets, reminders) ----
    fun s(key: String, def: String = ""): String = p?.getString(key, def) ?: def
    fun put(key: String, value: String) { p?.edit()?.putString(key, value)?.apply() }
    fun i(key: String, def: Int): Int = p?.getInt(key, def) ?: def
    fun putInt(key: String, value: Int) { p?.edit()?.putInt(key, value)?.apply() }

    var theme: String get() = s("theme", "TERMINAL"); set(v) = put("theme", v)
    var startTab: String get() = s("startTab", "HOME"); set(v) = put("startTab", v)
    var newsTopic: String get() = s("newsTopic", "TOP"); set(v) = put("newsTopic", v)
    /** Comma separated topics that feed the recommended videos widget and SHORTS. */
    var interests: String get() = s("interests", "trending videos, music, technology"); set(v) = put("interests", v)
    var wxName: String get() = s("wxName", "Pueblo, CO"); set(v) = put("wxName", v)
    var wxLat: String get() = s("wxLat", "38.2544"); set(v) = put("wxLat", v)
    var wxLon: String get() = s("wxLon", "-104.6091"); set(v) = put("wxLon", v)
    /** "F" or "C" */
    var wxUnit: String get() = s("wxUnit", "F"); set(v) = put("wxUnit", v)
    /** Dashboard layout as "ID:1,ID:0,..." (1 = shown). Order = order on screen. */
    var widgets: String get() = s("widgets", ""); set(v) = put("widgets", v)
    var lateStart: Int get() = i("lateStart", 23); set(v) = putInt("lateStart", v)
    var lateEnd: Int get() = i("lateEnd", 5); set(v) = putInt("lateEnd", v)
    var notes: String get() = s("notes", ""); set(v) = put("notes", v)
    var remindersJson: String get() = s("reminders", ""); set(v) = put("reminders", v)
    var remindersSeeded: Boolean get() = s("remSeeded", "") == "1"; set(v) = put("remSeeded", if (v) "1" else "")
}
