package com.realsens1.apptime

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.work.*
import com.realsens1.apptime.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

private val Ink = Color(0xFF090D18)
private val Panel = Color(0xFF141B2B)
private val Muted = Color(0xFF9AA8C0)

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
                label = { pkg ->
                    try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }
                    catch (_: Exception) { pkg }
                },
                permission = { UsageCollector.hasPermission(this) }
            )
        }
    }
}

private enum class Page(val title: String, val emoji: String, val color: Color) {
    HOME("Overview", "\uD83C\uDFE0", Color(0xFF8B9CFF)),
    INSIGHTS("Insights", "\uD83D\uDCCA", Color(0xFF5CE0C0)),
    APPS("Apps", "\uD83D\uDCF1", Color(0xFFFF7895)),
    HISTORY("History", "\uD83D\uDD52", Color(0xFFFFBE55))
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
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("apptime_settings", 0) }
    fun read() = AppTimeSettings(
        timeFormat = prefs.getString("time_format", "Smart") ?: "Smart",
        accent = prefs.getString("accent", "Indigo") ?: "Indigo",
        showWeekly = prefs.getBoolean("show_weekly", true),
        sortMode = prefs.getString("sort_mode", "Most used") ?: "Most used",
        maxApps = prefs.getString("max_apps", "All") ?: "All",
        showPackages = prefs.getBoolean("show_packages", false),
        showBars = prefs.getBoolean("show_bars", true),
        autoRefresh = prefs.getBoolean("auto_refresh", true)
    )
    var s by remember { mutableStateOf(read()) }
    var rows by remember { mutableStateOf<List<DailyUsage>>(emptyList()) }
    var page by remember { mutableStateOf(Page.HOME) }
    var period by remember { mutableStateOf("Today") }
    var hasAccess by remember { mutableStateOf(permission()) }
    var loading by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }
    var today by remember { mutableStateOf(Today()) }
    var limit by remember { mutableIntStateOf(prefs.getInt("limit_hours", 0)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current
    val accent = when (s.accent) {
        "Emerald" -> Color(0xFF55D6A0)
        "Rose" -> Color(0xFFFF7895)
        "Amber" -> Color(0xFFFFBE55)
        "Sky" -> Color(0xFF55C8F2)
        else -> Color(0xFF8B9CFF)
    }
    fun sync() {
        if (!loading && hasAccess) scope.launch {
            loading = true
            try { rows = withContext(Dispatchers.IO) { refresh() } } finally { loading = false }
        }
    }
    LaunchedEffect(Unit) { rows = load() }
    LaunchedEffect(drawer.targetValue, rows) { today = withContext(Dispatchers.IO) { readToday(context) } }
    DisposableEffect(lifecycle, s.autoRefresh) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAccess = permission()
                if (hasAccess && s.autoRefresh) scope.launch { rows = load() }
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    val zone = remember { ZoneId.systemDefault() }
    val now = LocalDate.now(zone)
    val first = when (period) {
        "7 days" -> now.minusDays(6)
        "30 days" -> now.minusDays(29)
        "All time" -> LocalDate.of(2026, 2, 2)
        else -> now
    }.atStartOfDay(zone).toInstant().toEpochMilli()
    val filtered = remember(rows, first) { rows.filter { it.dayStart >= first } }
    val totals = remember(filtered) { filtered.groupBy { it.packageName }.map { (pkg, v) -> pkg to v.sumOf { it.usageMillis } } }
    val sorted = when (s.sortMode) {
        "Least used" -> totals.sortedBy { it.second }
        "A\u2013Z" -> totals.sortedBy { label(it.first).lowercase(Locale.getDefault()) }
        else -> totals.sortedByDescending { it.second }
    }
    val shown = sorted.take(s.maxApps.toIntOrNull() ?: sorted.size)
    val total = totals.sumOf { it.second }
    val daily = remember(filtered) { filtered.groupBy { it.dayStart }.mapValues { e -> e.value.sumOf { it.usageMillis } }.toSortedMap() }

    MaterialTheme(colorScheme = darkColorScheme(primary = accent, background = Ink, surface = Panel, onSurfaceVariant = Muted)) {
        ModalNavigationDrawer(drawerState = drawer, drawerContent = {
            ModalDrawerSheet(drawerContainerColor = Panel) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("AppTime", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Tile(Color(0xFF8B9CFF), "\u23F3 Today", formatDuration(today.total))
                    Tile(Color(0xFF5CE0C0), "\uD83D\uDD13 Unlocks", if (Build.VERSION.SDK_INT >= 28) today.unlocks.toString() else "\u2014")
                    today.top.firstOrNull()?.let { Tile(Color(0xFFFF7895), "\uD83C\uDFC6 Top app", it.first) }
                    Text("\uD83D\uDD14 Daily limit", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0, 2, 4, 6).forEach { h ->
                            FilterChip(selected = limit == h, label = { Text(if (h == 0) "Off" else "${h}h") }, onClick = {
                                limit = h
                                prefs.edit().putInt("limit_hours", h).remove("notified_day").apply()
                                if (h > 0 && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                            })
                        }
                    }
                    HorizontalDivider()
                    TextButton(onClick = { sync() }) { Text(if (loading) "\uD83D\uDD04 Refreshing\u2026" else "\uD83D\uDD04 Refresh data") }
                    TextButton(onClick = onPermission) { Text("\uD83D\uDD10 Usage access") }
                    TextButton(onClick = { settingsOpen = true; scope.launch { drawer.close() } }) { Text("\u2699\uFE0F Settings") }
                }
            }
        }) {
            Scaffold(
                containerColor = Ink,
                topBar = {
                    TopAppBar(
                        title = { Text("${page.emoji} ${page.title}", fontWeight = FontWeight.Bold) },
                        navigationIcon = { IconButton(onClick = { scope.launch { drawer.open() } }) { Text("\u2630", fontSize = 24.sp) } },
                        actions = { IconButton(onClick = { settingsOpen = true }) { Text("\u2699\uFE0F", fontSize = 20.sp) } },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink, titleContentColor = Color.White)
                    )
                },
                bottomBar = {
                    NavigationBar(containerColor = Panel) {
                        Page.values().forEach { t ->
                            NavigationBarItem(
                                selected = page == t, onClick = { page = t },
                                icon = { Text(t.emoji, fontSize = 24.sp) }, label = { Text(t.title) },
                                colors = NavigationBarItemDefaults.colors(selectedTextColor = t.color, unselectedTextColor = Muted, indicatorColor = t.color.copy(alpha = .35f))
                            )
                        }
                    }
                }
            ) { inset ->
                LazyColumn(Modifier.fillMaxSize().padding(inset), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (!hasAccess) item { Button(onClick = onPermission) { Text("Grant usage access") } }
                    if (page != Page.HISTORY) item {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Today", "7 days", "30 days", "All time").forEach { FilterChip(selected = period == it, onClick = { period = it }, label = { Text(it) }) }
                        }
                    }
                    val appItems = when (page) { Page.HOME -> shown.take(5); Page.APPS -> shown; else -> emptyList() }
                    if (page == Page.HOME) {
                        item { Tile(accent, "$period screen time", formatDuration(total, s.timeFormat)) }
                        item { Tile(Page.APPS.color, "Apps used", totals.size.toString()) }
                        if (s.showWeekly) item { WeeklyInsightsScreen(rows = rows, label = label, timeFormat = s.timeFormat) }
                    }
                    if (page == Page.INSIGHTS) item { WeeklyInsightsScreen(rows = rows, label = label, timeFormat = s.timeFormat) }
                    if (page != Page.INSIGHTS && daily.isEmpty() && rows.isEmpty()) item { Text("No usage data yet. Open the menu and tap Refresh data.", color = Muted) }
                    items(appItems, key = { it.first }) { app ->
                        AppRow(app.first, label(app.first), app.second, total, accent, s) { selected = app.first }
                    }
                    if (page == Page.HISTORY) {
                        val all = rows.groupBy { it.dayStart }.toSortedMap().entries.toList().asReversed()
                        items(all, key = { it.key }) { e ->
                            val date = Instant.ofEpochMilli(e.key).atZone(zone).toLocalDate()
                            Tile(Page.HISTORY.color, date.format(DateTimeFormatter.ofPattern("EEE, MMM d")) + " \u00B7 " + e.value.size + " apps", formatDuration(e.value.sumOf { it.usageMillis }, s.timeFormat))
                        }
                    }
                }
            }
        }
        if (settingsOpen) AppTimeSettingsDialog(
            initial = s,
            onDismiss = { settingsOpen = false },
            onSave = { v ->
                s = v
                prefs.edit().putString("time_format", v.timeFormat).putString("accent", v.accent)
                    .putBoolean("show_weekly", v.showWeekly).putString("sort_mode", v.sortMode).putString("max_apps", v.maxApps)
                    .putBoolean("show_packages", v.showPackages).putBoolean("show_bars", v.showBars)
                    .putBoolean("auto_refresh", v.autoRefresh).apply()
                settingsOpen = false
            },
            onPermission = onPermission
        )
        selected?.let { pkg ->
            AlertDialog(
                onDismissRequest = { selected = null },
                title = { Text(label(pkg)) },
                text = { Text(formatDuration(totals.firstOrNull { it.first == pkg }?.second ?: 0L, s.timeFormat) + " in this period") },
                confirmButton = { TextButton(onClick = { selected = null }) { Text("Close") } }
            )
        }
    }
}

@Composable
private fun Tile(tint: Color, title: String, value: String) {
    Column(Modifier.fillMaxWidth().background(tint.copy(alpha = .16f), RoundedCornerShape(20.dp)).padding(16.dp)) {
        Text(title, color = tint, fontWeight = FontWeight.SemiBold)
        Text(value, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun AppRow(pkg: String, name: String, usage: Long, total: Long, accent: Color, s: AppTimeSettings, onClick: () -> Unit) {
    val context = LocalContext.current
    val icon = remember(pkg) {
        try {
            val d = context.packageManager.getApplicationIcon(pkg)
            val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 128, 128)
            d.draw(android.graphics.Canvas(bitmap))
            bitmap.asImageBitmap()
        } catch (_: Exception) { null }
    }
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(44.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    if (s.showPackages) Text(pkg, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                Text(formatDuration(usage, s.timeFormat), fontWeight = FontWeight.Bold)
            }
            if (s.showBars) LinearProgressIndicator(progress = { (usage.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = accent)
        }
    }
}

fun formatDuration(ms: Long, format: String = "Smart"): String {
    val safe = ms.coerceAtLeast(0L)
    if (format == "Hours") return String.format(Locale.US, "%.2f hours", safe / 3_600_000.0)
    if (format == "Minutes") return (safe / 60_000).toString() + " minutes"
    if (format == "Seconds") return (safe / 1_000).toString() + " seconds"
    val minutes = safe / 60_000
    val days = minutes / 1440
    val hours = (minutes % 1440) / 60
    val mins = minutes % 60
    return when {
        days > 0 -> days.toString() + "d " + hours + "h " + mins + "m"
        hours > 0 -> hours.toString() + "h " + mins + "m"
        else -> mins.toString() + "m"
    }
}
