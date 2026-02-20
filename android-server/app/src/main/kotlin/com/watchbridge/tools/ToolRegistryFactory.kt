package com.watchbridge.tools

import com.watchbridge.settings.AppSettings
import com.watchbridge.tools.impl.AddCalendarEventTool
import com.watchbridge.tools.impl.AddShoppingItemTool
import com.watchbridge.tools.impl.AddTodoTool
import com.watchbridge.tools.impl.AudioWorkerTool
import com.watchbridge.tools.impl.CalculatorTool
import com.watchbridge.tools.impl.CompleteTodoTool
import com.watchbridge.tools.impl.DeepResearchTool
import com.watchbridge.tools.impl.GetDirectionsTool
import com.watchbridge.tools.impl.GetLocationTool
import com.watchbridge.tools.impl.GetWeatherTool
import com.watchbridge.tools.impl.DeleteCalendarEventTool
import com.watchbridge.tools.impl.ListCalendarEventsTool
import com.watchbridge.tools.impl.UpdateCalendarEventTool
import com.watchbridge.tools.impl.ListContactsTool
import com.watchbridge.tools.impl.ListShoppingTool
import com.watchbridge.tools.impl.ListTodosTool
import com.watchbridge.tools.impl.ManageSchedulerTool
import com.watchbridge.tools.impl.MarkBoughtTool
import com.watchbridge.tools.impl.MorningBriefingWorkerTool
import com.watchbridge.tools.impl.NavigateToTool
import com.watchbridge.tools.impl.NoteTool
import com.watchbridge.tools.impl.NotionManagerTool
import com.watchbridge.tools.impl.SearchPlacesTool
import com.watchbridge.tools.impl.SendSmsTool
import com.watchbridge.tools.impl.SetAlarmTool
import com.watchbridge.tools.impl.StandaloneCalendarAndToDoTool
import com.watchbridge.tools.impl.StandaloneRssWorkerTool
import com.watchbridge.tools.impl.WorkerQueueTool
import com.watchbridge.workers.AsyncTaskManager
import com.watchbridge.workers.SchedulerManager

/**
 * Creates a ToolRegistry with all available tools.
 * Injects AsyncTaskManager and SchedulerManager into tools that need them.
 */
object ToolRegistryFactory {

    fun create(
        asyncTaskManager: AsyncTaskManager,
        schedulerManager: SchedulerManager,
        settingsProvider: suspend () -> AppSettings
    ): ToolRegistry {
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
            DeleteCalendarEventTool(),
            UpdateCalendarEventTool(),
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
            // Worker Queue (real status tracking)
            WorkerQueueTool(asyncTaskManager, schedulerManager),
            // Scheduler Management
            ManageSchedulerTool(schedulerManager),
            // Deep Research (fire-and-forget via AsyncTaskManager)
            DeepResearchTool(asyncTaskManager),
            // Notion Manager
            NotionManagerTool(),
            NoteTool(),
            // Audio Worker
            AudioWorkerTool(asyncTaskManager),
            // Morning Briefing
            MorningBriefingWorkerTool(
                asyncTaskManager,
                StandaloneRssWorkerTool(),
                StandaloneCalendarAndToDoTool()
            )
        )

        return ToolRegistry(allTools, settingsProvider)
    }
}
