package com.watchbridge.tools

import com.watchbridge.llm.ToolDefinition
import com.watchbridge.settings.AppSettings

/**
 * Registry of all available tools. Filters by AppSettings tool toggles.
 */
class ToolRegistry(
    private val allTools: List<Tool>,
    private val settingsProvider: suspend () -> AppSettings
) {
    /**
     * Get list of enabled tools based on current settings.
     */
    suspend fun getEnabledTools(): List<Tool> {
        val settings = settingsProvider()
        return allTools.filter { tool -> isToolEnabled(tool.name, settings) }
    }

    /**
     * Get ToolDefinitions for LLM (only enabled tools).
     */
    suspend fun getToolDefinitions(): List<ToolDefinition> {
        return getEnabledTools().map { it.toToolDefinition() }
    }

    /**
     * Find a tool by name (regardless of enabled/disabled state).
     */
    fun getTool(name: String): Tool? = allTools.find { it.name == name }

    /**
     * Check if a specific tool is enabled.
     */
    private fun isToolEnabled(toolName: String, settings: AppSettings): Boolean {
        return when (toolName) {
            "send_sms", "list_contacts" -> settings.toolSmsEnabled
            "set_alarm" -> settings.toolAlarmEnabled
            "add_calendar_event", "list_calendar_events", "delete_calendar_event", "update_calendar_event" -> settings.toolCalendarEnabled
            "add_todo", "list_todos", "complete_todo" -> settings.toolTodoEnabled
            "add_shopping_item", "list_shopping", "mark_bought" -> settings.toolShoppingEnabled
            "search_places" -> settings.toolPlacesEnabled
            "navigate_to" -> settings.toolNavigationEnabled
            "get_directions" -> settings.toolTransportEnabled
            "get_weather" -> settings.toolWeatherEnabled
            "calculate" -> settings.toolCalculatorEnabled
            "list_worker_queue" -> settings.toolWorkerQueueEnabled
            "deep_research" -> settings.toolDeepResearchEnabled
            "notion_manager" -> settings.toolDeepResearchEnabled // Bind to Deep Research toggle
            "manage_scheduler" -> settings.toolSchedulerEnabled
            else -> true // Unknown tools enabled by default
        }
    }
}
