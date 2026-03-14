---
description: Critical architectural constraints and contracts for the WatchBridge codebase. Violating these causes cascading failures.
---

# Architecture Constraints — "Don't Break This"

## 🚨 Entry Point Rule

> **Never inject new business logic directly into `WatchBridgeService.kt` or `ChatActivity.kt`.** Always extract to dedicated modules/namespaces.

- `WatchBridgeService.kt` (573 LOC) handles HTTP routing, audio, notifications, WakeLock, restart. It must remain a **thin coordination layer**.
- `ChatActivity.kt` creates the Orchestrator and delegates. No business logic belongs here.
- New capabilities → `tools/impl/`, `workers/`, or new packages under `com.watchbridge`.

## 🚨 Orchestrator Loop Contract

- `OrchestratorEngine.processCommand()` runs a multi-turn LLM tool-calling loop. Breaking it breaks ALL tool execution.
- LLM emits `<MEMORY_UPDATE>` XML-like blocks with JSON inside. `extractMemoryUpdates()` parses these. Changing the tags/JSON structure breaks memory persistence.
- `SystemPromptBuilder.build()` injects User Card, Reflective Memory, Meta-Summary, active tasks, scheduled tasks. Removing any section degrades AI context.

## 🚨 Data Layer

- **Room DB version = 2** with `fallbackToDestructiveMigration()`. Incrementing version without a proper `Migration` **wipes all data**.
- **8 entities required** in `@Database` annotation: `MessageEntity`, `UserCardEntity`, `ReflectiveMemoryEntity`, `TaskBufferEntity`, `InteractionHistoryEntity`, `MetaSummaryEntity`, `TodoItemEntity`, `ShoppingItemEntity`. Removing any crashes on DB open.
- **DataStore** keys in `SettingsManager` MUST stay in sync with `AppSettings` fields.

## 🚨 Tool Interface Contract

- Every tool MUST implement: `name`, `description`, `parametersSchema` (valid JSON Schema string), `suspend fun execute(arguments, context): ToolResult`.
- Every new tool MUST be registered in `ToolRegistryFactory.create()` AND mapped in `ToolRegistry.isToolEnabled()`.
- `parametersSchema` is passed directly to LLM. Invalid schema = LLM cannot call the tool.

## 🚨 Service Lifecycle

- `startForeground()` MUST be called within 5s of `onCreate()` or `ForegroundServiceDidNotStartInTimeException`.
- **3 notification channels** required: `CHANNEL_ID` (status), `NEW_MESSAGE_CHANNEL_ID` (messages), `MEDIA_CHANNEL_ID` (audio).
- **3-layer restart chain**: (1) `ServiceGuardReceiver` — `setAlarmClock()` every 20 min, highest priority, survives Doze + MIUI. (2) `ServiceWatchdog` — WorkManager 15-min backup. (3) `BootReceiver` — device reboot. Both `onDestroy()` and `onTaskRemoved()` also call `scheduleRestart()` via `setExactAndAllowWhileIdle()`. Removing ANY degrades reliability.
- WakeLock: Service = 2 hours partial. AsyncTaskManager = 45 min per task.

## 🚨 LLM Provider Contract

- `LlmProvider` interface: `listModels()` + `chat()`. New providers MUST be added to `LlmProviderFactory.create()`.
- `AppSettings` has separate `orchestratorProvider/Model` and `workerProvider/Model` — orchestrator and workers can use different backends.

## 🚨 AsyncTaskManager Contract

- **In-memory only** (`ConcurrentHashMap`). Tasks do NOT survive process death — by design.
- `submitTask()` returns immediately with task-ID. Breaking async contract blocks the HTTP thread.

## ⚠️ Architectural Boundaries

| Boundary | Rule |
|----------|------|
| Tool ↛ Orchestrator | Tools NEVER call `OrchestratorEngine` directly. One-way: Orchestrator → Tool → ToolResult. |
| Tool ↛ UI | Tools NEVER reference Activities. They get `ToolContext` (app context + settings only). |
| LLM ↛ Tools | LLM providers know nothing about tools. Definitions injected by `OrchestratorEngine`. |
| Data isolation | Only `MemoryManager` and `MessageRepository` access DAOs. Direct DAO from Activity only for read-only observation. |
| No DI framework | Manual constructor injection. `Application` → `Service`/`Activity` → `OrchestratorEngine` → `ToolRegistry` → `Tool`. |

## 🚨 Android Permissions (18 total)

| Permission | Required By |
|------------|-------------|
| `INTERNET` | All API calls, Ktor server |
| `FOREGROUND_SERVICE` + `_DATA_SYNC` + `_MEDIA_PLAYBACK` | WatchBridgeService |
| `POST_NOTIFICATIONS` | All notifications |
| `RECEIVE_BOOT_COMPLETED` | BootReceiver |
| `WAKE_LOCK` | Service + AsyncTaskManager |
| `ACCESS_FINE/COARSE/BACKGROUND_LOCATION` | GetLocationTool, navigation |
| `SYSTEM_ALERT_WINDOW` + `USE_FULL_SCREEN_INTENT` | NavigationProxyActivity |
| `SEND_SMS`, `READ_CONTACTS` | SendSmsTool, ListContactsTool |
| `READ/WRITE_CALENDAR` | CalendarTools |
| `SCHEDULE_EXACT_ALARM` + `USE_EXACT_ALARM` | SetAlarmTool, scheduleRestart() |
