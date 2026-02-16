package com.watchbridge.research.pipeline

/**
 * Interface for web scrapers (e.g. Firecrawl, Jina).
 * Responsible for extracting full markdown content from URLs.
 */
interface WebScraper {
    val name: String
    suspend fun scrape(urls: List<String>): List<ScrapedDocument>
}

data class ScrapedDocument(
    val url: String,
    val title: String,
    val markdownContent: String,
    val error: String? = null
)
