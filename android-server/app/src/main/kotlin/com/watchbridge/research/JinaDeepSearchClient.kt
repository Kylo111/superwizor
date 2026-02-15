package com.watchbridge.research

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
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
import java.util.concurrent.TimeUnit

/**
 * Client for Jina DeepSearch API (OpenAI-compatible).
 *
 * Uses non-streaming mode with very long timeouts (25 min).
 * Deep research queries at "high" effort can take 10-15 minutes.
 * This is fine because the call runs in a fire-and-forget coroutine
 * managed by AsyncTaskManager — it never blocks the UI or HTTP server.
 */
class JinaDeepSearchClient(private val apiKey: String) {

    companion object {
        private const val TAG = "JinaDeepSearch"
        private const val BASE_URL = "https://deepsearch.jina.ai/v1"
        private const val MODEL = "jina-deepsearch-v1"
        private const val TIMEOUT_MINUTES = 25L
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    // OkHttp engine-level timeouts (most reliable for very long calls)
    private val client = HttpClient(OkHttp) {
        engine {
            config {
                connectTimeout(60, TimeUnit.SECONDS)
                readTimeout(TIMEOUT_MINUTES, TimeUnit.MINUTES)
                writeTimeout(60, TimeUnit.SECONDS)
                callTimeout(TIMEOUT_MINUTES, TimeUnit.MINUTES)
                // Ping to keep NAT/Firewall open during long idle "thinking" time
                pingInterval(30, TimeUnit.SECONDS)
                retryOnConnectionFailure(true)
            }
        }
        install(io.ktor.client.plugins.HttpTimeout) {
            requestTimeoutMillis = TIMEOUT_MINUTES * 60 * 1000
            connectTimeoutMillis = 60_000
            socketTimeoutMillis = TIMEOUT_MINUTES * 60 * 1000
        }
        install(ContentNegotiation) { json(json) }
    }

    /**
     * Perform a deep research query using Jina DeepSearch.
     * NON-STREAMING — waits for full response.
     * Can take 5-15 minutes at high reasoning effort.
     */
    suspend fun search(prompt: String, reasoningEffort: String = "high"): Pair<String, List<String>> {
        Log.i(TAG, "Starting DeepSearch query: '${prompt.take(60)}...' (effort=$reasoningEffort, timeout=${TIMEOUT_MINUTES}min)")

        val requestBody = buildJsonObject {
            put("model", MODEL)
            put("stream", false) // Non-streaming — simpler and more reliable
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", prompt)
                })
            })
            put("reasoning_effort", reasoningEffort)
        }

        Log.d(TAG, "Sending request to Jina API...")

        val httpResponse = client.post("$BASE_URL/chat/completions") {
            contentType(ContentType.Application.Json)
            header("Authorization", "Bearer $apiKey")
            setBody(requestBody)
        }

        Log.d(TAG, "Jina HTTP response status: ${httpResponse.status}")

        if (!httpResponse.status.isSuccess()) {
            val errorBody = httpResponse.bodyAsText()
            Log.e(TAG, "Jina API error: HTTP ${httpResponse.status.value} — $errorBody")
            throw RuntimeException("Jina DeepSearch error (HTTP ${httpResponse.status.value}): ${errorBody.take(300)}")
        }

        val responseText = httpResponse.bodyAsText()
        Log.d(TAG, "Jina response received, length=${responseText.length}")

        val response: JsonObject = json.parseToJsonElement(responseText).jsonObject
        return parseResponse(response)
    }

    private fun parseResponse(response: JsonObject): Pair<String, List<String>> {
        val text = try {
            val choices = response["choices"]?.jsonArray
            if (choices.isNullOrEmpty()) {
                val error = response["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
                    ?: response.toString().take(300)
                Log.e(TAG, "No choices in response: $error")
                "No response from Jina DeepSearch: $error"
            } else {
                val rawContent = choices[0].jsonObject["message"]?.jsonObject?.get("content")?.jsonPrimitive?.content
                    ?: "Empty content in Jina DeepSearch response"
                stripThinkingTokens(rawContent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse response text: ${e.message}")
            "Error parsing Jina DeepSearch response: ${e.message}"
        }

        val sources = extractSources(text)

        // Jina-specific: visitedURLs array
        try {
            response["visitedURLs"]?.jsonArray?.forEach { url ->
                val urlStr = url.jsonPrimitive.content
                if (urlStr.startsWith("http")) sources.add(urlStr)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse visitedURLs: ${e.message}")
        }

        Log.i(TAG, "DeepSearch complete. Text length: ${text.length}, Sources: ${sources.size}")
        return Pair(text, sources.toList())
    }

    private fun stripThinkingTokens(text: String): String {
        return text.replace(Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL), "").trim()
    }

    private fun extractSources(text: String): MutableSet<String> {
        val sources = mutableSetOf<String>()
        Regex("""\[\^\d+]:\s*(https?://\S+)""").findAll(text).forEach {
            sources.add(it.groupValues[1].trimEnd('.', ',', ')', ']'))
        }
        Regex("""\[([^\]]*?)]\((https?://[^)]+)\)""").findAll(text).forEach {
            sources.add(it.groupValues[2].trimEnd('.', ',', ')', ']'))
        }
        return sources
    }
}
