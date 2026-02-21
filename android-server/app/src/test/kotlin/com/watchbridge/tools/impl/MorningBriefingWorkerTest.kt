package com.watchbridge.tools.impl

// Simple test runner for the pure Kotlin MVP
fun main() {
    val rssTool = StandaloneRssWorkerTool()
    val calendarTool = StandaloneCalendarAndToDoTool()
    val worker = MorningBriefingWorker(rssTool, calendarTool)
    
    // Simulate JSON Payload from Zepp OS Watch via Side Service
    val mockPayload = """
        {
          "timestamp": 1708456200000,
          "device": {
            "vender": "zepp",
            "appName": "Watch Wake"
          },
          "yesterday_stats": {
            "steps": 12450,
            "pai": {
              "today": 12,
              "total": 85
            },
            "heart_rate": {
              "resting": 58,
              "daily_summary": {
                 "resting": 58,
                 "minimum": 50,
                 "maximum": 165,
                 "average": 72
              }
            },
            "stress": {
               "today_summary": {
                 "minimum": 12,
                 "maximum": 88,
                 "average": 35,
                 "relaxTime": 400,
                 "normalTime": 200,
                 "mediumTime": 50,
                 "highTime": 10
               }
            },
            "blood_oxygen": {
              "last_day_average": 98
            }
          },
          "sleep_data": {
            "score": 85,
            "time_in_bed": 480, 
            "sleep_stages": [
              { "model": 1, "start": 1380, "stop": 1440 }
            ]
          },
          "workouts": [
            {
              "type": 1,
              "startTime": 1708420000000,
              "duration": 3600,
              "distance": 5.2,
              "calories": 450
            }
          ]
        }
    """.trimIndent()
    
    println("--- SIMULATING WAKE UP EVENT ---")
    
    // Kotlin coroutines runBlocking for test
    kotlinx.coroutines.runBlocking {
        val resultPrompt = worker.handleWakeUp(mockPayload)
        
        println("\n--- GENERATED LLM PROMPT ---")
        println(resultPrompt)
        
        // Simple verification that length constraints or requirements are present
        if (resultPrompt.contains("Wynik snu to 85")) {
             println("\n[SUCCESS] Sleep score parsed correctly.")
        }
        if (resultPrompt.contains("Kroki: 12450")) {
             println("[SUCCESS] Steps parsed correctly.")
        }
        if (resultPrompt.contains("Traffic jam") || resultPrompt.contains("Brak danych")) {
             println("[SUCCESS] Output formatting rendered.")
        }
    }
}
