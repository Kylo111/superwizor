package com.watchbridge.research

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * HTTP client for Perplexity Chat Completions API (OpenAI-compatible).
 *
 * API: POST https://api.perplexity.ai/chat/completions
 * Docs: https://docs.perplexity.ai/api-reference/chat-completions
 */
class PerplexityClient(private val apiKey: String) {

    companion object {
        private const val TAG = "PerplexityClient"
        private const val BASE_URL = "https://api.perplexity.ai"
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = HttpClient(OkHttp) {
        install(io.ktor.client.plugins.HttpTimeout) {
            requestTimeoutMillis = 300_000 // 5 minutes for pro search
            connectTimeoutMillis = 60_000
            socketTimeoutMillis = 300_000
        }
        install(ContentNegotiation) { json(json) }
    }

    /**
     * Perform a deep research query using Perplexity sonar-pro model.
     *
     * @param prompt The research prompt from the Orchestrator
     * @param filters Optional date/recency filters
     * @return Pair of (response text, list of citation URLs)
     */
    /**
     * Perform a deep research query using Perplexity sonar models.
     *
     * @param prompt The research prompt from the Orchestrator
     * @param filters Optional date/recency filters
     * @param reasoningEffort 'high' uses sonar-reasoning-pro, else sonar-pro
     * @return Pair of (response text, list of citation URLs)
     */
    suspend fun search(prompt: String, filters: ResearchFilters?, reasoningEffort: String = "medium"): Pair<String, List<String>> {
        val model = if (reasoningEffort == "high") "sonar-reasoning-pro" else "sonar-pro"
        Log.d(TAG, "Searching Perplexity ($model): '${prompt.take(80)}...' with filters=$filters")

        // Validate filters if present
        filters?.validate()

        val requestBody = buildRequestBody(prompt, filters, model)
        Log.d(TAG, "Request body: $requestBody")

        val httpResponse: HttpResponse = client.post("$BASE_URL/chat/completions") {
            contentType(ContentType.Application.Json)
            header("Authorization", "Bearer $apiKey")
            setBody(requestBody)
        }

        if (!httpResponse.status.isSuccess()) {
            val errorBody = httpResponse.bodyAsText()
            Log.e(TAG, "Perplexity API error: HTTP ${httpResponse.status.value} — $errorBody")
            throw RuntimeException("Perplexity API error (HTTP ${httpResponse.status.value}): $errorBody")
        }

        val responseText = httpResponse.bodyAsText()
        val response: JsonObject = json.parseToJsonElement(responseText).jsonObject
        return parseResponse(response)
    }

    /**
     * Build OpenAI-compatible request body for Perplexity /chat/completions.
     */
    private fun buildRequestBody(prompt: String, filters: ResearchFilters?, model: String): JsonObject =
        buildJsonObject {
            put("model", model)

            // Messages array (OpenAI format)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", "You are an expert researcher. Provide comprehensive, detailed, and well-sourced information. Include specific data, statistics, and facts where available.")
                })
                add(buildJsonObject {
                    put("role", "user")
                    put("content", prompt)
                })
            })

            // Top-level optional parameters
            if (filters != null) {
                // Perplexity only clearly documents search_recency_filter at top level
                // search_recency_filter: "month", "week", "day", "hour"
                filters.searchRecencyFilter?.let { put("search_recency_filter", it) }
                
                // Other Date filters are NOT standard Perplexity API params in chat/completions
                // They might be ignored or need to be part of the prompt.
                // For now, only recency is passed as API param.
            }
            
            // Explicitly request citations? It's default for Sonar.
            // put("return_citations", true) 
        }

    private fun hasAnyFilter(filters: ResearchFilters): Boolean =
        filters.searchRecencyFilter != null ||
        filters.searchAfterDateFilter != null ||
        filters.searchBeforeDateFilter != null ||
        filters.lastUpdatedAfterFilter != null ||
        filters.lastUpdatedBeforeFilter != null

    /**
     * Parse OpenAI-compatible response from Perplexity.
     *
     * Response format:
     * {
     *   "choices": [{ "message": { "content": "..." } }],
     *   "citations": ["url1", "url2", ...]
     * }
     */
    private fun parseResponse(response: JsonObject): Pair<String, List<String>> {
        // Extract text from choices[0].message.content
        val text = try {
            val choices = response["choices"]?.jsonArray
            if (choices.isNullOrEmpty()) {
                val error = response["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
                    ?: response.toString().take(300)
                Log.e(TAG, "No choices in response: $error")
                "No response from Perplexity: $error"
            } else {
                choices[0].jsonObject["message"]?.jsonObject?.get("content")?.jsonPrimitive?.content
                    ?: "Empty content in Perplexity response"
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse response text: ${e.message}")
            "Error parsing Perplexity response: ${e.message}"
        }

        // Extract citations array
        val citations = mutableListOf<String>()
        try {
            response["citations"]?.jsonArray?.forEach { citation ->
                citation.jsonPrimitive.content.let { citations.add(it) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse citations: ${e.message}")
        }

        Log.d(TAG, "Perplexity response: ${text.take(200)}... (${citations.size} citations)")
        return Pair(text, citations)
    }
}
