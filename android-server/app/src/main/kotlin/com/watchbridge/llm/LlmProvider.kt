package com.watchbridge.llm

import kotlinx.serialization.Serializable

/**
 * Unified LLM provider interface for the Orchestrator.
 * Implementations handle Gemini and OpenRouter APIs.
 */
interface LlmProvider {
    /**
     * List available models from the provider.
     */
    suspend fun listModels(): List<ModelInfo>

    /**
     * Send a chat completion request with optional tool definitions.
     */
    suspend fun chat(
        messages: List<ChatMessage>,
        tools: List<ToolDefinition>? = null,
        settings: LlmSettings = LlmSettings()
    ): LlmResponse
}

// ══════════════════════════════════════════════════
// Data classes for LLM communication
// ══════════════════════════════════════════════════

@Serializable
data class ChatMessage(
    val role: String,           // "system", "user", "assistant", "tool"
    val content: String? = null,
    val toolCallId: String? = null,
    val toolCalls: List<ToolCallMessage>? = null
)

@Serializable
data class ToolCallMessage(
    val id: String,
    val name: String,
    val arguments: String       // JSON string
)

@Serializable
data class ModelInfo(
    val id: String,
    val name: String,
    val contextWindow: Int? = null
)

@Serializable
data class LlmSettings(
    val temperature: Float = 0.3f,
    val maxOutputTokens: Int = 4096,
    val topP: Float = 0.95f,
    val topK: Int = 40,
    val model: String = "gemini-2.0-flash",
    val reasoningEffort: String? = null,    // OpenRouter: "low"/"medium"/"high"
    val thinkingBudget: Int? = null          // Gemini 2.5+: -1=dynamic, 0=off, 128-32768
)

@Serializable
data class LlmResponse(
    val content: String? = null,
    val toolCalls: List<ToolCall>? = null,
    val finishReason: String? = null,
    val usage: TokenUsage? = null
)

@Serializable
data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String       // JSON string of arguments
)

@Serializable
data class TokenUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0
)

/**
 * Tool definition to pass to LLM for function calling.
 */
@Serializable
data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: String      // JSON Schema string describing parameters
)
