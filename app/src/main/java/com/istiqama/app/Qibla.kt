package com.istiqama.app

import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*

private const val KAABA_LAT = 21.4225
private const val KAABA_LON = 39.8262
private val goldC = Color(0xFFD4AF37)

/** Начальный азимут по дуге большого круга до Каабы, градусы от истинного севера. */
fun qiblaBearing(lat: Double, lon: Double): Double {
    val p1 = Math.toRadians(lat)
    val p2 = Math.toRadians(KAABA_LAT)
    val dl = Math.toRadians(KAABA_LON - lon)
    val y = sin(dl) * cos(p2)
    val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
    return (Math.toDegrees(atan2(y, x)) + 360) % 360
}

fun kaabaDistanceKm(lat: Double, lon: Double): Double {
    val p1 = Math.toRadians(lat)
    val p2 = Math.toRadians(KAABA_LAT)
    val dp = p2 - p1
    val dl = Math.toRadians(KAABA_LON - lon)
    val a = sin(dp / 2).pow(2) + cos(p1) * cos(p2) * sin(dl / 2).pow(2)
    return 6371.0 * 2 * asin(sqrt(a))
}

@Composable
fun QiblaScreen() {
    val context = LocalContext.current
    val prefs = context.prefs()
    if (!prefs.contains("lat")) {
        Panel { Text("Сначала выберите город на вкладке «Сегодня».") }
        return
    }
    val lat = prefs.getFloat("lat", 0f).toDouble()
    val lon = prefs.getFloat("lon", 0f).toDouble()
    val bearing = remember(lat, lon) { qiblaBearing(lat, lon).toFloat() }
    val km = remember(lat, lon) { kaabaDistanceKm(lat, lon).roundToInt() }
    val declination = remember(lat, lon) {
        GeomagneticField(lat.toFloat(), lon.toFloat(), 0f, System.currentTimeMillis()).declination
    }
    var heading by remember { mutableStateOf<Float?>(null) }
    var accuracy by remember { mutableIntStateOf(SensorManager.SENSOR_STATUS_ACCURACY_HIGH) }
    var hasSensor by remember { mutableStateOf(true) }

    DisposableEffect(Unit) {
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        var s = 0f
        var c = 0f
        var first = true
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val matrix = FloatArray(9)
                val angles = FloatArray(3)
                SensorManager.getRotationMatrixFromVector(matrix, e.values)
                SensorManager.getOrientation(matrix, angles)
                val a = angles[0].toDouble()
                if (first) { s = sin(a).toFloat(); c = cos(a).toFloat(); first = false }
                else { s += 0.15f * (sin(a).toFloat() - s); c += 0.15f * (cos(a).toFloat() - c) }
                heading = ((Math.toDegrees(atan2(s, c).toDouble()) + 360) % 360).toFloat()
            }
            override fun onAccuracyChanged(sensor: Sensor?, value: Int) { accuracy = value }
        }
        if (sensor == null) hasSensor = false
        else manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { manager.unregisterListener(listener) }
    }

    val trueHeading = heading?.let { (it + declination + 360f) % 360f }
    var shown by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(trueHeading) {
        trueHeading?.let { shown += ((-it - shown) % 360f + 540f) % 360f - 180f }
    }
    val dial by animateFloatAsState(shown, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow), label = "dial")
    val diff = trueHeading?.let { (bearing - it + 540f) % 360f - 180f }
    val aligned = diff != null && abs(diff) < 3f
    val glow by animateFloatAsState(if (aligned) 1f else 0f, label = "glow")
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(aligned) { if (aligned) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    val measurer = rememberTextMeasurer()

    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            when {
                !hasSensor -> "На устройстве нет компаса"
                diff == null -> "Определяю направление…"
                aligned -> "Кибла найдена"
                diff > 0 -> "Поверните вправо"
                else -> "Поверните влево"
            },
            style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Serif,
            color = if (aligned) goldC else MaterialTheme.colorScheme.onSurface)
        Canvas(Modifier.padding(vertical = 16.dp).size(340.dp)) {
            val r = size.minDimension / 2
            val c = center
            drawCircle(Brush.radialGradient(listOf(goldC.copy(alpha = 0.45f * glow), Color.Transparent), c, r * 1.1f), r * 1.1f)
            drawCircle(Brush.radialGradient(listOf(Color(0xFF123A2E), Color(0xFF06120E)), c, r), r)
            drawCircle(goldC, r - 2f, style = Stroke(3f))
            drawCircle(goldC.copy(alpha = 0.4f), r * 0.84f, style = Stroke(2f))
            rotate(dial, c) {
                for (i in 0 until 72) {
                    val major = i % 6 == 0
                    rotate(i * 5f, c) {
                        drawLine(goldC.copy(alpha = if (major) 1f else 0.5f), Offset(c.x, c.y - r + 8f),
                            Offset(c.x, c.y - r + 8f + r * (if (major) 0.09f else 0.045f)), if (major) 4f else 2f)
                    }
                }
                listOf("С" to 0f, "В" to 90f, "Ю" to 180f, "З" to 270f).forEach { (t, deg) ->
                    val layout = measurer.measure(t, TextStyle(fontSize = 18.sp,
                        color = if (t == "С") Color(0xFFE5534B) else Color.White))
                    rotate(deg, c) {
                        drawText(layout, topLeft = Offset(c.x - layout.size.width / 2f, c.y - r * 0.78f))
                    }
                }
                rotate(bearing, c) {
                    val ky = c.y - r * 0.64f
                    val h = r * 0.09f
                    drawRoundRect(Color(0xFF0B0B0B), Offset(c.x - h, ky - h), Size(2 * h, 2 * h), CornerRadius(h * 0.2f))
                    drawRect(goldC, Offset(c.x - h, ky - h * 0.45f), Size(2 * h, h * 0.28f))
                    drawRoundRect(goldC, Offset(c.x - h, ky - h), Size(2 * h, 2 * h), CornerRadius(h * 0.2f), Stroke(3f))
                    val l = r * 0.46f
                    val arrow = Path().apply {
                        moveTo(c.x, c.y - l)
                        quadraticBezierTo(c.x + l * 0.34f, c.y + l * 0.02f, c.x + l * 0.17f, c.y + l * 0.62f)
                        lineTo(c.x, c.y + l * 0.42f)
                        lineTo(c.x - l * 0.17f, c.y + l * 0.62f)
                        quadraticBezierTo(c.x - l * 0.34f, c.y + l * 0.02f, c.x, c.y - l)
                        close()
                    }
                    drawPath(Path().apply { addPath(arrow, Offset(6f, 10f)) }, Color.Black.copy(alpha = 0.35f))
                    drawPath(arrow, Brush.verticalGradient(listOf(Color.White, Color(0xFFCFD8D3)), c.y - l, c.y + l * 0.6f))
                }
            }
            drawCircle(goldC, r * 0.035f, c)
        }
        Text("${bearing.roundToInt()}° · до Мекки $km км", style = MaterialTheme.typography.titleMedium)
        Panel {
            Text(if (hasSensor && accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW)
                "Компас неточен. Сделайте телефоном движение восьмёркой."
            else "Для точной ориентировки держите телефон параллельно земле, вдали от магнитов.")
        }
    }
}
