package com.luni.mediacenter

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.runBlocking
import java.time.LocalTime
import kotlin.concurrent.thread
import kotlin.math.roundToInt

// Real Android home-screen widgets (long-press the home screen -> Widgets -> Luni).
// They follow the color theme you picked in the app.

private fun palette(ctx: Context): Palette {
    Prefs.init(ctx)
    return PALETTES.firstOrNull { it.name == Prefs.theme } ?: PALETTES[0]
}

private fun openApp(ctx: Context, tab: String): PendingIntent = PendingIntent.getActivity(
    ctx, tab.hashCode(),
    Intent(ctx, MainActivity::class.java).putExtra("tab", tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
)

private fun RemoteViews.tintBackground(bgId: Int, p: Palette) {
    setInt(bgId, "setColorFilter", p.panel.toArgb())
    setInt(bgId, "setImageAlpha", 235)
}

// ───────────────────────── weather ─────────────────────────

class WeatherAppWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        Prefs.init(ctx)
        render(ctx, mgr, ids, cached())
        val pending = goAsync()
        thread {
            try {
                val wx = runBlocking { runCatching { fetchWeather(Prefs.wxLat, Prefs.wxLon, Prefs.wxUnit) }.getOrNull() }
                if (wx != null) { cache(wx); render(ctx, mgr, ids, cached()) }
            } finally { pending.finish() }
        }
    }

    companion object {
        private class Snap(val glyph: String, val temp: String, val desc: String, val range: String)

        private fun cache(w: Wx) {
            val (g, d) = wxLook(w.code, w.isDay)
            val today = w.days.firstOrNull()
            val range = if (today != null) "H ${today.hi.roundToInt()}°  L ${today.lo.roundToInt()}°" else ""
            Prefs.put("wxWidget", listOf(g, "${w.temp.roundToInt()}°${w.unit}", d, range).joinToString("|"))
        }

        private fun cached(): Snap {
            val p = Prefs.s("wxWidget").split("|")
            return if (p.size == 4) Snap(p[0], p[1], p[2], p[3]) else Snap("🌡️", "--°", "tap to open", "")
        }

        /** Called by the dashboard after it loads the weather, so the home screen widget updates right away. */
        fun push(ctx: Context, wx: Wx) {
            Prefs.init(ctx); cache(wx)
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, WeatherAppWidget::class.java))
            if (ids.isNotEmpty()) render(ctx, mgr, ids, cached())
        }

        private fun render(ctx: Context, mgr: AppWidgetManager, ids: IntArray, s: Snap) {
            val p = palette(ctx)
            val h = LocalTime.now().hour
            val greeting = when (h) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..20 -> "Good evening"; else -> "Good night" }
            val name = Prefs.s("name", "Luni").ifBlank { "Luni" }
            for (id in ids) {
                val rv = RemoteViews(ctx.packageName, R.layout.widget_weather)
                rv.tintBackground(R.id.wbg, p)
                rv.setTextViewText(R.id.greet, "$greeting, $name")
                rv.setTextViewText(R.id.glyph, s.glyph)
                rv.setTextViewText(R.id.temp, s.temp)
                rv.setTextViewText(R.id.desc, s.desc)
                rv.setTextViewText(R.id.range, s.range)
                rv.setTextViewText(R.id.place, "📍 ${Prefs.wxName}")
                rv.setTextColor(R.id.greet, p.muted.toArgb())
                rv.setTextColor(R.id.temp, p.accent.toArgb())
                rv.setTextColor(R.id.desc, p.accent.toArgb())
                rv.setTextColor(R.id.range, p.muted.toArgb())
                rv.setTextColor(R.id.place, p.muted.toArgb())
                rv.setOnClickPendingIntent(R.id.wroot, openApp(ctx, "HOME"))
                mgr.updateAppWidget(id, rv)
            }
        }

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, WeatherAppWidget::class.java))
            if (ids.isNotEmpty()) { Prefs.init(ctx); render(ctx, mgr, ids, cached()) }
        }
    }
}

// ───────────────────────── radio controller ─────────────────────────

class RadioWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) { refresh(ctx) }

    override fun onReceive(ctx: Context, intent: Intent) {
        Prefs.init(ctx)
        when (intent.action) {
            ACT_TOGGLE -> RadioPlayer.toggle(ctx)
            ACT_STOP -> RadioPlayer.stop()
            else -> super.onReceive(ctx, intent)
        }
    }

    companion object {
        const val ACT_TOGGLE = "com.luni.mediacenter.RADIO_TOGGLE"
        const val ACT_STOP = "com.luni.mediacenter.RADIO_STOP"

        private fun action(ctx: Context, a: String) = PendingIntent.getBroadcast(
            ctx, a.hashCode(), Intent(ctx, RadioWidget::class.java).setAction(a),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, RadioWidget::class.java))
            if (ids.isEmpty()) return
            val p = palette(ctx)
            val s = RadioPlayer.state.value
            val last = RadioPlayer.lastStation()
            val name = s.station?.name ?: last?.name ?: "No station yet"
            val line = when {
                s.station == null && last != null -> "tap ▶ to resume"
                s.station == null -> "open RADIO in the app"
                s.error != null -> "couldn't play this station"
                s.buffering -> "buffering…"
                else -> s.song ?: if (s.playing) "live" else "paused"
            }
            for (id in ids) {
                val rv = RemoteViews(ctx.packageName, R.layout.widget_radio)
                rv.tintBackground(R.id.rbg, p)
                rv.setTextViewText(R.id.rname, name)
                rv.setTextViewText(R.id.rsong, line)
                rv.setTextViewText(R.id.rplay, if (s.playing || s.buffering) "⏸" else "▶")
                rv.setTextColor(R.id.rlabel, p.muted.toArgb())
                rv.setTextColor(R.id.rname, p.accent.toArgb())
                rv.setTextColor(R.id.rsong, p.muted.toArgb())
                rv.setTextColor(R.id.rplay, p.accent.toArgb())
                rv.setTextColor(R.id.rstop, p.warn.toArgb())
                rv.setOnClickPendingIntent(R.id.rplay, action(ctx, ACT_TOGGLE))
                rv.setOnClickPendingIntent(R.id.rstop, action(ctx, ACT_STOP))
                rv.setOnClickPendingIntent(R.id.rname, openApp(ctx, "RADIO"))
                rv.setOnClickPendingIntent(R.id.rsong, openApp(ctx, "RADIO"))
                mgr.updateAppWidget(id, rv)
            }
        }
    }
}

// ───────────────────────── quick launch ─────────────────────────

class QuickAppWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) { refresh(ctx) }

    companion object {
        private val CELLS = listOf(
            Triple(R.id.q1, "🎬\nShorts", "SHORTS"), Triple(R.id.q2, "📺\nTV", "IPTV"), Triple(R.id.q3, "📻\nRadio", "RADIO"),
            Triple(R.id.q4, "🎙️\nPodcasts", "PODCASTS"), Triple(R.id.q5, "📰\nNews", "NEWS"), Triple(R.id.q6, "🏠\nHome", "HOME")
        )

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, QuickAppWidget::class.java))
            if (ids.isEmpty()) return
            val p = palette(ctx)
            for (id in ids) {
                val rv = RemoteViews(ctx.packageName, R.layout.widget_quick)
                rv.tintBackground(R.id.qbg, p)
                for ((viewId, label, tab) in CELLS) {
                    rv.setTextViewText(viewId, label)
                    rv.setTextColor(viewId, p.accent.toArgb())
                    rv.setOnClickPendingIntent(viewId, openApp(ctx, tab))
                }
                mgr.updateAppWidget(id, rv)
            }
        }
    }
}

/** Refreshes every Luni home screen widget (called when the color theme or weather location changes). */
fun refreshHomeWidgets(ctx: Context) {
    WeatherAppWidget.refresh(ctx); RadioWidget.refresh(ctx); QuickAppWidget.refresh(ctx)
}
