package com.watchbridge.research.pipeline

/**
 * Interface for search providers (e.g. Serper, SearXNG, Perplexity).
 * Responsible for finding relevant URLs and snippets given a query.
 */
interface SearchProvider {
    val name: String
    suspend fun search(query: String, recencyFilter: String? = null): List<SearchResult>
}

data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String,
    val source: String // "serper", "perplexity", etc.
)
