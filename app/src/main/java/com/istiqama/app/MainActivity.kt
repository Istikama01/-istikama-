package com.istiqama.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        scheduleNext(this)
        setContent {
            val colors = if (isSystemInDarkTheme())
                darkColorScheme(primary = Color(0xFF7FD1B0))
            else lightColorScheme(primary = Color(0xFF0F6B50))
            MaterialTheme(colorScheme = colors) { App() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App() {
    val tabs = listOf(
        "Намаз" to Icons.Filled.Notifications,
        "Кибла" to Icons.Filled.LocationOn,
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
                0 -> PrayerScreen()
                3 -> SettingsScreen()
                else -> Text("Скоро будет", Modifier.padding(16.dp))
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
                    .putFloat("lon", location.longitude.toFloat()).apply()
                scheduleNext(context)
                done()
            }
        }
    } catch (e: SecurityException) {
        fail()
    }
}

@Composable
fun PrayerScreen() {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val times = remember(version) { prayerTimes(context, Calendar.getInstance()) }
    val format = SimpleDateFormat("HH:mm", Locale.getDefault())
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        findLocation(context) { version++ }
    }
    if (times.isEmpty()) Text("Определите местоположение, чтобы увидеть время намаза", Modifier.padding(16.dp))
    times.forEach { (name, time) ->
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
