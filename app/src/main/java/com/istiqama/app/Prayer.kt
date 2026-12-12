package com.istiqama.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import com.batoulapps.adhan.*
import com.batoulapps.adhan.data.DateComponents
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.text.SimpleDateFormat

val methods = listOf(
    "Всемирная исламская лига" to CalculationMethod.MUSLIM_WORLD_LEAGUE,
    "Умм аль-Кура (Мекка)" to CalculationMethod.UMM_AL_QURA,
    "Египет" to CalculationMethod.EGYPTIAN,
    "Карачи" to CalculationMethod.KARACHI
)

fun Context.prefs() = getSharedPreferences("istiqama", Context.MODE_PRIVATE)

fun prayerTimes(context: Context, day: Calendar): List<Pair<String, Date>> {
    val p = context.prefs()
    if (!p.contains("lat")) return emptyList()
    val params = methods[p.getInt("method", 0)].second.parameters
    params.madhab = if (p.getBoolean("hanafi", false)) Madhab.HANAFI else Madhab.SHAFI
    params.adjustments.fajr = p.getInt("adj0", 0)
    params.adjustments.dhuhr = p.getInt("adj1", 0)
    params.adjustments.asr = p.getInt("adj2", 0)
    params.adjustments.maghrib = p.getInt("adj3", 0)
    params.adjustments.isha = p.getInt("adj4", 0)
    val zoned = Calendar.getInstance(TimeZone.getTimeZone(p.getString("tz", TimeZone.getDefault().id)))
    zoned.timeInMillis = day.timeInMillis
    val place = Coordinates(p.getFloat("lat", 0f).toDouble(), p.getFloat("lon", 0f).toDouble())
    val t = PrayerTimes(place, DateComponents(zoned.get(Calendar.YEAR), zoned.get(Calendar.MONTH) + 1, zoned.get(Calendar.DAY_OF_MONTH)), params)
    return listOf("Фаджр" to t.fajr, "Зухр" to t.dhuhr, "Аср" to t.asr,
        "Магриб" to t.maghrib, "Иша" to t.isha)
}

fun scheduleNext(context: Context) {
    val now = System.currentTimeMillis()
    val next = (-1..1).flatMap { shift ->
        prayerTimes(context, Calendar.getInstance().apply { add(Calendar.DATE, shift) })
    }.firstOrNull { it.second.time > now + 1000 } ?: return

    val alarms = context.getSystemService(AlarmManager::class.java)
    if (Build.VERSION.SDK_INT >= 31 && !alarms.canScheduleExactAlarms()) return
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    val fire = PendingIntent.getBroadcast(context, 1,
        Intent(context, PrayerReceiver::class.java).setAction("PRAYER").putExtra("name", next.first), flags)
    val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), flags)
    alarms.setAlarmClock(AlarmManager.AlarmClockInfo(next.second.time, open), fire)
}

class PrayerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "PRAYER") {
            ContextCompat.startForegroundService(context,
                Intent(context, AzanService::class.java).putExtra("name", intent.getStringExtra("name")))
        }
        scheduleNext(context)
    }
}

fun timeFormat(context: Context) = SimpleDateFormat("HH:mm", Locale.getDefault()).apply {
    timeZone = TimeZone.getTimeZone(context.prefs().getString("tz", TimeZone.getDefault().id))
}
