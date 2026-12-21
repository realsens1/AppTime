package com.realsens1.apptime

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.work.*
import com.realsens1.apptime.data.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val work = PeriodicWorkRequestBuilder<UsageSyncWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("apptime_usage_sync", ExistingPeriodicWorkPolicy.KEEP, work)
        setContent {
            AppTimeScreen(
                onPermission = { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                refresh = {
                    UsageCollector.importHistory(this@MainActivity)
                    UsageDatabase.get(this@MainActivity).usageDao().all()
                },
                load = { UsageDatabase.get(this@MainActivity).usageDao().all() },
                label = { packageLabel(it) },
                permission = { UsageCollector.hasPermission(this) }
            )
        }
    }
    private fun packageLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTimeScreen(
    onPermission: () -> Unit,
    refresh: suspend () -> List<DailyUsage>,
    load: suspend () -> List<DailyUsage>,
    label: (String) -> String,
    permission: () -> Boolean
) {
    var rows by remember { mutableStateOf<List<DailyUsage>>(emptyList()) }
    var period by remember { mutableStateOf("Today") }
    var hasAccess by remember { mutableStateOf(permission()) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(Unit) { hasAccess = permission(); rows = load() }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAccess = permission()
                if (hasAccess) scope.launch { rows = load() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
    val start = when (period) {
        "Week" -> today - 6L * 24 * 60 * 60 * 1000
        "Month" -> today - 29L * 24 * 60 * 60 * 1000
        "Year" -> today - 364L * 24 * 60 * 60 * 1000
        "All time" -> 0L
        else -> today
    }
    val totals = rows.filter { it.dayStart >= start }.groupBy { it.packageName }
        .mapValues { (_, items) -> items.sumOf { it.usageMillis } }
        .toList().sortedByDescending { it.second }
    val total = totals.sumOf { it.second }

    MaterialTheme {
        Scaffold(topBar = { TopAppBar(title = { Text("AppTime") }) }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(18.dp)) {
                if (!hasAccess) {
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Usage access needed", style = MaterialTheme.typography.titleMedium)
                            Text("Allow AppTime in Android Usage Access settings to read app activity.")
                            Button(onClick = onPermission) { Text("Grant usage access") }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Today", "Week", "Month", "Year", "All time").forEach {
                        FilterChip(selected = period == it, onClick = { period = it }, label = { Text(it) })
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("TOTAL SCREEN TIME", style = MaterialTheme.typography.labelMedium)
                Text(formatDuration(total), style = MaterialTheme.typography.headlineLarge)
                Text("${totals.size} apps recorded", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Most used apps", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.weight(1f))
                    TextButton(enabled = !loading && hasAccess, onClick = {
                        scope.launch {
                            loading = true
                            try { rows = refresh() } finally { loading = false }
                        }
                    }) { Text(if (loading) "Syncing…" else "Refresh") }
                }
                if (totals.isEmpty()) {
                    Text("No usage data saved for this period yet.", modifier = Modifier.padding(top = 18.dp))
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(totals, key = { it.first }) { item ->
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(label(item.first), modifier = Modifier.weight(1f))
                                    Text(formatDuration(item.second))
                                }
                                LinearProgressIndicator(
                                    progress = { (item.second.toFloat() / totals.first().second.coerceAtLeast(1L)).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().padding(top = 5.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("History is stored on this device. Android may limit how far back its usage records are available.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

fun formatDuration(ms: Long): String {
    val minutes = ms / 60_000
    val hours = minutes / 60
    val remainder = minutes % 60
    return if (hours > 0) "${hours}h ${remainder}m" else "${remainder}m"
}
