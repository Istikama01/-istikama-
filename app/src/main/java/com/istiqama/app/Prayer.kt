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
    "Карачи" to CalculationMethod.KARACHI,
    "Грозный (по образцу, 1 проверенный день)" to CalculationMethod.MUSLIM_WORLD_LEAGUE
)

fun Context.prefs() = getSharedPreferences("istiqama", Context.MODE_PRIVATE)

fun prayerTimes(context: Context, day: Calendar, withSunrise: Boolean = false): List<Pair<String, Date>> {
    val p = context.prefs()
    if (!p.contains("lat")) return emptyList()
    val zone = TimeZone.getTimeZone(p.getString("tz", TimeZone.getDefault().id))
    if (p.getInt("method", 0) == 4) return groznyTimes(p, day, zone, withSunrise)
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
    return listOfNotNull("Фаджр" to t.fajr, if (withSunrise) "Восход" to t.sunrise else null, "Зухр" to t.dhuhr, "Аср" to t.asr,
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

private fun groznyTimes(p: android.content.SharedPreferences, day: Calendar, zone: TimeZone,
                        withSunrise: Boolean): List<Pair<String, Date>> {
    val lat = p.getFloat("lat", 0f).toDouble()
    val lon = p.getFloat("lon", 0f).toDouble()
    val c = Calendar.getInstance(zone).apply { timeInMillis = day.timeInMillis }
    val start = Calendar.getInstance(zone).apply {
        clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
    }
    val g = 2 * Math.PI / 365 * (c.get(Calendar.DAY_OF_YEAR) - 1)
    val dec = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g) - 0.006758 * Math.cos(2 * g) +
        0.000907 * Math.sin(2 * g) - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g)
    val eot = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g) -
        0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g))
    val noon = 720 - 4 * lon - eot + zone.getOffset(start.timeInMillis + 43200000L) / 60000.0
    val phi = Math.toRadians(lat)
    fun ha(alt: Double): Double {
        val x = (Math.sin(Math.toRadians(alt)) - Math.sin(phi) * Math.sin(dec)) / (Math.cos(phi) * Math.cos(dec))
        return Math.toDegrees(Math.acos(x.coerceIn(-1.0, 1.0))) * 4
    }
    val asrAlt = Math.toDegrees(Math.atan(1 / (1.53 + Math.tan(Math.abs(phi - dec)))))
    fun at(minutes: Double, adj: Int) = Date(start.timeInMillis + (Math.round(minutes) + adj) * 60000L)
    return listOfNotNull(
        "Фаджр" to at(noon - ha(-14.2), p.getInt("adj0", 0)),
        if (withSunrise) "Восход" to at(noon - ha(-1.15), 0) else null,
        "Зухр" to at(12 * 60.0 + 30, p.getInt("adj1", 0)),
        "Аср" to at(noon + ha(asrAlt), p.getInt("adj2", 0)),
        "Магриб" to at(noon + ha(-1.15), p.getInt("adj3", 0)),
        "Иша" to at(noon + ha(-15.9), p.getInt("adj4", 0)))
}
