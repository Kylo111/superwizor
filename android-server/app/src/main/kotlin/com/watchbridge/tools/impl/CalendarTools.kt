package com.watchbridge.tools.impl

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class AddCalendarEventTool : Tool {
    override val name = "add_calendar_event"
    override val description = "Dodaje wydarzenie do kalendarza. Wymaga tytułu i daty/godziny rozpoczęcia."
    override val parametersSchema = """{"type":"object","properties":{"title":{"type":"string","description":"Tytuł wydarzenia"},"date":{"type":"string","description":"Data w formacie YYYY-MM-DD"},"start_time":{"type":"string","description":"Godzina rozpoczęcia w formacie HH:MM"},"end_time":{"type":"string","description":"Godzina zakończenia w formacie HH:MM (opcjonalna, domyślnie +1h)"},"description":{"type":"string","description":"Opcjonalny opis wydarzenia"},"location":{"type":"string","description":"Opcjonalna lokalizacja"}},"required":["title","date","start_time"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val title = args["title"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak tytułu")
            val date = args["date"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak daty")
            val startTime = args["start_time"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak godziny rozpoczęcia")
            val endTime = args["end_time"]?.jsonPrimitive?.content
            val description = args["description"]?.jsonPrimitive?.content
            val location = args["location"]?.jsonPrimitive?.content

            if (ContextCompat.checkSelfPermission(context.appContext, Manifest.permission.WRITE_CALENDAR)
                != PackageManager.PERMISSION_GRANTED) {
                return ToolResult.failure("Brak uprawnienia WRITE_CALENDAR")
            }

            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            val startMillis = sdf.parse("$date $startTime")?.time
                ?: return ToolResult.failure("Nieprawidłowy format daty/godziny")

            val endMillis = if (endTime != null) {
                sdf.parse("$date $endTime")?.time ?: (startMillis + 3600000L)
            } else {
                startMillis + 3600000L // default +1 hour
            }

            val values = ContentValues().apply {
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DTSTART, startMillis)
                put(CalendarContract.Events.DTEND, endMillis)
                put(CalendarContract.Events.CALENDAR_ID, 1)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                if (description != null) put(CalendarContract.Events.DESCRIPTION, description)
                if (location != null) put(CalendarContract.Events.EVENT_LOCATION, location)
            }

            context.appContext.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)

            ToolResult.success("Dodano wydarzenie \"$title\" na $date o $startTime")
        } catch (e: Exception) {
            ToolResult.failure("Błąd dodawania wydarzenia: ${e.message}")
        }
    }
}

class ListCalendarEventsTool : Tool {
    override val name = "list_calendar_events"
    override val description = "Listuje nadchodzące wydarzenia z kalendarza dla podanej daty lub najbliższych dni."
    override val parametersSchema = """{"type":"object","properties":{"date":{"type":"string","description":"Data w formacie YYYY-MM-DD (opcjonalna, domyślnie dzisiaj)"},"days":{"type":"integer","description":"Ile dni w przód sprawdzić (domyślnie 1)"}},"required":[]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val dateStr = args["date"]?.jsonPrimitive?.content
            val days = args["days"]?.jsonPrimitive?.content?.toIntOrNull() ?: 1

            if (ContextCompat.checkSelfPermission(context.appContext, Manifest.permission.READ_CALENDAR)
                != PackageManager.PERMISSION_GRANTED) {
                return ToolResult.failure("Brak uprawnienia READ_CALENDAR")
            }

            val cal = Calendar.getInstance()
            if (dateStr != null) {
                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val date = sdf.parse(dateStr)
                if (date != null) cal.time = date
            }
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            val startMillis = cal.timeInMillis
            cal.add(Calendar.DAY_OF_YEAR, days)
            val endMillis = cal.timeInMillis

            val cursor = context.appContext.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(
                    CalendarContract.Events.TITLE,
                    CalendarContract.Events.DTSTART,
                    CalendarContract.Events.DTEND,
                    CalendarContract.Events.EVENT_LOCATION
                ),
                "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} < ?",
                arrayOf(startMillis.toString(), endMillis.toString()),
                CalendarContract.Events.DTSTART
            )

            val events = mutableListOf<String>()
            val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
            val dateFmt = SimpleDateFormat("dd.MM", Locale.US)

            cursor?.use {
                while (it.moveToNext()) {
                    val title = it.getString(0) ?: "—"
                    val start = it.getLong(1)
                    val location = it.getString(3)
                    val dateLabel = dateFmt.format(start)
                    val timeLabel = timeFmt.format(start)
                    val locStr = if (location != null) " @ $location" else ""
                    events.add("$dateLabel $timeLabel — $title$locStr")
                }
            }

            if (events.isEmpty()) {
                ToolResult.success("Brak wydarzeń w wybranym okresie")
            } else {
                ToolResult.success("Wydarzenia:\n${events.joinToString("\n")}")
            }
        } catch (e: Exception) {
            ToolResult.failure("Błąd odczytu kalendarza: ${e.message}")
        }
    }
}
