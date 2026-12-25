package com.realsens1.apptime.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class UsageSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        UsageCollector.importHistory(applicationContext)
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}
