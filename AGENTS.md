# AGENTS.md - WatchBridge Development Guide

This file provides essential information for agents operating in the WatchBridge codebase.

## Project Overview

- **Type**: Android (Kotlin) App with Python Test Runner
- **Language**: Kotlin 1.9.22
- **Build System**: Gradle (Kotlin DSL)
- **Architecture**: Single-module `:app` with Clean Architecture (Orchestrator, Tools, Data layers)

## Build & Test Commands

### Android (Kotlin)

- **Build Debug APK**: `./gradlew assembleDebug`
- **Build Release APK**: `./gradlew assembleRelease`
- **Run Unit Tests**: `./gradlew test`
- **Run Single Unit Test**: `./gradlew test --tests "com.watchbridge.MyTestClass.myMethod"`
- **Run Lint**: `./gradlew lint`
- **Clean Build**: `./gradlew clean build`

> **IMPORTANT**: If you are instructed to modify the codebase, ensure you follow the rules and constraints defined in the `.agents/` directory. This directory contains critical architectural guidelines, component maps, and workflows that must be respected.

### Python Test Runner

- **Start Streamlit App**: `streamlit run test_runner.py`
- **Purpose**: UI-based testing of System Prompts, Orchestrator, Deep Research, and Audio Workers.

## Code Style Guidelines

### Kotlin

- **Formatting**: Follow standard Kotlin conventions (4 spaces indentation).
- **Naming**:
  - Classes/Objects: `PascalCase` (e.g., `WatchBridgeService`)
  - Functions/Properties: `camelCase` (e.g., `processCommand`)
  - Constants: `UPPER_SNAKE_CASE`
- **Imports**: Explicit imports. Avoid wildcard imports (`*`).
- **Types**: Use explicit types for public APIs; `val` over `var` where possible.
- **Null Safety**: Use Kotlin's null safety features (`?`, `?:`, `?.`, `let`).
- **Coroutines**: Use `suspend` functions for async operations. Use `viewModelScope` or `lifecycleScope` in UI components.
- **Error Handling**: Prefer `Result<T>` or sealed classes for error handling rather than throwing raw exceptions in critical paths.

### Python (Test Runner)

- **Style**: PEP 8.
- **Imports**: Standard library first, then third-party (`streamlit`, `openai`, `google.generativeai`).

## Architectural Rules

**ALWAYS follow the rules defined in `.agents/rules/`:**

1. **Architecture Constraints** (`.agents/rules/architecture_constraints.md`):
   - Entry Point Rule: Never inject logic into `WatchBridgeService.kt` or `ChatActivity.kt`.
   - Orchestrator Loop Contract: Maintain the tool-calling loop and memory update tags.
   - Data Layer: Do not change Room DB version without migrations. Keep 8 entities.
   - Tool Interface Contract: All tools must implement `name`, `description`, `parametersSchema`, `execute()`.
   - Service Lifecycle: Maintain foreground service requirements (notification channels, WakeLock).
   - Permissions: Do not remove required permissions.

2. **Component Map** (`.agents/rules/component_map.md`):
   - Reference this file to find where specific features are implemented.
   - Tools belong in `tools/impl/`.

3. **Zombie Code** (`.agents/rules/zombie_code.md`):
   - **DO NOT USE** any code listed here. It is dead or stubbed.

## Workflows

- **Codebase Map**: See `.agents/workflows/CODEBASE_MAP.md` for Mermaid diagrams of the architecture and flows.
- **Exploration**: Use the Python Test Runner (`streamlit run test_runner.py`) to test prompt changes and orchestration logic before deploying to Android.

## Specific Implementation Details

- **LLM Providers**: Configured in `AppSettings`. Supported: `GeminiProvider`, `OpenRouterProvider`.
- **Memory System**: Room DB v2 with 8 tables (`messages`, `user_cards`, `reflective_memories`, `task_buffer`, `meta_summaries`, `interaction_history`, `todo_items`, `shopping_items`).
- **Deep Research**: Modular pipeline (Search -> Scrape -> Rerank -> Synthesize).
- **Audio**: Azure TTS (Narrator/Podcast modes).

## Configuration

- **Gradle**: `gradle.properties`, `android-server/gradle.properties`
- **Local Config**: `runner_config.json` (Python Test Runner)
- **DataStore**: Keys must match `AppSettings.kt` fields.

## Important Files

- `android-server/app/src/main/kotlin/com/watchbridge/WatchBridgeService.kt` - Main Entry
- `android-server/app/src/main/kotlin/com/watchbridge/orchestrator/OrchestratorEngine.kt` - AI Logic
- `android-server/app/src/main/kotlin/com/watchbridge/tools/ToolRegistry.kt` - Tool Registry
- `test_runner.py` - Python Test Runner
