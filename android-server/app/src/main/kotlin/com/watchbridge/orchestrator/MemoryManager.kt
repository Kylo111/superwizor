package com.watchbridge.orchestrator

import com.watchbridge.data.memory.InteractionHistoryEntity
import com.watchbridge.data.memory.MemoryRepository
import com.watchbridge.data.memory.MetaSummaryEntity
import com.watchbridge.data.memory.ReflectiveMemoryEntity
import com.watchbridge.data.memory.TaskBufferEntity
import com.watchbridge.data.memory.UserCardEntity
import com.watchbridge.llm.ChatMessage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Manages the dual-card memory system:
 * - Structured User Card (JSON key-value)
 * - Reflective Memory (Markdown blob)
 * - Session Buffer (FIFO conversation)
 * - Meta-Summary (rolling summary)
 * - Interaction History (full log)
 */
class MemoryManager(private val repository: MemoryRepository) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    // ──────────────────── Read for context injection ────────────────────

    /**
     * Build User Card as JSON string for System Prompt injection.
     */
    suspend fun getUserCardAsJson(): String {
        val cards = repository.getAllUserCards()
        if (cards.isEmpty()) return "{}"

        val grouped = cards.groupBy { it.category }
        val result = buildString {
            appendLine("{")
            grouped.entries.forEachIndexed { catIdx, (category, entries) ->
                append("  \"$category\": {")
                appendLine()
                entries.forEachIndexed { idx, entry ->
                    val key = entry.key.removePrefix("$category.")
                    append("    \"$key\": ${formatValue(entry.value)}")
                    if (idx < entries.size - 1) append(",")
                    if (entry.confidence == "inferred") append(" // inferred")
                    appendLine()
                }
                append("  }")
                if (catIdx < grouped.size - 1) append(",")
                appendLine()
            }
            append("}")
        }
        return result
    }

    /**
     * Get Reflective Memory Markdown for System Prompt injection.
     */
    suspend fun getReflectiveMemoryAsMd(): String {
        return repository.getReflectiveMemory()?.content ?: ""
    }

    /**
     * Get Meta-Summary text for System Prompt injection.
     */
    suspend fun getMetaSummary(): String {
        return repository.getMetaSummary()?.content ?: ""
    }

    /**
     * Get Session Buffer as ChatMessage list.
     */
    suspend fun getSessionMessages(sessionId: String): List<ChatMessage> {
        return repository.getSessionBuffer(sessionId).map { entry ->
            ChatMessage(
                role = entry.role,
                content = entry.content,
                toolCallId = entry.toolName
            )
        }
    }

    /**
     * Get recent interaction history as ChatMessage list for context injection.
     */
    suspend fun getRecentChatHistory(limit: Int = 10): List<ChatMessage> {
        val history = repository.getRecentInteractions(limit)
        // history is DESC (newest first), reverse to ASC (chronological)
        return history.reversed().flatMap { item ->
            listOf(
                ChatMessage(role = "user", content = item.userMessage),
                ChatMessage(role = "assistant", content = item.assistantResponse)
            )
        }
    }

    // ──────────────────── Write operations ────────────────────

    /**
     * Add a message to the session buffer.
     */
    suspend fun addToSessionBuffer(sessionId: String, role: String, content: String, toolName: String? = null) {
        repository.insertBufferEntry(
            TaskBufferEntity(
                sessionId = sessionId,
                role = role,
                content = content,
                toolName = toolName
            )
        )
        // Trim buffer to keep it manageable
        repository.trimBuffer(keep = 50)
    }

    /**
     * Apply memory updates extracted from LLM response.
     * Expects JSON with optional "structured_facts" and "reflections" arrays.
     */
    suspend fun applyMemoryUpdates(updatesJson: String) {
        try {
            val updates = json.parseToJsonElement(updatesJson).jsonObject

            // Process structured facts
            updates["structured_facts"]?.jsonArray?.forEach { factElement ->
                val fact = factElement.jsonObject
                val op = fact["op"]?.jsonPrimitive?.content ?: "upsert"
                val path = fact["path"]?.jsonPrimitive?.content ?: return@forEach
                val value = fact["value"]?.jsonPrimitive?.content ?: fact["value"]?.toString() ?: return@forEach

                when (op) {
                    "upsert" -> {
                        val category = path.substringBefore(".")
                        repository.upsertUserCard(
                            UserCardEntity(
                                key = path,
                                category = category,
                                value = value,
                                confidence = fact["confidence"]?.jsonPrimitive?.content ?: "inferred"
                            )
                        )
                    }
                    "delete" -> repository.deleteUserCard(path)
                }
            }

            // Process reflections — append to existing Markdown
            val newReflections = updates["reflections"]?.jsonArray?.mapNotNull {
                it.jsonPrimitive.content
            }
            if (!newReflections.isNullOrEmpty()) {
                val existing = repository.getReflectiveMemory()
                val currentContent = existing?.content ?: ""
                val timestamp = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                    .format(java.util.Date())

                val newEntries = newReflections.joinToString("\n") { "- [$timestamp] $it" }
                val updatedContent = if (currentContent.isBlank()) {
                    "## Reflections\n$newEntries"
                } else {
                    "$currentContent\n$newEntries"
                }

                repository.upsertReflectiveMemory(
                    ReflectiveMemoryEntity(
                        content = updatedContent,
                        version = (existing?.version ?: 0) + 1,
                        tokenCountEstimate = updatedContent.length / 4 // rough estimate
                    )
                )
            }
        } catch (e: Exception) {
            // Silently fail on parse errors — don't crash the orchestrator
            android.util.Log.w("MemoryManager", "Failed to apply memory updates: ${e.message}")
        }
    }

    /**
     * Log a completed interaction to history.
     */
    suspend fun logInteraction(
        userMessage: String,
        assistantResponse: String,
        toolsUsed: List<String>,
        sentiment: String,
        success: Boolean,
        sessionId: String
    ) {
        repository.insertInteraction(
            InteractionHistoryEntity(
                userMessage = userMessage,
                assistantResponse = assistantResponse, // No truncation needed for SQLite text
                toolsUsed = toolsUsed.joinToString(",").ifEmpty { null },
                sentiment = sentiment,
                success = success,
                sessionId = sessionId
            )
        )
    }

    /**
     * Update Meta-Summary (called periodically).
     */
    suspend fun updateMetaSummary(summaryText: String) {
        repository.upsertMetaSummary(
            MetaSummaryEntity(
                content = summaryText,
                periodStart = System.currentTimeMillis() - (30L * 24 * 60 * 60 * 1000), // ~30 days ago
                periodEnd = System.currentTimeMillis()
            )
        )
    }

    private fun formatValue(value: String): String {
        return if (value.startsWith("{") || value.startsWith("[") || value.startsWith("\"")) {
            value // Already JSON
        } else {
            "\"$value\""
        }
    }
}
