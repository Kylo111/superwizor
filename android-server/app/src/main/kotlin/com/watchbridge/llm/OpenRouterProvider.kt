package com.watchbridge.llm

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * OpenRouter API provider (OpenAI-compatible).
 * Uses openrouter.ai/api/v1/ endpoint.
 */
class OpenRouterProvider(private val apiKey: String) : LlmProvider {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client = HttpClient(OkHttp) {
        install(io.ktor.client.plugins.HttpTimeout) {
            requestTimeoutMillis = 120_000
            connectTimeoutMillis = 60_000
            socketTimeoutMillis = 120_000
        }
        install(ContentNegotiation) {
            json(json)
        }
    }

    private val baseUrl = "https://openrouter.ai/api/v1"

    override suspend fun listModels(): List<ModelInfo> {
        val response: kotlinx.serialization.json.JsonObject = client.get("$baseUrl/models") {
            header("Authorization", "Bearer $apiKey")
        }.body()

        val data = response["data"]?.jsonArray ?: return emptyList()

        return data.mapNotNull { model ->
            val obj = model.jsonObject
            val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.content ?: id
            val contextLength = obj["context_length"]?.jsonPrimitive?.int

            ModelInfo(
                id = id,
                name = name,
                contextWindow = contextLength
            )
        }.sortedBy { it.name }
    }

    override suspend fun chat(
        messages: List<ChatMessage>,
        tools: List<ToolDefinition>?,
        settings: LlmSettings
    ): LlmResponse {
        val url = "$baseUrl/chat/completions"

        val requestBody = buildOpenAIRequest(messages, tools, settings)

        val response: kotlinx.serialization.json.JsonObject = client.post(url) {
            contentType(ContentType.Application.Json)
            header("Authorization", "Bearer $apiKey")
            header("HTTP-Referer", "https://github.com/watchbridge")
            header("X-Title", "WatchBridge AI Hub")
            setBody(requestBody)
        }.body()

        return parseOpenAIResponse(response)
    }

    private fun buildOpenAIRequest(
        messages: List<ChatMessage>,
        tools: List<ToolDefinition>?,
        settings: LlmSettings
    ): kotlinx.serialization.json.JsonObject = buildJsonObject {
        put("model", settings.model)

        // Messages
        put("messages", buildJsonArray {
            for (msg in messages) {
                add(buildJsonObject {
                    put("role", msg.role)
                    if (msg.content != null) {
                        put("content", msg.content)
                    }
                    // Tool call results
                    if (msg.role == "tool" && msg.toolCallId != null) {
                        put("tool_call_id", msg.toolCallId)
                    }
                    // Assistant with tool calls
                    if (msg.toolCalls != null) {
                        put("tool_calls", buildJsonArray {
                            for (tc in msg.toolCalls) {
                                add(buildJsonObject {
                                    put("id", tc.id)
                                    put("type", "function")
                                    put("function", buildJsonObject {
                                        put("name", tc.name)
                                        put("arguments", tc.arguments)
                                    })
                                })
                            }
                        })
                    }
                })
            }
        })

        // Tools
        if (!tools.isNullOrEmpty()) {
            put("tools", buildJsonArray {
                for (tool in tools) {
                    add(buildJsonObject {
                        put("type", "function")
                        put("function", buildJsonObject {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("parameters", json.parseToJsonElement(tool.parameters))
                        })
                    })
                }
            })
        }

        // Generation parameters
        put("temperature", settings.temperature)
        put("max_tokens", settings.maxOutputTokens)
        put("top_p", settings.topP)
        
        // OpenRouter reasoning injection
        if (settings.reasoningEffort != null) {
            put("reasoning", buildJsonObject {
                if (settings.reasoningEffort == "none" || settings.reasoningEffort == "0") {
                    put("max_tokens", 0)
                } else {
                    put("effort", settings.reasoningEffort)
                }
            })
        }
    }

    private fun parseOpenAIResponse(response: kotlinx.serialization.json.JsonObject): LlmResponse {
        val choices = response["choices"]?.jsonArray
        if (choices.isNullOrEmpty()) {
            val error = response["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
            return LlmResponse(content = error ?: "No response from OpenRouter")
        }

        val choice = choices[0].jsonObject
        val message = choice["message"]?.jsonObject
        val finishReason = choice["finish_reason"]?.jsonPrimitive?.content

        val textContent = message?.get("content")?.jsonPrimitive?.content

        val toolCalls = message?.get("tool_calls")?.jsonArray?.map { tc ->
            val tcObj = tc.jsonObject
            val fn = tcObj["function"]!!.jsonObject
            ToolCall(
                id = tcObj["id"]!!.jsonPrimitive.content,
                name = fn["name"]!!.jsonPrimitive.content,
                arguments = fn["arguments"]!!.jsonPrimitive.content
            )
        }

        val usage = response["usage"]?.jsonObject?.let { u ->
            TokenUsage(
                promptTokens = u["prompt_tokens"]?.jsonPrimitive?.int ?: 0,
                completionTokens = u["completion_tokens"]?.jsonPrimitive?.int ?: 0,
                totalTokens = u["total_tokens"]?.jsonPrimitive?.int ?: 0
            )
        }

        return LlmResponse(
            content = textContent,
            toolCalls = toolCalls?.ifEmpty { null },
            finishReason = finishReason,
            usage = usage
        )
    }
}
