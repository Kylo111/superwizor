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
    override val description = "Adds an event to the calendar. Requires title, date, and start time."
    override val parametersSchema = """{"type":"object","properties":{"title":{"type":"string","description":"Event title"},"date":{"type":"string","description":"Date YYYY-MM-DD"},"start_time":{"type":"string","description":"Start time HH:MM"},"end_time":{"type":"string","description":"End time HH:MM (optional, default +1h)"},"description":{"type":"string","description":"Optional description"},"location":{"type":"string","description":"Optional location"}},"required":["title","date","start_time"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val title = args["title"]?.jsonPrimitive?.content ?: return ToolResult.failure("Missing title")
            val date = args["date"]?.jsonPrimitive?.content ?: return ToolResult.failure("Missing date")
            val startTime = args["start_time"]?.jsonPrimitive?.content ?: return ToolResult.failure("Missing start time")
            val endTime = args["end_time"]?.jsonPrimitive?.content
            val description = args["description"]?.jsonPrimitive?.content
            val location = args["location"]?.jsonPrimitive?.content

            if (ContextCompat.checkSelfPermission(context.appContext, Manifest.permission.WRITE_CALENDAR)
                != PackageManager.PERMISSION_GRANTED) {
                return ToolResult.failure("Missing WRITE_CALENDAR permission")
            }

            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            val startMillis = sdf.parse("$date $startTime")?.time ?: return ToolResult.failure("Invalid date/time format")

            val endMillis = if (endTime != null) {
                sdf.parse("$date $endTime")?.time ?: (startMillis + 3600000L)
            } else {
                startMillis + 3600000L // default +1 hour
            }

            // Get first writable calendar
            val calendarId = getFirstWritableCalendarId(context) ?: 1L

            val values = ContentValues().apply {
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DTSTART, startMillis)
                put(CalendarContract.Events.DTEND, endMillis)
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                if (description != null) put(CalendarContract.Events.DESCRIPTION, description)
                if (location != null) put(CalendarContract.Events.EVENT_LOCATION, location)
            }

            val uri = context.appContext.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            val newId = uri?.lastPathSegment

            ToolResult.success("Added event \"$title\" (ID: $newId) on $date at $startTime")
        } catch (e: Exception) {
            ToolResult.failure("Error adding event: ${e.message}")
        }
    }
}

class ListCalendarEventsTool : Tool {
    override val name = "list_calendar_events"
    override val description = "Lists upcoming calendar events for a date or next days."
    override val parametersSchema = """{"type":"object","properties":{"date":{"type":"string","description":"Date YYYY-MM-DD (optional, default today)"},"days":{"type":"integer","description":"Days to look ahead (default 1)"}},"required":[]}"""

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
                    CalendarContract.Events._ID,
                    CalendarContract.Events.TITLE,
                    CalendarContract.Events.DTSTART,
                    CalendarContract.Events.DTEND,
                    CalendarContract.Events.EVENT_LOCATION
                ),
                "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} < ? AND ${CalendarContract.Events.DELETED} = 0",
                arrayOf(startMillis.toString(), endMillis.toString()),
                CalendarContract.Events.DTSTART
            )

            val events = mutableListOf<String>()
            val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
            val dateFmt = SimpleDateFormat("dd.MM", Locale.US)

            cursor?.use {
                while (it.moveToNext()) {
                    val id = it.getLong(0)
                    val title = it.getString(1) ?: "—"
                    val start = it.getLong(2)
                    val location = it.getString(4)
                    val dateLabel = dateFmt.format(start)
                    val timeLabel = timeFmt.format(start)
                    val locStr = if (location != null) " @ $location" else ""
                    events.add("[ID: $id] $dateLabel $timeLabel — $title$locStr")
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

class DeleteCalendarEventTool : Tool {
    override val name = "delete_calendar_event"
    override val description = "Deletes a calendar event by its internal ID."
    override val parametersSchema = """{"type":"object","properties":{"event_id":{"type":"string","description":"Internal ID of the event to delete"}},"required":["event_id"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val eventId = args["event_id"]?.jsonPrimitive?.content ?: return ToolResult.failure("Missing event_id")

            if (ContextCompat.checkSelfPermission(context.appContext, Manifest.permission.WRITE_CALENDAR)
                != PackageManager.PERMISSION_GRANTED) {
                return ToolResult.failure("Missing WRITE_CALENDAR permission")
            }

            val deleted = context.appContext.contentResolver.delete(
                CalendarContract.Events.CONTENT_URI,
                "${CalendarContract.Events._ID} = ?",
                arrayOf(eventId)
            )

            if (deleted > 0) {
                ToolResult.success("Deleted event ID: $eventId")
            } else {
                ToolResult.failure("Could not find event with ID: $eventId")
            }
        } catch (e: Exception) {
            ToolResult.failure("Error deleting event: ${e.message}")
        }
    }
}

class UpdateCalendarEventTool : Tool {
    override val name = "update_calendar_event"
    override val description = "Updates an existing calendar event (reschedule, rename, etc.)."
    override val parametersSchema = """{"type":"object","properties":{"event_id":{"type":"string","description":"Internal ID of the event"},"title":{"type":"string"},"date":{"type":"string","description":"Date YYYY-MM-DD"},"start_time":{"type":"string","description":"HH:MM"},"end_time":{"type":"string","description":"HH:MM"},"description":{"type":"string"},"location":{"type":"string"}},"required":["event_id"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val eventId = args["event_id"]?.jsonPrimitive?.content ?: return ToolResult.failure("Missing event_id")

            if (ContextCompat.checkSelfPermission(context.appContext, Manifest.permission.WRITE_CALENDAR)
                != PackageManager.PERMISSION_GRANTED) {
                return ToolResult.failure("Missing WRITE_CALENDAR permission")
            }

            val values = ContentValues()
            args["title"]?.jsonPrimitive?.content?.let { values.put(CalendarContract.Events.TITLE, it) }
            args["description"]?.jsonPrimitive?.content?.let { values.put(CalendarContract.Events.DESCRIPTION, it) }
            args["location"]?.jsonPrimitive?.content?.let { values.put(CalendarContract.Events.EVENT_LOCATION, it) }

            val date = args["date"]?.jsonPrimitive?.content
            val startTime = args["start_time"]?.jsonPrimitive?.content
            val endTime = args["end_time"]?.jsonPrimitive?.content

            if (date != null && startTime != null) {
                val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                val startMillis = sdf.parse("$date $startTime")?.time
                if (startMillis != null) {
                    values.put(CalendarContract.Events.DTSTART, startMillis)
                    val endMillis = if (endTime != null) {
                        sdf.parse("$date $endTime")?.time ?: (startMillis + 3600000L)
                    } else {
                        startMillis + 3600000L
                    }
                    values.put(CalendarContract.Events.DTEND, endMillis)
                }
            }

            val updated = context.appContext.contentResolver.update(
                CalendarContract.Events.CONTENT_URI,
                values,
                "${CalendarContract.Events._ID} = ?",
                arrayOf(eventId)
            )

            if (updated > 0) {
                ToolResult.success("Updated event ID: $eventId")
            } else {
                ToolResult.failure("Could not find event with ID: $eventId to update")
            }
        } catch (e: Exception) {
            ToolResult.failure("Error updating event: ${e.message}")
        }
    }
}

private fun getFirstWritableCalendarId(context: ToolContext): Long? {
    return try {
        val projection = arrayOf(CalendarContract.Calendars._ID)
        // Level 500 = CONTRIBUTOR, 600 = EDITOR, 700 = OWNER
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= 500"
        
        context.appContext.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            selection,
            null,
            null
        )?.use {
            if (it.moveToFirst()) it.getLong(0) else null
        }
    } catch (e: Exception) {
        null
    }
}
