package com.watchbridge.llm

/**
 * Factory for creating LLM provider instances.
 */
object LlmProviderFactory {

    fun create(provider: String, apiKey: String): LlmProvider {
        return when (provider.lowercase()) {
            "gemini" -> GeminiProvider(apiKey)
            "openrouter" -> OpenRouterProvider(apiKey)
            else -> throw IllegalArgumentException("Unknown LLM provider: $provider")
        }
    }
}
