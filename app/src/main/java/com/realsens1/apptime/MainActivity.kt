package com.realsens1.apptime

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateContentSize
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
    var accentChoice by remember { mutableStateOf(prefs.getString("accent", "Indigo") ?: "Indigo") }
    var compactCards by remember { mutableStateOf(prefs.getBoolean("compact_cards", false)) }
    var showWeekly by remember { mutableStateOf(prefs.getBoolean("show_weekly", true)) }
    var sortMode by remember { mutableStateOf(prefs.getString("sort_mode", "Most used") ?: "Most used") }
    var maxApps by remember { mutableStateOf(prefs.getString("max_apps", "All") ?: "All") }
    var showPackages by remember { mutableStateOf(prefs.getBoolean("show_packages", false)) }
    var showBars by remember { mutableStateOf(prefs.getBoolean("show_bars", true)) }
    var autoRefresh by remember { mutableStateOf(prefs.getBoolean("auto_refresh", true)) }
    var haptics by remember { mutableStateOf(prefs.getBoolean("haptics", true)) }
    var animations by remember { mutableStateOf(prefs.getBoolean("animations", true)) }
    val selectedAccent = when (accentChoice) {
        "Emerald" -> Color(0xFF55D6A0)
        "Rose" -> Color(0xFFFF7895)
        "Amber" -> Color(0xFFFFBE55)
        "Sky" -> Color(0xFF55C8F2)
        else -> Accent
    }
    val scope = rememberCoroutineScope()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(Unit) {
        hasAccess = permission()
        rows = load()
    }
    DisposableEffect(lifecycleOwner, autoRefresh) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAccess = permission()
                if (hasAccess && autoRefresh) scope.launch { rows = load() }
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
    val sortedTotals = when (sortMode) {
        "Least used" -> totals.sortedBy { it.second }
        "A–Z" -> totals.sortedBy { label(it.first).lowercase() }
        else -> totals
    }
    val visibleTotals = if (maxApps == "All") sortedTotals else sortedTotals.take(maxApps.toIntOrNull() ?: sortedTotals.size)
    val topApp = totals.firstOrNull()

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = selectedAccent,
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
                state = listState,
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
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Overview", "Weekly", "Apps").forEach { destination ->
                            AssistChip(
                                onClick = {
                                    if (haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val target = when (destination) {
                                        "Weekly" -> if (hasAccess) 4 else 5
                                        "Apps" -> if (showWeekly) { if (hasAccess) 5 else 6 } else { if (hasAccess) 4 else 5 }
                                        else -> 0
                                    }
                                    scope.launch { listState.animateScrollToItem(target.coerceAtMost(listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)) }
                                },
                                label = { Text(destination) }
                            )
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
                                    selectedContainerColor = selectedAccent,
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
                    if (showWeekly) WeeklyInsightsScreen(rows = rows, label = label, timeFormat = timeFormat)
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

                if (visibleTotals.isEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                            Text("No usage data saved for this period yet.", modifier = Modifier.padding(18.dp), color = Muted)
                        }
                    }
                } else {
                    itemsIndexed(visibleTotals, key = { _, item -> item.first }) { index, item ->
                        val fraction = (item.second.toFloat() / (totals.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(1L)).coerceIn(0f, 1f)
                        Card(modifier = if (animations) Modifier.animateContentSize() else Modifier, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(if (compactCards) 13.dp else 20.dp)) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (compactCards) 9.dp else 14.dp),
                                verticalArrangement = Arrangement.spacedBy(if (compactCards) 5.dp else 9.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("${index + 1}", color = selectedAccent, fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(label(item.first), fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        if (showPackages) Text(item.first, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1)
                                    }
                                    Text(formatDuration(item.second, timeFormat), color = Color(0xFFD9DFF4))
                                }
                                if (showBars) LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier.fillMaxWidth().height(7.dp),
                                    color = selectedAccent,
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
            AppTimeSettingsDialog(
                initial = AppTimeSettings(timeFormat, accentChoice, compactCards, showWeekly, sortMode, maxApps, showPackages, showBars, autoRefresh, haptics, animations),
                onDismiss = { showSettings = false },
                onSave = { value ->
                    timeFormat = value.timeFormat
                    accentChoice = value.accent
                    compactCards = value.compactCards
                    showWeekly = value.showWeekly
                    sortMode = value.sortMode
                    maxApps = value.maxApps
                    showPackages = value.showPackages
                    showBars = value.showBars
                    autoRefresh = value.autoRefresh
                    haptics = value.haptics
                    animations = value.animations
                    prefs.edit()
                        .putString("time_format", value.timeFormat)
                        .putString("accent", value.accent)
                        .putBoolean("compact_cards", value.compactCards)
                        .putBoolean("show_weekly", value.showWeekly)
                        .putString("sort_mode", value.sortMode)
                        .putString("max_apps", value.maxApps)
                        .putBoolean("show_packages", value.showPackages)
                        .putBoolean("show_bars", value.showBars)
                        .putBoolean("auto_refresh", value.autoRefresh)
                        .putBoolean("haptics", value.haptics)
                        .putBoolean("animations", value.animations)
                        .apply()
                    showSettings = false
                },
                onPermission = onPermission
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
