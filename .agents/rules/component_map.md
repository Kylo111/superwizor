---
description: File-by-file component map with packages, tool registry, data entities, and Gradle dependencies for the WatchBridge codebase.
---

# Component & Module Map

> `com.watchbridge` · Single module `:app` · 76 Kotlin files · 21 XML resources

## Root (`com.watchbridge`)

| File | Role |
|------|------|
| `WatchBridgeApplication.kt` | `Application`. Lazy-inits `AppDatabase`, `MessageRepository`, `MemoryRepository`. Enqueues `ServiceWatchdog`. |
| `WatchBridgeService.kt` (573 LOC) | Foreground service. Ktor HTTP server `:8080`. Audio playback, notifications, WakeLock, restart. |
| `BootReceiver.kt` | Starts service on `BOOT_COMPLETED`. |

### Ktor Routes

| Route | Method | Purpose |
|-------|--------|---------|
| `/ping` | GET | Health check → `"pong"` |
| `/api/messages` | POST | Watch message → DB + Orchestrator |
| `/api/command` | POST | Direct orchestrator command (sync) |
| `/api/briefing/trigger` | POST | Morning Briefing flow |

## Orchestrator (`orchestrator/`)

| File | Role |
|------|------|
| `OrchestratorEngine.kt` (295 LOC) | Central AI brain. Multi-turn LLM tool-calling loop. |
| `SystemPromptBuilder.kt` (154 LOC) | Builds dynamic system prompt. Polish response language default. |
| `MemoryManager.kt` (224 LOC) | Dual-card memory: User Card JSON + Reflective Memory MD + Session Buffer + Meta-Summary + History. |

## LLM (`llm/`)

| File | Role |
|------|------|
| `LlmProvider.kt` | Interface + data classes: `ChatMessage`, `LlmSettings`, `LlmResponse`, `ToolCall`, `ToolDefinition`. |
| `LlmProviderFactory.kt` | `"gemini"` → `GeminiProvider`, `"openrouter"` → `OpenRouterProvider`. |
| `GeminiProvider.kt` | Gemini API via Ktor client. |
| `OpenRouterProvider.kt` | OpenRouter API via Ktor client. |

## Tools (`tools/`)

| File | Role |
|------|------|
| `Tool.kt` | Interface: `name`, `description`, `parametersSchema`, `execute()`. Plus `ToolContext`, `ToolResult`. |
| `ToolRegistry.kt` | Holds tools, filters by `AppSettings` toggles. |
| `ToolRegistryFactory.kt` | Creates registry with all 25+ tools. |

### Implementations (`tools/impl/`)

| File | Tool Name(s) | Category |
|------|-------------|----------|
| `SendSmsTool.kt` | `send_sms` | SMS |
| `ListContactsTool.kt` | `list_contacts` | Contacts |
| `GetLocationTool.kt` | `get_location` | Location |
| `SetAlarmTool.kt` | `set_alarm` | Alarm |
| `CalendarTools.kt` | `add/list/delete/update_calendar_event` | Calendar |
| `TodoTools.kt` | `add_todo`, `list_todos`, `complete_todo` | TODO |
| `ShoppingTools.kt` | `add_shopping_item`, `list_shopping`, `mark_bought` | Shopping |
| `NavigationTools.kt` | `navigate_to`, `get_directions`, `search_places` | Navigation |
| `WeatherTool.kt` | `get_weather` | Weather |
| `CalculatorTool.kt` | `calculate` | Calculator |
| `WorkerQueueTool.kt` | `list_worker_queue` | Worker status |
| `ManageSchedulerTool.kt` | `manage_scheduler` | Scheduler |
| `DeepResearchTool.kt` (645 LOC) | `deep_research` | Research (fire-and-forget) |
| `NotionManagerTool.kt` | `notion_manager` | Notion CRUD |
| `NoteTool.kt` | `note_tool` | Local notes |
| `AudioWorkerTool.kt` | `audio_worker` | TTS (Azure) |
| `MorningBriefingWorkerTool.kt` | `morning_briefing` | Briefing |
| `MorningBriefingWorker.kt` | — (internal) | Briefing context builder |
| `payload/MorningReportPayload.kt` | — (data class) | Sleep payload |

## Data (`data/`)

| File | Role |
|------|------|
| `AppDatabase` (`MessageDatabase.kt`) | Room DB v2, 8 entities, singleton, destructive migration. |
| `MessageDao.kt` / `MessageEntity.kt` / `MessageRepository.kt` | Watch message CRUD. |

### Memory (`data/memory/`)

| Entity File | Table | Purpose |
|------------|-------|---------|
| `UserCardEntity.kt` | `user_cards` | Structured facts (JSON) |
| `ReflectiveMemoryEntity.kt` | `reflective_memories` | Observations (MD) |
| `TaskBufferEntity.kt` | `task_buffer` | Session FIFO |
| `MetaSummaryEntity.kt` | `meta_summaries` | Rolling summary |
| `InteractionHistoryEntity.kt` | `interaction_history` | Full log |
| `TodoItemEntity.kt` | `todo_items` | TODOs |
| `ShoppingItemEntity.kt` | `shopping_items` | Shopping list |
| `MemoryDao.kt` / `MemoryRepository.kt` | — | DAO + Repository |

## Research (`research/`)

| File | Role |
|------|------|
| `DeepResearchModels.kt` | Shared data classes |
| `PerplexityClient.kt` | Perplexity Sonar API |
| `JinaDeepSearchClient.kt` | Jina Deep Search API |
| `GeminiGroundingClient.kt` | Gemini + Google Search grounding |
| `NotionClient.kt` | Notion API client |

### Pipeline (`research/pipeline/`)

| File | Interface | Implementation |
|------|-----------|---------------|
| `SearchProvider.kt` | `SearchProvider` | — |
| `SerperSearchProvider.kt` | — | implements `SearchProvider` |
| `WebScraper.kt` | `WebScraper` + `ScrapedDocument` | — |
| `FirecrawlScraper.kt` | — | implements `WebScraper` |
| `ContentReranker.kt` | `ContentReranker` | — |
| `JinaReranker.kt` | — | implements `ContentReranker` |
| `DeepResearchOrchestrator.kt` | — | Search → Scrape → Rerank → Synthesize |

## Other Packages

| Package | Files | Role |
|---------|-------|------|
| `audio/` | `AzureTtsClient.kt` | Azure TTS (MP3 gen) |
| `settings/` | `AppSettings.kt`, `SettingsManager.kt` | DataStore prefs, API keys, toggles |
| `workers/` | `AsyncTaskManager.kt`, `SchedulerManager.kt`, `ScheduledWorkerRunner.kt`, `ServiceWatchdog.kt` | Background tasks + service health |
| `ui/` | `ChatActivity`, `ChatAdapter`, `SettingsActivity`, `ReportsActivity`, `MarkdownViewerActivity`, `NavigationProxyActivity` | Android UI |

## Gradle Dependencies

| Category | Libraries |
|----------|-----------|
| AndroidX | `core-ktx:1.12`, `appcompat:1.6.1`, `constraintlayout:2.1.4`, `recyclerview:1.3.2`, `lifecycle:2.7.0`, `media:1.7.0` |
| Material | `material:1.11.0` |
| Room | `room-runtime/ktx/compiler:2.6.1` (kapt) |
| Ktor Server | `server-core/netty/content-negotiation/cors:2.3.7` |
| Ktor Client | `client-okhttp/content-negotiation/logging:2.3.7` |
| Serialization | `kotlinx-serialization-json:1.6.2` + `ktor-serialization-kotlinx-json:2.3.7` |
| DataStore | `datastore-preferences:1.0.0` |
| Location | `play-services-location:21.0.1` |
| WorkManager | `work-runtime-ktx:2.9.0` |
| Coroutines | `kotlinx-coroutines-play-services:1.7.3` |
