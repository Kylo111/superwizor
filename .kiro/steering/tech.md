# Tech Stack

## Build System
- Gradle 8.2.2 z Kotlin DSL
- Android Gradle Plugin 8.2.2
- Kotlin 1.9.22
- Target SDK: 35 (Android 15)
- Min SDK: 26 (Android 8.0)
- Java 17

## Core Technologies

**Język**: Kotlin - wszystkie pliki w `android-server/app/src/main/kotlin/com/watchbridge/`

**HTTP Server**: Ktor 2.3.7 (Netty engine) - asynchroniczny serwer w Foreground Service

**Database**: Room 2.6.1 - lokalna baza SQL z DAO pattern

**Serialization**: kotlinx-serialization-json 1.6.2 (NIE Gson)

**LLM Providers**: Gemini 1.5 Pro/Flash, OpenRouter (przez Ktor Client)

**Background Tasks**: WorkManager 2.9.0 - cykliczne zadania zgodne z restrykcjami baterii

**Coroutines**: kotlinx-coroutines - wszystkie operacje async/await

## Key Dependencies

```kotlin
// Room (database)
implementation("androidx.room:room-runtime:2.6.1")
implementation("androidx.room:room-ktx:2.6.1")
kapt("androidx.room:room-compiler:2.6.1")

// Ktor Server
implementation("io.ktor:ktor-server-core:2.3.7")
implementation("io.ktor:ktor-server-netty:2.3.7")
implementation("io.ktor:ktor-server-content-negotiation:2.3.7")

// Ktor Client (LLM API)
implementation("io.ktor:ktor-client-okhttp:2.3.7")
implementation("io.ktor:ktor-client-content-negotiation:2.3.7")

// Serialization
implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.2")
implementation("io.ktor:ktor-serialization-kotlinx-json:2.3.7")

// DataStore (settings)
implementation("androidx.datastore:datastore-preferences:1.0.0")

// WorkManager
implementation("androidx.work:work-runtime-ktx:2.9.0")
```

## Common Commands

**Build**: `./gradlew build` (z katalogu `android-server/`)

**Clean**: `./gradlew clean`

**Assemble Debug APK**: `./gradlew assembleDebug`

**Assemble Release APK**: `./gradlew assembleRelease`

**Install on Device**: `./gradlew installDebug`

**Run Tests**: Brak testów w projekcie (nie dodawaj automatycznie)

## Code Style

- Używaj `suspend fun` dla operacji asynchronicznych
- Coroutines przez `CoroutineScope` z `Dispatchers.IO` dla I/O
- Wszystkie klasy danych jako `data class`
- Serialization przez `@Serializable` annotation
- Logging przez `android.util.Log` z TAG
- Null safety - unikaj `!!`, używaj `?.` i `?:`
