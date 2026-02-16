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
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.double
import java.util.concurrent.TimeUnit

class JinaReranker(private val apiKey: String) : ContentReranker {

    override val name = "Jina Rerank"

    companion object {
        private const val TAG = "JinaReranker"
        private const val RERANK_URL = "https://api.jina.ai/v1/rerank"
        private const val MODEL = "jina-reranker-v2-base-multilingual" 
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        install(io.ktor.client.plugins.HttpTimeout) {
            requestTimeoutMillis = 60_000
        }
    }

    override suspend fun rerank(query: String, documents: List<ScrapedDocument>, topN: Int): List<ScrapedDocument> {
        if (apiKey.isBlank()) {
            Log.w(TAG, "Jina API key is missing for reranker")
            return documents.take(topN) // Fallback: return first N
        }
        if (documents.isEmpty()) return emptyList()

        Log.i(TAG, "Reranking ${documents.size} documents for query: '${query.take(50)}...'")

        // Prepare documents for API: strictly list of strings is safest for Jina
        // But Jina supports structured input too. Let's send list of content strings.
        // To map back, we'll index them.
        
        val docsContent = documents.map { 
            // Truncate overly long docs to avoid token limits (approx 4k chars)
            val content = it.markdownContent.take(8000)
            "${it.title}\n\n$content"
        }

        val requestBody = buildJsonObject {
            put("model", MODEL)
            put("query", query)
            put("documents", kotlinx.serialization.json.buildJsonArray {
                docsContent.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            })
            put("top_n", topN)
        }

        try {
            val response = client.post(RERANK_URL) {
                contentType(ContentType.Application.Json)
                header("Authorization", "Bearer $apiKey")
                setBody(requestBody)
            }

            if (!response.status.isSuccess()) {
                Log.e(TAG, "Jina Rerank API error: ${response.status}")
                return documents.take(topN) // Fallback
            }

            val body = response.body<JsonObject>()
            val results = body["results"]?.jsonArray ?: return documents.take(topN)

            // Map results back to original documents using 'index'
            val reranked = results.mapNotNull { item ->
                val index = item.jsonObject["index"]?.jsonPrimitive?.content?.toIntOrNull()
                val score = item.jsonObject["relevance_score"]?.jsonPrimitive?.double ?: 0.0
                
                if (index != null && index in documents.indices) {
                    documents[index] to score
                } else {
                    null
                }
            }
            .sortedByDescending { it.second } // Sort by score
            .map { it.first }

            Log.i(TAG, "Rerank complete. Top doc score: ${results.firstOrNull()?.jsonObject?.get("relevance_score")}")
            
            return reranked

        } catch (e: Exception) {
            Log.e(TAG, "Reranking failed", e)
            return documents.take(topN)
        }
    }
}
