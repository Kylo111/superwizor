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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

    override val description = """Przeprowadza głębokie badanie internetowe na zadany temat. Wykorzystuje wiele źródeł (Perplexity/Jina + Google Search) do zebrania informacji, a następnie generuje szczegółowy raport w formacie Markdown z tabelami, wnioskami i źródłami. Raport jest zapisywany jako plik .md w katalogu projektu.

WAŻNE: To narzędzie działa ASYNCHRONICZNIE — zleca badanie w tle i natychmiast zwraca ID zadania. Badanie trwa kilka-kilkanaście minut. Status można sprawdzić narzędziem list_worker_queue.

WAŻNE — dobierz reasoning_effort do tematu:
- "low" → lifestyle, ciekawostki, porównania produktów, przepisy, rozrywka
- "high" → prawo, medycyna, finanse, nauka, bezpieczeństwo, decyzje życiowe

PROJEKT: Sprawdź w UserCard klucz "projects.aktualny" i "projects.lista". Jeśli research pasuje do aktualnego projektu — podaj go jako project_name. Jeśli nie pasuje — utwórz nowy projekt (krótka nazwa 2-3 słowa) i zaktualizuj UserCard."""

    override val parametersSchema = """{
        "type": "object",
        "properties": {
            "research_prompt": {
                "type": "string",
                "description": "Szczegółowy opis celu badania — co dokładnie zbadać"
            },
            "project_name": {
                "type": "string",
                "description": "Nazwa projektu badawczego (2-3 słowa). Raport zostanie zapisany w katalogu tego projektu. Domyślnie 'ogolne'."
            },
            "search_recency_filter": {
                "type": "string",
                "description": "Filtr aktualności: 'day', 'week', 'month' lub 'year'. NIE łączyć z filtrami dat.",
                "enum": ["day", "week", "month", "year"]
            },
            "search_after_date_filter": {
                "type": "string",
                "description": "Pokaż treści opublikowane po tej dacie. Format: MM/DD/YYYY (np. 3/1/2025)"
            },
            "search_before_date_filter": {
                "type": "string",
                "description": "Pokaż treści opublikowane przed tą datą. Format: MM/DD/YYYY (np. 12/31/2025)"
            },
            "last_updated_after_filter": {
                "type": "string",
                "description": "Pokaż treści zaktualizowane po tej dacie. Format: MM/DD/YYYY"
            },
            "last_updated_before_filter": {
                "type": "string",
                "description": "Pokaż treści zaktualizowane przed tą datą. Format: MM/DD/YYYY"
            },
            "reasoning_effort": {
                "type": "string",
                "description": "Głębokość badania: 'low' dla lifestyle/rozrywki, 'high' dla prawa/medycyny/nauki. Domyślnie 'high'.",
                "enum": ["low", "medium", "high"]
            }
        },
        "required": ["research_prompt"]
    }"""

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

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

            // Parse filters (validated up-front, before async dispatch)
            val filters = ResearchFilters(
                searchRecencyFilter = args["search_recency_filter"]?.jsonPrimitive?.content,
                searchAfterDateFilter = args["search_after_date_filter"]?.jsonPrimitive?.content,
                searchBeforeDateFilter = args["search_before_date_filter"]?.jsonPrimitive?.content,
                lastUpdatedAfterFilter = args["last_updated_after_filter"]?.jsonPrimitive?.content,
                lastUpdatedBeforeFilter = args["last_updated_before_filter"]?.jsonPrimitive?.content
            )

            // ── Validate required API keys up-front ──
            when (deepResearchProvider) {
                "jina" -> {
                    if (settings.jinaApiKey.isBlank()) {
                        return ToolResult.failure("Brak klucza Jina API. Skonfiguruj w Ustawieniach.")
                    }
                }
                else -> {
                    if (settings.perplexityApiKey.isBlank()) {
                        return ToolResult.failure("Brak klucza Perplexity API. Skonfiguruj w Ustawieniach.")
                    }
                }
            }
            if (settings.geminiApiKey.isBlank()) {
                return ToolResult.failure("Brak klucza Gemini API. Wymagany do grounding i syntezy raportu.")
            }

            Log.i(TAG, "Submitting deep research (fire-and-forget): '${researchPrompt.take(80)}...' provider=$deepResearchProvider project=$projectName")

            // ── Submit to AsyncTaskManager — returns immediately ──
            // ── Submit to AsyncTaskManager — returns immediately ──
            val taskId = asyncTaskManager.submitTask(
                context = context.appContext,
                workerName = "deep_research",
                description = researchPrompt.take(100)
            ) {
                // This block runs in background coroutine
                try {
                    executeResearch(
                        context = context,
                        researchPrompt = researchPrompt,
                        deepResearchProvider = deepResearchProvider,
                        reasoningEffort = reasoningEffort,
                        projectName = projectName,
                        filters = filters
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Deep research FAILED", e)
                    sendNotification(
                        context.appContext,
                        "Błąd raportu: $projectName",
                        "Nie udało się wygenerować raportu: ${e.message?.take(100)}",
                        null
                    )
                    throw e
                }
            }

            ToolResult.success(
                "✅ Badanie zlecone w tle (ID: $taskId).\n" +
                "📋 Temat: ${researchPrompt.take(80)}\n" +
                "📁 Projekt: $projectName\n" +
                "⏱️ Badanie trwa w tle — może potrwać kilka minut.\n" +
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

    // ──────────── Background execution (runs in AsyncTaskManager coroutine) ────────────

    private suspend fun executeResearch(
        context: ToolContext,
        researchPrompt: String,
        deepResearchProvider: String,
        reasoningEffort: String,
        projectName: String,
        filters: ResearchFilters
    ): String {
        val settings = context.settings
        val geminiClient = GeminiGroundingClient(settings.geminiApiKey)

        // ── Phase 1: Web Search ──
        Log.d(TAG, "Phase 1: Web search via $deepResearchProvider")
        val (searchText, searchCitations) = when (deepResearchProvider) {
            "jina" -> {
                val jinaClient = JinaDeepSearchClient(settings.jinaApiKey)
                jinaClient.search(researchPrompt, reasoningEffort)
            }
            else -> {
                val perplexityClient = PerplexityClient(settings.perplexityApiKey)
                perplexityClient.search(researchPrompt, filters)
            }
        }

        // ── Phase 2: Gemini Grounding (optional — may fail with 429 quota) ──
        var groundingText = ""
        var groundingSources = emptyList<String>()
        try {
            Log.d(TAG, "Phase 2: Gemini grounding search")
            val (gt, gs) = geminiClient.searchWithGrounding(researchPrompt)
            groundingText = gt
            groundingSources = gs
            Log.d(TAG, "Phase 2 complete: ${gt.length} chars, ${gs.size} sources")
        } catch (e: Exception) {
            Log.w(TAG, "Phase 2 SKIPPED — Gemini grounding failed: ${e.message}")
            // Continue without grounding — Jina results alone are sufficient
        }

        // ── Phase 3: Synthesis (also optional — falls back to raw search text) ──
        val reportMarkdown = try {
            Log.d(TAG, "Phase 3: Report synthesis via Gemini")
            val synthesisPrompt = buildSynthesisPrompt(
                researchPrompt, searchText, searchCitations,
                groundingText, groundingSources
            )
            val report = geminiClient.synthesizeReport(synthesisPrompt)
            Log.d(TAG, "Phase 3 complete: report ${report.length} chars")
            report
        } catch (e: Exception) {
            Log.w(TAG, "Phase 3 SKIPPED — Gemini synthesis failed: ${e.message}")
            val fallback = buildFallbackReport(researchPrompt, searchText, searchCitations)
            Log.d(TAG, "Phase 3 fallback: report ${fallback.length} chars")
            fallback
        }

        // ── Phase 4: Save locally ──
        Log.d(TAG, "Phase 4: Saving local report")
        val localPath = saveLocalReport(context, researchPrompt, reportMarkdown, projectName)

        // ── Phase 5: Publish to Notion (conditional) ──
        var notionUrl: String? = null
        var notionConfigured = false
        if (settings.notionApiKey.isNotBlank() && settings.notionParentPageId.isNotBlank()) {
            notionConfigured = true
            Log.d(TAG, "Phase 5: Publishing to Notion")
            try {
                val client = com.watchbridge.research.NotionClient(settings.notionApiKey)
                
                // 1. Find or create project folder
                val rootId = settings.notionParentPageId
                val projectFolder = client.findPage(rootId, projectName)
                
                val targetParentId = if (projectFolder != null) {
                    Log.d(TAG, "Found existing project folder: '${projectFolder.title}' (${projectFolder.id})")
                    projectFolder.id
                } else {
                    Log.d(TAG, "Creating new project folder: '$projectName'")
                    val newId = client.createPage(rootId, projectName, "") 
                    newId ?: rootId // Fallback to root if creation fails
                }

                // 2. Publish report
                val title = generateReportTitle(researchPrompt)
                val reportId = client.createPage(targetParentId, title, reportMarkdown)
                
                if (reportId != null) {
                     notionUrl = "https://notion.so/${reportId.replace("-", "")}"
                }
            } catch (e: Exception) {
                Log.e(TAG, "Notion publishing failed", e)
            }
        } else {
            Log.d(TAG, "Phase 5: Skipping Notion (not configured)")
        }

        // ── Build result ──
        val result = DeepResearchResult(
            reportMarkdown = reportMarkdown,
            localFilePath = localPath,
            notionPageUrl = notionUrl,
            searchSources = searchCitations,
            groundingSources = groundingSources
        )

        val summary = buildResultSummary(result, notionConfigured)
        Log.i(TAG, "Deep research complete: $summary")
        
        // Notify user
        sendNotification(
            context.appContext,
            "Raport gotowy: $projectName",
            "Badanie zakończone. Kliknij, aby zobaczyć raport.",
            localPath
        )

        return summary
    }

    private fun sendNotification(context: android.content.Context, title: String, message: String, filePath: String?) {
        val notificationManager = context.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val channelId = "watch_bridge_channel_v2" // Must match WatchBridgeService.CHANNEL_ID

        val intent = if (filePath != null) {
            // Open ReportsActivity with specific project/file if possible, or just ReportsActivity
            // For now, let's just open ReportsActivity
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
            .setSmallIcon(android.R.drawable.ic_dialog_info) // Replace with app icon if available
            .setContentTitle(title)
            .setContentText(message)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .build()

        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }


    // ──────────── Helpers (unchanged) ────────────

    private fun buildSynthesisPrompt(
        originalPrompt: String,
        searchText: String,
        searchCitations: List<String>,
        groundingText: String,
        groundingSources: List<String>
    ): String = """
Jesteś ekspertem tworzącym szczegółowe raporty badawcze. Na podstawie poniższych danych z dwóch źródeł, przygotuj profesjonalny raport w formacie Markdown.

## Cel badania:
$originalPrompt

## Dane ze źródła 1 (Web Search):
$searchText

### Cytowania ze źródła 1:
${searchCitations.joinToString("\n") { "- $it" }}

## Dane ze źródła 2 (Google Search Grounding):
$groundingText

### Źródła ze źródła 2:
${groundingSources.joinToString("\n") { "- $it" }}

## Instrukcje formatowania raportu:
1. Użyj nagłówków Markdown (# ## ###) do organizacji treści
2. Użyj tabel Markdown (| nagłówek | nagłówek |) dla danych porównawczych i statystyk
3. Użyj list punktowanch (-) i numerowanych (1.) dla kluczowych punktów
4. Dodaj sekcję "Podsumowanie" na końcu z głównymi wnioskami
5. Na samym końcu raportu OBOWIĄZKOWO dodaj sekcję "## 📚 Źródła" z numerowaną listą WSZYSTKICH cytowanych linków w formacie: `1. [Tytuł/Opis](URL)`
6. Bądź szczegółowy — raport powinien mieć minimum 500 słów
7. Używaj emoji dla lepszej czytelności (np. 📊 dla danych, 🔍 dla wniosków)
8. Jeśli dane się uzupełniają — połącz je. Jeśli się różnią — zaznacz to.
9. Pisz po polsku.
10. W treści raportu używaj odnośników do źródeł np. [1], [2] itd. powiązanych z listą na końcu.
""".trimIndent()

    private fun saveLocalReport(
        context: ToolContext,
        prompt: String,
        markdown: String,
        projectName: String = "ogolne"
    ): String {
        val projectSlug = projectName.take(40)
            .replace(Regex("[^a-zA-ZąćęłńóśźżĄĆĘŁŃÓŚŹŻ0-9 ]"), "")
            .replace(" ", "_")
            .lowercase(Locale.US)
            .ifBlank { "ogolne" }

        val projectDir = File(context.appContext.filesDir, "reports/$projectSlug")
        projectDir.mkdirs()

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val sanitizedTitle = prompt.take(40)
            .replace(Regex("[^a-zA-ZąćęłńóśźżĄĆĘŁŃÓŚŹŻ0-9 ]"), "")
            .replace(" ", "_")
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
