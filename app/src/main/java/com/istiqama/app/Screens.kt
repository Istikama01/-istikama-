package com.istiqama.app

import android.Manifest
import android.hardware.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Qibla
import kotlinx.coroutines.delay
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.roundToInt

val lightTheme = mutableStateOf(false)
private val gold = Color(0xFFD8B66B)

fun appColors(light: Boolean): ColorScheme {
    val bg = Color(if (light) 0xFFEDF1E9 else 0xFF0B1412)
    val panel = Color(if (light) 0xFFFFFFFF else 0xFF14231F)
    val text = Color(if (light) 0xFF1B2B23 else 0xFFF4F3E9)
    val muted = Color(if (light) 0xFF617268 else 0xFFA9B8AE)
    val accent = if (light) Color(0xFF7A5C16) else gold
    return (if (light) lightColorScheme() else darkColorScheme()).copy(
        primary = accent, onPrimary = bg, background = bg, surface = bg,
        onBackground = text, onSurface = text, onSurfaceVariant = muted,
        surfaceContainer = panel, surfaceContainerHighest = panel,
        secondaryContainer = accent.copy(alpha = 0.25f), onSecondaryContainer = text)
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val today = remember(version) { prayerTimes(context, Calendar.getInstance()) }
    val next = (-1..1).flatMap {
        prayerTimes(context, Calendar.getInstance().apply { add(Calendar.DATE, it) })
    }.firstOrNull { it.second.time > now }
    val format = SimpleDateFormat("HH:mm", Locale.getDefault())
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        findLocation(context) { version++ }
    }

    Panel {
        Text("Следующий намаз", color = MaterialTheme.colorScheme.primary)
        if (next == null) Text("Определите местоположение") else {
            val left = (next.second.time - now) / 1000
            Text(next.first, style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Serif)
            Text(String.format("%02d:%02d:%02d", left / 3600, left / 60 % 60, left % 60),
                style = MaterialTheme.typography.displayMedium)
        }
    }
    today.forEach { (name, time) ->
        ListItem(headlineContent = { Text(name) }, trailingContent = { Text(format.format(time)) })
        HorizontalDivider()
    }
    Button(
        onClick = {
            ask.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS))
        },
        modifier = Modifier.padding(16.dp).fillMaxWidth()
    ) { Text("Определить местоположение") }
}

@Composable
fun QiblaScreen() {
    val context = LocalContext.current
    val prefs = context.prefs()
    if (!prefs.contains("lat")) {
        Panel { Text("Сначала определите местоположение на главной.") }
        return
    }
    val lat = prefs.getFloat("lat", 0f)
    val lon = prefs.getFloat("lon", 0f)
    val bearing = Qibla(Coordinates(lat.toDouble(), lon.toDouble())).direction.toFloat()
    val declination = GeomagneticField(lat, lon, 0f, System.currentTimeMillis()).declination
    var heading by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(Unit) {
        val manager = context.getSystemService(SensorManager::class.java)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val matrix = FloatArray(9)
                val angles = FloatArray(3)
                SensorManager.getRotationMatrixFromVector(matrix, event.values)
                SensorManager.getOrientation(matrix, angles)
                heading = Math.toDegrees(angles[0].toDouble()).toFloat()
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let {
            manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose { manager.unregisterListener(listener) }
    }
    val turn = heading?.let { (bearing - it - declination + 900f) % 360f - 180f }
    val aligned = turn != null && abs(turn) < 5f
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(aligned) { if (aligned) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    val color = if (aligned) Color(0xFF80AD8B) else gold

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.padding(24.dp).size(280.dp).rotate(turn ?: 0f)) {
            drawCircle(color.copy(alpha = 0.15f))
            drawPath(Path().apply {
                moveTo(center.x, size.height * 0.08f)
                lineTo(center.x + size.width * 0.1f, center.y)
                lineTo(center.x - size.width * 0.1f, center.y)
                close()
            }, color)
        }
        Text("${bearing.roundToInt()}° от севера", style = MaterialTheme.typography.headlineSmall)
        Text(when {
            turn == null -> "Компас недоступен"
            aligned -> "Вы смотрите в сторону киблы"
            turn > 0 -> "Поверните вправо"
            else -> "Поверните влево"
        })
    }
    Panel { Text("Держите телефон горизонтально, вдали от магнитов. Для калибровки опишите им восьмёрку.") }
}

@Composable
fun TrackerScreen() {
    val prefs = LocalContext.current.prefs()
    val key = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val today = "done_" + key.format(Date())
    var done by remember { mutableStateOf(prefs.getStringSet(today, emptySet())!!.toSet()) }
    Panel { Text("Сегодня: ${done.size} / 5", style = MaterialTheme.typography.headlineSmall) }
    listOf("Фаджр", "Зухр", "Аср", "Магриб", "Иша").forEach { name ->
        ListItem(
            headlineContent = { Text(name) },
            trailingContent = {
                Checkbox(name in done, { on ->
                    done = if (on) done + name else done - name
                    prefs.edit().putStringSet(today, done).apply()
                })
            }
        )
    }
    Panel {
        Text("Последние 7 дней")
        (6 downTo 0).forEach { back ->
            val day = Calendar.getInstance().apply { add(Calendar.DATE, -back) }.time
            val count = if (back == 0) done.size else
                prefs.getStringSet("done_" + key.format(day), emptySet())!!.size
            Text("${SimpleDateFormat("EE, d MMM", Locale("ru")).format(day)}: $count / 5")
        }
    }
}

@Composable
fun BoycottScreen() {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    var query by remember { mutableStateOf("") }
    val products = remember {
        val array = JSONArray(context.assets.open("products.json").bufferedReader().use { it.readText() })
        List(array.length()) { array.getJSONObject(it) }
    }
    var category by remember { mutableStateOf("") }
    val categories = listOf("" to "Все", "drinks" to "Напитки", "snacks" to "Снеки", "fastfood" to "Фастфуд",
        "grocery" to "Продукты", "produce" to "Овощи и фрукты", "fuel" to "Заправки", "tech" to "Техника",
        "services" to "Услуги", "other" to "Другое")
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.forEach { (id, title) ->
            FilterChip(category == id, { category = id }, label = { Text(title) })
        }
    }
    OutlinedTextField(query, { query = it }, label = { Text("Поиск бренда") },
        singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
    Panel { Text("Информация может меняться. Бойкот и халяль/харам — разные вопросы. Проверяйте источник.") }
    products.filter { category == "" || it.getString("cat") == category }.filter { it.getString("name").contains(query.trim(), ignoreCase = true) }.forEach { p ->
        Panel {
            if (p.has("photo")) {
                AsyncImage(ImageRequest.Builder(context).data(p.getString("photo"))
                    .addHeader("User-Agent", "Istiqama/0.3 (Android)").build(),
                    p.getString("name"), Modifier.fillMaxWidth().height(180.dp))
                TextButton({ links.openUri(p.getString("page")) }) { Text("Фото: " + p.optString("credit")) }
            }
            Text(p.getString("name"), style = MaterialTheme.typography.titleMedium)
            Text(p.optString("label"), color = MaterialTheme.colorScheme.primary)
            Text(p.optString("desc"), style = MaterialTheme.typography.bodySmall)
            TextButton({ links.openUri(p.getString("url")) }) { Text(p.optString("source", "Источник")) }
        }
    }
}
