package com.watchbridge.research

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.request.setBody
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
 * Gemini API client with Google Search grounding enabled.
 * Uses google_search_retrieval tool to ground responses in current web data.
 *
 * API: POST https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent
 */
class GeminiGroundingClient(private val apiKey: String) {

    companion object {
        private const val TAG = "GeminiGrounding"
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private const val DEFAULT_MODEL = "gemini-2.0-flash"
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = HttpClient(OkHttp) {
        install(io.ktor.client.plugins.HttpTimeout) {
            requestTimeoutMillis = 120_000
            connectTimeoutMillis = 60_000
            socketTimeoutMillis = 120_000
        }
        install(ContentNegotiation) { json(json) }
    }

    /**
     * Perform a grounded search using Gemini + Google Search.
     *
     * @param prompt The research query
     * @param model Gemini model to use
     * @return Pair of (response text, list of grounding source URLs)
     */
    suspend fun searchWithGrounding(
        prompt: String,
        model: String = DEFAULT_MODEL
    ): Pair<String, List<String>> {
        Log.d(TAG, "Grounding search: '${prompt.take(80)}...' with model=$model")

        val url = "$BASE_URL/models/$model:generateContent?key=$apiKey"

        val requestBody = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject {
                            put("text", prompt)
                        })
                    })
                })
            })

            // Enable Google Search grounding
            put("tools", buildJsonArray {
                add(buildJsonObject {
                    put("google_search", buildJsonObject {})
                })
            })

            put("generationConfig", buildJsonObject {
                put("temperature", 0.3f)
                put("maxOutputTokens", 8192)
            })
        }

        val httpResponse: HttpResponse = client.post(url) {
            contentType(ContentType.Application.Json)
            setBody(requestBody)
        }

        if (!httpResponse.status.isSuccess()) {
            val errorBody = httpResponse.bodyAsText()
            Log.e(TAG, "Gemini grounding API error: HTTP ${httpResponse.status.value} — $errorBody")
            throw RuntimeException("Gemini grounding error (HTTP ${httpResponse.status.value}): ${errorBody.take(200)}")
        }

        val response: JsonObject = json.parseToJsonElement(httpResponse.bodyAsText()).jsonObject
        return parseResponse(response)
    }

    /**
     * Generate a synthesis report from combined research data.
     * Does NOT use grounding — this is a pure generation call.
     *
     * @param synthesisPrompt Full prompt with all gathered data
     * @param model Gemini model to use
     * @return Generated report markdown
     */
    suspend fun synthesizeReport(
        synthesisPrompt: String,
        model: String = DEFAULT_MODEL
    ): String {
        Log.d(TAG, "Synthesizing report with model=$model")

        val url = "$BASE_URL/models/$model:generateContent?key=$apiKey"

        val requestBody = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject {
                            put("text", synthesisPrompt)
                        })
                    })
                })
            })

            put("generationConfig", buildJsonObject {
                put("temperature", 0.2f)
                put("maxOutputTokens", 8192)
            })
        }

        val httpResponse: HttpResponse = client.post(url) {
            contentType(ContentType.Application.Json)
            setBody(requestBody)
        }

        if (!httpResponse.status.isSuccess()) {
            val errorBody = httpResponse.bodyAsText()
            Log.e(TAG, "Gemini synthesis API error: HTTP ${httpResponse.status.value} — $errorBody")
            throw RuntimeException("Gemini synthesis error (HTTP ${httpResponse.status.value}): ${errorBody.take(200)}")
        }

        val response: JsonObject = json.parseToJsonElement(httpResponse.bodyAsText()).jsonObject

        val candidates = response["candidates"]?.jsonArray
        if (candidates.isNullOrEmpty()) {
            val error = response["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
            Log.e(TAG, "Synthesis error: $error")
            return "Error generating report: ${error ?: "No response"}"
        }

        val parts = candidates[0].jsonObject["content"]?.jsonObject?.get("parts")?.jsonArray
        return parts?.mapNotNull { part ->
            part.jsonObject["text"]?.jsonPrimitive?.content
        }?.joinToString("") ?: "No content in synthesis response"
    }

    private fun parseResponse(response: JsonObject): Pair<String, List<String>> {
        val candidates = response["candidates"]?.jsonArray
        if (candidates.isNullOrEmpty()) {
            val error = response["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
            Log.e(TAG, "Grounding error: $error")
            return Pair("Error: ${error ?: "No response from Gemini"}", emptyList())
        }

        val candidate = candidates[0].jsonObject
        val parts = candidate["content"]?.jsonObject?.get("parts")?.jsonArray
        val text = parts?.mapNotNull { part ->
            part.jsonObject["text"]?.jsonPrimitive?.content
        }?.joinToString("") ?: "No content"

        // Extract grounding metadata sources
        val sources = mutableListOf<String>()
        try {
            val groundingMeta = candidate["groundingMetadata"]?.jsonObject
            groundingMeta?.get("groundingChunks")?.jsonArray?.forEach { chunk ->
                val web = chunk.jsonObject["web"]?.jsonObject
                val uri = web?.get("uri")?.jsonPrimitive?.content
                val title = web?.get("title")?.jsonPrimitive?.content
                if (uri != null) {
                    sources.add(if (title != null) "$title ($uri)" else uri)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse grounding metadata: ${e.message}")
        }

        Log.d(TAG, "Grounding response: ${text.take(200)}... (${sources.size} sources)")
        return Pair(text, sources)
    }
}
