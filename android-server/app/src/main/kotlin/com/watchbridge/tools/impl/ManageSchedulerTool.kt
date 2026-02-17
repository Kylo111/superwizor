package com.watchbridge.tools.impl

import android.util.Log
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import com.watchbridge.workers.SchedulerManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * Manage Scheduler Tool — lets the Orchestrator create, list,
 * pause, resume, and cancel recurring worker schedules.
 */
class ManageSchedulerTool(
    private val schedulerManager: SchedulerManager
) : Tool {

    companion object {
        private const val TAG = "ManageSchedulerTool"
    }

    override val name = "manage_scheduler"

    override val description = """Manages recurring background tasks (workers).
Actions:
- "list" — list all scheduled recurring tasks
- "create" — create a new recurring task (requires: worker_name, interval_minutes, description)
- "pause" — pause a recurring task (requires: schedule_id)
- "resume" — resume a paused task (requires: schedule_id)
- "cancel" — cancel a recurring task (requires: schedule_id)

Min interval: 15 minutes (Android WorkManager limit)."""

    override val parametersSchema = """{
        "type": "object",
        "properties": {
            "action": {
                "type": "string",
                "description": "Action to perform",
                "enum": ["list", "create", "pause", "resume", "cancel"]
            },
            "worker_name": {
                "type": "string",
                "description": "Worker name to schedule (e.g. 'deep_research', 'get_weather'). Required for 'create'."
            },
            "interval_minutes": {
                "type": "integer",
                "description": "Interval in minutes (min 15). Required for 'create'."
            },
            "description": {
                "type": "string",
                "description": "Description of the recurring task. Required for 'create'."
            },
            "schedule_id": {
                "type": "string",
                "description": "ID of the scheduler. Required for 'pause', 'resume', 'cancel'."
            }
        },
        "required": ["action"]
    }"""

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = json.parseToJsonElement(arguments).jsonObject
            val action = args["action"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak wymaganego pola: action")

            when (action) {
                "list" -> {
                    val schedules = schedulerManager.listSchedules()
                    if (schedules.isEmpty()) {
                        ToolResult.success("📋 Brak zaplanowanych cyklicznych zadań.")
                    } else {
                        val output = buildString {
                            appendLine("⏰ Cykliczne zadania (${schedules.size}):")
                            schedules.forEach { s ->
                                val stateIcon = if (s.state == com.watchbridge.workers.ScheduleState.ACTIVE) "▶️" else "⏸️"
                                appendLine("  $stateIcon [${s.scheduleId}] ${s.workerName}")
                                appendLine("    Co: ${s.intervalMinutes} min | ${s.description}")
                            }
                        }
                        ToolResult.success(output)
                    }
                }

                "create" -> {
                    val workerName = args["worker_name"]?.jsonPrimitive?.content
                        ?: return ToolResult.failure("Brak wymaganego pola: worker_name")
                    val intervalMinutes = args["interval_minutes"]?.jsonPrimitive?.long
                        ?: return ToolResult.failure("Brak wymaganego pola: interval_minutes")
                    val desc = args["description"]?.jsonPrimitive?.content
                        ?: return ToolResult.failure("Brak wymaganego pola: description")

                    val scheduleId = schedulerManager.scheduleRecurring(
                        workerName = workerName,
                        intervalMinutes = intervalMinutes,
                        description = desc
                    )

                    val effectiveInterval = maxOf(intervalMinutes, 15L)
                    Log.i(TAG, "Created schedule: $scheduleId for $workerName every ${effectiveInterval}min")

                    ToolResult.success(
                        "✅ Ustawiono cykliczne zadanie:\n" +
                        "📋 ID: $scheduleId\n" +
                        "🔧 Worker: $workerName\n" +
                        "⏱️ Co: ${effectiveInterval} min\n" +
                        "📝 Opis: $desc"
                    )
                }

                "pause" -> {
                    val scheduleId = args["schedule_id"]?.jsonPrimitive?.content
                        ?: return ToolResult.failure("Brak wymaganego pola: schedule_id")
                    val success = schedulerManager.pauseSchedule(scheduleId)
                    if (success) {
                        ToolResult.success("⏸️ Zatrzymano cykliczne zadanie: $scheduleId")
                    } else {
                        ToolResult.failure("Nie znaleziono schedulera: $scheduleId")
                    }
                }

                "resume" -> {
                    val scheduleId = args["schedule_id"]?.jsonPrimitive?.content
                        ?: return ToolResult.failure("Brak wymaganego pola: schedule_id")
                    val success = schedulerManager.resumeSchedule(scheduleId)
                    if (success) {
                        ToolResult.success("▶️ Wznowiono cykliczne zadanie: $scheduleId")
                    } else {
                        ToolResult.failure("Nie znaleziono schedulera lub nie jest zatrzymany: $scheduleId")
                    }
                }

                "cancel" -> {
                    val scheduleId = args["schedule_id"]?.jsonPrimitive?.content
                        ?: return ToolResult.failure("Brak wymaganego pola: schedule_id")
                    val success = schedulerManager.cancelSchedule(scheduleId)
                    if (success) {
                        ToolResult.success("🗑️ Anulowano cykliczne zadanie: $scheduleId")
                    } else {
                        ToolResult.failure("Nie znaleziono schedulera: $scheduleId")
                    }
                }

                else -> ToolResult.failure("Nieznana akcja: $action. Dostępne: list, create, pause, resume, cancel")
            }
        } catch (e: Exception) {
            Log.e(TAG, "ManageSchedulerTool error", e)
            ToolResult.failure("Błąd: ${e.message}")
        }
    }
}
