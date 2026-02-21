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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * Google Gemini API provider.
 * Uses generativelanguage.googleapis.com REST API.
 */
class GeminiProvider(private val apiKey: String) : LlmProvider {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client = HttpClient(OkHttp) {
        install(io.ktor.client.plugins.HttpTimeout) {
            requestTimeoutMillis = 120_000 // 2 minutes
            connectTimeoutMillis = 60_000
            socketTimeoutMillis = 120_000
        }
        install(ContentNegotiation) {
            json(json)
        }
    }

    private val baseUrl = "https://generativelanguage.googleapis.com/v1beta"

    override suspend fun listModels(): List<ModelInfo> {
        val response: JsonObject = client.get("$baseUrl/models?key=$apiKey").body()
        val models = response["models"]?.jsonArray ?: return emptyList()

        return models.mapNotNull { model ->
            val obj = model.jsonObject
            val name = obj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            // Filter to only generative models
            val supportedMethods = obj["supportedGenerationMethods"]?.jsonArray
                ?.map { it.jsonPrimitive.content } ?: emptyList()
            if ("generateContent" !in supportedMethods) return@mapNotNull null

            val modelId = name.removePrefix("models/")
            ModelInfo(
                id = modelId,
                name = obj["displayName"]?.jsonPrimitive?.content ?: modelId,
                contextWindow = obj["inputTokenLimit"]?.jsonPrimitive?.int
            )
        }.sortedBy { it.id }
    }

    override suspend fun chat(
        messages: List<ChatMessage>,
        tools: List<ToolDefinition>?,
        settings: LlmSettings
    ): LlmResponse {
        val model = settings.model
        val url = "$baseUrl/models/$model:generateContent?key=$apiKey"

        val requestBody = buildGeminiRequest(messages, tools, settings)

        val response: JsonObject = client.post(url) {
            contentType(ContentType.Application.Json)
            setBody(requestBody)
        }.body()

        return parseGeminiResponse(response)
    }

    private fun buildGeminiRequest(
        messages: List<ChatMessage>,
        tools: List<ToolDefinition>?,
        settings: LlmSettings
    ): JsonObject = buildJsonObject {
        // System instruction (extract from messages)
        val systemMessage = messages.firstOrNull { it.role == "system" }
        if (systemMessage != null) {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject {
                        put("text", systemMessage.content ?: "")
                    })
                })
            })
        }

        // Contents (non-system messages)
        put("contents", buildJsonArray {
            for (msg in messages.filter { it.role != "system" }) {
                add(buildJsonObject {
                    put("role", when (msg.role) {
                        "assistant" -> "model"
                        "tool" -> "function"
                        else -> "user"
                    })
                    put("parts", buildJsonArray {
                        when {
                            msg.role == "tool" && msg.toolCallId != null -> {
                                add(buildJsonObject {
                                    put("functionResponse", buildJsonObject {
                                        put("name", msg.toolCallId)
                                        put("response", buildJsonObject {
                                            put("result", msg.content ?: "")
                                        })
                                    })
                                })
                            }
                            msg.toolCalls != null -> {
                                for (tc in msg.toolCalls) {
                                    add(buildJsonObject {
                                        put("functionCall", buildJsonObject {
                                            put("name", tc.name)
                                            put("args", json.parseToJsonElement(tc.arguments))
                                        })
                                    })
                                }
                            }
                            else -> {
                                add(buildJsonObject {
                                    put("text", msg.content ?: "")
                                })
                            }
                        }
                    })
                })
            }
        })

        // Tools
        if (!tools.isNullOrEmpty()) {
            put("tools", buildJsonArray {
                add(buildJsonObject {
                    put("functionDeclarations", buildJsonArray {
                        for (tool in tools) {
                            add(buildJsonObject {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("parameters", json.parseToJsonElement(tool.parameters))
                            })
                        }
                    })
                })
            })
        }

        // Generation config
        put("generationConfig", buildJsonObject {
            put("temperature", settings.temperature)
            put("maxOutputTokens", settings.maxOutputTokens)
            put("topP", settings.topP)
            put("topK", settings.topK)
            if (settings.thinkingBudget != null) {
                put("thinkingConfig", buildJsonObject {
                    put("thinkingBudget", settings.thinkingBudget)
                })
            }
        })
    }

    private fun parseGeminiResponse(response: JsonObject): LlmResponse {
        val candidates = response["candidates"]?.jsonArray
        if (candidates.isNullOrEmpty()) {
            val error = response["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
            return LlmResponse(content = error ?: "No response from Gemini")
        }

        val candidate = candidates[0].jsonObject
        val content = candidate["content"]?.jsonObject
        val parts = content?.get("parts")?.jsonArray

        var textContent: String? = null
        val toolCalls = mutableListOf<ToolCall>()

        parts?.forEach { part ->
            val partObj = part.jsonObject
            if (partObj.containsKey("text")) {
                textContent = (textContent ?: "") + partObj["text"]!!.jsonPrimitive.content
            }
            if (partObj.containsKey("functionCall")) {
                val fc = partObj["functionCall"]!!.jsonObject
                val name = fc["name"]!!.jsonPrimitive.content
                val args = fc["args"]?.toString() ?: "{}"
                toolCalls.add(ToolCall(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    arguments = args
                ))
            }
        }

        val usage = response["usageMetadata"]?.jsonObject?.let { meta ->
            TokenUsage(
                promptTokens = meta["promptTokenCount"]?.jsonPrimitive?.int ?: 0,
                completionTokens = meta["candidatesTokenCount"]?.jsonPrimitive?.int ?: 0,
                totalTokens = meta["totalTokenCount"]?.jsonPrimitive?.int ?: 0
            )
        }

        val finishReason = candidate["finishReason"]?.jsonPrimitive?.content

        return LlmResponse(
            content = textContent,
            toolCalls = toolCalls.ifEmpty { null },
            finishReason = finishReason,
            usage = usage
        )
    }
}
