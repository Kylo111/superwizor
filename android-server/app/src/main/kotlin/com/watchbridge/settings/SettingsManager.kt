package com.watchbridge.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "app_settings")

class SettingsManager(private val context: Context) {

    // ──────────── Keys ────────────
    private object Keys {
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val OPENROUTER_API_KEY = stringPreferencesKey("openrouter_api_key")
        val PERPLEXITY_API_KEY = stringPreferencesKey("perplexity_api_key")
        val JINA_API_KEY = stringPreferencesKey("jina_api_key")
        val GOOGLE_DIRECTIONS_API_KEY = stringPreferencesKey("google_directions_api_key")
        val NOTION_API_KEY = stringPreferencesKey("notion_api_key")

        val NOTION_PARENT_PAGE_ID = stringPreferencesKey("notion_parent_page_id")
        val SERPER_API_KEY = stringPreferencesKey("serper_api_key")
        val FIRECRAWL_API_KEY = stringPreferencesKey("firecrawl_api_key")
        val AZURE_TTS_API_KEY = stringPreferencesKey("azure_tts_api_key")
        val AZURE_TTS_REGION = stringPreferencesKey("azure_tts_region")

        val DEEP_RESEARCH_PROVIDER = stringPreferencesKey("deep_research_provider")

        val ORCHESTRATOR_PROVIDER = stringPreferencesKey("orchestrator_provider")
        val ORCHESTRATOR_MODEL = stringPreferencesKey("orchestrator_model")
        val WORKER_PROVIDER = stringPreferencesKey("worker_provider")
        val WORKER_MODEL = stringPreferencesKey("worker_model")

        // ── Orchestrator LLM Parameters ──
        val ORCH_TEMPERATURE = floatPreferencesKey("orch_temperature")
        val ORCH_MAX_OUTPUT_TOKENS = intPreferencesKey("orch_max_output_tokens")
        val ORCH_TOP_P = floatPreferencesKey("orch_top_p")
        val ORCH_TOP_K = intPreferencesKey("orch_top_k")
        val ORCH_THINKING_BUDGET = intPreferencesKey("orch_thinking_budget")
        val ORCH_REASONING_EFFORT = stringPreferencesKey("orch_reasoning_effort")

        // ── Worker LLM Parameters ──
        val WORKER_TEMPERATURE = floatPreferencesKey("worker_temperature")
        val WORKER_MAX_OUTPUT_TOKENS = intPreferencesKey("worker_max_output_tokens")
        val WORKER_TOP_P = floatPreferencesKey("worker_top_p")
        val WORKER_TOP_K = intPreferencesKey("worker_top_k")
        val WORKER_THINKING_BUDGET = intPreferencesKey("worker_thinking_budget")
        val WORKER_REASONING_EFFORT = stringPreferencesKey("worker_reasoning_effort")

        // ── Legacy keys (read-only for migration) ──
        val TEMPERATURE = floatPreferencesKey("temperature")
        val MAX_OUTPUT_TOKENS = intPreferencesKey("max_output_tokens")
        val TOP_P = floatPreferencesKey("top_p")
        val TOP_K = intPreferencesKey("top_k")

        val TOOL_SMS = booleanPreferencesKey("tool_sms_enabled")
        val TOOL_ALARM = booleanPreferencesKey("tool_alarm_enabled")
        val TOOL_CALENDAR = booleanPreferencesKey("tool_calendar_enabled")
        val TOOL_TODO = booleanPreferencesKey("tool_todo_enabled")
        val TOOL_SHOPPING = booleanPreferencesKey("tool_shopping_enabled")
        val TOOL_PLACES = booleanPreferencesKey("tool_places_enabled")
        val TOOL_NAVIGATION = booleanPreferencesKey("tool_navigation_enabled")
        val TOOL_TRANSPORT = booleanPreferencesKey("tool_transport_enabled")
        val TOOL_WEATHER = booleanPreferencesKey("tool_weather_enabled")
        val TOOL_CALCULATOR = booleanPreferencesKey("tool_calculator_enabled")
        val TOOL_WORKER_QUEUE = booleanPreferencesKey("tool_worker_queue_enabled")
        val TOOL_DEEP_RESEARCH = booleanPreferencesKey("tool_deep_research_enabled")
        val TOOL_SCHEDULER = booleanPreferencesKey("tool_scheduler_enabled")
    }

    // ──────────── Observe settings as Flow ────────────
    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        // Legacy migration: if old keys exist and new don't, use old values
        val legacyTemp = prefs[Keys.TEMPERATURE] ?: 0.3f
        val legacyMaxTokens = prefs[Keys.MAX_OUTPUT_TOKENS] ?: 4096
        val legacyTopP = prefs[Keys.TOP_P] ?: 0.95f
        val legacyTopK = prefs[Keys.TOP_K] ?: 40

        AppSettings(
            geminiApiKey = prefs[Keys.GEMINI_API_KEY] ?: "",
            openRouterApiKey = prefs[Keys.OPENROUTER_API_KEY] ?: "",
            perplexityApiKey = prefs[Keys.PERPLEXITY_API_KEY] ?: "",
            jinaApiKey = prefs[Keys.JINA_API_KEY] ?: "",
            googleDirectionsApiKey = prefs[Keys.GOOGLE_DIRECTIONS_API_KEY] ?: "",
            notionApiKey = prefs[Keys.NOTION_API_KEY] ?: "",

            notionParentPageId = prefs[Keys.NOTION_PARENT_PAGE_ID] ?: "",
            serperApiKey = prefs[Keys.SERPER_API_KEY] ?: "",
            firecrawlApiKey = prefs[Keys.FIRECRAWL_API_KEY] ?: "",
            azureTtsApiKey = prefs[Keys.AZURE_TTS_API_KEY] ?: "",
            azureTtsRegion = prefs[Keys.AZURE_TTS_REGION] ?: "",

            deepResearchProvider = prefs[Keys.DEEP_RESEARCH_PROVIDER] ?: "perplexity",

            orchestratorProvider = prefs[Keys.ORCHESTRATOR_PROVIDER] ?: "gemini",
            orchestratorModel = prefs[Keys.ORCHESTRATOR_MODEL] ?: "gemini-2.0-flash",
            workerProvider = prefs[Keys.WORKER_PROVIDER] ?: "gemini",
            workerModel = prefs[Keys.WORKER_MODEL] ?: "gemini-2.0-flash",

            // Orchestrator params (fall back to legacy if not set yet)
            orchTemperature = prefs[Keys.ORCH_TEMPERATURE] ?: legacyTemp,
            orchMaxOutputTokens = prefs[Keys.ORCH_MAX_OUTPUT_TOKENS] ?: legacyMaxTokens,
            orchTopP = prefs[Keys.ORCH_TOP_P] ?: legacyTopP,
            orchTopK = prefs[Keys.ORCH_TOP_K] ?: legacyTopK,
            orchThinkingBudget = prefs[Keys.ORCH_THINKING_BUDGET] ?: -1,
            orchReasoningEffort = prefs[Keys.ORCH_REASONING_EFFORT] ?: "none",

            // Worker params (fall back to legacy if not set yet)
            workerTemperature = prefs[Keys.WORKER_TEMPERATURE] ?: 0.5f,
            workerMaxOutputTokens = prefs[Keys.WORKER_MAX_OUTPUT_TOKENS] ?: legacyMaxTokens,
            workerTopP = prefs[Keys.WORKER_TOP_P] ?: legacyTopP,
            workerTopK = prefs[Keys.WORKER_TOP_K] ?: legacyTopK,
            workerThinkingBudget = prefs[Keys.WORKER_THINKING_BUDGET] ?: -1,
            workerReasoningEffort = prefs[Keys.WORKER_REASONING_EFFORT] ?: "none",

            toolSmsEnabled = prefs[Keys.TOOL_SMS] ?: false,
            toolAlarmEnabled = prefs[Keys.TOOL_ALARM] ?: false,
            toolCalendarEnabled = prefs[Keys.TOOL_CALENDAR] ?: false,
            toolTodoEnabled = prefs[Keys.TOOL_TODO] ?: true,
            toolShoppingEnabled = prefs[Keys.TOOL_SHOPPING] ?: true,
            toolPlacesEnabled = prefs[Keys.TOOL_PLACES] ?: false,
            toolNavigationEnabled = prefs[Keys.TOOL_NAVIGATION] ?: false,
            toolTransportEnabled = prefs[Keys.TOOL_TRANSPORT] ?: false,
            toolWeatherEnabled = prefs[Keys.TOOL_WEATHER] ?: false,
            toolCalculatorEnabled = prefs[Keys.TOOL_CALCULATOR] ?: true,
            toolWorkerQueueEnabled = prefs[Keys.TOOL_WORKER_QUEUE] ?: true,
            toolDeepResearchEnabled = prefs[Keys.TOOL_DEEP_RESEARCH] ?: true,
            toolSchedulerEnabled = prefs[Keys.TOOL_SCHEDULER] ?: true
        )
    }

    // ──────────── Get current settings (suspend) ────────────
    suspend fun getSettings(): AppSettings = settingsFlow.first()

    // ──────────── Save full settings ────────────
    suspend fun saveSettings(settings: AppSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.GEMINI_API_KEY] = settings.geminiApiKey
            prefs[Keys.OPENROUTER_API_KEY] = settings.openRouterApiKey
            prefs[Keys.PERPLEXITY_API_KEY] = settings.perplexityApiKey
            prefs[Keys.JINA_API_KEY] = settings.jinaApiKey
            prefs[Keys.GOOGLE_DIRECTIONS_API_KEY] = settings.googleDirectionsApiKey
            prefs[Keys.NOTION_API_KEY] = settings.notionApiKey

            prefs[Keys.NOTION_PARENT_PAGE_ID] = settings.notionParentPageId
            prefs[Keys.SERPER_API_KEY] = settings.serperApiKey
            prefs[Keys.FIRECRAWL_API_KEY] = settings.firecrawlApiKey
            prefs[Keys.AZURE_TTS_API_KEY] = settings.azureTtsApiKey
            prefs[Keys.AZURE_TTS_REGION] = settings.azureTtsRegion

            prefs[Keys.DEEP_RESEARCH_PROVIDER] = settings.deepResearchProvider

            prefs[Keys.ORCHESTRATOR_PROVIDER] = settings.orchestratorProvider
            prefs[Keys.ORCHESTRATOR_MODEL] = settings.orchestratorModel
            prefs[Keys.WORKER_PROVIDER] = settings.workerProvider
            prefs[Keys.WORKER_MODEL] = settings.workerModel

            // Orchestrator LLM params
            prefs[Keys.ORCH_TEMPERATURE] = settings.orchTemperature
            prefs[Keys.ORCH_MAX_OUTPUT_TOKENS] = settings.orchMaxOutputTokens
            prefs[Keys.ORCH_TOP_P] = settings.orchTopP
            prefs[Keys.ORCH_TOP_K] = settings.orchTopK
            prefs[Keys.ORCH_THINKING_BUDGET] = settings.orchThinkingBudget
            prefs[Keys.ORCH_REASONING_EFFORT] = settings.orchReasoningEffort

            // Worker LLM params
            prefs[Keys.WORKER_TEMPERATURE] = settings.workerTemperature
            prefs[Keys.WORKER_MAX_OUTPUT_TOKENS] = settings.workerMaxOutputTokens
            prefs[Keys.WORKER_TOP_P] = settings.workerTopP
            prefs[Keys.WORKER_TOP_K] = settings.workerTopK
            prefs[Keys.WORKER_THINKING_BUDGET] = settings.workerThinkingBudget
            prefs[Keys.WORKER_REASONING_EFFORT] = settings.workerReasoningEffort

            prefs[Keys.TOOL_SMS] = settings.toolSmsEnabled
            prefs[Keys.TOOL_ALARM] = settings.toolAlarmEnabled
            prefs[Keys.TOOL_CALENDAR] = settings.toolCalendarEnabled
            prefs[Keys.TOOL_TODO] = settings.toolTodoEnabled
            prefs[Keys.TOOL_SHOPPING] = settings.toolShoppingEnabled
            prefs[Keys.TOOL_PLACES] = settings.toolPlacesEnabled
            prefs[Keys.TOOL_NAVIGATION] = settings.toolNavigationEnabled
            prefs[Keys.TOOL_TRANSPORT] = settings.toolTransportEnabled
            prefs[Keys.TOOL_WEATHER] = settings.toolWeatherEnabled
            prefs[Keys.TOOL_CALCULATOR] = settings.toolCalculatorEnabled
            prefs[Keys.TOOL_WORKER_QUEUE] = settings.toolWorkerQueueEnabled
            prefs[Keys.TOOL_DEEP_RESEARCH] = settings.toolDeepResearchEnabled
            prefs[Keys.TOOL_SCHEDULER] = settings.toolSchedulerEnabled
        }
    }

    // ──────────── Convenience: update single API key ────────────
    suspend fun updateApiKey(provider: String, key: String) {
        context.dataStore.edit { prefs ->
            when (provider) {
                "gemini" -> prefs[Keys.GEMINI_API_KEY] = key
                "openrouter" -> prefs[Keys.OPENROUTER_API_KEY] = key
                "perplexity" -> prefs[Keys.PERPLEXITY_API_KEY] = key
                "google_directions" -> prefs[Keys.GOOGLE_DIRECTIONS_API_KEY] = key
            }
        }
    }

    // ──────────── Convenience: update provider & model ────────────
    suspend fun updateOrchestratorProvider(provider: String, model: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ORCHESTRATOR_PROVIDER] = provider
            prefs[Keys.ORCHESTRATOR_MODEL] = model
        }
    }

    suspend fun updateWorkerProvider(provider: String, model: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WORKER_PROVIDER] = provider
            prefs[Keys.WORKER_MODEL] = model
        }
    }


    // ──────────── Export / Import (JSON) ────────────

    fun exportSettingsToJson(settings: AppSettings): String {
        return kotlinx.serialization.json.Json { prettyPrint = true }.encodeToString(AppSettings.serializer(), settings)
    }

    fun importSettingsFromJson(json: String): AppSettings {
        return kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(AppSettings.serializer(), json)
    }
}
