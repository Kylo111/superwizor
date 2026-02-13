package com.watchbridge.tools.impl

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SetAlarmTool : Tool {
    override val name = "set_alarm"
    override val description = "Ustawia alarm na podaną godzinę. Opcjonalnie z etykietą."
    override val parametersSchema = """{"type":"object","properties":{"hour":{"type":"integer","description":"Godzina (0-23)"},"minute":{"type":"integer","description":"Minuta (0-59)"},"label":{"type":"string","description":"Opcjonalna etykieta alarmu"}},"required":["hour","minute"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val hour = args["hour"]?.jsonPrimitive?.content?.toIntOrNull()
                ?: return ToolResult.failure("Brak godziny")
            val minute = args["minute"]?.jsonPrimitive?.content?.toIntOrNull()
                ?: return ToolResult.failure("Brak minuty")
            val label = args["label"]?.jsonPrimitive?.content

            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                if (label != null) putExtra(AlarmClock.EXTRA_MESSAGE, label)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }

            context.appContext.startActivity(intent)

            val timeStr = String.format("%02d:%02d", hour, minute)
            val labelStr = if (label != null) " ($label)" else ""
            ToolResult.success("Alarm ustawiony na $timeStr$labelStr")
        } catch (e: Exception) {
            ToolResult.failure("Błąd ustawiania alarmu: ${e.message}")
        }
    }
}
