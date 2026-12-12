package com.istiqama.app

import android.Manifest
import android.widget.Toast
import android.hardware.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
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
private val gold = Color(0xFFE3BD6F)

fun appColors(light: Boolean): ColorScheme {
    val bg = Color(if (light) 0xFFEDF1E9 else 0xFF08110E)
    val panel = Color(if (light) 0xFFFFFFFF else 0xFF112019)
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
    var change by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        findLocation(context) { version++ }
    }
    val gps = {
        ask.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS))
    }
    val hasCity = context.prefs().contains("lat")
    if (!hasCity || change) CitySearch { version++; change = false }
    if (!hasCity) {
        OutlinedButton(gps, Modifier.padding(16.dp).fillMaxWidth()) { Text("Определить по GPS") }
        return
    }
    val all = remember(version, now / 60000) {
        (-1..1).flatMap { prayerTimes(context, Calendar.getInstance().apply { add(Calendar.DATE, it) }) }
    }
    val today = remember(version, now / 60000) { prayerTimes(context, Calendar.getInstance(), true) }
    val next = all.firstOrNull { it.second.time > now }
    val prev = all.lastOrNull { it.second.time <= now }
    val format = remember(version) { timeFormat(context) }
    val hijri = HijrahDate.now()
    val months = listOf("мухаррам", "сафар", "раби аль-авваль", "раби ас-сани", "джумада аль-уля",
        "джумада ас-сани", "раджаб", "шаабан", "рамадан", "шавваль", "зуль-каада", "зуль-хиджа")
    Box(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(32.dp))
        .background(Brush.verticalGradient(listOf(Color(0xFF237058), Color(0xFF0A2A21), Color(0xFF06130F))))) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val shade = gold.copy(alpha = 0.16f)
            drawArc(shade, 180f, 180f, true, Offset(w * 0.58f, h * 0.62f), Size(w * 0.3f, h * 0.5f))
            drawRect(shade, Offset(w * 0.55f, h * 0.86f), Size(w * 0.36f, h * 0.14f))
            listOf(0.51f, 0.92f).forEach { x ->
                drawRect(shade, Offset(w * x, h * 0.45f), Size(w * 0.025f, h * 0.55f))
                drawCircle(shade, w * 0.022f, Offset(w * (x + 0.0125f), h * 0.43f))
            }
        }
        Column(Modifier.padding(24.dp)) {
            Text("${context.prefs().getString("city", "")} · ${hijri.get(ChronoField.DAY_OF_MONTH)} " +
                "${months[hijri.get(ChronoField.MONTH_OF_YEAR) - 1]} ${hijri.get(ChronoField.YEAR)}", color = gold)
            Spacer(Modifier.height(18.dp))
            if (next != null) {
                val left = (next.second.time - now) / 1000
                Text("До намаза ${next.first}", color = Color.White.copy(alpha = 0.85f))
                Text(String.format("%02d:%02d:%02d", left / 3600, left / 60 % 60, left % 60), color = Color.White,
                    style = MaterialTheme.typography.displayMedium, fontFamily = FontFamily.Serif)
                Text("в ${format.format(next.second)}", color = gold)
                val frac = if (prev == null) 0f else
                    ((now - prev.second.time).toFloat() / (next.second.time - prev.second.time)).coerceIn(0f, 1f)
                LinearProgressIndicator({ frac }, Modifier.fillMaxWidth().padding(top = 14.dp),
                    color = gold, trackColor = Color.White.copy(alpha = 0.15f))
            }
        }
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            today.forEachIndexed { i, (name, time) ->
                val active = next?.first == name
                val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = if (time.time < now) 0.45f else 1f)
                Row(Modifier.fillMaxWidth().background(if (active) gold.copy(alpha = 0.16f) else Color.Transparent)
                    .padding(horizontal = 24.dp, vertical = 17.dp)) {
                    Text(name, Modifier.weight(1f), color = muted, fontSize = 18.sp)
                    Text(format.format(time), color = if (active) gold else muted, fontSize = 18.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
                if (i < today.size - 1) HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = Color.White.copy(alpha = 0.06f))
            }
        }
    }
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ change = !change }) { Text("Сменить город") }
        OutlinedButton(gps) { Text("По GPS") }
    }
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
    val context = LocalContext.current
    val prefs = context.prefs()
    val key = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val today = "done_" + key.format(Date())
    var done by remember { mutableStateOf(prefs.getStringSet(today, emptySet())!!.toSet()) }
    Panel {
        Text("Сегодня: ${done.size} / 5", style = MaterialTheme.typography.headlineSmall)
        LinearProgressIndicator({ done.size / 5f }, Modifier.fillMaxWidth().padding(top = 12.dp))
    }
    listOf("Фаджр", "Зухр", "Аср", "Магриб", "Иша").forEach { name ->
        ListItem(
            headlineContent = { Text(name) },
            trailingContent = {
                Checkbox(name in done, { on ->
                    done = if (on) done + name else done - name
                    prefs.edit().putStringSet(today, done).apply()
                    autoSync(context)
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
    val loaded = remember {
        runCatching {
            (1..5).flatMap { n ->
                val array = JSONArray(context.assets.open("products$n.json").bufferedReader().use { it.readText() })
                List(array.length()) { array.getJSONObject(it) }
            }
        }
    }
    if (loaded.isFailure) {
        Panel {
            Text("Не удалось загрузить список бойкота. Проверьте, что файл лежит в app/src/main/assets (products1.json … products5.json)")
            Text(loaded.exceptionOrNull().toString(), style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    val products = loaded.getOrThrow()
    val prefs = context.prefs()
    var favs by remember { mutableStateOf(prefs.getStringSet("fav", emptySet())!!.toSet()) }
    var category by remember { mutableStateOf("") }
    val categories = listOf("" to "Все", "fav" to "♥ Закладки", "drinks" to "Напитки", "snacks" to "Снеки", "fastfood" to "Фастфуд",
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
    products.filter { category == "" || (category == "fav" && it.optString("name") in favs) || it.optString("cat") == category }.filter { it.optString("name").contains(query.trim(), ignoreCase = true) }.forEach { p ->
        Panel {
            if (p.has("photo")) {
                AsyncImage(ImageRequest.Builder(context).data(p.optString("photo"))
                    .addHeader("User-Agent", "Istiqama/0.3 (Android)").build(),
                    p.optString("name"), Modifier.fillMaxWidth().height(180.dp))
                TextButton({ runCatching { links.openUri(p.optString("page")) } }) { Text("Фото: " + p.optString("credit")) }
            }
            Text(p.optString("name"), style = MaterialTheme.typography.titleMedium)
            Text(p.optString("label"), color = MaterialTheme.colorScheme.primary)
            Text(p.optString("desc"), style = MaterialTheme.typography.bodySmall)
            TextButton({
                val name = p.optString("name")
                if (!prefs.contains("refresh")) Toast.makeText(context, "Войдите в аккаунт (Настройки), чтобы сохранять закладки", Toast.LENGTH_LONG).show()
                else {
                    favs = if (name in favs) favs - name else favs + name
                    prefs.edit().putStringSet("fav", favs).apply()
                    autoSync(context)
                }
            }) { Text(if (p.optString("name") in favs) "♥ В закладках" else "♡ В закладки") }
            TextButton({ runCatching { links.openUri(p.optString("url")) } }) { Text(p.optString("source", "Источник")) }
        }
    }
    SuggestBrand()
}
