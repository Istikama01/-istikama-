package com.istiqama.app

import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.Crossfade
import androidx.compose.ui.Alignment
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scheduleNext(this)
        lightTheme.value = prefs().getBoolean("light", false)
        setContent {
            val light = lightTheme.value
            LaunchedEffect(light) {
                val bars = if (light) SystemBarStyle.light(0, 0) else SystemBarStyle.dark(0)
                enableEdgeToEdge(bars, bars)
            }
            MaterialTheme(colorScheme = appColors(light),
                shapes = Shapes(medium = RoundedCornerShape(24.dp), large = RoundedCornerShape(28.dp)),
                typography = Typography(
                    headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontSize = 28.sp),
                    titleMedium = TextStyle(fontFamily = FontFamily.Serif, fontSize = 18.sp, fontWeight = FontWeight.SemiBold))) { App() }
        }
    }
}

@Composable
fun App() {
    val tabs = listOf("Сегодня" to Icons.Outlined.Home, "Сервисы" to Icons.Outlined.List, "Настройки" to Icons.Outlined.Settings)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = tab != 0) { tab = 0 }
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val sky = when (hour) {
        in 5..7 -> listOf(Color(0xFF1B2A3A), Color(0xFF0A1612))
        in 8..16 -> listOf(Color(0xFF0F2A22), Color(0xFF08110E))
        in 17..20 -> listOf(Color(0xFF2A1B26), Color(0xFF0A0F0D))
        else -> listOf(Color(0xFF0A1226), Color(0xFF05080F))
    }
    Box(Modifier.fillMaxSize().then(if (lightTheme.value) Modifier.background(MaterialTheme.colorScheme.background)
        else Modifier.background(Brush.verticalGradient(sky)).drawBehind { ornament() })) {
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, bottomBar = {
        NavigationBar {
            tabs.forEachIndexed { i, (name, icon) ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i },
                    icon = { Icon(icon, null) }, label = { Text(name) })
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).statusBarsPadding().fillMaxSize().verticalScroll(rememberScrollState())) {
            Text(tabs[tab].first, Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                style = MaterialTheme.typography.headlineMedium)
            Crossfade(tab, label = "tab") { t ->
                Column {
                    when (t) {
                        0 -> HomeScreen()
                        1 -> ServicesScreen()
                        else -> SettingsScreen()
                    }
                }
            }
        }
    }
    }
}

fun findLocation(context: Context, done: () -> Unit) {
    val manager = context.getSystemService(LocationManager::class.java)
    fun fail() = Toast.makeText(context, "Включите геолокацию и разрешите доступ", Toast.LENGTH_LONG).show()
    try {
        val providers = manager.getProviders(true)
        val provider = listOf("network", "fused", "gps").firstOrNull { it in providers } ?: return fail()
        LocationManagerCompat.getCurrentLocation(manager, provider,
            null as android.os.CancellationSignal?, ContextCompat.getMainExecutor(context)) { location ->
            if (location == null) fail() else {
                context.prefs().edit()
                    .putFloat("lat", location.latitude.toFloat())
                    .putFloat("lon", location.longitude.toFloat())
                    .putString("tz", java.util.TimeZone.getDefault().id).putString("city", "По GPS")
                    .putString("cc", java.util.Locale.getDefault().country).putString("admin", "").apply()
                Thread {
                    runCatching {
                        @Suppress("DEPRECATION")
                        val a = android.location.Geocoder(context, java.util.Locale("ru"))
                            .getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull()
                        if (a != null) context.prefs().edit()
                            .putString("city", a.locality ?: a.subAdminArea ?: "По GPS")
                            .putString("admin", a.adminArea ?: "").putString("cc", a.countryCode ?: "").apply()
                    }
                    android.os.Handler(android.os.Looper.getMainLooper()).post { scheduleNext(context); done() }
                }.start()
            }
        }
    } catch (e: SecurityException) {
        fail()
    }
}

@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(text) },
        leadingContent = { RadioButton(selected, onClick) }
    )
}

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val prefs = context.prefs()
    var azan by remember { mutableIntStateOf(prefs.getInt("azan", 0)) }
    val service = Intent(context, AzanService::class.java)
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Светлая тема", Modifier.weight(1f))
            Switch(lightTheme.value, { on ->
                lightTheme.value = on
                prefs.edit().putBoolean("light", on).apply()
            })
        }
    }
    AccountAndCity()
    Panel {
        Text("Азан для уведомлений", style = MaterialTheme.typography.titleMedium)
        azans.indices.forEach { i ->
            Choice("Азан ${i + 1}", azan == i) {
                azan = i
                prefs.edit().putInt("azan", i).apply()
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ ContextCompat.startForegroundService(context, service) }) { Text("▶ Проверить") }
            OutlinedButton({ context.stopService(service) }) { Text("■ Стоп") }
        }
    }
}
