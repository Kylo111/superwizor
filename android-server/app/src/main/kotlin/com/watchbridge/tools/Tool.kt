package com.watchbridge.tools

import android.content.Context
import com.watchbridge.llm.ToolDefinition
import com.watchbridge.settings.AppSettings

/**
 * Interface for all tools the Orchestrator can invoke.
 * Each tool is a self-contained capability (e.g., send SMS, set alarm).
 */
interface Tool {
    /** Unique tool name (used in function calling). */
    val name: String

    /** Human-readable description for LLM. */
    val description: String

    /**
     * JSON Schema describing the tool's parameters.
     * Must be a valid JSON Schema object string.
     */
    val parametersSchema: String

    /**
     * Execute the tool with given JSON arguments.
     * @param arguments JSON string matching parametersSchema
     * @param context ToolContext with Android context and settings
     * @return ToolResult with success/failure and output
     */
    suspend fun execute(arguments: String, context: ToolContext): ToolResult

    /**
     * Convert this tool to an LLM ToolDefinition for function calling.
     */
    fun toToolDefinition(): ToolDefinition = ToolDefinition(
        name = name,
        description = description,
        parameters = parametersSchema
    )
}

/**
 * Context passed to each tool during execution.
 */
data class ToolContext(
    val appContext: Context,
    val settings: AppSettings
)

/**
 * Result of a tool execution.
 */
data class ToolResult(
    val success: Boolean,
    val output: String,
    val error: String? = null
) {
    companion object {
        fun success(output: String) = ToolResult(success = true, output = output)
        fun failure(error: String) = ToolResult(success = false, output = "", error = error)
    }
}
