package com.watchbridge.research.pipeline

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.concurrent.TimeUnit

class SerperSearchProvider(private val apiKey: String) : SearchProvider {

    override val name = "Serper (Google)"

    companion object {
        private const val TAG = "SerperSearchProvider"
        private const val BASE_URL = "https://google.serper.dev/search"
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        engine {
            config {
                connectTimeout(30, TimeUnit.SECONDS)
                readTimeout(30, TimeUnit.SECONDS)
            }
        }
    }

    override suspend fun search(query: String, recencyFilter: String?): List<SearchResult> {
        if (apiKey.isBlank()) {
            Log.w(TAG, "Serper API key is missing")
            return emptyList()
        }

        Log.d(TAG, "Searching Serper: '$query' (recency=$recencyFilter)")

        val requestBody = buildJsonObject {
            put("q", query)
            put("num", 20) // Get 20 results
            if (recencyFilter != null) {
                // Serper uses "tbs" param for time: qdr:d (day), qdr:w (week), qdr:m (month), qdr:y (year)
                val tbs = when (recencyFilter) {
                    "day" -> "qdr:d"
                    "week" -> "qdr:w"
                    "month" -> "qdr:m"
                    "year" -> "qdr:y"
                    else -> null
                }
                if (tbs != null) put("tbs", tbs)
            }
        }

        try {
            Log.d(TAG, "Request payload: $requestBody")
            Log.d(TAG, "Using API Key: ${apiKey.take(4)}***")
            
            val response = client.post(BASE_URL) {
                contentType(ContentType.Application.Json)
                header("X-API-KEY", apiKey)
                setBody(requestBody)
            }

            if (!response.status.isSuccess()) {
                Log.e(TAG, "Serper API error: ${response.status}. Body: ${response.body<String>()}")
                println("DEBUG: Serper API error: ${response.status}")
                return emptyList()
            }

            val rawBody = response.body<String>()
            Log.d(TAG, "Raw Serper Response: $rawBody")
            
            val body = json.parseToJsonElement(rawBody).jsonObject
            val organic = body["organic"]?.jsonArray
            
            if (organic == null) {
                Log.w(TAG, "No 'organic' results found in response.")
                println("DEBUG: No 'organic' results found.")
                return emptyList()
            }

            return organic.mapNotNull { it.jsonObject }.map {
                SearchResult(
                    title = it["title"]?.jsonPrimitive?.content ?: "No Title",
                    url = it["link"]?.jsonPrimitive?.content ?: "",
                    snippet = it["snippet"]?.jsonPrimitive?.content ?: "",
                    source = name
                )
            }.filter { it.url.startsWith("http") }

        } catch (e: Exception) {
            Log.e(TAG, "Search failed", e)
            println("DEBUG: Search exception: ${e.message}")
            return emptyList()
        }
    }
}
