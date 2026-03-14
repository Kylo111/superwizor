package com.watchbridge.tools.impl

import android.util.Log
import com.watchbridge.research.DeepResearchResult
import com.watchbridge.research.GeminiGroundingClient
import com.watchbridge.research.JinaDeepSearchClient
import com.watchbridge.research.NotionClient
import com.watchbridge.research.PerplexityClient
import com.watchbridge.research.ResearchFilters
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import com.watchbridge.workers.AsyncTaskManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Deep Research Tool — performs comprehensive internet research
 * using Perplexity API (sonar) + Gemini Google Search grounding,
 * then synthesizes a detailed MD report.
 *
 * IMPORTANT: This tool is **fire-and-forget**. It validates parameters,
 * submits the research to AsyncTaskManager, and returns immediately
 * with a task-ID. The actual research runs in the background and
 * can take 5-15 minutes. Status can be queried via list_worker_queue.
 *
 * Flow (runs in background):
 * 1. Perplexity sonar + pro-search with filters → raw results + citations
 * 2. Gemini + Google Search grounding → additional results + metadata
 * 3. Gemini synthesis → final MD report with tables and conclusions
 * 4. Save locally as .md file (ALWAYS)
 * 5. Publish to Notion (ONLY if notionApiKey is configured)
 */
class DeepResearchTool(
    private val asyncTaskManager: AsyncTaskManager
) : Tool {

    companion object {
        private const val TAG = "DeepResearchTool"
    }

    override val name = "deep_research"

    override val description = """Performs deep internet research on a topic. Uses multiple sources (Perplexity/Jina + Google Search) to gather information, then generates a detailed Markdown report with tables, conclusions, and sources. Report is saved as a .md file.

IMPORTANT: This tool is ASYNCHRONOUS — it immediately returns a task ID. The research runs in the background for 5-15 minutes. Check status using `list_worker_queue`.

IMPORTANT — choose reasoning_effort:
- "low" → lifestyle, comparisons, recipes, entertainment
- "high" → law, medicine, finance, science, security, life decisions

PROJECT: Check User Card `projects.current` and `projects.list`. Use matching project name. If new topic, create new project (short 2-3 word name) and update User Card."""

    override val parametersSchema = """{
        "type": "object",
        "properties": {
            "research_prompt": {
                "type": "string",
                "description": "Detailed description of the research goal"
            },
            "project_name": {
                "type": "string",
                "description": "Research project name (2-3 words). Report will be saved in this project folder. Default: 'ogolne'."
            },
            "search_recency_filter": {
                "type": "string",
                "description": "Recency filter: 'day', 'week', 'month' or 'year'. DO NOT mix with date filters.",
                "enum": ["day", "week", "month", "year"]
            },
            "search_after_date_filter": {
                "type": "string",
                "description": "Show results published after this date. Format: MM/DD/YYYY"
            },
            "search_before_date_filter": {
                "type": "string",
                "description": "Show results published before this date. Format: MM/DD/YYYY"
            },
            "last_updated_after_filter": {
                "type": "string",
                "description": "Show results updated after this date. Format: MM/DD/YYYY"
            },
            "last_updated_before_filter": {
                "type": "string",
                "description": "Show results updated before this date. Format: MM/DD/YYYY"
            },
            "reasoning_effort": {
                "type": "string",
                "description": "Research depth: 'low' for lifestyle, 'high' for complex topics. Default: 'high'.",
                "enum": ["low", "medium", "high"]
            },
            "generate_audio": {
                "type": "boolean",
                "description": "If true, generates an audio version (podcast/narrator) after the report is created."
            },
            "audio_mode": {
                "type": "string",
                "enum": ["narrator", "podcast"],
                "description": "Audio style: 'narrator' (summary) or 'podcast' (conversation). Default: 'narrator'."
            }
        },
        "required": ["research_prompt"]
    }"""

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

    /**
     * Validates inputs and immediately submits the research to AsyncTaskManager.
     * Returns a task-ID within milliseconds — does NOT block.
     */
    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = json.parseToJsonElement(arguments).jsonObject
            val researchPrompt = args["research_prompt"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak wymaganego pola: research_prompt")

            val settings = context.settings
            val deepResearchProvider = settings.deepResearchProvider
            val reasoningEffort = args["reasoning_effort"]?.jsonPrimitive?.content ?: "medium"
            val projectName = args["project_name"]?.jsonPrimitive?.content ?: "ogolne"
            
            // Audio parameters
            val generateAudio = args["generate_audio"]?.jsonPrimitive?.booleanOrNull ?: false
            val audioMode = args["audio_mode"]?.jsonPrimitive?.content ?: "narrator"

            // Parse filters (validated up-front, before async dispatch)
            val filters = ResearchFilters(
                searchRecencyFilter = args["search_recency_filter"]?.jsonPrimitive?.content,
                searchAfterDateFilter = args["search_after_date_filter"]?.jsonPrimitive?.content,
                searchBeforeDateFilter = args["search_before_date_filter"]?.jsonPrimitive?.content,
                lastUpdatedAfterFilter = args["last_updated_after_filter"]?.jsonPrimitive?.content,
                lastUpdatedBeforeFilter = args["last_updated_before_filter"]?.jsonPrimitive?.content
            )

            // ── Validate API Keys ──
            // Logic: Use New Pipeline (Serper+Firecrawl+Jina) ONLY if:
            // 1. User did NOT explicitly select "perplexity" (Sonar) in Deep Research Provider settings.
            // 2. Serper and Firecrawl keys are available.
            val selectedProvider = settings.deepResearchProvider // "perplexity" or "jina"
            val hasNewPipelineKeys = settings.serperApiKey.isNotBlank() && settings.firecrawlApiKey.isNotBlank()
            
            val useNewPipeline = (selectedProvider != "perplexity") && hasNewPipelineKeys
            
            Log.i(TAG, "Pipeline selection: Provider=$selectedProvider, HasKeys=$hasNewPipelineKeys -> UseNewPipeline=$useNewPipeline, Audio=$generateAudio")

            if (!useNewPipeline) {
                // Legacy validation for Perplexity or Jina DeepSearch
                when (selectedProvider) {
                    "jina" -> {
                         // If user selected Jina but lacks Serper/Firecrawl keys, they might mean legacy Jina Reader?
                         // Or maybe they just forgot keys.
                         if (!hasNewPipelineKeys && settings.jinaApiKey.isBlank()) {
                             return ToolResult.failure("Brak klucza Jina API (lub kluczy Serper/Firecrawl dla nowego trybu).")
                         }
                    }
                    else -> {
                        // Perplexity
                        if (settings.perplexityApiKey.isBlank()) return ToolResult.failure("Brak klucza Perplexity API.")
                    }
                }
            }
            
            // Ensure we have a valid LLM key for synthesis (Gemini or OpenRouter)
            if (settings.geminiApiKey.isBlank() && settings.openRouterApiKey.isBlank()) {
                return ToolResult.failure("Brak klucza LLM (Gemini lub OpenRouter) do syntezy raportu. Skonfiguruj go w Ustawieniach.")
            }

            Log.i(TAG, "Submitting deep research (fire-and-forget): '${researchPrompt.take(80)}...' pipeline=$useNewPipeline project=$projectName")

            // ── Submit to AsyncTaskManager ──
            val taskId = asyncTaskManager.submitTask(
                context = context.appContext,
                workerName = "deep_research",
                description = researchPrompt.take(100)
            ) {
                try {
                    executeResearch(
                        context = context,
                        researchPrompt = researchPrompt,
                        deepResearchProvider = deepResearchProvider,
                        reasoningEffort = reasoningEffort,
                        projectName = projectName,
                        filters = filters,
                        useNewPipeline = useNewPipeline,
                        generateAudio = generateAudio,
                        audioMode = audioMode
                    )
                } catch (e: Exception) {
                    val errorMsg = "Deep research FAILED: ${e.message}\nStack: ${e.stackTraceToString()}"
                    Log.e(TAG, errorMsg)
                    
                    // Write to file for debugging
                    try {
                        val errorFile = File(context.appContext.filesDir, "deep_research_error.txt")
                        errorFile.writeText(errorMsg)
                        Log.i(TAG, "Error saved to ${errorFile.absolutePath}")
                    } catch (ioe: Exception) {
                        Log.e(TAG, "Failed to save error log", ioe)
                    }

                    sendNotification(
                        context.appContext,
                        "Błąd raportu: $projectName",
                        "Szczegóły w pliku: deep_research_error.txt (błąd: ${e.message?.take(50)})",
                        null
                    )
                    throw e
                }
            }

            ToolResult.success(
                "✅ Badanie zlecone w tle (ID: $taskId).\n" +
                "📋 Temat: ${researchPrompt.take(80)}\n" +
                "📁 Projekt: $projectName\n" +
                "⚙️ Tryb: ${if (useNewPipeline) "Modular Pipeline (Serper+Firecrawl+Jina)" else "Standard ($deepResearchProvider)"}\n" +
                "ℹ️ Zapytaj o status używając narzędzia list_worker_queue."
            )

        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Validation error", e)
            ToolResult.failure("Błąd walidacji filtrów: ${e.message}")
        } catch (e: Exception) {
            Log.e(TAG, "Deep research submission failed", e)
            ToolResult.failure("Nieoczekiwany błąd: ${e.message}")
        }
    }

    // ──────────── Background execution ────────────

    private suspend fun executeResearch(
        context: ToolContext,
        researchPrompt: String,
        deepResearchProvider: String,
        reasoningEffort: String,
        projectName: String,
        filters: ResearchFilters,
        useNewPipeline: Boolean, // This flag is now "are Serper/Firecrawl keys available?"
        generateAudio: Boolean,
        audioMode: String
    ): String {
        val settings = context.settings
        
        var legacyText = ""
        var legacySources = emptyList<String>()
        var modularDocs = emptyList<com.watchbridge.research.pipeline.ScrapedDocument>()
        
        var primaryError: String? = null
        var modularError: String? = null
        var groundingError: String? = null

        // Pass 1: Try Primary Provider (Perplexity/Jina)
        try {
            Log.d(TAG, "Pass 1: Starting Primary Web Search via $deepResearchProvider...")
            val res = when (deepResearchProvider) {
                "jina" -> {
                    if (settings.jinaApiKey.isNotBlank()) {
                        JinaDeepSearchClient(settings.jinaApiKey).search(researchPrompt, reasoningEffort)
                    } else {
                        throw IllegalStateException("Brak klucza Jina API")
                    }
                }
                else -> { // perplexity
                    if (settings.perplexityApiKey.isNotBlank()) {
                        PerplexityClient(settings.perplexityApiKey).search(researchPrompt, filters)
                    } else {
                        throw IllegalStateException("Brak klucza Perplexity API")
                    }
                }
            }
            legacyText = res.first
            legacySources = res.second
        } catch (e: Exception) {
            primaryError = "Primary ($deepResearchProvider) zawiódł: ${e.message}"
            Log.w(TAG, primaryError)
        }

        // Pass 2: Fallback to Modular Pipeline if Primary Failed and Keys Are Present
        val hasNewPipelineKeys = settings.serperApiKey.isNotBlank() && settings.firecrawlApiKey.isNotBlank()
        
        // We run Modular if:
        // 1. Primary failed, OR
        // 2. The user explicitly chose NOT perplexity, but we still have Serper/Firecrawl
        val shouldRunModular = (legacyText.isBlank() && hasNewPipelineKeys) || useNewPipeline

        if (shouldRunModular) {
            try {
                Log.d(TAG, "Pass 2: Starting Modular Pipeline (Serper+Firecrawl) as fallback or explicit choice...")
                val orchestrator = com.watchbridge.research.pipeline.DeepResearchOrchestrator(settings)
                modularDocs = orchestrator.gatherResearch(
                    prompt = researchPrompt,
                    recencyFilter = filters.searchRecencyFilter
                ) { status -> Log.d(TAG, "Modular Status: $status") }
            } catch (e: Exception) {
                modularError = "Modular Fallback zawiódł: ${e.message}"
                Log.w(TAG, modularError)
            }
        }

        // Pass 3: Gemini Grounding (Always run if we have a key, acts as ultimate safety net)
        var groundingText = ""
        var groundingSources = emptyList<String>()
        if (settings.geminiApiKey.isNotBlank()) {
            try {
                Log.d(TAG, "Pass 3: Gemini grounding search...")
                val client = GeminiGroundingClient(settings.geminiApiKey)
                val (gt, gs) = client.searchWithGrounding(researchPrompt)
                groundingText = gt
                groundingSources = gs
            } catch (e: Exception) {
               groundingError = "Phase 3 SKIPPED — Gemini grounding failed: ${e.message}"
               Log.w(TAG, groundingError)
            }
        }

        // Validate results: If absolutely everything is completely empty, then we failed.
        if (legacyText.isBlank() && modularDocs.isEmpty() && groundingText.isBlank()) {
            val msg = buildString {
                appendLine("RAPORT NIEUDANY. Wszystkie systemy (Primary, Modular, Grounding) zawiodły.")
                appendLine("Powód 1 (Primary): ${primaryError ?: "Nie uruchamiano/Brak danych"}")
                appendLine("Powód 2 (Modular): ${modularError ?: "Nie uruchamiano/Brak danych (puste wyniki)"}")
                appendLine("Powód 3 (Grounding): ${groundingError ?: "Nie uruchamiano/Brak klucza Gemini"}")
            }
            Log.e(TAG, msg)
            throw RuntimeException(msg)
        }

        val modularSources = modularDocs.map { it.url }
        val allSources = (legacySources + modularSources).distinct()

        Log.i(TAG, "Research Complete. Legacy sources: ${legacySources.size}, Modular docs: ${modularDocs.size}, Grounding sources: ${groundingSources.size}. Combined sources: ${allSources.size}")

        // ── Phase 4: Synthesis ──
        Log.i(TAG, "Phase 4: Synthesizing Combined Report...")
        
        // Sanitize prompt for synthesis to avoid "leakage" of audio instructions into the text report
        // If the user said "Research X and make a podcast", we want the report to just be about X.
        val sanitizedPromptForSynthesis = researchPrompt
            .replace(Regex("(?i)(generate|make|create|write).{0,10}(podcast|audio|mp3|script)"), "")
            .replace(Regex("(?i)(podcast|audio|mp3)"), "")
            .trim()

        val synthesisPrompt = buildCombinedSynthesisPrompt(
            originalPrompt = sanitizedPromptForSynthesis.ifBlank { researchPrompt }, // fallback if we stripped everything
            legacyProviderName = deepResearchProvider,
            legacyText = legacyText,
            legacySources = legacySources,
            modularDocs = modularDocs,
            groundingText = groundingText,
            groundingSources = groundingSources
        )

        val reportMarkdown = synthesizeReport(settings, synthesisPrompt) 
            ?: buildFallbackReport(researchPrompt, legacyText + "\n\n" + modularDocs.joinToString("\n") { it.markdownContent.take(500) }, allSources)

        // ── Phase 4 & 5: Save & Publish ──
        val localPath = saveLocalReport(context, researchPrompt, reportMarkdown, projectName)
        val notionUrl = publishToNotion(context, settings, projectName, researchPrompt, reportMarkdown)

        val finalResult = DeepResearchResult(
            reportMarkdown = reportMarkdown,
            localFilePath = localPath,
            notionPageUrl = notionUrl,
            searchSources = allSources,
            groundingSources = groundingSources
        )

        val summary = buildResultSummary(finalResult, settings.notionApiKey.isNotBlank())
        
        sendNotification(
            context.appContext,
            "Raport gotowy: $projectName",
            "Badanie zakończone. Kliknij, aby zobaczyć.",
            localPath
        )

        // ── Phase 6: Audio Chaining ──
        if (generateAudio) {
            try {
                Log.i(TAG, "Chaining Audio Worker (Mode: $audioMode)...")
                val audioArgs = buildJsonObject {
                    put("source_text", localPath)
                    put("mode", audioMode)
                    put("project_name", projectName)
                    put("autoplay", true) 
                }.toString()
                
                AudioWorkerTool(asyncTaskManager).execute(audioArgs, context)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to chain Audio Worker", e)
            }
        }

        return summary
    }

    private suspend fun synthesizeReport(settings: com.watchbridge.settings.AppSettings, prompt: String): String? {
        try {
            if (settings.geminiApiKey.isNotBlank()) {
                Log.d(TAG, "Synthesizing with Gemini...")
                return GeminiGroundingClient(settings.geminiApiKey).synthesizeReport(prompt)
            } else if (settings.openRouterApiKey.isNotBlank()) {
                Log.d(TAG, "Synthesizing with OpenRouter...")
                val openRouter = com.watchbridge.llm.OpenRouterProvider(settings.openRouterApiKey)
                val model = when {
                    settings.workerProvider == "openrouter" && settings.workerModel.isNotBlank() -> settings.workerModel
                    settings.orchestratorProvider == "openrouter" && settings.orchestratorModel.isNotBlank() -> settings.orchestratorModel
                    else -> "google/gemini-2.0-flash-001" // fallback
                }
                
                Log.d(TAG, "Using model: $model")
                val response = openRouter.chat(
                    messages = listOf(com.watchbridge.llm.ChatMessage(role = "user", content = prompt)),
                    tools = null,
                    settings = com.watchbridge.llm.LlmSettings(model = model, temperature = 0.3f, maxOutputTokens = 8192)
                )
                return response.content
            }
        } catch (e: Exception) {
            Log.e(TAG, "Synthesis failed", e)
        }
        return null
    }

    private suspend fun publishToNotion(
        context: ToolContext,
        settings: com.watchbridge.settings.AppSettings,
        projectName: String,
        prompt: String,
        markdown: String
    ): String? {
        if (settings.notionApiKey.isBlank() || settings.notionParentPageId.isBlank()) return null
        
        return try {
            val client = com.watchbridge.research.NotionClient(settings.notionApiKey)
            val rootId = settings.notionParentPageId
            val projectFolder = client.findPage(rootId, projectName)
            
            val targetParentId = if (projectFolder != null) {
                projectFolder.id
            } else {
                val newId = client.createPage(rootId, projectName, "") 
                newId ?: rootId
            }

            val title = generateReportTitle(prompt)
            val reportId = client.createPage(targetParentId, title, markdown)
            
            if (reportId != null) "https://notion.so/${reportId.replace("-", "")}" else null
        } catch (e: Exception) {
            Log.e(TAG, "Notion publishing failed", e)
            null
        }
    }

    private fun sendNotification(context: android.content.Context, title: String, message: String, filePath: String?) {
        val notificationManager = context.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val channelId = "watch_bridge_channel_v2" // Must match WatchBridgeService.CHANNEL_ID

        val intent = if (filePath != null) {
            android.content.Intent(context, com.watchbridge.ui.ReportsActivity::class.java).apply {
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        } else {
             android.content.Intent(context, com.watchbridge.ui.ChatActivity::class.java).apply {
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }

        val pendingIntent = android.app.PendingIntent.getActivity(
            context,
            0,
            intent,
            android.app.PendingIntent.FLAG_ONE_SHOT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val notification = androidx.core.app.NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .build()

        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }

    private fun buildCombinedSynthesisPrompt(
        originalPrompt: String,
        legacyProviderName: String,
        legacyText: String,
        legacySources: List<String>,
        modularDocs: List<com.watchbridge.research.pipeline.ScrapedDocument>,
        groundingText: String,
        groundingSources: List<String>
    ): String {
        val currentDate = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        return """
Jesteś wybitnym analitykiem i researcherem. Twoim zadaniem jest stworzenie **BARDZO SZCZEGÓŁOWEGO, DŁUGIEGO i WYCZERPUJĄCEGO** raportu badawczego.

## KONTEKST:
- Data dzisiejsza: $currentDate (Używaj tej daty jako punktu odniesienia "teraz").
- Nie jesteś producentem audio. Twoim jedynym celem jest TEKST RAPORTU.

## CEL BADANIA:
$originalPrompt

Oto komplet materiałów (połącz wiedzę ze wszystkich źródeł):

--- ŹRÓDŁO A: Wstępny Research ($legacyProviderName - Sonar) ---
${legacyText.take(20000)}

Cytowania A:
${legacySources.joinToString("\n") { "- $it" }}

--- ŹRÓDŁO B: Głęboki Research (Pełna treść stron - Firecrawl) ---
${modularDocs.mapIndexed { i, doc -> 
    "Dokument ${i+1}: ${doc.title}\nURL: ${doc.url}\nTreść (wycinek):\n${doc.markdownContent.take(12000)}\n" 
}.joinToString("\n\n")}

--- ŹRÓDŁO C: Google Grounding ---
$groundingText
Źródła C:
${groundingSources.joinToString("\n") { "- $it" }}

## KRYTYCZNE INSTRUKCJE DO RAPORTU (PRZESTRZEGAJ BEZWZGLĘDNIE):
1. **DŁUGOŚĆ I GŁĘBOKOŚĆ**: Raport musi być **DŁUGI** (minimum 1500-2000 słów). Nie pisz ogólników. Pisz konkrety, liczby, daty, niuanse.
2. **STRUKTURA**:
   - **Tytuł** (#)
   - **Wprowadzenie**: Kontekst i definicja problemu.
   - **Głęboka Analiza** (wielopoziomowe nagłówki ##, ###): Rozbij temat na czynniki pierwsze.
   - **Konflikty i Rozbieżności**: Jeśli źródła się różnią, napisz o tym wprost.
   - **Tabele i Listy**: Używaj ich do zagęszczenia danych.
   - **Wnioski i Rekomendacje**: Praktyczne podsumowanie.
   - **Pełna Bibliografia** (na końcu): Lista numerowana wszystkich źródeł z linkami.
3. **CYTOWANIA**: W tekście używaj przypisów [1], [2] odnoszących się do bibliografii. Każdy fakt musi mieć źródło.
4. **JĘZYK**: Polski profesjonalny, akademicki/ekspercki.
5. **TYLKO TEKST**: NIE generuj scenariuszy, dialogów, wstępów do podcastów ani znaczników audio. Tylko profesjonalny raport tekstowy.
6. **DATA**: Pamiętaj, że dziś jest $currentDate.
7. **HALUCYNACJE**: Opieraj się WYŁĄCZNIE na dostarczonych materiałach. Jeśli czegoś nie ma w źródłach, napisz "Brak danych w dostępnych źródłach" zamiast zmyślać.
""".trimIndent()
    }


    private fun saveLocalReport(
        context: ToolContext,
        prompt: String,
        markdown: String,
        projectName: String = "ogolne"
    ): String {
        // Normalize project name to be a safe folder name (slug)
        val projectSlug = projectName.trim().take(50)
            .replace(Regex("[^a-zA-Z0-9ąćęłńóśźżĄĆĘŁŃÓŚŹŻ _-]"), "")
            .replace(Regex("\\s+"), "_")
            .lowercase(Locale.US)
            .ifBlank { "ogolne" }

        // Use 'reports' folder to group everything
        val projectDir = File(context.appContext.getExternalFilesDir(null), "reports/$projectSlug")
        projectDir.mkdirs()

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val sanitizedTitle = prompt.take(40)
            .replace(Regex("[^a-zA-Z0-9ąćęłńóśźżĄĆĘŁŃÓŚŹŻ _-]"), "")
            .replace(Regex("\\s+"), "_")
            .lowercase(Locale.US)
        val fileName = "report_${timestamp}_$sanitizedTitle.md"

        val file = File(projectDir, fileName)
        file.writeText(markdown)

        Log.i(TAG, "Report saved: ${file.absolutePath} (project: $projectSlug)")
        return file.absolutePath
    }

    private fun generateReportTitle(prompt: String): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val shortPrompt = prompt.take(60)
        return "🔬 Research: $shortPrompt ($timestamp)"
    }

    /**
     * Generate a basic markdown report from raw search results when
     * Gemini synthesis is unavailable (e.g. quota exceeded).
     */
    private fun buildFallbackReport(
        prompt: String,
        searchText: String,
        citations: List<String>
    ): String = buildString {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        appendLine("# 🔬 Raport badawczy")
        appendLine()
        appendLine("**Temat:** $prompt")
        appendLine("**Data:** $timestamp")
        appendLine("**Uwaga:** Raport wygenerowany bez syntezy Gemini (limit API przekroczony).")
        appendLine()
        appendLine("---")
        appendLine()
        appendLine("## 📋 Wyniki badania")
        appendLine()
        appendLine(searchText)
        appendLine()
        if (citations.isNotEmpty()) {
            appendLine("## 📚 Źródła")
            appendLine()
            citations.forEachIndexed { index, url ->
                appendLine("${index + 1}. $url")
            }
        }
    }

    private fun buildResultSummary(result: DeepResearchResult, notionConfigured: Boolean = false): String = buildString {
        appendLine("📋 **Raport badawczy gotowy**")
        appendLine()
        appendLine("📁 Plik lokalny: ${result.localFilePath}")
        if (result.notionPageUrl != null) {
            appendLine("🌐 Notion: ${result.notionPageUrl}")
        } else if (notionConfigured) {
            appendLine("⚠️ Notion: BŁĄD PUBLIKACJI (sprawdź logi) — raport zapisany lokalnie")
        } else {
            appendLine("ℹ️ Notion: nie skonfigurowany — raport zapisany tylko lokalnie")
        }
        
        appendLine()
        appendLine("📊 Źródła:")
        appendLine("  - Web Search: ${result.searchSources.size} cytowań")
        appendLine("  - Google Search: ${result.groundingSources.size} źródeł")
        appendLine()
        val preview = result.reportMarkdown.take(500)
        appendLine("📝 Podgląd raportu:")
        appendLine(preview)
        if (result.reportMarkdown.length > 500) appendLine("...")
    }
}
