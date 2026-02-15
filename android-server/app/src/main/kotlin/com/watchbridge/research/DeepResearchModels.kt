package com.watchbridge.research

import kotlinx.serialization.Serializable

/**
 * Filters for Perplexity web_search tool.
 * Supports date-based and recency-based filtering.
 *
 * Rules:
 * - search_recency_filter CANNOT be combined with specific date filters
 * - Date filters must be "%m/%d/%Y" format (e.g. "3/1/2025")
 * - Recency filter: "day", "week", "month", "year"
 */
@Serializable
data class ResearchFilters(
    val searchRecencyFilter: String? = null,
    val searchAfterDateFilter: String? = null,
    val searchBeforeDateFilter: String? = null,
    val lastUpdatedAfterFilter: String? = null,
    val lastUpdatedBeforeFilter: String? = null
) {
    /**
     * Validate filter combinations.
     * @throws IllegalArgumentException if recency filter is combined with date filters
     */
    fun validate() {
        if (searchRecencyFilter != null) {
            require(searchRecencyFilter in listOf("day", "week", "month", "year")) {
                "searchRecencyFilter must be one of: day, week, month, year"
            }
            require(searchAfterDateFilter == null && searchBeforeDateFilter == null) {
                "search_recency_filter cannot be combined with date filters"
            }
        }
    }
}

/**
 * Result from the deep research process.
 */
@Serializable
data class DeepResearchResult(
    val reportMarkdown: String,
    val localFilePath: String,
    val notionPageUrl: String? = null,
    val searchSources: List<String> = emptyList(),
    val groundingSources: List<String> = emptyList()
)
