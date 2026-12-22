package com.realsens1.apptime

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.work.*
import com.realsens1.apptime.data.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

private val AppBackground = Color(0xFF0B1020)
private val Panel = Color(0xFF151D32)
private val Accent = Color(0xFF8B9CFF)
private val Muted = Color(0xFF9AA7C2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val work = PeriodicWorkRequestBuilder<UsageSyncWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "apptime_usage_sync", ExistingPeriodicWorkPolicy.KEEP, work
        )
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
    var showSettings by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("apptime_settings", 0) }
    var timeFormat by remember { mutableStateOf(prefs.getString("time_format", "Smart") ?: "Smart") }
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(Unit) {
        hasAccess = permission()
        rows = load()
    }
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
    val totals by remember(rows, start) { derivedStateOf { rows.asSequence().filter { it.dayStart >= start }.groupBy { it.packageName }.map { (pkg, entries) -> pkg to entries.sumOf { it.usageMillis } }.sortedByDescending { it.second } } }
    val total = totals.sumOf { it.second }
    val topApp = totals.firstOrNull()

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            secondary = Color(0xFF63D6C5),
            background = AppBackground,
            surface = Panel,
            onBackground = Color(0xFFF3F5FF),
            onSurface = Color(0xFFF3F5FF),
            onSurfaceVariant = Muted
        )
    ) {
        Scaffold(
            containerColor = AppBackground,
            topBar = {
                TopAppBar(
                    title = { Text("AppTime", fontWeight = FontWeight.Bold) },
                    actions = { TextButton(onClick = { showSettings = true }) { Text("Settings") } },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = AppBackground,
                        titleContentColor = Color(0xFFF3F5FF)
                    )
                )
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Your digital footprint", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("A clearer picture of where your time goes.", style = MaterialTheme.typography.bodyMedium, color = Muted)
                    }
                }

                if (!hasAccess) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF332A22)), shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Usage access needed", fontWeight = FontWeight.Bold)
                                Text("Allow AppTime in Android Usage Access settings to read app activity.")
                                Button(onClick = onPermission) { Text("Grant access") }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Today", "Week", "Month", "Year", "All time").forEach { option ->
                            FilterChip(
                                selected = period == option,
                                onClick = { period = option },
                                label = { Text(option) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Accent,
                                    selectedLabelColor = Color(0xFF10162A),
                                    labelColor = Color(0xFFD7DDF0)
                                )
                            )
                        }
                    }
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(26.dp),
                        colors = CardDefaults.cardColors(containerColor = Panel)
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (period == "All time") "ALL-TIME SCREEN TIME" else "${period.uppercase()} SCREEN TIME",
                                style = MaterialTheme.typography.labelMedium,
                                color = Muted,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(formatDuration(total, timeFormat), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = Color(0xFFF4F5FF))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${totals.size} apps tracked", color = Muted)
                                if (topApp != null) Text("Top: ${label(topApp.first)}", color = Color(0xFF9EAEFF), maxLines = 1)
                            }
                        }
                    }
                }

                item {
                    WeeklyInsightsScreen(rows = rows, label = label, timeFormat = timeFormat)
                }

                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("App breakdown", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("Ranked by time used", color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(enabled = !loading && hasAccess, onClick = {
                            scope.launch {
                                loading = true
                                try { rows = withContext(Dispatchers.IO) { refresh() } } finally { loading = false }
                            }
                        }) { Text(if (loading) "Syncing…" else "Refresh") }
                    }
                }

                if (totals.isEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                            Text("No usage data saved for this period yet.", modifier = Modifier.padding(18.dp), color = Muted)
                        }
                    }
                } else {
                    itemsIndexed(totals, key = { _, item -> item.first }) { index, item ->
                        val fraction = (item.second.toFloat() / totals.first().second.coerceAtLeast(1L)).coerceIn(0f, 1f)
                        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("${index + 1}", color = Accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
                                    Text(label(item.first), modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(formatDuration(item.second, timeFormat), color = Color(0xFFD9DFF4))
                                }
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier.fillMaxWidth().height(7.dp),
                                    color = Accent,
                                    trackColor = Color(0xFF29334D)
                                )
                            }
                        }
                    }
                }

                item {
                    Text(
                        "Usage history is stored on this device. Android may limit how far back its records are available.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                }
            }
        }
        if (showSettings) {
            AlertDialog(
                onDismissRequest = { showSettings = false },
                title = { Text("Settings") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Time display format", fontWeight = FontWeight.SemiBold)
                        listOf("Smart", "Hours", "Minutes", "Seconds").forEach { option ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = timeFormat == option, onClick = {
                                    timeFormat = option
                                    prefs.edit().putString("time_format", option).apply()
                                })
                                Column {
                                    Text(option)
                                    Text(when (option) {
                                        "Hours" -> "1 day = 24 hours"
                                        "Minutes" -> "1 hour = 60 minutes"
                                        "Seconds" -> "1 minute = 60 seconds"
                                        else -> "Days, hours and minutes"
                                    }, style = MaterialTheme.typography.bodySmall, color = Muted)
                                }
                            }
                        }
                        OutlinedButton(onClick = onPermission) { Text("Usage Access settings") }
                    }
                },
                confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Done") } }
            )
        }
    }
}

fun formatDuration(ms: Long, format: String = "Smart"): String {
    val safeMs = ms.coerceAtLeast(0L)
    if (format == "Hours") return String.format(java.util.Locale.US, "%.2f hours", safeMs / 3_600_000.0)
    if (format == "Minutes") return "${safeMs / 60_000} minutes"
    if (format == "Seconds") return "${safeMs / 1_000} seconds"
    val minutes = ms / 60_000
    val days = minutes / (24 * 60)
    val hours = (minutes % (24 * 60)) / 60
    val remainder = minutes % 60
    return when {
        days > 0 -> "${days}d ${hours}h ${remainder}m"
        hours > 0 -> "${hours}h ${remainder}m"
        else -> "${remainder}m"
    }
}
