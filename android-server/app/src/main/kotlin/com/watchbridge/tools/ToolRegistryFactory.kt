package com.watchbridge.tools

import com.watchbridge.settings.AppSettings
import com.watchbridge.tools.impl.AddCalendarEventTool
import com.watchbridge.tools.impl.AddShoppingItemTool
import com.watchbridge.tools.impl.AddTodoTool
import com.watchbridge.tools.impl.CalculatorTool
import com.watchbridge.tools.impl.CompleteTodoTool
import com.watchbridge.tools.impl.GetDirectionsTool
import com.watchbridge.tools.impl.GetLocationTool
import com.watchbridge.tools.impl.GetWeatherTool
import com.watchbridge.tools.impl.ListCalendarEventsTool
import com.watchbridge.tools.impl.ListContactsTool
import com.watchbridge.tools.impl.ListShoppingTool
import com.watchbridge.tools.impl.ListTodosTool
import com.watchbridge.tools.impl.MarkBoughtTool
import com.watchbridge.tools.impl.NavigateToTool
import com.watchbridge.tools.impl.SearchPlacesTool
import com.watchbridge.tools.impl.SendSmsTool
import com.watchbridge.tools.impl.SetAlarmTool
import com.watchbridge.tools.impl.WorkerQueueTool

/**
 * Creates a ToolRegistry with all available tools.
 */
object ToolRegistryFactory {

    fun create(settingsProvider: suspend () -> AppSettings): ToolRegistry {
        val allTools = listOf(
            // SMS & Contacts
            SendSmsTool(),
            ListContactsTool(),
            // Location
            GetLocationTool(),
            // Alarm
            SetAlarmTool(),
            // Calendar
            AddCalendarEventTool(),
            ListCalendarEventsTool(),
            // TODO
            AddTodoTool(),
            ListTodosTool(),
            CompleteTodoTool(),
            // Shopping
            AddShoppingItemTool(),
            ListShoppingTool(),
            MarkBoughtTool(),
            // Navigation & Places
            NavigateToTool(),
            GetDirectionsTool(),
            SearchPlacesTool(),
            // Weather
            GetWeatherTool(),
            // Calculator
            CalculatorTool(),
            // Worker Queue
            WorkerQueueTool()
        )

        return ToolRegistry(allTools, settingsProvider)
    }
}
