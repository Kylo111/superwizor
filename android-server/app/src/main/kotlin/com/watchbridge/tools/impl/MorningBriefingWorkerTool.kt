package com.watchbridge.tools.impl

import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import com.watchbridge.workers.AsyncTaskManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class MorningBriefingWorkerTool(
    private val asyncTaskManager: AsyncTaskManager,
    private val rssTool: RssWorkerTool,
    private val calendarTool: CalendarAndToDoTool
) : Tool {

    override val name = "morning_briefing"
    override val description = "Orchestrates the Morning Briefing Flow triggered by HTTP request or manual command. It fetches agenda, RSS news, and builds the context for the AudioWorkerTool."
    
    override val parametersSchema = """{
        "type": "object",
        "properties": {
            "payload_json": { "type": "string", "description": "The JSON payload containing the sleep score and wake up event." },
            "autoplay": { "type": "boolean", "description": "If true, will automatically start playing the generated audio." }
        }
    }"""
    
    private val worker = MorningBriefingWorker(rssTool, calendarTool)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        val args = json.parseToJsonElement(arguments).jsonObject
        val payloadStr = args["payload_json"]?.jsonPrimitive?.content ?: "{}"
        val autoplay = args["autoplay"]?.jsonPrimitive?.content?.toBoolean() ?: true
        
        // This tool only compiles the prompt. In reality, it should send the prompt to the AudioWorkerTool or an orchestrator LLM
        // However, given the MVP architecture, MorningBriefingWorker returns the compiled LLM context/prompt.
        // We will pass this compiled prompt to AudioWorkerTool using AsyncTaskManager to background it.
        
        val llmContextPrompt = worker.handleWakeUp(payloadStr)
        
        if (llmContextPrompt.startsWith("Error")) {
            return ToolResult.failure(llmContextPrompt)
        }
        
        // Background the AudioWorkerTool task
        val audioWorker = AudioWorkerTool(asyncTaskManager)
        val audioArgs = """{
            "source_text": "${llmContextPrompt.replace("\"", "\\\"").replace("\n", "\\n")}",
            "mode": "narrator",
            "project_name": "morning_briefing",
            "autoplay": $autoplay
        }"""
        
        return audioWorker.execute(audioArgs, context)
    }
}
