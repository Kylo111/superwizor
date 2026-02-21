package com.watchbridge.orchestrator

import android.content.Context
import android.util.Log
import com.watchbridge.llm.ChatMessage
import com.watchbridge.llm.LlmProvider
import com.watchbridge.llm.LlmProviderFactory
import com.watchbridge.llm.LlmResponse
import com.watchbridge.llm.LlmSettings
import com.watchbridge.llm.ToolCallMessage
import com.watchbridge.settings.AppSettings
import com.watchbridge.settings.SettingsManager
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolRegistry
import com.watchbridge.tools.ToolResult
import com.watchbridge.workers.AsyncTaskManager
import com.watchbridge.workers.SchedulerManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

/**
 * Central Orchestrator — "The Brain".
 *
 * Flow:
 * 1. Receives user command
 * 2. Builds system prompt (with memory, tools, rules, active task status)
 * 3. Calls LLM
 * 4. If LLM returns tool calls → executes them, feeds results back → repeat (up to MAX_ROUNDS)
 * 5. Extracts memory updates from final response
 * 6. Logs interaction to history
 * 7. Returns final answer
 *
 * Long-running tools (e.g. deep_research) are fire-and-forget:
 * they return immediately with a task-ID and run in background via AsyncTaskManager.
 */
class OrchestratorEngine(
    private val appContext: Context,
    private val settingsManager: SettingsManager,
    private val memoryManager: MemoryManager,
    private val toolRegistry: ToolRegistry,
    private val asyncTaskManager: AsyncTaskManager,
    private val schedulerManager: SchedulerManager
) {
    companion object {
        private const val TAG = "Orchestrator"
        private const val MAX_TOOL_ROUNDS = 5
        private const val MEMORY_UPDATE_START = "<MEMORY_UPDATE>"
        private const val MEMORY_UPDATE_END = "</MEMORY_UPDATE>"
    }

    private val systemPromptBuilder = SystemPromptBuilder()

    /**
     * Process a user command and return the final response.
     */
    suspend fun processCommand(
        userMessage: String,
        sessionId: String = UUID.randomUUID().toString()
    ): OrchestratorResult {
        Log.d(TAG, "Processing command: '$userMessage' (Session: $sessionId)")

        return try {
            val settings = settingsManager.getSettings()
            
            // Check keys first
            val apiKey = when (settings.orchestratorProvider) {
                "gemini" -> settings.geminiApiKey
                "openrouter" -> settings.openRouterApiKey
                else -> ""
            }
            if (apiKey.isBlank()) {
                Log.e(TAG, "Missing API Key for provider: ${settings.orchestratorProvider}")
                return OrchestratorResult(
                    response = "Błąd: Brak klucza API dla ${settings.orchestratorProvider}. Skonfiguruj w Ustawieniach.",
                    toolsUsed = emptyList(),
                    sessionId = sessionId,
                    success = false,
                    error = "Missing API Key"
                )
            }

            val provider = LlmProviderFactory.create(settings.orchestratorProvider, apiKey)
            val llmSettings = createLlmSettings(settings)

            // 1. Build system prompt (now includes active tasks & schedules)
            val systemPrompt = buildSystemPrompt()
            Log.v(TAG, "System Prompt built (length: ${systemPrompt.length})")

            // 2. Initialize message history
            val messages = mutableListOf(
                ChatMessage(role = "system", content = systemPrompt)
            )

            // Inject recent history (last 10 interactions) so LLM has context
            val history = memoryManager.getRecentChatHistory(10)
            messages.addAll(history)

            // Add current user message
            messages.add(ChatMessage(role = "user", content = userMessage))

            // Save user message to buffer
            memoryManager.addToSessionBuffer(sessionId, "user", userMessage)

            // 3. Tool-calling loop
            val toolsUsed = mutableListOf<String>()
            var finalResponse: LlmResponse? = null

            for (round in 1..MAX_TOOL_ROUNDS) {
                Log.d(TAG, "LLM call round $round / $MAX_TOOL_ROUNDS")

                val toolDefs = toolRegistry.getToolDefinitions()
                val response = provider.chat(messages, toolDefs, llmSettings)
                finalResponse = response
                
                Log.d(TAG, "LLM Response: content='${response.content?.take(50)}...', toolCalls=${response.toolCalls?.size ?: 0}")

                // If no tool calls → we're done
                if (response.toolCalls.isNullOrEmpty()) {
                    Log.d(TAG, "No tool calls — final response received")
                    break
                }

                // Execute each tool call
                val toolCallMessages = response.toolCalls.map { tc ->
                    ToolCallMessage(id = tc.id, name = tc.name, arguments = tc.arguments)
                }

                // Add assistant message with tool calls
                messages.add(ChatMessage(
                    role = "assistant",
                    content = response.content,
                    toolCalls = toolCallMessages
                ))

                for (toolCall in response.toolCalls) {
                    Log.i(TAG, "Executing tool: ${toolCall.name} args=${toolCall.arguments}")
                    toolsUsed.add(toolCall.name)

                    val tool = toolRegistry.getTool(toolCall.name)
                    val result = if (tool != null) {
                        try {
                            val toolContext = ToolContext(appContext, settings)
                            tool.execute(toolCall.arguments, toolContext)
                        } catch (e: Exception) {
                            ToolResult.failure("Tool execution exception: ${e.message}")
                        }
                    } else {
                        ToolResult.failure("Unknown tool: ${toolCall.name}")
                    }
                    
                    Log.d(TAG, "Tool output: success=${result.success}, output='${result.output.take(100)}...'")

                    // Add tool result to messages
                    val toolOutput = if (result.success) {
                        result.output
                    } else {
                        "ERROR: ${result.error}"
                    }

                    messages.add(ChatMessage(
                        role = "tool",
                        content = toolOutput,
                        toolCallId = toolCall.id
                    ))

                    memoryManager.addToSessionBuffer(
                        sessionId, "tool_result", toolOutput, toolCall.name
                    )
                }
            }

            // 4. Extract final text and memory updates
            val rawText = finalResponse?.content ?: "Brak odpowiedzi od modelu."
            val (cleanText, memoryUpdateJson) = extractMemoryUpdates(rawText)

            // 5. Apply memory updates (if any)
            if (memoryUpdateJson != null) {
                Log.d(TAG, "Applying memory update: $memoryUpdateJson")
                memoryManager.applyMemoryUpdates(memoryUpdateJson)
            } else {
                Log.d(TAG, "No memory update found in response")
            }

            // 6. Extract sentiment (simple heuristic from memory update or "neutral")
            val sentiment = extractSentiment(memoryUpdateJson)

            // 7. Log interaction
            memoryManager.logInteraction(
                userMessage = userMessage,
                assistantResponse = cleanText,
                toolsUsed = toolsUsed,
                sentiment = sentiment,
                success = true,
                sessionId = sessionId
            )

            // Save assistant response to buffer
            memoryManager.addToSessionBuffer(sessionId, "assistant", cleanText)

            Log.i(TAG, "Command processed successfully. Tools used: ${toolsUsed.joinToString()}")

            OrchestratorResult(
                response = cleanText,
                toolsUsed = toolsUsed,
                tokenUsage = finalResponse?.usage,
                sessionId = sessionId,
                success = true
            )

        } catch (e: Exception) {
            Log.e(TAG, "Orchestrator error during execution", e)
            OrchestratorResult(
                response = "Przepraszam, wystąpił błąd: ${e.message}",
                toolsUsed = emptyList(),
                sessionId = sessionId,
                success = false,
                error = e.message
            )
        }
    }

    private fun createLlmSettings(settings: AppSettings): LlmSettings {
        return LlmSettings(
            temperature = settings.orchTemperature,
            maxOutputTokens = settings.orchMaxOutputTokens,
            topP = settings.orchTopP,
            topK = settings.orchTopK,
            model = settings.orchestratorModel,
            reasoningEffort = settings.orchReasoningEffort.takeIf { it != "none" },
            thinkingBudget = settings.orchThinkingBudget.takeIf { it != -1 }
        )
    }

    private suspend fun buildSystemPrompt(): String {

        val userCard = memoryManager.getUserCardAsJson()
        val reflective = memoryManager.getReflectiveMemoryAsMd()
        val metaSummary = memoryManager.getMetaSummary()
        val activeTasksSummary = asyncTaskManager.buildActiveTasksSummary()
        val schedulesSummary = schedulerManager.buildSchedulesSummary()

        return systemPromptBuilder.build(
            userCardJson = userCard,
            reflectiveMemory = reflective,
            metaSummary = metaSummary,
            activeTasksSummary = activeTasksSummary,
            schedulesSummary = schedulesSummary
        )
    }

    /**
     * Extract MEMORY_UPDATE JSON from response text and return (cleanText, memoryJson).
     */
    private fun extractMemoryUpdates(text: String): Pair<String, String?> {
        val startIdx = text.indexOf(MEMORY_UPDATE_START)
        val endIdx = text.indexOf(MEMORY_UPDATE_END)

        if (startIdx < 0 || endIdx < 0 || endIdx <= startIdx) {
            return Pair(text, null)
        }

        val memoryJson = text.substring(startIdx + MEMORY_UPDATE_START.length, endIdx).trim()
        val cleanText = (text.substring(0, startIdx) + text.substring(endIdx + MEMORY_UPDATE_END.length)).trim()

        return Pair(cleanText, memoryJson)
    }

    private fun extractSentiment(memoryJson: String?): String {
        if (memoryJson == null) return "neutral"
        return try {
            val json = Json { ignoreUnknownKeys = true }
            val obj = json.parseToJsonElement(memoryJson).jsonObject
            val sentiment = obj["sentiment"]?.jsonPrimitive?.content ?: "neutral"
            sentiment
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse sentiment from JSON", e)
            "neutral"
        }
    }
}

/**
 * Result from the Orchestrator.
 */
data class OrchestratorResult(
    val response: String,
    val toolsUsed: List<String>,
    val tokenUsage: com.watchbridge.llm.TokenUsage? = null,
    val sessionId: String,
    val success: Boolean,
    val error: String? = null
)
