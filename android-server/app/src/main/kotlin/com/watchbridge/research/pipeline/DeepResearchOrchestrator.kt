package com.watchbridge.research.pipeline

import android.util.Log
import com.watchbridge.research.GeminiGroundingClient
import com.watchbridge.settings.AppSettings
import com.watchbridge.llm.ChatMessage
import com.watchbridge.llm.LlmSettings
import com.watchbridge.llm.OpenRouterProvider

class DeepResearchOrchestrator(
    private val settings: AppSettings
) {
    companion object {
        private const val TAG = "DeepResOrchestrator"
    }

    private val serper = SerperSearchProvider(settings.serperApiKey)
    private val firecrawl = FirecrawlScraper(settings.firecrawlApiKey)
    private val jinaReranker = JinaReranker(settings.jinaApiKey)
    // We will initialize the synthesis client dynamically based on available keys
    private val geminiKey = settings.geminiApiKey
    private val openRouterKey = settings.openRouterApiKey

    data class ResearchResult(
        val report: String,
        val sources: List<String>
    )

    init {
        Log.e(TAG, "DEBUG: Orchestrator initialized. SerperKey=${settings.serperApiKey.take(4)}*** FirecrawlKey=${settings.firecrawlApiKey.take(4)}***")
        println("DEBUG: Orchestrator initialized.")
    }

    suspend fun gatherResearch(
        prompt: String,
        recencyFilter: String? = null,
        statusCallback: suspend (String) -> Unit = {}
    ): List<ScrapedDocument> {
        // 1. Search
        statusCallback("🔍 1/4 (Modular): Wyszukiwanie (Serper)...")
        Log.d(TAG, "Starting Serper search...")
        val searchResults = serper.search(prompt, recencyFilter)
        Log.d(TAG, "Serper returned ${searchResults.size} results")
        if (searchResults.isEmpty()) {
            Log.w(TAG, "Serper returned no results.")
            return emptyList()
        }

        // Deduplicate URLs
        val distinctResults = searchResults.distinctBy { it.url }.take(15)
        val urls = distinctResults.map { it.url }
        Log.d(TAG, "Found ${distinctResults.size} unique URLs to scrape")

        // 2. Scrape
        statusCallback("🕷️ 2/4 (Modular): Pobieranie treści stron (Firecrawl) [${urls.size} stron]...")
        val scrapedDocs = firecrawl.scrape(urls)
        
        if (scrapedDocs.isEmpty()) {
             Log.w(TAG, "Firecrawl scraped 0 documents.")
             return emptyList()
        }
        Log.d(TAG, "Successfully scraped ${scrapedDocs.size} documents")

        // 3. Rerank
        statusCallback("🧠 3/4 (Modular): Analiza i wybór najważniejszych treści (Jina Rerank)...")
        val bestDocs = jinaReranker.rerank(prompt, scrapedDocs, topN = 8)
        Log.d(TAG, "Selected top ${bestDocs.size} documents")
        
        return bestDocs
    }

    suspend fun execute(
        prompt: String,
        recencyFilter: String? = null,
        statusCallback: suspend (String) -> Unit = {}
    ): ResearchResult {
        Log.e(TAG, "DEBUG: Execute started for '$prompt'")
        println("DEBUG: Execute started for '$prompt'")
        
        val bestDocs = gatherResearch(prompt, recencyFilter, statusCallback)

        if (bestDocs.isEmpty()) {
             throw RuntimeException("Brak materiałów źródłowych (Serper/Firecrawl/Jina zawiodły).")
        }

        // 4. Synthesize
        statusCallback("✍️ 4/4: Pisanie raportu (Gemini/OpenRouter)...")
        
        val synthesisPrompt = buildSynthesisPrompt(prompt, bestDocs)
        val report = if (geminiKey.isNotBlank()) {
            statusCallback("✍️ 4/4: Pisanie raportu (Gemini)...")
            GeminiGroundingClient(geminiKey).synthesizeReport(synthesisPrompt)
        } else if (openRouterKey.isNotBlank()) {
            statusCallback("✍️ 4/4: Pisanie raportu (OpenRouter)...")
            val openRouter = com.watchbridge.llm.OpenRouterProvider(openRouterKey)
            
            // Determine model: Prefer Worker Model if Worker Provider is OpenRouter,
            // otherwise check Orchestrator Model, finally fallback to Gemini 2.0 Flash.
            val model = when {
                settings.workerProvider == "openrouter" && settings.workerModel.isNotBlank() -> settings.workerModel
                settings.orchestratorProvider == "openrouter" && settings.orchestratorModel.isNotBlank() -> settings.orchestratorModel
                else -> "google/gemini-2.0-flash-001"
            }
            
            Log.d(TAG, "Synthesizing with OpenRouter model: $model")
            println("DEBUG: Synthesizing with OpenRouter model: $model")
            
            val messages = listOf(
                com.watchbridge.llm.ChatMessage(role = "user", content = synthesisPrompt)
            )
            
            val response = openRouter.chat(
                messages = messages,
                tools = null,
                settings = com.watchbridge.llm.LlmSettings(
                    model = model,
                    temperature = 0.3f,
                    maxOutputTokens = 8192
                )
            )
            response.content ?: "Błąd generowania raportu przez OpenRouter."
        } else {
            throw RuntimeException("Brak klucza API do syntezy raportu (wymagany Gemini lub OpenRouter).")
        }

        return ResearchResult(
            report = report,
            sources = bestDocs.map { it.url }
        )
    }

    private fun buildSynthesisPrompt(prompt: String, docs: List<ScrapedDocument>): String {
        return buildString {
            appendLine("Jesteś ekspertem ds. researchu i analizy danych. Twoim zadaniem jest stworzenie WYCZERPUJĄCEGO raportu na temat:")
            appendLine("### $prompt ###")
            appendLine()
            appendLine("Oto zebrane materiały źródłowe (Tytuł + Treść + URL):")
            appendLine()
            
            docs.forEachIndexed { index, doc ->
                appendLine("--- ŹRÓDŁO ${index + 1} ---")
                appendLine("Tytuł: ${doc.title}")
                appendLine("URL: ${doc.url}")
                appendLine("Treść:")
                // Limit content per doc just in case, though usually Reranker handles relevancy
                appendLine(doc.markdownContent.take(15000)) 
                appendLine("--- KONIEC ŹRÓDŁA ${index + 1} ---")
                appendLine()
            }

            appendLine()
            appendLine("INSTRUKCJE DO RAPORTU:")
            appendLine("1. **Synteza i Konflikty**: Połącz informacje z wielu źródeł. Jeśli źródła są sprzeczne, wyraźnie zaznacz rozbieżność i oceń wiarygodność (np. nowsze źródło ma priorytet).")
            appendLine("2. **Usuwanie duplikatów**: Nie powtarzaj tych samych faktów, połącz je w spójne akapity.")
            appendLine("3. **Struktura**: Użyj nagłówków Markdown (#, ##), list punktowanych i TABEL (tam gdzie to możliwe, np. porównania).")
            appendLine("4. **Źródła**: Każda kluczowa informacja musi mieć przypis w tekście, np. [1], [2].")
            appendLine("5. **Bibliografia**: Na SAMYM KOŃCU raportu dodaj sekcję '## 📚 Bibliografia' z listą URL przyporządkowaną do numerów.")
            appendLine("6. **Język**: Polski. Profesjonalny, zwięzły, ale szczegółowy.")
            appendLine("7. **Wnioski**: Zakończ sekcją 'Podsumowanie i Wnioski'.")
        }
    }
}
