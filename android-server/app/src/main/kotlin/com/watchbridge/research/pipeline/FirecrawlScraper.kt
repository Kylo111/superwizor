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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.TimeUnit

class FirecrawlScraper(private val apiKey: String) : WebScraper {

    override val name = "Firecrawl"

    companion object {
        private const val TAG = "FirecrawlScraper"
        // Using single scrape endpoint (v1) - synchronous
        private const val SCRAPE_URL = "https://api.firecrawl.dev/v1/scrape"
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        install(io.ktor.client.plugins.HttpTimeout) {
            requestTimeoutMillis = 60_000 // 1 minute per scrape
            socketTimeoutMillis = 60_000
        }
    }

    override suspend fun scrape(urls: List<String>): List<ScrapedDocument> {
        if (apiKey.isBlank()) {
            Log.w(TAG, "Firecrawl API key is missing")
            return emptyList()
        }
        if (urls.isEmpty()) return emptyList()

        Log.i(TAG, "Scraping ${urls.size} URLs via Firecrawl (v1/scrape)...")
        println("DEBUG: Scraping ${urls.size} URLs via Firecrawl...")

        // Use kotlinx.coroutines to scrape in parallel
        return coroutineScope {
            val deferreds = urls.map { url ->
                async { scrapeSingleUrl(url) }
            }
            deferreds.awaitAll().filterNotNull()
        }
    }

    private suspend fun scrapeSingleUrl(url: String): ScrapedDocument? {
        val requestBody = buildJsonObject {
            put("url", url)
            put("formats", kotlinx.serialization.json.buildJsonArray {
                add(kotlinx.serialization.json.JsonPrimitive("markdown"))
            })
            put("onlyMainContent", true)
        }

        try {
            val response = client.post(SCRAPE_URL) {
                contentType(ContentType.Application.Json)
                header("Authorization", "Bearer $apiKey")
                setBody(requestBody)
            }

            if (!response.status.isSuccess()) {
                Log.e(TAG, "Firecrawl Error for $url: ${response.status}")
                println("DEBUG: Firecrawl Error for $url: ${response.status}")
                return null
            }

            val rawBody = response.body<String>()
            val body = json.parseToJsonElement(rawBody).jsonObject
            
            val data = body["data"]?.jsonObject ?: return null
            val markdown = data["markdown"]?.jsonPrimitive?.content ?: return null
            val metadata = data["metadata"]?.jsonObject
            val title = metadata?.get("title")?.jsonPrimitive?.content ?: "No Title"

            return ScrapedDocument(
                url = url,
                title = title,
                markdownContent = markdown
            )

        } catch (e: Exception) {
            Log.e(TAG, "Scrape failed for $url: ${e.message}")
            println("DEBUG: Scrape failed for $url: ${e.message}")
            return null
        }
    }
}
