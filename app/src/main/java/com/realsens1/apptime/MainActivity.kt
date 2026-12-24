package com.realsens1.apptime

import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.util.LruCache
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle.State
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.work.*
import com.realsens1.apptime.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

private val Ink = Color(0xFF0A1020)
private val Panel = Color(0xFF151F36)
private val PanelRaised = Color(0xFF263655)
private val Muted = Color(0xFFB1C0DA)
private val White = Color(0xFFF8FAFF)
private val Mint = Color(0xFF59E8C3)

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
                label = { pkg -> try {
                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) { pkg } },
                liveRefresh = { UsageCollector.refreshToday(this@MainActivity) },
                permission = { UsageCollector.hasPermission(this) }
            )
        }
    }
}

private enum class Page(val title: String, val subtitle: String) {
    HOME("Overview", "Your screen time, made clear"),
    INSIGHTS("Insights", "Understand your weekly patterns"),
    APPS("Apps", "Your most-used apps"),
    HISTORY("History", "A timeline of your activity"),
    SETTINGS("Settings", "Make AppTime yours")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTimeScreen(
    onPermission: () -> Unit,
    refresh: suspend () -> List<DailyUsage>,
    load: suspend () -> List<DailyUsage>,
    liveRefresh: suspend () -> List<DailyUsage>,
    label: (String) -> String,
    permission: () -> Boolean
) {
    var rows by remember { mutableStateOf<List<DailyUsage>>(emptyList()) }
    var page by remember { mutableStateOf(Page.HOME) }
    var period by remember { mutableStateOf("Today") }
    var hasAccess by remember { mutableStateOf(permission()) }
    var loading by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var selectedPackage by remember { mutableStateOf<String?>(null) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val context = androidx.compose.ui.platform.LocalContext.current
    val localView = LocalView.current
    val prefs = remember { context.getSharedPreferences("apptime_settings", 0) }
    var timeFormat by remember { mutableStateOf(prefs.getString("time_format", "Smart") ?: "Smart") }
    var accentName by remember { mutableStateOf(prefs.getString("accent", "Indigo") ?: "Indigo") }
    var compact by remember { mutableStateOf(prefs.getBoolean("compact_cards", false)) }
    var weekly by remember { mutableStateOf(prefs.getBoolean("show_weekly", true)) }
    var sorting by remember { mutableStateOf(prefs.getString("sort_mode", "Most used") ?: "Most used") }
    var maxApps by remember { mutableStateOf(prefs.getString("max_apps", "All") ?: "All") }
    var packages by remember { mutableStateOf(prefs.getBoolean("show_packages", false)) }
    var bars by remember { mutableStateOf(prefs.getBoolean("show_bars", true)) }
    var autoRefresh by remember { mutableStateOf(prefs.getBoolean("auto_refresh", true)) }
    var haptics by remember { mutableStateOf(prefs.getBoolean("haptics", true)) }
    var animations by remember { mutableStateOf(prefs.getBoolean("animations", true)) }
    var soundEffects by remember { mutableStateOf(prefs.getBoolean("sound_effects", false)) }
    var dailyGoalMinutes by remember { mutableStateOf(prefs.getInt("daily_goal_minutes", 240)) }
    var appSearch by remember { mutableStateOf("") }
    val performUiFeedback: () -> Unit = {
        if (haptics) localView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        playUiSound(soundEffects)
    }
    val accent = when (accentName) {
        "Emerald" -> Color(0xFF46E0A0)
        "Rose" -> Color(0xFFFF6F9F)
        "Amber" -> Color(0xFFFFC45E)
        "Sky" -> Color(0xFF42D6F5)
        "Coral" -> Color(0xFFFF806B)
        "Cyan" -> Color(0xFF42E5DB)
        "Violet" -> Color(0xFFB18CFF)
        else -> Color(0xFF9B8CFF)
    }
    val scope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                writer.appendLine("date,package_name,usage_millis")
                rows.sortedBy { it.dayStart }.forEach { row ->
                    val dateText = java.time.Instant.ofEpochMilli(row.dayStart).atZone(ZoneId.systemDefault()).toLocalDate().toString()
                    val escapedPackage = "\"" + row.packageName.replace("\"", "\"\"") + "\""
                    writer.appendLine("$dateText,$escapedPackage,${row.usageMillis}")
                }
            }
        }
    }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { hasAccess = permission(); rows = load() }
    // Poll only while the activity is STARTED. Refresh only today's snapshot,
    // then merge it with locally saved history without reloading the full database.
    LaunchedEffect(hasAccess, autoRefresh, lifecycle) {
        if (hasAccess && autoRefresh) {
            lifecycle.lifecycle.repeatOnLifecycle(State.STARTED) {
                while (true) {
                    delay(1_000)
                    val todayStart = LocalDate.now(ZoneId.systemDefault())
                        .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val todayRows = liveRefresh()
                    if (todayRows.isNotEmpty()) {
                        rows = rows.filterNot { it.dayStart == todayStart } + todayRows
                    }
                }
            }
        }
    }
    DisposableEffect(lifecycle, autoRefresh) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAccess = permission()
                if (hasAccess && autoRefresh) scope.launch { rows = load() }
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)
    val firstDay = when (period) {
        "7 days" -> today.minusDays(6)
        "30 days" -> today.minusDays(29)
        "All time" -> LocalDate.of(2026, 2, 2)
        else -> today
    }.atStartOfDay(zone).toInstant().toEpochMilli()
    val filtered = remember(rows, firstDay) { rows.filter { it.dayStart >= firstDay } }
    val totals = remember(filtered) {
        filtered.groupBy { it.packageName }.map { (pkg, values) -> pkg to values.sumOf { it.usageMillis } }
    }
    val sorted = when (sorting) {
        "Least used" -> totals.sortedBy { it.second }
        "A–Z" -> totals.sortedBy { label(it.first).lowercase(Locale.getDefault()) }
        else -> totals.sortedByDescending { it.second }
    }
    val searched = remember(sorted, appSearch) { sorted.filter { label(it.first).contains(appSearch, ignoreCase = true) || it.first.contains(appSearch, ignoreCase = true) } }
    val shown = if (maxApps == "All") searched else searched.take(maxApps.toIntOrNull() ?: searched.size)
    val total = totals.sumOf { it.second }
    val daily = remember(filtered) {
        filtered.groupBy { it.dayStart }.mapValues { it.value.sumOf { item -> item.usageMillis } }.toSortedMap()
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = accent, secondary = Mint, background = Ink, surface = Panel,
        onBackground = White, onSurface = White, onSurfaceVariant = Muted, outline = Color(0xFF34415A)
    )) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(drawerContainerColor = Panel, drawerContentColor = White) {
                    Column(Modifier.fillMaxWidth().padding(22.dp)) {
                        Box(Modifier.size(58.dp).background(accent.copy(alpha = .16f), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                            Text("◷", color = accent, style = MaterialTheme.typography.displaySmall)
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("AppTime", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Your time. Your perspective.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider(color = White.copy(alpha = .08f))
                    Page.values().forEach { target ->
                        NavigationDrawerItem(
                            label = { Text(target.title) },
                            selected = page == target,
                            onClick = { performUiFeedback(); page = target; scope.launch { drawerState.close() } },
                            icon = { Text(pageGlyph(target), color = if (page == target) accent else Muted) },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = accent.copy(alpha = .15f),
                                selectedTextColor = White,
                                unselectedTextColor = Muted
                            )
                        )
                    }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = White.copy(alpha = .08f))
                    NavigationDrawerItem(
                        label = { Text("Settings") }, selected = false,
                        onClick = { scope.launch { drawerState.close() }; settingsOpen = true },
                        icon = { Text("⚙", color = Muted) },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    Spacer(Modifier.height(20.dp))
                }
            }
        ) {
            Scaffold(
                containerColor = Ink,
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(page.title, fontWeight = FontWeight.Bold)
                                Text(page.subtitle, style = MaterialTheme.typography.labelSmall, color = Muted)
                            }
                        },
                        navigationIcon = { IconButton(onClick = { scope.launch { drawerState.open() } }) { Text("☰", style = MaterialTheme.typography.headlineSmall) } },
                        actions = {
                            IconButton(onClick = {
                                if (!loading && hasAccess) scope.launch {
                                    loading = true
                                    try { rows = withContext(Dispatchers.IO) { refresh() } } finally { loading = false }
                                }
                            }) { Text(if (loading) "…" else "↻", color = accent, style = MaterialTheme.typography.headlineSmall) }
                            IconButton(onClick = { settingsOpen = true }) { Text("⋮", style = MaterialTheme.typography.headlineSmall) }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink, titleContentColor = White)
                    )
                },
                bottomBar = {
                    NavigationBar(containerColor = Panel) {
                        Page.values().forEach { target ->
                            NavigationBarItem(
                                selected = page == target, onClick = { performUiFeedback(); page = target },
                                icon = { Text(pageGlyph(target), style = MaterialTheme.typography.titleLarge) },
                                label = { Text(target.title) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = accent, selectedTextColor = accent,
                                    indicatorColor = accent.copy(alpha = .14f),
                                    unselectedIconColor = Muted, unselectedTextColor = Muted
                                )
                            )
                        }
                    }
                }
            ) { inset ->
                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        if (animations) fadeIn(tween(190)) togetherWith fadeOut(tween(130))
                        else fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    },
                    label = "pageTransition"
                ) { activePage ->
                LazyColumn(
                    Modifier.fillMaxSize().padding(inset),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (!hasAccess) item {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF382B28)), shape = RoundedCornerShape(22.dp)) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Unlock your usage data", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Text("Allow Android Usage Access so AppTime can read app activity. Your records stay on this device.", color = Color(0xFFE3C9C1))
                                Button(onClick = onPermission) { Text("Grant usage access") }
                            }
                        }
                    }
                    when (activePage) {
                        Page.HOME -> {
                            item { PeriodChips(period) { period = it } }
                            item {
                                Card(
                                    modifier = Modifier.background(
                                        Brush.linearGradient(listOf(accent.copy(alpha = 0.30f), Panel, Color(0xFF202B4A))),
                                        RoundedCornerShape(28.dp)
                                    ),
                                    shape = RoundedCornerShape(28.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column {
                                                Text(if (period == "Today") "TODAY'S SCREEN TIME" else period.uppercase() + " SCREEN TIME", color = Muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                                Spacer(Modifier.height(7.dp))
                                                if (animations) {
                                                    AnimatedContent(
                                                        targetState = formatDuration(total, timeFormat),
                                                        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) },
                                                        label = "usageCounter"
                                                    ) { value ->
                                                        Text(value, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                                                    }
                                                } else {
                                                    Text(formatDuration(total, timeFormat), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            Box(Modifier.size(62.dp).background(accent.copy(alpha = .15f), CircleShape), contentAlignment = Alignment.Center) {
                                                Text("◷", color = accent, style = MaterialTheme.typography.displaySmall)
                                            }
                                        }
                                        HorizontalDivider(color = White.copy(alpha = .08f))
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Metric("APPS USED", totals.size.toString(), accent)
                                            Metric("DAYS SAVED", daily.size.toString(), Mint)
                                            Metric("TOP APP", totals.maxByOrNull { it.second }?.let { label(it.first) } ?: "—", Color(0xFFFFC66D))
                                        }
                                    }
                                }
                            }
                            item { DailyGoalCard(totalMillis = total, goalMinutes = dailyGoalMinutes, accent = accent, animate = animations) }
                            if (weekly) item { WeeklyInsightsScreen(rows = rows, label = label, timeFormat = timeFormat, animations = animations) }
                            item { SectionTitle("Most-used apps", "Your top apps in this period") { page = Page.APPS } }
                            if (shown.isEmpty()) item { EmptyState("No usage data yet", "Grant Usage Access, then refresh to import the records Android still has available.") }
                            items(shown.take(5), key = { it.first }) { app ->
                                AppRow(app.first, label(app.first), app.second, total, accent, packages, bars, timeFormat, compact) { performUiFeedback(); selectedPackage = app.first }
                            }
                            item { Text("Usage records are stored on this device. Android controls how far back its history is available.", color = Muted, style = MaterialTheme.typography.bodySmall) }
                        }
                        Page.INSIGHTS -> {
                            item { PeriodChips(period) { period = it } }
                            item { WeeklyInsightsScreen(rows = rows, label = label, timeFormat = timeFormat, animations = animations) }
                            item { RecentTrend(daily, accent, timeFormat) }
                            item { CategoryBreakdown(totals, total, accent, timeFormat) }
                        }
                        Page.APPS -> {
                            item { PeriodChips(period) { period = it } }
                            item { SectionTitle("All apps", shown.size.toString() + " shown · " + totals.size.toString() + " tracked") }
                            item {
                                OutlinedTextField(
                                    value = appSearch,
                                    onValueChange = { appSearch = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Search apps") },
                                    placeholder = { Text("Find an app by name or package") },
                                    shape = RoundedCornerShape(18.dp)
                                )
                            }
                            if (shown.isEmpty()) item { EmptyState("Nothing to rank yet", "Your app list appears after usage records are imported.") }
                            items(shown, key = { it.first }) { app ->
                                AppRow(app.first, label(app.first), app.second, total, accent, packages, bars, timeFormat, compact) { performUiFeedback(); selectedPackage = app.first }
                            }
                        }
                        Page.SETTINGS -> {
                            item { SectionTitle("Your AppTime", "Tune the experience to your preferences") }
                            item {
                                AppTimeSettingsPanel(
                                    value = AppTimeSettings(timeFormat, accentName, compact, weekly, sorting, maxApps, packages, bars, autoRefresh, haptics, animations, soundEffects, dailyGoalMinutes),
                                    onChange = { v ->
                                        timeFormat = v.timeFormat; accentName = v.accent; compact = v.compactCards
                                        weekly = v.showWeekly; sorting = v.sortMode; maxApps = v.maxApps
                                        packages = v.showPackages; bars = v.showBars; autoRefresh = v.autoRefresh
                                        haptics = v.haptics; animations = v.animations
                                        soundEffects = v.soundEffects; dailyGoalMinutes = v.dailyGoalMinutes
                                        prefs.edit().putString("time_format", v.timeFormat).putString("accent", v.accent)
                                            .putBoolean("compact_cards", v.compactCards).putBoolean("show_weekly", v.showWeekly)
                                            .putString("sort_mode", v.sortMode).putString("max_apps", v.maxApps)
                                            .putBoolean("show_packages", v.showPackages).putBoolean("show_bars", v.showBars)
                                            .putBoolean("auto_refresh", v.autoRefresh).putBoolean("haptics", v.haptics)
                                            .putBoolean("animations", v.animations).putBoolean("sound_effects", v.soundEffects)
                                            .putInt("daily_goal_minutes", v.dailyGoalMinutes).apply()
                                    },
                                    onPermission = onPermission,
                                    onExport = { exportLauncher.launch("apptime-usage.csv") }
                                )
                            }
                        }
                        Page.HISTORY -> {
                            item { SectionTitle("Usage timeline", "Daily totals saved on this device") }
                            if (daily.isEmpty()) item { EmptyState("No history available", "Refresh after granting Usage Access to import available Android records.") }
                            items(daily.entries.toList().asReversed(), key = { it.key }) { entry ->
                                val date = java.time.Instant.ofEpochMilli(entry.key).atZone(zone).toLocalDate()
                                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())), fontWeight = FontWeight.SemiBold)
                                            Text(formatDuration(entry.value, timeFormat), color = accent, fontWeight = FontWeight.Bold)
                                        }
                                        Text(rows.count { it.dayStart == entry.key }.toString() + " apps recorded", color = Muted, style = MaterialTheme.typography.bodySmall)
                                        LinearProgressIndicator(
                                            progress = { (entry.value.toFloat() / (daily.values.maxOrNull() ?: 1L).coerceAtLeast(1L)).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(6.dp), color = accent, trackColor = PanelRaised
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
        if (settingsOpen) {
            AppTimeSettingsDialog(
                initial = AppTimeSettings(timeFormat, accentName, compact, weekly, sorting, maxApps, packages, bars, autoRefresh, haptics, animations, soundEffects, dailyGoalMinutes),
                onDismiss = { settingsOpen = false },
                onSave = { v ->
                    timeFormat = v.timeFormat; accentName = v.accent; compact = v.compactCards
                    weekly = v.showWeekly; sorting = v.sortMode; maxApps = v.maxApps
                    packages = v.showPackages; bars = v.showBars; autoRefresh = v.autoRefresh
                    haptics = v.haptics; animations = v.animations
                    soundEffects = v.soundEffects; dailyGoalMinutes = v.dailyGoalMinutes
                    prefs.edit().putString("time_format", v.timeFormat).putString("accent", v.accent)
                        .putBoolean("compact_cards", v.compactCards).putBoolean("show_weekly", v.showWeekly)
                        .putString("sort_mode", v.sortMode).putString("max_apps", v.maxApps)
                        .putBoolean("show_packages", v.showPackages).putBoolean("show_bars", v.showBars)
                        .putBoolean("auto_refresh", v.autoRefresh).putBoolean("haptics", v.haptics)
                        .putBoolean("animations", v.animations).putBoolean("sound_effects", v.soundEffects)
                        .putInt("daily_goal_minutes", v.dailyGoalMinutes).apply()
                    settingsOpen = false
                },
                onPermission = onPermission
            )
        }
        selectedPackage?.let { pkg ->
            val usage = totals.firstOrNull { it.first == pkg }?.second ?: 0L
            val appHistory = filtered.filter { it.packageName == pkg }.sortedBy { it.dayStart }
            val peakDay = appHistory.maxByOrNull { it.usageMillis }
            AlertDialog(
                onDismissRequest = { selectedPackage = null },
                title = { Text(label(pkg), fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(formatDuration(usage, timeFormat), color = accent, style = MaterialTheme.typography.headlineMedium)
                        Text("Total recorded usage in the selected period.")
                        Text("Recorded on ${appHistory.size} days", color = Muted, style = MaterialTheme.typography.bodySmall)
                        peakDay?.let {
                            val peakDate = java.time.Instant.ofEpochMilli(it.dayStart).atZone(zone).toLocalDate()
                            Text("Most active: ${peakDate.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))} · ${formatDuration(it.usageMillis, timeFormat)}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (appHistory.isNotEmpty()) {
                            Text("Recent daily usage", fontWeight = FontWeight.SemiBold)
                            appHistory.takeLast(7).asReversed().forEach { day ->
                                val date = java.time.Instant.ofEpochMilli(day.dayStart).atZone(zone).toLocalDate()
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())), color = Muted, style = MaterialTheme.typography.bodySmall)
                                    Text(formatDuration(day.usageMillis, timeFormat), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        if (packages) Text(pkg, color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = { TextButton(onClick = { selectedPackage = null }) { Text("Close") } }
            )
        }
    }
}

private fun categoryForPackage(packageName: String): String {
    val p = packageName.lowercase(Locale.ROOT)
    return when {
        listOf("youtube", "netflix", "tiktok", "spotify", "primevideo", "disney").any { it in p } -> "Entertainment"
        listOf("instagram", "facebook", "snapchat", "twitter", "reddit", "telegram").any { it in p } -> "Social"
        listOf("game", "roblox", "minecraft", "supercell", "pubg", "mobilelegends", "activision").any { it in p } -> "Games"
        listOf("chrome", "browser", "firefox", "brave").any { it in p } -> "Browsing"
        listOf("gmail", "outlook", "docs", "drive", "office", "calendar").any { it in p } -> "Productivity"
        listOf("phone", "messaging", "whatsapp", "dialer", "contacts").any { it in p } -> "Communication"
        else -> "Other"
    }
}

@Composable
private fun CategoryBreakdown(apps: List<Pair<String, Long>>, total: Long, accent: Color, format: String) {
    val categories = remember(apps) {
        apps.groupBy { categoryForPackage(it.first) }
            .mapValues { entry -> entry.value.sumOf { it.second } }
            .toList().sortedByDescending { it.second }
    }
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Usage by category", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("An estimated grouping based on app identity", color = Muted, style = MaterialTheme.typography.bodySmall)
            if (categories.isEmpty()) {
                Text("Category insights appear when usage is available.", color = Muted)
            } else categories.forEach { (name, millis) ->
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(name, fontWeight = FontWeight.SemiBold)
                        Text(formatDuration(millis, format), color = accent, fontWeight = FontWeight.SemiBold)
                    }
                    LinearProgressIndicator(
                        progress = { (millis.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = accent, trackColor = PanelRaised
                    )
                }
            }
        }
    }
}

private fun playUiSound(enabled: Boolean) {
    if (!enabled) return
    try {
        val tone = ToneGenerator(AudioManager.STREAM_SYSTEM, 35)
        tone.startTone(ToneGenerator.TONE_PROP_ACK, 55)
        Handler(Looper.getMainLooper()).postDelayed({ tone.release() }, 90)
    } catch (_: Exception) { }
}

@Composable
private fun DailyGoalCard(totalMillis: Long, goalMinutes: Int, accent: Color, animate: Boolean) {
    val goalMillis = goalMinutes.coerceAtLeast(1) * 60_000L
    val progress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = (totalMillis.toFloat() / goalMillis).coerceIn(0f, 1f),
        animationSpec = if (animate) androidx.compose.animation.core.tween(650) else androidx.compose.animation.core.snap(), label = "goalProgress"
    )
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = PanelRaised)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("DAILY SCREEN-TIME GOAL", color = Muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Text(if (totalMillis >= goalMillis) "Goal reached" else "${(goalMillis - totalMillis).coerceAtLeast(0L) / 60_000} min remaining", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                }
                Text("${(progress * 100).toInt()}%", color = accent, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(9.dp), color = accent, trackColor = Panel)
            Text("Goal: ${goalMinutes} minutes per day · Change it in Settings", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun pageGlyph(page: Page): String = when (page) {
    Page.HOME -> "⌂"
    Page.INSIGHTS -> "▥"
    Page.APPS -> "▦"
    Page.HISTORY -> "◷"
    Page.SETTINGS -> "⚙"
}

@Composable
private fun PeriodChips(selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Today", "7 days", "30 days", "All time").forEach {
            FilterChip(selected == it, onClick = { onSelect(it) }, label = { Text(it) })
        }
    }
}

@Composable
private fun Metric(label: String, value: String, tint: Color) {
    Column(Modifier.widthIn(max = 105.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, color = tint, fontWeight = FontWeight.Bold, maxLines = 1, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String, action: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        if (action != null) TextButton(onClick = action) { Text("See all") }
    }
}

@Composable
private fun EmptyState(title: String, detail: String) {
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text(detail, color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun AppRow(pkg: String, name: String, usage: Long, total: Long, accent: Color, showPackage: Boolean, showBar: Boolean, format: String, compact: Boolean, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.fillMaxWidth().padding(if (compact) 11.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(pkg = pkg, name = name, accent = accent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    if (showPackage) Text(pkg, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(formatDuration(usage, format), fontWeight = FontWeight.Bold)
                    Text(if (total > 0) (usage.toDouble() / total * 100).toInt().toString() + "% of total" else "—", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (showBar) LinearProgressIndicator(
                progress = { (usage.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp), color = accent, trackColor = PanelRaised
            )
        }
    }
}

private object AppIconCache {
    private val icons = object : LruCache<String, ImageBitmap>(48) {}
    fun get(context: android.content.Context, packageName: String): ImageBitmap? {
        icons.get(packageName)?.let { return it }
        val image = try {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val width = (drawable.intrinsicWidth.takeIf { it > 0 } ?: 96).coerceAtMost(192)
            val height = (drawable.intrinsicHeight.takeIf { it > 0 } ?: 96).coerceAtMost(192)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bitmap.asImageBitmap()
        } catch (_: Exception) { null }
        if (image != null) icons.put(packageName, image)
        return image
    }
}

@Composable
private fun AppIcon(pkg: String, name: String, accent: Color) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val iconBitmap = remember(pkg) { AppIconCache.get(context, pkg) }
    if (iconBitmap != null) {
        Image(
            bitmap = iconBitmap,
            contentDescription = "$name app icon",
            modifier = Modifier.size(48.dp),
            contentScale = ContentScale.Fit
        )
    } else {
        Box(
            Modifier.size(48.dp).background(accent.copy(alpha = .14f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(name.take(1).uppercase(), color = accent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun RecentTrend(daily: Map<Long, Long>, accent: Color, format: String) {
    val entries = daily.entries.toList().takeLast(14)
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Recent activity", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Daily usage trend", color = Muted, style = MaterialTheme.typography.bodySmall)
            Canvas(Modifier.fillMaxWidth().height(145.dp)) {
                val max = (entries.maxOfOrNull { it.value } ?: 1L).coerceAtLeast(1L).toFloat()
                val gap = 8.dp.toPx()
                val barWidth = ((size.width - gap * (entries.size - 1)) / entries.size.coerceAtLeast(1)).coerceAtLeast(2f)
                entries.forEachIndexed { index, entry ->
                    val height = entry.value.toFloat() / max * (size.height - 8.dp.toPx())
                    drawRoundRect(accent.copy(alpha = .35f + .65f * entry.value.toFloat() / max), Offset(index * (barWidth + gap), size.height - height), Size(barWidth, height.coerceAtLeast(3.dp.toPx())), cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
                }
            }
            Text(entries.size.toString() + " saved days · " + formatDuration(entries.sumOf { it.value }, format), color = Muted, style = MaterialTheme.typography.bodySmall)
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
