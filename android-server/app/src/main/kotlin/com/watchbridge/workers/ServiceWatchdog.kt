package com.watchbridge.workers

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.watchbridge.WatchBridgeService
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager Worker that ensures WatchBridgeService is alive.
 *
 * Runs every 15 minutes (WorkManager minimum). If the foreground service
 * is not running, it restarts it. This guards against:
 * - Android killing the service due to memory pressure
 * - Vendor-specific battery optimizations (Samsung, Xiaomi, etc.)
 * - User swiping the app from recents (backup to onTaskRemoved)
 *
 * This Worker is lightweight — no LLM, no network calls.
 */
class ServiceWatchdog(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "ServiceWatchdog"
        private const val UNIQUE_WORK_NAME = "watch_bridge_watchdog"

        /**
         * Enqueue the periodic watchdog. Safe to call multiple times —
         * KEEP policy ensures only one instance is active.
         */
        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<ServiceWatchdog>(
                15, TimeUnit.MINUTES
            ).addTag("watchdog").build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
            Log.i(TAG, "Watchdog enqueued (15 min periodic)")
        }
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Watchdog tick — checking service health")

        if (!isServiceRunning()) {
            Log.w(TAG, "WatchBridgeService NOT running — restarting")
            try {
                val intent = Intent(applicationContext, WatchBridgeService::class.java)
                ContextCompat.startForegroundService(applicationContext, intent)
                Log.i(TAG, "Service restart requested")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restart service", e)
            }
        } else {
            Log.d(TAG, "Service is alive ✓")
        }

        return Result.success()
    }

    @Suppress("DEPRECATION")
    private fun isServiceRunning(): Boolean {
        val am = applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        // getRunningServices is deprecated but still works for own-process services
        return am.getRunningServices(Integer.MAX_VALUE)
            .any { it.service.className == WatchBridgeService::class.java.name }
    }
}
