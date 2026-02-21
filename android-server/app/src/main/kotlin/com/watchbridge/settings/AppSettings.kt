package com.watchbridge.settings

import kotlinx.serialization.Serializable

@Serializable
data class AppSettings(
    // ──────────── API Keys ────────────
    val geminiApiKey: String = "",
    val openRouterApiKey: String = "",
    val perplexityApiKey: String = "",
    val jinaApiKey: String = "",
    val googleDirectionsApiKey: String = "",
    val notionApiKey: String = "",

    val notionParentPageId: String = "",
    val serperApiKey: String = "",
    val firecrawlApiKey: String = "",

    // ──────────── Azure TTS ────────────
    val azureTtsApiKey: String = "",
    val azureTtsRegion: String = "",

    // ──────────── Deep Research Provider ────────────
    val deepResearchProvider: String = "perplexity",  // "perplexity" | "jina"

    // ──────────── Orchestrator Provider & Model ────────────
    val orchestratorProvider: String = "gemini",     // "gemini" | "openrouter"
    val orchestratorModel: String = "gemini-2.0-flash",

    // ──────────── Worker Provider & Model ────────────
    val workerProvider: String = "gemini",
    val workerModel: String = "gemini-2.0-flash",

    // ──────────── Orchestrator LLM Parameters ────────────
    val orchTemperature: Float = 0.3f,
    val orchMaxOutputTokens: Int = 4096,
    val orchTopP: Float = 0.95f,
    val orchTopK: Int = 40,
    val orchThinkingBudget: Int = -1,         // Gemini 2.5+: -1=dynamic, 0=off, 128-32768
    val orchReasoningEffort: String = "none",  // OpenRouter: none/low/medium/high

    // ──────────── Worker LLM Parameters ────────────
    val workerTemperature: Float = 0.5f,
    val workerMaxOutputTokens: Int = 4096,
    val workerTopP: Float = 0.95f,
    val workerTopK: Int = 40,
    val workerThinkingBudget: Int = -1,
    val workerReasoningEffort: String = "none",

    // ──────────── Legacy (migration helpers) ────────────
    @Deprecated("Use orchTemperature/workerTemperature instead")
    val temperature: Float = 0.3f,
    @Deprecated("Use orchMaxOutputTokens/workerMaxOutputTokens instead")
    val maxOutputTokens: Int = 4096,
    @Deprecated("Use orchTopP/workerTopP instead")
    val topP: Float = 0.95f,
    @Deprecated("Use orchTopK/workerTopK instead")
    val topK: Int = 40,

    // ──────────── Tool Toggles ────────────
    val toolSmsEnabled: Boolean = true,
    val toolAlarmEnabled: Boolean = true,
    val toolCalendarEnabled: Boolean = true,
    val toolTodoEnabled: Boolean = true,
    val toolShoppingEnabled: Boolean = true,
    val toolPlacesEnabled: Boolean = true,
    val toolNavigationEnabled: Boolean = true,
    val toolTransportEnabled: Boolean = true,
    val toolWeatherEnabled: Boolean = true,
    val toolCalculatorEnabled: Boolean = true,
    val toolWorkerQueueEnabled: Boolean = true,
    val toolDeepResearchEnabled: Boolean = true,
    val toolSchedulerEnabled: Boolean = true
)
