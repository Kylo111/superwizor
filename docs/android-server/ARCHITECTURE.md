# Watch Bridge — Architecture

## Overview

Watch Bridge is an Android foreground service that acts as a **personal AI assistant** bridge between a smartwatch (Amazfit Bip 6) and cloud LLMs. The watch sends messages via HTTP to the Android phone, which processes them through an **Orchestrator** and responds.

```
┌──────────┐   HTTP    ┌─────────────────────┐   API   ┌──────────┐
│  Watch   │ ────────> │  WatchBridgeService  │ ──────> │ LLM API  │
│ (Bip 6)  │ <──────── │  (Android Service)   │ <────── │ (Gemini) │
└──────────┘           └─────────────────────┘         └──────────┘
                              │
                    ┌─────────┴─────────┐
                    │                   │
              ┌─────┴─────┐     ┌──────┴──────┐
              │Orchestrator│     │   Workers   │
              │  (sync)    │     │ (async/bg)  │
              └───────────┘     └─────────────┘
```

---

## Key Concepts

### Orchestrator (Orkiestrator)

The Orchestrator is a **one-shot, per-request LLM session**. Key properties:

- **Invoked once** per user message — no persistent thread
- **Responds in seconds** — uses only "lightweight tools" (SMS, alarm, calendar, weather, navigation, calculator…)
- **Cannot wait** for long-running tasks — after sending a response, its execution ends
- **NEVER promises** "I'll let you know when it's done" — because it can't

The Orchestrator's lifecycle:
```
User message → Build system prompt → Call LLM → Execute tool calls (up to 5 rounds) → Return response → END
```

### Worker

A Worker is a **heavy, fire-and-forget task** with its own LLM. Key properties:

- **Launched asynchronously** by the Orchestrator (via a Tool like `deep_research`)
- **Runs independently** in the background — does NOT block or pollute the Orchestrator's thread
- **Has its own LLM context** — separate from Orchestrator's memory/conversation
- **Results are stored** in `AsyncTaskManager` and queryable via `list_worker_queue` tool

Why Workers exist:
- A deep research task can take 5-15 minutes
- If the Orchestrator waited, the watch HTTP request would timeout
- Workers keep the Orchestrator lean and responsive

### AsyncTaskManager

In-memory queue that tracks fire-and-forget worker tasks:
- `submitTask()` — launches a coroutine, returns task ID immediately
- `getTaskStatus(id)` — returns current status (RUNNING / COMPLETED / FAILED)
- State is **in-memory only** — does not survive process death (acceptable trade-off)

### SchedulerManager

Uses Android **WorkManager** for recurring tasks:
- Minimum interval: 15 minutes (WorkManager limitation)
- Survives process death (persisted by WorkManager)
- Managed via `manage_scheduler` tool

### ServiceWatchdog

Periodic WorkManager worker (every 15 minutes) that checks if `WatchBridgeService` is alive. If not, restarts it. Guards against:
- Android killing the service due to memory pressure
- Aggressive vendor battery optimization (Samsung OneUI, Xiaomi MIUI, Huawei EMUI)
- User swiping app from recents

---

## Service Lifecycle

```
Boot → BootReceiver → startForegroundService(WatchBridgeService)
       ↓
WatchBridgeService.onCreate():
  - Initialize DB, Orchestrator, Tools, Workers
  - Start Ktor HTTP server on port 8080
  - Acquire WakeLock (30 min timeout, renewed per-request)
       ↓
Running (foreground notification visible):
  - /api/messages — receives watch messages, processes via Orchestrator
  - /api/command — receives direct commands from ChatActivity
       ↓
If killed (by Android or user):
  - onTaskRemoved() → scheduleRestart() via AlarmManager
  - onDestroy() → scheduleRestart() via AlarmManager
  - ServiceWatchdog (every 15 min) → restarts if needed
```

### Self-Restart Mechanisms (defense-in-depth)

| Mechanism | Trigger | Delay |
|-----------|---------|-------|
| `START_STICKY` | Process death | ~5s (system) |
| `onTaskRemoved()` | Swipe from recents | 5s (alarm) |
| `onDestroy()` | Any destruction | 5s (alarm) |
| `ServiceWatchdog` | Periodic check | ≤15 min |
| `BootReceiver` | Device reboot | Immediate |
| Battery optimization exemption | — | Prevents aggressive killing |

---

## Tool Architecture

All tools implement the `Tool` interface:
```
Tool.execute(arguments: String, context: ToolContext) → ToolResult
```

**Lightweight Tools** (synchronous, used by Orchestrator live):
- SMS, Contacts, Alarm, Calendar, TODO, Shopping, Navigation, Weather, Calculator

**Heavy Tools** (fire-and-forget, spawn Workers):
- `deep_research` — submits to AsyncTaskManager, returns task ID immediately

**Meta Tools** (inspect/manage background work):
- `list_worker_queue` — query task status
- `manage_scheduler` — create/pause/cancel recurring schedules
