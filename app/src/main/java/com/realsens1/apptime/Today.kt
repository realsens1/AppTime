package com.realsens1.apptime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.realsens1.apptime.data.UsageCollector
import java.time.LocalDate
import java.time.ZoneId

data class Today(val total: Long = 0L, val unlocks: Int = 0, val top: List<Pair<String, Long>> = emptyList())

fun readToday(context: Context): Today {
    if (!UsageCollector.hasPermission(context)) return Today()
    val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val now = System.currentTimeMillis()
    val apps = manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, now).orEmpty()
        .filter { it.lastTimeStamp >= start && it.totalTimeInForeground > 0L && it.packageName != context.packageName }
        .groupBy { it.packageName }
        .map { (pkg, list) -> pkg to list.sumOf { it.totalTimeInForeground } }
        .sortedByDescending { it.second }
    var unlocks = 0
    val events = manager.queryEvents(start, now)
    val event = UsageEvents.Event()
    while (events.hasNextEvent()) {
        events.getNextEvent(event)
        if (event.eventType == UsageEvents.Event.KEYGUARD_HIDDEN) unlocks++
    }
    val pm = context.packageManager
    val top = apps.take(5).map { (pkg, ms) ->
        val name = try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
        name to ms
    }
    return Today(apps.sumOf { it.second }, unlocks, top)
}

class LimitWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("apptime_settings", 0)
        val hours = prefs.getInt("limit_hours", 0)
        val unlockLimit = prefs.getInt("unlock_limit", 0)
        if (hours == 0 && unlockLimit == 0) return Result.success()
        val today = readToday(applicationContext)
        if (hours > 0 && today.total >= hours * 3_600_000L) alert(1, "notified_day", "You passed your ${hours}h goal", "${formatDuration(today.total)} today")
        if (unlockLimit > 0 && today.unlocks >= unlockLimit) alert(2, "unlock_day", "${today.unlocks} unlocks today", "Try putting your phone down for a bit")
        return Result.success()
    }

    private fun alert(id: Int, key: String, title: String, text: String) {
        val context = applicationContext
        val prefs = context.getSharedPreferences("apptime_settings", 0)
        val day = LocalDate.now().toString()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (prefs.getString(key, null) == day || !manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel("limit", "Goals and reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, HomeActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(id, Notification.Builder(context, "limit").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(text).setContentIntent(open).setAutoCancel(true).build())
        prefs.edit().putString(key, day).apply()
    }
}
