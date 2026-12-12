package com.istiqama.app

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServicesScreen() {
    var open by remember { mutableStateOf<String?>(null) }
    val tiles = listOf(
        listOf(Triple("Кибла", Color(0xFF1B9AD6), "qibla") to "🧭", Triple("Священный Коран", Color(0xFF1E9E5A), "quran") to "📖"),
        listOf(Triple("Азкары", Color(0xFF5B5BE0), "azkar") to "📿", Triple("Бойкот", Color(0xFFD94A3D), "boycott") to "🛒"))
    tiles.forEach { row ->
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { (tile, icon) ->
                val (title, color, id) = tile
                Box(Modifier.weight(1f).height(150.dp).clip(RoundedCornerShape(28.dp))
                    .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.6f))))
                    .clickable { open = id }.padding(18.dp)) {
                    Text(icon, Modifier.align(Alignment.TopStart), fontSize = 34.sp)
                    Text(title, Modifier.align(Alignment.BottomStart), color = Color.White,
                        style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
    if (open != null) ModalBottomSheet({ open = null }, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.fillMaxHeight(0.92f)) {
            when (open) {
                "quran" -> AndroidView({ ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        loadUrl("https://quran.com/ru")
                    }
                }, Modifier.fillMaxSize())
                "azkar" -> AzkarScreen()
                else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (open == "qibla") QiblaScreen() else BoycottScreen()
                }
            }
        }
    }
}

@Composable
fun AzkarScreen() {
    val items = listOf("СубханаЛлах" to 33, "Альхамду лиЛлях" to 33, "Аллаху акбар" to 34)
    var step by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Тасбих после намаза", color = MaterialTheme.colorScheme.primary)
        Text(items[step].first, style = MaterialTheme.typography.headlineMedium)
        Box(Modifier.padding(32.dp).size(230.dp).clip(CircleShape)
            .background(Brush.radialGradient(listOf(Color(0xFF237058), Color(0xFF0A2A21))))
            .clickable {
                count++
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (count >= items[step].second) { count = 0; step = (step + 1) % 3 }
            }, contentAlignment = Alignment.Center) {
            Text("$count / ${items[step].second}", color = Color.White, fontSize = 36.sp)
        }
        TextButton({ count = 0; step = 0 }) { Text("Сначала") }
    }
}
