package com.realsens1.apptime.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

object UsageCollector {
    fun hasPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        return appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Imports the current day's aggregate only. Designed for foreground polling:
     * it never scans the user's entire historical date range.
     */
    suspend fun refreshToday(context: Context): List<DailyUsage> = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) return@withContext emptyList()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = System.currentTimeMillis()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val rows = manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end).orEmpty()
            .asSequence()
            .filter { it.totalTimeInForeground > 0L && it.packageName != context.packageName }
            .groupBy { it.packageName }
            .map { (pkg, entries) -> DailyUsage(start, pkg, entries.sumOf { it.totalTimeInForeground }) }
        val dao = UsageDatabase.get(context).usageDao()
        if (rows.isNotEmpty()) dao.insertAll(rows)
        dao.all()
    }

    /**
     * One-time/backfill import. Keep this off the one-second live refresh path.
     */
    suspend fun importHistory(context: Context) = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) return@withContext
        val dao = UsageDatabase.get(context).usageDao()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        var day = LocalDate.of(2026, 2, 2)
        while (!day.isAfter(today)) {
            val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val rows = manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end).orEmpty()
                .filter { it.totalTimeInForeground > 0L && it.packageName != context.packageName }
                .groupBy { it.packageName }
                .map { (pkg, entries) -> DailyUsage(start, pkg, entries.sumOf { it.totalTimeInForeground }) }
            if (rows.isNotEmpty()) dao.insertAll(rows)
            day = day.plusDays(1)
        }
    }
}
