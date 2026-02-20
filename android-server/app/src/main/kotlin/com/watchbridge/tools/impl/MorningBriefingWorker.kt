package com.watchbridge.tools.impl

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import com.watchbridge.tools.impl.payload.MorningReportPayload

// Orchestrates the Morning Briefing Flow
class MorningBriefingWorker(
    private val rssTool: RssWorkerTool,
    private val calendarTool: CalendarAndToDoTool
) {
    private val json = Json { ignoreUnknownKeys = true }
    
    suspend fun handleWakeUp(payloadJson: String): String {
        println("MorningBriefingWorker: Wake up detected")
        val payload = try {
            json.decodeFromString<MorningReportPayload>(payloadJson)
        } catch (e: Exception) {
            println("Invalid Payload: ${e.message}")
            return "Error parsing payload: ${e.message}"
        }
        
        // 1. Fetch Agenda
        val agenda = calendarTool.fetchEventsAndTasks()
        
        // 2. Fetch News (Simulated User Preferences: BBC, Weather, Local)
        val worldNews = rssTool.getRssFeed("http://bbc.co.uk/rss")
        val weatherNews = rssTool.getRssFeed("weather")
        val localNews = rssTool.getRssFeed("local")
        
        // 3. Build context for LLM
        val context = buildLlmContext(payload, agenda, worldNews, weatherNews, localNews)
        println("LLM Context Prepared (Size: ${context.length} chars)")
        
        // 4. In MVP we return the Prompt Context. 
        // In real execution, this context is sent to LLM -> AudioWorker
        return context
    }
    
    private fun buildLlmContext(
        payload: MorningReportPayload,
        agenda: AgendaSummary,
        worldNews: List<RssItem>,
        weatherNews: List<RssItem>,
        localNews: List<RssItem>
    ): String {
        return """
            Jesteś profesjonalnym, radiowym prezenterem porannym. Twoim zadaniem jest stworzenie na podstawie poniższych suchych danych JEDNEGO ciągłego, płynnego skryptu porannej audycji radiowej na początek dnia.
            
            ZASADY:
            - Zacznij od kulturalnego "Dzień dobry".
            - Objętość to maksymalnie 1000 słów (audycja ma trwać poniżej 8 minut).
            - Wpleć informacje o śnie, wczorajszej kondycji (kroki, tętno), dzisiejszych zadaniach (bez szczegółów wrażliwych), skomentuj pogodę i korki, a na koniec opowiedz 2 najważniejsze newsy ze świata.
            - Zadbaj o płynne przejścia (np. "skoro mowa o podróży, to dzisiejsza pogoda...").
            
            DANE:
            1. SEN (Wczorajsza Noc): Wynik snu to ${payload.sleepData?.score ?: "brak danych"}/100.
            2. ZDROWIE (Wczorajsze Statystyki):
               - Kroki: ${payload.yesterdayStats?.steps ?: "brak"}
               - Tętno spoczynkowe: ${payload.yesterdayStats?.heartRate?.resting ?: "brak"}
               - Średni stres: ${payload.yesterdayStats?.stress?.todaySummary?.average ?: "brak"}
            3. AGENDA (Dziś): Wydarzenia: ${agenda.events.joinToString(", ")}. Zadania: ${agenda.tasks.joinToString(", ")}
            4. POGODA: ${weatherNews.firstOrNull()?.description ?: "Brak danych o pogodzie"}
            5. DROGI: ${localNews.firstOrNull()?.description ?: "Brak danych o utrudnieniach lokalnych"}
            6. ZE ŚWIATA:
               - ${worldNews.getOrNull(0)?.title}: ${worldNews.getOrNull(0)?.description}
               - ${worldNews.getOrNull(1)?.title}: ${worldNews.getOrNull(1)?.description}
        """.trimIndent()
    }
}
