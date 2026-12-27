package com.realsens1.apptime

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.*
import com.realsens1.apptime.data.UsageCollector
import com.realsens1.apptime.data.UsageSyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class HomeActivity : ComponentActivity() {
    private var tick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val work = WorkManager.getInstance(this)
        work.enqueueUniquePeriodicWork("apptime_usage_sync", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<UsageSyncWorker>(15, TimeUnit.MINUTES).build())
        work.enqueueUniquePeriodicWork("apptime_limit", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<LimitWorker>(15, TimeUnit.MINUTES).build())
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFB69CFF), background = Color(0xFF0B0914), surface = Color(0xFF181428))) {
                Surface(Modifier.fillMaxSize()) { Home(tick) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        tick++
    }
}

@Composable
private fun Home(tick: Int) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("apptime_settings", 0) }
    var today by remember { mutableStateOf(Today()) }
    var limit by remember { mutableIntStateOf(prefs.getInt("limit_hours", 0)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val allowed = remember(tick) { UsageCollector.hasPermission(context) }
    LaunchedEffect(tick) { today = withContext(Dispatchers.IO) { readToday(context) } }

    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("AppTime", fontSize = 30.sp, fontWeight = FontWeight.Black)
        if (!allowed) Button(onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }) { Text("Grant usage access") }
        Column(
            Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF6D4AFF), Color(0xFFD14B9A))), RoundedCornerShape(28.dp)).padding(24.dp)
        ) {
            Text("Screen time today", color = Color.White)
            Text(formatDuration(today.total), fontSize = 46.sp, fontWeight = FontWeight.Black, color = Color.White)
            Spacer(Modifier.height(12.dp))
            Text(if (Build.VERSION.SDK_INT >= 28) "You unlocked your phone ${today.unlocks} times today" else "Unlock count needs Android 9 or newer", color = Color.White)
        }
        Panel("Daily limit alert") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 2, 4, 6).forEach { hours ->
                    FilterChip(selected = limit == hours, onClick = {
                        limit = hours
                        prefs.edit().putInt("limit_hours", hours).remove("notified_day").apply()
                        if (hours > 0 && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }, label = { Text(if (hours == 0) "Off" else "${hours}h") })
                }
            }
            Text("One notification a day when you pass it. Android may deliver it a bit late.", style = MaterialTheme.typography.bodySmall)
        }
        Panel("Top apps today") {
            if (today.top.isEmpty()) Text("Nothing yet")
            today.top.forEach { (name, ms) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(name, Modifier.weight(1f), maxLines = 1)
                    Text(formatDuration(ms), color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Button(onClick = { context.startActivity(Intent(context, MainActivity::class.java)) }, modifier = Modifier.fillMaxWidth()) { Text("All stats and history") }
    }
}

@Composable
private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            content()
        }
    }
}
