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
import androidx.compose.foundation.horizontalScroll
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.work.*
import com.realsens1.apptime.data.UsageCollector
import com.realsens1.apptime.data.UsageSyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class HomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val work = WorkManager.getInstance(this)
        work.enqueueUniquePeriodicWork("apptime_usage_sync", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<UsageSyncWorker>(15, TimeUnit.MINUTES).build())
        work.enqueueUniquePeriodicWork("apptime_limit", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<LimitWorker>(15, TimeUnit.MINUTES).build())
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF32E6FA), background = Color(0xFF07051C), surface = Color(0xFF141040))) {
                Surface(Modifier.fillMaxSize()) { Home() }
            }
        }
    }
}

@Composable
private fun Home() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val prefs = remember { context.getSharedPreferences("apptime_settings", 0) }
    var allowed by remember { mutableStateOf(UsageCollector.hasPermission(context)) }
    var today by remember { mutableStateOf<Today?>(null) }
    var limit by remember { mutableIntStateOf(prefs.getInt("limit_hours", 0)) }
    var unlockLimit by remember { mutableIntStateOf(prefs.getInt("unlock_limit", 0)) }
    var settings by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun notifyPermission() {
        if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // Updates every second, only while this screen is visible
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                allowed = UsageCollector.hasPermission(context)
                limit = prefs.getInt("limit_hours", 0)
                if (allowed) today = withContext(Dispatchers.IO) { readToday(context) }
                delay(1000)
            }
        }
    }
    // Imports saved history once access is granted, so the stats screens are not empty
    LaunchedEffect(allowed) {
        if (allowed) withContext(Dispatchers.IO) { UsageCollector.importHistory(context) }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("AppTime", fontSize = 30.sp, fontWeight = FontWeight.Black)
            TextButton(onClick = { settings = true }) { Text("\u2699\uFE0F", fontSize = 24.sp) }
        }
        val data = today
        if (!allowed) {
            Panel("Take back your time \u23F3") {
                Text("See where your day goes, set a limit and get a nudge when you pass it. Your usage data stays on your phone.")
                Button(onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }) { Text("Grant usage access") }
            }
        } else if (data == null) {
            CircularProgressIndicator()
        } else {
            Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF2A55F5), Color(0xFF9B35F5))), RoundedCornerShape(28.dp)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Screen time today", color = Color.White)
                Text(formatDuration(data.total), fontSize = 46.sp, fontWeight = FontWeight.Black, color = Color.White)
                if (Build.VERSION.SDK_INT >= 28) Text("\uD83D\uDD13 ${data.unlocks} unlocks", color = Color.White)
                if (limit > 0) {
                    val max = limit * 3_600_000L
                    LinearProgressIndicator(progress = { (data.total.toFloat() / max).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = Color.White)
                    Text(if (data.total < max) "${formatDuration(max - data.total)} left in your goal \uD83D\uDCAA" else "Goal passed. Time for a break \uD83C\uDF3F", color = Color.White)
                }
            }
            Panel("Top apps today") {
                if (data.top.isEmpty()) Text("Nothing yet")
                data.top.forEach { (name, ms) ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(name, Modifier.weight(1f), maxLines = 1)
                        Text(formatDuration(ms), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Button(onClick = { context.startActivity(Intent(context, MainActivity::class.java)) }, modifier = Modifier.fillMaxWidth()) { Text("All stats and history") }
        }
    }

    if (settings) AlertDialog(
        onDismissRequest = { settings = false },
        title = { Text("Goals and reminders") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("\uD83C\uDFAF Daily screen time goal")
                Chips(listOf(0, 1, 2, 3, 4, 6, 8), limit, "h") {
                    limit = it
                    prefs.edit().putInt("limit_hours", it).remove("notified_day").apply()
                    if (it > 0) notifyPermission()
                }
                Text("\uD83D\uDD13 Alert after this many unlocks")
                Chips(listOf(0, 30, 50, 80, 120), unlockLimit, "") {
                    unlockLimit = it
                    prefs.edit().putInt("unlock_limit", it).remove("unlock_day").apply()
                    if (it > 0) notifyPermission()
                }
            }
        },
        confirmButton = { TextButton(onClick = { settings = false }) { Text("Done") } }
    )
}

@Composable
private fun Chips(options: List<Int>, selected: Int, unit: String, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { n ->
            FilterChip(selected = selected == n, onClick = { onPick(n) }, label = { Text(if (n == 0) "Off" else "$n$unit") })
        }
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
