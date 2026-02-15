package com.watchbridge.tools.impl

import android.util.Log
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import com.watchbridge.workers.AsyncTaskManager
import com.watchbridge.workers.SchedulerManager
import com.watchbridge.workers.TaskStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Worker Queue Inspector — shows real-time status of async tasks
 * and scheduled recurring workers.
 *
 * Can query all tasks or a specific task by ID.
 */
class WorkerQueueTool(
    private val asyncTaskManager: AsyncTaskManager,
    private val schedulerManager: SchedulerManager
) : Tool {

    companion object {
        private const val TAG = "WorkerQueueTool"
    }

    override val name = "list_worker_queue"

    override val description = """Sprawdza status kolejki zadań (workerów). Pokazuje aktywne i zaplanowane zadania w tle.
Jeśli podasz task_id — pokaże szczegółowy status konkretnego zadania (w tym wynik gdy zakończone).
Bez parametrów — podsumowanie wszystkich aktywnych i ostatnich zadań + cyklicznych schedulerów."""

    override val parametersSchema = """{
        "type": "object",
        "properties": {
            "task_id": {
                "type": "string",
                "description": "Opcjonalnie — ID konkretnego zadania do sprawdzenia (np. 'abc12345')"
            }
        },
        "required": []
    }"""

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = json.parseToJsonElement(arguments).jsonObject
            val taskId = args["task_id"]?.jsonPrimitive?.content

            if (taskId != null) {
                // Query specific task
                val entry = asyncTaskManager.getTaskStatus(taskId)
                    ?: return ToolResult.success("❌ Nie znaleziono zadania o ID: $taskId")

                val statusIcon = when (entry.status) {
                    TaskStatus.RUNNING -> "🔄"
                    TaskStatus.COMPLETED -> "✅"
                    TaskStatus.FAILED -> "❌"
                }

                val elapsed = if (entry.completedAt != null) {
                    (entry.completedAt - entry.createdAt) / 1000
                } else {
                    (System.currentTimeMillis() - entry.createdAt) / 1000
                }

                val output = buildString {
                    appendLine("$statusIcon Zadanie: ${entry.taskId}")
                    appendLine("Worker: ${entry.workerName}")
                    appendLine("Opis: ${entry.description}")
                    appendLine("Status: ${entry.status}")
                    appendLine("Czas: ${elapsed}s")
                    if (entry.status == TaskStatus.COMPLETED && entry.result != null) {
                        appendLine()
                        appendLine("📋 Wynik:")
                        appendLine(entry.result)
                    }
                    if (entry.status == TaskStatus.FAILED && entry.error != null) {
                        appendLine()
                        appendLine("❌ Błąd: ${entry.error}")
                    }
                }

                Log.d(TAG, "Returning detail for task $taskId: ${entry.status}")
                ToolResult.success(output)
            } else {
                // Full queue summary
                val active = asyncTaskManager.getActiveTasks()
                val completed = asyncTaskManager.getCompletedTasks(5)
                val schedules = schedulerManager.listSchedules()

                val output = buildString {
                    appendLine("📋 Kolejka zadań:")
                    appendLine()

                    // Active
                    appendLine("🔄 Aktywne: ${active.size}")
                    active.forEach { t ->
                        val elapsed = (System.currentTimeMillis() - t.createdAt) / 1000
                        appendLine("  - [${t.taskId}] ${t.workerName}: ${t.description.take(50)} (${elapsed}s)")
                    }
                    appendLine()

                    // Recently completed
                    appendLine("✅ Ostatnio zakończone: ${completed.size}")
                    completed.forEach { t ->
                        val icon = if (t.status == TaskStatus.COMPLETED) "✅" else "❌"
                        appendLine("  - $icon [${t.taskId}] ${t.workerName}: ${t.description.take(50)}")
                    }
                    appendLine()

                    // Schedules
                    appendLine("⏰ Cykliczne zadania: ${schedules.size}")
                    schedules.forEach { s ->
                        val stateIcon = if (s.state == com.watchbridge.workers.ScheduleState.ACTIVE) "▶️" else "⏸️"
                        appendLine("  - $stateIcon [${s.scheduleId}] ${s.workerName}: co ${s.intervalMinutes} min")
                    }
                }

                Log.d(TAG, "Returning ${active.size} active, ${completed.size} completed, ${schedules.size} scheduled")
                ToolResult.success(output)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in WorkerQueueTool", e)
            ToolResult.failure("Błąd: ${e.message}")
        }
    }
}
