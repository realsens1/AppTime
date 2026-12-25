package com.realsens1.apptime.data

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Builds local hourly summaries from Android UsageEvents.
 *
 * The operating system controls event retention. This collector only stores
 * summaries for the requested day and never claims to recover unavailable events.
 */
object HourlyUsageCollector {
    @Volatile private var lastRefreshAt = 0L
    private data class Bucket(var usageMillis: Long = 0L, var openCount: Int = 0)

    suspend fun refreshToday(context: Context): List<HourlyUsage> = withContext(Dispatchers.IO) {
        if (!UsageCollector.hasPermission(context)) return@withContext emptyList()
        val now = System.currentTimeMillis()
        if (now - lastRefreshAt < 60_000L) return@withContext emptyList()

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = System.currentTimeMillis()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = manager.queryEvents(start, end)
        val event = UsageEvents.Event()
        val buckets = linkedMapOf<Pair<Long, String>, Bucket>()
        var foregroundPackage: String? = null
        var foregroundSince = 0L

        fun hourStart(timestamp: Long): Long = Instant.ofEpochMilli(timestamp)
            .atZone(zone)
            .withMinute(0).withSecond(0).withNano(0)
            .toInstant().toEpochMilli()

        fun addDuration(packageName: String, from: Long, until: Long) {
            var cursor = from.coerceAtLeast(start)
            val finish = until.coerceAtMost(end)
            while (cursor < finish) {
                val hour = hourStart(cursor)
                val nextHour = Instant.ofEpochMilli(hour).atZone(zone).plusHours(1)
                    .toInstant().toEpochMilli()
                val segmentEnd = minOf(finish, nextHour)
                val bucket = buckets.getOrPut(hour to packageName) { Bucket() }
                bucket.usageMillis += (segmentEnd - cursor).coerceAtLeast(0L)
                cursor = segmentEnd
            }
        }

        fun closeForeground(at: Long) {
            val active = foregroundPackage ?: return
            addDuration(active, foregroundSince, at)
            foregroundPackage = null
            foregroundSince = 0L
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val packageName = event.packageName ?: continue
            if (packageName == context.packageName) continue

            val resumed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                @Suppress("DEPRECATION")
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            }
            val paused = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                event.eventType == UsageEvents.Event.ACTIVITY_PAUSED
            } else {
                @Suppress("DEPRECATION")
                event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND
            }

            if (resumed) {
                if (foregroundPackage != packageName) {
                    closeForeground(event.timeStamp)
                    foregroundPackage = packageName
                    foregroundSince = event.timeStamp
                    val hour = hourStart(event.timeStamp)
                    buckets.getOrPut(hour to packageName) { Bucket() }.openCount += 1
                }
            } else if (paused && foregroundPackage == packageName) {
                closeForeground(event.timeStamp)
            }
        }

        closeForeground(end)

        val rows = buckets.map { (key, value) ->
            HourlyUsage(
                hourStart = key.first,
                packageName = key.second,
                usageMillis = value.usageMillis,
                openCount = value.openCount
            )
        }
        val dao = UsageDatabase.get(context).usageDao()
        if (rows.isNotEmpty()) dao.insertHourly(rows)
        lastRefreshAt = now
        dao.pruneHourlyBefore(today.minusDays(30).atStartOfDay(zone).toInstant().toEpochMilli())
        rows
    }
}
