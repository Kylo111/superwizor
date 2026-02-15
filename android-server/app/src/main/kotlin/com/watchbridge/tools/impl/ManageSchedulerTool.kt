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

    override val description = """Zarządza cyklicznymi (powtarzalnymi) zadaniami w tle.
Akcje:
- "list" — pokaż wszystkie zaplanowane cykliczne zadania
- "create" — utwórz nowe cykliczne zadanie (wymaga: worker_name, interval_minutes, description)
- "pause" — zatrzymaj cykliczne zadanie (wymaga: schedule_id)
- "resume" — wznów zatrzymane zadanie (wymaga: schedule_id)
- "cancel" — anuluj cykliczne zadanie (wymaga: schedule_id)

Minimalna częstotliwość: co 15 minut (ograniczenie Android WorkManager)."""

    override val parametersSchema = """{
        "type": "object",
        "properties": {
            "action": {
                "type": "string",
                "description": "Akcja do wykonania",
                "enum": ["list", "create", "pause", "resume", "cancel"]
            },
            "worker_name": {
                "type": "string",
                "description": "Nazwa workera do zaplanowania (np. 'deep_research', 'get_weather'). Wymagane dla 'create'."
            },
            "interval_minutes": {
                "type": "integer",
                "description": "Interwał w minutach (min. 15). Wymagane dla 'create'."
            },
            "description": {
                "type": "string",
                "description": "Opis zadania cyklicznego. Wymagane dla 'create'."
            },
            "schedule_id": {
                "type": "string",
                "description": "ID istniejącego schedulera. Wymagane dla 'pause', 'resume', 'cancel'."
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
