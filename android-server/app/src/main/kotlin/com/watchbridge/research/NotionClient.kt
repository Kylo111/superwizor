package com.watchbridge.research

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * General purpose Notion Client for WatchBridge.
 * Supports:
 * - Creating pages and sub-pages (folders)
 * - Listing children of a page
 * - Reading page content (basic text extraction)
 * - Appending blocks (for lists/notes)
 * - Archiving (deleting) pages
 */
class NotionClient(private val apiKey: String) {

    companion object {
        private const val TAG = "NotionClient"
        private const val BASE_URL = "https://api.notion.com/v1"
        private const val NOTION_VERSION = "2022-06-28"
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }
    private val client = HttpClient(OkHttp) {
        install(io.ktor.client.plugins.HttpTimeout) {
            requestTimeoutMillis = 60_000
            connectTimeoutMillis = 30_000
            socketTimeoutMillis = 60_000
        }
        install(ContentNegotiation) { json(json) }
    }

    // ──────────── Data Classes ────────────

    data class NotionPage(
        val id: String,
        val title: String,
        val url: String
    )

    // ──────────── Public API ────────────

    /**
     * List all direct children (pages) of a given parent page.
     * Only returns pages, skips databases for now.
     */
    suspend fun listPages(parentId: String): List<NotionPage> {
        // Notion API uses "search" or "blocks/children".
        // To list sub-pages, listing children of the block is best.
        return try {
            val response: JsonObject = client.get("$BASE_URL/blocks/$parentId/children") {
                header("Authorization", "Bearer $apiKey")
                header("Notion-Version", NOTION_VERSION)
            }.body()

            val results = response["results"]?.jsonArray ?: return emptyList()
            
            results.mapNotNull { block ->
                val obj = block.jsonObject
                val type = obj["type"]?.jsonPrimitive?.content
                if (type == "child_page") {
                    val id = obj["id"]?.jsonPrimitive?.content ?: ""
                    val title = obj["child_page"]?.jsonObject?.get("title")?.jsonPrimitive?.content ?: "Untitled"
                    val url = "https://notion.so/${id.replace("-", "")}"
                    if (id.isNotBlank()) NotionPage(id, title, url) else null
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to list pages for parent $parentId", e)
            emptyList()
        }
    }

    /**
     * Find a direct child page by exact title.
     */
    suspend fun findPage(parentId: String, title: String): NotionPage? {
        // Notion doesn't support filter by title in 'get children'.
        // We must list and filter client-side.
        val pages = listPages(parentId)
        return pages.find { it.title.equals(title, ignoreCase = true) }
    }

    /**
     * Create a new empty page (acting as a "Folder" or "Note") under a parent.
     */
    suspend fun createPage(parentPageId: String, title: String, markdownContent: String = ""): String? {
        return try {
            val requestBody = buildJsonObject {
                put("parent", buildJsonObject {
                    put("page_id", parentPageId)
                })
                put("properties", buildJsonObject {
                    put("title", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", buildJsonObject {
                                put("content", title)
                            })
                        })
                    })
                })
                // If content is provided, add it as children immediately
                if (markdownContent.isNotBlank()) {
                    val blocks = markdownToBlocks(markdownContent)
                    if (blocks.isNotEmpty()) {
                        put("children", buildJsonArray {
                            blocks.take(100).forEach { add(it) } 
                            // Only first 100 blocks during creation
                        })
                    }
                }
            }

            val response: JsonObject = client.post("$BASE_URL/pages") {
                contentType(ContentType.Application.Json)
                header("Authorization", "Bearer $apiKey")
                header("Notion-Version", NOTION_VERSION)
                setBody(requestBody)
            }.body()

            val error = response["object"]?.jsonPrimitive?.content
            if (error == "error") {
                 Log.e(TAG, "Notion Create Error: ${response["message"]}")
                 return null
            }

            val pageId = response["id"]?.jsonPrimitive?.content ?: return null
            
            // If more content exists, append it now
            if (markdownContent.isNotBlank()) {
                val blocks = markdownToBlocks(markdownContent)
                if (blocks.size > 100) {
                     blocks.drop(100).chunked(100).forEach { batch ->
                        appendBlocks(pageId, batch)
                     }
                }
            }
            
            Log.i(TAG, "Created page '$title' ($pageId)")
            pageId
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create page '$title'", e)
            null
        }
    }

    /**
     * Append markdown content to an existing page.
     * Useful for daily logs, shopping lists, etc.
     */
    suspend fun appendToPage(pageId: String, markdownContent: String): Boolean {
        return try {
            val blocks = markdownToBlocks(markdownContent)
            blocks.chunked(100).forEach { batch ->
                appendBlocks(pageId, batch)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to append to page $pageId", e)
            false
        }
    }

    /**
     * Replace all content of a page with new markdown.
     */
    suspend fun updatePageContent(pageId: String, markdownContent: String): Boolean {
        return try {
            // 1. Get current blocks
            val response: JsonObject = client.get("$BASE_URL/blocks/$pageId/children") {
                header("Authorization", "Bearer $apiKey")
                header("Notion-Version", NOTION_VERSION)
            }.body()
            val results = response["results"]?.jsonArray ?: emptyList()

            // 2. Delete all current blocks (Archive them)
            results.forEach { block ->
                val blockId = block.jsonObject["id"]?.jsonPrimitive?.content
                if (blockId != null) {
                    client.delete("$BASE_URL/blocks/$blockId") {
                         header("Authorization", "Bearer $apiKey")
                         header("Notion-Version", NOTION_VERSION)
                    }
                }
            }

            // 3. Append new blocks
            appendToPage(pageId, markdownContent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update page $pageId", e)
            false
        }
    }
    
    /**
     * Archive (soft delete) a page.
     */
    suspend fun archivePage(pageId: String): Boolean {
        return try {
            val requestBody = buildJsonObject {
                put("archived", true)
            }
            client.patch("$BASE_URL/pages/$pageId") {
                contentType(ContentType.Application.Json)
                header("Authorization", "Bearer $apiKey")
                header("Notion-Version", NOTION_VERSION)
                setBody(requestBody)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to archive page $pageId", e)
            false
        }
    }

    /**
     * Read the content of a page (simplified).
     * Only extracts text from paragraphs, headings, and list items.
     */
    suspend fun readPageContent(pageId: String): String {
        return try {
             val response: JsonObject = client.get("$BASE_URL/blocks/$pageId/children") {
                header("Authorization", "Bearer $apiKey")
                header("Notion-Version", NOTION_VERSION)
            }.body()
            
            val results = response["results"]?.jsonArray ?: return ""
            
            buildString {
                results.forEach { block ->
                    val obj = block.jsonObject
                    val type = obj["type"]?.jsonPrimitive?.content
                    val contentObj = obj[type ?: ""]?.jsonObject
                    val richText = contentObj?.get("rich_text")?.jsonArray
                    
                    val text = richText?.joinToString("") { 
                        it.jsonObject["plain_text"]?.jsonPrimitive?.content ?: "" 
                    } ?: ""

                    when (type) {
                        "heading_1" -> appendLine("# $text")
                        "heading_2" -> appendLine("## $text")
                        "heading_3" -> appendLine("### $text")
                        "bulleted_list_item" -> appendLine("- $text")
                        "numbered_list_item" -> appendLine("1. $text")
                        "to_do" -> {
                            val checked = contentObj?.get("checked")?.jsonPrimitive?.boolean == true
                            val mark = if (checked) "[x]" else "[ ]"
                            appendLine("- $mark $text")
                        }
                        "paragraph" -> appendLine(text)
                        "child_page" -> {
                             val title = obj["child_page"]?.jsonObject?.get("title")?.jsonPrimitive?.content
                             appendLine("[Sub-page: $title]")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read page $pageId", e)
             "Error reading page."
        }
    }


    // ──────────── Private Helpers ────────────

    private suspend fun appendBlocks(pageId: String, blocks: List<JsonObject>) {
        val requestBody = buildJsonObject {
            put("children", buildJsonArray {
                blocks.forEach { add(it) }
            })
        }

        client.patch("$BASE_URL/blocks/$pageId/children") {
            contentType(ContentType.Application.Json)
            header("Authorization", "Bearer $apiKey")
            header("Notion-Version", NOTION_VERSION)
            setBody(requestBody)
        }
    }

    /**
     * Convert markdown text into Notion API blocks.
     * Supports: headings, paragraphs, bullet lists, numbered lists, tables, dividers, checkboxes ([ ]).
     */
    internal fun markdownToBlocks(markdown: String): List<JsonObject> {
        val blocks = mutableListOf<JsonObject>()
        val lines = markdown.lines()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            when {
                // Divider
                trimmed.matches(Regex("^-{3,}$|^\\*{3,}$|^_{3,}$")) -> {
                    blocks.add(dividerBlock())
                    i++
                }

                // Heading 3
                trimmed.startsWith("### ") -> {
                    blocks.add(headingBlock(3, trimmed.removePrefix("### ")))
                    i++
                }

                // Heading 2
                trimmed.startsWith("## ") -> {
                    blocks.add(headingBlock(2, trimmed.removePrefix("## ")))
                    i++
                }

                // Heading 1
                trimmed.startsWith("# ") -> {
                    blocks.add(headingBlock(1, trimmed.removePrefix("# ")))
                    i++
                }
                
                // Checkbox / Todo: - [ ] or - [x]
                trimmed.startsWith("- [ ] ") || trimmed.startsWith("- [x] ") -> {
                    val checked = trimmed.startsWith("- [x] ")
                    val text = trimmed.substring(6)
                    blocks.add(todoBlock(text, checked))
                    i++
                }

                // Table (starts with |)
                trimmed.startsWith("|") -> {
                    val tableLines = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith("|")) {
                        val tLine = lines[i].trim()
                        // Skip separator lines (|---|---|)
                        if (!tLine.matches(Regex("^\\|[-:| ]+\\|$"))) {
                            tableLines.add(tLine)
                        }
                        i++
                    }
                    if (tableLines.isNotEmpty()) {
                        blocks.addAll(tableToBlocks(tableLines))
                    }
                }

                // Bullet list (non-checkbox)
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    blocks.add(bulletListBlock(trimmed.removePrefix("- ").removePrefix("* ")))
                    i++
                }

                // Numbered list
                trimmed.matches(Regex("^\\d+\\.\\s.*")) -> {
                    val text = trimmed.replaceFirst(Regex("^\\d+\\.\\s"), "")
                    blocks.add(numberedListBlock(text))
                    i++
                }

                // Empty line — skip
                trimmed.isEmpty() -> {
                    i++
                }

                // Paragraph (default)
                else -> {
                    // Collect contiguous non-empty, non-special lines
                    val paraLines = mutableListOf<String>()
                    while (i < lines.size) {
                        val cur = lines[i].trim()
                        if (cur.isEmpty() || cur.startsWith("#") || cur.startsWith("|") ||
                            cur.startsWith("- ") || cur.startsWith("* ") ||
                            cur.matches(Regex("^\\d+\\.\\s.*")) ||
                            cur.matches(Regex("^-{3,}$|^\\*{3,}$|^_{3,}$"))) break
                        paraLines.add(cur)
                        i++
                    }
                    if (paraLines.isNotEmpty()) {
                        blocks.add(paragraphBlock(paraLines.joinToString(" ")))
                    }
                }
            }
        }

        return blocks
    }

    // ── Block builders ──

    private fun headingBlock(level: Int, text: String): JsonObject = buildJsonObject {
        val type = "heading_$level"
        put("type", type)
        put(type, buildJsonObject {
            put("rich_text", richTextArray(text))
        })
    }

    private fun paragraphBlock(text: String): JsonObject = buildJsonObject {
        put("type", "paragraph")
        put("paragraph", buildJsonObject {
            put("rich_text", richTextArray(text))
        })
    }

    private fun bulletListBlock(text: String): JsonObject = buildJsonObject {
        put("type", "bulleted_list_item")
        put("bulleted_list_item", buildJsonObject {
            put("rich_text", richTextArray(text))
        })
    }

    private fun numberedListBlock(text: String): JsonObject = buildJsonObject {
        put("type", "numbered_list_item")
        put("numbered_list_item", buildJsonObject {
            put("rich_text", richTextArray(text))
        })
    }
    
    private fun todoBlock(text: String, checked: Boolean): JsonObject = buildJsonObject {
        put("type", "to_do")
        put("to_do", buildJsonObject {
            put("rich_text", richTextArray(text))
            put("checked", checked)
        })
    }

    private fun dividerBlock(): JsonObject = buildJsonObject {
        put("type", "divider")
        put("divider", buildJsonObject {})
    }

    private fun tableToBlocks(lines: List<String>): List<JsonObject> {
        // Parse cells from each row
        val rows = lines.map { line ->
            line.trim().removePrefix("|").removeSuffix("|")
                .split("|").map { it.trim() }
        }

        if (rows.isEmpty()) return emptyList()

        val colCount = rows.maxOf { it.size }

        val tableBlock = buildJsonObject {
            put("type", "table")
            put("table", buildJsonObject {
                put("table_width", colCount)
                put("has_column_header", true)
                put("has_row_header", false)
                put("children", buildJsonArray {
                    rows.forEach { cells ->
                        add(buildJsonObject {
                            put("type", "table_row")
                            put("table_row", buildJsonObject {
                                put("cells", buildJsonArray {
                                    for (j in 0 until colCount) {
                                        add(richTextArray(cells.getOrElse(j) { "" }))
                                    }
                                })
                            })
                        })
                    }
                })
            })
        }

        return listOf(tableBlock)
    }

    private fun richTextArray(text: String) = buildJsonArray {
        // Handle bold (**text**), italic (*text*), and code (`text`)
        val segments = parseRichText(text)
        segments.forEach { segment ->
            add(buildJsonObject {
                put("type", "text")
                put("text", buildJsonObject {
                    put("content", segment.content)
                })
                if (segment.bold || segment.italic || segment.code) {
                    put("annotations", buildJsonObject {
                        if (segment.bold) put("bold", true)
                        if (segment.italic) put("italic", true)
                        if (segment.code) put("code", true)
                    })
                }
            })
        }
    }

    private data class RichTextSegment(
        val content: String,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val code: Boolean = false
    )

    private fun parseRichText(text: String): List<RichTextSegment> {
        // Simple parser for **bold**, *italic*, `code`
        val segments = mutableListOf<RichTextSegment>()
        val pattern = Regex("(\\*\\*(.+?)\\*\\*)|(\\*(.+?)\\*)|(`(.+?)`)")
        var lastEnd = 0

        pattern.findAll(text).forEach { match ->
            // Add plain text before this match
            if (match.range.first > lastEnd) {
                segments.add(RichTextSegment(text.substring(lastEnd, match.range.first)))
            }

            when {
                match.groups[2] != null -> // **bold**
                    segments.add(RichTextSegment(match.groups[2]!!.value, bold = true))
                match.groups[4] != null -> // *italic*
                    segments.add(RichTextSegment(match.groups[4]!!.value, italic = true))
                match.groups[6] != null -> // `code`
                    segments.add(RichTextSegment(match.groups[6]!!.value, code = true))
            }

            lastEnd = match.range.last + 1
        }

        // Add remaining plain text
        if (lastEnd < text.length) {
            segments.add(RichTextSegment(text.substring(lastEnd)))
        }

        // If no formatting found, return the whole text
        if (segments.isEmpty()) {
            segments.add(RichTextSegment(text))
        }

        return segments
    }
}
