# Project Structure

## Root Layout
```
android-server/                    # Android app root
├── app/
│   ├── build.gradle.kts          # App-level build config
│   └── src/main/
│       ├── AndroidManifest.xml
│       └── kotlin/com/watchbridge/
└── build.gradle.kts              # Project-level build config
```

## Package Organization

Wszystkie pliki Kotlin w: `android-server/app/src/main/kotlin/com/watchbridge/`

### Core Components
```
com.watchbridge/
├── WatchBridgeApplication.kt     # Application class
├── WatchBridgeService.kt         # Foreground Service z Ktor server
└── BootReceiver.kt               # BroadcastReceiver dla auto-start
```

### Orchestrator (The Brain)
```
orchestrator/
├── OrchestratorEngine.kt         # Główny silnik - one-shot LLM session
├── MemoryManager.kt              # Zarządzanie pamięcią (facts, buffer)
└── SystemPromptBuilder.kt        # Budowanie system prompt z kontekstem
```

### LLM Providers
```
llm/
├── LlmProvider.kt                # Interface dla providerów
├── LlmProviderFactory.kt         # Factory pattern
├── GeminiProvider.kt             # Gemini 1.5 Pro/Flash
└── OpenRouterProvider.kt         # OpenRouter API
```

### Tools (The Hands)
```
tools/
├── Tool.kt                       # Interface: execute(args, context) → ToolResult
├── ToolRegistry.kt               # Rejestr wszystkich narzędzi
├── ToolRegistryFactory.kt        # Factory dla registry
└── impl/                         # Implementacje narzędzi
    ├── SendSmsTool.kt
    ├── SetAlarmTool.kt
    ├── CalendarTools.kt
    ├── NavigationTools.kt
    ├── DeepResearchTool.kt       # Fire-and-forget worker
    └── ManageSchedulerTool.kt
```

### Data Layer (Room)
```
data/
├── MessageEntity.kt              # Encja wiadomości
├── MessageDao.kt                 # DAO dla wiadomości
├── MessageDatabase.kt            # Room Database
├── MessageRepository.kt          # Repository pattern
└── memory/                       # Memory system
    ├── UserCardEntity.kt         # Fakty o użytkowniku
    ├── TaskBufferEntity.kt       # Pamięć krótkotrwała
    ├── InteractionHistoryEntity.kt
    ├── TodoItemEntity.kt
    ├── ShoppingItemEntity.kt
    ├── ReflectiveMemoryEntity.kt
    ├── MetaSummaryEntity.kt
    ├── MemoryDao.kt
    └── MemoryRepository.kt
```

### Research Pipeline
```
research/
├── DeepResearchModels.kt         # Data classes dla research
├── PerplexityClient.kt           # Perplexity API
├── JinaDeepSearchClient.kt       # Jina AI
├── GeminiGroundingClient.kt      # Gemini grounding
├── NotionClient.kt               # Notion integration
└── pipeline/
    ├── DeepResearchOrchestrator.kt
    ├── SearchProvider.kt
    ├── SerperSearchProvider.kt
    ├── WebScraper.kt
    ├── FirecrawlScraper.kt
    ├── ContentReranker.kt
    └── JinaReranker.kt
```

### Settings
```
settings/
├── AppSettings.kt                # Data class z ustawieniami
└── SettingsManager.kt            # DataStore wrapper
```

### Audio
```
audio/
└── AzureTtsClient.kt             # Azure Speech SDK dla TTS
```

## Architecture Patterns

**Service Pattern**: `WatchBridgeService` jako Foreground Service z Ktor embedded server

**Repository Pattern**: `*Repository.kt` jako warstwa abstrakcji nad DAO

**Factory Pattern**: `*Factory.kt` dla tworzenia providerów i registry

**Tool Pattern**: Wszystkie narzędzia implementują `Tool` interface z `execute()` method

**Dependency Injection**: Manual DI - komponenty przekazywane przez konstruktor

**Coroutines**: Wszystkie async operacje przez `suspend fun` i `CoroutineScope`

## Naming Conventions

- Pliki: PascalCase z suffiksem typu (`*Service.kt`, `*Repository.kt`, `*Tool.kt`)
- Klasy: PascalCase
- Funkcje/zmienne: camelCase
- Stałe: UPPER_SNAKE_CASE w `companion object`
- Packages: lowercase bez separatorów
