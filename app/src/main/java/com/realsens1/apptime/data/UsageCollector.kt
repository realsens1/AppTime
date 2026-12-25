package com.realsens1.apptime.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object UsageCollector {
    private val lock = Mutex()

    fun hasPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        return appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    }

    suspend fun importHistory(context: Context) = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) return@withContext
        lock.withLock {
            val dao = UsageDatabase.get(context).usageDao()
            val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val now = System.currentTimeMillis()
            val first = LocalDate.of(2026, 2, 2)
            val home = context.packageManager.resolveActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
            )?.activityInfo?.packageName
            val skip = setOfNotNull(context.packageName, home, "com.android.systemui")

            // Each system bucket is assigned to exactly one day (by its midpoint), so nothing is counted twice.
            val buckets = manager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY, first.atStartOfDay(zone).toInstant().toEpochMilli(), now
            ).orEmpty().groupBy {
                Instant.ofEpochMilli(it.firstTimeStamp / 2 + it.lastTimeStamp / 2).atZone(zone).toLocalDate()
            }

            var day = first
            while (!day.isAfter(today)) {
                val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
                val end = minOf(day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), now)
                // Recent days are rebuilt from raw events, which is exact to the day boundary.
                val exact = if (day.isAfter(today.minusDays(10))) fromEvents(manager, start, end) else null
                val totals = exact ?: buckets[day].orEmpty()
                    .groupBy { it.packageName }
                    .mapValues { entry -> entry.value.sumOf { it.totalTimeInForeground } }
                val rows = totals.filter { it.key !in skip && it.value > 0L }
                    .map { DailyUsage(start, it.key, it.value) }
                if (rows.isNotEmpty()) dao.replaceDay(start, rows)
                day = day.plusDays(1)
            }
        }
    }

    // Returns null when Android no longer has events reaching back to the start of the day.
    private fun fromEvents(manager: UsageStatsManager, start: Long, end: Long): Map<String, Long>? {
        val events = manager.queryEvents(start - 6 * 3_600_000L, end) ?: return null
        val event = UsageEvents.Event()
        val open = HashMap<String, MutableSet<String>>()
        val since = HashMap<String, Long>()
        val totals = HashMap<String, Long>()
        var covered = false

        fun close(pkg: String, time: Long) {
            val from = since.remove(pkg) ?: return
            val length = time - maxOf(from, start)
            if (length > 0) totals[pkg] = (totals[pkg] ?: 0L) + length
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.timeStamp <= start) covered = true
            val pkg = event.packageName ?: continue
            val screen = event.className ?: ""
            when (event.eventType) {
                1 -> { // resumed
                    open.getOrPut(pkg) { mutableSetOf() }.add(screen)
                    since.getOrPut(pkg) { event.timeStamp }
                }
                2, 23 -> { // paused or stopped
                    val screens = open[pkg] ?: continue
                    screens.remove(screen)
                    if (screens.isEmpty()) close(pkg, event.timeStamp)
                }
                16, 26 -> { // screen off or shutdown
                    since.keys.toList().forEach { close(it, event.timeStamp) }
                    open.clear()
                }
            }
        }
        since.keys.toList().forEach { close(it, end) }
        return if (covered) totals else null
    }
}
