package com.luni.mediacenter

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime
import java.util.Calendar

data class Reminder(val id: Int, val text: String, val hour: Int, val minute: Int, val on: Boolean)

fun fmtTime(h: Int, m: Int): String =
    "${if (h % 12 == 0) 12 else h % 12}:${m.toString().padStart(2, '0')} ${if (h < 12) "AM" else "PM"}"

fun isLateNight(hour: Int): Boolean {
    val s = Prefs.lateStart; val e = Prefs.lateEnd
    return if (s > e) hour >= s || hour < e else hour in s until e
}

object Reminders {
    private const val CHANNEL = "reminders"

    fun load(): List<Reminder> = runCatching {
        val a = JSONArray(Prefs.remindersJson.ifBlank { "[]" })
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Reminder(o.getInt("id"), o.getString("text"), o.getInt("h"), o.getInt("m"), o.optBoolean("on", true))
        }
    }.getOrDefault(emptyList())

    fun save(list: List<Reminder>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("text", it.text).put("h", it.hour).put("m", it.minute).put("on", it.on)) }
        Prefs.remindersJson = a.toString()
    }

    /** First launch: two gentle late-night nudges the user can edit or turn off. */
    fun seedIfNeeded() {
        if (Prefs.remindersSeeded) return
        save(listOf(
            Reminder(1, "It's getting late. Start winding down.", 23, 0, true),
            Reminder(2, "Go to sleep. The videos will still be there tomorrow.", 0, 30, true)
        ))
        Prefs.remindersSeeded = true
    }

    private fun pending(ctx: Context, r: Reminder): PendingIntent = PendingIntent.getBroadcast(
        ctx, r.id, Intent(ctx, ReminderReceiver::class.java).putExtra("id", r.id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun cancel(ctx: Context, r: Reminder) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx, r))
    }

    fun schedule(ctx: Context, r: Reminder) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (!r.on) { cancel(ctx, r); return }
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, r.hour); set(Calendar.MINUTE, r.minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 1000) add(Calendar.DAY_OF_YEAR, 1)
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pending(ctx, r))
    }

    fun scheduleAll(ctx: Context) { load().forEach { schedule(ctx, it) } }

    fun notify(ctx: Context, r: Reminder) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        nm.notify(9000 + r.id, android.app.Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Luni · ${fmtTime(r.hour, r.minute)}")
            .setContentText(r.text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(r.text))
            .setContentIntent(open).setAutoCancel(true).build())
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Prefs.init(ctx)
        val r = Reminders.load().firstOrNull { it.id == intent.getIntExtra("id", -1) } ?: return
        if (r.on) { Reminders.notify(ctx, r); Reminders.schedule(ctx, r) }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Prefs.init(ctx)
        Reminders.scheduleAll(ctx)
    }
}

// ───────────────────────── dashboard widget ─────────────────────────

@Composable
fun RemindersWidget() {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(Reminders.load()) }
    var adding by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var h by remember { mutableIntStateOf(23) }
    var m by remember { mutableIntStateOf(0) }
    val now = remember { LocalTime.now() }

    fun commit(new: List<Reminder>) { list = new; Reminders.save(new) }

    Column {
        if (isLateNight(now.hour)) {
            val msg = when (now.hour) {
                in 2..4 -> "It's ${fmtTime(now.hour, now.minute)}. Seriously, go to bed."
                0, 1 -> "It's past midnight. Time to wrap up."
                else -> "It's getting late. Start winding down."
            }
            Text("🌙 $msg", color = Warn, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                modifier = Modifier.padding(bottom = 8.dp))
        }
        if (list.isEmpty()) Text("no reminders yet.", color = Muted, fontFamily = Mono, fontSize = 12.sp)
        list.forEach { r ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(fmtTime(r.hour, r.minute), color = if (r.on) Green else Muted, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(r.text, color = Muted, fontFamily = Mono, fontSize = 11.sp, lineHeight = 15.sp)
                }
                LChip(if (r.on) "ON" else "OFF", selected = r.on) {
                    val n = r.copy(on = !r.on); commit(list.map { if (it.id == r.id) n else it }); Reminders.schedule(ctx, n)
                }
                Spacer(Modifier.width(6.dp))
                LChip("✕", tint = Warn) { Reminders.cancel(ctx, r); commit(list.filterNot { it.id == r.id }) }
            }
        }
        Spacer(Modifier.height(6.dp))
        if (!adding) LChip("+ ADD REMINDER") { adding = true }
        else {
            LField(text, "what should I remind you?", { text = it }, {})
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LChip("−H") { h = (h + 23) % 24 }
                LChip("+H") { h = (h + 1) % 24 }
                Text(fmtTime(h, m), color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                LChip("−5M") { m = (m + 55) % 60 }
                LChip("+5M") { m = (m + 5) % 60 }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LChip("SAVE", selected = true) {
                    val id = (list.maxOfOrNull { it.id } ?: 0) + 1
                    val r = Reminder(id, text.ifBlank { "Reminder" }, h, m, true)
                    commit(list + r); Reminders.schedule(ctx, r)
                    text = ""; adding = false
                }
                LChip("CANCEL") { adding = false }
            }
        }
    }
}
