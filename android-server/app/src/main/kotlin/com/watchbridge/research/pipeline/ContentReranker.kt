package com.watchbridge.research.pipeline

/**
 * Interface for content rerankers (e.g. Jina Rerank, Cohere).
 * Responsible for sorting documents by relevance to the query.
 */
interface ContentReranker {
    val name: String
    suspend fun rerank(query: String, documents: List<ScrapedDocument>, topN: Int): List<ScrapedDocument>
}
