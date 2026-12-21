package com.realsens1.apptime.data
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.time.ZoneId
class UsageSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!UsageCollector.hasPermission(applicationContext)) return Result.success()
        val dao = UsageDatabase.get(applicationContext).usageDao()
        val manager = applicationContext.getSystemService(Context.USAGE_STATS_SERVICE) as android.app.usage.UsageStatsManager
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        for (offset in 0..7) {
            val day = today.minusDays(offset.toLong())
            val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val rows = manager.queryUsageStats(android.app.usage.UsageStatsManager.INTERVAL_DAILY, start, end).orEmpty()
                .filter { it.totalTimeInForeground > 0L && it.packageName != applicationContext.packageName }
                .groupBy { it.packageName }
                .map { (pkg, entries) -> DailyUsage(start, pkg, entries.sumOf { it.totalTimeInForeground }) }
            if (rows.isNotEmpty()) dao.insertAll(rows)
        }
        return Result.success()
    }
}
