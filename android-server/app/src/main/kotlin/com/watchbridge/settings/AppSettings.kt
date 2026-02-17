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

    // ──────────── LLM Parameters ────────────
    val temperature: Float = 0.3f,
    val maxOutputTokens: Int = 4096,
    val topP: Float = 0.95f,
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
