package com.watchbridge.workers

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Central manager for asynchronous, fire-and-forget tasks.
 *
 * Workers (e.g. DeepResearch) submit long-running jobs here.
 * The Orchestrator gets an immediate task-ID back and can
 * query status later via WorkerQueueTool.
 *
 * All state is in-memory (tasks don't survive process death).
 * That's fine — Android service runs as long as the foreground notification lives,
 * and research restarts are cheap.
 */
class AsyncTaskManager {

    companion object {
        private const val TAG = "AsyncTaskManager"
        /** Keep completed/failed entries for status queries (max). */
        private const val MAX_HISTORY = 50
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tasks = ConcurrentHashMap<String, TaskEntry>()

    // ──────────── Submit ────────────

    /**
     * Fire-and-forget: launches [block] in a background coroutine,
     * returns a task-ID immediately.
     */
    /**
     * Fire-and-forget: launches [block] in a background coroutine with a partial WakeLock.
     * Returns a task-ID immediately.
     */
    fun submitTask(
        context: android.content.Context,
        workerName: String,
        description: String,
        block: suspend () -> String   // returns result text on success
    ): String {
        val taskId = UUID.randomUUID().toString().take(8)
        val entry = TaskEntry(
            taskId = taskId,
            workerName = workerName,
            description = description,
            status = TaskStatus.RUNNING,
            createdAt = System.currentTimeMillis()
        )
        tasks[taskId] = entry
        Log.i(TAG, "Task submitted: $taskId, worker=$workerName, desc='${description.take(60)}'")

        scope.launch {
            val powerManager = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
            val wakeLock = powerManager.newWakeLock(
                android.os.PowerManager.PARTIAL_WAKE_LOCK,
                "WatchBridge:Task:$taskId"
            )
            // Acquire wake lock for max 45 minutes
            wakeLock.acquire(45 * 60 * 1000L)

            try {
                val result = block()
                tasks[taskId] = tasks[taskId]?.copy(
                    status = TaskStatus.COMPLETED,
                    completedAt = System.currentTimeMillis(),
                    result = result
                ) ?: entry // fallback just in case
                Log.i(TAG, "Task completed: $taskId ($workerName)")
            } catch (e: Exception) {
                tasks[taskId] = tasks[taskId]?.copy(
                    status = TaskStatus.FAILED,
                    completedAt = System.currentTimeMillis(),
                    error = e.message ?: "Unknown error"
                ) ?: entry
                Log.e(TAG, "Task failed: $taskId ($workerName)", e)
            } finally {
                if (wakeLock.isHeld) {
                    wakeLock.release()
                }
                trimHistory()
            }
        }

        return taskId
    }

    // ──────────── Query ────────────

    fun getTaskStatus(taskId: String): TaskEntry? {
        val entry = tasks[taskId]
        Log.d(TAG, "getTaskStatus($taskId) → ${entry?.status}")
        return entry
    }

    fun getActiveAndRecentTasks(limit: Int = 20): List<TaskEntry> {
        return tasks.values
            .sortedByDescending { it.createdAt }
            .take(limit)
    }

    fun getActiveTasks(): List<TaskEntry> =
        tasks.values.filter { it.status == TaskStatus.RUNNING }

    fun getCompletedTasks(limit: Int = 10): List<TaskEntry> =
        tasks.values
            .filter { it.status == TaskStatus.COMPLETED || it.status == TaskStatus.FAILED }
            .sortedByDescending { it.completedAt }
            .take(limit)

    /**
     * Build a short text summary of active tasks, to inject into System Prompt.
     * Returns empty string if nothing is running.
     */
    fun buildActiveTasksSummary(): String {
        val active = getActiveTasks()
        val recent = getCompletedTasks(5)

        if (active.isEmpty() && recent.isEmpty()) return ""

        return buildString {
            if (active.isNotEmpty()) {
                appendLine("🔄 Aktywne zadania w tle:")
                active.forEach { t ->
                    val elapsed = (System.currentTimeMillis() - t.createdAt) / 1000
                    appendLine("  - [${t.taskId}] ${t.workerName}: ${t.description.take(60)} (${elapsed}s)")
                }
            }
            if (recent.isNotEmpty()) {
                appendLine("✅ Ostatnio zakończone:")
                recent.forEach { t ->
                    val icon = if (t.status == TaskStatus.COMPLETED) "✅" else "❌"
                    appendLine("  - $icon [${t.taskId}] ${t.workerName}: ${t.description.take(60)}")
                }
            }
        }
    }

    // ──────────── Internal ────────────

    private fun trimHistory() {
        val finished = tasks.values
            .filter { it.status != TaskStatus.RUNNING }
            .sortedBy { it.completedAt }

        if (finished.size > MAX_HISTORY) {
            finished.take(finished.size - MAX_HISTORY).forEach { tasks.remove(it.taskId) }
        }
    }
}

// ──────────── Data models ────────────

data class TaskEntry(
    val taskId: String,
    val workerName: String,
    val description: String,
    val status: TaskStatus,
    val createdAt: Long,
    val completedAt: Long? = null,
    val result: String? = null,
    val error: String? = null
)

enum class TaskStatus { RUNNING, COMPLETED, FAILED }
