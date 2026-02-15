package com.watchbridge.workers

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Manages recurring (cyclical) worker schedules via Android WorkManager.
 *
 * Orchstrator can create/list/pause/cancel recurring tasks on user command.
 * Minimum interval is 15 minutes (WorkManager limitation).
 */
class SchedulerManager(private val appContext: Context) {

    companion object {
        private const val TAG = "SchedulerManager"
        private const val MIN_INTERVAL_MINUTES = 15L  // WorkManager minimum
    }

    /** In-memory registry of active schedules. */
    private val schedules = ConcurrentHashMap<String, ScheduleEntry>()

    // ──────────── Create ────────────

    /**
     * Schedule a recurring task.
     * Returns the schedule-ID.
     */
    fun scheduleRecurring(
        workerName: String,
        intervalMinutes: Long,
        description: String
    ): String {
        val effectiveInterval = maxOf(intervalMinutes, MIN_INTERVAL_MINUTES)
        val scheduleId = "sched_${workerName}_${UUID.randomUUID().toString().take(6)}"

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val workRequest = PeriodicWorkRequestBuilder<ScheduledWorkerRunner>(
            effectiveInterval, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .addTag(scheduleId)
            .addTag("scheduled_worker")
            .build()

        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            scheduleId,
            ExistingPeriodicWorkPolicy.UPDATE,
            workRequest
        )

        val entry = ScheduleEntry(
            scheduleId = scheduleId,
            workerName = workerName,
            description = description,
            intervalMinutes = effectiveInterval,
            state = ScheduleState.ACTIVE,
            createdAt = System.currentTimeMillis()
        )
        schedules[scheduleId] = entry

        Log.i(TAG, "Scheduled recurring: $workerName, interval=${effectiveInterval}min, id=$scheduleId")
        return scheduleId
    }

    // ──────────── List ────────────

    fun listSchedules(): List<ScheduleEntry> {
        Log.d(TAG, "Active schedules: ${schedules.values.map { "${it.workerName}@${it.intervalMinutes}min" }}")
        return schedules.values.toList()
    }

    // ──────────── Cancel ────────────

    fun cancelSchedule(scheduleId: String): Boolean {
        val entry = schedules[scheduleId] ?: return false
        WorkManager.getInstance(appContext).cancelUniqueWork(scheduleId)
        schedules.remove(scheduleId)
        Log.i(TAG, "Cancelled schedule: $scheduleId (${entry.workerName})")
        return true
    }

    // ──────────── Pause / Resume ────────────

    fun pauseSchedule(scheduleId: String): Boolean {
        val entry = schedules[scheduleId] ?: return false
        WorkManager.getInstance(appContext).cancelUniqueWork(scheduleId)
        schedules[scheduleId] = entry.copy(state = ScheduleState.PAUSED)
        Log.i(TAG, "Paused schedule: $scheduleId")
        return true
    }

    fun resumeSchedule(scheduleId: String): Boolean {
        val entry = schedules[scheduleId] ?: return false
        if (entry.state != ScheduleState.PAUSED) return false

        // Re-enqueue
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val workRequest = PeriodicWorkRequestBuilder<ScheduledWorkerRunner>(
            entry.intervalMinutes, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .addTag(scheduleId)
            .addTag("scheduled_worker")
            .build()

        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            scheduleId,
            ExistingPeriodicWorkPolicy.UPDATE,
            workRequest
        )

        schedules[scheduleId] = entry.copy(state = ScheduleState.ACTIVE)
        Log.i(TAG, "Resumed schedule: $scheduleId")
        return true
    }

    /**
     * Build a short summary of all scheduled tasks for context injection.
     */
    fun buildSchedulesSummary(): String {
        if (schedules.isEmpty()) return ""
        return buildString {
            appendLine("⏰ Zaplanowane cykliczne zadania:")
            schedules.values.forEach { s ->
                val stateIcon = if (s.state == ScheduleState.ACTIVE) "▶️" else "⏸️"
                appendLine("  - $stateIcon [${s.scheduleId}] ${s.workerName}: co ${s.intervalMinutes} min — ${s.description.take(50)}")
            }
        }
    }
}

// ──────────── Data models ────────────

data class ScheduleEntry(
    val scheduleId: String,
    val workerName: String,
    val description: String,
    val intervalMinutes: Long,
    val state: ScheduleState,
    val createdAt: Long
)

enum class ScheduleState { ACTIVE, PAUSED }
