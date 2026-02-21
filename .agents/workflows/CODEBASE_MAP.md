---
description: Architectural overview with Mermaid diagrams for the WatchBridge Android/Kotlin codebase. See also .agents/rules/ for details.
---

# CODEBASE_MAP — WatchBridge

> `com.watchbridge` · Single module `:app` · Kotlin 1.9.22 · compileSdk 35 · minSdk 26
>
> **Detailed files**: See [component_map](file:///.agents/rules/component_map.md) · [rules](file:///.agents/rules/architecture_constraints.md) · [zombies](file:///.agents/rules/zombie_code.md)

## System Architecture

```mermaid
graph TB
    subgraph External["External Clients"]
        WATCH["Amazfit Watch"]
        BROWSER["Browser / cURL"]
    end

    subgraph Android["Android App"]
        subgraph Entry["Entry Points"]
            BOOT["BootReceiver"]
            CHAT["ChatActivity ★LAUNCHER"]
            SVC["WatchBridgeService ★Foreground"]
        end

        subgraph Server["Ktor :8080"]
            PING["/ping"]
            MSG["/api/messages"]
            CMD["/api/command"]
            BRIEF["/api/briefing/trigger"]
        end

        subgraph Brain["Orchestrator"]
            ENGINE["OrchestratorEngine"]
            SYSP["SystemPromptBuilder"]
            MEM["MemoryManager"]
        end

        subgraph LLM["LLM"]
            GEMINI["GeminiProvider"]
            OR["OpenRouterProvider"]
        end

        TOOLS["ToolRegistry (25+ tools)"]
        ASYNC["AsyncTaskManager"]
        SCHED["SchedulerManager"]
        DB["Room DB (8 entities)"]
        SETTINGS["SettingsManager (DataStore)"]
    end

    WATCH -->|HTTP| MSG & BRIEF
    BROWSER -->|HTTP| CMD
    BOOT & CHAT -->|start| SVC
    SVC -->|hosts| Server
    MSG & CMD -->|processCommand| ENGINE
    BRIEF -->|execute tool| TOOLS
    ENGINE --> SYSP & MEM & LLM & TOOLS
    TOOLS -->|fire-and-forget| ASYNC
    MEM --> DB
    ENGINE --> SETTINGS
```

## Orchestrator Request Flow

```mermaid
sequenceDiagram
    participant C as Client
    participant S as Service
    participant O as OrchestratorEngine
    participant MM as MemoryManager
    participant LLM as LlmProvider
    participant T as Tool

    C->>S: HTTP POST
    S->>O: processCommand(msg)
    O->>MM: getUserCard + getReflective + getMeta + getHistory
    O->>O: buildSystemPrompt()

    loop Tool Calling Loop
        O->>LLM: chat(messages, tools)
        LLM-->>O: LlmResponse
        alt Has Tool Calls
            O->>T: execute(args, ctx)
            T-->>O: ToolResult
        else Final Text
            O->>MM: applyMemoryUpdates + logInteraction
            O-->>S: OrchestratorResult
        end
    end
    S->>S: showNotification(response)
```

## Deep Research Pipeline

```mermaid
graph LR
    DRT["DeepResearchTool"]

    subgraph Legacy
        PERP["PerplexityClient"]
        JINA["JinaDeepSearchClient"]
    end

    subgraph Modular
        SERP["SerperSearchProvider"] --> FIRE["FirecrawlScraper"] --> JINAR["JinaReranker"]
    end

    DRT -->|perplexity| PERP
    DRT -->|jina| JINA
    DRT -->|modular| SERP
    JINAR --> SYNTH["GeminiGroundingClient (synthesis)"]
```

## Memory System

```mermaid
graph TB
    subgraph Room["Room DB v2"]
        UC["UserCard (JSON)"]
        RM["ReflectiveMemory (MD)"]
        TB["TaskBuffer (FIFO)"]
        MS["MetaSummary"]
        IH["InteractionHistory"]
        TODO["TodoItems"]
        SHOP["ShoppingItems"]
        MSGS["Messages"]
    end

    MM["MemoryManager"] --> UC & RM & TB & MS & IH
    SP["SystemPromptBuilder"] -.->|injects| UC & RM & MS
    OE["OrchestratorEngine"] -->|extract + log| MM
```
