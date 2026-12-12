package com.istiqama.app

import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App() {
    val tabs = listOf(
        "Главная" to Icons.Filled.Home,
        "Кибла" to Icons.Filled.LocationOn,
        "Намазы" to Icons.Filled.CheckCircle,
        "Бойкот" to Icons.Filled.ShoppingCart,
        "Настройки" to Icons.Filled.Settings
    )
    var tab by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = tab != 0) { tab = 0 }

    Scaffold(
        topBar = { TopAppBar(title = { Text(tabs[tab].first) }) },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, (name, icon) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i },
                        icon = { Icon(icon, null) }, label = { Text(name) })
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            when (tab) {
                0 -> HomeScreen()
                1 -> QiblaScreen()
                2 -> TrackerScreen()
                3 -> BoycottScreen()
                else -> SettingsScreen()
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
                    .putString("tz", java.util.TimeZone.getDefault().id).putString("city", "По GPS").apply()
                scheduleNext(context)
                done()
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
        headlineContent = { Text(text) },
        leadingContent = { RadioButton(selected, onClick) }
    )
}

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val prefs = context.prefs()
    var azan by remember { mutableIntStateOf(prefs.getInt("azan", 0)) }
    var method by remember { mutableIntStateOf(prefs.getInt("method", 0)) }
    var hanafi by remember { mutableStateOf(prefs.getBoolean("hanafi", false)) }
    val service = Intent(context, AzanService::class.java)

    ListItem(
        headlineContent = { Text("Светлая тема") },
        trailingContent = {
            Switch(lightTheme.value, { on ->
                lightTheme.value = on
                prefs.edit().putBoolean("light", on).apply()
            })
        }
    )
    AccountAndCity()
    Text("Азан", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
    azans.indices.forEach { i ->
        Choice("Азан ${i + 1}", azan == i) {
            azan = i
            prefs.edit().putInt("azan", i).apply()
        }
    }
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ ContextCompat.startForegroundService(context, service) }) { Text("▶ Проверить") }
        OutlinedButton({ context.stopService(service) }) { Text("■ Стоп") }
    }
    AdjustPanel()
    HorizontalDivider()
    Text("Метод расчёта", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
    methods.forEachIndexed { i, item ->
        Choice(item.first, method == i) {
            method = i
            prefs.edit().putInt("method", i).apply()
            scheduleNext(context)
        }
    }
    ListItem(
        headlineContent = { Text("Аср по ханафитскому мазхабу") },
        trailingContent = {
            Switch(hanafi, { on ->
                hanafi = on
                prefs.edit().putBoolean("hanafi", on).apply()
                scheduleNext(context)
            })
        }
    )
}
