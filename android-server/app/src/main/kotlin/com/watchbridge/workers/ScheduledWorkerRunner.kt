package com.watchbridge.workers

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * WorkManager Worker that runs scheduled (cyclical) tasks.
 *
 * Today this is a stub — it logs execution so we can verify
 * that scheduling works. In the future each scheduled worker type
 * will get its own logic (e.g. periodic research refresh, weather alerts).
 */
class ScheduledWorkerRunner(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "ScheduledWorkerRunner"
    }

    override suspend fun doWork(): Result {
        val tags = tags.filter { it.startsWith("sched_") }
        Log.i(TAG, "Scheduled worker fired. Tags: $tags")

        // TODO: Dispatch actual work based on schedule tags.
        // For now, log execution so we can verify scheduling via logcat.

        return Result.success()
    }
}
