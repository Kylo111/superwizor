package com.watchbridge.research

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Publishes research reports to Notion as rich pages.
 * Converts markdown sections into Notion block API format.
 *
 * Only used when notionApiKey is configured in AppSettings.
 */
class NotionReportPublisher(private val apiKey: String) {

    companion object {
        private const val TAG = "NotionPublisher"
        private const val BASE_URL = "https://api.notion.com/v1"
        private const val NOTION_VERSION = "2022-06-28"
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
     * Publish a markdown report as a Notion page.
     *
     * @param parentPageId The Notion page ID to create the report under
     * @param title Title of the report
     * @param markdownContent The full markdown report content
     * @return URL of the created Notion page, or null on failure
     */
    suspend fun publishReport(
        parentPageId: String,
        title: String,
        markdownContent: String
    ): String? {
        return try {
            Log.d(TAG, "Publishing report: '$title' to parent=$parentPageId")

            // 1. Create page with title
            val pageId = createPage(parentPageId, title) ?: return null

            // 2. Convert markdown to blocks and append
            val blocks = markdownToBlocks(markdownContent)

            // Notion API limits to 100 blocks per request, batch them
            blocks.chunked(100).forEach { batch ->
                appendBlocks(pageId, batch)
            }

            // 3. Get page URL
            val pageUrl = "https://notion.so/${pageId.replace("-", "")}"
            Log.i(TAG, "Report published: $pageUrl")
            pageUrl
        } catch (e: Exception) {
            Log.e(TAG, "Failed to publish to Notion", e)
            null
        }
    }

    private suspend fun createPage(parentPageId: String, title: String): String? {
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
        }

        val response: JsonObject = client.post("$BASE_URL/pages") {
            contentType(ContentType.Application.Json)
            header("Authorization", "Bearer $apiKey")
            header("Notion-Version", NOTION_VERSION)
            setBody(requestBody)
        }.body()

        return response["id"]?.jsonPrimitive?.content
    }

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
     * Supports: headings, paragraphs, bullet lists, numbered lists, tables, dividers.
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

                // Bullet list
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
