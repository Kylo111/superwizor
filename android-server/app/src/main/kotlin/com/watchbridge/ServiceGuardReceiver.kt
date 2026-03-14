package com.watchbridge

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * High-priority keep-alive guard that fires every 20 minutes via setAlarmClock().
 *
 * setAlarmClock() is the ONLY alarm type guaranteed to fire at the exact time
 * even during deep Doze, Xiaomi/MIUI battery optimization, and similar vendor
 * restrictions. Trade-off: a small alarm icon appears in the status bar.
 *
 * On each tick:
 *  1. Check if WatchBridgeService is running
 *  2. If not → startForegroundService()
 *  3. Re-schedule next alarm (self-chaining)
 */
class ServiceGuardReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "ServiceGuard"
        private const val INTERVAL_MS = 20L * 60 * 1000 // 20 minutes
        private const val REQUEST_CODE = 9999

        /**
         * Schedule the first keep-alive alarm. Safe to call multiple times —
         * uses the same request code so only one alarm is active.
         */
        fun schedule(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val triggerAt = System.currentTimeMillis() + INTERVAL_MS

            val intent = Intent(context, ServiceGuardReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // Show intent — tapping the alarm icon opens the main activity
            val showIntent = Intent(context, com.watchbridge.ui.ChatActivity::class.java)
            val showPending = PendingIntent.getActivity(
                context, REQUEST_CODE + 1, showIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            try {
                alarmManager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(triggerAt, showPending),
                    pendingIntent
                )
                Log.i(TAG, "Keep-alive alarm scheduled in ${INTERVAL_MS / 60000} min")
            } catch (e: SecurityException) {
                // Fallback to setExactAndAllowWhileIdle if setAlarmClock fails
                Log.w(TAG, "setAlarmClock failed, falling back to setExactAndAllowWhileIdle", e)
                try {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent
                    )
                } catch (e2: Exception) {
                    Log.e(TAG, "Fallback alarm also failed", e2)
                }
            }
        }

        /**
         * Cancel the keep-alive alarm.
         */
        fun cancel(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, ServiceGuardReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.cancel(pendingIntent)
            Log.i(TAG, "Keep-alive alarm cancelled")
        }
    }

    override fun onReceive(context: Context, intent: Intent?) {
        Log.d(TAG, "Guard tick — checking service health")
        logToFile(context, "Guard tick — checking service health")

        if (!isServiceRunning(context)) {
            Log.w(TAG, "WatchBridgeService NOT running — restarting")
            logToFile(context, "Guard tick: service NOT running — restarting")
            try {
                val serviceIntent = Intent(context, WatchBridgeService::class.java)
                ContextCompat.startForegroundService(context, serviceIntent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restart service from guard", e)
                logToFile(context, "Guard tick: FAILED to restart — ${e.message}")
            }
        } else {
            Log.d(TAG, "Service is alive ✓")
            logToFile(context, "Guard tick: service alive ✓")
        }

        // Re-schedule next alarm (self-chaining)
        schedule(context)
    }

    @Suppress("DEPRECATION")
    private fun isServiceRunning(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return am.getRunningServices(Integer.MAX_VALUE)
            .any { it.service.className == WatchBridgeService::class.java.name }
    }

    private fun logToFile(context: Context, message: String) {
        try {
            val file = java.io.File(context.filesDir, "watch_bridge_service.log")
            file.appendText("${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(java.util.Date())}: $message\n")
        } catch (_: Exception) { }
    }
}
